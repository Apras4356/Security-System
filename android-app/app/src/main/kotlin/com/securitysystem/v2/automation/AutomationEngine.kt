package com.securitysystem.v2.automation

import com.securitysystem.v2.data.model.AutomationActionMode

enum class PresenceEvent {
    LEFT_HOME,
    ARRIVED_HOME
}

enum class AutomationDecisionType {
    NONE,
    PROMPT_ARM,
    AUTO_ARM,
    PROMPT_DISARM,
    AUTO_DISARM
}

data class AutomationDecision(
    val type: AutomationDecisionType,
    val sourceLabel: String
)

/**
 * Pure decision engine for Home Wi-Fi and GPS Geofencing auto-arm / disarm rules.
 * Enforces cooldown deduplication and skips redundant commands when already in target state.
 */
class AutomationEngine(
    private val cooldownMs: Long = 120_000L
) {
    private var lastTriggerMs: Long = 0L
    private var lastEvent: PresenceEvent? = null

    fun evaluate(
        event: PresenceEvent,
        isCurrentlyArmed: Boolean?,
        mode: AutomationActionMode,
        sourceLabel: String,
        nowMs: Long = System.currentTimeMillis()
    ): AutomationDecision {
        // Cooldown guard prevents flapping between Wi-Fi / Geofence boundaries
        if (lastEvent == event && nowMs - lastTriggerMs < cooldownMs) {
            return AutomationDecision(AutomationDecisionType.NONE, sourceLabel)
        }

        val decision = when (event) {
            PresenceEvent.LEFT_HOME -> {
                if (isCurrentlyArmed == true) AutomationDecisionType.NONE
                else if (mode == AutomationActionMode.AUTO_EXECUTE) AutomationDecisionType.AUTO_ARM
                else AutomationDecisionType.PROMPT_ARM
            }
            PresenceEvent.ARRIVED_HOME -> {
                if (isCurrentlyArmed == false) AutomationDecisionType.NONE
                else if (mode == AutomationActionMode.AUTO_EXECUTE) AutomationDecisionType.AUTO_DISARM
                else AutomationDecisionType.PROMPT_DISARM
            }
        }

        if (decision != AutomationDecisionType.NONE) {
            lastEvent = event
            lastTriggerMs = nowMs
        }
        return AutomationDecision(decision, sourceLabel)
    }

    fun reset() {
        lastTriggerMs = 0L
        lastEvent = null
    }
}
