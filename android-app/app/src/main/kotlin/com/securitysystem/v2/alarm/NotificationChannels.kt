package com.securitysystem.v2.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager

object NotificationChannels {
    const val CHANNEL_GUARD = "guard_service_channel"
    const val CHANNEL_CRITICAL = "critical_alarm_channel"
    const val CHANNEL_AUTOMATION = "automation_channel"

    const val NOTIF_ID_GUARD = 1001
    const val NOTIF_ID_CRITICAL = 2001
    const val NOTIF_ID_AUTOMATION = 3001

    fun createAll(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val guardChannel = NotificationChannel(
            CHANNEL_GUARD,
            "Background Security Guard",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Persistent status indicator while Security System V2 monitors your home."
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
        val alarmAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val criticalChannel = NotificationChannel(
            CHANNEL_CRITICAL,
            "Critical Alarm (DND Bypass)",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Full-screen emergency alerts for intrusions, Wi-Fi jamming, and armed hub loss."
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 600, 250, 600, 250, 900)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(alarmSound, alarmAttrs)
        }

        val automationChannel = NotificationChannel(
            CHANNEL_AUTOMATION,
            "Home Wi-Fi & Geofence Automation",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Quick Arm/Disarm prompts when leaving or arriving home."
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        }

        nm.createNotificationChannels(listOf(guardChannel, criticalChannel, automationChannel))
    }
}
