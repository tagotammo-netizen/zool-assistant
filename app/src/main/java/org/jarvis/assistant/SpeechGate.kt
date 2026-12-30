package org.jarvis.assistant

import kotlin.math.sqrt

/**
 * Listening without asking Google all the time. Zol hears the microphone itself and only opens a recognition request
 * when someone starts speaking, so a quiet room makes no requests at all ("too many requests" came from asking
 * again every few seconds in silence). This decides "someone started speaking" from loudness alone: louder than the
 * room's own noise for a moment. Pure logic, tested on the computer.
 */
class SpeechGate(
    private val minLevel: Double = 40.0,      // never trigger on anything quieter (16-bit RMS; some phones give speech at ~80)
    private val ratio: Double = 2.5,          // this many times the room's noise
    private val needMs: Long = 140,           // loud for this long = speech, not a click
) {
    /** The room's noise, learnt while nobody speaks. */
    var noise = 200.0
        private set
    private var loudSince = -1L
    private var armed = true

    fun threshold() = maxOf(minLevel, noise * ratio)

    /** One frame of loudness at time [t] (ms). True once, when speech starts (then again only after a pause). */
    fun feed(level: Double, t: Long): Boolean {
        if (level >= threshold()) {
            if (loudSince < 0) loudSince = t
            val loudFor = t - loudSince
            // loud for many seconds without a break is the room (a fan, a TV), not a person: learn it
            if (loudFor > STEADY_MS) noise = (noise * 0.98 + level / ratio * 1.1 * 0.02).coerceIn(8.0, 4000.0)
            if (armed && loudFor >= needMs) { armed = false; return true }
        } else {
            loudSince = -1L
            armed = true
            // follow the room slowly (a fan turning on), faster when it gets quieter
            noise = if (level < noise) noise * 0.9 + level * 0.1 else noise * 0.995 + level * 0.005
            noise = noise.coerceIn(8.0, 4000.0)
        }
        return false
    }

    fun reset() { loudSince = -1L; armed = true }

    companion object {
        const val STEADY_MS = 4_000L

        /** From the loudness of each 20 ms of a recording: (room noise, speech) as the 20th and 97th percentiles. */
        fun stats(levels: List<Double>): Pair<Double, Double> {
            if (levels.isEmpty()) return 0.0 to 0.0
            val sorted = levels.sorted()
            fun at(q: Double) = sorted[((sorted.size - 1) * q).toInt()]
            return at(0.2) to at(0.97)
        }

        /** How much to amplify a quiet microphone so speech reaches a normal level (about 3000 RMS). */
        fun gainFor(speechPeak: Double) = (3000.0 / maxOf(speechPeak, 60.0)).coerceIn(1.0, 16.0)

        /** Amplify 16-bit little-endian samples in place, without wrapping around (clipped). */
        fun amplify(pcm: ByteArray, length: Int, gain: Double) {
            if (gain <= 1.01) return
            var i = 0
            while (i + 1 < length) {
                val v = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort().toInt()
                val a = (v * gain).toInt().coerceIn(-32768, 32767)
                pcm[i] = (a and 0xFF).toByte()
                pcm[i + 1] = (a shr 8 and 0xFF).toByte()
                i += 2
            }
        }

        /** RMS of 16-bit little-endian samples. */
        fun level(pcm: ByteArray, length: Int): Double {
            var sum = 0.0
            var n = 0
            var i = 0
            while (i + 1 < length) {
                val v = ((pcm[i + 1].toInt() shl 8) or (pcm[i].toInt() and 0xFF)).toShort().toDouble()
                sum += v * v
                n++
                i += 2
            }
            return if (n == 0) 0.0 else sqrt(sum / n)
        }
    }
}

/**
 * When a sentence starts, from the voice detector. The detector's first moment can fall in a gap between two sounds,
 * where the microphone is nearly silent; the sentence then starts at its next sound instead of being missed whole.
 */
class VoiceStart(private val minLevel: Double = 6.0) {
    private var armed = true

    fun feed(speaking: Boolean, level: Double): Boolean {
        if (!speaking) { armed = true; return false }
        if (!armed || level < minLevel) return false
        armed = false
        return true
    }

    /** A sentence was cut because it was long: what is said on belongs to a new one. */
    fun again() { armed = true }
}

/**
 * Tells the person's voice from Zol's own coming back from the speaker, so "وقف" is heard while Zol talks. It learns
 * how loud Zol comes back; a voice clearly louder than that for a quarter of a second is the person.
 */
