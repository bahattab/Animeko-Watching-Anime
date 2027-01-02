<div align="center">

<img src=".github/assets/logo.png" alt="Animeko" width="128"/>

# Animeko

[English](README.md) · **العربية**

| الإصدار المستقر | الإصدار التجريبي | المجتمع |
|:---:|:---:|:---:|
| [![Stable](https://img.shields.io/github/release/open-ani/ani.svg?maxAge=3600&label=Stable&labelColor=06599d&color=043b69)](https://github.com/open-ani/ani/releases/latest) | [![Beta](https://img.shields.io/github/v/release/open-ani/ani.svg?maxAge=3600&label=Beta&labelColor=2c2c47&color=1c1c39&include_prereleases)](https://github.com/open-ani/ani/releases) | [![Group](https://img.shields.io/badge/Telegram-2CA5E0?style=flat-squeare&logo=telegram&logoColor=white)](https://t.me/openani) |

</div>

[dmhy]: http://www.dmhy.org/

[Bangumi]: http://bangumi.tv

[ddplay]: https://www.dandanplay.com/

[Compose Multiplatform]: https://www.jetbrains.com/compose-multiplatform/

[acg.rip]: https://acg.rip

[Mikan]: https://mikanani.me/

[Ikaros]: https://ikaros.run/

[Kotlin Multiplatform]: https://kotlinlang.org/docs/multiplatform.html

[ExoPlayer]: https://developer.android.com/media/media3/exoplayer

[VLC]: https://www.videolan.org/vlc/

[libtorrent]: https://libtorrent.org/

<div dir="rtl">

تطبيق Animeko يجمع البحث عن الأنمي ومتابعته ومشاهدته في مكان واحد. يزامن سجل المشاهدة مع [Bangumi][Bangumi]، ويجمع مصادر فيديو متعددة، ويدعم التنزيل والتعليقات المتحركة فوق الفيديو (دانماكو).

> هذا المستودع متفرّع من [open-ani/animeko](https://github.com/open-ani/animeko)، ويضيف واجهة كاملة بالإنجليزية والعربية، وترجمة آلية لمحتوى الإنترنت، وإخفاءً دائمًا لمحتوى البالغين.

## المزايا

### بلغتك

- الواجهة كاملة بالإنجليزية والعربية (من اليمين إلى اليسار)، وكذلك بالصينية المبسطة والتقليدية. الإنجليزية هي اللغة الافتراضية، ويمكن تغييرها من الإعدادات.
- تُترجم العناوين والملخصات والتعليقات والوسوم والدانماكو إلى لغة الواجهة عند ظهورها. أما الواجهات الصينية فتعرض النص الأصلي.
- هواتف Android وتلفازاته وWindows x64 وLinux: دبلجة فورية للكلام الياباني إلى العربية أو الإنجليزية بصوت مولَّد بالذكاء الاصطناعي يعمل على الجهاز نفسه (نسخة تجريبية). اضغط «العربية» أو «الإنجليزية» بجوار «الدبلجة» أسفل الفيديو (وعلى التلفاز زر «الدبلجة» في المشغّل). في المرة الأولى تُنزَّل نماذج الصوت عبر Wi-Fi (نحو 630 م.ب) ثم تعمل الدبلجة. اختر طريقة ترجمة الحوار: نموذج داخل الجهاز (1.8 غ.ب إضافية)، أو خدمة ذكاء اصطناعي خاصة بك بمفتاح API، أو ترجمة مجانية عبر الإنترنت، وجرّب كل طريقة من الإعدادات. وتُنطَق العربية بالفصحى المشكولة والمنوّنة.

> يُرسل هذا النص افتراضيًا إلى واجهة الويب العامة لترجمة Google، وهي بلا ضمان لاستمرار توفرها. يمكنك من الإعدادات استخدام خادم LibreTranslate خاص بك أو إيقاف الترجمة.

### بلا محتوى للبالغين وبلا إعلانات

- أعمال البالغين مخفية على جميع المنصات، ومنها Android TV. لا يمكن فتحها أو تشغيلها، ولا يوجد إعداد لإظهارها.
- لا تظهر أبدًا الإعلانات التي يرسلها خادم المشروع الأصلي.

### تصفح الأعمال وتقييمات المجتمع من [Bangumi][Bangumi]

| <img src=".readme/images/ar/subject-details.png" alt="" width="200"/> | <img src=".readme/images/ar/subject-rating.png" alt="" width="200"/> |
|:---:|:---:|

### البحث بجدول العرض أو الوسوم

| <img src=".readme/images/ar/anime-schedule.png" alt="" width="200"/> | <img src=".readme/images/ar/search-by-tag.png" alt="" width="200"/> |
|:---:|:---:|

### مزامنة تقدم المشاهدة

- يتحدّث التقدم تلقائيًا عند إنهاء الحلقة.
- افتح التطبيق وأكمل من حيث توقفت.

| <img src=".readme/images/ar/subject-collection.png" alt="" width="200"/> | <img src=".readme/images/ar/home.png" alt="" width="200"/> |
|:---:|:---:|

### مصادر كثيرة في مكان واحد

- تُجمع [مصادر الفيديو](https://github.com/creamycake-anime/ani-subs) ويُختار المناسب منها تلقائيًا، مع دعم BitTorrent وJellyfin وEmby والمصادر المخصصة.
- تأتي الدانماكو من [DanDanPlay][ddplay] ومن [خدمة Animeko](https://danmaku-cn.myani.org/swagger/index.html).

| <img src=".readme/images/ar/mediaselector-simple.png" alt="" width="200"/> | <img src=".readme/images/ar/mediaselector-detailed.png" alt="" width="200"/> | <img src=".readme/images/ar/episode.png" alt="" width="200"/> |
|:---:|:---:|:---:|

### المشاهدة دون اتصال

- يمكن تنزيل الحلقات من جميع المصادر.
- زر «تنزيل تلقائي» في صفحة العمل ينزّل حلقاته الجديدة وحده، بفريق الترجمة والجودة ولغة الترجمة التي تختارها. ويمكنه إكمال الحلقات السابقة واستبدال الإصدار بنسخته المصحّحة (v2). لا يحتاج إلى خادم. أدِر الأعمال من الإعدادات ← التنزيل التلقائي. للهواتف وأجهزة الكمبيوتر فقط.
- تنبيه عند صدور حلقة جديدة من عمل تتابعه وعند اكتمال التنزيل، على الجهاز، وإن شئت عبر Telegram أو Discord أو ntfy أو Gotify أو Pushover أو Bark أو Webhook خاص بك.
- على الكمبيوتر، يمكن ترتيب الحلقات المكتملة في مجلد يتعرّف عليه Jellyfin وEmby وPlex وKodi، دون مساحة إضافية إذا كان على القرص نفسه.
- إن كان لديك خادم [Auto-Bangumi](https://github.com/EstrellaXD/Auto_Bangumi) 4، فيمكن للزر نفسه الاشتراك فيه بدلًا من ذلك.

| <img src=".readme/images/ar/cache-list.png" alt="" width="200"/> |
|:---:|

| <img src=".readme/images/ar/pc-downloads.png" alt="" width="600"/> |
|:---:|

### للهاتف والجهاز اللوحي والتلفاز والحاسوب

| <img src=".readme/images/ar/player-fullscreen.png" alt="" width="600"/> |
|:---:|

| <img src=".readme/images/ar/pc-home.png" alt="" width="600"/> |
|:---:|

| <img src=".readme/images/ar/pc-search.png" alt="" width="600"/> |
|:---:|

| <img src=".readme/images/ar/pc-subject-details.png" alt="" width="600"/> |
|:---:|

### إعدادات شخصية

| <img src=".readme/images/ar/danmaku-settings.png" alt="" width="600"/> |
|:---:|

| <img src=".readme/images/ar/theme-settings.png" alt="" width="200"/> | <img src=".readme/images/ar/media-preferences.png" alt="" width="200"/> |
|:---:|:---:|

> الصور مولّدة من واجهة التطبيق نفسها ببيانات توضيحية: العناوين خيالية والأغلفة رسوم بديلة مولّدة.

## التنزيل

يعمل Animeko على Android (الهاتف والجهاز اللوحي والتلفاز) وiOS وWindows وmacOS وLinux.

**[نزّل هذه النسخة](https://github.com/bahattab/Animeko-Watching-Anime/releases/latest)** لأنظمة Windows وAndroid (الهاتف والجهاز اللوحي والتلفاز) وLinux. على التلفاز ثبّت الملف `Animeko-android-tv.apk`.
لا يحدّث البرنامج نفسه: تُنشر الإصدارات الجديدة في [صفحة الإصدارات](https://github.com/bahattab/Animeko-Watching-Anime/releases).

[الإصدارات الرسمية المستقرة والتجريبية](https://animeko.org/downloads/) يبنيها المشروع الأصلي ولا تتضمن تعديلات هذا المستودع.

للأنظمة الأخرى [ابنِها بنفسك](docs/contributing/building.md) (الدليل بالصينية). لنظام Android:

```bash
./gradlew :app:android:assembleDefaultDebug
```

ولنسخة Android TV:

```bash
./gradlew :app:android:assembleTvDebug
```

## نظرة تقنية

- مشروع [Kotlin Multiplatform][Kotlin Multiplatform] بواجهة [Compose Multiplatform][Compose Multiplatform].
- محرك BitTorrent مدمج مبني على [libtorrent][libtorrent] ومهيأ للمشاهدة أثناء التنزيل.
- محرك دانماكو مع خادم عام ومصادر من الإنترنت.
- [مشغل فيديو](https://github.com/open-ani/mediamp) لكل المنصات.
- مصدرا [dmhy][dmhy] و[Mikan][Mikan] مدمجان، مع محرر للمصادر المخصصة واختيار تلقائي للمصدر.

نرحب بطلبات الدمج. راجع [دليل المساهمة](docs/contributing/README.md) (بالصينية).

## أسئلة شائعة

### من أين تأتي مقاطع الفيديو؟

كل الفيديو من الإنترنت، ولا يخزّن Animeko أي فيديو ولا يوفره. المصادر نوعان: BitTorrent، حيث يشارك الناس الملفات عبر شبكة عامة، ومصادر الإنترنت، وهي مواقع فيديو أخرى، وتعتمد حاليًا على [creamycake ani-subs](https://github.com/creamycake-anime/ani-subs).

عند استخدام BitTorrent يشارك Animeko البيانات مع الآخرين أيضًا. بصمته `-AL4123-` حيث يرمز `4123` إلى الإصدار `4.12.3`، ووكيل المستخدم يشبه `ani_libtorrent/4.12.3`.

### من أين تأتي الدانماكو؟

ما ترسله من التطبيق يذهب إلى خادم Animeko العام ويرتبط باسم مستخدمك في Bangumi لمنع إساءة الاستخدام. ويحمّل Animeko أيضًا الدانماكو من [DanDanPlay][ddplay] الذي يجمعها من منصات أخرى مثل Bilibili وBahamut.

</div>
