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

class GeofenceReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        val prefs = context.getSharedPreferences("attendance", Context.MODE_PRIVATE)

        try {
            val event = GeofencingEvent.fromIntent(intent)
            if (event == null || event.hasError()) {
                Log.e("AzNoAttendance", "خطا در دریافت رویداد GPS: ${event?.errorCode}")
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

            // در اجرای پس‌زمینه به FirebaseAuth.currentUser تکیه نمی‌کنیم؛
            // بازیابی نشست Firebase ممکن است هنوز کامل نشده باشد.
            val userId = prefs.getString("userId", null)
            if (userId.isNullOrBlank()) {
                Log.e("AzNoAttendance", "شناسه کارمند روی دستگاه ذخیره نشده است.")
                pendingResult.finish()
                return
            }

            val now = System.currentTimeMillis()
            val lastType = prefs.getString("lastTransitionType", null)
            val lastAt = prefs.getLong("lastTransitionAt", 0L)

            // جلوگیری از ثبت چندباره یک رویداد یکسان در فاصله کوتاه.
            if (lastType == eventName && now - lastAt < 90_000L) {
                Log.i("AzNoAttendance", "رویداد تکراری نادیده گرفته شد: $eventName")
                pendingResult.finish()
                return
            }

            val currentTime = SimpleDateFormat(
                "yyyy/MM/dd - HH:mm:ss",
                Locale.getDefault()
            ).format(Date(now))
            val employeeName = prefs.getString("employeeName", "کارمند") ?: "کارمند"
            val eventId = "${if (eventName == "ورود") "enter" else "exit"}_$now"

            prefs.edit()
                .putString("lastTransitionType", eventName)
                .putLong("lastTransitionAt", now)
                .putString(
                    "events",
                    ("$eventName | $currentTime | $employeeName\\n" +
                        (prefs.getString("events", "") ?: "")).take(4000)
                )
                .apply()

            val record = hashMapOf(
                "userId" to userId,
                "employeeName" to employeeName,
                "eventType" to eventName,
                "deviceTime" to currentTime,
                "deviceTimestamp" to now,
                "timestamp" to FieldValue.serverTimestamp()
            )

            FirebaseFirestore.getInstance()
                .collection("attendance")
                .document(userId)
                .collection("events")
                .document(eventId)
                .set(record)
                .addOnSuccessListener {
                    Log.i("AzNoAttendance", "ثبت موفق: $eventName")
                    pendingResult.finish()
                }
                .addOnFailureListener { error ->
                    Log.e("AzNoAttendance", "خطا در ثبت ابری؛ رویداد در حافظه دستگاه باقی ماند.", error)
                    pendingResult.finish()
                }

        } catch (e: Exception) {
            Log.e("AzNoAttendance", "خطای غیرمنتظره در ثبت رویداد", e)
            pendingResult.finish()
        }
    }
}
