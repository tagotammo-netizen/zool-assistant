package org.jarvis.assistant

import java.time.ZoneId

/**
 * Things done straight away, without looking for buttons and without the internet's cleverness: a page of the phone's
 * settings, a place on the map, an app in the store, the text in a field, the time elsewhere, and measures.
 * Only the words are understood here; [JarvisService] does them. Nothing here is Android's, so all of it is tested on a computer.
 */
object Direct {

    /** A page of the phone's settings. [strong]: known without the word "إعدادات". [toggle]: the page has one switch Zol may press. */
    enum class Page(val action: String, val spoken: String, val strong: Boolean, val toggle: Boolean, vararg val names: String) {
        WIFI("android.settings.WIFI_SETTINGS", "الواي فاي", true, true, "واي فاي", "وايفاي", "واي فاى", "الوايرلس", "wlan", "wifi", "wi fi"),
        BLUETOOTH("android.settings.BLUETOOTH_SETTINGS", "البلوتوث", true, true, "بلوتوث", "بلوتوس", "بلوتوز", "bluetooth"),
        AIRPLANE("android.settings.AIRPLANE_MODE_SETTINGS", "وضع الطيران", true, true, "وضع الطيران", "نمط الطيران", "وضع الطائره", "airplane mode", "aeroplane mode", "flight mode"),
        DND("android.settings.ZEN_MODE_SETTINGS", "وضع عدم الإزعاج", true, false, "عدم الازعاج", "وضع عدم الازعاج", "ممنوع الازعاج", "do not disturb"),
        DATA("android.settings.NETWORK_OPERATOR_SETTINGS", "بيانات الشبكة", true, true, "بيانات", "بيانات الشبكه", "بيانات الهاتف", "بيانات التلفون", "بيانات الجوال", "استهلاك البيانات", "mobile data"),
        HOTSPOT("android.settings.TETHER_SETTINGS", "نقطة الاتصال", true, true, "نقطه الاتصال", "نقطه اتصال", "هوت سبوت", "هوتسبوت", "hotspot"),
        SAVER("android.settings.BATTERY_SAVER_SETTINGS", "توفير البطارية", true, true, "توفير البطاريه", "موفر البطاريه", "توفير الطاقه", "موفر الطاقه", "battery saver", "power saving"),
        DARK("android.settings.DARK_THEME_SETTINGS", "الوضع الداكن", true, true, "الوضع الداكن", "الوضع المظلم", "الثيم الداكن", "المظهر الداكن", "المظهر الغامق", "dark theme", "dark mode"),
        LOCATION("android.settings.LOCATION_SOURCE_SETTINGS", "تحديد الموقع", true, true, "موقع", "تحديد الموقع", "gps", "جي بي اس", "استخدام الموقع", "location"),
        DISPLAY("android.settings.DISPLAY_SETTINGS", "الشاشة", false, false, "شاشه", "عرض", "اضاءه", "سطوع", "display"),
        SOUND("android.settings.SOUND_SETTINGS", "الصوت", false, false, "صوت", "رنه", "رنين", "اصوات", "sound"),
        BATTERY("android.intent.action.POWER_USAGE_SUMMARY", "البطارية", false, false, "بطاريه", "شحن", "battery"),
        STORAGE("android.settings.INTERNAL_STORAGE_SETTINGS", "التخزين", false, false, "تخزين", "مساحه", "ذاكره", "storage"),
        LANGUAGE("android.settings.LOCALE_SETTINGS", "اللغة", false, false, "لغه", "لغات", "language"),
        KEYBOARD("android.settings.INPUT_METHOD_SETTINGS", "لوحة المفاتيح", false, false, "لوحه مفاتيح", "لوحه المفاتيح", "كيبورد", "keyboard"),
        DATE("android.settings.DATE_SETTINGS", "التاريخ والوقت", false, false, "تاريخ", "وقت", "ساعه", "تاريخ والوقت", "وقت والتاريخ", "date"),
        ACCESS("android.settings.ACCESSIBILITY_SETTINGS", "إمكانية الوصول", false, false, "امكانيه الوصول", "امكانيه وصول", "تسهيلات", "accessibility"),
        SECURITY("android.settings.SECURITY_SETTINGS", "الأمان", false, false, "امان", "حمايه", "قفل الشاشه", "بصمه", "security"),
        PRIVACY("android.settings.PRIVACY_SETTINGS", "الخصوصية", false, false, "خصوصيه", "privacy"),
        APPS("android.settings.APPLICATION_SETTINGS", "التطبيقات", false, false, "تطبيقات", "برامج", "apps"),
        NOTIFS("android.settings.ALL_APPS_NOTIFICATION_SETTINGS", "الإشعارات", false, false, "اشعارات", "تنبيهات", "notifications"),
        NFC("android.settings.NFC_SETTINGS", "NFC", false, false, "nfc", "ان اف سي"),
        ACCOUNTS("android.settings.SYNC_SETTINGS", "الحسابات", false, false, "حسابات", "accounts"),
        SIM("android.settings.WIRELESS_SETTINGS", "الشبكة", false, false, "شبكه", "شبكات", "شريحه", "شرايح", "network"),
        ABOUT("android.settings.DEVICE_INFO_SETTINGS", "معلومات الهاتف", false, false, "معلومات التلفون", "معلومات الهاتف", "حول الهاتف", "حول التلفون", "عن التلفون", "about phone"),
    }

