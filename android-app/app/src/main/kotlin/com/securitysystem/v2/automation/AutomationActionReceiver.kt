package com.securitysystem.v2.automation

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import com.securitysystem.v2.SecuritySystemApp
import com.securitysystem.v2.alarm.NotificationChannels
import com.securitysystem.v2.widget.SecurityWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AutomationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val app = context.applicationContext as? SecuritySystemApp ?: return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NotificationChannels.NOTIF_ID_AUTOMATION)

        val pending = goAsync()
        scope.launch {
            try {
                val res = when (action) {
                    ACTION_ARM -> app.repository.arm()
                    ACTION_DISARM -> app.repository.disarm()
                    else -> return@launch
                }
                SecurityWidgetProvider.refreshAll(context)
                val msg = if (res.isSuccess) {
                    if (action == ACTION_ARM) "Arm command sent" else "Disarm command sent"
                } else {
                    res.exceptionOrNull()?.message ?: "Command failed"
                }
                CoroutineScope(Dispatchers.Main).launch {
                    Toast.makeText(context.applicationContext, msg, Toast.LENGTH_SHORT).show()
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_ARM = "com.securitysystem.v2.automation.ACTION_ARM"
        const val ACTION_DISARM = "com.securitysystem.v2.automation.ACTION_DISARM"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