class BargeIn(private val minLevel: Double = 45.0, private val ratio: Double = 1.8, private val needMs: Long = 240, private val learnMs: Long = 500) {
    private var echo = 0.0
    private var hit = 0.0                                  // how loud the last one was that it took for the person
    private var most = 0.0                                 // the loudest moment of the voice that is being judged
    private var began = -1L
    private var last = 0L
    private var over = 0L

    /** One moment of sound while Zol talks. [voice]: the detector hears a voice, his or the person's. */
    fun feed(level: Double, voice: Boolean, now: Long): Boolean {
        if (began < 0 || now - last > 400) { began = now; over = 0L; most = 0.0 }
        val step = (now - last).coerceIn(0, 60)
        last = now
        val loud = level > maxOf(minLevel, echo * ratio)
        // the first moments only teach it, unless they are far louder than Zol has ever been
        if (now - began < learnMs && !(echo > 0 && level > maxOf(minLevel, echo * ratio * 2))) { echo = maxOf(echo, level); return false }
        if (loud && voice) { over += step; most = maxOf(most, level) }
        else {
            over = maxOf(0L, over - step / 2)
            if (over == 0L) most = 0.0
            if (level > echo) echo += (level - echo) * 0.1 else echo *= 0.9995
        }
        if (over < needMs) return false
        over = 0L
        hit = most
        return true
    }

    /** As quiet as the loudspeaker alone: the person has stopped. */
    fun quiet(level: Double) = level < maxOf(minLevel, echo * 1.25)

    /** It was Zol himself or a noise: that loud is not the person. */
    fun wrong() { echo = maxOf(echo, maxOf(most, hit).coerceAtMost(echo * 3 + 100)); most = 0.0; hit = 0.0 }
}

/**
 * The person's words over a video or a song on the same phone. The video never falls silent, so waiting for silence would
 * send the video's own talk and never end. What is compared is the power of the last 0.4 s with the loud moments of the last
 * 20 s: a voice added to a video lifts it a little, also when the person sits further away, and a passing peak does not.
 * Measured with recorded voices over 40-second scenes, the person 8 dB over the video: heard 87%, about 1.5 mistakes a minute
 * (waiting for a voice much louder than the video's peaks, as before, heard 3%).
 */
class OverMedia(private val endMs: Long = 700, private val mostMs: Long = 8_000) {
    enum class Event { NONE, START, END }
    var open = false
        private set
    /** The voice that began this sentence is far over the video (worth lowering the video for, even if it is a mistake). */
    var clear = false
        private set
    /** Sentences taken over a video, and how many of them were the video itself: for the report. */
    var taken = 0
        private set
    var mistaken = 0
        private set

    private val near = DoubleArray(20)                     // the power of the last 0.4 s
    private var nearAt = 0
    private var nearCount = 0
    private var nearSum = 0.0
    private val past = IntArray(1_000)                     // loudness of the last 20 s, in quarters of a dB
    private var pastAt = 0
    private var pastCount = 0
    private val bins = IntArray(400)
    private val recent = ArrayDeque<Int>()                 // the newest 0.8 s are not yet "the video": they may be the person
    private val during = ArrayList<Int>()                  // heard during a sentence: the video's too, if it was a mistake
    private var line = -1.0
    private var steps = 0
    private var run = 0
    private var from = 0L
    private var last = 0L
    private var quietFrom = -1L
    private var endless = false                            // the last one was cut for its length: first it has to become quiet
    private var careful = 0.0                              // dB more, after mistakes; forgotten slowly
    private var carefulAt = 0L

    /** How loud the video's loud moments are, as the microphone hears them. */
    val level get() = if (line < 0) 0.0 else Math.pow(10.0, line / 20)

    private fun remember(q: Int) {
        if (pastCount == past.size) bins[past[pastAt]]-- else pastCount++
        past[pastAt] = q; bins[q]++; pastAt = (pastAt + 1) % past.size
    }

    private fun loudMoments(): Double {
        var left = pastCount - (pastCount * 0.95).toInt()
        for (i in bins.indices.reversed()) { left -= bins[i]; if (left <= 0) return i / 4.0 }
        return 0.0
    }

