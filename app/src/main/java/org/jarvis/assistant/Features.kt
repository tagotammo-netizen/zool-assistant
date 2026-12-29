package org.jarvis.assistant

/**
 * The features screen: every big thing Zol does, one tap away, in groups. Most tiles send the same sentence the
 * person would say, so they behave exactly like the voice command; a few ([special]) need the screen itself.
 */
object Features {

    /** [sub]: near relatives behind one tile; pressing it shows them as a short list. */
    data class Tile(val emoji: String, val title: String, val hint: String, val command: String = "", val special: String = "",
                    val confirm: Boolean = false, val sub: List<Tile> = emptyList())

    data class Group(val title: String, val tiles: List<Tile>)

    private fun menu(emoji: String, title: String, hint: String, vararg sub: Tile) =
        Tile(emoji, title, hint, special = "menu", sub = sub.toList())

    val GROUPS = listOf(
        Group("التواصل", listOf(
            Tile("🎤", "الاستماع", "شغّل أو وقّف الاستماع", special = "listen"),
            Tile("🗨", "محادثة حية", "اتكلم معاهو، يشوف وينفّذ", "المحادثة الحية"),
            menu("✉", "الرسائل", "اقرا الجديد، الفويس، الصور",
                Tile("🔔", "اقرا الإشعارات الجديدة", "", "اقرا الاشعارات"),
                Tile("🗣", "اقرا آخر رسالة صوتية", "", "اقرا الرساله الصوتيه"),
                Tile("🖼", "أرسل آخر صورة", "", special = "photos")),
            menu("💬", "الكلام بدالك", "لوحة عبارات، وجملك بصوتك",
                Tile("💬", "لوحة الكلام", "", "لوحة الكلام"),
                Tile("🗣", "بنك صوتك", "", "بنك الصوت")),
            menu("🌍", "ترجمة وكتابة الكلام", "عربي ↔ إنجليزي، أو بخط كبير",
                Tile("🌍", "الترجمة", "", "وضع الترجمه"),
                Tile("📝", "الكلام مكتوب بخط كبير", "", "اكتب الكلام")),
            Tile("📞", "أبلغ المرافق", "رسالة إنك محتاجو", "ابلغ المرافق", confirm = true),
            Tile("🆘", "طوارئ", "اتصال وتنبيه عاجل", "ساعدوني", confirm = true),
        )),
        Group("التحكم بدون يدين", listOf(
            Tile("🙂", "التحكم بالراس", "مؤشر بيمشي مع راسك", special = "head"),
            Tile("👁", "التحكم بالعيون", "غمزة تمشي، وغمزة تختار", "التحكم بالعيون"),
            Tile("⌨", "الكتابة بالراس", "كيبورد كبير بالراس", "اكتب بالراس"),
            Tile("🔢", "الأرقام", "رقم على كل زر", "الارقام"),
            menu("📰", "الشاشة", "اقراها، أوصفها، الإضاءة",
                Tile("📰", "اقرا الشاشة", "", "اقرا الشاشة"),
                Tile("🖼", "وصف لي الصورة", "", "وصف لي الصوره"),
                Tile("🔆", "علّي الإضاءة", "", "علي الاضاءه"),
                Tile("🌑", "غمّق الشاشة", "", "غمق الشاشه"),
                Tile("💡", "الشاشة ما تقفل", "", "خلي الشاشه ما تقفل")),
            menu("📺", "التلفزيون والكمبيوتر", "اتحكم فيهم من التلفون",
                Tile("📺", "التلفزيون بالواي فاي", "", "لقي التلفزيون"),
                Tile("🖥", "الكمبيوتر بالراس (بلوتوث)", "", special = "pc")),
        )),
        Group("الدين", listOf(
            menu("📖", "القرآن", "شغّل، وقّف، نوّمني",
                Tile("▶", "شغّل القرآن من آخر سورة", "", "شغل القران"),
                Tile("⏹", "وقّف القرآن", "", "وقف القران"),
                Tile("🌙", "نوّمني على القرآن", "", "نومني")),
            menu("🕌", "الصلاة والقبلة", "المواقيت والاتجاه",
                Tile("🕌", "الصلاة الجاية", "", "الصلاة الجاية"),
                Tile("🗓", "مواقيت اليوم", "", "مواقيت الصلاة"),
                Tile("🧭", "القبلة", "", "وين القبلة")),
            menu("📿", "الأذكار", "أذكار، مسبحة، دعاء، حديث",
                Tile("📿", "أذكار الوقت", "", "الاذكار"),
                Tile("🔘", "المسبحة", "", "المسبحه"),
                Tile("🤲", "دعاء اليوم", "", "دعاء اليوم"),
                Tile("📜", "حديث اليوم", "", "حديث اليوم")),
        )),
        Group("يومي", listOf(
            Tile("⏰", "تذكيراتي", "شنو التذكيرات الضابطها", "تذكيراتي"),
            Tile("🕐", "الساعة كم", "", "كم الساعة"),
            Tile("🔋", "البطارية", "كم فاضل في الشحن", "البطارية"),
            Tile("📍", "وين التلفون؟", "يصفّر ويولّع الفلاش", "انت وين"),
        )),
        Group("المساعدة", listOf(
            Tile("⏹", "وقّف كل حاجة", "يقفل كل الميزات الشغالة", "وقف كل حاجه"),
            menu("🎓", "علّم زول", "لهجتك، صوتك، وحركاتك",
                Tile("🎓", "دربني على لهجتك", "", "دربني"),
                Tile("👀", "علّم زول بالمشاهدة", "", "اتعلم"),
                Tile("🌍", "لهجات المجتمع", "", special = "dialects")),
            menu("🎙", "السمع والصوت", "المايك، بدون نت، صوت زول",
                Tile("🎙", "اختبار المايك", "", special = "mictest"),
                Tile("📴", "نزّل الاستماع بدون نت", "", special = "offline"),
                Tile("🗣", "صوت زول", "", special = "voice"),
                Tile("🔁", "غيّر الصوت", "", "غير الصوت")),
            menu("🛠", "الإعداد والصيانة", "المعالج، التحديث، المشاكل",
                Tile("📌", "زر زول في الشاشة الرئيسية", "", special = "widget"),
                Tile("🏠", "خلّي زول المساعد الأساسي", "", special = "assist"),
                Tile("🧩", "معالج الإعداد", "", special = "wizard"),
                Tile("🛡", "خلّي زول ما يقفل", "", special = "keepalive"),
                Tile("⬇", "تحديث زول", "", special = "update"),
                Tile("🐞", "تقرير مشكلة", "", special = "report")),
        )),
    )

