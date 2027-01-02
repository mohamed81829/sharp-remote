package com.mohamed.sharpremote

import android.net.Uri
import android.view.KeyEvent

/**
 * Command interface for Muse (and any other local caller) via deep links:
 *
 *   sharpremote://key/VOLUME_UP            one key press
 *   sharpremote://key/VOLUME_UP?repeat=3   repeat (capped)
 *   sharpremote://open/youtube             open an app on the TV
 *   sharpremote://open/yacine              Yacine TV
 *   sharpremote://open/<app>               any app on the TV, see APPS below
 *   sharpremote://open/tv                  return to live TV
 *
 * App opening goes through the TV helper app (module :tvhelper, installed
 * on the TV itself): Android TV Remote v2's app_link only delivers a VIEW
 * intent for a URI, so package-launcher intent:// URIs are ignored by the
 * TV. We send tvhelper://open/<name> and the helper matches the app by its
 * launcher label and starts it locally on the TV.
 *
 *   sharpremote://openlabel/<label>        any installed app by its TV label
 *   sharpremote://settings/<section>       settings section (storage, apps…)
 *   sharpremote://play/<pkg|query>         Play Store page or search on TV
 *   sharpremote://url/<encoded https url>  allowlisted url in TV browser
 *   sharpremote://download/<encoded url>   download .apk on TV (install
 *                                          prompt needs Mohamed's confirm)
 *   sharpremote://browse/<encoded url>     allowlisted url in TV browser
 *   sharpremote://search/<query>           Play Store search (Play first)
 *   sharpremote://details/<pkg>            Play Store app page
 *   sharpremote://sources                  unknown-sources screen on TV
 *   sharpremote://check                    helper install/download/SHA state
 *   sharpremote://install                  install prompt for last download
 *   sharpremote://helper/<token>           store TV helper pairing token
 *   sharpremote://channel/<name>           learned name->number, else TvContract
 *   sharpremote://savechannel/<name>?number=123  learn channel number
 *   sharpremote://channels/-               count TV channels (list: helper /channels)
 *   sharpremote://tuning/-                 tuner setup screen (new frequency)
 *   sharpremote://screenshot/-             photo of the TV screen: fetched
 *                                          from the helper, saved to the
 *                                          gallery, share sheet opened so
 *                                          Mohamed can send it to Muse
 *   sharpremote://sequence/home,down,down,ok
 *
 * Security: strict allowlist. No arbitrary URLs, no arbitrary key codes,
 * sequence length and repeat count are capped. Anything else is rejected.
 */
sealed interface MuseCommand {
    data class Key(val code: Int, val repeat: Int = 1) : MuseCommand
    /** One tvhelper://open/<name> link for the helper app on the TV. */
    data class Open(val url: String, val label: String) : MuseCommand
    /** Live TV: KEYCODE_TV first, then SOURCE+OK as a fallback. */
    data object LiveTv : MuseCommand
    /** Pairing token for the TV helper HTTP service (shown on the TV). */
    data class HelperToken(val token: String) : MuseCommand
    data class Sequence(val keys: List<Int>) : MuseCommand
    data class SaveChannel(val name: String, val number: Int) : MuseCommand
    data class ChannelByName(val name: String) : MuseCommand
    /** Fetch a screenshot from the TV helper over the LAN. */
    data object Screenshot : MuseCommand
}

object MuseCommands {
    private const val MAX_REPEAT = 10
    private const val MAX_SEQUENCE = 20

