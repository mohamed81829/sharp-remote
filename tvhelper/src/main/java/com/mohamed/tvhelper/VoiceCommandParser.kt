package com.mohamed.tvhelper

/**
 * Pure Arabic (Egyptian) voice-command parser for the TV helper.
 *
 * No Android dependencies, so it is unit-tested on the JVM in CI.
 * It only *understands* the command; VoiceActivity executes it through
 * HelperCore / ChannelStore. Deliberately no invoices and no reminders.
 */
object VoiceCommandParser {

    enum class Kind {
        HOME, BACK, VOLUME_UP, VOLUME_DOWN, MUTE,
        BROWSER, SETTINGS, TUNING, APP, APP_LABEL, CHANNEL,
        LAST_CHANNEL, FAVORITES, ADD_FAVORITE, CHANNEL_LIST,
        YOUTUBE_SEARCH, HELP, UNKNOWN
    }

    data class Command(
        val kind: Kind,
        val arg: String = "",
        val count: Int = 1,
        /** Short Arabic reply shown on the TV when the command succeeds. */
        val reply: String = "",
        /** True when the user explicitly said «قناة …» (no app fallback). */
        val explicit: Boolean = false
    )

    private val SETTINGS_PHRASES: List<Pair<String, String>> = listOf(
        "امكانيه الوصول" to "accessibility",
        "التاريخ والوقت" to "datetime",
        "حول الجهاز" to "about",
        "الواي فاي" to "wifi",
        "واي فاي" to "wifi",
        "الشبكه" to "network",
        "الانترنت" to "network",
        "البلوتوث" to "bluetooth",
        "التطبيقات" to "apps",
        "التخزين" to "storage",
        "المساحه" to "storage",
        "الصوره" to "display",
        "العرض" to "display",
        "الحسابات" to "accounts",
        "الامان" to "security",
        "الخصوصيه" to "privacy",
        "اللغه" to "language",
        "لوحه المفاتيح" to "keyboard",
        "الترجمه" to "captions",
        "تحديث النظام" to "update",
        "اعدادات الصوت" to "sound"
    )

    private val APP_PHRASES: List<Pair<String, Pair<String, String>>> = listOf(
        "يوتيوب ميوزك" to ("youtubemusic" to "بعت أمر فتح يوتيوب ميوزك"),
        "متجر جوجل بلاي" to ("playstore" to "بعت أمر فتح متجر بلاي"),
        "متجر بلاي" to ("playstore" to "بعت أمر فتح متجر بلاي"),
        "جوجل بلاي" to ("playstore" to "بعت أمر فتح متجر بلاي"),
        "لايف تي في" to ("livetv" to "بعت أمر فتح التلفزيون"),
        "التلفزيون" to ("livetv" to "بعت أمر فتح التلفزيون"),
        "القنوات" to ("livetv" to "بعت أمر فتح التلفزيون"),
        "يوتيوب" to ("youtube" to "بعت أمر فتح يوتيوب"),
        "يوتوب" to ("youtube" to "بعت أمر فتح يوتيوب"),
        "يو تيوب" to ("youtube" to "بعت أمر فتح يوتيوب"),
        "نتفليكس" to ("netflix" to "بعت أمر فتح نتفليكس"),
        "برايم" to ("prime" to "بعت أمر فتح برايم فيديو"),
        "شاهد" to ("shahid" to "بعت أمر فتح شاهد"),
        "الوسائط" to ("media" to "بعت أمر فتح الوسائط")
    )

    private val NUMBER_WORDS = mapOf(
        "واحد" to 1, "واحده" to 1, "مره" to 1,
        "اتنين" to 2, "اثنين" to 2, "مرتين" to 2,
        "تلاته" to 3, "ثلاثه" to 3, "تلات" to 3, "ثلاث" to 3,
        "اربعه" to 4, "اربع" to 4,
        "خمسه" to 5, "خمس" to 5,
        "سته" to 6, "ست" to 6,
        "سبعه" to 7, "سبع" to 7,
        "تمانيه" to 8, "ثمانيه" to 8, "تمان" to 8,
        "تسعه" to 9, "تسع" to 9,
        "عشره" to 10, "عشر" to 10
    )

    private val GREETINGS = setOf(
        "سلام", "السلام عليكم", "اهلا", "مرحبا", "شكرا", "تمام", "ماشي", "اوكي"
    )

