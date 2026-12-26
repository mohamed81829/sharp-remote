package com.mohamed.tvhelper

import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.widget.Toast

/**
 * Handles helper links with no UI of its own, then finishes:
 *   tvhelper://open/<name>         allowlisted app by canonical name
 *   tvhelper://openlabel/<label>   any installed app by its TV label
 *   tvhelper://settings/<section>  allowlisted settings section
 *   tvhelper://play/<pkg|query>    Play Store page or search
 *   tvhelper://url/<encoded url>   allowlisted https url in TV browser
 *   tvhelper://download/<encoded>  download .apk, install prompt on finish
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
            "url" -> "url"
            "download" -> "download"
            else -> ""
        }
        val decoded = if (type == "url" || type == "download" || type == "label" || type == "play") {
            Uri.decode(arg)
        } else arg
        val (ok, detail) = if (type.isEmpty() || decoded.isEmpty()) {
            false to "unknown helper link"
        } else {
            HelperCore.execute(this, type, decoded)
        }
        if (!ok) {
            Toast.makeText(this, "مساعد الشاشة: $detail", Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