    private fun n(s: String) = Commands.normalize(s).replace('ئ', 'ي').replace('ؤ', 'و').split(' ').filter { it.isNotEmpty() }

    private val LEAD = setOf("ممكن", "لو", "سمحت", "من", "فضلك", "يا", "ياخ", "ياخي", "داير", "دايره", "عايز", "عاوز", "هسي", "هسه", "يلا", "بالله", "عليك", "الله", "زول", "طيب", "please")
    private val TAIL = setOf("ياخ", "ياخي", "هسي", "هسه", "سريع", "بالله", "لو", "سمحت", "please")
    private val OPEN = setOf("افتح", "وريني", "ورني", "جيب", "خش", "ادخل", "امشي", "اعرض", "شوف", "open", "show")
    private val ON = setOf("شغل", "فعل", "ولع", "شغلي", "enable")
    private val OFF = setOf("اقفل", "قفل", "وقف", "اوقف", "طفي", "اطفي", "سكر", "الغ", "الغي", "عطل", "disable")
    private val APP = setOf("تطبيق", "برنامج", "ابلكيشن", "app")

    private fun List<String>.after(vararg heads: String): List<String>? {
        for (h in heads.sortedByDescending { it.length }) { val w = h.split(' '); if (size > w.size && take(w.size) == w) return drop(w.size) }
        return null
    }

    /** [apps]: is this the plain name of an app everyone has ("واتساب")? Then "وديني للواتساب" is no place. */
    fun of(text: String, app: (String) -> Boolean = { false }): Cmd? {
        val w = n(text).dropWhile { it in LEAD }.dropLastWhile { it in TAIL }
        if (w.isEmpty() || w.size > 14) return null
        val t = w.joinToString(" ")
        when (t) {
            "انسخ", "انسخ الكلام", "انسخ النص", "انسخ ده", "انسخ دا", "انسخ الكل", "انسخ الكلام كلو", "copy", "copy all" -> return Cmd.Edit("copy")
            "الصق", "الصقو", "لصق", "الصق هنا", "الصق الكلام", "الصق النص", "paste" -> return Cmd.Edit("paste")
            "قص", "قص الكلام", "قص النص", "cut" -> return Cmd.Edit("cut")
            "حدد الكل", "ظلل الكل", "اختار الكل", "حدد الكلام", "حدد الكلام كلو", "select all" -> return Cmd.Edit("all")
            "تراجع", "رجع الكلام", "رجع الكلام المسحتو", "ارجع الكلام المسحتو", "رجع المسحتو", "رجع الكتابه", "undo" -> return Cmd.Edit("undo")
            "اقفل كل التطبيقات", "قفل كل التطبيقات", "اقفل التطبيقات كلها", "قفل التطبيقات كلها", "اقفل التطبيقات", "قفل التطبيقات", "اقفل التطبيقات المفتوحه",
            "قفل التطبيقات المفتوحه", "اقفل كل البرامج", "قفل كل البرامج", "نظف الخلفيه", "close all apps" -> return Cmd.CloseAll
            "الاعدادات السريعه", "افتح الاعدادات السريعه", "وريني الاعدادات السريعه", "quick settings" -> return Cmd.Global("quick")
            "كل التطبيقات", "وريني التطبيقات", "وريني كل التطبيقات", "افتح درج التطبيقات", "درج التطبيقات", "افتح قايمه التطبيقات", "قايمه التطبيقات", "all apps", "app drawer" -> return Cmd.Global("apps")
        }
        return ringerOf(w) ?: convertOf(w) ?: worldOf(w) ?: storageOf(w) ?: storeOf(w) ?: findOf(w) ?: placeOf(w, app) ?: pageOf(w)
    }

