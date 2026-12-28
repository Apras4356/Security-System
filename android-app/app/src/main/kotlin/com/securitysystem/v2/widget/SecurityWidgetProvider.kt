package com.securitysystem.v2.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.securitysystem.v2.MainActivity
import com.securitysystem.v2.R
import com.securitysystem.v2.SecuritySystemApp
import com.securitysystem.v2.data.prefs.SecurePrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SecurityWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) {
            updateSingleWidget(context, manager, id)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        val app = context.applicationContext as? SecuritySystemApp ?: return

        when (action) {
            ACTION_ARM -> {
                val pending = goAsync()
                scope.launch {
                    try {
                        app.repository.arm()
                    } finally {
                        refreshAll(context)
                        pending.finish()
                    }
                }
            }
            ACTION_DISARM -> {
                val settings = app.repository.settings.value
                if (settings.biometricForDisarm) {
                    val authIntent = Intent(context, WidgetActionActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        putExtra(WidgetActionActivity.EXTRA_ACTION, "disarm")
                    }
                    runCatching { context.startActivity(authIntent) }
                } else {
                    val pending = goAsync()
                    scope.launch {
                        try {
                            app.repository.disarm()
                        } finally {
                            refreshAll(context)
                            pending.finish()
                        }
                    }
                }
            }
            ACTION_REFRESH -> {
                val pending = goAsync()
                scope.launch {
                    try {
                        app.repository.refreshStatus()
                    } finally {
                        refreshAll(context)
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_ARM = "com.securitysystem.v2.widget.ACTION_ARM"
        const val ACTION_DISARM = "com.securitysystem.v2.widget.ACTION_DISARM"
        const val ACTION_REFRESH = "com.securitysystem.v2.widget.ACTION_REFRESH"

        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, SecurityWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            for (id in ids) {
                updateSingleWidget(context, manager, id)
            }
        }

        private fun updateSingleWidget(
            context: Context,
            manager: AppWidgetManager,
            widgetId: Int
        ) {
            val settings = SecurePrefs(context).load()
            val views = RemoteViews(context.packageName, R.layout.widget_security)

            val statusLabel = when {
                settings.lastKnownAlarm -> "ALARM!"
                settings.lastKnownJamming -> "JAMMING!"
                settings.lastKnownArmed -> "ARMED"
                !settings.lastKnownOnline && settings.lastKnownSyncMs > 0L -> "OFFLINE"
                settings.lastKnownSyncMs == 0L -> "NOT SYNCED"
                else -> "DISARMED"
            }

            val dotRes = when {
                settings.lastKnownAlarm || settings.lastKnownJamming -> R.drawable.widget_dot_red
                settings.lastKnownArmed -> R.drawable.widget_dot_green
                else -> R.drawable.widget_dot_amber
            }

            val syncText = if (settings.lastKnownSyncMs > 0L) {
                SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(settings.lastKnownSyncMs))
            } else {
                "—"
            }
            val battText = if (settings.lastKnownBatteryPct > 0) " · Gate ${settings.lastKnownBatteryPct}%" else ""

            views.setImageViewResource(R.id.widget_status_dot, dotRes)
            views.setTextViewText(R.id.widget_status_text, statusLabel)
            views.setTextViewText(R.id.widget_transport_badge, settings.lastKnownTransport)
            views.setTextViewText(R.id.widget_subtitle, "Updated $syncText$battText")

            // Clicking header opens main app
            val openAppPi = PendingIntent.getActivity(
                context,
                10,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openAppPi)

            views.setOnClickPendingIntent(R.id.widget_btn_arm, broadcastPi(context, ACTION_ARM, 1))
            views.setOnClickPendingIntent(R.id.widget_btn_disarm, broadcastPi(context, ACTION_DISARM, 2))
            views.setOnClickPendingIntent(R.id.widget_btn_refresh, broadcastPi(context, ACTION_REFRESH, 3))

            manager.updateAppWidget(widgetId, views)
        }

        private fun broadcastPi(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, SecurityWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
    }
}