    fun feed(level: Double, voice: Boolean, now: Long): Event {
        if (now - last > 400) { nearCount = 0; nearSum = 0.0; nearAt = 0; run = 0; recent.clear() }
        last = now
        val p = level * level
        if (nearCount == near.size) nearSum -= near[nearAt] else nearCount++
        near[nearAt] = p; nearSum += p; nearAt = (nearAt + 1) % near.size
        if (nearCount < near.size) return Event.NONE
        val db = 10 * Math.log10(maxOf(nearSum / near.size, 0.0) + 1)
        val q = (db * 4).toInt().coerceIn(0, bins.size - 1)
        if (!open) {
            recent.addLast(q)
            if (recent.size > 40) remember(recent.removeFirst())
            if (pastCount < 60) return Event.NONE
            if (steps++ % 5 == 0) line = loudMoments()
            if (careful > 0 && now - carefulAt > 120_000) { careful = maxOf(0.0, careful - 1); carefulAt = now }
            val over = db - line
            if (over < MARGIN) endless = false
            run = if (voice && !endless && over > MARGIN + careful && db > FLOOR) run + 1 else maxOf(0, run - 1)
            if (run < 6) return Event.NONE
            run = 0; open = true; clear = over > 7; from = now; quietFrom = -1L; taken++
            during.clear(); during.addAll(recent); recent.clear()
            return Event.START
        }
        during.add(q)
        // the end is looked for in the last moment alone (0.16 s), or it comes late
        var end = 0.0; for (k in 1..8) end += near[Math.floorMod(nearAt - k, near.size)]
        if (10 * Math.log10(end / 8 + 1) < maxOf(line + 1.5, FLOOR) || !voice) { if (quietFrom < 0) quietFrom = now } else quietFrom = -1L
        if (now - from < mostMs && !(quietFrom >= 0 && now - quietFrom >= endMs)) return Event.NONE
        open = false; endless = now - from >= mostMs
        return Event.END
    }

    /** It was the video itself: what was heard then is how the video sounds, and for a while it takes a little more. */
    fun wrong() {
        mistaken++
        during.forEach { remember(it) }; during.clear()
        line = loudMoments()
        careful = minOf(3.0, careful + 1); carefulAt = last
    }

    /** The person did speak: no reason to be more careful. */
    fun right() { careful = 0.0; during.clear() }

    fun close() { open = false }

    private companion object {
        const val MARGIN = 3.0
        const val FLOOR = 33.0                             // as quiet as 45: nothing below it is somebody speaking to the phone
    }
}

/** Keeps the last moments of sound, so the start of a sentence ("زول…") is not lost while a request opens. */
class PreRoll(private val capacity: Int) {
    private val buf = ByteArray(capacity)
    private var pos = 0
    private var filled = 0

    fun add(data: ByteArray, length: Int) {
        for (i in 0 until length) { buf[pos] = data[i]; pos = (pos + 1) % capacity }
        filled = minOf(capacity, filled + length)
    }

    /** Oldest first. */
    fun take(): ByteArray {
        val out = ByteArray(filled)
        val start = (pos - filled + capacity) % capacity
        for (i in 0 until filled) out[i] = buf[(start + i) % capacity]
        filled = 0
        return out
    }
}

/** A download the person can watch: what, how much, how fast, how long left. */
object Downloads {

    enum class State { RUNNING, DONE, FAILED, CANCELLED }

    class Job(val id: String, val title: String) {
        @Volatile var done = 0L
        @Volatile var total = 0L            // 0: not known yet
        @Volatile var item = 0              // for several files: which one (from 1)
        @Volatile var items = 0
        @Volatile var state = State.RUNNING
        @Volatile var error: String? = null
        @Volatile var cancelled = false
        val started = System.currentTimeMillis()
    }

    /** 0..100, or -1 when the size is not known. */
    fun percent(j: Job): Int = when {
        j.state == State.DONE -> 100
        j.items > 1 && j.total <= 0 -> (100 * (j.item - 1) / j.items).coerceIn(0, 99)
        j.total > 0 -> if (j.items > 1) {
            (100.0 * ((j.item - 1) + j.done.toDouble() / j.total) / j.items).toInt().coerceIn(0, 99)
        } else (100 * j.done / j.total).toInt().coerceIn(0, 100)
        else -> -1
    }

    fun mb(bytes: Long) = String.format(java.util.Locale.US, "%.1f", bytes / 1_048_576.0)

