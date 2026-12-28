package com.securitysystem.v2.automation

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent

class GeofenceBroadcastReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        if (event.hasError()) return

        when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> {
                AutomationNotifier.handlePresenceEvent(context, PresenceEvent.ARRIVED_HOME, "GPS Geofence")
            }
            Geofence.GEOFENCE_TRANSITION_EXIT -> {
                AutomationNotifier.handlePresenceEvent(context, PresenceEvent.LEFT_HOME, "GPS Geofence")
            }
        }
    }
}
