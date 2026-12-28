package com.securitysystem.v2.automation

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.securitysystem.v2.data.repository.SecurityRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Watches active Wi-Fi SSID transitions and triggers LEFT_HOME (debounced) or ARRIVED_HOME.
 */
class WifiAutomationMonitor(
    private val context: Context,
    private val repository: SecurityRepository,
    @Suppress("UNUSED_PARAMETER") private val engine: AutomationEngine
) {
    private val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var leaveJob: Job? = null
    private var wasOnHomeWifi = false
    private var initialized = false

    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return
            val ssid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                (caps.transportInfo as? WifiInfo)?.ssid?.cleanSsid()
            } else {
                currentWifiSsid(context)
            }
            handleSsid(ssid ?: currentWifiSsid(context))
        }

        override fun onAvailable(network: Network) {
            handleSsid(currentWifiSsid(context))
        }

        override fun onLost(network: Network) {
            handleSsid(null)
        }
    }

    fun start() {
        val req = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .build()
        runCatching { cm.registerNetworkCallback(req, callback) }
    }

    fun stop() {
        leaveJob?.cancel()
        runCatching { cm.unregisterNetworkCallback(callback) }
        scope.cancel()
    }

    private fun handleSsid(ssid: String?) {
        val cfg = repository.settings.value
        val target = cfg.homeWifiSsid.trim().cleanSsid()
        if (!cfg.wifiAutoEnabled || target.isEmpty()) return

        val onHome = ssid != null && ssid.equals(target, ignoreCase = true)
        if (!initialized) {
            initialized = true
            wasOnHomeWifi = onHome
            return
        }

        if (onHome && !wasOnHomeWifi) {
            wasOnHomeWifi = true
            leaveJob?.cancel()
            AutomationNotifier.handlePresenceEvent(context, PresenceEvent.ARRIVED_HOME, "Wi-Fi: $target")
        } else if (!onHome && wasOnHomeWifi) {
            wasOnHomeWifi = false
            leaveJob?.cancel()
            val waitMs = cfg.wifiLeaveDebounceSec.coerceIn(10, 300) * 1000L
            leaveJob = scope.launch {
                delay(waitMs)
                val nowSsid = currentWifiSsid(context)
                if (nowSsid == null || !nowSsid.equals(target, ignoreCase = true)) {
                    AutomationNotifier.handlePresenceEvent(context, PresenceEvent.LEFT_HOME, "Left Wi-Fi: $target")
                }
            }
        }
    }

    companion object {
        @Suppress("DEPRECATION")
        fun currentWifiSsid(context: Context): String? {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
                ?: return null
            val info = runCatching { wm.connectionInfo }.getOrNull() ?: return null
            val raw = info.ssid?.cleanSsid() ?: return null
            return if (raw.equals("<unknown ssid>", ignoreCase = true) || raw.isBlank()) null else raw
        }

        private fun String.cleanSsid(): String = trim().removePrefix("\"").removeSuffix("\"")
    }
}
