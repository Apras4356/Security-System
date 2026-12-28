package com.securitysystem.v2

import com.securitysystem.v2.data.model.AppSettings
import com.securitysystem.v2.data.model.TransportMode
import com.securitysystem.v2.data.model.TransportPreference
import com.securitysystem.v2.data.network.CloudApiClient
import com.securitysystem.v2.data.network.LanApiClient
import com.securitysystem.v2.data.repository.SecurityRepository
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ApiParsingAndFailoverTest {
    private lateinit var lanServer: MockWebServer
    private lateinit var cloudServer: MockWebServer

    @Before
    fun setUp() {
        lanServer = MockWebServer().apply { start() }
        cloudServer = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        lanServer.shutdown()
        cloudServer.shutdown()
    }

    @Test
    fun `parses LAN status_data payload and uses LAN when on Wi-Fi`() = runTest {
        val lanJson = """
            {
              "armed": true,
              "alarmActive": false,
              "alarmReason": "",
              "voltage": 4.12,
              "battPct": 92,
              "jammingDetected": false,
              "deauthCount": 2,
              "rssi": -54,
              "channel": 6,
              "radarOnline": true,
              "radarHz": 20,
              "csiScore": 0.42,
              "csiThreshold": 0.85,
              "mouthBtConnected": true,
              "mouthSyncedSoundId": "builtin-v1-siren",
              "mouthSyncStatus": "synced",
              "gasValue": 410,
              "laserTripped": false,
              "freeHeap": 215040,
              "uptimeSec": 7260,
              "sensors": { "laser": true, "smoke": true, "wifi": true, "jamming": true }
            }
        """.trimIndent()
        lanServer.enqueue(MockResponse().setResponseCode(200).setBody(lanJson))

        var saved = AppSettings(
            transportPreference = TransportPreference.AUTO,
            localHost = lanServer.url("/").toString().trimEnd('/'),
            cloudUrl = cloudServer.url("/").toString().trimEnd('/'),
            cloudSessionCookie = "secsys_v2_session=abc"
        )

        val repo = SecurityRepository(
            lanClient = LanApiClient(connectTimeoutMs = 1000, readTimeoutMs = 1000),
            cloudClient = CloudApiClient(connectTimeoutMs = 1000, readTimeoutMs = 1000),
            isOnWifiProvider = { true },
            loadSettingsFn = { saved },
            saveSettingsFn = { saved = it }
        )

        val res = repo.refreshStatus()
        assertTrue(res.isSuccess)
        val st = res.getOrThrow()
        assertEquals(TransportMode.LAN, st.transport)
        assertTrue(st.armed)
        assertEquals(92, st.outsideBatteryPct)
        assertEquals(20, st.radarHz)
        assertEquals(410, st.gasValue)
        assertEquals(-54, st.wifiRssi)
        assertEquals(0, cloudServer.requestCount)
    }

    @Test
    fun `AUTO mode falls back to Cloud when LAN fails and saves discoveredLocalIp`() = runTest {
        lanServer.enqueue(MockResponse().setResponseCode(503))

        val cloudJson = """
            {
              "device": {
                "armed": false,
                "alarmActive": false,
                "alarmReason": "",
                "jammingDetected": false,
                "jammingReason": "",
                "deauthCount": 0,
                "radarOnline": true,
                "csiScore": 0.12,
                "csiThreshold": 0.85,
                "activeApCount": 2,
                "outsideBatteryPct": 88,
                "outsideBatteryV": 4.05,
                "mouthBtConnected": true,
                "mouthTargetSpeaker": "JBL Flip",
                "activeSoundId": "builtin-v1-siren",
                "mouthSyncStatus": "synced",
                "mouthSyncedSoundId": "builtin-v1-siren",
                "localIp": "192.168.1.77",
                "sensors": {
                  "laserEnabled": true,
                  "smokeEnabled": false,
                  "wifiDetectionEnabled": true,
                  "jammingDetectionEnabled": true
                },
                "isOnline": true,
                "offlineAlertSent": false,
                "lastHeartbeatAt": 1735000000000
              },
              "activeSound": { "name": "Remastered V1 Siren" },
              "pendingCommands": [],
              "recentLogs": [
                { "id": 1, "ts": 1735000000000, "severity": "info", "source": "device", "event": "Heartbeat OK", "details": "" }
              ]
            }
        """.trimIndent()
        cloudServer.enqueue(MockResponse().setResponseCode(200).setBody(cloudJson))

        var saved = AppSettings(
            transportPreference = TransportPreference.AUTO,
            localHost = lanServer.url("/").toString().trimEnd('/'),
            cloudUrl = cloudServer.url("/").toString().trimEnd('/'),
            cloudSessionCookie = "secsys_v2_session=xyz",
            cloudUserRole = "admin"
        )

        val repo = SecurityRepository(
            lanClient = LanApiClient(connectTimeoutMs = 1000, readTimeoutMs = 1000),
            cloudClient = CloudApiClient(connectTimeoutMs = 1000, readTimeoutMs = 1000),
            isOnWifiProvider = { true },
            loadSettingsFn = { saved },
            saveSettingsFn = { saved = it }
        )

        val res = repo.refreshStatus()
        assertTrue(res.isSuccess)
        val st = res.getOrThrow()
        assertEquals(TransportMode.CLOUD, st.transport)
        assertEquals("192.168.1.77", st.localIp)
        assertEquals("192.168.1.77", saved.discoveredLocalIp)
        assertEquals("Remastered V1 Siren", st.activeSoundName)
        assertEquals(false, st.sensors.smokeEnabled)
        assertEquals(1, repo.recentLogs.value.size)
    }
}