    // ------------------------------------------------------------------ how the phone rings

    private val SILENT = setOf("الصامت", "صامت", "سايلنت", "silent")
    private val SHAKE = setOf("اهتزاز", "الاهتزاز", "هزاز", "الهزاز", "vibrate", "vibration")
    private val LOUD = setOf("العام", "عام", "الرنين", "رنان", "normal", "general")
    private val PHONE = setOf("التلفون", "تلفون", "الهاتف", "الجوال", "الموبايل", "phone", "the")
    private val PUT = setOf("حط", "خلي", "حول", "رجع", "ارجع", "خليهو", "حطو", "ادخل", "put", "set", "make", "turn", "switch")
    private val MODE = setOf("الوضع", "وضع", "وضعيه", "علي", "في", "الي", "لل", "ل", "mode", "on", "to", "صوت")

    /** "فعّل الوضع الصامت", "التلفون هزاز", "الوضع العام": the ringtone, not the sound of videos ("سكت الصوت"). Every word must belong to it. */
    private fun ringerOf(words: List<String>): Cmd? {
        val w = words.map { if (it.startsWith("لل") && it.length > 3) "ال" + it.drop(2) else it }
        if (w == listOf("سكت", "التلفون") || w == listOf("سكت", "الرنين") || w == listOf("اقفل", "الرنين") || w == listOf("اكتم", "الرنين")) return Cmd.Ringer("silent")
        if (w.size == 3 && w[1] == "صوت" && w[2] in setOf("الرنين", "الرنه", "التلفون", "النغمه")) when (w[0]) {
            "علي", "ارفع", "زيد", "زود" -> return Cmd.Ringer("up")
            "وطي", "نزل", "نقص", "اخفض" -> return Cmd.Ringer("down")
        }
        val kind = w.filter { it in SILENT || it in SHAKE || it in LOUD }
        if (kind.size != 1 || w.any { it !in kind && it !in PHONE && it !in PUT && it !in MODE && it !in ON && it !in OFF && it !in OPEN }) return null
        val off = w.any { it in OFF }
        return when (kind[0]) {
            in SILENT, in SHAKE -> if (off) Cmd.Ringer("normal") else if (w.size == 1 && kind[0] == "الصامت") null else if (kind[0] in SILENT) Cmd.Ringer("silent") else Cmd.Ringer("vibrate")
            else -> if (off || w.size == 1 || (w.size == 2 && w[0] == "صوت")) null else Cmd.Ringer("normal")
        }
    }

    // ------------------------------------------------------------------ settings

    private fun pageOf(w: List<String>): Cmd? {
        var r = w
        val on = when (r[0]) { in ON -> true; in OFF -> false; else -> null }
        if (on != null || r[0] in OPEN) r = r.drop(1).dropWhile { it in setOf("لي", "علي", "في") }
        val settings = r.firstOrNull() in setOf("اعدادات", "ضبط", "الاعدادات", "settings")
        if (settings) r = r.drop(1).dropWhile { it in setOf("بتاع", "بتاعت", "حق", "حقت", "في") }
        if (r.isEmpty()) return null
        val name = r.joinToString(" ").removePrefix("ال").replace(" ال", " ")
        val page = Page.entries.firstOrNull { p -> (settings || (p.strong && name != "موقع" && name != "location")) && p.names.any { it.removePrefix("ال").replace(" ال", " ") == name } } ?: return null
        // "افتح الواي فاي" is "turn it on" as people say it; its page is "افتح إعدادات الواي فاي"
        return Cmd.Page(page, if (settings) null else on ?: if (w[0] == "افتح" && page.toggle) true else null)
    }

    // ------------------------------------------------------------------ the map and the store

    private val NO_PLACE = setOf("الرييسيه", "البيت", "ورا", "قدام", "فوق", "تحت", "الشاشه", "الاعدادات", "الصفحه", "هناك", "هنا", "السابق")

