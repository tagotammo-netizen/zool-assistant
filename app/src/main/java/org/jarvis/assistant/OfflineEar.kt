package org.jarvis.assistant

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineOmnilingualAsrCtcModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.io.File

/**
 * Listening without internet: a small voice detector (Silero VAD) cuts out what was said and Meta's Omnilingual ASR
 * (300M, through the sherpa-onnx library) turns it into text. Nothing leaves the phone. It needs about 800 MB of
 * memory while it is loaded, so [release] it when the internet is back. The files come from [OfflinePack].
 */
class OfflineEar(private val context: Context) {

    private val rate = 16000
    private val ui = Handler(Looper.getMainLooper())
    private var recognizer: OfflineRecognizer? = null
    private var vad: Vad? = null

    @Volatile private var cancelled = false
    /** [release] was asked while a round was still using the models: it is done when that round ends. */
    @Volatile private var releaseAfterRound = false
    @Volatile var running = false
        private set

    /** The folder the model files are downloaded to. */
    fun dir(): File = File(context.getExternalFilesDir(null), "offline_ear").apply { mkdirs() }

    /** Names of the files still missing; empty means ready. */
    fun missing(): List<String> {
        return (OfflinePack.FILES + "silero_vad.onnx").filter { File(dir(), it).length() == 0L }
    }

    /** Loads the models (a few seconds the first time). Returns an error text, or null when ready. */
    private fun load(): String? {
        if (recognizer != null && vad != null) return null
        freeModels()
        val absent = missing()
        if (absent.isNotEmpty()) return "ملفات ناقصة: " + absent.joinToString("، ")
        recognizer = OfflineRecognizer(
            config = OfflineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = rate, featureDim = 80),
                modelConfig = OfflineModelConfig(
                    omnilingual = OfflineOmnilingualAsrCtcModelConfig(model = File(dir(), OfflinePack.FILES[0]).absolutePath),
                    tokens = File(dir(), OfflinePack.FILES[1]).absolutePath, numThreads = 4, provider = "cpu",
                ),
                decodingMethod = "greedy_search",
            ),
        )
        vad = Vad(
            config = VadModelConfig(
                sileroVadModelConfig = SileroVadModelConfig(
                    model = File(dir(), "silero_vad.onnx").absolutePath,
                    threshold = 0.5f, minSilenceDuration = 0.6f, minSpeechDuration = 0.25f,
                    windowSize = 512, maxSpeechDuration = 8f,
                ),
                sampleRate = rate, numThreads = 1, provider = "cpu",
            ),
        )
        return null
    }

    /** Frees the models. While a round is listening it only cancels it; the models are freed when it ends. */
    fun release() {
        if (running) { cancelled = true; releaseAfterRound = true; return }
        freeModels()
    }

    private fun freeModels() {
        releaseAfterRound = false
        try { recognizer?.release() } catch (_: Throwable) {}
        try { vad?.release() } catch (_: Throwable) {}
        recognizer = null
        vad = null
    }

    fun cancel() { cancelled = true }

    /**
     * Listens until something is said (or about 9 s of silence), then calls exactly one of the callbacks on the main thread:
     * [onText] with the sentence, [onNothing] when nothing was said, [onError] when this engine cannot work.
     */
    @SuppressLint("MissingPermission")
    fun listen(onText: (String) -> Unit, onNothing: () -> Unit, onError: (String) -> Unit) {
        if (running) return
        cancelled = false
        running = true
        Thread {
            var record: AudioRecord? = null
            var text: String? = null
            var failure: String? = null
            try {
                failure = load()
                if (failure == null) {
                    val minBuffer = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                    record = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION, rate,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuffer, rate),
                    )
                    if (record.state != AudioRecord.STATE_INITIALIZED) {
                        failure = "تعذر فتح الميكروفون"
                    } else {
                        record.startRecording()
                        val v = vad!!
                        v.reset()
                        val buffer = ShortArray(1600)                   // 100 ms
                        val started = System.currentTimeMillis()
                        while (!cancelled) {
                            val n = record.read(buffer, 0, buffer.size)
                            if (n < 0) { failure = "خطأ في قراءة الميكروفون ($n)"; break }
                            if (n == 0) continue
                            v.acceptWaveform(FloatArray(n) { buffer[it] / 32768f })
                            if (!v.empty()) {
                                val segment = v.front()
                                v.pop()
                                text = transcribe(segment.samples)
                                break
                            }
                            if (!v.isSpeechDetected() && System.currentTimeMillis() - started > 9_000) break
                        }
                    }
                }
            } catch (t: Throwable) {                                    // includes UnsatisfiedLinkError: native libraries missing
                failure = t.javaClass.simpleName + ": " + (t.message ?: "")
            } finally {
                try { record?.stop() } catch (_: Throwable) {}
                try { record?.release() } catch (_: Throwable) {}
                if (releaseAfterRound) freeModels()
                running = false
            }
            val result = text
            val error = failure
            ui.post {
                when {
                    cancelled -> {}
                    error != null -> onError(error)
                    result.isNullOrBlank() -> onNothing()
                    else -> onText(result)
                }
            }
        }.start()
    }

    private fun transcribe(samples: FloatArray): String {
        val r = recognizer ?: return ""
        val stream = r.createStream()
        try {
            // a sound under a second is filled with silence: the model refuses very short ones
            stream.acceptWaveform(if (samples.size < rate) samples.copyOf(rate) else samples, rate)
            r.decode(stream)
            return r.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }
}
