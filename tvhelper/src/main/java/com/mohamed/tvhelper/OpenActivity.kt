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
 * A toast is the only feedback, so a failed match is visible on the TV
 * instead of failing silently.
 */
class OpenActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent?.data
        val arg = uri?.pathSegments?.firstOrNull().orEmpty()
        val launched = when (uri?.host?.lowercase()) {
            "open" -> if (arg.isEmpty()) null else AppLauncher.open(this, arg)
            "openlabel" -> AppLauncher.openByLabel(this, Uri.decode(arg))
            "settings" -> if (arg.isEmpty()) null else SettingsCatalog.open(this, arg)
            else -> null
        }
        if (launched == null) {
            Toast.makeText(this, "مساعد الشاشة: مش لاقي «$arg»", Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
