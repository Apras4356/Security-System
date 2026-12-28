package com.securitysystem.v2.automation

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.securitysystem.v2.data.model.AppSettings

object GeofenceManager {
    private const val GEOFENCE_ID = "secsys_v2_home_geofence"

    @SuppressLint("MissingPermission")
    fun sync(context: Context, settings: AppSettings): String? {
        val client = runCatching { LocationServices.getGeofencingClient(context) }.getOrNull()
            ?: return "Google Play Services unavailable"

        val pi = geofencePendingIntent(context)
        if (!settings.geofenceEnabled || (settings.homeLat == 0.0 && settings.homeLng == 0.0)) {
            runCatching { client.removeGeofences(pi) }
            return null
        }

        val fineGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!fineGranted) {
            return "Fine Location permission is required for geofencing."
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val bgGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            if (!bgGranted) {
                return "Background Location ('Allow all the time') is required for GPS geofencing."
            }
        }

        val geofence = Geofence.Builder()
            .setRequestId(GEOFENCE_ID)
            .setCircularRegion(
                settings.homeLat,
                settings.homeLng,
                settings.geofenceRadiusMeters.coerceIn(50f, 1000f)
            )
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
            .build()

        val req = GeofencingRequest.Builder()
            .setInitialTrigger(0)
            .addGeofence(geofence)
            .build()

        runCatching {
            client.removeGeofences(pi).addOnCompleteListener {
                runCatching {
                    client.addGeofences(req, pi)
                        .addOnFailureListener { err ->
                            Log.w("GeofenceManager", "Failed to register geofence", err)
                        }
                }
            }
        }
        return null
    }

    private fun geofencePendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, GeofenceBroadcastReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            501,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
    }
}
