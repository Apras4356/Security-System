package com.securitysystem.v2.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.securitysystem.v2.automation.GeofenceManager
import com.securitysystem.v2.data.prefs.SecurePrefs

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val settings = SecurePrefs(context).load()
        if (settings.guardServiceEnabled) {
            AlarmMonitorService.start(context)
            GuardWatchdogWorker.schedule(context)
        }
        if (settings.geofenceEnabled) {
            GeofenceManager.sync(context, settings)
        }
    }
}
