# Sharp Remote + مساعد الشاشة

ريموت شخصي لشاشة Sharp (Android TV) عن طريق الواي فاي — بروتوكول Android TV Remote v2.
البناء بيتم تلقائي على GitHub Actions، والـ APK بتنزّله من تبويب Actions → آخر Run → Artifacts.
كل Run بيطلع ملفين: `SharpRemote-APK` (الريموت على الموبايل) و`TVHelper-APK` (المساعد على الشاشة).

## ليه فيه تطبيق مساعد على الشاشة؟

بروتوكول Android TV Remote v2 في أمر `app_link` بيبعت للشاشة رابط VIEW بس،
ومبيعرفش يشغّل تطبيق بحزمة معينة — روابط `intent://...package=...` الشاشة بتتجاهلها.
عشان كده فتح التطبيقات بيتم عن طريق تطبيق صغير «مساعد الشاشة» متثبت على الشاشة نفسها:
الريموت يبعت `tvhelper://open/<name>`، والمساعد يطابق الاسم مع التطبيقات المتثبتة
بالاسم الظاهر في صف التطبيقات (label) ويفتحها محليًا. ده بيشتغل حتى مع التطبيقات
اللي حزمتها بتتغير من نسخة لنسخة زي ياسين والأسطورة.

### تثبيت المساعد على الشاشة (مرة واحدة)

1. نزّل `TVHelper-APK` من Artifacts آخر Run وفك ضغطه عشان يطلع `tvhelper-debug.apk`.
2. ابعته للشاشة بتطبيق **Send Files to TV** (موجود على الموبايل والشاشة)،
   أو انسخه على فلاشة USB ووصلها بالشاشة.
3. على الشاشة افتح الملف وثبّته. لو طلب السماح بالتثبيت من مصادر غير معروفة،
   فعّلها لتطبيق الإرسال/مدير الملفات اللي بتثبت منه.
4. افتح «مساعد الشاشة» من صف التطبيقات مرة واحدة للتأكد: هيعرض عنوان
   التحكم وتوكن الربط وقائمة التطبيقات اللي شايفها على الشاشة.
   ابعت التوكن لـ Muse مرة واحدة.
5. ثبّت كمان آخر نسخة ريموت (`SharpRemote-APK`) على الموبايل.

بعد كده فتح أي تطبيق أو قسم إعدادات بيتم من الريموت على طول.

## واجهة أوامر Muse

التطبيق بيستقبل أوامر بروابط عميقة (Deep Links) بقائمة مسموحة فقط — من غير روابط أو أكواد عشوائية:

- `sharpremote://key/VOLUME_UP` — زر واحد (POWER, HOME, BACK, OK, UP/DOWN/LEFT/RIGHT, VOLUME_UP/DOWN, MUTE, CHANNEL_UP/DOWN, SOURCE, MENU, SETTINGS, PLAY, PAUSE, أرقام 0-9 وغيرها)
- `sharpremote://key/VOLUME_UP?repeat=3` — تكرار (الحد الأقصى 10)
- `sharpremote://open/<app>` — فتح تطبيق من قائمة ثابتة عن طريق المساعد: youtube, media, ostora/alostora (الأسطورة), prime/amazon (Prime Video), shahid (شاهد), netflix, playgames, rcupgrade, demonow, emanual, youtubemusic, movies, xplore, airscreen, anydesk, playstore/store (Google Play Store), browser, sendfiles, yacine, smarters (IPTV Smarters), urlplayer
- `sharpremote://openlabel/<label>` — فتح أي تطبيق متثبت باسمه الظاهر على الشاشة، مثال: `sharpremote://openlabel/Yacine%20TV`
- `sharpremote://settings/<section>` — فتح قسم إعدادات على الشاشة: main, network, wifi, bluetooth, apps, storage (وحدة التخزين), device (تفضيلات الجهاز), about, display, sound, accessibility, language, keyboard, datetime, accounts, security, privacy, notifications, home, search, voice, captions, developer, update, battery, location, nfc, cast, dream, print
- `sharpremote://open/tv` — رجوع للتلفزيون المباشر: زر TV ‏(KEYCODE_TV) وبعده قائمة المصدر + OK كاحتياطي
- `sharpremote://play/<pkg|query>` — فتح صفحة تطبيق في Google Play على الشاشة أو البحث فيه (التثبيت بتأكيد محمد من المتجر)
- `sharpremote://url/<encoded https url>` — فتح رابط في متصفح الشاشة (نطاقات مسموحة فقط: GitHub وGoogle وYouTube وNetflix وشاهد وPrime)
- `sharpremote://download/<encoded url>` — تنزيل ملف APK من نطاق مسموح لمجلد Downloads على الشاشة، وبعد ما يخلص بيفتح شاشة التثبيت ومحمد يؤكد بنفسه (مفيش تثبيت صامت)
- `sharpremote://browse/<encoded url>` — نفس `url`
- `sharpremote://search/<query>` و`sharpremote://details/<pkg>` — بحث/صفحة تطبيق في Play (Play الأول دايمًا)
- `sharpremote://sources` — شاشة السماح بالتثبيت من مصادر غير معروفة للمساعد (محمد يفعّلها بنفسه)
- `sharpremote://check` — حالة المساعد: صلاحية التثبيت، حالة التنزيل، تحقق SHA
- `sharpremote://install` — إعادة فتح شاشة تثبيت آخر برنامج متنزّل بعد التحقق
- تنزيل APK من مصادر رسمية بس (GitHub/Google) وممكن يتبعت معاه `|<sha256>` بعد الرابط للتحقق قبل التثبيت
- `sharpremote://helper/<token>` — حفظ توكن مساعد الشاشة (بيظهر على شاشة المساعد في التلفزيون) عشان الريموت يعرف نتيجة كل أمر
- `sharpremote://channel/<name>` — فتح قناة بالاسم العربي أو الإنجليزي من قاعدة قنوات الشاشة (TvContract)، مثال: `sharpremote://channel/روتانا%20سينما`؛ النتيجة confirmed بس لما TvView يؤكد الصورة، وغير كده unknown/failed

