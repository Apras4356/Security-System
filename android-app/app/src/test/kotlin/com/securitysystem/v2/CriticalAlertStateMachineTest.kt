package com.securitysystem.v2

import com.securitysystem.v2.alarm.CriticalAlertStateMachine
import com.securitysystem.v2.alarm.CriticalAlertType
import com.securitysystem.v2.data.model.TransportMode
import com.securitysystem.v2.data.model.UnifiedSystemState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CriticalAlertStateMachineTest {

    @Test
    fun `triggers once on alarm rising edge and deduplicates until cleared`() {
        val sm = CriticalAlertStateMachine()
        val idle = UnifiedSystemState(armed = true, alarmActive = false, isOnline = true, transport = TransportMode.LAN)
        val alarm = idle.copy(alarmActive = true, alarmReason = "Laser beam tripped")

        assertNull(sm.evaluate(null, idle, true))

        val first = sm.evaluate(idle, alarm, true)
        assertNotNull(first)
        assertEquals(CriticalAlertType.ALARM_TRIGGERED, first?.type)
        assertEquals("Laser beam tripped", first?.reason)

        // Same active incident must not re-fire
        assertNull(sm.evaluate(alarm, alarm, true))
        assertNull(sm.evaluate(idle, alarm, true))

        // After alarm clears, a new alarm fires again
        assertNull(sm.evaluate(alarm, idle, true))
        val second = sm.evaluate(idle, alarm, true)
        assertNotNull(second)
        assertEquals(CriticalAlertType.ALARM_TRIGGERED, second?.type)
    }

    @Test
    fun `detects jamming and armed hub offline alerts`() {
        val sm = CriticalAlertStateMachine()
        val armedOnline = UnifiedSystemState(armed = true, isOnline = true, transport = TransportMode.CLOUD)

        val jamState = armedOnline.copy(jammingDetected = true, jammingReason = "Deauth flood")
        val jamEvent = sm.evaluate(armedOnline, jamState, true)
        assertEquals(CriticalAlertType.JAMMING_DETECTED, jamEvent?.type)

        val offlineState = armedOnline.copy(isOnline = false, transport = TransportMode.OFFLINE)
        val offEvent = sm.evaluate(armedOnline, offlineState, true)
        assertEquals(CriticalAlertType.ARMED_OFFLINE, offEvent?.type)

        // Disabled offline alert setting suppresses ARMED_OFFLINE
        val sm2 = CriticalAlertStateMachine()
        assertNull(sm2.evaluate(armedOnline, offlineState, false))
    }
}
