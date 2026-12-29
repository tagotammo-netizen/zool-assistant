package org.jarvis.assistant

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import java.io.OutputStream

/**
 * Zol's own ear. It keeps the microphone open on the phone (nothing leaves the phone), notices when someone starts
 * talking ([SpeechGate]) and then hands that sound — including the moment before, so "زول" is not cut — to the
 * speech recogniser through a pipe. The recogniser is asked once per sentence instead of every few seconds.
 */
class MicGate(
    private val onSpeech: () -> Unit,
    /** A sentence starts; its sound is added to it while it is said. */
    private val onSentence: (Sound) -> Unit = {},
    private val onSilenced: () -> Unit = {},
    /** Android says it is giving this recording silence (another app has the microphone). */
    private val androidSilenced: (session: Int) -> Boolean = { false },
    /** Tells a voice from noise; without it, loudness alone decides. */
    private val voice: VoiceDetector? = null,
    /** The person spoke over Zol's voice. For the live conversation: the sound of that moment; empty otherwise. */
    private val onBarge: (ByteArray) -> Unit = {},
) {

    companion object {
        const val RATE = 16_000
        private const val FRAME = RATE / 50 * 2          // 20 ms of 16-bit mono
        private const val PRE_ROLL = RATE * 2 * 9 / 10   // 0.9 s
        const val END_SILENCE_MS = 800L
        const val MAX_SENTENCE_MS = 12_000L

        /** A WAV file around 16 kHz mono 16-bit samples. */
        fun wav(pcm: ByteArray): ByteArray {
            val out = java.io.ByteArrayOutputStream(pcm.size + 44)
            fun i32(v: Int) { out.write(v and 0xFF); out.write(v shr 8 and 0xFF); out.write(v shr 16 and 0xFF); out.write(v shr 24 and 0xFF) }
            fun i16(v: Int) { out.write(v and 0xFF); out.write(v shr 8 and 0xFF) }
            out.write("RIFF".toByteArray()); i32(36 + pcm.size); out.write("WAVE".toByteArray())
            out.write("fmt ".toByteArray()); i32(16); i16(1); i16(1); i32(RATE); i32(RATE * 2); i16(2); i16(16)
            out.write("data".toByteArray()); i32(pcm.size); out.write(pcm)
            return out.toByteArray()
        }
    }

    private var record: AudioRecord? = null
    private var thread: Thread? = null
    @Volatile private var running = false
    @Volatile private var sink: OutputStream? = null
    @Volatile private var sinkUntil = 0L
    /** Not listening for speech (Zol is talking, or waiting after "too many requests"). */
    @Volatile var quietUntil = 0L
    @Volatile var muted = false
    /** Last time sound frames arrived: the watchdog checks the ear is alive. */
    @Volatile var lastFrame = 0L
        private set
    /** Android gives only zeros (another app holds the microphone, or Zol is not allowed to hear right now). */
    @Volatile var silenced = false
        private set
    /** The loudest moment in the last seconds, for the status screen. */
    @Volatile var peak = 0.0
        private set
    private var zeroSince = -1L
    /** The loudness of recent speech, slowly forgotten (half after ~15 s): sets the gain for quiet microphones. */
    @Volatile var speechPeak = 0.0
        private set
    val gain get() = SpeechGate.gainFor(speechPeak)
    /** Which microphone input ([MicSources]): the call input by default, which does not hear the phone's own sound. */
    var source = MicSources.CALL
    /** The phone removes its own sound (echo) from what Zol hears. */
    @Volatile var echoCancel = false
        private set
    private val effects = ArrayList<android.media.audiofx.AudioEffect>()

    private val gate = SpeechGate()

    /** Record whole sentences here instead of feeding a recogniser (for transcription in the cloud). */
    @Volatile var captureMode = false
    /** Gets every moment of sound while the microphone is open to the person (for the live conversation). */
    @Volatile var tap: ((ByteArray) -> Unit)? = null
    /** Zol's voice is playing and may be interrupted: the microphone is then watched for the person's voice only. */
    @Volatile var over: (() -> Boolean)? = null
    val barge = BargeIn()
    /** A video or a song is playing on the phone: then only a voice clearly over it is a sentence. */
    @Volatile var media: (() -> Boolean)? = null
    /** Such a sentence begins (true) or ended (false), on the ear's thread. */
    @Volatile var onMedia: (Boolean) -> Unit = {}
    val overMedia = OverMedia()
    /** Someone's voice, not a noise (always true on a phone without the detector). */
    val someone get() = voice?.speaking ?: true
    private var capture: Sound? = null
    private val voiceStart = VoiceStart()
    private var captureStart = 0L
    private var quietSince = -1L
    private var wasQuiet = false
    private val preRoll = PreRoll(PRE_ROLL)

    val active get() = running
    val feeding get() = sink != null

    @SuppressLint("MissingPermission")    // the service only starts it with the microphone permission
    fun start(): Boolean {
        if (running) return true
        val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val r = try {
            AudioRecord(MicSources.android(source),
                RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(min, FRAME * 10))
        } catch (_: Exception) { return false }
        if (r.state != AudioRecord.STATE_INITIALIZED) { r.release(); return false }
        attachEffects(r.audioSessionId)
        try { r.startRecording() } catch (_: Exception) { releaseEffects(); r.release(); return false }
        voice?.reset()
        record = r
        running = true
        thread = Thread({ loop(r) }, "zol-ear").also { it.start() }
        return true
    }

    fun stop() {
        running = false
        capture?.end()
        capture = null
        detach()
        thread?.join(300)
        thread = null
        record?.let { try { it.stop() } catch (_: Exception) {}; it.release() }
        record = null
        releaseEffects()
    }

    /** The phone's echo remover and noise remover, on any input that has them. */
    private fun attachEffects(session: Int) {
        releaseEffects()
        try {
            if (android.media.audiofx.AcousticEchoCanceler.isAvailable())
                android.media.audiofx.AcousticEchoCanceler.create(session)?.let { it.enabled = true; effects.add(it); echoCancel = it.enabled }
        } catch (_: Throwable) {}
        try {
            if (android.media.audiofx.NoiseSuppressor.isAvailable())
                android.media.audiofx.NoiseSuppressor.create(session)?.let { it.enabled = true; effects.add(it) }
        } catch (_: Throwable) {}
        if (source == MicSources.CALL) echoCancel = true          // the call input cancels echo by itself
    }

    private fun releaseEffects() {
        effects.forEach { try { it.release() } catch (_: Throwable) {} }
        effects.clear()
        echoCancel = false
    }

    /**
     * A pipe for the recogniser: the read end goes in the request, the sound (with what came just before) goes in
     * the write end until [detach] or [maxMs].
     */
    fun openPipe(maxMs: Long = 12_000): ParcelFileDescriptor? {
        detach()
        val (read, write) = try { ParcelFileDescriptor.createPipe() } catch (_: Exception) { return null }
        val out = ParcelFileDescriptor.AutoCloseOutputStream(write)
        val pre = preRoll.take()
        SpeechGate.amplify(pre, pre.size, gain)
        try { out.write(pre) } catch (_: Exception) { try { out.close() } catch (_: Exception) {}; read.close(); return null }
        sinkUntil = SystemClock.elapsedRealtime() + maxMs
        sink = out
        return read
    }

    /** End the sentence: closing the pipe tells the recogniser the sound is over. */
    fun detach() {
        val s = sink ?: return
        sink = null
        try { s.close() } catch (_: Exception) {}
        gate.reset()
    }

    private fun loop(r: AudioRecord) {
        val buf = ByteArray(FRAME)
        while (running) {
            val n = try { r.read(buf, 0, buf.size) } catch (_: Exception) { -1 }
            if (n <= 0) { if (n < 0) SystemClock.sleep(50); continue }
            val now = SystemClock.elapsedRealtime()
            lastFrame = now
            val heard = SpeechGate.level(buf, n)
            peak = maxOf(heard, peak * 0.995)
            speechPeak = maxOf(heard, speechPeak * 0.999)
            if (heard < 1.0) {
                // Exact zeros. Some phones (Honor) give zeros in a quiet room; only Android itself can say whether
                // it is silencing Zol, so ask it, once every 4 seconds of zeros.
                if (zeroSince < 0) zeroSince = now
                if (!silenced && now - zeroSince > 4_000) {
                    if (androidSilenced(r.audioSessionId)) { silenced = true; onSilenced() } else zeroSince = now
                }
            } else { zeroSince = -1L; silenced = false }
            val overVoice = (tap != null || capture == null) && sink == null && over?.invoke() == true
            if (voice != null && (overVoice || !(muted || now < quietUntil))) try {
                // a very quiet microphone is made louder for the detector too, or it misses half of what is said
                voice.feed(if (gain > 1.5) buf.copyOf(n).also { SpeechGate.amplify(it, n, gain) } else buf, n)
            } catch (_: Throwable) {}
            if (!muted) tap?.invoke(buf.copyOf(n).also { SpeechGate.amplify(it, n, gain) })
            if (overVoice) {
                preRoll.add(buf, n)
                if (barge.feed(heard, someone, now)) {
                    if (tap != null) {
                        val pre = preRoll.take().let { it.copyOfRange(maxOf(0, it.size - RATE * 2 * 6 / 10), it.size) }
                        SpeechGate.amplify(pre, pre.size, gain)
                        onBarge(pre)
                    } else {
                        onBarge(ByteArray(0))
                        if (captureMode) sentence(now)               // the pipe of the other way takes the moment before by itself
                    }
                }
                wasQuiet = true
                continue
            }
            val out = sink
            if (out != null) {
                if (now > sinkUntil) { detach(); continue }
                val loud = buf.copyOf(n)
                SpeechGate.amplify(loud, n, gain)
                try { out.write(loud, 0, n) } catch (_: Exception) { detach() }   // the recogniser closed its end
                continue
            }
            // the live conversation hears everything by itself; when the video stops in the middle of a sentence, that sentence is finished this way
            if (tap == null && !muted && now >= quietUntil && (overMedia.open || media?.invoke() == true)) {
                if (!overMedia.open) {
                    capture?.end(); capture = null                       // the video's own talk
                    preRoll.add(buf, n)
                } else capture?.add(buf.copyOf(n).also { SpeechGate.amplify(it, n, gain) }, n)
                when (overMedia.feed(heard, someone, now)) {
                    OverMedia.Event.START -> { onMedia(true); if (captureMode) sentence(now) else { overMedia.close(); onSpeech() } }
                    OverMedia.Event.END -> { val c = capture; capture = null; c?.end(); onMedia(false) }
                    OverMedia.Event.NONE -> {}
                }
                wasQuiet = true
                continue
            }
            overMedia.close()
            val rec = capture
            if (rec != null) {                         // a sentence is being recorded: until a short silence
                val level = heard
                val loud = buf.copyOf(n)
                SpeechGate.amplify(loud, n, gain)      // a quiet microphone is made loud enough to understand
                rec.add(loud, n)
                val still = if (voice != null) !voice.speaking else level < gate.threshold() * 0.7
                if (still) { if (quietSince < 0) quietSince = now } else quietSince = -1L
                val long = now - captureStart
                // the voice detector already waited for the voice to stop: a shorter wait is enough
                val endAfter = if (voice != null) 450L else END_SILENCE_MS
                if ((quietSince > 0 && now - quietSince > endAfter && long > 600) || long > MAX_SENTENCE_MS) {
                    capture = null
                    gate.reset()
                    if (long > MAX_SENTENCE_MS) voiceStart.again()
                    rec.end()
                }
                continue
            }
            if (muted || now < quietUntil) { wasQuiet = true; continue }
            if (wasQuiet) { preRoll.take(); gate.reset(); voice?.reset(); voiceStart.again(); wasQuiet = false }   // never send Zol's own voice
            preRoll.add(buf, n)
            val loudEnough = gate.feed(heard, now)
            // a voice starts: the detector says so (noise does not count), or loudness alone when there is none
            val starts = if (voice != null) voiceStart.feed(voice.speaking, heard) else loudEnough
            if (starts) {
                if (captureMode) sentence(now) else onSpeech()
            }
        }
    }

    /** A sentence starts now; the moment before belongs to it. */
    private fun sentence(now: Long) {
        capture = Sound().also {
            val pre = preRoll.take()
            SpeechGate.amplify(pre, pre.size, gain)
            it.add(pre)
            onSentence(it)
        }
        captureStart = now
        quietSince = -1L
    }
}
