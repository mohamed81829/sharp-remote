# Sharp Remote

ريموت شخصي لشاشة Sharp (Android TV) عن طريق الواي فاي — بروتوكول Android TV Remote v2.
البناء بيتم تلقائي على GitHub Actions، والـ APK بتنزّله من تبويب Actions → آخر Run → Artifacts.

## واجهة أوامر Muse

التطبيق بيستقبل أوامر بروابط عميقة (Deep Links) بقائمة مسموحة فقط — من غير روابط أو أكواد عشوائية:

- `sharpremote://key/VOLUME_UP` — زر واحد (POWER, HOME, BACK, OK, UP/DOWN/LEFT/RIGHT, VOLUME_UP/DOWN, MUTE, CHANNEL_UP/DOWN, SOURCE, MENU, SETTINGS, PLAY, PAUSE, أرقام 0-9 وغيرها)
- `sharpremote://key/VOLUME_UP?repeat=3` — تكرار (الحد الأقصى 10)
- `sharpremote://open/<app>` — فتح أي تطبيق على الشاشة من قائمة ثابتة: youtube, media, ostora/alostora (الأسطورة), prime/amazon (Prime Video), shahid (شاهد), netflix, playgames, rcupgrade, demonow, emanual, youtubemusic, movies, xplore, airscreen, anydesk, playstore/store (Google Play Store), browser, sendfiles, yacine, smarters (IPTV Smarters), urlplayer، أو `sharpremote://open/tv` (رجوع للتلفزيون المباشر)
- `sharpremote://sequence/home,down,down,ok` — سلسلة أزرار (الحد الأقصى 20)

لو الاتصال بالشاشة مش جاهز، الأمر بيستنى لحد ما الاتصال يكمل وبعدين يتنفذ.
الموبايل هو الجسر: Muse يبعت الأمر للموبايل على نفس الواي فاي، والتطبيق ينفذه على الشاشة.
شهادة الاقتران بتفضل على الموبايل ومش بتتشارك.

الأوامر بتتنفذ من غير ما واجهة الريموت تفتح، والاتصال بالشاشة واحد ثابت على مستوى
التطبيق كله: لو وقع بيرجع لوحده تلقائيًا، والأوامر اللي وصلت أثناء القطع بتتنفذ
بعد الرجوع (الأمر اللي عدى عليه 30 ثانية بيتلغي عشان مينفذش متأخر).

الإصدار الحالي: 1.5
