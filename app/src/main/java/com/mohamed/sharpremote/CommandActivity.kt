package com.mohamed.sharpremote

import android.app.Activity
import android.os.Bundle

/**
 * No-UI entry point for Muse deep-link commands (sharpremote://...).
 *
 * Deliberately NOT MainActivity: opening the remote UI for every command
 * disturbed the TV connection (a second activity/ViewModel opened a second
 * client) and yanked Mohamed out of whatever app he was in. This activity
 * shows nothing, hands the command to the app-scoped ConnectionManager,
 * and finishes immediately.
 */
class CommandActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ConnectionManager.init(this)
        val uri = intent?.data
        val cmd = if (uri?.scheme == "sharpremote") MuseCommands.parse(uri) else null
        if (cmd != null) ConnectionManager.executeCommand(cmd)
        else ConnectionManager.rejectCommand()
        finish()
    }
}
