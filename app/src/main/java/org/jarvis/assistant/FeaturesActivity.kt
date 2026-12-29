package org.jarvis.assistant

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/**
 * The features screen, apart from the settings: big tiles in groups, each doing one thing at once.
 * Built in code, so it needs no layout file and cannot break the main screen.
 */
class FeaturesActivity : AppCompatActivity() {

    private val d get() = resources.displayMetrics.density
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply { setBackgroundColor(Look.BG); isFillViewport = true }
        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(px(16), px(36), px(16), px(28))
        }
        scroll.addView(list)
        setContentView(scroll)
        pressAsked(intent)
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); pressAsked(intent) }

    /** Opened by voice for one feature: the same as pressing its button. */
    private fun pressAsked(intent: Intent?) {
        val title = intent?.getStringExtra(EXTRA_PRESS) ?: return
        intent.removeExtra(EXTRA_PRESS)
        Features.ALL.firstOrNull { it.title == title }?.let { tile -> list.post { if (!isFinishing) press(tile) } }
    }

    companion object {
        const val EXTRA_PRESS = "press"
        /** This screen is in front, and not the settings. */
        @Volatile var shown = false
    }

    override fun onPause() { shown = false; super.onPause() }

    override fun onResume() {
        super.onResume()
        shown = true
        render()
    }

    private fun px(v: Int) = (v * d).toInt()

    private fun render() {
        list.removeAllViews()
        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(TextView(this).apply {
            text = "ميزات زول"
            textSize = 24f
            setTextColor(Look.INK)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        top.addView(tileView(0, "رجوع", "", Look.CARD) { finish() }, LinearLayout.LayoutParams(px(96), px(56)))
        list.addView(top)
        list.addView(RiverBand(this), LinearLayout.LayoutParams(-1, px(14)).apply { topMargin = px(14) })
        val service = JarvisService.instance
        if (service == null) list.addView(TextView(this).apply {
            text = "خدمة زول مقفولة. اضغط هنا وفعّلها عشان الميزات تشتغل."
            textSize = 16f
            setTextColor(Look.SUN)
            setPadding(0, px(12), 0, 0)
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        for (group in Features.GROUPS) {
            list.addView(TextView(this).apply {
                text = group.title
                textSize = 17f
                setTextColor(Look.RIVER)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                setPadding(0, px(22), 0, px(8))
            })
            for (row in group.tiles.chunked(2)) {
                val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                for ((i, tile) in row.withIndex()) {
                    val on = when (tile.special) {
                        "listen" -> service?.listening == true
                        "head" -> service?.headRunning() == true
                        else -> false
                    }
                    val title = when {
                        tile.special == "listen" -> if (on) "وقّف الاستماع" else "ابدأ الاستماع"
                        tile.special == "head" -> if (on) "وقّف التحكم بالراس" else "التحكم بالراس"
                        else -> tile.title
                    }
                    val color = when {
                        tile.command == "ساعدوني" -> Look.RED
                        on -> Look.RIVER
                        else -> Look.CARD
                    }
                    line.addView(tileView(Look.art(tile.title), title, tile.hint, color) { press(tile) },
                        LinearLayout.LayoutParams(0, px(112), 1f).apply { marginStart = if (i == 0) 0 else px(10) })
                }
                if (row.size == 1) line.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f).apply { marginStart = px(10) })
                list.addView(line, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = px(10) })
            }
        }
    }

    private fun tileView(art: Int, title: String, hint: String, color: Int, click: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = GradientDrawable().apply { setColor(color); cornerRadius = 22 * d; if (color == Look.CARD) setStroke(px(1), Look.LINE) }
        isClickable = true
        isFocusable = true
        contentDescription = "$title. $hint"
        setPadding(px(8), px(8), px(8), px(8))
        if (art != 0) addView(android.widget.ImageView(context).apply {
            setImageResource(art); setColorFilter(if (color == Look.CARD) Look.RIVER else Look.on(color))
        }, LinearLayout.LayoutParams(px(30), px(30)).apply { bottomMargin = px(6) })
        addView(TextView(context).apply { text = title; textSize = 15f; setTextColor(Look.on(color)); gravity = Gravity.CENTER; setTypeface(typeface, android.graphics.Typeface.BOLD) })
        if (hint.isNotEmpty()) addView(TextView(context).apply {
            text = hint; textSize = 12f; setTextColor(if (color == Look.CARD) Look.MUTED else Look.on(color)); gravity = Gravity.CENTER; maxLines = 1
        })
        setOnClickListener { click() }
    }

    private fun press(tile: Features.Tile) {
        if (tile.sub.isNotEmpty()) {
            AlertDialog.Builder(this)
                .setTitle(tile.title)
                .setItems(tile.sub.map { "${it.emoji}  ${it.title}" }.toTypedArray()) { _, i -> press(tile.sub[i]) }
                .setNegativeButton("رجوع", null)
                .show()
            return
        }
        when (tile.special) {
            "wizard", "keepalive", "report", "update", "voice" -> {
                startActivity(Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN, tile.special)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                finish()
                return
            }
        }
        when (tile.special) {
            "widget" -> {
                val m = getSystemService(android.appwidget.AppWidgetManager::class.java)
                val asked = try { m.isRequestPinAppWidgetSupported && m.requestPinAppWidget(android.content.ComponentName(this, ZolWidget::class.java), null, null) } catch (_: Exception) { false }
                if (!asked) Toast.makeText(this, "اضغط مطوّل على الشاشة الرئيسية ← الأدوات ← زول", Toast.LENGTH_LONG).show()
                return
            }
            "assist" -> {
                val screens = listOf(Settings.ACTION_VOICE_INPUT_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS, Settings.ACTION_SETTINGS)
                for (s in screens) try { startActivity(Intent(s)); break } catch (_: Exception) {}
                Toast.makeText(this, "اختار «تطبيق المساعد الرقمي» ← زول", Toast.LENGTH_LONG).show()
                return
            }
        }
        val service = JarvisService.instance ?: run {
            Toast.makeText(this, "فعّل خدمة زول أولاً", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        when (tile.special) {
            "listen" -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                    ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 1)
                else if (service.listening) service.stopListening() else service.startListening()
            }
            "photos" -> {
                val perm = if (android.os.Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
                if (ContextCompat.checkSelfPermission(this, perm) != PackageManager.PERMISSION_GRANTED) ActivityCompat.requestPermissions(this, arrayOf(perm), 4)
                else Toast.makeText(this, "قول: زول ارسل آخر صورة لأمي", Toast.LENGTH_LONG).show()
            }
            "pc" -> {
                val need = if (android.os.Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
                    else emptyArray()
                if (need.any { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED })
                    ActivityCompat.requestPermissions(this, need, 3)
                else Toast.makeText(this, service.startPc(), Toast.LENGTH_LONG).show()
            }
            "dialects" -> {
                Toast.makeText(this, "بشوف لهجات المجتمع…", Toast.LENGTH_SHORT).show()
                service.communityDialects(null) { list ->
                    if (isFinishing) return@communityDialects
                    val names = list.map { it.name + if (it.about.isNotEmpty()) " — ${it.about}" else "" } +
                        listOf("📤 شارك لهجتي مع زول", "🌍 رسّل لهجتي للمجتمع")
                    AlertDialog.Builder(this)
                        .setTitle("لهجات المجتمع")
                        .setItems(names.toTypedArray()) { _, i ->
                            when {
                                i < list.size -> service.installCommunity(list[i])
                                i == list.size -> service.handleText("شارك لهجتي")
                                else -> service.handleText("رسل لهجتي للمجتمع")
                            }
                        }
                        .setNegativeButton("إلغاء", null)
                        .show()
                }
            }
            "offline" -> {
                service.downloadOfflineEar()
                Toast.makeText(this, "التقدم ظاهر في الإشعارات", Toast.LENGTH_LONG).show()
            }
            "mictest" -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                    ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 1)
                else {
                    service.micTest()
                    Toast.makeText(this, "بعد كل صفارة من التلاتة قول: زول كم الساعة", Toast.LENGTH_LONG).show()
                }
            }
            "head" -> {
                if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
                    ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 2)
                else {
                    val msg = if (service.headRunning()) service.stopHead() else service.startHead()
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                }
            }
            else -> if (tile.confirm) AlertDialog.Builder(this)
                .setTitle(tile.title)
                .setMessage("متأكد؟ ${tile.hint}")
                .setPositiveButton("أيوه") { _, _ -> service.handleText(tile.command) }
                .setNegativeButton("لا", null)
                .show()
            else service.handleText(tile.command)
        }
        list.postDelayed({ render() }, 600)
    }
}
