package com.securitysystem.v2

import android.app.Application
import com.securitysystem.v2.alarm.NotificationChannels
import com.securitysystem.v2.automation.AutomationEngine
import com.securitysystem.v2.automation.GeofenceManager
import com.securitysystem.v2.data.repository.SecurityRepository
import com.securitysystem.v2.service.AlarmMonitorService
import com.securitysystem.v2.service.GuardWatchdogWorker
import com.securitysystem.v2.widget.SecurityWidgetProvider

class SecuritySystemApp : Application() {
    lateinit var repository: SecurityRepository
        private set

    val automationEngine = AutomationEngine()

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.createAll(this)

        repository = SecurityRepository.create(
            context = this,
            onStateBroadcast = {
                SecurityWidgetProvider.refreshAll(this)
            }
        )

        val settings = repository.settings.value
        if (settings.guardServiceEnabled && settings.isConfigured) {
            AlarmMonitorService.start(this)
            GuardWatchdogWorker.schedule(this)
        }
        if (settings.geofenceEnabled) {
            GeofenceManager.sync(this, settings)
        }
    }
}
