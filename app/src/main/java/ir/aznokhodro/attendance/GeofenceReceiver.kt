package ir.aznokhodro.attendance

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GeofenceReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {

        val event = GeofencingEvent.fromIntent(intent)

        if (event == null || event.hasError()) {
            Log.e("AzNoAttendance", "خطا در دریافت رویداد GPS")
            return
        }

        val transition = event.geofenceTransition

        val eventName = when (transition) {
            Geofence.GEOFENCE_TRANSITION_ENTER -> "ورود به محل کار"
            Geofence.GEOFENCE_TRANSITION_EXIT -> "خروج از محل کار"
            else -> return
        }

        val currentTime = SimpleDateFormat(
            "yyyy/MM/dd - HH:mm:ss",
            Locale.getDefault()
        ).format(Date())

        val record = "$eventName | $currentTime"

        val prefs = context.getSharedPreferences(
            "attendance",
            Context.MODE_PRIVATE
        )

        val oldEvents = prefs.getString("events", "") ?: ""

        val events = if (oldEvents.isBlank()) {
            record
        } else {
            "$record\n$oldEvents"
        }

        val limitedEvents = events.lines().take(100).joinToString("\n")

        prefs.edit()
            .putString("events", limitedEvents)
            .putString("last_event", record)
            .apply()

        Log.i("AzNoAttendance", record)
    }
}
