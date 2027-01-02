package com.mohamed.tvhelper

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.content.Intent

/**
 * Handles helper links with no UI of its own, then finishes:
 *   tvhelper://open/<name>         allowlisted app by canonical name
 *   tvhelper://openlabel/<label>   any installed app by its TV label
 *   tvhelper://settings/<section>  allowlisted settings section
 *   tvhelper://play/<pkg|query>    Play Store page or search
 *   tvhelper://url/<encoded url>   allowlisted https url in TV browser
 *   tvhelper://download/<encoded>  download official .apk (optional
 *                                  |sha256hex suffix), verified, then
 *                                  install prompt on finish
 *   tvhelper://browse/<encoded>    allowlisted https url in TV browser
 *   tvhelper://search/<query>      Play Store search (Play first)
 *   tvhelper://details/<pkg>       Play Store app page
 *   tvhelper://sources             unknown-sources permission screen
 *   tvhelper://check               record install/download/SHA state
 *   tvhelper://install             re-open install prompt for last download
 *   tvhelper://channel/<name>      open a TV channel by Arabic/English name
 *   tvhelper://channels            count channels (list via GET /channels)
 *   tvhelper://tuning              tuner setup screen for a new frequency
 *   tvhelper://voice               Arabic voice-command screen
 * Outcomes are recorded for GET /result; a toast shows failures on the TV.
 */
class OpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HelperService.start(this)
        val uri = intent?.data
        val host = uri?.host?.lowercase().orEmpty()
        val arg = uri?.pathSegments?.firstOrNull().orEmpty()
        val type = when (host) {
            "open" -> "start"
            "openlabel" -> "label"
            "settings" -> "settings"
            "play" -> "play"
            "search" -> "search"
            "details" -> "details"
            "url", "browse" -> "browse"
            "browser" -> "browser"
            "download" -> "download"
            "sources" -> "sources"
            "check" -> "check"
            "install" -> "install"
            "channel" -> "channel"
            "channels" -> "channels"
            "tuning" -> "tuning"
            "voice" -> "voice"
            else -> ""
        }
        val decoded = if (type in setOf("browse", "download", "label", "play", "search", "details", "channel")) {
            Uri.decode(arg)
        } else arg
        val argOptional = type in setOf("sources", "check", "install", "channels", "tuning", "browser", "voice")
        val (ok, detail) = if (type.isEmpty() || (decoded.isEmpty() && !argOptional)) {
            false to "unknown helper link"
        } else {
            HelperCore.execute(this, type, decoded)
        }
        if (!ok || type in setOf("check", "channels")) {
            startActivity(
                Intent(this, ResultActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(ResultActivity.EXTRA_TITLE, if (ok) "مساعد الشاشة" else "متمش الأمر")
                    .putExtra(ResultActivity.EXTRA_MESSAGE, detail)
            )
        }
        finish()
    }
}
