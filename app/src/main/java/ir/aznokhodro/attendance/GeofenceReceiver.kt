package ir.aznokhodro.attendance

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent

class GeofenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent)

        if (event == null || event.hasError()) {
            Log.e("AzNoAttendance", "Geofence error")
            return
        }

        when (event.geofenceTransition) {
            Geofence.GEOFENCE_TRANSITION_ENTER ->
                Log.i("AzNoAttendance", "ورود به محل کار ثبت شد")

            Geofence.GEOFENCE_TRANSITION_EXIT ->
                Log.i("AzNoAttendance", "خروج از محل کار ثبت شد")
        }
    }
}
