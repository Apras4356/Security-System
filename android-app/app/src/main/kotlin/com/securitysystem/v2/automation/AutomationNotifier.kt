package com.securitysystem.v2.automation

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.securitysystem.v2.MainActivity
import com.securitysystem.v2.SecuritySystemApp
import com.securitysystem.v2.alarm.NotificationChannels
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object AutomationNotifier {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun handlePresenceEvent(context: Context, event: PresenceEvent, sourceLabel: String) {
        val app = context.applicationContext as? SecuritySystemApp ?: return
        val settings = app.repository.settings.value
        val armed = app.repository.state.value?.armed

        val decision = app.automationEngine.evaluate(
            event = event,
            isCurrentlyArmed = armed,
            mode = settings.automationActionMode,
            sourceLabel = sourceLabel
        )

        when (decision.type) {
            AutomationDecisionType.NONE -> Unit
            AutomationDecisionType.AUTO_ARM -> {
                scope.launch {
                    val res = app.repository.arm()
                    postStatus(
                        context,
                        "Auto-Armed ($sourceLabel)",
                        if (res.isSuccess) "Security System V2 arming initiated." else (res.exceptionOrNull()?.message ?: "Failed to auto-arm.")
                    )
                }
            }
            AutomationDecisionType.AUTO_DISARM -> {
                scope.launch {
                    val res = app.repository.disarm()
                    postStatus(
                        context,
                        "Auto-Disarmed ($sourceLabel)",
                        if (res.isSuccess) "Welcome home — system disarmed." else (res.exceptionOrNull()?.message ?: "Failed to auto-disarm.")
                    )
                }
            }
            AutomationDecisionType.PROMPT_ARM -> {
                postActionPrompt(
                    context = context,
                    title = "Left home ($sourceLabel)",
                    body = "Your security system is still disarmed. Arm it now?",
                    actionLabel = "Arm Now",
                    action = AutomationActionReceiver.ACTION_ARM
                )
            }
            AutomationDecisionType.PROMPT_DISARM -> {
                postActionPrompt(
                    context = context,
                    title = "Arrived home ($sourceLabel)",
                    body = "Your security system is armed. Disarm it now?",
                    actionLabel = "Disarm Now",
                    action = AutomationActionReceiver.ACTION_DISARM
                )
            }
        }
    }

    private fun postStatus(context: Context, title: String, body: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openPi = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_AUTOMATION)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .build()
        nm.notify(NotificationChannels.NOTIF_ID_AUTOMATION, notif)
    }

    private fun postActionPrompt(
        context: Context,
        title: String,
        body: String,
        actionLabel: String,
        action: String
    ) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openPi = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val actionIntent = Intent(context, AutomationActionReceiver::class.java).apply {
            this.action = action
        }
        val actionPi = PendingIntent.getBroadcast(
            context,
            if (action == AutomationActionReceiver.ACTION_ARM) 41 else 42,
            actionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, NotificationChannels.CHANNEL_AUTOMATION)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(openPi)
            .setAutoCancel(true)
            .addAction(0, actionLabel, actionPi)
            .build()
        nm.notify(NotificationChannels.NOTIF_ID_AUTOMATION, notif)
    }
}
