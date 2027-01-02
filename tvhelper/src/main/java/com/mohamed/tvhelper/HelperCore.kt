package com.mohamed.tvhelper

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import org.json.JSONObject
import java.net.URL
import java.util.UUID

/** Last command outcome, readable over HTTP at GET /result. */
object ResultStore {
    @Volatile var last: JSONObject = JSONObject()
        .put("ok", true).put("action", "none").put("detail", "no command yet")
        .put("status", "unknown")
        .put("time", 0L)

    fun record(ok: Boolean, action: String, detail: String) {
        val status = when {
            detail.startsWith("status=confirmed") -> "confirmed"
            detail.startsWith("status=unknown") -> "unknown"
            detail.startsWith("status=failed") -> "failed"
            ok -> "confirmed"
            else -> "failed"
        }
        last = JSONObject()
            .put("ok", ok).put("action", action).put("detail", detail)
            .put("status", status)
            .put("time", System.currentTimeMillis())
    }
}

/** Pairing token shown on the TV screen; required for every HTTP call. */
object HelperToken {
    fun get(context: Context): String {
        val prefs = context.getSharedPreferences("helper", Context.MODE_PRIVATE)
        var token = prefs.getString("token", null)
        if (token.isNullOrEmpty()) {
            token = UUID.randomUUID().toString().replace("-", "").substring(0, 10)
            prefs.edit().putString("token", token).apply()
        }
        return token
    }
}

/**
 * Single command dispatcher used by both entry points:
 * OpenActivity (tvhelper:// links from the remote protocol) and
 * HelperService (HTTP on the LAN). Every outcome lands in ResultStore.
 */
object HelperCore {

    // Hosts the helper may open in the TV browser / download APKs from.
    // HTTPS only. Install always needs Mohamed's confirmation on the TV;
    // nothing installs silently.
    private val URL_HOSTS = setOf(
        "github.com", "objects.githubusercontent.com",
        "release-assets.githubusercontent.com", "raw.githubusercontent.com",
        "play.google.com", "dl.google.com",
        "www.youtube.com", "youtube.com", "www.netflix.com", "netflix.com",
        "www.shahid.net", "shahid.mbc.net", "www.primevideo.com", "primevideo.com",
        "www.google.com", "google.com", "www.videolan.org", "videolan.org"
    )

    private val PACKAGE_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    fun isAllowedUrl(raw: String): Boolean = try {
        val url = URL(raw)
        url.protocol == "https" && url.host.lowercase() in URL_HOSTS
    } catch (_: Exception) {
        false
    }

    // APK downloads: official sources only (GitHub releases of known
    // projects, Google). Play Store is always the first choice for apps;
    // direct APK is the fallback and still needs Mohamed's install tap.
    private val APK_HOSTS = setOf(
        "github.com", "objects.githubusercontent.com",
        "release-assets.githubusercontent.com", "dl.google.com"
    )

    fun isOfficialApkUrl(raw: String): Boolean = try {
        val url = URL(raw)
        url.protocol == "https" && url.host.lowercase() in APK_HOSTS
    } catch (_: Exception) {
        false
    }