    private val KEYS: Map<String, Int> = mapOf(
        "POWER" to KeyEvent.KEYCODE_POWER,
        "HOME" to KeyEvent.KEYCODE_HOME,
        "BACK" to KeyEvent.KEYCODE_BACK,
        "OK" to KeyEvent.KEYCODE_DPAD_CENTER,
        "ENTER" to KeyEvent.KEYCODE_DPAD_CENTER,
        "UP" to KeyEvent.KEYCODE_DPAD_UP,
        "DOWN" to KeyEvent.KEYCODE_DPAD_DOWN,
        "LEFT" to KeyEvent.KEYCODE_DPAD_LEFT,
        "RIGHT" to KeyEvent.KEYCODE_DPAD_RIGHT,
        "VOLUME_UP" to KeyEvent.KEYCODE_VOLUME_UP,
        "VOLUME_DOWN" to KeyEvent.KEYCODE_VOLUME_DOWN,
        "MUTE" to KeyEvent.KEYCODE_VOLUME_MUTE,
        "CHANNEL_UP" to KeyEvent.KEYCODE_CHANNEL_UP,
        "CHANNEL_DOWN" to KeyEvent.KEYCODE_CHANNEL_DOWN,
        "SOURCE" to KeyEvent.KEYCODE_TV_INPUT,
        "TV" to KeyEvent.KEYCODE_TV,
        "LIVE_TV" to KeyEvent.KEYCODE_TV,
        "INPUT" to KeyEvent.KEYCODE_TV_INPUT,
        "MENU" to KeyEvent.KEYCODE_MENU,
        "SETTINGS" to KeyEvent.KEYCODE_SETTINGS,
        "INFO" to KeyEvent.KEYCODE_INFO,
        "GUIDE" to KeyEvent.KEYCODE_GUIDE,
        "EXIT" to KeyEvent.KEYCODE_ESCAPE,
        "PLAY" to KeyEvent.KEYCODE_MEDIA_PLAY,
        "PAUSE" to KeyEvent.KEYCODE_MEDIA_PAUSE,
        "PLAY_PAUSE" to KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
        "STOP" to KeyEvent.KEYCODE_MEDIA_STOP,
        "REWIND" to KeyEvent.KEYCODE_MEDIA_REWIND,
        "FAST_FORWARD" to KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
        "NEXT" to KeyEvent.KEYCODE_MEDIA_NEXT,
        "PREVIOUS" to KeyEvent.KEYCODE_MEDIA_PREVIOUS,
        "CAPTIONS" to KeyEvent.KEYCODE_CAPTIONS,
        "VOICE" to KeyEvent.KEYCODE_VOICE_ASSIST,
        "RED" to KeyEvent.KEYCODE_PROG_RED,
        "GREEN" to KeyEvent.KEYCODE_PROG_GREEN,
        "YELLOW" to KeyEvent.KEYCODE_PROG_YELLOW,
        "BLUE" to KeyEvent.KEYCODE_PROG_BLUE,
        "0" to KeyEvent.KEYCODE_0,
        "1" to KeyEvent.KEYCODE_1,
        "2" to KeyEvent.KEYCODE_2,
        "3" to KeyEvent.KEYCODE_3,
        "4" to KeyEvent.KEYCODE_4,
        "5" to KeyEvent.KEYCODE_5,
        "6" to KeyEvent.KEYCODE_6,
        "7" to KeyEvent.KEYCODE_7,
        "8" to KeyEvent.KEYCODE_8,
        "9" to KeyEvent.KEYCODE_9
    )

    // Canonical app names accepted by sharpremote://open/<name>, with the
    // Arabic/English label used in notices. The name is forwarded as
    // tvhelper://open/<name>; the helper on the TV resolves it to the real
    // installed app by launcher label, so no package names live here.
    private val APPS: Map<String, String> = mapOf(
        "youtube" to "YouTube",
        "media" to "Media",
        "ostora" to "الأسطورة",
        "prime" to "Prime Video",
        "shahid" to "شاهد",
        "netflix" to "Netflix",
        "playgames" to "Google Play Games",
        "rcupgrade" to "RC Upgrade",
        "demonow" to "Demo Now",
        "emanual" to "E-Manual",
        "youtubemusic" to "YouTube Music",
        "movies" to "Google Play Movies & TV",
        "xplore" to "X-plore",
        "airscreen" to "AirScreen",
        "anydesk" to "AnyDesk",
        "playstore" to "Google Play Store",
        "browser" to "المتصفح",
        "sendfiles" to "Send Files to TV",
        "yacine" to "Yacine TV",
        "smarters" to "IPTV Smarters Player",
        "urlplayer" to "Url Video Player"
    )