    private fun placeOf(w: List<String>, app: (String) -> Boolean): Cmd? {
        (w.after("وين اقرب", "اقرب", "وريني اقرب", "فتش لي اقرب", "فتش لي عن اقرب", "دلني علي اقرب", "وديني لاقرب", "وديني اقرب", "nearest", "where is the nearest"))
            ?.let { return Cmd.Map(it.joinToString(" "), near = true) }
        w.after("الطريق ل", "الطريق الي", "وريني الطريق ل", "وريني الطريق الي", "كيف امشي ل", "كيف اصل ل", "افتح الخريطه علي", "الخريطه علي", "وريني في الخريطه", "فتش في الخريطه عن",
            "ابحث في الخريطه عن", "navigate to", "directions to")?.let { return Cmd.Map(it.joinToString(" "), near = "خريطه" in w.joinToString(" ")) }
        if (w.size >= 2 && (w.take(2) == listOf("كيف", "امشي") || w.take(2) == listOf("كيف", "اصل") || w[0] == "الطريق" || w.take(2) == listOf("وريني", "الطريق"))) {
            val r = w.drop(if (w[0] == "الطريق") 1 else 2)
            if (r.isNotEmpty() && r[0].startsWith("ل") && r[0].length > 3) return Cmd.Map((listOf(unTo(r[0])) + r.drop(1)).joinToString(" "), near = false)
        }
        val r = w.after("وديني", "ودني", "وصلني", "take me to") ?: return null
        val clear = r[0] in setOf("لي", "ل", "الي", "لحدي")
        val to = if (clear) r.drop(1) else if (r[0].startsWith("ل") && r[0].length > 3 && !r[0].startsWith("لا")) listOf(unTo(r[0])) + r.drop(1) else r
        val place = to.joinToString(" ")
        if (place.isEmpty() || to[0] in NO_PLACE || to[0] in APP || app(place) || pageOf(to) != null) return null
        return Cmd.Map(place, near = false, maybeApp = !clear && to === r)
    }

    /** "لسوق" -> "سوق", "للمطار" -> "المطار". */
    private fun unTo(s: String) = if (s.startsWith("لل")) "ال" + s.drop(2) else s.drop(1)

    private fun storeOf(w: List<String>): Cmd? {
        fun name(r: List<String>?) = r?.dropWhile { it in APP || it == "لي" }?.joinToString(" ")?.takeIf { it.isNotEmpty() }
        name(w.after("نزل تطبيق", "نزل لي تطبيق", "نزل برنامج", "نزل لي برنامج", "حمل تطبيق", "حمل لي تطبيق", "حمل برنامج", "ثبت تطبيق", "ثبت لي تطبيق", "ثبت برنامج", "حدث تطبيق", "حدث برنامج",
            "ابحث في المتجر عن", "فتش في المتجر عن", "فتش لي في المتجر عن", "افتح المتجر علي", "install app", "install the app"))?.let { return Cmd.Store(it) }
        name(w.after("امسح تطبيق", "امسح لي تطبيق", "امسح برنامج", "احذف تطبيق", "احذف لي تطبيق", "احذف برنامج", "شيل تطبيق", "شيل برنامج", "الغي تثبيت", "الغ تثبيت", "uninstall"))?.let { return Cmd.AppPage(it, remove = true) }
        name(w.after("معلومات تطبيق", "معلومات برنامج", "تفاصيل تطبيق", "اعدادات تطبيق", "افتح اعدادات تطبيق", "افتح معلومات تطبيق", "اذونات تطبيق", "app info"))?.let { return Cmd.AppPage(it, remove = false) }
        return null
    }

    // ------------------------------------------------------------------ down the page until it is found

    private fun findOf(w: List<String>): Cmd? = w.after("انزل لحد ما تلقي", "انزل لحدي ما تلقي", "انزل لمن تلقي", "انزل لغايه ما تلقي", "انزل حتي تلقي", "انزل لحد", "انزل لحدي", "نزل لحد ما تلقي",
        "فتش في الصفحه عن", "فتش لي في الصفحه عن", "فتش في الصفحه دي عن", "ابحث في الصفحه عن", "ابحث في الصفحه دي عن", "scroll until you find", "scroll to", "find on this page")
        ?.filterIndexed { i, x -> i > 0 || x !in setOf("كلمه", "زر", "الزر") }?.joinToString(" ")
        ?.takeIf { it.isNotEmpty() && it !in setOf("تحت", "الاخر", "اخر الصفحه", "النهايه", "bottom", "the bottom") }?.let { Cmd.FindDown(it) }

