package com.securitysystem.v2.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.securitysystem.v2.MainActivity
import com.securitysystem.v2.SecuritySystemApp
import com.securitysystem.v2.alarm.CriticalAlertEvent
import com.securitysystem.v2.alarm.CriticalAlertStateMachine
import com.securitysystem.v2.alarm.NotificationChannels
import com.securitysystem.v2.automation.WifiAutomationMonitor
import com.securitysystem.v2.data.model.TransportMode
import com.securitysystem.v2.data.model.UnifiedSystemState
import com.securitysystem.v2.ui.alarm.CriticalAlarmActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class AlarmMonitorService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null
    private val alertMachine = CriticalAlertStateMachine()
    private var previousState: UnifiedSystemState? = null
    private var wifiMonitor: WifiAutomationMonitor? = null

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.createAll(this)
        startForegroundCompat(buildGuardNotification("Starting monitor…"))

        val app = application as SecuritySystemApp
        wifiMonitor = WifiAutomationMonitor(this, app.repository, app.automationEngine).also {
            it.start()
        }

        pollJob = serviceScope.launch {
            while (isActive) {
                val cfg = app.repository.settings.value
                if (!cfg.guardServiceEnabled) {
                    stopSelf()
                    break
                }

                if (cfg.isConfigured) {
                    val res = app.repository.refreshStatus()
                    res.onSuccess { current ->
                        updateGuardNotification(statusSummary(current))
                        val event = alertMachine.evaluate(
                            previous = previousState,
                            current = current,
                            alertOnArmedOffline = cfg.alertOnArmedOffline
                        )
                        previousState = current
                        if (event != null && cfg.dndBypassEnabled) {
                            dispatchCriticalAlert(event)
                        }
                    }.onFailure { err ->
                        val fallback = app.repository.state.value
                        if (fallback != null && fallback.armed && cfg.alertOnArmedOffline) {
                            val offline = fallback.copy(isOnline = false, transport = TransportMode.OFFLINE)
                            val event = alertMachine.evaluate(previousState, offline, true)
                            previousState = offline
                            if (event != null && cfg.dndBypassEnabled) {
                                dispatchCriticalAlert(event)
                            }
                        }
                        updateGuardNotification("Offline · ${err.message?.take(36) ?: "retrying"}")
                    }
                } else {
                    updateGuardNotification("Tap to configure Brain IP or Cloud")
                }

                val isHighPriority = app.repository.state.value?.let { it.armed || it.alarmActive || it.jammingDetected } == true
                val waitSec = if (isHighPriority) cfg.pollIntervalArmedSec else cfg.pollIntervalDisarmedSec
                delay(waitSec.coerceIn(2, 120) * 1000L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf(startId)
    }

    override fun onDestroy() {
        wifiMonitor?.stop()
        wifiMonitor = null
        pollJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NotificationChannels.NOTIF_ID_GUARD,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NotificationChannels.NOTIF_ID_GUARD, notification)
        }
    }

    private fun statusSummary(state: UnifiedSystemState): String {
        val label = when {
            state.alarmActive -> "ALARM TRIGGERED!"
            state.jammingDetected -> "WI-FI JAMMING!"
            state.armed -> "Armed"
            !state.isOnline -> "Hub Offline"
            else -> "Disarmed"
        }
        val via = when (state.transport) {
            TransportMode.LAN -> "LAN"
            TransportMode.CLOUD -> "Cloud"
            TransportMode.OFFLINE -> "Offline"
        }
        return "$label · via $via"
    }

    private fun buildGuardNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, NotificationChannels.CHANNEL_GUARD)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle("Security System V2")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun updateGuardNotification(text: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NotificationChannels.NOTIF_ID_GUARD, buildGuardNotification(text))
    }

    private fun dispatchCriticalAlert(event: CriticalAlertEvent) {
        val alarmIntent = CriticalAlarmActivity.createIntent(
            context = this,
            title = event.title,
            reason = event.reason,
            transportLabel = event.transport.name,
            isTest = false
        )
        val fullScreenPi = PendingIntent.getActivity(
            this,
            NotificationChannels.NOTIF_ID_CRITICAL,
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(this, NotificationChannels.CHANNEL_CRITICAL)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle(event.title)
            .setContentText(event.reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText(event.reason))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setOngoing(true)
            .setFullScreenIntent(fullScreenPi, true)
            .setContentIntent(fullScreenPi)
            .build()

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NotificationChannels.NOTIF_ID_CRITICAL, notif)

        // Also attempt immediate launch when allowed
        runCatching { startActivity(alarmIntent) }
    }

    companion object {
        fun start(context: Context) {
            val intent = Intent(context, AlarmMonitorService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AlarmMonitorService::class.java))
        }
    }
}