    private val APP_ALIASES: Map<String, String> = mapOf(
        "alostora" to "ostora",
        "primevideo" to "prime",
        "amazon" to "prime",
        "games" to "playgames",
        "demo" to "demonow",
        "manual" to "emanual",
        "ytmusic" to "youtubemusic",
        "playmovies" to "movies",
        "store" to "playstore",
        "iptv" to "smarters",
        "player" to "urlplayer"
    )

    // Settings sections forwarded as tvhelper://settings/<section>; the
    // helper opens them with Android Settings intents on the TV itself.
    private val SETTINGS: Map<String, String> = mapOf(
        "main" to "الإعدادات",
        "network" to "الشبكة والإنترنت",
        "wifi" to "الواي فاي",
        "bluetooth" to "البلوتوث",
        "apps" to "التطبيقات",
        "storage" to "وحدة التخزين",
        "device" to "تفضيلات الجهاز",
        "about" to "حول الجهاز",
        "display" to "العرض والصورة",
        "sound" to "الصوت",
        "accessibility" to "إمكانية الوصول",
        "language" to "اللغة والإدخال",
        "keyboard" to "لوحة المفاتيح",
        "datetime" to "التاريخ والوقت",
        "accounts" to "الحسابات",
        "security" to "الأمان",
        "privacy" to "الخصوصية",
        "notifications" to "الإشعارات",
        "home" to "الشاشة الرئيسية",
        "search" to "البحث",
        "voice" to "المساعد الصوتي",
        "captions" to "الترجمة المرئية",
        "developer" to "خيارات المطور",
        "update" to "تحديث النظام",
        "battery" to "الطاقة",
        "location" to "الموقع",
        "nfc" to "NFC",
        "cast" to "البث",
        "dream" to "شاشة التوقف",
        "print" to "الطباعة"
    )

    private val SETTINGS_ALIASES: Map<String, String> = mapOf(
        "settings" to "main",
        "internet" to "network",
        "applications" to "apps",
        "allapps" to "apps",
        "memory" to "storage",
        "devicepreferences" to "device",
        "preferences" to "device",
        "deviceinfo" to "about",
        "info" to "about",
        "picture" to "display",
        "audio" to "sound",
        "input" to "language",
        "date" to "datetime",
        "time" to "datetime",
        "account" to "accounts",
        "energy" to "battery",
        "power" to "battery",
        "screensaver" to "dream"
    )