    /** Arabic-aware normalization: unify letter forms, drop diacritics. */
    fun normalize(text: String): String {
        val sb = StringBuilder()
        for (raw in text.lowercase()) {
            val ch = when (raw) {
                in '٠'..'٩' -> ('0' + (raw - '٠'))
                else -> raw
            }
            when (ch) {
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ى', 'ئ' -> sb.append('ي')
                'ة' -> sb.append('ه')
                'ؤ' -> sb.append('و')
                'ـ' -> Unit // tatweel
                in 'ً'..'ٟ', 'ٰ' -> Unit // diacritics
                else -> sb.append(if (ch.isLetterOrDigit()) ch else ' ')
            }
        }
        return sb.toString().trim().replace(Regex("\\s+"), " ")
    }

    fun parse(rawText: String): Command {
        val original = rawText.trim()
        var text = normalize(original)
        if (text.isEmpty()) return unknown()
        // Polite / wake prefixes carry no meaning.
        for (prefix in listOf("لو سمحت ", "من فضلك ", "يا مساعد ", "مساعد ")) {
            if (text.startsWith(prefix)) text = text.removePrefix(prefix).trim()
        }
        if (text in GREETINGS) return unknown()

        // Help / discovery.
        if (text in setOf("مساعده", "الاوامر", "تقدر تعمل ايه", "بتعمل ايه", "اعمل ايه")) {
            return Command(Kind.HELP, reply = "قول: هوم، رجوع، علي الصوت، افتح المتصفح، افتح يوتيوب، أو اسم قناة.")
        }

        // Favorites: «ضيف قناة ناشيونال للمفضلة» / «المفضلة».
        if (text.contains("للمفضله") || text.contains("في المفضله")) {
            val name = text
                .replace("للمفضله", " ").replace("في المفضله", " ")
                .replace(Regex("^(ضيف|حفظ|خزن|احفظ)\\s+"), "")
                .replace(Regex("^قناه\\s+"), "")
                .trim().replace(Regex("\\s+"), " ")
            return if (name.isEmpty()) unknown()
            else Command(Kind.ADD_FAVORITE, arg = name, reply = "حفظت $name في المفضلة")
        }
        if (text in setOf("المفضله", "قنواتي المفضله", "اعرض المفضله", "افتح المفضله")) {
            return Command(Kind.FAVORITES)
        }

        // Last channel: «آخر قناة» / «ارجع للي كنت بتفرج عليه».
        if (text in setOf(
                "اخر قناه", "القناه اللي كنت عليها", "ارجع للي كنت بتفرج عليه",
                "رجعني للي كنت بتفرج عليه", "اللي كنت بتفرج عليه"
            )
        ) {
            return Command(Kind.LAST_CHANNEL, reply = "بعت أمر آخر قناة طلبتها")
        }

        // Channel list: «اعرض القنوات» / «اقرأ القنوات».
        if (text in setOf("اعرض القنوات", "اقرا القنوات", "قائمه القنوات", "القنوات المتاحه")) {
            return Command(Kind.CHANNEL_LIST)
        }

        // YouTube search: «دور في يوتيوب على …» / «شغل في يوتيوب …».
        val ytSearch = Regex("^(?:دور|ابحث|بحث|شغل|افتح)\\s+(?:في\\s+)?يوتيوب\\s+(?:علي\\s+)?(.+)$")
            .find(text)?.groupValues?.get(1)?.trim()
        if (!ytSearch.isNullOrEmpty() && ytSearch !in setOf("ميوزك")) {
            return Command(Kind.YOUTUBE_SEARCH, arg = ytSearch, reply = "بدور في يوتيوب على $ytSearch")
        }

        // Home before back: «ارجع للرئيسية» is home, not back.
        if (text in setOf(
                "هوم", "home", "الرئيسيه", "الشاشه الرئيسيه", "القائمه الرئيسيه",
                "روح هوم", "ارجع للرئيسيه", "ارجع هوم", "افتح الرئيسيه", "روح للرئيسيه"
            )
        ) {
            return Command(Kind.HOME, reply = "بعت أمر الرئيسية")
        }

        // Back.
        if (text in setOf("رجوع", "ارجع", "ورا", "للخلف", "خلف", "back", "اطلع", "اقفل دي", "اقفل الصفحه دي")) {
            return Command(Kind.BACK, reply = "رجعت")
        }

        // Mute toggle.
        if (text in setOf("اكتم الصوت", "كتم الصوت", "كتم", "اسكت", "رجع الصوت", "شغل الصوت")) {
            return Command(Kind.MUTE, reply = "بدلت كتم الصوت")
        }

        // Volume, with optional count: «علي الصوت ٣» / «وطي الصوت مرتين».
        val volumeUp = listOf("علي الصوت", "ارفع الصوت", "زود الصوت", "كبر الصوت", "الصوت اعلي", "علي", "ارفع", "زود")
        val volumeDown = listOf("وطي الصوت", "قلل الصوت", "اخفض الصوت", "صغر الصوت", "انزل بالصوت", "الصوت اوطي", "وطي", "قلل", "اخفض")
        if (volumeUp.any { text == it || text.startsWith("$it ") }) {
            val count = parseCount(text)
            return Command(Kind.VOLUME_UP, count = count, reply = "عليت الصوت")
        }
        if (volumeDown.any { text == it || text.startsWith("$it ") }) {
            val count = parseCount(text)
            return Command(Kind.VOLUME_DOWN, count = count, reply = "وطيت الصوت")
        }

        // Browser.
        if (text in setOf("افتح المتصفح", "المتصفح", "شغل المتصفح", "افتح متصفح الانترنت", "افتح البراوزر", "البراوزر", "روح للمتصفح")) {
            return Command(Kind.BROWSER, reply = "بعت أمر فتح المتصفح")
        }

        // Tuner / frequency setup screen (manual entry on the TV).
        if (text.contains("تردد") || text in setOf("اعداد القنوات", "بحث عن قنوات", "ابحث عن قنوات")) {
            return Command(Kind.TUNING, reply = "بعت أمر فتح إعداد القنوات والتردد")
        }

        // Settings, optionally a named section: «افتح إعدادات الواي فاي».
        if (text.contains("اعدادات") || text.contains("الضبط") || text in setOf("افتح الواي فاي", "افتح البلوتوث")) {
            for ((phrase, key) in SETTINGS_PHRASES) {
                if (text.contains(phrase)) {
                    return Command(Kind.SETTINGS, arg = key, reply = "بعت أمر فتح الإعدادات")
                }
            }
            return Command(Kind.SETTINGS, arg = "main", reply = "بعت أمر فتح الإعدادات")
        }

        // Explicit channel: «قناة ناشيونال» / «شغل قناة روتانا سينما».
        val channelName = Regex("^(?:افتح|شغل|هات|روح|وديني)?\\s*(?:لقناه|قناه)\\s+(.+)$")
            .find(text)?.groupValues?.get(1)?.trim()
        if (!channelName.isNullOrEmpty()) {
            return Command(
                Kind.CHANNEL, arg = canonicalChannel(channelName), explicit = true,
                reply = "بدأت تشغيل قناة $channelName، أكد من الشاشة"
            )
        }

        // Known apps: «افتح يوتيوب» / bare «يوتيوب».
        for ((phrase, app) in APP_PHRASES) {
            if (text == phrase || text == "افتح $phrase" || text == "شغل $phrase") {
                return Command(Kind.APP, arg = app.first, reply = app.second)
            }
        }

        // «افتح X»: installed-app label first, channel name as fallback
        // (VoiceActivity tries the other route if the first one fails).
        val openTarget = Regex("^(?:افتح|شغل|هات)\\s+(.+)$")
            .find(text)?.groupValues?.get(1)?.trim()
        if (!openTarget.isNullOrEmpty()) {
            return Command(Kind.APP_LABEL, arg = openTarget, reply = "بعت أمر فتح $openTarget")
        }

        // Bare short phrase: treat as a channel name («ناشيونال»),
        // with installed-app label as the fallback in VoiceActivity.
        if (text.split(' ').size <= 4) {
            val name = canonicalChannel(original)
            return Command(Kind.CHANNEL, arg = name, reply = "بدأت تشغيل قناة $name، أكد من الشاشة")
        }
        return unknown()
    }

    /** Common recognizer mishearings of channel names -> canonical spoken name. */
    fun canonicalChannel(name: String): String = when (normalize(name)) {
        "ناشونال", "ناشينال", "ناسيونال", "ناشيونال جيوغرافيك", "ناشيونال جيوجرافيك" -> "ناشيونال"
        "روتانه سينما", "روتانا سينما" -> "روتانا سينما"
        "سي بي سي", "س بي س" -> "سي بي سي"
        else -> name.trim()
    }

    private fun parseCount(text: String): Int {
        for (word in text.split(' ')) {
            word.toIntOrNull()?.let { return it.coerceIn(1, 10) }
            NUMBER_WORDS[word]?.let { return it.coerceIn(1, 10) }
        }
        return 1
    }

    private fun unknown() = Command(
        Kind.UNKNOWN,
        reply = "مفهمتش الأمر. قول: هوم، علي الصوت، افتح المتصفح، أو اسم قناة."
    )
}
