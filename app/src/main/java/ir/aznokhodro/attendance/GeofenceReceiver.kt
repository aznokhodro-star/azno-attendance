package ir.aznokhodro.attendance

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class GeofenceReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val prefs = context.getSharedPreferences("attendance", Context.MODE_PRIVATE)

        try {
            val event = GeofencingEvent.fromIntent(intent)
            if (event == null || event.hasError()) {
                Log.e("AzNoAttendance", "Geofence error: ${event?.errorCode}")
                pendingResult.finish()
                return
            }

            val eventName = when (event.geofenceTransition) {
                Geofence.GEOFENCE_TRANSITION_ENTER -> "ورود"
                Geofence.GEOFENCE_TRANSITION_EXIT -> "خروج"
                else -> {
                    pendingResult.finish()
                    return
                }
            }

            val userId = prefs.getString("userId", null)
            if (userId.isNullOrBlank()) {
                Log.w("AzNoAttendance", "No active employee; event ignored.")
                pendingResult.finish()
                return
            }

            val now = System.currentTimeMillis()
            val desiredState = if (eventName == "ورود") "inside" else "outside"
            val previousState = prefs.getString("workplaceState", null)
            val lastType = prefs.getString("lastTransitionType", null)
            val lastAt = prefs.getLong("lastTransitionAt", 0L)

            // State-based filtering prevents repeated ENTER/EXIT broadcasts from creating duplicate attendance.
            if (previousState == desiredState ||
                (lastType == eventName && now - lastAt < 90_000L)
            ) {
                Log.i("AzNoAttendance", "Duplicate transition ignored: $eventName")
                pendingResult.finish()
                return
            }

            val employeeName = prefs.getString("employeeName", "کارمند") ?: "کارمند"
            val currentTime = SimpleDateFormat(
                "yyyy/MM/dd - HH:mm:ss",
                Locale("fa", "IR")
            ).format(Date(now))
            val eventId = UUID.randomUUID().toString()

            // Commit local state before network work so a rapid repeated broadcast cannot duplicate the event.
            val localEvents = "${eventName} | ${currentTime} | ${employeeName}\n" +
                (prefs.getString("events", "") ?: "")
            val committed = prefs.edit()
                .putString("workplaceState", desiredState)
                .putString("lastTransitionType", eventName)
                .putLong("lastTransitionAt", now)
                .putString("events", localEvents.take(4000))
                .commit()

            if (!committed) {
                Log.e("AzNoAttendance", "Could not persist transition locally; event not uploaded.")
                pendingResult.finish()
                return
            }

            val record = hashMapOf(
                "eventId" to eventId,
                "userId" to userId,
                "employeeName" to employeeName,
                "eventType" to eventName,
                "source" to "AUTO_GEOFENCE",
                "deviceTime" to currentTime,
                "deviceTimestamp" to now,
                "timestamp" to FieldValue.serverTimestamp()
            )

            // Firestore Android SDK persists pending writes locally while offline and syncs when connectivity returns.
            val writeTask = FirebaseFirestore.getInstance()
                .collection("attendance")
                .document(userId)
                .collection("events")
                .document(eventId)
                .set(record)

            // Firestore queues the write locally; finish the short-lived broadcast promptly.
            pendingResult.finish()
            writeTask.addOnSuccessListener {
                Log.i("AzNoAttendance", "Attendance synced: $eventName")
            }.addOnFailureListener { error ->
                Log.e("AzNoAttendance", "Attendance sync failed; local event retained.", error)
            }

        } catch (error: Exception) {
            Log.e("AzNoAttendance", "Unexpected geofence processing error.", error)
            pendingResult.finish()
        }
    }
}
