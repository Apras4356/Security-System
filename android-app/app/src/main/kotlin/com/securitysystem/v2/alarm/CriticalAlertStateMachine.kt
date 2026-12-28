package com.securitysystem.v2.alarm

import com.securitysystem.v2.data.model.TransportMode
import com.securitysystem.v2.data.model.UnifiedSystemState

enum class CriticalAlertType {
    ALARM_TRIGGERED,
    JAMMING_DETECTED,
    ARMED_OFFLINE
}

data class CriticalAlertEvent(
    val type: CriticalAlertType,
    val incidentKey: String,
    val title: String,
    val reason: String,
    val transport: TransportMode,
    val timestampMs: Long = System.currentTimeMillis()
)

/**
 * Rising-edge detector with per-incident deduplication so dismissing/silencing an alert
 * on the phone never immediately re-triggers for the same active incident.
 */
class CriticalAlertStateMachine {
    private val acknowledgedKeys = mutableSetOf<String>()

    fun evaluate(
        previous: UnifiedSystemState?,
        current: UnifiedSystemState,
        alertOnArmedOffline: Boolean
    ): CriticalAlertEvent? {
        // Clear acknowledgements when incidents resolve
        if (!current.alarmActive) acknowledgedKeys.removeAll { it.startsWith("ALARM:") }
        if (!current.jammingDetected) acknowledgedKeys.removeAll { it.startsWith("JAM:") }
        if (current.isOnline || !current.armed) acknowledgedKeys.removeAll { it.startsWith("OFFLINE:") }

        // 1. Highest priority: Active House Alarm
        if (current.alarmActive) {
            val reason = current.alarmReason.ifBlank { "Security sensor triggered!" }
            val key = "ALARM:$reason"
            if (previous?.alarmActive != true && key !in acknowledgedKeys) {
                acknowledgedKeys.add(key)
                return CriticalAlertEvent(
                    type = CriticalAlertType.ALARM_TRIGGERED,
                    incidentKey = key,
                    title = "ALARM TRIGGERED",
                    reason = reason,
                    transport = current.transport
                )
            }
        }

        // 2. Wi-Fi Jamming / Deauth Flood
        if (current.jammingDetected) {
            val reason = current.jammingReason.ifBlank { "Deauth flood or 2.4 GHz RF blackout detected!" }
            val key = "JAM:$reason"
            if (previous?.jammingDetected != true && key !in acknowledgedKeys) {
                acknowledgedKeys.add(key)
                return CriticalAlertEvent(
                    type = CriticalAlertType.JAMMING_DETECTED,
                    incidentKey = key,
                    title = "WI-FI JAMMING DETECTED",
                    reason = reason,
                    transport = current.transport
                )
            }
        }

        // 3. Armed Brain went offline (Dead-Man's Switch)
        if (alertOnArmedOffline && current.armed && !current.isOnline) {
            val key = "OFFLINE:armed"
            val wasArmedOnline = previous == null || (previous.armed && previous.isOnline)
            if (wasArmedOnline && key !in acknowledgedKeys) {
                acknowledgedKeys.add(key)
                return CriticalAlertEvent(
                    type = CriticalAlertType.ARMED_OFFLINE,
                    incidentKey = key,
                    title = "ARMED BRAIN OFFLINE",
                    reason = "Lost connection to armed security hub. Check for Wi-Fi jamming or power loss.",
                    transport = current.transport
                )
            }
        }

        return null
    }

    fun acknowledge(incidentKey: String) {
        acknowledgedKeys.add(incidentKey)
    }

    fun reset() {
        acknowledgedKeys.clear()
    }
}
