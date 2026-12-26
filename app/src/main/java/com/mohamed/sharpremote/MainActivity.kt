package com.mohamed.sharpremote

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels

class MainActivity : ComponentActivity() {
    private val vm: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SharpRemoteApp(vm) }
        handleCommandIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleCommandIntent(intent)
    }

    /** Deep links sharpremote://... — allowlist parsing lives in MuseCommands. */
    private fun handleCommandIntent(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme != "sharpremote") return
        val cmd = MuseCommands.parse(uri)
        if (cmd != null) vm.executeCommand(cmd) else vm.rejectCommand()
    }

    override fun onResume() {
        super.onResume()
        vm.onResume()
    }
}