    /** "سورة 3 من 42 • 4.2 من 9.8 ميقا • 1.3 ميقا/ث • فاضل 5 ث" */
    fun detail(j: Job, now: Long): String {
        val parts = ArrayList<String>()
        when (j.state) {
            State.DONE -> return "خلص ✓"
            State.FAILED -> return "ما كمل: " + (j.error ?: "مشكلة في النت")
            State.CANCELLED -> return "اتلغى"
            State.RUNNING -> {}
        }
        if (j.items > 1) parts.add("${j.item} من ${j.items}")
        if (j.total > 0) parts.add("${mb(j.done)} من ${mb(j.total)} ميقا") else if (j.done > 0) parts.add("${mb(j.done)} ميقا")
        val secs = (now - j.started) / 1000.0
        if (secs >= 1 && j.done > 0 && j.items <= 1) {
            val speed = j.done / secs
            parts.add("${mb(speed.toLong())} ميقا/ث")
            if (j.total > j.done && speed > 0) {
                val left = ((j.total - j.done) / speed).toLong()
                parts.add("فاضل " + if (left >= 60) "${left / 60} دقيقة" else "$left ث")
            }
        }
        return parts.joinToString(" • ").ifEmpty { "بدأ…" }
    }

    private val listeners = java.util.concurrent.CopyOnWriteArrayList<(Job) -> Unit>()
    private val jobs = java.util.concurrent.ConcurrentHashMap<String, Job>()

    fun listen(l: (Job) -> Unit) { listeners.add(l) }
    fun unlisten(l: (Job) -> Unit) { listeners.remove(l) }

    fun start(id: String, title: String): Job = Job(id, title).also { jobs[id] = it; changed(it) }

    fun running(): List<Job> = jobs.values.filter { it.state == State.RUNNING }

    fun get(id: String) = jobs[id]

    fun cancel(id: String) { jobs[id]?.cancelled = true }

    /** Called often while downloading; listeners decide how often to redraw. */
    fun changed(j: Job) { for (l in listeners) l(j) }

    fun finish(j: Job, state: State, error: String? = null) {
        j.state = state
        j.error = error
        changed(j)
        if (state != State.RUNNING) jobs.remove(j.id)
    }
}


/**
 * The best model for chat from a server's list (OpenAI-style /models), when the chosen one was retired:
 * no speech, safety, image or embedding models; larger general models first.
 */
fun bestChatModel(ids: List<String>): String? {
    val skip = listOf("whisper", "guard", "tts", "embed", "playai", "orpheus", "vision", "image", "audio", "distil", "moderation", "compound")
    val ok = ids.filter { id -> id.isNotBlank() && skip.none { id.contains(it, ignoreCase = true) } }
    val order = listOf("gpt-oss-120b", "llama-4-maverick", "70b", "kimi", "qwen", "llama-4", "llama", "gpt-oss", "gemma", "mistral")
    for (o in order) ok.firstOrNull { it.contains(o, ignoreCase = true) }?.let { return it }
    return ok.firstOrNull()
}

/**
 * Notifications that are not messages but keep coming back (Messenger's "chat heads active", "1 chat"): a sender
 * whose notification comes more than 3 times in 2 minutes is kept quiet for an hour.
 */
class RepeatFilter(private val times: Int = 3, private val windowMs: Long = 120_000, private val quietMs: Long = 3_600_000) {
    private val seen = HashMap<String, MutableList<Long>>()
    private val quietUntil = HashMap<String, Long>()

    /** True when this notification should be read aloud. */
    fun allow(sender: String, now: Long): Boolean {
        if ((quietUntil[sender] ?: 0L) > now) return false
        val list = seen.getOrPut(sender) { ArrayList() }
        list.removeAll { now - it > windowMs }
        list.add(now)
        if (list.size > times) { quietUntil[sender] = now + quietMs; list.clear(); return false }
        return true
    }

    companion object {
        /** Status notifications of chat apps, never a message from a person. */
        fun isStatus(title: String, text: String = ""): Boolean =
            listOf("صور الدردشة", "رؤوس الدردشة", "Chat heads", "chat heads").any { title.contains(it, ignoreCase = true) } ||
                (Commands.normalize(title).filter { it.isLetter() || it == ' ' }.trim().lowercase() in APPS &&
                    Commands.normalize(text).lowercase().replace('ئ', 'ي').let { t -> WORKING.any { it in t } })

        private val APPS = setOf("واتساب", "واتس اب", "واتساب للاعمال", "واتساب الاعمال", "whatsapp", "whatsapp business", "تيليجرام", "telegram", "messenger", "ماسنجر", "مسنجر")

        /** What the app itself is busy with ("جارٍ التحقق من رسائل جديدة"), only when the app and not a person says it. */
        private val WORKING = listOf("التحقق من رسايل", "التحقق من الرسايل", "التحقق من وجود رسايل", "checking for new messages", "checking for messages",
            "النسخ الاحتياطي", "backup in progress", "قد تكون لديك رسايل", "you may have new messages", "جار الاتصال", "connecting")
    }
}
