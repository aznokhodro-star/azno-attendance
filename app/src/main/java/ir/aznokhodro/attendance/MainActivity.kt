package ir.aznokhodro.attendance

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class AttendanceItem(
    val employeeName: String,
    val eventType: String,
    val displayTime: String,
    val sortTime: Long
)

class MainActivity : Activity() {

    private val requestCode = 100
    private val managerUid = "eA2D0pm0KYUgBrvNTF9hX3jCn1y2"
    private val latitude = 35.38929732487915
    private val longitude = 51.59456277788627
    private val radius = 100f

    private lateinit var root: LinearLayout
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
        showLoginScreen()
    }

    override fun onResume() {
        super.onResume()
        if (::historyText.isInitialized && auth.currentUser?.uid != managerUid) {
            refreshHistory()
        }
    }

    private val navy = Color.rgb(9, 27, 56)
    private val blue = Color.rgb(25, 105, 190)
    private val silver = Color.rgb(220, 228, 239)
    private val ink = Color.rgb(31, 48, 72)

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, stroke: Int = Color.TRANSPARENT): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(18).toFloat()
            if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke)
        }

    private fun styleButton(button: Button, primary: Boolean = true) {
        button.setTextColor(Color.WHITE)
        button.textSize = 15f
        button.typeface = Typeface.DEFAULT_BOLD
        button.isAllCaps = false
        button.background = rounded(if (primary) blue else navy)
        button.setPadding(dp(18), dp(14), dp(18), dp(14))
        val params = button.layoutParams
        params?.let { it.height = dp(54); button.layoutParams = it }
    }

    private fun makeRoot(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
            setBackgroundColor(Color.rgb(242, 246, 251))
        }
    }

    private fun addTitle(parent: LinearLayout, text: String, size: Float = 23f) {
        parent.addView(TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(navy)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(0, dp(14), 0, dp(22))
        })
    }

    private fun styleInput(input: EditText) {
        input.textSize = 16f
        input.setTextColor(ink)
        input.setHintTextColor(Color.rgb(125, 139, 158))
        input.setPadding(dp(16), dp(14), dp(16), dp(14))
        input.background = rounded(Color.WHITE, silver)
    }

    private fun showLoginScreen(message: String = "") {
        root = makeRoot()
        root.setPadding(dp(24), dp(30), dp(24), dp(24))
        root.addView(ImageView(this).apply {
            setImageResource(R.drawable.azno_logo)
            adjustViewBounds = true
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            setPadding(0, dp(8), 0, dp(8))
        }, LinearLayout.LayoutParams(dp(112), dp(112)).apply {
            gravity = Gravity.CENTER
        })
        addTitle(root, "از نو خودرو\nسامانه حضور و غیاب", 25f)

        emailInput = EditText(this).apply {
            hint = "ایمیل کارمند یا مدیر"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        styleInput(emailInput)
        root.addView(emailInput, LinearLayout.LayoutParams(-1, dp(58)).apply { bottomMargin = dp(12) })

        passwordInput = EditText(this).apply {
            hint = "رمز عبور"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        styleInput(passwordInput)
        root.addView(passwordInput, LinearLayout.LayoutParams(-1, dp(58)).apply { bottomMargin = dp(18) })

        root.addView(Button(this).apply {
            text = "ورود به سامانه"
            styleButton(this)
            setOnClickListener { loginUser() }
        }, LinearLayout.LayoutParams(-1, dp(56)))

        statusText = TextView(this).apply {
            text = message
            textSize = 14f
            setTextColor(ink)
            gravity = Gravity.CENTER
            setPadding(0, dp(24), 0, dp(12))
        }
        root.addView(statusText)
        setContentView(root)
    }

    private fun loginUser() {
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

                if (user.uid == managerUid) {
                    attendancePrefs.edit().remove("userId").remove("employeeName").apply()
                    showManagerDashboard()
                    return@addOnSuccessListener
                }

                db.collection("employees").document(user.uid).get()
                    .addOnSuccessListener { document ->
                        if (!document.exists()) {
                            auth.signOut()
                            showLoginScreen("اطلاعات کارمند در سامانه ثبت نشده است.")
                            return@addOnSuccessListener
                        }

                        if (document.getBoolean("active") != true) {
                            auth.signOut()
                            showLoginScreen("حساب کاربری شما غیرفعال است.")
                            return@addOnSuccessListener
                        }

                        val name = document.getString("name") ?: "کارمند"
                        attendancePrefs.edit()
                            .putString("userId", user.uid)
                            .putString("employeeName", name)
                            .apply()
                        showEmployeeDashboard(name)
                    }
                    .addOnFailureListener { error ->
                        auth.signOut()
                        showLoginScreen("خطا در دریافت اطلاعات: ${error.message}")
                    }
            }
            .addOnFailureListener { error ->
                statusText.text = "ورود انجام نشد: ${error.message}"
            }
    }

    private fun showEmployeeDashboard(name: String) {
        root = makeRoot()
        addTitle(root, "پنل کارمند از نو خودرو", 22f)
        root.addView(TextView(this).apply {
            text = "خوش آمدید، $name"
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 20)
        })

        statusText = TextView(this).apply {
            text = "برای ثبت خودکار ورود و خروج، محدوده محل کار را فعال کنید."
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, 10, 0, 15)
        }
        root.addView(statusText)

        root.addView(Button(this).apply {
            text = "فعال‌سازی محدوده محل کار (۱۰۰ متر)"
            styleButton(this)
            setOnClickListener { checkPermissionsAndActivate() }
        })

        historyText = TextView(this).apply {
            textSize = 15f
            setPadding(0, 24, 0, 20)
        }
        root.addView(historyText)
        root.addView(Button(this).apply {
            text = "خروج از حساب"
            styleButton(this, false)
            setOnClickListener { logout() }
        })

        setContentView(root)
        refreshHistory()
    }

    private fun showManagerDashboard() {
        root = makeRoot()
        addTitle(root, "پنل مدیریت از نو خودرو", 23f)

        val scroll = ScrollView(this)
        val content = makeRoot()
        content.setPadding(0, 0, 0, 0)

        val intro = TextView(this).apply {
            text = "گزارش حضور و غیاب همه کارکنان"
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 18)
        }
        content.addView(intro)

        val refreshButton = Button(this).apply {
            text = "به‌روزرسانی گزارش‌ها"
            styleButton(this)
            setOnClickListener { loadManagerData() }
        }
        content.addView(refreshButton)

        statusText = TextView(this).apply {
            text = "برای دریافت فهرست و گزارش‌ها، دکمه به‌روزرسانی را بزنید."
            textSize = 14f
            setPadding(0, 14, 0, 14)
        }
        content.addView(statusText)

        content.addView(TextView(this).apply {
            text = "فهرست کارکنان"
            textSize = 19f
            setPadding(0, 18, 0, 8)
        })
        val employeesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = "employeesContainer"
        }
        content.addView(employeesContainer)

        content.addView(TextView(this).apply {
            text = "گزارش ورود و خروج"
            textSize = 19f
            setPadding(0, 22, 0, 8)
        })
        val reportsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = "reportsContainer"
        }
        content.addView(reportsContainer)

        content.addView(Button(this).apply {
            text = "خروج از حساب مدیر"
            styleButton(this, false)
            setOnClickListener { logout() }
        })

        scroll.addView(content)
        root.addView(scroll)
        setContentView(root)
        loadManagerData()
    }

    private fun findManagerContainer(tagName: String): LinearLayout? {
        val scroll = root.getChildAt(1) as? ScrollView ?: return null
        val content = scroll.getChildAt(0) as? LinearLayout ?: return null
        for (i in 0 until content.childCount) {
            val child = content.getChildAt(i)
            if (child is LinearLayout && child.tag == tagName) return child
        }
        return null
    }

    private fun loadManagerData() {
        if (auth.currentUser?.uid != managerUid) {
            showLoginScreen("دسترسی مدیر تأیید نشد. دوباره وارد شوید.")
            return
        }

        statusText.text = "در حال دریافت فهرست کارکنان و گزارش‌ها..."
        val employeesContainer = findManagerContainer("employeesContainer") ?: return
        val reportsContainer = findManagerContainer("reportsContainer") ?: return
        employeesContainer.removeAllViews()
        reportsContainer.removeAllViews()

        db.collection("employees").get()
            .addOnSuccessListener { employeeSnapshot ->
                val employees = employeeSnapshot.documents.filter { it.id != managerUid }
                if (employees.isEmpty()) {
                    employeesContainer.addView(makeMessage("هنوز کارمندی ثبت نشده است."))
                    statusText.text = "فهرست کارکنان دریافت شد."
                    return@addOnSuccessListener
                }

                employees.forEach { employee ->
                    val data = employee.data ?: emptyMap<String, Any>()
                    val name = data["name"] as? String ?: "بدون نام"
                    val email = data["email"] as? String ?: "ایمیل ثبت نشده"
                    val active = data["active"] as? Boolean == true
                    employeesContainer.addView(makeMessage(
                        "$name\n$email\nوضعیت: ${if (active) "فعال" else "غیرفعال"}"
                    ))
                }

                loadEmployeeEvents(employees, 0, mutableListOf())
            }
            .addOnFailureListener { error ->
                statusText.text = "خطا در دریافت فهرست کارکنان: ${error.message}"
            }
    }

    private fun loadEmployeeEvents(
        employees: List<DocumentSnapshot>,
        index: Int,
        allEvents: MutableList<AttendanceItem>
    ) {
        if (index >= employees.size) {
            renderManagerReports(allEvents)
            return
        }

        val employee = employees[index]
        val employeeName = employee.getString("name") ?: "بدون نام"

        db.collection("attendance")
            .document(employee.id)
            .collection("events")
            .get()
            .addOnSuccessListener { eventSnapshot ->
                eventSnapshot.documents.forEach { eventDoc ->
                    val data = eventDoc.data ?: return@forEach
                    val serverMillis = eventDoc.getTimestamp("timestamp")?.toDate()?.time
                    val deviceMillis = eventDoc.getLong("deviceTimestamp")
                    val sortTime = serverMillis ?: deviceMillis ?: 0L
                    val displayTime = eventDoc.getString("deviceTime")
                        ?: if (sortTime > 0L) {
                            SimpleDateFormat("yyyy/MM/dd - HH:mm:ss", Locale.getDefault())
                                .format(Date(sortTime))
                        } else {
                            "زمان نامشخص"
                        }

                    allEvents.add(
                        AttendanceItem(
                            employeeName = employeeName,
                            eventType = eventDoc.getString("eventType") ?: "نامشخص",
                            displayTime = displayTime,
                            sortTime = sortTime
                        )
                    )
                }
                loadEmployeeEvents(employees, index + 1, allEvents)
            }
            .addOnFailureListener { error ->
                allEvents.add(
                    AttendanceItem(
                        employeeName = employeeName,
                        eventType = "خطا در دریافت سوابق: ${error.message}",
                        displayTime = "",
                        sortTime = 0L
                    )
                )
                loadEmployeeEvents(employees, index + 1, allEvents)
            }
    }

    private fun renderManagerReports(events: MutableList<AttendanceItem>) {
        val reportsContainer = findManagerContainer("reportsContainer") ?: return
        reportsContainer.removeAllViews()

        if (events.isEmpty()) {
            reportsContainer.addView(makeMessage("هنوز هیچ ورود یا خروجی در سرور ثبت نشده است."))
            statusText.text = "فهرست کارکنان بررسی شد؛ هنوز رویدادی ثبت نشده است."
            return
        }

        events.sortByDescending { it.sortTime }
        events.forEach { event ->
            val typeLabel = when (event.eventType) {
                "ورود" -> "ورود"
                "خروج" -> "خروج"
                else -> event.eventType
            }
            reportsContainer.addView(makeMessage(
                "${event.employeeName}\n$typeLabel\n${event.displayTime}"
            ))
        }
        statusText.text = "گزارش دریافت شد: ${events.size} رویداد."
    }

    private fun makeMessage(message: String): TextView {
        return TextView(this).apply {
            text = message
            textSize = 15f
            setTextColor(ink)
            typeface = Typeface.DEFAULT
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = rounded(Color.WHITE, silver)
            val params = LinearLayout.LayoutParams(-1, -2)
            params.bottomMargin = dp(10)
            layoutParams = params
        }
    }

    private fun logout() {
        auth.signOut()
        attendancePrefs.edit().remove("userId").remove("employeeName").apply()
        showLoginScreen("از حساب خارج شدید.")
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
        if (!::historyText.isInitialized) return
        val history = attendancePrefs.getString("events", "") ?: ""
        historyText.text = if (history.isBlank()) {
            "هنوز ورود یا خروجی ثبت نشده است."
        } else {
            "سوابق ورود و خروج:\n\n$history"
        }
    }
}
