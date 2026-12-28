package com.securitysystem.v2.data.network

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.securitysystem.v2.data.model.AlarmSoundItem
import com.securitysystem.v2.data.model.RfAnalyticsData
import com.securitysystem.v2.data.model.RfChannelCount
import com.securitysystem.v2.data.model.RfNeighborAp
import com.securitysystem.v2.data.model.RfScanResult
import com.securitysystem.v2.data.model.SensorStates
import com.securitysystem.v2.data.model.SoundsResponseModel
import com.securitysystem.v2.data.model.TransportMode
import com.securitysystem.v2.data.model.UnifiedSystemState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class LanApiClient(
    private val connectTimeoutMs: Long = 1500L,
    private val readTimeoutMs: Long = 2500L
) {
    private val gson = Gson()
    private val emptyJson = "{}".toRequestBody("application/json".toMediaType())

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
        .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
        .writeTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    private val scanClient: OkHttpClient = client.newBuilder()
        .readTimeout(12_000L, TimeUnit.MILLISECONDS)
        .build()

    suspend fun fetchStatus(host: String, user: String, pass: String): UnifiedSystemState =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(host)
            val body = executeGet(client, "$base/status_data", user, pass)
            parseStatusJson(body, base)
        }

    suspend fun arm(host: String, user: String, pass: String, delaySec: Int) =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(host)
            executeGet(client, "$base/arm_mesh?t=${delaySec.coerceIn(1, 120)}", user, pass)
        }

    suspend fun disarm(host: String, user: String, pass: String) =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(host)
            executeGet(client, "$base/stop", user, pass)
        }

    suspend fun stopAlarm(host: String, user: String, pass: String) =
        disarm(host, user, pass)

    suspend fun triggerAlarm(host: String, user: String, pass: String) =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(host)
            executeGet(client, "$base/alarm", user, pass)
        }

    suspend fun toggleSensor(host: String, user: String, pass: String, key: String, value: Boolean) =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(host)
            val v = if (value) "1" else "0"
            val encKey = URLEncoder.encode(key, "UTF-8")
            executePost(client, "$base/api/toggle_sensor?key=$encKey&val=$v", user, pass)
        }

    suspend fun fetchSounds(host: String, user: String, pass: String): SoundsResponseModel =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(host)
            val body = executeGet(client, "$base/api/local_sounds", user, pass)
            val obj = gson.fromJson(body, JsonObject::class.java)
            val list = mutableListOf<AlarmSoundItem>()
            obj.getAsJsonArray("sounds")?.forEach { el ->
                val s = el.asJsonObject
                list.add(
                    AlarmSoundItem(
                        id = s.str("id"),
                        name = s.str("name"),
                        nameEl = s.strOrNull("nameEl"),
                        isBuiltin = s.bool("builtin"),
                        durationSec = s.float("dur"),
                        sizeBytes = s.long("size"),
                        peakPercent = s.float("peak", 99f),
                        crc32 = s.str("crc")
                    )
                )
            }
            SoundsResponseModel(
                sounds = list,
                activeSoundId = obj.str("activeSoundId"),
                mouthSyncStatus = obj.str("syncStatus", "pending"),
                mouthSyncedSoundId = obj.str("activeSoundId"),
                fsUsedBytes = obj.longOrNull("fsUsed"),
                fsTotalBytes = obj.longOrNull("fsTotal")
            )
        }

    suspend fun selectSound(host: String, user: String, pass: String, id: String) =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(host)
            val enc = URLEncoder.encode(id, "UTF-8")
            executePost(client, "$base/api/local_sounds/select?id=$enc", user, pass)
        }

    suspend fun testSound(host: String, user: String, pass: String) =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(host)
            executePost(client, "$base/api/local_sounds/test", user, pass)
        }

    suspend fun deleteSound(host: String, user: String, pass: String, id: String) =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(host)
            val enc = URLEncoder.encode(id, "UTF-8")
            executePost(client, "$base/api/local_sounds/delete?id=$enc", user, pass)
        }

    suspend fun fetchRfAnalytics(host: String, user: String, pass: String): RfAnalyticsData =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(host)
            val body = executeGet(client, "$base/api/rf_analytics", user, pass)
            val o = gson.fromJson(body, JsonObject::class.java)
            RfAnalyticsData(
                enabled = o.bool("enabled", true),
                jammingDetected = o.bool("jammingDetected"),
                jammingReason = o.str("jammingReason"),
                deauthWindow = o.int("deauthWindow"),
                disassocWindow = o.int("disassocWindow"),
                threshold = o.int("threshold", 12),
                lifetimeDeauth = o.long("lifetimeDeauth"),
                lifetimeDisassoc = o.long("lifetimeDisassoc"),
                radarOnline = o.bool("radarOnline"),
                radarHz = o.int("radarHz"),
                rssi = o.int("rssi"),
                channel = o.int("channel"),
                disconnects = o.int("disconnects"),
                hasAttacker = o.bool("hasAttacker"),
                attackerMac = o.str("attackerMac"),
                attackerRssi = o.int("attackerRssi"),
                routerBssid = o.str("routerBssid"),
                deauthHist = o.intList("deauthHist"),
                disassocHist = o.intList("disassocHist")
            )
        }

    suspend fun runRfScan(host: String, user: String, pass: String): RfScanResult =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(host)
            val body = executeGet(scanClient, "$base/api/rf_scan", user, pass)
            val o = gson.fromJson(body, JsonObject::class.java)
            val chs = mutableListOf<RfChannelCount>()
            o.getAsJsonArray("channels")?.forEach { el ->
                val c = el.asJsonObject
                chs.add(RfChannelCount(c.int("ch"), c.int("count")))
            }
            val aps = mutableListOf<RfNeighborAp>()
            o.getAsJsonArray("aps")?.forEach { el ->
                val a = el.asJsonObject
                aps.add(
                    RfNeighborAp(
                        ssid = a.str("ssid", "<hidden>"),
                        bssid = a.str("bssid"),
                        ch = a.int("ch"),
                        rssi = a.int("rssi"),
                        auth = a.str("auth")
                    )
                )
            }
            RfScanResult(channels = chs, aps = aps)
        }

    suspend fun sendIrCommand(host: String, user: String, pass: String, cmd: String) =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(host)
            val enc = URLEncoder.encode(cmd, "UTF-8")
            executeGet(client, "$base/api/ir?cmd=$enc", user, pass)
        }

    internal fun parseStatusJson(body: String, baseUrl: String): UnifiedSystemState {
        val o = gson.fromJson(body, JsonObject::class.java)
            ?: throw IOException("Empty LAN status response")
        val s = o.getAsJsonObject("sensors")
        val sensors = SensorStates(
            laserEnabled = s?.bool("laser", true) ?: true,
            smokeEnabled = s?.bool("smoke", true) ?: true,
            wifiDetectionEnabled = s?.bool("wifi", true) ?: true,
            jammingDetectionEnabled = s?.bool("jamming", true) ?: true
        )
        val rawHost = baseUrl.removePrefix("http://").removePrefix("https://").substringBefore("/")
        return UnifiedSystemState(
            armed = o.bool("armed"),
            alarmActive = o.bool("alarmActive"),
            alarmReason = o.str("alarmReason"),
            jammingDetected = o.bool("jammingDetected"),
            jammingReason = o.str("jammingReason"),
            deauthCount = o.int("deauthCount"),
            radarOnline = o.bool("radarOnline"),
            radarHz = o.int("radarHz"),
            csiScore = o.float("csiScore"),
            csiThreshold = o.float("csiThreshold", 0.85f),
            outsideBatteryPct = o.int("battPct"),
            outsideBatteryV = o.float("voltage"),
            mouthBtConnected = o.bool("mouthBtConnected"),
            mouthSyncedSoundId = o.str("mouthSyncedSoundId"),
            activeSoundId = o.str("mouthSyncedSoundId"),
            mouthSyncStatus = o.str("mouthSyncStatus", "pending"),
            localIp = rawHost,
            sensors = sensors,
            isOnline = true,
            lastHeartbeatAt = System.currentTimeMillis(),
            gasValue = o.intOrNull("gasValue"),
            laserTripped = o.boolOrNull("laserTripped"),
            wifiRssi = o.intOrNull("rssi"),
            wifiChannel = o.intOrNull("channel"),
            freeHeapBytes = o.longOrNull("freeHeap"),
            uptimeSec = o.longOrNull("uptimeSec"),
            cloudConfigured = o.boolOrNull("cloudConfigured"),
            cloudConnected = o.boolOrNull("cloudConnected"),
            cloudLastAgoSec = o.longOrNull("cloudLastAgoSec"),
            sirenMicLoud = o.boolOrNull("siren"),
            transport = TransportMode.LAN,
            fetchedAtMs = System.currentTimeMillis(),
            userRole = "admin"
        )
    }

    private fun executeGet(httpClient: OkHttpClient, url: String, user: String, pass: String): String {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", Credentials.basic(user, pass))
            .get()
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException(
                    if (resp.code == 401) "LAN HTTP 401: Wrong local Brain credentials"
                    else "LAN HTTP ${resp.code}"
                )
            }
            return resp.body?.string() ?: ""
        }
    }

    private fun executePost(httpClient: OkHttpClient, url: String, user: String, pass: String): String {
        val req = Request.Builder()
            .url(url)
            .header("Authorization", Credentials.basic(user, pass))
            .post(emptyJson)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IOException(
                    if (resp.code == 401) "LAN HTTP 401: Wrong local Brain credentials"
                    else "LAN HTTP ${resp.code}"
                )
            }
            return resp.body?.string() ?: ""
        }
    }

    companion object {
        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) throw IOException("Local Brain host is not set")
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "http://$trimmed"
            }
        }
    }
}