    // ------------------------------------------------------------------ the time elsewhere

    private val ZONES = listOf(
        "Africa/Khartoum" to "السودان|الخرطوم|مدني|بورتسودان|كسلا|امدرمان", "Africa/Juba" to "جوبا|جنوب السودان", "Africa/Cairo" to "القاهره|مصر|الاسكندريه|اسوان",
        "Asia/Riyadh" to "السعوديه|الرياض|جده|مكه|المدينه|الدمام", "Asia/Dubai" to "دبي|الامارات|ابوظبي|ابو ظبي|الشارقه|عمان مسقط|مسقط|سلطنه عمان", "Asia/Qatar" to "قطر|الدوحه",
        "Asia/Kuwait" to "الكويت", "Asia/Bahrain" to "البحرين|المنامه", "Asia/Aden" to "اليمن|صنعا|صنعاء|عدن", "Asia/Baghdad" to "العراق|بغداد", "Asia/Amman" to "الاردن|عمان", "Asia/Beirut" to "لبنان|بيروت",
        "Asia/Damascus" to "سوريا|دمشق", "Asia/Hebron" to "فلسطين|غزه|القدس", "Africa/Tripoli" to "ليبيا|طرابلس|بنغازي", "Africa/Tunis" to "تونس", "Africa/Algiers" to "الجزاير", "Africa/Casablanca" to "المغرب|الرباط|الدار البيضا|الدار البيضاء",
        "Africa/Addis_Ababa" to "اثيوبيا|اديس ابابا|اديس", "Africa/Asmara" to "ارتريا|اريتريا|اسمرا", "Africa/Kampala" to "اوغندا|يوغندا|كمبالا", "Africa/Nairobi" to "كينيا|نيروبي", "Africa/Ndjamena" to "تشاد|انجمينا", "Africa/Lagos" to "نيجيريا|لاغوس",
        "Africa/Kigali" to "رواندا|كيغالي", "Africa/Johannesburg" to "جنوب افريقيا|جوهانسبرج", "Europe/London" to "لندن|بريطانيا|انجلترا|london", "Europe/Paris" to "باريس|فرنسا|paris", "Europe/Berlin" to "المانيا|برلين|berlin",
        "Europe/Rome" to "ايطاليا|روما", "Europe/Madrid" to "اسبانيا|مدريد", "Europe/Amsterdam" to "هولندا|امستردام", "Europe/Stockholm" to "السويد|ستوكهولم", "Europe/Oslo" to "النرويج|اوسلو", "Europe/Istanbul" to "تركيا|اسطنبول|انقره|istanbul",
        "Europe/Moscow" to "روسيا|موسكو", "America/New_York" to "امريكا|نيويورك|واشنطن|new york", "America/Los_Angeles" to "كاليفورنيا|لوس انجلوس", "America/Chicago" to "شيكاغو|تكساس|هيوستن", "America/Toronto" to "كندا|تورنتو", "America/Sao_Paulo" to "البرازيل",
        "Asia/Kolkata" to "الهند|دلهي|مومباي", "Asia/Karachi" to "باكستان|كراتشي", "Asia/Shanghai" to "الصين|بكين|شنغهاي", "Asia/Tokyo" to "اليابان|طوكيو|tokyo", "Asia/Seoul" to "كوريا|سيول", "Asia/Kuala_Lumpur" to "ماليزيا|كوالالمبور",
        "Asia/Singapore" to "سنغافوره", "Asia/Jakarta" to "اندونيسيا|جاكرتا", "Australia/Sydney" to "استراليا|سيدني",
    ).flatMap { (zone, names) -> names.split('|').map { it to zone } }.toMap()

    fun zone(city: String): ZoneId? = n(city).joinToString(" ").let { c -> ZONES[c] ?: ZONES["ال$c"] ?: ZONES[c.removePrefix("ال")] }?.let { ZoneId.of(it) }

