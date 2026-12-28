package com.securitysystem.v2.data.model

enum class TransportMode {
    LAN,
    CLOUD,
    OFFLINE
}

enum class TransportPreference {
    AUTO,
    LAN_ONLY,
    CLOUD_ONLY
}

enum class AutomationActionMode {
    ASK_NOTIFICATION,
    AUTO_EXECUTE
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class AppLanguage {
    EN,
    EL
}

data class SensorStates(
    val laserEnabled: Boolean = true,
    val smokeEnabled: Boolean = true,
    val wifiDetectionEnabled: Boolean = true,
    val jammingDetectionEnabled: Boolean = true
)

data class AppSettings(
    val transportPreference: TransportPreference = TransportPreference.AUTO,
    val cloudUrl: String = "",
    val cloudUsername: String = "",
    val cloudSessionCookie: String = "",
    val cloudUserRole: String = "member",
    val cloudDisplayName: String = "",
    val localHost: String = "",
    val discoveredLocalIp: String = "",
    val localUser: String = "admin",
    val localPass: String = "admin",
    val armDelaySec: Int = 10,
    val guardServiceEnabled: Boolean = true,
    val pollIntervalArmedSec: Int = 5,
    val pollIntervalDisarmedSec: Int = 15,
    val dndBypassEnabled: Boolean = true,
    val maxAlarmVolumeOverride: Boolean = true,
    val alertOnArmedOffline: Boolean = true,
    val biometricForDisarm: Boolean = true,
    val biometricForPanic: Boolean = false,
    val wifiAutoEnabled: Boolean = false,
    val homeWifiSsid: String = "",
    val wifiLeaveDebounceSec: Int = 60,
    val geofenceEnabled: Boolean = false,
    val homeLat: Double = 0.0,
    val homeLng: Double = 0.0,
    val geofenceRadiusMeters: Float = 150f,
    val automationActionMode: AutomationActionMode = AutomationActionMode.ASK_NOTIFICATION,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.EN,
    val lastKnownArmed: Boolean = false,
    val lastKnownAlarm: Boolean = false,
    val lastKnownJamming: Boolean = false,
    val lastKnownOnline: Boolean = false,
    val lastKnownTransport: String = "OFFLINE",
    val lastKnownBatteryPct: Int = 0,
    val lastKnownSyncMs: Long = 0L
) {
    val effectiveLocalHost: String
        get() = localHost.trim().ifBlank { discoveredLocalIp.trim() }

    val hasCloudSession: Boolean
        get() = cloudUrl.trim().isNotBlank() && cloudSessionCookie.isNotBlank()

    val isConfigured: Boolean
        get() = effectiveLocalHost.isNotBlank() || hasCloudSession

    val isAdminOnCloud: Boolean
        get() = cloudUserRole.equals("admin", ignoreCase = true)
}

data class UnifiedSystemState(
    val armed: Boolean = false,
    val alarmActive: Boolean = false,
    val alarmReason: String = "",
    val jammingDetected: Boolean = false,
    val jammingReason: String = "",
    val deauthCount: Int = 0,
    val radarOnline: Boolean = false,
    val radarHz: Int = 0,
    val csiScore: Float = 0f,
    val csiThreshold: Float = 0.85f,
    val activeApCount: Int = 1,
    val outsideBatteryPct: Int = 0,
    val outsideBatteryV: Float = 0f,
    val mouthBtConnected: Boolean = false,
    val mouthTargetSpeaker: String = "",
    val activeSoundId: String = "",
    val activeSoundName: String = "",
    val mouthSyncStatus: String = "pending",
    val mouthSyncedSoundId: String = "",
    val localIp: String = "",
    val sensors: SensorStates = SensorStates(),
    val isOnline: Boolean = false,
    val offlineAlertSent: Boolean = false,
    val lastHeartbeatAt: Long = 0L,
    val gasValue: Int? = null,
    val laserTripped: Boolean? = null,
    val wifiRssi: Int? = null,
    val wifiChannel: Int? = null,
    val freeHeapBytes: Long? = null,
    val uptimeSec: Long? = null,
    val cloudConfigured: Boolean? = null,
    val cloudConnected: Boolean? = null,
    val cloudLastAgoSec: Long? = null,
    val sirenMicLoud: Boolean? = null,
    val transport: TransportMode = TransportMode.OFFLINE,
    val fetchedAtMs: Long = System.currentTimeMillis(),
    val pendingCommandCount: Int = 0,
    val userRole: String = "admin"
)

data class AlarmSoundItem(
    val id: String,
    val name: String,
    val nameEl: String?,
    val isBuiltin: Boolean,
    val durationSec: Float,
    val sizeBytes: Long,
    val peakPercent: Float,
    val crc32: String
)

data class SoundsResponseModel(
    val sounds: List<AlarmSoundItem>,
    val activeSoundId: String,
    val mouthSyncStatus: String,
    val mouthSyncedSoundId: String,
    val fsUsedBytes: Long? = null,
    val fsTotalBytes: Long? = null
)

data class EventLogItem(
    val id: Long,
    val ts: Long,
    val severity: String,
    val source: String,
    val event: String,
    val details: String,
    val actor: String?
)

data class RfAnalyticsData(
    val enabled: Boolean = true,
    val jammingDetected: Boolean = false,
    val jammingReason: String = "",
    val deauthWindow: Int = 0,
    val disassocWindow: Int = 0,
    val threshold: Int = 12,
    val lifetimeDeauth: Long = 0,
    val lifetimeDisassoc: Long = 0,
    val radarOnline: Boolean = false,
    val radarHz: Int = 0,
    val rssi: Int = 0,
    val channel: Int = 0,
    val disconnects: Int = 0,
    val hasAttacker: Boolean = false,
    val attackerMac: String = "",
    val attackerRssi: Int = 0,
    val routerBssid: String = "",
    val deauthHist: List<Int> = emptyList(),
    val disassocHist: List<Int> = emptyList()
)

data class RfChannelCount(val ch: Int, val count: Int)
data class RfNeighborAp(val ssid: String, val bssid: String, val ch: Int, val rssi: Int, val auth: String)
data class RfScanResult(val channels: List<RfChannelCount>, val aps: List<RfNeighborAp>)

data class ConnectionDiagnostics(
    val activeTransport: TransportMode = TransportMode.OFFLINE,
    val lastError: String? = null,
    val lastSuccessMs: Long = 0L,
    val lanReachable: Boolean = false,
    val cloudReachable: Boolean = false
)

data class CloudLoginResult(
    val username: String,
    val displayName: String,
    val role: String,
    val sessionCookie: String
)
