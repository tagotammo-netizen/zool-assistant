package org.jarvis.assistant

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import java.util.concurrent.LinkedBlockingQueue

/** Plays the live conversation's voice (24 kHz) as it comes, and says when it is being heard. */
class TalkVoice(speed: Float = 1f) {
    private val queue = LinkedBlockingQueue<ByteArray>()
    private val rate = speed
    @Volatile private var closed = false
    @Volatile private var endsAt = 0L
    @Volatile private var writing = false
    @Volatile private var cut = 0                          // what was being written when it was hushed is dropped
    @Volatile private var heldAt = 0L
    private val track: AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setBufferSizeInBytes(maxOf(AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT), RATE))
        .build()

    /** The room still hears it a moment after the last sound. */
    val playing get() = held || writing || queue.isNotEmpty() || SystemClock.elapsedRealtime() < endsAt + 350
    /** Stopped for a moment: someone spoke over it. */
    val held get() = heldAt != 0L

    init {
        if (speed != 1f) try { track.playbackParams = track.playbackParams.setSpeed(speed) } catch (_: Exception) {}
        track.play()
        Thread({
            while (!closed) {
                val pcm = try { queue.take() } catch (_: InterruptedException) { break }
                if (closed || pcm.isEmpty()) continue
                val mine = cut
                writing = true
                var at = 0
                while (at < pcm.size && !closed && mine == cut) {         // in short pieces, so a stop is a stop
                    if (held) { SystemClock.sleep(20); continue }
                    val n = minOf(SLICE, pcm.size - at)
                    endsAt = maxOf(endsAt, SystemClock.elapsedRealtime()) + (n * 1000L / (RATE * 2) / rate).toLong()
                    try { track.write(pcm, at, n) } catch (_: Exception) {}
                    at += n
                }
                if (mine != cut) endsAt = 0L
                writing = false
            }
            try { track.release() } catch (_: Exception) {}
        }, "zol-talk-voice").start()
    }

    fun play(pcm: ByteArray) { if (!closed) queue.offer(pcm) }

    fun hold() { if (heldAt == 0L) { heldAt = SystemClock.elapsedRealtime(); try { track.pause() } catch (_: Exception) {} } }

    fun goOn() {
        val since = heldAt
        if (since == 0L) return
        if (endsAt > since) endsAt += SystemClock.elapsedRealtime() - since
        heldAt = 0L
        try { track.play() } catch (_: Exception) {}
    }

    fun hush() {
        cut++
        heldAt = 0L
        queue.clear()
        endsAt = 0L
        try { track.pause(); track.flush(); track.play() } catch (_: Exception) {}
    }

    fun close() { closed = true; queue.clear(); try { track.pause() } catch (_: Exception) {}; queue.offer(ByteArray(0)) }

    private companion object { const val RATE = 24_000; const val SLICE = 4_800 }
}