    private fun worldOf(w: List<String>): Cmd? {
        val clock = listOf(listOf("الساعه", "كم"), listOf("كم", "الساعه"), listOf("الوقت", "كم"), listOf("كم", "الوقت"))
        var r: List<String>? = null
        if (w.size >= 4 && w.take(2) in clock) r = w.drop(2)
        else if (w.size >= 4 && w[0] in setOf("الساعه", "الوقت") && w[1] == "في" && w.last() == "كم") r = w.drop(1).dropLast(1)
        else w.after("what time is it", "time")?.let { r = it }
        val rest = r ?: return null
        if (rest.size < 2 || rest[0] !in setOf("في", "in")) return null
        val city = rest.drop(1).joinToString(" ")
        return if (city in setOf("التلفون", "الهاتف", "البلد", "هنا")) null else Cmd.WorldTime(city)
    }

    // ------------------------------------------------------------------ measures

    private class Unit(val kind: Char, val size: Double, val spoken: String, val add: Double = 0.0)

    private val UNITS: Map<String, Unit> = listOf(
        Unit('l', 1000.0, "كيلومتر") to "كيلومتر|كيلو متر|km|كلم", Unit('l', 1.0, "متر") to "متر|امتار|metre|meter|m", Unit('l', 0.01, "سنتيمتر") to "سنتي|سنتيمتر|سم|cm", Unit('l', 0.001, "مليمتر") to "ملي|مليمتر|mm",
        Unit('l', 1609.344, "ميل") to "ميل|اميال|mile|miles", Unit('l', 0.3048, "قدم") to "قدم|اقدام|foot|feet|ft", Unit('l', 0.0254, "بوصة") to "بوصه|بوصات|انش|inch|inches", Unit('l', 0.9144, "ياردة") to "يارده|yard|yards",
        Unit('w', 1000.0, "كيلوجرام") to "كيلوجرام|كيلو جرام|كيلوغرام|كيلو غرام|kg", Unit('w', 1.0, "جرام") to "جرام|غرام|جرامات|gram|grams|g", Unit('w', 453.59237, "رطل") to "رطل|ارطال|باوند|pound|pounds|lb", Unit('w', 28.349523, "أوقية") to "اوقيه|اونصه|ounce|oz",
        Unit('w', 1_000_000.0, "طن") to "طن|اطنان|ton",
        Unit('v', 1.0, "لتر") to "لتر|لترات|litre|liter", Unit('v', 0.001, "مليلتر") to "مليلتر|ملي لتر|ml", Unit('v', 3.785411784, "جالون") to "جالون|جالونات|غالون|gallon|gallons",
        Unit('a', 1.0, "متر مربع") to "متر مربع", Unit('a', 4200.833, "فدان") to "فدان|فدادين|افدنه", Unit('a', 10_000.0, "هكتار") to "هكتار",
        Unit('t', 1.0, "درجة مئوية") to "ميويه|مئويه|سيليزيوس|celsius", Unit('t', 5.0 / 9, "فهرنهايت", -32.0) to "فهرنهايت|فهرنهيت|fahrenheit",
    ).flatMap { (u, names) -> names.split('|').map { it to u } }.toMap()

    private val BARE_KILO = setOf("كيلو", "الكيلو", "كيلوهات", "kilo")

    /** "100 ميل كم كيلو", "حول 5 كيلو لرطل", "كم متر في الميل": the amount, from what, to what. */
    private fun convertOf(w: List<String>): Cmd? {
        if (w.none { it in setOf("كم", "بكم", "حول", "حولي", "يساوي", "تساوي", "convert") }) return null
        class Hit(val at: Int, val unit: Unit?)                      // null: "كيلو" alone, of weight or of length as the other says
        val hits = ArrayList<Hit>()
        var i = 0
        while (i < w.size) {
            val two = if (i + 1 < w.size) bare(w[i], w[i + 1]) else null
            val one = bare(w[i], null)
            when {
                two != null -> { hits.add(Hit(i, two)); i += 2 }
                one != null -> { hits.add(Hit(i, one)); i++ }
                strip(w[i]).any { it in BARE_KILO } -> { hits.add(Hit(i, null)); i++ }
                else -> i++
            }
        }
        if (hits.size != 2) return null
        val kind = hits.firstNotNullOfOrNull { it.unit?.kind } ?: return null
        val units = hits.map { it.unit ?: when (kind) { 'l' -> UNITS.getValue("km"); 'w' -> UNITS.getValue("kg"); else -> return null } }
        if (units[0].kind != units[1].kind || units[0] === units[1]) return null
        val amounts = hits.map { amountBefore(w, it.at) }
        val from = when { amounts[0] != null -> 0; amounts[1] != null -> 1; w[0] == "كم" -> 1; else -> 0 }
        return Cmd.Measure(amounts[from] ?: 1.0, units[from].spoken, units[1 - from].spoken)
    }

