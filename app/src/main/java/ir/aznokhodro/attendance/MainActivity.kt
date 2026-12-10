package ir.aznokhodro.attendance

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

class MainActivity : Activity() {

    private val requestCode = 100
    private val latitude = 35.38929732487915
    private val longitude = 51.59456277788627
    private val radius = 100f

    private lateinit var statusText: TextView
    private lateinit var historyText: TextView
    private lateinit var emailInput: EditText
    private lateinit var passwordInput: EditText

    private val auth by lazy { FirebaseAuth.getInstance() }
    private val db by lazy { FirebaseFirestore.getInstance() }
    private val attendancePrefs by lazy {
        getSharedPreferences("attendance", MODE_PRIVATE)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }

        layout.addView(TextView(this).apply {
            text = "از نو خودرو\\nسامانه حضور و غیاب"
            textSize = 24f
            gravity = Gravity.CENTER
        })

        emailInput = EditText(this).apply {
            hint = "ایمیل کارمند"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        layout.addView(emailInput)

        passwordInput = EditText(this).apply {
            hint = "رمز عبور"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        layout.addView(passwordInput)

        val loginButton = Button(this).apply {
            text = "ورود به سامانه"
            setOnClickListener { loginEmployee() }
        }
        layout.addView(loginButton)

        statusText = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 25, 0, 20)
        }
        layout.addView(statusText)

        val activateButton = Button(this).apply {
            text = "فعال‌سازی محدوده محل کار"
            setOnClickListener { checkPermissionsAndActivate() }
        }
        layout.addView(activateButton)

        historyText = TextView(this).apply {
            textSize = 15f
            setPadding(0, 30, 0, 0)
        }
        layout.addView(historyText)

        setContentView(layout)
        refreshHistory()
    }

    override fun onResume() {
        super.onResume()
        refreshHistory()
    }

    private fun loginEmployee() {
        val email = emailInput.text.toString().trim()
        val password = passwordInput.text.toString()

        if (email.isBlank() || password.isBlank()) {
            statusText.text = "ایمیل و رمز عبور را وارد کنید."
            return
        }

        statusText.text = "در حال بررسی اطلاعات ورود..."

        auth.signInWithEmailAndPassword(email, password)
            .addOnSuccessListener { result ->
                val user = result.user
                if (user == null) {
                    statusText.text = "ورود ناموفق بود."
                    return@addOnSuccessListener
                }

                db.collection("employees")
                    .document(user.uid)
                    .get()
                    .addOnSuccessListener { document ->
                        if (!document.exists()) {
                            auth.signOut()
                            statusText.text = "اطلاعات کارمند در سامانه ثبت نشده است."
                            return@addOnSuccessListener
                        }

                        if (document.getBoolean("active") != true) {
                            auth.signOut()
                            statusText.text = "حساب کاربری شما غیرفعال است."
                            return@addOnSuccessListener
                        }

                        val name = document.getString("name") ?: "کارمند"

                        // شناسه کارمند را روی دستگاه نگه می‌داریم تا گیرنده GPS
                        // حتی پس از بسته‌شدن یا اجرای مجدد فرایند برنامه آن را داشته باشد.
                        attendancePrefs.edit()
                            .putString("userId", user.uid)
                            .putString("employeeName", name)
                            .apply()

                        statusText.text =
                            "خوش آمدید، $name\\nورود موفق بود. محدوده محل کار را فعال کنید."
                        Toast.makeText(
                            this,
                            "ورود موفقیت‌آمیز بود",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    .addOnFailureListener { error ->
                        statusText.text = "خطا در دریافت اطلاعات: ${error.message}"
                    }
            }
            .addOnFailureListener { error ->
                statusText.text =
                    "ورود انجام نشد. ایمیل و رمز را بررسی کنید.\\n${error.message}"
            }
    }

    private fun checkPermissionsAndActivate() {
        if (attendancePrefs.getString("userId", null).isNullOrBlank()) {
            statusText.text = "ابتدا با ایمیل و رمز خود وارد شوید."
            return
        }

        val fineGranted = ActivityCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!fineGranted) {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ),
                requestCode
            )
            return
        }

        if (Build.VERSION.SDK_INT >= 29 &&
            ActivityCompat.checkSelfPermission(
                this, Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            statusText.text =
                "برای ثبت خودکار ورود و خروج در پس‌زمینه، مجوز مکان را روی «همیشه مجاز» قرار دهید."
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            return
        }

        activateGeofence()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)

        if (requestCode == this.requestCode &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            checkPermissionsAndActivate()
        } else {
            statusText.text = "مجوز مکان‌یابی داده نشد."
        }
    }

    private fun activateGeofence() {
        val geofence = Geofence.Builder()
            .setRequestId("azno_workplace")
            .setCircularRegion(latitude, longitude, radius)
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(
                Geofence.GEOFENCE_TRANSITION_ENTER or
                    Geofence.GEOFENCE_TRANSITION_EXIT
            )
            .setNotificationResponsiveness(10000)
            .build()

        val request = GeofencingRequest.Builder()
            .setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofence(geofence)
            .build()

        val intent = Intent(this, GeofenceReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            this,
            200,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        )

        try {
            LocationServices.getGeofencingClient(this)
                .addGeofences(request, pendingIntent)
                .addOnSuccessListener {
                    statusText.text = "محدوده محل کار با شعاع ۱۰۰ متر فعال شد."
                    Toast.makeText(this, "محدوده فعال شد", Toast.LENGTH_LONG).show()
                }
                .addOnFailureListener { error ->
                    statusText.text = "فعال‌سازی ناموفق بود: ${error.message}"
                }
        } catch (e: SecurityException) {
            statusText.text = "مجوز مکان‌یابی کافی نیست."
        }
    }

    private fun refreshHistory() {
        val history = attendancePrefs.getString("events", "") ?: ""
        historyText.text = if (history.isBlank()) {
            "هنوز ورود یا خروجی ثبت نشده است."
        } else {
            "سوابق ورود و خروج:\\n\\n$history"
        }
    }
}