    /** What else people call them. */
    private val NAMES = mapOf(
        "محادثة حية" to "المحادثة الحية|المحادثة|لايف", "بنك صوتك" to "بنك الصوت|بنك صوتي|بيك الصوت|بنك الاصوات", "لوحة الكلام" to "لوحة العبارات",
        "الترجمة" to "المترجم|الترجمة الفورية", "الكلام مكتوب بخط كبير" to "الكلام المكتوب|كتابة الكلام|الخط الكبير|الكلام بخط كبير",
        "التحكم بالراس" to "مؤشر الراس|الراس|التحكم بالرأس|حركة الراس", "التحكم بالعيون" to "العيون|الغمز|الغمزات|التحكم بالعين",
        "الكتابة بالراس" to "كيبورد الراس", "الأرقام" to "ارقام الازرار", "الشاشة ما تقفل" to "الشاشة شغالة|خلي الشاشة شغالة",
        "غمّق الشاشة" to "تغميق الشاشة|التغميق|تعتيم الشاشة", "التلفزيون بالواي فاي" to "التلفزيون|التحكم بالتلفزيون|ريموت التلفزيون",
        "الكمبيوتر بالراس (بلوتوث)" to "الكمبيوتر|الماوس|التحكم بالكمبيوتر|الكمبيوتر بالراس", "المسبحة" to "السبحة|التسبيح",
        "الاستماع" to "السمع", "اختبار المايك" to "تجربة المايك|فحص المايك|جرب المايك|اختبار الميكروفون", "نزّل الاستماع بدون نت" to "الاستماع بدون نت|الاستماع بدون انترنت",
        "صوت زول" to "الصوت|صوتك|اختيار الصوت", "غيّر الصوت" to "تغيير الصوت", "معالج الإعداد" to "المعالج|الاعداد", "خلّي زول ما يقفل" to "عدم القفل|الحماية من القفل",
        "تقرير مشكلة" to "التقرير|تقرير المشكلة|تقرير المشاكل|بلاغ", "زر زول في الشاشة الرئيسية" to "الويدجت|زر الشاشة الرئيسية|زر الشاشة",
        "خلّي زول المساعد الأساسي" to "المساعد الاساسي", "علّم زول بالمشاهدة" to "التعليم بالمشاهدة|التعلم بالمشاهدة|المشاهدة", "دربني على لهجتك" to "التدريب|تدريب اللهجة",
        "وصف لي الصورة" to "وصف الصور|وصف الصورة", "وين التلفون؟" to "لقي التلفون|صفارة التلفون", "اقرا الشاشة" to "قراية الشاشة|قراءة الشاشة",
        "اقرا الإشعارات الجديدة" to "قراية الاشعارات|قراءة الاشعارات", "نوّمني على القرآن" to "النوم على القران|مؤقت النوم",
    )