    private fun strip(s: String) = listOfNotNull(s, s.removePrefix("ال"), s.takeIf { it.startsWith("لل") }?.drop(2), s.takeIf { it.startsWith("ل") }?.drop(1), s.takeIf { it.startsWith("بال") }?.drop(3), s.takeIf { it.startsWith("ب") }?.drop(1))
    private fun bare(a: String, b: String?): Unit? = strip(a).firstNotNullOfOrNull { UNITS[if (b == null) it else "$it ${b.removePrefix("ال")}"] }

    private fun amountBefore(w: List<String>, at: Int): Double? {
        var i = at - 1
        if (i >= 0 && w[i] in setOf("درجه", "درجات")) i--
        if (i < 0) return null
        if (w[i] in setOf("نص", "نصف")) return 0.5
        if (w[i] == "ربع") return 0.25
        val whole = w[i].toDoubleOrNull() ?: Commands.toNumber(w[i])?.toDouble() ?: TENS[w[i]]?.toDouble() ?: TENS[w[i].removePrefix("و")]?.toDouble() ?: return null
        if (i >= 2 && w[i - 1] == "فاصله") w[i - 2].toDoubleOrNull()?.let { return "${w[i - 2]}.${w[i]}".toDoubleOrNull() }
        // "خمسه وعشرين"
        if (w[i].startsWith("و") && i >= 1) (w[i - 1].toDoubleOrNull() ?: Commands.toNumber(w[i - 1])?.toDouble())?.let { return it + whole }
        return whole
    }

    private val TENS = mapOf("عشرين" to 20, "تلاتين" to 30, "ثلاثين" to 30, "اربعين" to 40, "خمسين" to 50, "ستين" to 60, "سبعين" to 70, "تمانين" to 80, "ثمانين" to 80, "تسعين" to 90, "ميه" to 100, "مايه" to 100, "ميتين" to 200, "الف" to 1000)

    fun measure(c: Cmd.Measure): Double {
        val from = UNITS.values.first { it.spoken == c.from }; val to = UNITS.values.first { it.spoken == c.to }
        return if (from.kind == 't') { if (from.add != 0.0) (c.amount + from.add) * from.size else c.amount / to.size - to.add } else c.amount * from.size / to.size
    }

    /** At most two places after the point, and none that say nothing: 160.93, 5, 0.0062. */
    fun tidy(v: Double): String {
        val places = if (v != 0.0 && Math.abs(v) < 0.1) 4 else 2
        return java.math.BigDecimal(v).setScale(places, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }

    private fun storageOf(w: List<String>): Cmd? {
        val what = w.any { it in setOf("المساحه", "مساحه", "التخزين", "الذاكره") }
        val ask = w.any { it in setOf("كم", "فاضل", "فاضله", "باقي", "باقيه", "فضل", "فضلت") }
        return if (what && ask && w.size <= 7 && w.none { it in setOf("مليان", "الغرفه", "البيت", "الارض", "السودان", "مدينه", "دوله") } &&
            (w.size <= 3 || w.any { it in setOf("التلفون", "الهاتف", "الجوال", "الموبايل", "التخزين", "الذاكره", "فاضل", "فاضله", "باقي", "باقيه") })) Cmd.Storage else null
    }

    // ------------------------------------------------------------------ "and after that"

    /** "بعد داك افتح الكاميرا": what is to come after the task at hand; null when it is no such sentence. */
    fun next(text: String): String? {
        val w = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        for (h in listOf("بعد ما تخلص", "لمن تخلص", "لما تخلص", "وبعد داك", "بعد داك", "بعد كده", "وبعدها", "بعدها", "وبعدين", "بعدين", "after that", "then")) {
            val p = h.split(' ')
            if (w.size > p.size && p.indices.all { Commands.normalize(w[it]) == p[it] }) return w.drop(p.size).joinToString(" ")
        }
        return null
    }
}
