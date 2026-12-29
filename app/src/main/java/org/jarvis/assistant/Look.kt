package org.jarvis.assistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import kotlin.math.sin

/** The colours of "المقرن" for the screens built in code; the same as in res/values/colors.xml. */
object Look {
    const val BG = 0xFFE8F0E3.toInt()
    const val CARD = 0xFFFFFFFF.toInt()
    const val SAND = 0xFFF3E8D0.toInt()
    const val RIVER = 0xFF0D5F63.toInt()               // the Blue Nile
    const val SILT = 0xFFCDAA70.toInt()                // the White Nile
    const val SUN = 0xFFC9441F.toInt()
    const val INK = 0xFF12302C.toInt()
    const val MUTED = 0xFF47615A.toInt()
    const val LINE = 0xFFC3D3BF.toInt()
    const val RED = 0xFFB3131F.toInt()
    const val GREEN = 0xFF1B6E45.toInt()

    /** Text that can be read on [ground]. */
    fun on(ground: Int): Int = if (Water.luminance(ground) > 0.3 || (ground ushr 24) < 0x80) INK else 0xFFFFFFFF.toInt()

    fun art(title: String): Int = when (title) {
        "الاستماع" -> R.drawable.art_ear
        "محادثة حية" -> R.drawable.art_talk
        "الرسائل" -> R.drawable.art_mail
        "الكلام بدالك" -> R.drawable.art_board
        "ترجمة وكتابة الكلام" -> R.drawable.art_globe
        "أبلغ المرافق" -> R.drawable.art_call
        "طوارئ" -> R.drawable.art_sos
        "التحكم بالراس" -> R.drawable.art_face
        "التحكم بالعيون" -> R.drawable.art_eye
        "الكتابة بالراس" -> R.drawable.art_keys
        "الأرقام" -> R.drawable.art_num
        "الشاشة" -> R.drawable.art_screen
        "التلفزيون والكمبيوتر" -> R.drawable.art_tv
        "القرآن" -> R.drawable.art_book
        "الصلاة والقبلة" -> R.drawable.art_dome
        "الأذكار" -> R.drawable.art_beads
        "تذكيراتي" -> R.drawable.art_bell
        "الساعة كم" -> R.drawable.art_clock
        "البطارية" -> R.drawable.art_battery
        "وين التلفون؟" -> R.drawable.art_pin
        "وقّف كل حاجة" -> R.drawable.art_stop
        "علّم زول" -> R.drawable.art_cap
        "السمع والصوت" -> R.drawable.art_sound
        "الإعداد والصيانة" -> R.drawable.art_tools
        else -> 0
    }
}

/** The two Niles meeting, with the microphone as the island between them. Drawn once for its size, not animated. */
class RiverView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND }
    private val left = Path()
    private val lines = ArrayList<Triple<Path, Int, Float>>()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        lines.clear(); left.reset()
        if (w == 0 || h == 0) return
        val wd = w / d; val hd = h / d; val cx = wd / 2; val cy = hd / 2
        left.moveTo(0f, 0f)
        var y = 0f
        while (y < hd + 4) { left.lineTo((cx + Water.meander(y)) * d, y * d); y += 4 }
        left.lineTo(0f, h.toFloat()); left.close()
        for (side in intArrayOf(-1, 1)) {
            var c = STEP * 0.35f; var i = 0
            while (c < cx + 12) {
                val p = Path(); var yy = -4f
                while (yy < hd + 8) {
                    val x = (cx + Water.meander(yy) + side * Water.around(c + 0.9f * sin(yy / 26 + i), yy - cy, ISLAND, wd)) * d
                    if (p.isEmpty) p.moveTo(x, yy * d) else p.lineTo(x, yy * d)
                    yy += 5
                }
                lines.add(Triple(p, (if (side < 0) BLUE else WHITE)[i % 3], (if (i % 3 == 2) 2.8f else 1.9f) * d))
                c += STEP; i++
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        fill.color = Look.SILT; canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)
        fill.color = Look.RIVER; canvas.drawPath(left, fill)
        for ((p, c, w) in lines) { line.color = c; line.strokeWidth = w; canvas.drawPath(p, line) }
    }

    private companion object {
        const val STEP = 8.5f
        const val ISLAND = 74f
        val BLUE = intArrayOf(0xFF1D8281.toInt(), 0xFF2FA09A.toInt(), 0xFF0A4C52.toInt())
        val WHITE = intArrayOf(0xFFE2C893.toInt(), 0xFFB78F52.toInt(), 0xFFEFDDB4.toInt())
    }
}

/** A thin band of the same two waters, under a title. */
class RiverBand(context: Context) : View(context) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    private fun wave(base: Float) { path.reset(); var x = 0f; while (x <= width + 6 * d) { val y = base + 2.4f * d * sin(x / d / 15); if (path.isEmpty) path.moveTo(x, y) else path.lineTo(x, y); x += 5 * d } }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        canvas.clipPath(Path().apply { addRoundRect(0f, 0f, width.toFloat(), h, h / 2, h / 2, Path.Direction.CW) })
        canvas.drawColor(Look.SILT)
        paint.style = Paint.Style.FILL; paint.color = Look.RIVER
        wave(h / 2); path.lineTo(width + 6 * d, 0f); path.lineTo(0f, 0f); path.close(); canvas.drawPath(path, paint)
        paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.3f * d
        paint.color = 0xFF2FA09A.toInt(); wave(h * 0.2f); canvas.drawPath(path, paint)
        paint.color = 0xFFEFDDB4.toInt(); wave(h * 0.82f); canvas.drawPath(path, paint)
    }
}
