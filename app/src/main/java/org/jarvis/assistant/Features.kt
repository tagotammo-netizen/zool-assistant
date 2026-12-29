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

    /** Every tile, the ones inside the menus too. */
    val ALL get() = GROUPS.flatMap { it.tiles }.flatMap { listOf(it) + it.sub }
}
