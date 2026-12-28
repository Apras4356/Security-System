package com.securitysystem.v2.data.prefs

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.securitysystem.v2.data.model.AppLanguage
import com.securitysystem.v2.data.model.AppSettings
import com.securitysystem.v2.data.model.AutomationActionMode
import com.securitysystem.v2.data.model.ThemeMode
import com.securitysystem.v2.data.model.TransportPreference
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SecurePrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): AppSettings {
        return AppSettings(
            transportPreference = enumOrDefault(
                prefs.getString(KEY_TRANSPORT_PREF, null),
                TransportPreference.AUTO
            ),
            cloudUrl = prefs.getString(KEY_CLOUD_URL, "") ?: "",
            cloudUsername = prefs.getString(KEY_CLOUD_USER, "") ?: "",
            cloudSessionCookie = decrypt(prefs.getString(KEY_CLOUD_COOKIE_ENC, "") ?: ""),
            cloudUserRole = prefs.getString(KEY_CLOUD_ROLE, "member") ?: "member",
            cloudDisplayName = prefs.getString(KEY_CLOUD_DISPLAY_NAME, "") ?: "",
            localHost = prefs.getString(KEY_LOCAL_HOST, "") ?: "",
            discoveredLocalIp = prefs.getString(KEY_DISCOVERED_LOCAL_IP, "") ?: "",
            localUser = prefs.getString(KEY_LOCAL_USER, "admin") ?: "admin",
            localPass = decrypt(prefs.getString(KEY_LOCAL_PASS_ENC, "") ?: "").ifEmpty { "admin" },
            armDelaySec = prefs.getInt(KEY_ARM_DELAY_SEC, 10).coerceIn(1, 120),
            guardServiceEnabled = prefs.getBoolean(KEY_GUARD_ENABLED, true),
            pollIntervalArmedSec = prefs.getInt(KEY_POLL_ARMED_SEC, 5).coerceIn(2, 60),
            pollIntervalDisarmedSec = prefs.getInt(KEY_POLL_DISARMED_SEC, 15).coerceIn(5, 120),
            dndBypassEnabled = prefs.getBoolean(KEY_DND_BYPASS, true),
            maxAlarmVolumeOverride = prefs.getBoolean(KEY_MAX_VOLUME, true),
            alertOnArmedOffline = prefs.getBoolean(KEY_ALERT_OFFLINE, true),
            biometricForDisarm = prefs.getBoolean(KEY_BIO_DISARM, true),
            biometricForPanic = prefs.getBoolean(KEY_BIO_PANIC, false),
            wifiAutoEnabled = prefs.getBoolean(KEY_WIFI_AUTO, false),
            homeWifiSsid = prefs.getString(KEY_HOME_SSID, "") ?: "",
            wifiLeaveDebounceSec = prefs.getInt(KEY_WIFI_DEBOUNCE, 60).coerceIn(10, 300),
            geofenceEnabled = prefs.getBoolean(KEY_GEOFENCE_EN, false),
            homeLat = Double.fromBits(prefs.getLong(KEY_HOME_LAT_BITS, 0.0.toRawBits())),
            homeLng = Double.fromBits(prefs.getLong(KEY_HOME_LNG_BITS, 0.0.toRawBits())),
            geofenceRadiusMeters = prefs.getFloat(KEY_GEOFENCE_RADIUS, 150f).coerceIn(50f, 1000f),
            automationActionMode = enumOrDefault(
                prefs.getString(KEY_AUTO_MODE, null),
                AutomationActionMode.ASK_NOTIFICATION
            ),
            themeMode = enumOrDefault(
                prefs.getString(KEY_THEME_MODE, null),
                ThemeMode.SYSTEM
            ),
            language = enumOrDefault(
                prefs.getString(KEY_LANGUAGE, null),
                AppLanguage.EN
            ),
            lastKnownArmed = prefs.getBoolean(KEY_LAST_ARMED, false),
            lastKnownAlarm = prefs.getBoolean(KEY_LAST_ALARM, false),
            lastKnownJamming = prefs.getBoolean(KEY_LAST_JAMMING, false),
            lastKnownOnline = prefs.getBoolean(KEY_LAST_ONLINE, false),
            lastKnownTransport = prefs.getString(KEY_LAST_TRANSPORT, "OFFLINE") ?: "OFFLINE",
            lastKnownBatteryPct = prefs.getInt(KEY_LAST_BATT, 0),
            lastKnownSyncMs = prefs.getLong(KEY_LAST_SYNC_MS, 0L)
        )
    }

    fun save(settings: AppSettings) {
        prefs.edit().apply {
            putString(KEY_TRANSPORT_PREF, settings.transportPreference.name)
            putString(KEY_CLOUD_URL, settings.cloudUrl.trim().trimEnd('/'))
            putString(KEY_CLOUD_USER, settings.cloudUsername.trim())
            putString(KEY_CLOUD_COOKIE_ENC, encrypt(settings.cloudSessionCookie))
            putString(KEY_CLOUD_ROLE, settings.cloudUserRole)
            putString(KEY_CLOUD_DISPLAY_NAME, settings.cloudDisplayName)
            putString(KEY_LOCAL_HOST, settings.localHost.trim())
            putString(KEY_DISCOVERED_LOCAL_IP, settings.discoveredLocalIp.trim())
            putString(KEY_LOCAL_USER, settings.localUser.trim().ifEmpty { "admin" })
            putString(KEY_LOCAL_PASS_ENC, encrypt(settings.localPass))
            putInt(KEY_ARM_DELAY_SEC, settings.armDelaySec.coerceIn(1, 120))
            putBoolean(KEY_GUARD_ENABLED, settings.guardServiceEnabled)
            putInt(KEY_POLL_ARMED_SEC, settings.pollIntervalArmedSec.coerceIn(2, 60))
            putInt(KEY_POLL_DISARMED_SEC, settings.pollIntervalDisarmedSec.coerceIn(5, 120))
            putBoolean(KEY_DND_BYPASS, settings.dndBypassEnabled)
            putBoolean(KEY_MAX_VOLUME, settings.maxAlarmVolumeOverride)
            putBoolean(KEY_ALERT_OFFLINE, settings.alertOnArmedOffline)
            putBoolean(KEY_BIO_DISARM, settings.biometricForDisarm)
            putBoolean(KEY_BIO_PANIC, settings.biometricForPanic)
            putBoolean(KEY_WIFI_AUTO, settings.wifiAutoEnabled)
            putString(KEY_HOME_SSID, settings.homeWifiSsid.trim())
            putInt(KEY_WIFI_DEBOUNCE, settings.wifiLeaveDebounceSec.coerceIn(10, 300))
            putBoolean(KEY_GEOFENCE_EN, settings.geofenceEnabled)
            putLong(KEY_HOME_LAT_BITS, settings.homeLat.toRawBits())
            putLong(KEY_HOME_LNG_BITS, settings.homeLng.toRawBits())
            putFloat(KEY_GEOFENCE_RADIUS, settings.geofenceRadiusMeters.coerceIn(50f, 1000f))
            putString(KEY_AUTO_MODE, settings.automationActionMode.name)
            putString(KEY_THEME_MODE, settings.themeMode.name)
            putString(KEY_LANGUAGE, settings.language.name)
            putBoolean(KEY_LAST_ARMED, settings.lastKnownArmed)
            putBoolean(KEY_LAST_ALARM, settings.lastKnownAlarm)
            putBoolean(KEY_LAST_JAMMING, settings.lastKnownJamming)
            putBoolean(KEY_LAST_ONLINE, settings.lastKnownOnline)
            putString(KEY_LAST_TRANSPORT, settings.lastKnownTransport)
            putInt(KEY_LAST_BATT, settings.lastKnownBatteryPct)
            putLong(KEY_LAST_SYNC_MS, settings.lastKnownSyncMs)
        }.apply()
    }

    private fun getOrCreateKey(): SecretKey? {
        return try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            gen.init(spec)
            gen.generateKey()
        } catch (_: Throwable) {
            null
        }
    }

    private fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        return try {
            val key = getOrCreateKey() ?: return "PLAIN:${Base64.encodeToString(plain.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)}"
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + ct.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(ct, 0, combined, iv.size, ct.size)
            "GCM:${Base64.encodeToString(combined, Base64.NO_WRAP)}"
        } catch (_: Throwable) {
            ""
        }
    }

    private fun decrypt(stored: String): String {
        if (stored.isEmpty()) return ""
        return try {
            when {
                stored.startsWith("GCM:") -> {
                    val key = getOrCreateKey() ?: return ""
                    val combined = Base64.decode(stored.removePrefix("GCM:"), Base64.NO_WRAP)
                    if (combined.size <= GCM_IV_LEN) return ""
                    val iv = combined.copyOfRange(0, GCM_IV_LEN)
                    val ct = combined.copyOfRange(GCM_IV_LEN, combined.size)
                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                    String(cipher.doFinal(ct), Charsets.UTF_8)
                }
                stored.startsWith("PLAIN:") -> {
                    String(Base64.decode(stored.removePrefix("PLAIN:"), Base64.NO_WRAP), Charsets.UTF_8)
                }
                else -> ""
            }
        } catch (_: Throwable) {
            ""
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T {
        if (raw.isNullOrBlank()) return default
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(default)
    }

    companion object {
        private const val PREFS_NAME = "secsys_v2_secure_prefs"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "secsys_v2_prefs_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LEN = 12

        private const val KEY_TRANSPORT_PREF = "transport_pref"
        private const val KEY_CLOUD_URL = "cloud_url"
        private const val KEY_CLOUD_USER = "cloud_user"
        private const val KEY_CLOUD_COOKIE_ENC = "cloud_cookie_enc"
        private const val KEY_CLOUD_ROLE = "cloud_role"
        private const val KEY_CLOUD_DISPLAY_NAME = "cloud_display_name"
        private const val KEY_LOCAL_HOST = "local_host"
        private const val KEY_DISCOVERED_LOCAL_IP = "discovered_local_ip"
        private const val KEY_LOCAL_USER = "local_user"
        private const val KEY_LOCAL_PASS_ENC = "local_pass_enc"
        private const val KEY_ARM_DELAY_SEC = "arm_delay_sec"
        private const val KEY_GUARD_ENABLED = "guard_enabled"
        private const val KEY_POLL_ARMED_SEC = "poll_armed_sec"
        private const val KEY_POLL_DISARMED_SEC = "poll_disarmed_sec"
        private const val KEY_DND_BYPASS = "dnd_bypass"
        private const val KEY_MAX_VOLUME = "max_volume"
        private const val KEY_ALERT_OFFLINE = "alert_offline"
        private const val KEY_BIO_DISARM = "bio_disarm"
        private const val KEY_BIO_PANIC = "bio_panic"
        private const val KEY_WIFI_AUTO = "wifi_auto"
        private const val KEY_HOME_SSID = "home_ssid"
        private const val KEY_WIFI_DEBOUNCE = "wifi_debounce"
        private const val KEY_GEOFENCE_EN = "geofence_en"
        private const val KEY_HOME_LAT_BITS = "home_lat_bits"
        private const val KEY_HOME_LNG_BITS = "home_lng_bits"
        private const val KEY_GEOFENCE_RADIUS = "geofence_radius"
        private const val KEY_AUTO_MODE = "auto_mode"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_LAST_ARMED = "last_armed"
        private const val KEY_LAST_ALARM = "last_alarm"
        private const val KEY_LAST_JAMMING = "last_jamming"
        private const val KEY_LAST_ONLINE = "last_online"
        private const val KEY_LAST_TRANSPORT = "last_transport"
        private const val KEY_LAST_BATT = "last_batt"
        private const val KEY_LAST_SYNC_MS = "last_sync_ms"
    }
}