    /** Returns (ok, detail). */
    fun execute(
        context: Context, type: String, arg: String, sha256: String = ""
    ): Pair<Boolean, String> {
        val result: Pair<Boolean, String> = when (type.lowercase()) {
            "start", "open", "app-name" -> {
                val label = AppLauncher.open(context, arg)
                if (label != null) true to "launch requested: $label" else false to "app not found: $arg"
            }
            "app", "label", "openlabel" -> {
                val label = AppLauncher.openByLabel(context, arg)
                if (label != null) true to "launch requested: $label" else false to "label not found: $arg"
            }
            "pkg", "package" -> {
                val label = openByPackage(context, arg)
                if (label != null) true to "launch requested: $label" else false to "package not launchable: $arg"
            }
            "settings" -> {
                val label = SettingsCatalog.open(context, arg)
                if (label != null) true to "launch requested settings: $label"
                else false to "settings section unknown: $arg"
            }
            "browser" -> {
                if (arg.isBlank() || arg == "-") {
                    if (openView(context, Uri.parse("https://www.google.com")))
                        true to "launch requested browser"
                    else false to "no browser handled the url"
                } else if (!isAllowedUrl(arg)) false to "url host not allowlisted"
                else if (openView(context, Uri.parse(arg))) true to "launch requested url in browser"
                else false to "no browser handled the url"
            }
            "url", "browse" -> {
                if (!isAllowedUrl(arg)) false to "url host not allowlisted"
                else if (openView(context, Uri.parse(arg))) true to "launch requested url in browser"
                else false to "no browser handled the url"
            }
            "play", "playstore", "search", "details" -> openPlay(context, arg)
            "sources", "unknownsources" -> openUnknownSources(context)
            "download" -> {
                // arg may be "<url>|<sha256hex>" from a deep link.
                val url = arg.substringBefore('|')
                val sha = sha256.ifEmpty { arg.substringAfter('|', "") }
                Downloader.start(context, url, sha)
            }
            "home" -> openHome(context)
            "back" -> {
                if (ScreenshotService.performGlobalBack()) true to "went back"
                else false to "status=failed خدمة مساعد الشاشة مش مفعّلة في إمكانية الوصول، فمقدرش أضغط رجوع بره شاشة الأوامر"
            }
            "volume_up" -> adjustVolume(context, arg, raise = true)
            "volume_down" -> adjustVolume(context, arg, raise = false)
            "mute" -> toggleMute(context)
            "voice" -> {
                try {
                    context.startActivity(
                        Intent(context, VoiceActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    true to "opened voice commands"
                } catch (e: Exception) {
                    false to "status=failed مقدرتش أفتح شاشة الأوامر الصوتية: ${e.message}"
                }
            }
            "channel" -> ChannelStore.openByName(context, arg)
            "channels" -> {
                val json = ChannelStore.channelsJson(context)
                val count = json.optInt("count")
                if (json.optBoolean("ok")) {
                    true to "status=confirmed $count channels; GET /channels for the list"
                } else {
                    false to "status=failed ${json.optString("error", "channel read failed")}"
                }
            }
            "tuning", "transponder", "frequency" -> ChannelStore.openTuning(context)
            "check" -> true to checkDetail(context)
            "install" -> Downloader.installLast(context)
            else -> false to "unknown command type: $type"
        }
        ResultStore.record(result.first, "$type:$arg", result.second)
        return result
    }

    /**
     * Unknown-sources permission screen for this helper, so Mohamed can
     * allow installs from it. He flips the switch himself.
     */
    fun openUnknownSources(context: Context): Pair<Boolean, String> {
        if (context.packageManager.canRequestPackageInstalls()) {
            return true to "installs from helper already allowed"
        }
        val intent = Intent(
            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true to "opened unknown-sources screen; allow installs from helper"
        } catch (_: Exception) {
            val fallback = SettingsCatalog.open(context, "security")
            if (fallback != null) true to "opened security settings"
            else false to "unknown-sources screen not available"
        }
    }

    fun checkDetail(context: Context): String {
        val download = Downloader.status(context)
        return "canInstall=${download.optBoolean("canInstall")} " +
            "download=${download.optString("state")} " +
            "file=${download.optString("file")} " +
            "shaVerified=${download.optBoolean("shaVerified")}"
    }

    /** Home screen, via the standard HOME intent. */
    fun openHome(context: Context): Pair<Boolean, String> {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true to "launch requested home"
        } catch (e: Exception) {
            false to "status=failed مقدرتش أرجع للرئيسية: ${e.message}"
        }
    }

    /** Volume steps (arg = count, clamped 1..10) with the TV volume UI. */
    fun adjustVolume(context: Context, arg: String, raise: Boolean): Pair<Boolean, String> {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false to "status=failed خدمة الصوت مش متاحة"
        val steps = (arg.toIntOrNull() ?: 1).coerceIn(1, 10)
        val direction = if (raise) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        val before = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        repeat(steps) {
            audio.adjustStreamVolume(
                AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI
            )
        }
        val after = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        // Confirm the level really moved; never claim success at the limit.
        if (after == before) {
            return false to if (raise) {
                "status=failed الصوت على آخره أصلًا ($after)"
            } else {
                "status=failed الصوت واطي على الآخر أصلًا ($after)"
            }
        }
        return true to "volume $before->$after"
    }

    fun toggleMute(context: Context): Pair<Boolean, String> {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false to "status=failed خدمة الصوت مش متاحة"
        val before = audio.isStreamMute(AudioManager.STREAM_MUSIC)
        audio.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            AudioManager.ADJUST_TOGGLE_MUTE,
            AudioManager.FLAG_SHOW_UI
        )
        val after = audio.isStreamMute(AudioManager.STREAM_MUSIC)
        if (after == before) return false to "status=failed كتم الصوت ما اتغيرش"
        return true to if (after) "muted" else "unmuted"
    }

    fun openByPackage(context: Context, pkg: String): String? {
        if (!PACKAGE_REGEX.matches(pkg)) return null
        val pm = context.packageManager
        val intent = pm.getLeanbackLaunchIntentForPackage(pkg)
            ?: pm.getLaunchIntentForPackage(pkg)
            ?: return null
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            pkg
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Google Play on TV: a package name opens its store page, anything
     * else is a store search. Installing stays Mohamed's tap in Play.
     */
    fun openPlay(context: Context, arg: String): Pair<Boolean, String> {
        val query = arg.trim()
        if (query.isEmpty() || query.length > 100) return false to "empty play query"
        val marketUri = if (PACKAGE_REGEX.matches(query)) {
            Uri.parse("market://details?id=$query")
        } else {
            Uri.parse("market://search?q=${Uri.encode(query)}&c=apps")
        }
        if (openView(context, marketUri)) return true to "opened Play Store: $query"
        // Fallback: Play web page in the TV browser.
        val webUri = if (PACKAGE_REGEX.matches(query)) {
            Uri.parse("https://play.google.com/store/apps/details?id=$query")
        } else {
            Uri.parse("https://play.google.com/store/search?q=${Uri.encode(query)}&c=apps")
        }
        return if (openView(context, webUri)) true to "opened Play web page: $query"
        else false to "Play Store not available"
    }

    fun openView(context: Context, uri: Uri): Boolean = try {
        val intent = Intent(Intent.ACTION_VIEW, uri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        false
    }
}
