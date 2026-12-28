package com.securitysystem.v2.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.securitysystem.v2.data.model.AppSettings
import com.securitysystem.v2.data.model.CloudLoginResult
import com.securitysystem.v2.data.model.ConnectionDiagnostics
import com.securitysystem.v2.data.model.EventLogItem
import com.securitysystem.v2.data.model.RfAnalyticsData
import com.securitysystem.v2.data.model.RfScanResult
import com.securitysystem.v2.data.model.SoundsResponseModel
import com.securitysystem.v2.data.model.TransportMode
import com.securitysystem.v2.data.model.TransportPreference
import com.securitysystem.v2.data.model.UnifiedSystemState
import com.securitysystem.v2.data.network.CloudApiClient
import com.securitysystem.v2.data.network.LanApiClient
import com.securitysystem.v2.data.prefs.SecurePrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

class SecurityRepository(
    private val lanClient: LanApiClient = LanApiClient(),
    private val cloudClient: CloudApiClient = CloudApiClient(),
    private val isOnWifiProvider: () -> Boolean,
    private val loadSettingsFn: () -> AppSettings,
    private val saveSettingsFn: (AppSettings) -> Unit,
    private val onStateBroadcast: (UnifiedSystemState) -> Unit = {}
) {
    private val refreshMutex = Mutex()

    private val _settings = MutableStateFlow(loadSettingsFn())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _state = MutableStateFlow<UnifiedSystemState?>(null)
    val state: StateFlow<UnifiedSystemState?> = _state.asStateFlow()

    private val _recentLogs = MutableStateFlow<List<EventLogItem>>(emptyList())
    val recentLogs: StateFlow<List<EventLogItem>> = _recentLogs.asStateFlow()

    private val _diagnostics = MutableStateFlow(ConnectionDiagnostics())
    val diagnostics: StateFlow<ConnectionDiagnostics> = _diagnostics.asStateFlow()

    fun updateSettings(transform: (AppSettings) -> AppSettings): AppSettings {
        val updated = transform(_settings.value)
        saveSettingsFn(updated)
        _settings.value = updated
        return updated
    }

    suspend fun refreshStatus(): Result<UnifiedSystemState> = refreshMutex.withLock {
        val cfg = _settings.value
        val onWifi = isOnWifiProvider()
        val canTryLan = cfg.effectiveLocalHost.isNotBlank() &&
            (cfg.transportPreference == TransportPreference.LAN_ONLY ||
                (cfg.transportPreference == TransportPreference.AUTO && onWifi))
        val canTryCloud = cfg.hasCloudSession &&
            (cfg.transportPreference == TransportPreference.CLOUD_ONLY ||
                cfg.transportPreference == TransportPreference.AUTO)

        var lastErr: Throwable? = null
        var lanOk = false
        var cloudOk = false

        if (!canTryLan && !canTryCloud) {
            val msg = when (cfg.transportPreference) {
                TransportPreference.LAN_ONLY -> "Local Brain IP is not configured."
                TransportPreference.CLOUD_ONLY -> "Sign in to Cloud Portal in Settings."
                TransportPreference.AUTO -> "Configure Local Brain IP or sign in to Cloud Portal."
            }
            _diagnostics.value = ConnectionDiagnostics(
                activeTransport = TransportMode.OFFLINE,
                lastError = msg,
                lastSuccessMs = _diagnostics.value.lastSuccessMs
            )
            return@withLock Result.failure(IOException(msg))
        }

        // 1. Prefer LAN when on Wi-Fi in AUTO mode (or forced LAN_ONLY)
        if (canTryLan) {
            runCatching {
                lanClient.fetchStatus(cfg.effectiveLocalHost, cfg.localUser, cfg.localPass)
            }.onSuccess { lanState ->
                lanOk = true
                // Merge cloud activeSoundName if available for richer UI
                val prev = _state.value
                val merged = if (prev != null && prev.activeSoundName.isNotBlank() && lanState.activeSoundName.isBlank() &&
                    prev.activeSoundId == lanState.mouthSyncedSoundId
                ) {
                    lanState.copy(activeSoundName = prev.activeSoundName)
                } else {
                    lanState
                }
                commitState(merged, lanOk = true, cloudOk = merged.cloudConnected == true)
                return@withLock Result.success(merged)
            }.onFailure { err ->
                lastErr = err
            }
        }

        // 2. Fallback to Cloud (or forced CLOUD_ONLY)
        if (canTryCloud) {
            runCatching {
                cloudClient.fetchStatus(cfg.cloudUrl, cfg.cloudSessionCookie, cfg.cloudUserRole)
            }.onSuccess { (cloudState, logs) ->
                cloudOk = true
                // Auto-discover local Brain IP from cloud heartbeat for future instant LAN switching
                if (cloudState.localIp.isNotBlank() && cloudState.localIp != _settings.value.discoveredLocalIp) {
                    updateSettings { it.copy(discoveredLocalIp = cloudState.localIp) }
                }
                _recentLogs.value = logs
                commitState(cloudState, lanOk = lanOk, cloudOk = true)
                return@withLock Result.success(cloudState)
            }.onFailure { err ->
                lastErr = err
            }
        }

        val errMsg = lastErr?.message ?: "Unable to reach Brain or Cloud Portal"
        _diagnostics.value = ConnectionDiagnostics(
            activeTransport = TransportMode.OFFLINE,
            lastError = errMsg,
            lastSuccessMs = _diagnostics.value.lastSuccessMs,
            lanReachable = lanOk,
            cloudReachable = cloudOk
        )
        val offlineState = _state.value?.copy(transport = TransportMode.OFFLINE, isOnline = false)
        if (offlineState != null) {
            _state.value = offlineState
            onStateBroadcast(offlineState)
        }
        Result.failure(lastErr ?: IOException(errMsg))
    }

    private fun commitState(newState: UnifiedSystemState, lanOk: Boolean, cloudOk: Boolean) {
        _state.value = newState
        _diagnostics.value = ConnectionDiagnostics(
            activeTransport = newState.transport,
            lastError = null,
            lastSuccessMs = System.currentTimeMillis(),
            lanReachable = lanOk,
            cloudReachable = cloudOk
        )
        updateSettings {
            it.copy(
                lastKnownArmed = newState.armed,
                lastKnownAlarm = newState.alarmActive,
                lastKnownJamming = newState.jammingDetected,
                lastKnownOnline = newState.isOnline,
                lastKnownTransport = newState.transport.name,
                lastKnownBatteryPct = newState.outsideBatteryPct,
                lastKnownSyncMs = newState.fetchedAtMs
            )
        }
        onStateBroadcast(newState)
    }

    suspend fun testLanConnection(host: String, user: String, pass: String): Result<UnifiedSystemState> =
        runCatching { lanClient.fetchStatus(host, user, pass) }

    suspend fun cloudLogin(url: String, username: String, password: String): Result<CloudLoginResult> =
        runCatching {
            val res = cloudClient.login(url, username, password)
            updateSettings {
                it.copy(
                    cloudUrl = CloudApiClient.normalizeBaseUrl(url),
                    cloudUsername = res.username,
                    cloudDisplayName = res.displayName,
                    cloudUserRole = res.role,
                    cloudSessionCookie = res.sessionCookie
                )
            }
            res
        }.onSuccess {
            refreshStatus()
        }

    suspend fun cloudLogout() {
        val cfg = _settings.value
        if (cfg.cloudUrl.isNotBlank() && cfg.cloudSessionCookie.isNotBlank()) {
            cloudClient.logout(cfg.cloudUrl, cfg.cloudSessionCookie)
        }
        updateSettings {
            it.copy(
                cloudSessionCookie = "",
                cloudUserRole = "member",
                cloudDisplayName = ""
            )
        }
        refreshStatus()
    }

    private suspend fun <T> executeWithFailover(
        lanBlock: suspend (AppSettings) -> T,
        cloudBlock: suspend (AppSettings) -> T
    ): Result<T> {
        val cfg = _settings.value
        val active = _state.value?.transport
        val preferLan = when (cfg.transportPreference) {
            TransportPreference.LAN_ONLY -> true
            TransportPreference.CLOUD_ONLY -> false
            TransportPreference.AUTO -> active == TransportMode.LAN || (active != TransportMode.CLOUD && isOnWifiProvider() && cfg.effectiveLocalHost.isNotBlank())
        }

        val canLan = cfg.effectiveLocalHost.isNotBlank() && cfg.transportPreference != TransportPreference.CLOUD_ONLY
        val canCloud = cfg.hasCloudSession && cfg.transportPreference != TransportPreference.LAN_ONLY

        if (preferLan && canLan) {
            val r = runCatching { lanBlock(cfg) }
            if (r.isSuccess) return r
            if (canCloud) return runCatching { cloudBlock(cfg) }
            return r
        }
        if (canCloud) {
            val r = runCatching { cloudBlock(cfg) }
            if (r.isSuccess) return r
            if (canLan && isOnWifiProvider()) return runCatching { lanBlock(cfg) }
            return r
        }
        if (canLan) {
            return runCatching { lanBlock(cfg) }
        }
        return Result.failure(IOException("No connection configured (Local Brain or Cloud Portal)."))
    }

    suspend fun arm(delaySec: Int = _settings.value.armDelaySec): Result<Unit> =
        executeWithFailover(
            lanBlock = { cfg -> lanClient.arm(cfg.effectiveLocalHost, cfg.localUser, cfg.localPass, delaySec) },
            cloudBlock = { cfg -> cloudClient.sendCommand(cfg.cloudUrl, cfg.cloudSessionCookie, "arm") }
        ).map { Unit }.also { if (it.isSuccess) refreshStatus() }

    suspend fun disarm(): Result<Unit> =
        executeWithFailover(
            lanBlock = { cfg -> lanClient.disarm(cfg.effectiveLocalHost, cfg.localUser, cfg.localPass) },
            cloudBlock = { cfg -> cloudClient.sendCommand(cfg.cloudUrl, cfg.cloudSessionCookie, "disarm") }
        ).map { Unit }.also { if (it.isSuccess) refreshStatus() }

    suspend fun stopAlarm(): Result<Unit> =
        executeWithFailover(
            lanBlock = { cfg -> lanClient.stopAlarm(cfg.effectiveLocalHost, cfg.localUser, cfg.localPass) },
            cloudBlock = { cfg -> cloudClient.sendCommand(cfg.cloudUrl, cfg.cloudSessionCookie, "stop_alarm") }
        ).map { Unit }.also { if (it.isSuccess) refreshStatus() }

    suspend fun triggerAlarm(): Result<Unit> =
        executeWithFailover(
            lanBlock = { cfg -> lanClient.triggerAlarm(cfg.effectiveLocalHost, cfg.localUser, cfg.localPass) },
            cloudBlock = { cfg -> cloudClient.sendCommand(cfg.cloudUrl, cfg.cloudSessionCookie, "trigger_alarm") }
        ).map { Unit }.also { if (it.isSuccess) refreshStatus() }

    suspend fun setSensor(key: String, enabled: Boolean): Result<Unit> {
        val cloudKey = when (key) {
            "laser" -> "laserEnabled"
            "smoke" -> "smokeEnabled"
            "wifi" -> "wifiDetectionEnabled"
            "jamming" -> "jammingDetectionEnabled"
            else -> key
        }
        return executeWithFailover(
            lanBlock = { cfg -> lanClient.toggleSensor(cfg.effectiveLocalHost, cfg.localUser, cfg.localPass, key, enabled) },
            cloudBlock = { cfg ->
                cloudClient.sendCommand(
                    cfg.cloudUrl,
                    cfg.cloudSessionCookie,
                    "set_sensors",
                    mapOf(cloudKey to enabled)
                )
            }
        ).map { Unit }.also { if (it.isSuccess) refreshStatus() }
    }

    suspend fun fetchSounds(): Result<SoundsResponseModel> =
        executeWithFailover(
            lanBlock = { cfg -> lanClient.fetchSounds(cfg.effectiveLocalHost, cfg.localUser, cfg.localPass) },
            cloudBlock = { cfg -> cloudClient.fetchSounds(cfg.cloudUrl, cfg.cloudSessionCookie) }
        )

    suspend fun selectSound(id: String): Result<Unit> =
        executeWithFailover(
            lanBlock = { cfg -> lanClient.selectSound(cfg.effectiveLocalHost, cfg.localUser, cfg.localPass, id) },
            cloudBlock = { cfg -> cloudClient.selectSound(cfg.cloudUrl, cfg.cloudSessionCookie, id) }
        ).map { Unit }.also { if (it.isSuccess) refreshStatus() }

    suspend fun testSpeakerSound(): Result<Unit> =
        executeWithFailover(
            lanBlock = { cfg -> lanClient.testSound(cfg.effectiveLocalHost, cfg.localUser, cfg.localPass) },
            cloudBlock = { cfg -> cloudClient.sendCommand(cfg.cloudUrl, cfg.cloudSessionCookie, "test_sound") }
        ).map { Unit }

    suspend fun deleteSound(id: String): Result<Unit> =
        executeWithFailover(
            lanBlock = { cfg -> lanClient.deleteSound(cfg.effectiveLocalHost, cfg.localUser, cfg.localPass, id) },
            cloudBlock = { cfg -> cloudClient.deleteSound(cfg.cloudUrl, cfg.cloudSessionCookie, id) }
        ).map { Unit }

    suspend fun fetchLogs(severity: String = "all"): Result<List<EventLogItem>> {
        val cfg = _settings.value
        if (!cfg.hasCloudSession) {
            return Result.failure(IOException("Sign in to the Cloud Portal to browse full event logs (or open Local /logs)."))
        }
        return runCatching {
            cloudClient.fetchLogs(cfg.cloudUrl, cfg.cloudSessionCookie, severity)
        }.onSuccess { list ->
            _recentLogs.value = list
        }
    }

    suspend fun fetchRfAnalytics(): Result<RfAnalyticsData> {
        val cfg = _settings.value
        val host = cfg.effectiveLocalHost
        if (host.isBlank()) return Result.failure(IOException("Local Brain IP is required for live RF spectrum analytics."))
        return runCatching { lanClient.fetchRfAnalytics(host, cfg.localUser, cfg.localPass) }
    }

    suspend fun runRfScan(): Result<RfScanResult> {
        val cfg = _settings.value
        val host = cfg.effectiveLocalHost
        if (host.isBlank()) return Result.failure(IOException("Local Brain IP is required for 2.4 GHz channel scanning."))
        return runCatching { lanClient.runRfScan(host, cfg.localUser, cfg.localPass) }
    }

    suspend fun sendIrCommand(cmd: String): Result<Unit> {
        val cfg = _settings.value
        val host = cfg.effectiveLocalHost
        if (host.isBlank()) return Result.failure(IOException("Local Brain IP is required for IR speaker control."))
        return runCatching {
            lanClient.sendIrCommand(host, cfg.localUser, cfg.localPass, cmd)
            Unit
        }
    }

    companion object {
        fun create(
            context: Context,
            onStateBroadcast: (UnifiedSystemState) -> Unit
        ): SecurityRepository {
            val appCtx = context.applicationContext
            val prefs = SecurePrefs(appCtx)
            return SecurityRepository(
                isOnWifiProvider = { isWifiConnected(appCtx) },
                loadSettingsFn = { prefs.load() },
                saveSettingsFn = { prefs.save(it) },
                onStateBroadcast = onStateBroadcast
            )
        }

        fun isWifiConnected(context: Context): Boolean {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return false
            val active = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(active) ?: return false
            return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        }
    }
}