- `sharpremote://channels/-` — عدد القنوات المعروفة؛ القائمة الكاملة من `GET /channels` بتوكن المساعد

- `sharpremote://tuning/-` — فتح شاشة إعداد التيونر/التوليف اليدوي لإدخال تردد جديد على الشاشة (مفيش API عامة لإدخال التردد تلقائيًا)

- `sharpremote://sequence/home,down,down,ok` — سلسلة أزرار (الحد الأقصى 20)
- `sharpremote://screenshot/-` — صورة من شاشة التلفزيون: الريموت يطلبها من المساعد
  (`GET /screenshot` بالتوكن)، يحفظها في معرض الموبايل (Pictures/SharpRemote)
  ويفتح المشاركة عشان محمد يبعتها لـ Muse بضغطة واحدة. مفيش طريقة تدخل الصورة
  محادثة Muse تلقائيًا، فالمشاركة هي الخطوة الأخيرة.

### تصوير الشاشة (مرة واحدة)

المساعد فيه خدمة إمكانية وصول للتصوير فقط (`takeScreenshot`، أندرويد 11+).
محمد يفعّلها مرة واحدة من الشاشة: الإعدادات ← إمكانية الوصول ←
«مساعد الشاشة — تصوير الشاشة» ← تشغيل. التطبيق ما يقدرش يفعّلها بنفسه.
الخدمة لا تقرأ محتوى الشاشة؛ التصوير بيحصل بس بطلب محمي بالتوكن على الشبكة البيتية.
حدود صريحة: الشاشات المحمية (FLAG_SECURE زي بعض تطبيقات البنوك/الدفع) ممكن ترجع
سودا أو تترفض، والتلفزيون المباشر/HDMI ممكن يرجع أسود لأنه طبقة هاردوير.
الهدف شاشات التطبيقات والإعدادات.

## خدمة المساعد على الشبكة المحلية

المساعد بيشتغل خدمة HTTP على الشاشة (منفذ 8765) عشان النتائج تبقى حقيقية مش تخمين:
`GET /ping` من غير توكن، وبالتوكن (هيدر `X-Token`): `GET /info` (الموديل والتخزين)،
`GET /apps` (كل التطبيقات بأسمائها وحزمها)، `GET /result` (نتيجة آخر أمر وحالة التنزيل)،
و`GET /check`، و`GET /screenshot` (JPEG من الشاشة؛ 503 لو خدمة التصوير مش مفعّلة)،
و`GET/POST /command` بأنواع: start/app/label/pkg/settings/browse/search/details/sources/download/check/install (مع `sha256` اختياري للتنزيل).
التوكن بيظهر في شاشة «مساعد الشاشة» على التلفزيون. الخدمة للشبكة البيتية بس —
متعملش لها Port Forwarding من الراوتر.

لو الاتصال بالشاشة مش جاهز، الأمر بيستنى لحد ما الاتصال يكمل وبعدين يتنفذ.
الموبايل هو الجسر: Muse يبعت الأمر للموبايل على نفس الواي فاي، والتطبيق ينفذه على الشاشة.
شهادة الاقتران بتفضل على الموبايل ومش بتتشارك.

الأوامر بتتنفذ من غير ما واجهة الريموت تفتح، والاتصال بالشاشة واحد ثابت على مستوى
التطبيق كله: لو وقع بيرجع لوحده تلقائيًا، والأوامر اللي وصلت أثناء القطع بتتنفذ
بعد الرجوع (الأمر اللي عدى عليه 30 ثانية بيتلغي عشان مينفذش متأخر).

الإصدار الحالي: ريموت 1.12 + مساعد الشاشة 1.5
