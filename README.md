<p align="center"><img src="docs/screens/cover.png" alt="زول: تحكّم في تلفونك بصوتك، بدون لمس" width="100%"></p>

<h1 align="center">زول | Zol</h1>

<p align="center">
  <b>مساعد صوتي مجاني ومفتوح المصدر بالعربي السوداني، للناس الما بيقدروا يستعملوا يدينهم.</b><br>
  A free, open-source Android voice assistant in Sudanese Arabic, for people who cannot use their hands.
</p>

<p align="center">
  <a href="https://github.com/tagotammo-netizen/zool-assistant/releases/latest"><img src="https://img.shields.io/github/v/release/tagotammo-netizen/zool-assistant?label=%D9%86%D8%B2%D9%91%D9%84%20%D8%A7%D9%84%D8%AA%D8%B7%D8%A8%D9%8A%D9%82%20%7C%20Download&style=for-the-badge&color=0D5F63" alt="نزّل التطبيق | Download"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0-C9441F?style=for-the-badge" alt="GPL-3.0"></a>
  <img src="https://img.shields.io/badge/Android-8%2B-CDAA70?style=for-the-badge" alt="Android 8+">
</p>

<p align="center"><a href="#بالعربي">بالعربي</a> · <a href="#english">English</a> · <a href="docs/USER_GUIDE_ar.md">دليل الأوامر</a></p>

<p align="center">
  <img src="docs/screens/listening.png" width="30%" alt="الشاشة الرئيسية وزول بيسمع | Home screen, listening">
  <img src="docs/screens/features.png" width="30%" alt="شاشة الميزات | Features">
  <img src="docs/screens/board.png" width="30%" alt="لوحة الكلام | Talking board">
</p>

## بالعربي

قول «يا زول» وبعدها الأمر:

| داير | قول |
|---|---|
| تفتح وتشغّل | يا زول افتح يوتيوب · شغّل أول فيديو · وقّف الفيديو |
| تتصل وترسل | يا زول اتصل بأحمد · أرسل لأحمد واتساب تقول وصلت |
| ترد على مكالمة | زول بيقول ليك منو متصل ويسألك «أرد ولا أرفض؟» |
| تتحكم في التلفون | يا زول اقفل الواي فاي · الوضع الصامت · علّي الصوت |
| تكتب وتقرا | يا زول اكتب · اقرا الشاشة · اقرا الإشعارات |
| تمشي وتلقى | يا زول وديني لسوق ليبيا · وين أقرب صيدلية |

وكمان:

- **محادثة حية:** اتكلم عادي، وزول بيشوف الشاشة وينفّذ، ويسألك قبل الإرسال والدفع.
- **بدون صوت:** تحكم بحركة الراس، أو بزر واحد، ولوحة كلام للعبارات اليومية.
- **الأمان:** كشف السقوط، وتنبيه المرافق مع الموقع.
- **بدون نت:** أوامر كتيرة، ومواقيت الصلاة، والأذكار، واتجاه القبلة. والاستماع بدون نت بعد تنزيل حزمة 365 ميقا، ومحتاج رام 4 قيقا.

### التثبيت

1. نزّل ملف `zol-v….apk` من [آخر إصدار](https://github.com/tagotammo-netizen/zool-assistant/releases/latest) وافتحو. لو التلفون سألك عن التثبيت من مصدر غير معروف، اسمح.
2. افتح زول واتبع الخطوات: الأذونات، وتفعيل خدمة زول في إمكانية الوصول.
3. لفهم أحسن للهجة: خت مفتاح Gemini مجاني من [هنا](https://aistudio.google.com/apikey) (اختياري، ومحتاج نت).
4. قول: «يا زول افتح الواتساب».

> **تنبيه:** زول لسه تجريبي وما اتجرب على تلفونات كتيرة. جرّبو مع مرافق أول، وما تعتمد عليهو براهو في الطوارئ.

### الخصوصية

- ما في حسابات ولا إعلانات، والمشروع ما عندو خادم خاص بيهو.
- **الصوت:** بيتعالج في التلفون لو فعّلت الاستماع بدون نت، وإلا بيمشي لخدمة Google. ومع Gemini، كل جملة بتتقال قريب من التلفون بتترسل لـ Google، وممكن تستعملها في الخطة المجانية لتحسين منتجاتها.
- **الشاشة:** نصها وصورتها بيترسلو لخدمة الذكاء بس لو سمحت بكدا أو بدأت المحادثة الحية.
- **أداة إمكانية وصول:** زول معلن لأندرويد كدا (`isAccessibilityTool`)، فبيشوف أزرار بعض التطبيقات بتخفيها من غيرو. وأي شاشة فيها حاجة زي دي ما بيترسل منها شي.

### ساعدنا

- **جرّب وقول لينا:** افتح [بلاغ جديد](https://github.com/tagotammo-netizen/zool-assistant/issues/new/choose) واكتب نوع تلفونك والحصل.
- **علّم زول لهجتك:** من الإعدادات «تصدير جملي»، أو شوف [مجلد اللهجات](dialects/README.md).
- **مطوّر؟** الكود Kotlin، ومراجعتك مرحب بيها.
- **عجبك المشروع؟** نجمة ⭐ فوق بتساعد ناس تانين يلقوهو.

## English

Zol lets you run an Android phone by voice in Sudanese Arabic, with basic English support. It is made first for people with motor disabilities.

- **Voice control of any app:** open, scroll, press buttons by name or number, dictate, read the screen aloud.
- **Calls and messages:** says who is calling and asks whether to answer; sends SMS and WhatsApp.
- **Live conversation (Gemini Live):** talk naturally; it sees the screen and acts, and asks before sending or paying.
- **Phone settings by voice:** Wi-Fi, silent mode, do not disturb, dark theme and more.
- **Without voice:** head pointer, one- or two-switch access, and a talking board.
- **Safety:** fall detection and caregiver alerts with location.
- **Offline:** many commands work with no internet; offline listening needs a 365 MB download and 4 GB of RAM.

**Install:** download the APK from the [latest release](https://github.com/tagotammo-netizen/zool-assistant/releases/latest), open it, and follow the setup card. Android 8 or newer. A free [Gemini key](https://aistudio.google.com/apikey) is optional and improves dialect understanding.

**Status:** experimental, not tested on many devices. Try it with a helper first and never rely on it alone in an emergency.

**Privacy:** no accounts, no ads, no server of our own. Audio stays on the phone with offline listening; otherwise Google's recogniser is used. With Gemini listening on, every sentence said near the phone goes to Google, which may use it to improve its products on the free tier. Screen text and pictures are sent only if you allow it or start the live conversation. Zol declares itself an accessibility tool (`isAccessibilityTool`); a screen holding anything its app marked for such tools only is never sent.

**Build:** open the folder in Android Studio, sync and run. Tests: `./gradlew testDebugUnitTest`. The full suite also runs on emulated phones in GitHub Actions.

**Contribute:** testers, dialect phrases ([dialects](dialects/README.md)) and code review are all welcome. If you find Zol useful, a star helps others find it.

## الرخصة | License

[GPL-3.0](LICENSE)