    private val EMPTY = setOf("ميزه", "خاصيه", "وضع", "بتاع", "بتاعت", "بتاعه", "حق", "حقت", "زول", "يا", "لي", "دي", "ده", "دا", "هسي", "هسع")

    private fun key(s: String): List<String> = Commands.normalize(s).split(' ').map { it.trim().removePrefix("ال") }.filter { it.isNotEmpty() && it !in EMPTY }

    private fun near(a: String, b: String): Boolean = a == b || (a.length >= 4 && b.length >= 4 && Commands.distance(a, b) <= 1)

    /**
     * A button of the features screen that may be pressed in a conversation without asking: the same thing happens at once
     * when it is said. The ones that ask by themselves, and everything in the settings, still wait for a yes.
     */
    fun free(label: String): Boolean {
        val l = Commands.normalize(label.substringBefore('.').substringBefore('\n')).trim().split(' ').filter { it.isNotEmpty() }.joinToString(" ")
        return l == "رجوع" || ALL.any { t -> !t.confirm && Commands.normalize(t.title).trim().split(' ').filter { it.isNotEmpty() }.joinToString(" ") == l }
    }

    /** The feature with exactly this title. The lists come last, so a feature is preferred to the list it is in. */
    fun titled(spoken: String): Tile? = key(spoken).let { k -> if (k.isEmpty()) null else ALL.sortedBy { it.sub.isNotEmpty() }.firstOrNull { key(it.title) == k } }

    /** The feature a person means. [loose]: they said it is a feature, so the nearest name will do. */
    fun find(spoken: String, loose: Boolean): Tile? {
        titled(spoken)?.let { return it }
        val k = key(spoken)
        if (k.isEmpty()) return null
        fun names(t: Tile) = (listOf(t.title) + NAMES[t.title].orEmpty().split('|')).map { key(it) }.filter { it.isNotEmpty() }
        ALL.firstOrNull { t -> names(t).any { it == k } }?.let { return it }
        if (!loose) return null
        return ALL.map { t -> t to names(t).maxOf { n -> k.count { w -> n.any { near(w, it) } }.toDouble() / maxOf(n.size, k.size) } }
            .filter { it.second >= 0.5 }.maxByOrNull { it.second }?.first
    }

    /** Every tile, the ones inside the menus too. */
    val ALL get() = GROUPS.flatMap { it.tiles }.flatMap { listOf(it) + it.sub }
}
