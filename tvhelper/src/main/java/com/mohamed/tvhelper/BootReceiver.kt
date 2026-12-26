package com.mohamed.tvhelper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restarts the LAN helper service after the TV reboots. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            HelperService.start(context)
        }
    }
}
