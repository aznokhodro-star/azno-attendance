package ir.aznokhodro.attendance

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat

class GeofenceBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return

        val prefs = context.getSharedPreferences("attendance", Context.MODE_PRIVATE)
        val userId = prefs.getString("userId", null)
        if (userId.isNullOrBlank()) return

        val fineGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val backgroundGranted = Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted || !backgroundGranted) {
            Log.w("AzNoAttendance", "Geofence restore skipped: location permission unavailable.")
            return
        }

        val radius = prefs.getFloat(
            "geofenceRadius",
            GeofenceRegistration.DEFAULT_RADIUS_METERS
        )
        try {
            GeofenceRegistration.register(context, radius = radius)
                .addOnSuccessListener {
                    Log.i("AzNoAttendance", "Geofence restored after device startup.")
                }
                .addOnFailureListener { error ->
                    Log.e("AzNoAttendance", "Geofence restore failed.", error)
                }
        } catch (error: SecurityException) {
            Log.e("AzNoAttendance", "Geofence restore permission error.", error)
        }
    }
}