    /** Returns null for anything not on the allowlist. */
    fun parse(uri: Uri?): MuseCommand? {
        if (uri == null || uri.scheme != "sharpremote") return null
        val host = uri.host?.lowercase() ?: return null
        val segments = uri.pathSegments ?: return null
        if (segments.size != 1) return null
        val arg = segments[0].trim()
        if (arg.isEmpty()) return null
        return when (host) {
            "key" -> {
                val code = KEYS[arg.uppercase()] ?: return null
                val repeat = (uri.getQueryParameter("repeat")?.toIntOrNull() ?: 1)
                    .coerceIn(1, MAX_REPEAT)
                MuseCommand.Key(code, repeat)
            }
            "open" -> when (val name = arg.lowercase()) {
                "tv", "livetv", "live_tv" -> MuseCommand.LiveTv
                "browser" -> MuseCommand.Open("tvhelper://browser/-", "المتصفح")
                else -> {
                    val canonical = APP_ALIASES[name] ?: name
                    val label = APPS[canonical] ?: return null
                    MuseCommand.Open("tvhelper://open/$canonical", label)
                }
            }
            "settings" -> {
                val name = arg.lowercase()
                val canonical = SETTINGS_ALIASES[name] ?: name
                val label = SETTINGS[canonical] ?: return null
                MuseCommand.Open("tvhelper://settings/$canonical", "إعدادات: $label")
            }
            "openlabel" -> {
                // Any installed app by the label shown on the TV. Bounded:
                // short plain text only, and the helper can only launch an
                // app that is actually installed under that label.
                val label = arg.trim()
                if (label.length > 80 || label.any { it.isISOControl() }) return null
                MuseCommand.Open("tvhelper://openlabel/${Uri.encode(label)}", label)
            }
            "play", "search", "details" -> {
                val query = arg.trim()
                if (query.length > 100) return null
                MuseCommand.Open("tvhelper://$host/${Uri.encode(query)}", "Play: $query")
            }
            "channel" -> {
                val name = arg.trim()
                if (name.isEmpty() || name.length > 80 || name.any { it.isISOControl() }) return null
                MuseCommand.ChannelByName(name)
            }
            "savechannel" -> {
                val name = arg.trim()
                val number = uri.getQueryParameter("number")?.toIntOrNull() ?: return null
                if (name.isEmpty() || name.length > 80 || name.any { it.isISOControl() } ||
                    !ChannelMap.validNumber(number)) return null
                MuseCommand.SaveChannel(name, number)
            }
            "screenshot" -> MuseCommand.Screenshot
            "channels", "tuning" -> {
                val label = if (host == "channels") "قائمة القنوات" else "إعداد القنوات والتردد"
                MuseCommand.Open("tvhelper://$host/-", label)
            }
            "sources", "check", "install" -> {
                // No argument needed; arg segment is a placeholder ("-").
                val label = when (host) {
                    "sources" -> "مصادر غير معروفة على الشاشة"
                    "check" -> "فحص حالة المساعد"
                    else -> "تثبيت آخر برنامج متنزّل"
                }
                MuseCommand.Open("tvhelper://$host/-", label)
            }
            "url", "browse", "download" -> {
                // Encoded https URL; host allowlist (official APK hosts
                // for downloads) is enforced again by the helper on the
                // TV. Download may carry "|<sha256hex>" after the URL;
                // the helper verifies it before any install prompt.
                val decoded = Uri.decode(arg)
                val url = decoded.substringBefore('|')
                val sha = decoded.substringAfter('|', "")
                if (!url.startsWith("https://") || decoded.length > 600) return null
                if (host == "download") {
                    if (!url.substringBefore('?').endsWith(".apk", ignoreCase = true)) {
                        return null
                    }
                    if (sha.isNotEmpty() && !sha.matches(Regex("^[a-fA-F0-9]{64}$"))) {
                        return null
                    }
                }
                MuseCommand.Open(
                    "tvhelper://$host/${Uri.encode(decoded)}",
                    if (host == "download") "تنزيل برنامج على الشاشة"
                    else "فتح رابط في متصفح الشاشة"
                )
            }
            "helper" -> {
                val token = arg.trim()
                if (!token.matches(Regex("^[a-fA-F0-9]{8,32}$"))) return null
                MuseCommand.HelperToken(token)
            }
            "sequence" -> {
                val names = arg.split(",").map { it.trim().uppercase() }.filter { it.isNotEmpty() }
                if (names.isEmpty() || names.size > MAX_SEQUENCE) return null
                val codes = names.map { KEYS[it] ?: return null }
                MuseCommand.Sequence(codes)
            }
            else -> null
        }
    }

    fun describe(cmd: MuseCommand): String = when (cmd) {
        is MuseCommand.Key ->
            if (cmd.repeat > 1) "أمر Muse: زر ×${cmd.repeat}" else "أمر Muse: زر"
        is MuseCommand.Open -> "أمر Muse: فتح ${cmd.label}"
        is MuseCommand.LiveTv -> "أمر Muse: التلفزيون المباشر"
        is MuseCommand.HelperToken -> "أمر Muse: ربط مساعد الشاشة"
        is MuseCommand.Sequence -> "أمر Muse: سلسلة ${cmd.keys.size} أزرار"
        is MuseCommand.SaveChannel -> "أمر Muse: حفظ قناة ${cmd.name} رقم ${cmd.number}"
        is MuseCommand.ChannelByName -> "أمر Muse: قناة ${cmd.name}"
        is MuseCommand.Screenshot -> "أمر Muse: صورة من الشاشة"
    }
}
