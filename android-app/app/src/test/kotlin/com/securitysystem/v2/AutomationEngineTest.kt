package com.securitysystem.v2

import com.securitysystem.v2.automation.AutomationDecisionType
import com.securitysystem.v2.automation.AutomationEngine
import com.securitysystem.v2.automation.PresenceEvent
import com.securitysystem.v2.data.model.AutomationActionMode
import org.junit.Assert.assertEquals
import org.junit.Test

class AutomationEngineTest {

    @Test
    fun `respects ask vs auto mode and skips redundant commands`() {
        val engine = AutomationEngine(cooldownMs = 60_000L)

        // Already armed -> leaving home is a no-op
        assertEquals(
            AutomationDecisionType.NONE,
            engine.evaluate(PresenceEvent.LEFT_HOME, true, AutomationActionMode.AUTO_EXECUTE, "Wi-Fi", 1_000L).type
        )

        // Disarmed + leave + ASK -> PROMPT_ARM
        assertEquals(
            AutomationDecisionType.PROMPT_ARM,
            engine.evaluate(PresenceEvent.LEFT_HOME, false, AutomationActionMode.ASK_NOTIFICATION, "Wi-Fi", 2_000L).type
        )

        // Duplicate event within cooldown -> NONE
        assertEquals(
            AutomationDecisionType.NONE,
            engine.evaluate(PresenceEvent.LEFT_HOME, false, AutomationActionMode.ASK_NOTIFICATION, "Wi-Fi", 10_000L).type
        )

        // Arrived home while armed + AUTO -> AUTO_DISARM
        assertEquals(
            AutomationDecisionType.AUTO_DISARM,
            engine.evaluate(PresenceEvent.ARRIVED_HOME, true, AutomationActionMode.AUTO_EXECUTE, "GPS", 15_000L).type
        )

        // Already disarmed -> arriving home is a no-op
        assertEquals(
            AutomationDecisionType.NONE,
            engine.evaluate(PresenceEvent.ARRIVED_HOME, false, AutomationActionMode.AUTO_EXECUTE, "GPS", 90_000L).type
        )
    }
}
