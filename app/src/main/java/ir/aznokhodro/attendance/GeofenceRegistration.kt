package ir.aznokhodro.attendance

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.GeofencingClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.tasks.Task

object GeofenceRegistration {
    private const val REQUEST_CODE = 200
    private const val GEOFENCE_ID = "azno_workplace"
    const val DEFAULT_LATITUDE = 35.38929732487915
    const val DEFAULT_LONGITUDE = 51.59456277788627
    const val DEFAULT_RADIUS_METERS = 100f

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, GeofenceReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )
    }

    fun register(
        context: Context,
        latitude: Double = DEFAULT_LATITUDE,
        longitude: Double = DEFAULT_LONGITUDE,
        radius: Float = DEFAULT_RADIUS_METERS
    ): Task<Void> {
        val geofence = Geofence.Builder()
            .setRequestId(GEOFENCE_ID)
            .setCircularRegion(latitude, longitude, radius)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(
                Geofence.GEOFENCE_TRANSITION_ENTER or
                    Geofence.GEOFENCE_TRANSITION_EXIT
            )
            .setNotificationResponsiveness(10_000)
            .build()

        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofence(geofence)
            .build()

        return LocationServices.getGeofencingClient(context)
            .addGeofences(request, pendingIntent(context))
    }

    fun remove(context: Context): Task<Void> {
        return LocationServices.getGeofencingClient(context)
            .removeGeofences(pendingIntent(context))
    }
}
