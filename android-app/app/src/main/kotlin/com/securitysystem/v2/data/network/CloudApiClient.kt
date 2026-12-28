package com.securitysystem.v2.data.network

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.securitysystem.v2.data.model.AlarmSoundItem
import com.securitysystem.v2.data.model.CloudLoginResult
import com.securitysystem.v2.data.model.EventLogItem
import com.securitysystem.v2.data.model.SensorStates
import com.securitysystem.v2.data.model.SoundsResponseModel
import com.securitysystem.v2.data.model.TransportMode
import com.securitysystem.v2.data.model.UnifiedSystemState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class CloudApiClient(
    private val connectTimeoutMs: Long = 8_000L,
    private val readTimeoutMs: Long = 10_000L
) {
    private val gson = Gson()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
        .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
        .writeTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
        .build()

    suspend fun login(baseUrl: String, username: String, password: String): CloudLoginResult =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(baseUrl)
            val payload = JsonObject().apply {
                addProperty("username", username.trim())
                addProperty("password", password)
            }
            val req = Request.Builder()
                .url("$base/api/auth/login")
                .post(payload.toString().toRequestBody(jsonType))
                .build()

            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                if (!resp.isSuccessful) {
                    throw IOException(extractError(body, "Cloud login failed (${resp.code})"))
                }
                val sessionCookie = resp.headers("Set-Cookie")
                    .firstOrNull { it.startsWith("$SESSION_COOKIE=") }
                    ?.substringBefore(";")
                    ?: throw IOException("Server did not return a session cookie")
                val userObj = gson.fromJson(body, JsonObject::class.java)?.getAsJsonObject("user")
                    ?: throw IOException("Malformed login response")
                CloudLoginResult(
                    username = userObj.str("username", username),
                    displayName = userObj.str("displayName", username),
                    role = userObj.str("role", "member"),
                    sessionCookie = sessionCookie
                )
            }
        }

    suspend fun logout(baseUrl: String, sessionCookie: String) = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(baseUrl)
        runCatching {
            executePost(base, "/api/auth/logout", sessionCookie, JsonObject())
        }
    }

    suspend fun fetchStatus(
        baseUrl: String,
        sessionCookie: String,
        userRole: String
    ): Pair<UnifiedSystemState, List<EventLogItem>> = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(baseUrl)
        val body = executeGet(base, "/api/status", sessionCookie)
        parseStatusJson(body, userRole)
    }

    suspend fun sendCommand(
        baseUrl: String,
        sessionCookie: String,
        type: String,
        payload: Map<String, Any?>? = null
    ) = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(baseUrl)
        val root = JsonObject().apply {
            addProperty("type", type)
            if (payload != null) {
                add("payload", gson.toJsonTree(payload))
            }
        }
        executePost(base, "/api/commands", sessionCookie, root)
    }

    suspend fun fetchLogs(
        baseUrl: String,
        sessionCookie: String,
        severity: String? = null,
        limit: Int = 100
    ): List<EventLogItem> = withContext(Dispatchers.IO) {
        val base = normalizeBaseUrl(baseUrl)
        val q = buildString {
            append("/api/logs?limit=$limit")
            if (!severity.isNullOrBlank() && severity != "all") {
                append("&severity=").append(URLEncoder.encode(severity, "UTF-8"))
            }
        }
        val body = executeGet(base, q, sessionCookie)
        val root = gson.fromJson(body, JsonObject::class.java)
        val list = mutableListOf<EventLogItem>()
        root?.getAsJsonArray("logs")?.forEach { el ->
            list.add(parseLogItem(el.asJsonObject))
        }
        list
    }

    suspend fun fetchSounds(baseUrl: String, sessionCookie: String): SoundsResponseModel =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(baseUrl)
            val body = executeGet(base, "/api/sounds", sessionCookie)
            val root = gson.fromJson(body, JsonObject::class.java)
            val list = mutableListOf<AlarmSoundItem>()
            root?.getAsJsonArray("sounds")?.forEach { el ->
                val s = el.asJsonObject
                list.add(
                    AlarmSoundItem(
                        id = s.str("id"),
                        name = s.str("name"),
                        nameEl = s.strOrNull("nameEl"),
                        isBuiltin = s.bool("isBuiltin"),
                        durationSec = s.float("durationSec"),
                        sizeBytes = s.long("sizeBytes"),
                        peakPercent = s.float("peakPercent", 99f),
                        crc32 = s.str("crc32")
                    )
                )
            }
            SoundsResponseModel(
                sounds = list,
                activeSoundId = root?.str("activeSoundId") ?: "",
                mouthSyncStatus = root?.str("mouthSyncStatus", "pending") ?: "pending",
                mouthSyncedSoundId = root?.str("mouthSyncedSoundId") ?: ""
            )
        }

    suspend fun selectSound(baseUrl: String, sessionCookie: String, id: String) =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(baseUrl)
            val enc = URLEncoder.encode(id, "UTF-8")
            executePost(base, "/api/sounds/$enc/select", sessionCookie, JsonObject())
        }

    suspend fun deleteSound(baseUrl: String, sessionCookie: String, id: String) =
        withContext(Dispatchers.IO) {
            val base = normalizeBaseUrl(baseUrl)
            val enc = URLEncoder.encode(id, "UTF-8")
            val req = Request.Builder()
                .url("$base/api/sounds/$enc")
                .header("Cookie", sessionCookie)
                .delete()
                .build()
            client.newCall(req).execute().use { resp ->
                val body = resp.body?.string() ?: ""
                if (!resp.isSuccessful) {
                    throw IOException(extractError(body, "Cloud HTTP ${resp.code}"))
                }
            }
        }

    internal fun parseStatusJson(
        body: String,
        userRole: String
    ): Pair<UnifiedSystemState, List<EventLogItem>> {
        val root = gson.fromJson(body, JsonObject::class.java)
            ?: throw IOException("Empty Cloud status response")
        val d = root.getAsJsonObject("device")
            ?: throw IOException("Missing device object in Cloud status")
        val activeSound = root.getAsJsonObject("activeSound")
        val s = d.getAsJsonObject("sensors")
        val sensors = SensorStates(
            laserEnabled = s?.bool("laserEnabled", true) ?: true,
            smokeEnabled = s?.bool("smokeEnabled", true) ?: true,
            wifiDetectionEnabled = s?.bool("wifiDetectionEnabled", true) ?: true,
            jammingDetectionEnabled = s?.bool("jammingDetectionEnabled", true) ?: true
        )
        val pendingCount = root.getAsJsonArray("pendingCommands")?.size() ?: 0
        val logs = mutableListOf<EventLogItem>()
        root.getAsJsonArray("recentLogs")?.forEach { el ->
            logs.add(parseLogItem(el.asJsonObject))
        }

        val state = UnifiedSystemState(
            armed = d.bool("armed"),
            alarmActive = d.bool("alarmActive"),
            alarmReason = d.str("alarmReason"),
            jammingDetected = d.bool("jammingDetected"),
            jammingReason = d.str("jammingReason"),
            deauthCount = d.int("deauthCount"),
            radarOnline = d.bool("radarOnline"),
            csiScore = d.float("csiScore"),
            csiThreshold = d.float("csiThreshold", 0.85f),
            activeApCount = d.int("activeApCount", 1),
            outsideBatteryPct = d.int("outsideBatteryPct"),
            outsideBatteryV = d.float("outsideBatteryV"),
            mouthBtConnected = d.bool("mouthBtConnected"),
            mouthTargetSpeaker = d.str("mouthTargetSpeaker"),
            activeSoundId = d.str("activeSoundId"),
            activeSoundName = activeSound?.str("name") ?: "",
            mouthSyncStatus = d.str("mouthSyncStatus", "pending"),
            mouthSyncedSoundId = d.str("mouthSyncedSoundId"),
            localIp = d.str("localIp"),
            sensors = sensors,
            isOnline = d.bool("isOnline"),
            offlineAlertSent = d.bool("offlineAlertSent"),
            lastHeartbeatAt = d.long("lastHeartbeatAt"),
            transport = TransportMode.CLOUD,
            fetchedAtMs = System.currentTimeMillis(),
            pendingCommandCount = pendingCount,
            userRole = userRole
        )
        return state to logs
    }

    private fun parseLogItem(o: JsonObject): EventLogItem = EventLogItem(
        id = o.long("id"),
        ts = o.long("ts"),
        severity = o.str("severity", "info"),
        source = o.str("source", "device"),
        event = o.str("event"),
        details = o.str("details"),
        actor = o.strOrNull("actor")
    )

    private fun executeGet(base: String, path: String, cookie: String): String {
        val req = Request.Builder()
            .url("$base$path")
            .header("Cookie", cookie)
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: ""
            if (!resp.isSuccessful) {
                throw IOException(
                    if (resp.code == 401) "Cloud session expired (HTTP 401)"
                    else extractError(body, "Cloud HTTP ${resp.code}")
                )
            }
            return body
        }
    }

    private fun executePost(base: String, path: String, cookie: String, payload: JsonObject): String {
        val req = Request.Builder()
            .url("$base$path")
            .header("Cookie", cookie)
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string() ?: ""
            if (!resp.isSuccessful) {
                throw IOException(
                    if (resp.code == 401) "Cloud session expired (HTTP 401)"
                    else extractError(body, "Cloud HTTP ${resp.code}")
                )
            }
            return body
        }
    }

    private fun extractError(body: String, fallback: String): String {
        return runCatching {
            gson.fromJson(body, JsonObject::class.java)?.strOrNull("error")?.takeIf { it.isNotBlank() }
        }.getOrNull() ?: fallback
    }

    companion object {
        const val SESSION_COOKIE = "secsys_v2_session"

        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isEmpty()) throw IOException("Cloud portal URL is not set")
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
                trimmed
            } else {
                "https://$trimmed"
            }
        }
    }
}
