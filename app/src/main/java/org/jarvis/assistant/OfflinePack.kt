package org.jarvis.assistant

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * The files for listening without internet (Omnilingual ASR 300M, run on the phone by sherpa-onnx), downloaded inside
 * Zol with a progress bar: about 365 MB. The voice detector ships inside Zol and is copied next to them.
 */
object OfflinePack {

    const val MB = 365
    /** The model and its letters, as sherpa-onnx publishes them. */
    val FILES = listOf("model.int8.onnx", "tokens.txt")
    private const val REPO = "https://huggingface.co/csukuangfj/sherpa-onnx-omnilingual-asr-1600-languages-300M-ctc-int8-2025-11-12"

    fun url(file: String) = "$REPO/resolve/main/$file"

    /** What earlier versions downloaded (Whisper, the small thinking model) is not used any more: give the space back. */
    fun removeOld(context: Context) {
        val base = context.getExternalFilesDir(null) ?: return
        for (name in listOf("whisper", "llm")) File(base, name).deleteRecursively()
    }

    /** The voice detector, from inside Zol, where the offline engine looks for it. */
    fun copyDetector(context: Context, dir: File) {
        val target = File(dir, "silero_vad.onnx")
        if (target.length() > 0) return
        try {
            context.assets.open("silero_vad.onnx").use { input -> target.outputStream().use { input.copyTo(it) } }
        } catch (_: Exception) {}
    }

    /**
     * Downloads the model into [dir] (resuming a broken download). [done] gets null when it worked, or what went wrong.
     */
    fun download(context: Context, dir: File, done: (String?) -> Unit) {
        val job = Downloads.start("offline", "الاستماع بدون نت")
        Thread {
            dir.mkdirs()
            copyDetector(context, dir)
            val list = FILES
            job.items = list.size
            var error: String? = null
            for ((i, name) in list.withIndex()) {
                if (job.cancelled) break
                job.item = i + 1
                job.done = 0
                job.total = 0
                val target = File(dir, name)
                if (target.length() > 0) continue
                error = fetch(url(name), target, job)
                if (error != null) break
            }
            val ok = error == null && !job.cancelled && list.all { File(dir, it).length() > 0 }
            Downloads.finish(job, when { ok -> Downloads.State.DONE; job.cancelled -> Downloads.State.CANCELLED; else -> Downloads.State.FAILED }, error)
            done(if (ok) null else error ?: "اتلغى")
        }.start()
    }

    /** One file, carrying on from where a broken download stopped. Null when it worked. */
    fun fetch(address: String, target: File, job: Downloads.Job): String? {
        val part = File(target.path + ".part")
        return try {
            var url = URL(address)
            var con: HttpURLConnection
            var hops = 0
            while (true) {
                con = url.openConnection() as HttpURLConnection
                con.instanceFollowRedirects = false
                con.connectTimeout = 15_000
                con.readTimeout = 60_000
                if (part.length() > 0) con.setRequestProperty("Range", "bytes=${part.length()}-")
                val code = con.responseCode
                if (code in 300..399 && hops++ < 6) {
                    url = URL(url, con.getHeaderField("Location"))
                    con.disconnect()
                    continue
                }
                break
            }
            val code = con.responseCode
            if (code == 416 && part.length() > 0) {          // the piece kept from before is already the whole file (or spoilt)
                con.disconnect()
                part.delete()
                return fetch(address, target, job)
            }
            if (code !in 200..299) { con.disconnect(); return "الخادم رد بـ $code" }
            val resumed = code == 206
            if (!resumed) part.delete()
            job.done = if (resumed) part.length() else 0
            job.total = (if (resumed) part.length() else 0) + con.contentLengthLong.coerceAtLeast(0)
            con.inputStream.use { input -> java.io.FileOutputStream(part, resumed).use { out -> UpdateManager.copy(input, out, job) } }
            con.disconnect()
            if (job.cancelled) return "اتلغى"
            if (job.total > 0 && part.length() < job.total) return "النت قطع في النص. جرّب تاني وبكمّل من وين وقف."
            if (!part.renameTo(target)) return "ما قدرت أحفظ الملف"
            null
        } catch (e: Exception) {
            "مشكلة في النت (${e.message ?: "انقطع"}). جرّب تاني وبكمّل من وين وقف."
        }
    }
}