internal fun JsonObject.str(key: String, default: String = ""): String =
    get(key)?.takeIf { !it.isJsonNull }?.asString ?: default

internal fun JsonObject.strOrNull(key: String): String? =
    get(key)?.takeIf { !it.isJsonNull }?.asString

internal fun JsonObject.bool(key: String, default: Boolean = false): Boolean =
    get(key)?.takeIf { !it.isJsonNull }?.asBoolean ?: default

internal fun JsonObject.boolOrNull(key: String): Boolean? =
    get(key)?.takeIf { !it.isJsonNull }?.asBoolean

internal fun JsonObject.int(key: String, default: Int = 0): Int =
    get(key)?.takeIf { !it.isJsonNull }?.asInt ?: default

internal fun JsonObject.intOrNull(key: String): Int? =
    get(key)?.takeIf { !it.isJsonNull }?.asInt

internal fun JsonObject.long(key: String, default: Long = 0L): Long =
    get(key)?.takeIf { !it.isJsonNull }?.asLong ?: default

internal fun JsonObject.longOrNull(key: String): Long? =
    get(key)?.takeIf { !it.isJsonNull }?.asLong

internal fun JsonObject.float(key: String, default: Float = 0f): Float =
    get(key)?.takeIf { !it.isJsonNull }?.asFloat ?: default

internal fun JsonObject.intList(key: String): List<Int> {
    val arr: JsonArray = getAsJsonArray(key) ?: return emptyList()
    return arr.mapNotNull { runCatching { it.asInt }.getOrNull() }
}
