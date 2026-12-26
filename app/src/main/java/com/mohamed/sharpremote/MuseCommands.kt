package com.mohamed.sharpremote

import android.net.Uri
import android.view.KeyEvent

/**
 * Command interface for Muse (and any other local caller) via deep links:
 *
 *   sharpremote://key/VOLUME_UP            one key press
 *   sharpremote://key/VOLUME_UP?repeat=3   repeat (capped)
 *   sharpremote://open/youtube             fixed app links only
 *   sharpremote://open/netflix
 *   sharpremote://open/yacine              Yacine TV (known package variants)
 *   sharpremote://open/tv                  return to live TV
 *   sharpremote://sequence/home,down,down,ok
 *
 * Security: strict allowlist. No arbitrary URLs, no arbitrary key codes,
 * sequence length and repeat count are capped. Anything else is rejected.
 */
sealed interface MuseCommand {
    data class Key(val code: Int, val repeat: Int = 1) : MuseCommand
    data class Open(val urls: List<String>, val label: String) : MuseCommand
    data class Sequence(val keys: List<Int>) : MuseCommand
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

    // Yacine TV has no single canonical package: several unrelated builds use
    // the name. Try known package variants as launcher intents (a missing
    // package is a no-op on the TV, unlike market:// which opens Play Store).
    // Most likely smart-TV variant last so it wins if several are installed.
    private fun launchIntent(pkg: String): String =
        "intent:#Intent;action=android.intent.action.MAIN;" +
            "category=android.intent.category.LAUNCHER;package=$pkg;end"

    private val APPS: Map<String, Pair<List<String>, String>> = mapOf(
        "youtube" to (listOf("https://www.youtube.com") to "YouTube"),
        "netflix" to (listOf("https://www.netflix.com/title") to "Netflix"),
        "yacine" to (listOf(
            "com.nilesattv.tilfazarab",
            "com.yacinetv.marouaneai",
            "com.yacinetvapps.sportlive",
            "com.yacinetv.app",
            "com.yacine.tv.smart"
        ).map(::launchIntent) to "Yacine TV")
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
            "open" -> when (arg.lowercase()) {
                "tv", "livetv", "live_tv" -> MuseCommand.Key(KeyEvent.KEYCODE_TV)
                else -> {
                    val (urls, label) = APPS[arg.lowercase()] ?: return null
                    MuseCommand.Open(urls, label)
                }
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
        is MuseCommand.Sequence -> "أمر Muse: سلسلة ${cmd.keys.size} أزرار"
    }
}
