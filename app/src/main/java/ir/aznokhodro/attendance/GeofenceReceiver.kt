package ir.aznokhodro.attendance

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GeofenceReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()

        try {
            val event = GeofencingEvent.fromIntent(intent)

            if (event == null || event.hasError()) {
                Log.e("AzNoAttendance", "خطا در دریافت رویداد GPS")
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

            val user = FirebaseAuth.getInstance().currentUser

            if (user == null) {
                Log.e("AzNoAttendance", "کاربر وارد حساب نشده است.")
                pendingResult.finish()
                return
            }

            val currentTime = SimpleDateFormat(
                "yyyy/MM/dd - HH:mm:ss",
                Locale.getDefault()
            ).format(Date())

            val record = hashMapOf(
                "userId" to user.uid,
                "eventType" to eventName,
                "deviceTime" to currentTime,
                "timestamp" to FieldValue.serverTimestamp()
            )

            FirebaseFirestore.getInstance()
                .collection("attendance")
                .document(user.uid)
                .collection("events")
                .add(record)
                .addOnSuccessListener {
                    Log.i("AzNoAttendance", "ثبت موفق: $eventName")
                    pendingResult.finish()
                }
                .addOnFailureListener { error ->
                    Log.e("AzNoAttendance", "خطا در ثبت حضور و غیاب", error)
                    pendingResult.finish()
                }

        } catch (e: Exception) {
            Log.e("AzNoAttendance", "خطای غیرمنتظره", e)
            pendingResult.finish()
        }
    }
}
