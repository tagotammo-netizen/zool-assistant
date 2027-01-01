package org.jarvis.assistant

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * The card that comes up from "اسأل زول" in the menu of marked text, in any app. Nothing leaves the phone by opening it:
 * the words go to the smart service only when the person presses, or says, one of the buttons that need it.
 */
class AskTextActivity : AppCompatActivity() {

    companion object { @Volatile var current: AskTextActivity? = null }

    private val d get() = resources.displayMetrics.density
    private fun px(v: Int) = (v * d).toInt()
    private var words = ""
    private var editable = false
    private var ask = 0
    private var fixed: String? = null
    internal var result: String? = null
        private set
    internal var replaced: String? = null
        private set
    private lateinit var out: TextView
    private lateinit var after: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        words = AskText.clean(intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty())
        editable = intent?.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false) == false
        if (words.isEmpty()) { finish(); return }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_RTL; isClickable = true
            background = GradientDrawable().apply { setColor(Look.BG); cornerRadii = FloatArray(8) { if (it < 4) 26 * d else 0f } }
            setPadding(px(18), px(18), px(18), px(14))
        }
        card.addView(label("اسأل زول", 20f, Look.RIVER).apply { typeface = android.graphics.Typeface.create(typeface, android.graphics.Typeface.BOLD) })
        card.addView(label(words, 16f, Look.MUTED).apply { maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(0, px(4), 0, px(10)) })
        row(card, AskText.Act.READ, AskText.Act.EXPLAIN)
        row(card, AskText.Act.TRANSLATE, AskText.Act.SHORTEN)
        if (editable) row(card, AskText.Act.FIX)
        out = label("الشرح والترجمة بيرسلوا النص المحدد لخدمة الذكاء.", 17f, Look.INK).apply { setPadding(0, px(10), 0, px(6)); setTextIsSelectable(true) }
        card.addView(ScrollView(this).apply { addView(out) }, LinearLayout.LayoutParams(-1, 0, 1f))
        after = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        card.addView(after)
        row(card, AskText.Act.CLOSE)

        val root = FrameLayout(this).apply { setOnClickListener { finish() }; contentDescription = null }
        root.addView(card, FrameLayout.LayoutParams(-1, (resources.displayMetrics.heightPixels * 0.68f).toInt(), Gravity.BOTTOM))
        root.setOnApplyWindowInsetsListener { _, insets ->
            val bottom = if (Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.systemBars()).bottom else @Suppress("DEPRECATION") insets.systemWindowInsetBottom
            card.setPadding(px(18), px(18), px(18), px(14) + bottom); insets
        }
        setContentView(root)
    }

    override fun onResume() { super.onResume(); current = this }
    override fun onPause() { if (current === this) current = null; super.onPause() }
    override fun onDestroy() { ask++; if (isFinishing) JarvisService.instance?.quietReading(); super.onDestroy() }

    private fun label(text: String, size: Float, color: Int) = TextView(this).apply { this.text = text; textSize = size; setTextColor(color); textDirection = View.TEXT_DIRECTION_ANY_RTL }

    private fun row(to: LinearLayout, vararg acts: AskText.Act) {
        val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (a in acts) {
            val ground = when (a) { AskText.Act.CLOSE, AskText.Act.COPY, AskText.Act.STOP -> Look.SAND; AskText.Act.REPLACE -> Look.SUN; else -> Look.RIVER }
            line.addView(Button(this).apply {
                text = a.title; textSize = 17f; isAllCaps = false; setTextColor(Look.on(ground)); stateListAnimator = null
                background = GradientDrawable().apply { setColor(ground); cornerRadius = 18 * d }
                setOnClickListener { act(a) }
            }, LinearLayout.LayoutParams(0, px(56), 1f).apply { setMargins(px(4), px(4), px(4), px(4)) })
        }
        to.addView(line)
    }

    /** A sentence Zol heard while the card is up. True when it was one of the card's own words. */
    fun said(text: String): Boolean {
        val a = AskText.heard(text) ?: return false
        if (a == AskText.Act.FIX && !editable) return false
        if (a == AskText.Act.REPLACE && (fixed == null || !editable)) return false
        act(a); return true
    }

    private fun act(a: AskText.Act) {
        val zol = JarvisService.instance
        when (a) {
            AskText.Act.CLOSE -> { finish(); return }
            AskText.Act.STOP -> { zol?.quietReading(); return }
            AskText.Act.COPY -> {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Zol", result ?: words))
                zol?.readAloud("نسختو."); return
            }
            AskText.Act.REPLACE -> {
                val now = fixed ?: return
                replaced = now
                setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, now)); finish(); return
            }
            else -> {}
        }
        if (zol == null) { show("خدمة زول مقفولة. افتح زول وشغّلها من إمكانية الوصول، وجرّب تاني.", false); return }
        val (text, short) = AskText.cut(words)
        val note = if (short) "النص طويل، أخدت أوله بس.\n\n" else ""
        val mine = ++ask
        fixed = null
        if (a == AskText.Act.READ) { result = null; show(note + text, false); zol.readAloud(text); return }
        zol.quietReading()
        show("لحظة…", false)
        zol.askAbout(AskText.system(a, text), text) { answer, why ->
            if (mine != ask || isFinishing) return@askAbout
            if (answer.isEmpty()) { show(why, false); zol.readAloud(why); return@askAbout }
            result = answer
            if (a == AskText.Act.FIX) fixed = answer
            show(note + answer, true)
            zol.readAloud(answer)
        }
    }

    private fun show(text: String, answered: Boolean) {
        out.text = text
        after.removeAllViews()
        after.visibility = if (answered) View.VISIBLE else View.GONE
        if (answered) { if (fixed != null && editable) row(after, AskText.Act.REPLACE, AskText.Act.COPY) else row(after, AskText.Act.COPY, AskText.Act.STOP) }
    }
}
