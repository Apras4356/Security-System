package com.securitysystem.v2.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.securitysystem.v2.SecuritySystemApp
import com.securitysystem.v2.automation.GeofenceManager
import com.securitysystem.v2.data.model.AppSettings
import com.securitysystem.v2.data.model.ConnectionDiagnostics
import com.securitysystem.v2.data.model.EventLogItem
import com.securitysystem.v2.data.model.RfAnalyticsData
import com.securitysystem.v2.data.model.RfScanResult
import com.securitysystem.v2.data.model.SoundsResponseModel
import com.securitysystem.v2.data.model.UnifiedSystemState
import com.securitysystem.v2.service.AlarmMonitorService
import com.securitysystem.v2.service.GuardWatchdogWorker
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as SecuritySystemApp
    private val repo = app.repository

    val settings: StateFlow<AppSettings> = repo.settings
    val state: StateFlow<UnifiedSystemState?> = repo.state
    val recentLogs: StateFlow<List<EventLogItem>> = repo.recentLogs
    val diagnostics: StateFlow<ConnectionDiagnostics> = repo.diagnostics

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _toast = MutableStateFlow<String?>(null)
    val toast: StateFlow<String?> = _toast.asStateFlow()

    private val _sounds = MutableStateFlow<SoundsResponseModel?>(null)
    val sounds: StateFlow<SoundsResponseModel?> = _sounds.asStateFlow()

    private val _logs = MutableStateFlow<List<EventLogItem>>(emptyList())
    val logs: StateFlow<List<EventLogItem>> = _logs.asStateFlow()

    private val _rfAnalytics = MutableStateFlow<RfAnalyticsData?>(null)
    val rfAnalytics: StateFlow<RfAnalyticsData?> = _rfAnalytics.asStateFlow()

    private val _rfScan = MutableStateFlow<RfScanResult?>(null)
    val rfScan: StateFlow<RfScanResult?> = _rfScan.asStateFlow()

    private val _rfScanning = MutableStateFlow(false)
    val rfScanning: StateFlow<Boolean> = _rfScanning.asStateFlow()

    private var foregroundPollJob: Job? = null

    fun startForegroundPolling() {
        if (foregroundPollJob?.isActive == true) return
        foregroundPollJob = viewModelScope.launch {
            while (isActive) {
                if (settings.value.isConfigured) {
                    repo.refreshStatus()
                }
                delay(3000L)
            }
        }
    }

    fun stopForegroundPolling() {
        foregroundPollJob?.cancel()
        foregroundPollJob = null
    }

    fun clearToast() {
        _toast.value = null
    }

    fun refreshNow() {
        viewModelScope.launch {
            _busy.value = true
            val res = repo.refreshStatus()
            _busy.value = false
            res.onFailure { _toast.value = it.message ?: "Refresh failed" }
        }
    }

    fun arm(delaySec: Int = settings.value.armDelaySec) {
        viewModelScope.launch {
            _busy.value = true
            val res = repo.arm(delaySec)
            _busy.value = false
            _toast.value = if (res.isSuccess) "Arm command sent (${delaySec}s)" else res.exceptionOrNull()?.message
        }
    }

    fun disarm() {
        viewModelScope.launch {
            _busy.value = true
            val res = repo.disarm()
            _busy.value = false
            _toast.value = if (res.isSuccess) "Disarm command sent" else res.exceptionOrNull()?.message
        }
    }

    fun stopAlarm() {
        viewModelScope.launch {
            _busy.value = true
            val res = repo.stopAlarm()
            _busy.value = false
            _toast.value = if (res.isSuccess) "Stop alarm sent" else res.exceptionOrNull()?.message
        }
    }

    fun triggerPanic() {
        viewModelScope.launch {
            _busy.value = true
            val res = repo.triggerAlarm()
            _busy.value = false
            _toast.value = if (res.isSuccess) "Panic alarm triggered!" else res.exceptionOrNull()?.message
        }
    }

    fun toggleSensor(key: String, enabled: Boolean) {
        viewModelScope.launch {
            val res = repo.setSensor(key, enabled)
            if (res.isFailure) _toast.value = res.exceptionOrNull()?.message
        }
    }

    fun sendIr(cmd: String) {
        viewModelScope.launch {
            val res = repo.sendIrCommand(cmd)
            _toast.value = if (res.isSuccess) "IR sent: $cmd" else res.exceptionOrNull()?.message
        }
    }

    fun loadSounds() {
        viewModelScope.launch {
            repo.fetchSounds()
                .onSuccess { _sounds.value = it }
                .onFailure { _toast.value = it.message }
        }
    }

    fun selectSound(id: String) {
        viewModelScope.launch {
            _busy.value = true
            val res = repo.selectSound(id)
            _busy.value = false
            if (res.isSuccess) {
                _toast.value = "Sound selected — syncing to Mouth…"
                loadSounds()
            } else {
                _toast.value = res.exceptionOrNull()?.message
            }
        }
    }

    fun testSpeaker() {
        viewModelScope.launch {
            val res = repo.testSpeakerSound()
            _toast.value = if (res.isSuccess) "Speaker test queued (4s)" else res.exceptionOrNull()?.message
        }
    }

    fun deleteSound(id: String) {
        viewModelScope.launch {
            val res = repo.deleteSound(id)
            if (res.isSuccess) {
                _toast.value = "Custom sound deleted"
                loadSounds()
            } else {
                _toast.value = res.exceptionOrNull()?.message
            }
        }
    }

    fun loadLogs(severity: String = "all") {
        viewModelScope.launch {
            repo.fetchLogs(severity)
                .onSuccess { _logs.value = it }
                .onFailure { _logs.value = recentLogs.value }
        }
    }

    fun loadRfAnalytics() {
        viewModelScope.launch {
            repo.fetchRfAnalytics()
                .onSuccess { _rfAnalytics.value = it }
        }
    }

    fun runRfScan() {
        viewModelScope.launch {
            _rfScanning.value = true
            repo.runRfScan()
                .onSuccess { _rfScan.value = it }
                .onFailure { _toast.value = it.message }
            _rfScanning.value = false
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        val updated = repo.updateSettings(transform)
        if (updated.guardServiceEnabled && updated.isConfigured) {
            AlarmMonitorService.start(app)
            GuardWatchdogWorker.schedule(app)
        } else {
            AlarmMonitorService.stop(app)
            GuardWatchdogWorker.cancel(app)
        }
        val geoErr = GeofenceManager.sync(app, updated)
        if (geoErr != null) {
            _toast.value = geoErr
        }
    }

    fun testLan(host: String, user: String, pass: String) {
        viewModelScope.launch {
            updateSettings { it.copy(localHost = host.trim(), localUser = user.trim().ifEmpty { "admin" }, localPass = pass) }
            _busy.value = true
            val res = repo.testLanConnection(host, user.trim().ifEmpty { "admin" }, pass)
            _busy.value = false
            if (res.isSuccess) {
                val st = res.getOrThrow()
                _toast.value = "LAN OK! RSSI ${st.wifiRssi ?: 0} dBm"
                repo.refreshStatus()
            } else {
                _toast.value = "Saved (LAN currently unreachable: ${res.exceptionOrNull()?.message ?: "timeout"})"
            }
        }
    }

    fun cloudLogin(url: String, user: String, pass: String) {
        viewModelScope.launch {
            _busy.value = true
            val res = repo.cloudLogin(url, user, pass)
            _busy.value = false
            if (res.isSuccess) {
                val r = res.getOrThrow()
                _toast.value = "Signed in as ${r.displayName} (${r.role})"
                val cfg = settings.value
                if (cfg.guardServiceEnabled) {
                    AlarmMonitorService.start(app)
                    GuardWatchdogWorker.schedule(app)
                }
            } else {
                _toast.value = res.exceptionOrNull()?.message ?: "Cloud sign-in failed"
            }
        }
    }

    fun cloudLogout() {
        viewModelScope.launch {
            repo.cloudLogout()
            _toast.value = "Signed out of Cloud Portal"
        }
    }
}
