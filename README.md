# زول — Zol

**مساعد صوتي مفتوح المصدر يعمل بالعربية (بما فيها اللهجة السودانية) والإنجليزية، لمن لا يستطيع استخدام يديه.**
**An open-source voice assistant for Arabic (including Sudanese dialect) and English, built for people who cannot use their hands.**

الهاتف والكمبيوتر، بلا اشتراكات، وأغلب الميزات تعمل بلا إنترنت.
Phone and PC, no subscriptions, most features work offline.

> الحالة: مشروع تجريبي قيد التطوير. لم يُختبر على أجهزة كثيرة بعد. جرّبه مع مرافق قبل الاعتماد عليه، ولا تعتمد عليه وحده في حالات الطوارئ.
> Status: experimental. Not tested on many devices yet. Try it with a helper first and never rely on it alone in an emergency.

## ماذا يفعل | What it does

- يستمع دائماً ويستيقظ بكلمة **«زول»** ثم ينفذ الأمر: فتح التطبيقات، الاتصال، الرسائل والواتساب، التمرير، الضغط على الأزرار بالرقم أو بالشبكة.
- قراءة الشاشة والمقالات والإشعارات بصوت عالٍ، والرد على الرسائل بالصوت.
- الرد على المكالمات وإنهاؤها، الإملاء مع علامات الترقيم، التذكير بالدواء.
- التحكم بالبيت الذكي عبر ESP32 (تشغيل، حالة الجهاز، تنبيهات صوتية).
- أوضاع (سيارة، ليل)، كلمة سر صوتية للأوامر الحساسة، إبلاغ المرافق مع الموقع.
- يتعلم من أخطائه: جمل غير مفهومة تُعلَّم مرة واحدة، وتدريب على صوتك.
- التحكم بالرأس عبر الكاميرا الأمامية، مع كيبورد عربي كبير يُكتب بالراس واقتراحات كلمات تتعلّم من كتابتك.
- مواقيت الصلاة بدون إنترنت، تلاوة القرآن (العفاسي، عبد الباسط، نورين محمد صديق)، أذكار الصباح والمسا، واتجاه القبلة بالبوصلة.
- محادثة حية (Gemini Live): كلام عادي بلا كلمة نداء، يرى الشاشة وينفّذ، ويسأل قبل الإرسال والدفع.
- أوضاع الهاتف بالصوت: الصامت والاهتزاز وعدم الإزعاج والواي فاي والبلوتوث والطيران والوضع الداكن، والخريطة والمتجر والنسخ واللصق.
- يعلن المتصل ويسأل «أرد ولا أرفض؟»، ولا يستمع أثناء المكالمة.
- لوحة كلام (AAC) للعبارات اليومية، والتحكم بزر أو زرّين (Switch Access).
- الأمان: كشف السقوط، السؤال بعد ساعات بلا حركة، وأوامر المرافق من بعيد عبر ntfy.
- يعمل مع النت الضعيف: استماع بدون نت، سور منزّلة، والواتساب يتحول إلى SMS.
- معالج إعداد بالصوت، وإرشاد لكل نوع تلفون حتى لا يُقفل التطبيق في الخلفية، وتقرير مشكلة.
- Hands-free control of any app, calling, messaging, reading the screen, dictation, reminders, smart-home control, a caregiver alert, and local learning of your own phrases.

## التنزيل | Download

كل إصدار (tag يبدأ بـ v) يُبنى تلقائياً بـ GitHub Actions ويُنشر ملف APK في صفحة Releases، والتطبيق يعرض التحديث بنفسه.
التوقيع: مفتاح واحد لكل النسخ (keystore.properties عند المطوّر، وأسرار KEYSTORE_BASE64 وKEYSTORE_PASSWORD وKEY_ALIAS وKEY_PASSWORD في GitHub)، ولا يُرفع المفتاح إلى git.

## التثبيت | Install

1. افتح المجلد في Android Studio، اضغط **Sync** ثم **Run ▶** على هاتفك.
2. افتح التطبيق واتبع البطاقة الأولى: الأذونات، تفعيل خدمة **زول** في إمكانية الوصول، استثناء البطارية.
3. قل: «زول افتح الواتساب».

Open the folder in Android Studio, Sync, Run. Follow the setup card, then say: "Zol, open WhatsApp".

المتطلبات: أندرويد 8+ (المكالمات تحتاج 9+ لإنهائها).

## الاختياري | Optional

| الميزة | ما يلزم |
|---|---|
| التعرف دون إنترنت | حزمة صوت عربي من إعدادات Google (الخطوة 4 في البطاقة) |
| استماع أدق للهجة (Gemini) | مفتاح مجاني من aistudio.google.com/apikey، وإنترنت |
| الاستماع بدون نت (Omnilingual ASR) | تنزيل 365 ميقا من داخل زول، ورام 4 قيقا |
| البيت الذكي | `esp32/jarvis_home/jarvis_home.ino` على لوحة ESP32 |
| نسخة الكمبيوتر | `jarvis.py` (Python)، انظر مجلد `jarvis` |

## الاختبارات | Tests

```
./gradlew test                 # الهاتف
python test_shared_cases.py    # الكمبيوتر: يفحص الجدول المشترك commands_cases.tsv
```

## الخصوصية | Privacy

الصوت يُعالج على الهاتف إن فعّلت الاستماع بدون نت، وإلا يستخدم خدمة التعرف في Google. إن فعّلت الاستماع عن طريق Gemini تُرسل كل جملة تُقال قرب الهاتف إلى Google، وقد تستعملها في الخطة المجانية لتحسين منتجاتها. لا يرسل المشروع شيئاً إلى خادم خاص به. محتوى الشاشة وصورتها يُرسلان إلى خدمة الذكاء فقط إن سمحت بذلك في الإعدادات أو بدأت المحادثة الحية. زول معلن لأندرويد كأداة إمكانية وصول (isAccessibilityTool) لأنه مصنوع لمن لا يستطيع استخدام يديه، ولذلك يرى الأزرار التي تخفيها بعض التطبيقات عن غير هذه الأدوات؛ والشاشة التي فيها مثل ذلك لا يُرسل منها شيء.
Audio is processed on the phone when you enable offline listening; otherwise Google's recogniser is used. With Gemini listening on, every sentence said near the phone goes to Google, which may use it to improve its products on the free tier. Screen text and pictures go to the smart service only if you allow it in settings or start the live conversation. Zol declares itself an accessibility tool (isAccessibilityTool); a screen that holds anything its app marked for such tools only is never sent. The project has no server of its own.

## المساهمة | Contribute

نحتاج: مستخدمين يجرّبون، جمل بلهجات عربية مختلفة (زر «تصدير جملي» في الإعدادات)، ومراجعة الكود.
We need testers, dialect phrases (use "Export my phrases" in settings), and code review.

الرخصة المقترحة: GPL-3.0. Suggested licence: GPL-3.0.
