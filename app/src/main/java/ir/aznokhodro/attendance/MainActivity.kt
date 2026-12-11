package ir.aznokhodro.attendance

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.ByteArrayOutputStream
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import java.util.TimeZone
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.FrameLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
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
    val sortTime: Long,
    val source: String = "AUTO_GEOFENCE",
    val reason: String = ""
)

class MainActivity : Activity() {

    private val requestCode = 100
    private val managerUid = "eA2D0pm0KYUgBrvNTF9hX3jCn1y2"
    private val latitude = 35.38929732487915
    private val longitude = 51.59456277788627
    private val effectiveLatitude: Double
        get() = if (attendancePrefs.getBoolean("gpsTestMode", false))
            java.lang.Double.longBitsToDouble(attendancePrefs.getLong("gpsTestLatitude", java.lang.Double.doubleToRawLongBits(latitude)))
        else latitude
    private val effectiveLongitude: Double
        get() = if (attendancePrefs.getBoolean("gpsTestMode", false))
            java.lang.Double.longBitsToDouble(attendancePrefs.getLong("gpsTestLongitude", java.lang.Double.doubleToRawLongBits(longitude)))
        else longitude
    private val radius: Float
        get() = if (attendancePrefs.getBoolean("gpsTestMode", false)) 100f
        else attendancePrefs.getFloat("geofenceRadius", 100f)
    private var pendingTestLocationPermission = false

    private lateinit var root: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var historyText: TextView
    private lateinit var todayEntryText: TextView
    private lateinit var todayExitText: TextView
    private lateinit var emailInput: EditText
    private lateinit var passwordInput: EditText
    private val clockHandler = Handler(Looper.getMainLooper())
    private var clockRunnable: Runnable? = null
    private var managerLeaveButton: Button? = null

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
        root.layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        root.setPadding(dp(22), dp(22), dp(22), dp(18))
        root.setBackgroundResource(R.drawable.login_background)

        root.addView(ImageView(this).apply {
            setImageResource(R.drawable.azno_logo)
            adjustViewBounds = true
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(0, dp(2), 0, dp(2))
        }, LinearLayout.LayoutParams(dp(104), dp(104)).apply {
            gravity = Gravity.CENTER
        })

        root.addView(TextView(this).apply {
            text = "از نو خودرو"
            textSize = 27f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setShadowLayer(dp(5).toFloat(), 0f, dp(2).toFloat(), Color.BLACK)
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })

        root.addView(TextView(this).apply {
            text = "سامانه حضور و غیاب"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(silver)
            gravity = Gravity.CENTER
            setPadding(0, dp(3), 0, dp(3))
        })

        root.addView(ImageView(this).apply {
            setImageResource(R.drawable.login_car)
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
        }, LinearLayout.LayoutParams(-1, dp(142)).apply {
            topMargin = dp(2); bottomMargin = dp(8)
        })

        val loginCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
            setPadding(dp(16), dp(17), dp(16), dp(17))
            background = rounded(Color.argb(238, 239, 245, 255), Color.rgb(185, 205, 232))
        }

        emailInput = EditText(this).apply {
            hint = "ایمیل کارمند یا مدیر"
            textSize = 15f
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        styleInput(emailInput)
        loginCard.addView(emailInput, LinearLayout.LayoutParams(-1, dp(56)).apply {
            bottomMargin = dp(11)
        })

        passwordInput = EditText(this).apply {
            hint = "رمز عبور"
            textSize = 15f
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        styleInput(passwordInput)
        loginCard.addView(passwordInput, LinearLayout.LayoutParams(-1, dp(56)).apply {
            bottomMargin = dp(14)
        })

        loginCard.addView(Button(this).apply {
            text = "ورود به سامانه"
            styleButton(this)
            setOnClickListener { loginUser() }
        }, LinearLayout.LayoutParams(-1, dp(54)))

        statusText = TextView(this).apply {
            text = message
            textSize = 13f
            setTextColor(ink)
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }
        loginCard.addView(statusText)
        root.addView(loginCard, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(3)
        })

        root.addView(TextView(this).apply {
            text = "همراه تیم حرفه‌ای از نو خودرو"
            textSize = 13f
            setTextColor(silver)
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(12), 0, dp(2))
        })

        root.addView(TextView(this).apply {
            text = "طراح اپلیکیشن : مرتضی سهرابی"
            textSize = 12f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, 0)
        })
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
                    GeofenceRegistration.remove(this)
                    attendancePrefs.edit()
                        .remove("userId").remove("employeeName")
                        .remove("workplaceState").remove("lastTransitionType")
                        .remove("lastTransitionAt")
                        .apply()
                    showManagerDashboard()
                    return@addOnSuccessListener
                }

                db.collection("employees").document(user.uid).get()
                    .addOnSuccessListener { document ->
                        if (!document.exists()) {
                            GeofenceRegistration.remove(this)
                            attendancePrefs.edit().remove("userId").remove("employeeName").apply()
                            auth.signOut()
                            showLoginScreen("اطلاعات کارمند در سامانه ثبت نشده است.")
                            return@addOnSuccessListener
                        }

                        if (document.getBoolean("active") != true) {
                            GeofenceRegistration.remove(this)
                            attendancePrefs.edit().remove("userId").remove("employeeName").apply()
                            auth.signOut()
                            showLoginScreen("حساب کاربری شما غیرفعال است.")
                            return@addOnSuccessListener
                        }

                        val name = document.getString("name") ?: "کارمند"
                        val previousUserId = attendancePrefs.getString("userId", null)
                        if (previousUserId != user.uid) {
                            GeofenceRegistration.remove(this)
                            attendancePrefs.edit()
                                .remove("workplaceState")
                                .remove("lastTransitionType")
                                .remove("lastTransitionAt")
                                .apply()
                        }
                        attendancePrefs.edit()
                            .putString("userId", user.uid)
                            .putString("employeeName", name)
                            .putString("employeePhotoBase64", document.getString("photoBase64") ?: "")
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
        stopManagerClock()
        root = makeRoot()
        root.setPadding(dp(14), dp(14), dp(14), dp(14))
        root.layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
            setPadding(0, 0, 0, dp(12))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(navy)
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(TextView(this).apply {
            text = "از نو خودرو"; textSize = 21f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE); gravity = Gravity.RIGHT
        })
        brand.addView(TextView(this).apply {
            text = "سامانه حضور و غیاب"; textSize = 12f
            setTextColor(silver); gravity = Gravity.RIGHT
            setPadding(0, dp(4), 0, 0)
        })
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        val avatar = ImageView(this).apply {
            setImageResource(if (name.startsWith("خانم")) R.drawable.avatar_female else R.drawable.avatar_male)
            scaleType = ImageView.ScaleType.CENTER_CROP
            attendancePrefs.getString("employeePhotoBase64", null)?.takeIf { it.isNotBlank() }?.let { encoded ->
                try {
                    val bytes = Base64.decode(encoded, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { setImageBitmap(it) }
                } catch (_: Exception) {
                    setImageResource(if (name.startsWith("خانم")) R.drawable.avatar_female else R.drawable.avatar_male)
                }
            }
            background = rounded(Color.WHITE); clipToOutline = true
        }
        avatar.background = rounded(Color.WHITE, Color.rgb(95, 139, 190))
        avatar.setPadding(dp(2), dp(2), dp(2), dp(2))
        header.addView(avatar, LinearLayout.LayoutParams(dp(60), dp(60)).apply {
            marginStart = dp(16)
        })
        content.addView(header, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        content.addView(TextView(this).apply {
            text = "سلام، $name 👋"; textSize = 21f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(navy); gravity = Gravity.RIGHT
            setPadding(dp(3), dp(4), dp(3), dp(4))
        })
        val dateCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = rounded(Color.WHITE, silver)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        val employeeDate = TextView(this).apply {
            textSize = 13f; setTextColor(ink); gravity = Gravity.RIGHT
        }
        val employeeClock = TextView(this).apply {
            textSize = 28f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(navy); gravity = Gravity.RIGHT; setPadding(0, dp(5), 0, 0)
        }
        dateCard.addView(employeeDate); dateCard.addView(employeeClock)
        content.addView(dateCard, LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(8); bottomMargin = dp(12)
        })
        fun updateEmployeeClock() {
            val now = Date()
            val zone = TimeZone.getTimeZone("Asia/Tehran")
            val locale = Locale("fa", "IR")
            employeeDate.text = SimpleDateFormat("EEEE، d MMMM yyyy", locale).apply { timeZone = zone }.format(now)
            employeeClock.text = persianDigits(SimpleDateFormat("HH:mm:ss", Locale.US).apply { timeZone = zone }.format(now))
        }
        updateEmployeeClock()
        val tick = object : Runnable {
            override fun run() {
                if (!isFinishing && employeeClock.isAttachedToWindow) {
                    updateEmployeeClock()
                    clockHandler.postDelayed(this, 1000L)
                }
            }
        }
        clockRunnable = tick
        clockHandler.postDelayed(tick, 1000L)

        val gpsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = rounded(Color.rgb(27, 52, 84))
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        gpsCard.addView(TextView(this).apply {
            text = "وضعیت موقعیت مکانی"; textSize = 12f; setTextColor(silver); gravity = Gravity.RIGHT
        })
        statusText = TextView(this).apply {
            text = "در حال بررسی موقعیت مکانی..."; textSize = 15f
            typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE)
            gravity = Gravity.RIGHT; setPadding(0, dp(8), 0, 0)
        }
        gpsCard.addView(statusText)
        content.addView(gpsCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        content.addView(Button(this).apply {
            text = "فعال‌سازی محدوده محل کار"; styleButton(this)
            setOnClickListener { checkPermissionsAndActivate() }
        }, LinearLayout.LayoutParams(-1, dp(54)).apply { bottomMargin = dp(12) })

        val manualAttendanceRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        manualAttendanceRow.addView(Button(this).apply {
            text = "ثبت دستی ورود"; styleButton(this, false)
            setOnClickListener { showManualAttendanceDialog("ورود") }
        }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(4) })
        manualAttendanceRow.addView(Button(this).apply {
            text = "ثبت دستی خروج"; styleButton(this, false)
            setOnClickListener { showManualAttendanceDialog("خروج") }
        }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginStart = dp(4) })
        content.addView(manualAttendanceRow, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })

        val todayCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = rounded(Color.WHITE, silver)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        todayCard.addView(TextView(this).apply {
            text = "وضعیت حضور امروز"; textSize = 17f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(navy); gravity = Gravity.RIGHT
        })
        val timesRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun makeTimeBox(label: String): Pair<LinearLayout, TextView> {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; background = rounded(Color.rgb(242, 246, 251))
                setPadding(dp(10), dp(10), dp(10), dp(10))
            }
            box.addView(TextView(this).apply {
                text = label; textSize = 12f; setTextColor(ink); gravity = Gravity.RIGHT
            })
            val value = TextView(this).apply {
                text = "--:--"; textSize = 20f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(navy); gravity = Gravity.RIGHT; setPadding(0, dp(5), 0, 0)
            }
            box.addView(value)
            return Pair(box, value)
        }
        val entry = makeTimeBox("ساعت ورود")
        val exit = makeTimeBox("ساعت خروج")
        todayEntryText = entry.second; todayExitText = exit.second
        timesRow.addView(entry.first, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(4) })
        timesRow.addView(exit.first, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(4) })
        todayCard.addView(timesRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        content.addView(todayCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        val historyCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; background = rounded(Color.WHITE, silver)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        historyCard.addView(TextView(this).apply {
            text = "سوابق حضور و غیاب"; textSize = 17f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(navy); gravity = Gravity.RIGHT
        })
        historyText = TextView(this).apply {
            text = "در حال دریافت سوابق..."; textSize = 13f; setTextColor(ink)
            gravity = Gravity.RIGHT; setPadding(0, dp(10), 0, 0)
        }
        historyCard.addView(historyText)
        content.addView(historyCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        content.addView(Button(this).apply {
            text = "🗓 درخواست مرخصی"; styleButton(this)
            setOnClickListener { showEmployeeLeaveDialog() }
        }, LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(8) })
        content.addView(Button(this).apply {
            text = "📋 وضعیت درخواست‌های مرخصی"; styleButton(this, false)
            setOnClickListener { showEmployeeLeaveStatus(name) }
        }, LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(8) })
        content.addView(Button(this).apply {
            text = "✓ وظایف من"; styleButton(this, false)
            setOnClickListener { showEmployeeTasksDialog() }
        }, LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(8) })
        content.addView(Button(this).apply {
            text = "به‌روزرسانی وضعیت و سوابق"; styleButton(this)
            setOnClickListener { updateEmployeeLocationStatus(); refreshHistory() }
        }, LinearLayout.LayoutParams(-1, dp(52)).apply { bottomMargin = dp(8) })
        content.addView(Button(this).apply {
            text = "خروج از حساب"; styleButton(this, false); setOnClickListener { logout() }
        }, LinearLayout.LayoutParams(-1, dp(52)))
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        updateEmployeeLocationStatus()
        refreshHistory()
    }

    private fun updateEmployeeLocationStatus() {
        if (!::statusText.isInitialized) return
        val granted = ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            statusText.text = "مجوز مکان‌یابی فعال نیست؛ برای فعال‌سازی محدوده، دکمه زیر را بزنید."
            return
        }
        try {
            LocationServices.getFusedLocationProviderClient(this).lastLocation
                .addOnSuccessListener { location ->
                    if (!::statusText.isInitialized) return@addOnSuccessListener
                    if (location == null) {
                        statusText.text = "موقعیت فعلی در دسترس نیست؛ GPS گوشی را روشن و دوباره بررسی کنید."
                        return@addOnSuccessListener
                    }
                    val distance = FloatArray(1)
                    android.location.Location.distanceBetween(effectiveLatitude, effectiveLongitude, location.latitude, location.longitude, distance)
                    val meters = distance[0].toInt()
                    val inside = meters <= radius.toInt()
                    val state = if (inside) "داخل محدوده محل کار هستید" else "خارج از محدوده محل کار هستید"
                    statusText.text = "$state\nفاصله تا محل کار: ${persianDigits(meters.toString())} متر"
                }
                .addOnFailureListener { error ->
                    if (::statusText.isInitialized) statusText.text = "دریافت موقعیت ناموفق بود: ${error.message}"
                }
        } catch (e: SecurityException) {
            statusText.text = "دسترسی مکان‌یابی کافی نیست."
        }
    }

    private fun showManagerDashboard() {
        stopManagerClock()
        root = makeRoot()
        root.setPadding(dp(14), dp(14), dp(14), dp(12))
        root.addView(makePersianDateTimeHeader(), LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(12)
        })

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(12))
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(20))
            background = rounded(navy)
        }
        val heroText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
        }
        heroText.addView(TextView(this).apply {
            text = "از نو خودرو"
            textSize = 25f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.RIGHT
        })
        heroText.addView(TextView(this).apply {
            text = "مدیریت حضور و غیاب کارکنان"
            textSize = 14f
            setTextColor(silver)
            gravity = Gravity.RIGHT
            setPadding(0, dp(7), 0, 0)
        })
        hero.addView(heroText, LinearLayout.LayoutParams(0, -2, 1f))
        hero.addView(TextView(this).apply {
            text = "●  مدیر"
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = rounded(Color.rgb(20, 74, 132), Color.rgb(62, 160, 235))
            setPadding(dp(13), dp(9), dp(13), dp(9))
        }, LinearLayout.LayoutParams(-2, -2).apply {
            marginStart = dp(16)
        })
        content.addView(hero, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(14)
        })

        val stats = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        stats.addView(makeStatCard("کل کارکنان", "—", Color.rgb(20, 72, 132), "statTotal"),
            LinearLayout.LayoutParams(0, dp(94), 1f).apply { marginEnd = dp(4) })
        stats.addView(makeStatCard("فعال", "—", Color.rgb(14, 145, 91), "statActive"),
            LinearLayout.LayoutParams(0, dp(94), 1f).apply { marginStart = dp(4); marginEnd = dp(4) })
        stats.addView(makeStatCard("غیرفعال", "—", Color.rgb(190, 48, 61), "statInactive"),
            LinearLayout.LayoutParams(0, dp(94), 1f).apply { marginStart = dp(4) })
        content.addView(stats, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })

        content.addView(TextView(this).apply {
            text = "مدیریت سریع"
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(navy)
            gravity = Gravity.RIGHT
            setPadding(dp(3), dp(6), dp(3), dp(8))
        })
        val actions1 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions1.addView(managerActionButton("＋ افزودن کارمند") { showAddEmployeeDialog() },
            LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(5) })
        actions1.addView(managerActionButton("⚙ تنظیمات") {
            showManagerSettings()
        }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginStart = dp(5) })
        content.addView(actions1, LinearLayout.LayoutParams(-1, -2).apply {
            bottomMargin = dp(10)
        })
        val actions3 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(2), 0, dp(10))
        }
        actions3.addView(managerActionButton("▦ گزارش کارکرد ماهانه") {
            showMonthlyWorkReportScreen()
        }, LinearLayout.LayoutParams(-1, dp(52)))
        content.addView(actions3)

        managerLeaveButton = managerActionButton("✉ درخواست‌های مرخصی") {
            showManagerLeaveRequestsScreen()
        }
        managerLeaveButton?.tag = "managerLeaveButton"
        content.addView(managerLeaveButton, LinearLayout.LayoutParams(-1, dp(52)).apply {
            bottomMargin = dp(8)
        })

        content.addView(managerActionButton("▤ تاریخچه ورود و خروج‌ها") {
            showAttendanceHistoryScreen()
        }, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(2); bottomMargin = dp(8) })

        content.addView(sectionHeading("کارکنان و سمت‌ها"))
        content.addView(Button(this).apply {
            text = "＋ تعیین وظیفه"
            styleButton(this)
            setOnClickListener { showAssignTaskDialog() }
        }, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(8) })
        val employeesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = "employeesContainer"
        }
        content.addView(employeesContainer)

        statusText = TextView(this).apply {
            text = ""
            visibility = android.view.View.GONE
        }
        content.addView(Button(this).apply {
            text = "به‌روزرسانی اطلاعات"
            styleButton(this)
            setOnClickListener { loadManagerData() }
        })
        content.addView(Button(this).apply {
            text = "خروج از حساب مدیر"
            styleButton(this, false)
            setOnClickListener { logout() }
        }, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(8) })

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        loadManagerData()
    }

    private fun sectionHeading(label: String): TextView = TextView(this).apply {
        text = label
        textSize = 19f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(navy)
        gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(14), dp(4), dp(8))
    }

    private fun managerActionButton(label: String, action: () -> Unit): Button =
        Button(this).apply {
            text = label
            styleButton(this)
            textSize = 14f
            setOnClickListener { action() }
        }

    private fun showAddEmployeeDialog() {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        val nameInput = EditText(this).apply { hint = "نام و نام خانوادگی" }
        val emailInput = EditText(this).apply {
            hint = "ایمیل کارمند"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
        }
        val passwordInput = EditText(this).apply {
            hint = "رمز اولیه (حداقل ۶ کاراکتر)"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        listOf(nameInput, emailInput, passwordInput).forEach {
            styleInput(it)
            form.addView(it, LinearLayout.LayoutParams(-1, dp(54)).apply {
                bottomMargin = dp(10)
            })
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("افزودن کارمند جدید")
            .setView(form)
            .setNegativeButton("انصراف", null)
            .setPositiveButton("ثبت کارمند", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = nameInput.text.toString().trim()
                val email = emailInput.text.toString().trim()
                val password = passwordInput.text.toString()
                if (name.isBlank() || email.isBlank() || password.length < 6) {
                    Toast.makeText(this, "نام، ایمیل و رمز حداقل ۶ کاراکتری را کامل کنید.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                createEmployeeAccount(name, email, password, dialog)
            }
        }
        dialog.show()
    }

    private fun createEmployeeAccount(name: String, email: String, password: String, dialog: AlertDialog) {
        try {
            val defaultOptions = FirebaseApp.getInstance().options
            val secondaryOptions = FirebaseOptions.Builder()
                .setApplicationId(defaultOptions.applicationId!!)
                .setApiKey(defaultOptions.apiKey!!)
                .setProjectId(defaultOptions.projectId!!)
                .setGcmSenderId(defaultOptions.gcmSenderId!!)
                .build()
            val secondaryApp = FirebaseApp.getApps(this).firstOrNull {
                it.name == "EmployeeCreation"
            } ?: FirebaseApp.initializeApp(this, secondaryOptions, "EmployeeCreation")
            val secondaryAuth = FirebaseAuth.getInstance(secondaryApp)
            secondaryAuth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener { result ->
                    val uid = result.user?.uid
                    if (uid == null) {
                        Toast.makeText(this, "ساخت حساب ناموفق بود.", Toast.LENGTH_LONG).show()
                        dialog.dismiss()
                        return@addOnSuccessListener
                    }
                    db.collection("employees").document(uid).set(
                        mapOf(
                            "name" to name,
                            "email" to email,
                            "active" to true,
                            "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                        )
                    ).addOnSuccessListener {
                        secondaryAuth.signOut()
                        dialog.dismiss()
                        Toast.makeText(this, "کارمند با موفقیت اضافه شد.", Toast.LENGTH_LONG).show()
                        loadManagerData()
                    }.addOnFailureListener { error ->
                        secondaryAuth.signOut()
                        Toast.makeText(this, "حساب ساخته شد اما ذخیره اطلاعات ناموفق بود: ${error.message}", Toast.LENGTH_LONG).show()
                    }
                }
                .addOnFailureListener { error ->
                    Toast.makeText(this, "خطا در ساخت حساب: ${error.message}", Toast.LENGTH_LONG).show()
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = true
                }
        } catch (error: Exception) {
            Toast.makeText(this, "خطا در آماده‌سازی ثبت کارمند: ${error.message}", Toast.LENGTH_LONG).show()
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled = true
        }
    }

    private fun showManagerSettings() {
        AlertDialog.Builder(this)
            .setTitle("تنظیمات محدوده محل کار")
            .setItems(arrayOf(
                "ثبت موقعیت فعلی به‌عنوان محل آزمایشی (شعاع ۱۰۰ متر)",
                "بازگشت به مختصات واقعی شرکت",
                "تنظیم شعاع محدوده واقعی"
            )) { _, which ->
                when (which) {
                    0 -> setTemporaryTestLocation()
                    1 -> restoreRealWorkplaceLocation()
                    2 -> showRealGeofenceRadiusDialog()
                }
            }
            .setNegativeButton("بستن", null)
            .show()
    }

    private fun showRealGeofenceRadiusDialog() {
        val radiusInput = EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(attendancePrefs.getFloat("geofenceRadius", 100f).toInt().toString())
            hint = "شعاع به متر"
        }
        AlertDialog.Builder(this)
            .setTitle("تنظیم شعاع واقعی شرکت")
            .setMessage("این مقدار فقط برای مختصات واقعی شرکت ذخیره می‌شود؛ حالت آزمایشی همیشه شعاع ۱۰۰ متر دارد.")
            .setView(radiusInput)
            .setNegativeButton("انصراف", null)
            .setPositiveButton("ذخیره") { _, _ ->
                val value = radiusInput.text.toString().toFloatOrNull()
                if (value == null || value < 50f || value > 1000f) {
                    Toast.makeText(this, "شعاع باید بین ۵۰ تا ۱۰۰۰ متر باشد.", Toast.LENGTH_LONG).show()
                } else {
                    attendancePrefs.edit().putFloat("geofenceRadius", value).apply()
                    Toast.makeText(this, "شعاع واقعی شرکت روی " + value.toInt() + " متر ذخیره شد.", Toast.LENGTH_LONG).show()
                }
            }
            .show()
    }

    private fun setTemporaryTestLocation() {
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            pendingTestLocationPermission = true
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                101
            )
            return
        }
        captureTemporaryTestLocation()
    }

    private fun captureTemporaryTestLocation() {
        Toast.makeText(this, "در حال دریافت موقعیت فعلی برای آزمایش GPS...", Toast.LENGTH_LONG).show()
        val tokenSource = CancellationTokenSource()
        LocationServices.getFusedLocationProviderClient(this)
            .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, tokenSource.token)
            .addOnSuccessListener { location ->
                if (location == null || !location.latitude.isFinite() || !location.longitude.isFinite() ||
                    !location.accuracy.isFinite() || location.accuracy > 50f) {
                    Toast.makeText(this, "موقعیت دقیق دریافت نشد. GPS را روشن کنید و در فضای باز دوباره تلاش کنید.", Toast.LENGTH_LONG).show()
                    return@addOnSuccessListener
                }
                attendancePrefs.edit()
                    .putBoolean("gpsTestMode", true)
                    .putLong("gpsTestLatitude", java.lang.Double.doubleToRawLongBits(location.latitude))
                    .putLong("gpsTestLongitude", java.lang.Double.doubleToRawLongBits(location.longitude))
                    .putFloat("gpsTestAccuracy", location.accuracy)
                    .apply()
                GeofenceRegistration.remove(this)
                Toast.makeText(this, "موقعیت فعلی به‌عنوان محل آزمایشی ثبت شد؛ شعاع تست ۱۰۰ متر است. اکنون با حساب کارمند محدوده را فعال کنید.", Toast.LENGTH_LONG).show()
            }
            .addOnFailureListener { error ->
                Toast.makeText(this, "دریافت موقعیت ناموفق بود: " + (error.message ?: ""), Toast.LENGTH_LONG).show()
            }
    }

    private fun restoreRealWorkplaceLocation() {
        attendancePrefs.edit().putBoolean("gpsTestMode", false).apply()
        GeofenceRegistration.remove(this)
        Toast.makeText(this, "حالت آزمایشی خاموش شد؛ مختصات واقعی شرکت دوباره فعال است. محدوده را دوباره فعال کنید.", Toast.LENGTH_LONG).show()
    }

    private fun persianDigits(value: String): String {
        val english = "0123456789"
        val persian = "۰۱۲۳۴۵۶۷۸۹"
        return value.map { ch ->
            val index = english.indexOf(ch)
            if (index >= 0) persian[index] else ch
        }.joinToString("")
    }

    private fun makePersianDateTimeHeader(): LinearLayout {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(18), dp(18), dp(18))
            background = rounded(navy)
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }

        val weekday = TextView(this).apply {
            textSize = 15f
            setTextColor(silver)
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        val date = TextView(this).apply {
            textSize = 17f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(5), 0, dp(8))
        }
        val time = TextView(this).apply {
            textSize = 34f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.04f
        }

        header.addView(weekday, LinearLayout.LayoutParams(-1, -2))
        header.addView(date, LinearLayout.LayoutParams(-1, -2))
        header.addView(time, LinearLayout.LayoutParams(-1, -2))

        val weekdayNames = arrayOf(
            "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه",
            "پنجشنبه", "جمعه", "شنبه"
        )
        val monthNames = arrayOf(
            "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
            "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
        )
        val zone = TimeZone.getTimeZone("Asia/Tehran")

        fun updateClock() {
            val now = System.currentTimeMillis()
            val persianLocale = Locale("fa", "IR")
            val dayName = java.text.SimpleDateFormat("EEEE", persianLocale).apply {
                timeZone = zone
            }.format(Date(now))
            val dateText = java.text.SimpleDateFormat("d MMMM yyyy", persianLocale).apply {
                timeZone = zone
            }.format(Date(now))
            val timeText = java.text.SimpleDateFormat("HH:mm:ss", Locale.US).apply {
                timeZone = zone
            }.format(Date(now))
            weekday.text = dayName
            date.text = persianDigits(dateText)
            time.text = persianDigits(timeText)
        }

        updateClock()
        val tick = object : Runnable {
            override fun run() {
                if (!isFinishing && header.isAttachedToWindow) {
                    updateClock()
                    clockHandler.postDelayed(this, 1000L)
                }
            }
        }
        clockRunnable = tick
        clockHandler.postDelayed(tick, 1000L)
        return header
    }

    private fun stopManagerClock() {
        clockRunnable?.let { clockHandler.removeCallbacks(it) }
        clockRunnable = null
    }

    private fun findManagerContainer(tagName: String): LinearLayout? {
        fun findTagged(view: android.view.View): LinearLayout? {
            if (view is LinearLayout && view.tag == tagName) return view
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) {
                    val found = findTagged(view.getChildAt(i))
                    if (found != null) return found
                }
            }
            return null
        }
        return findTagged(root)
    }

    private fun loadManagerData() {
        if (auth.currentUser?.uid != managerUid) {
            showLoginScreen("دسترسی مدیر تأیید نشد. دوباره وارد شوید.")
            return
        }

        statusText.text = "در حال دریافت فهرست کارکنان..."
        val employeesContainer = findManagerContainer("employeesContainer") ?: return
        employeesContainer.removeAllViews()

        db.collection("employees").get()
            .addOnSuccessListener { employeeSnapshot ->
                val employees = employeeSnapshot.documents.filter { it.id != managerUid }
                if (employees.isEmpty()) {
                    employeesContainer.addView(makeMessage("هنوز کارمندی ثبت نشده است."))
                    updateStat("statTotal", "۰")
                    updateStat("statActive", "۰")
                    updateStat("statInactive", "۰")
                    statusText.text = "فهرست کارکنان دریافت شد."
                    return@addOnSuccessListener
                }
                val activeCount = employees.count { it.getBoolean("active") == true }
                updateStat("statTotal", employees.size.toString())
                updateStat("statActive", activeCount.toString())
                updateStat("statInactive", (employees.size - activeCount).toString())

                employees.forEach { employee ->
                    val data = employee.data ?: emptyMap<String, Any>()
                    val name = data["name"] as? String ?: "بدون نام"
                    val email = data["email"] as? String ?: "ایمیل ثبت نشده"
                    val jobTitle = (data["jobTitle"] as? String).orEmpty().ifBlank { "سمت تعیین نشده" }
                    val active = data["active"] as? Boolean == true
                    val genderValue = (data["gender"] ?: data["sex"] ?: "").toString()
                    val isFemale = (data["isFemale"] as? Boolean)
                        ?: name.startsWith("خانم") || genderValue.contains("زن") ||
                           genderValue.contains("female", ignoreCase = true)
                    val employeeCard = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        background = rounded(Color.WHITE, silver)
                        setPadding(dp(8), dp(6), dp(8), dp(6))
                    }
                    employeeCard.addView(makePersonCard(
                        name,
                        jobTitle,
                        if (active) "فعال" else "غیرفعال",
                        if (isFemale) R.drawable.avatar_female else R.drawable.avatar_male,
                        active,
                        data["photoBase64"] as? String,
                        { chooseEmployeePhoto(employee.id) }
                    ))
                    if (employee.id != managerUid) {
                        employeeCard.addView(Button(this).apply {
                            text = if (active) "غیرفعال‌کردن / حذف از فهرست" else "فعال‌سازی مجدد"
                            styleButton(this, !active)
                            setOnClickListener {
                                val newActive = !active
                                AlertDialog.Builder(this@MainActivity)
                                    .setTitle(if (newActive) "فعال‌سازی کارمند" else "غیرفعال‌سازی کارمند")
                                    .setMessage(if (newActive) "این کارمند دوباره امکان ورود خواهد داشت." else "حساب از فهرست فعال خارج می‌شود و ورود او مسدود خواهد شد. حساب ورود اصلی حذف نمی‌شود.")
                                    .setNegativeButton("انصراف", null)
                                    .setPositiveButton("تأیید") { _, _ ->
                                        db.collection("employees").document(employee.id)
                                            .update("active", newActive)
                                            .addOnSuccessListener {
                                                Toast.makeText(this@MainActivity, "وضعیت کارمند به‌روزرسانی شد.", Toast.LENGTH_SHORT).show()
                                                loadManagerData()
                                            }
                                            .addOnFailureListener { error ->
                                                Toast.makeText(this@MainActivity, "خطا: ${error.message}", Toast.LENGTH_LONG).show()
                                            }
                                    }.show()
                            }
                        }, LinearLayout.LayoutParams(-1, dp(46)).apply { topMargin = dp(6) })
                    }
                    employeesContainer.addView(employeeCard, LinearLayout.LayoutParams(-1, -2).apply {
                        bottomMargin = dp(10)
                    })
                }

                statusText.text = "فهرست کارکنان دریافت شد."
                loadManagerLeaveRequests()
            }
            .addOnFailureListener { error ->
                statusText.text = "خطا در دریافت فهرست کارکنان: ${error.message}"
            }
    }

    private fun renderMonthlyReport(events: List<AttendanceItem>) {
        val container = findManagerContainer("monthlyContainer") ?: return
        container.removeAllViews()
        val zone = TimeZone.getTimeZone("Asia/Tehran")
        val calendar = java.util.Calendar.getInstance(zone)
        calendar.set(java.util.Calendar.DAY_OF_MONTH, 1)
        calendar.set(java.util.Calendar.HOUR_OF_DAY, 0)
        calendar.set(java.util.Calendar.MINUTE, 0)
        calendar.set(java.util.Calendar.SECOND, 0)
        calendar.set(java.util.Calendar.MILLISECOND, 0)
        val monthStart = calendar.timeInMillis
        calendar.add(java.util.Calendar.MONTH, 1)
        val monthEnd = calendar.timeInMillis
        val monthLabel = SimpleDateFormat("MMMM yyyy", Locale("fa", "IR")).apply {
            timeZone = zone
        }.format(Date(monthStart))
        container.addView(makeMessage("خلاصه کارکرد " + monthLabel + " (بر اساس جفت‌سازی ورود و خروج ثبت‌شده)"))
        val monthly = events.filter { it.sortTime >= monthStart && it.sortTime < monthEnd }
            .groupBy { it.employeeName }
        if (monthly.isEmpty()) {
            container.addView(makeMessage("برای این ماه هنوز رویدادی ثبت نشده است."))
            return
        }
        monthly.toSortedMap().forEach { (employeeName, items) ->
            val byDay = items.sortedBy { it.sortTime }.groupBy {
                SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = zone }.format(Date(it.sortTime))
            }
            var totalMillis = 0L
            var days = 0
            byDay.values.forEach { dayEvents ->
                var entryTime: Long? = null
                var dayMillis = 0L
                dayEvents.forEach { event ->
                    when (event.eventType) {
                        "ورود" -> if (entryTime == null) entryTime = event.sortTime
                        "خروج" -> {
                            val start = entryTime
                            if (start != null && event.sortTime > start) {
                                dayMillis += event.sortTime - start
                                entryTime = null
                            }
                        }
                    }
                }
                if (dayMillis > 0L) {
                    totalMillis += dayMillis
                    days++
                }
            }
            val hours = totalMillis / 3600000L
            val minutes = (totalMillis % 3600000L) / 60000L
            container.addView(makePersonCard(
                employeeName,
                "روزهای دارای کارکرد: " + persianDigits(days.toString()) +
                    " | مجموع: " + persianDigits(hours.toString()) + " ساعت و " +
                    persianDigits(minutes.toString()) + " دقیقه",
                "گزارش ماه جاری",
                if (employeeName.startsWith("خانم")) R.drawable.avatar_female else R.drawable.avatar_male,
                true
            ))
        }
    }

    private fun showEmployeeLeaveDialog() {
        val uid = auth.currentUser?.uid ?: return
        val employeeName = attendancePrefs.getString("employeeName", "کارمند") ?: "کارمند"
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
        }
        val start = EditText(this).apply { hint = "تاریخ شروع (مثلاً ۱۴۰۵/۰۹/۲۰)" }
        val end = EditText(this).apply { hint = "تاریخ پایان" }
        val reason = EditText(this).apply {
            hint = "علت یا توضیحات درخواست"
            minLines = 2
            gravity = Gravity.TOP or Gravity.RIGHT
        }
        listOf(start, end, reason).forEach {
            styleInput(it)
            form.addView(it, LinearLayout.LayoutParams(-1, if (it === reason) dp(90) else dp(54)).apply {
                bottomMargin = dp(9)
            })
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("ثبت درخواست مرخصی")
            .setView(form)
            .setNegativeButton("انصراف", null)
            .setPositiveButton("ارسال درخواست", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (start.text.isBlank() || end.text.isBlank() || reason.text.isBlank()) {
                    Toast.makeText(this, "تاریخ شروع، پایان و علت را کامل کنید.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                val startDate = start.text.toString().trim()
                val endDate = end.text.toString().trim()
                val reasonText = reason.text.toString().trim()
                val requests = db.collection("leaveRequests")
                requests.whereEqualTo("employeeId", uid)
                    .whereEqualTo("startDate", startDate)
                    .whereEqualTo("endDate", endDate)
                    .whereEqualTo("reason", reasonText)
                    .get()
                    .addOnSuccessListener { existing ->
                        val activeDuplicate = existing.documents.any {
                            (it.getString("status") ?: "در انتظار بررسی") != "رد شد"
                        }
                        if (activeDuplicate) {
                            Toast.makeText(this, "این درخواست قبلاً ثبت شده و هنوز رد نشده است.", Toast.LENGTH_LONG).show()
                            return@addOnSuccessListener
                        }
                        val data = mapOf(
                            "employeeId" to uid,
                            "employeeName" to employeeName,
                            "startDate" to startDate,
                            "endDate" to endDate,
                            "reason" to reasonText,
                            "status" to "در انتظار بررسی",
                            "createdAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                        )
                        requests.add(data)
                            .addOnSuccessListener {
                                Toast.makeText(this, "درخواست مرخصی برای مدیر ارسال شد.", Toast.LENGTH_LONG).show()
                                dialog.dismiss()
                            }
                            .addOnFailureListener { e ->
                                Toast.makeText(this, "ثبت درخواست ناموفق بود: " + e.message, Toast.LENGTH_LONG).show()
                            }
                    }
                    .addOnFailureListener { e ->
                        Toast.makeText(this, "بررسی درخواست قبلی ناموفق بود: " + e.message, Toast.LENGTH_LONG).show()
                    }
            }
        }
        dialog.show()
    }

    private fun showEmployeeLeaveStatus(employeeName: String) {
        val uid = auth.currentUser?.uid ?: return
        stopManagerClock()
        root = makeRoot()
        root.setPadding(dp(14), dp(14), dp(14), dp(14))
        root.layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
            setPadding(0, 0, 0, dp(12))
        }
        content.addView(TextView(this).apply {
            text = "وضعیت درخواست‌های مرخصی"
            textSize = 21f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(navy)
            gravity = Gravity.RIGHT
            setPadding(dp(2), dp(8), dp(2), dp(14))
        })
        content.addView(TextView(this).apply {
            text = "در این صفحه می‌توانید نتیجه بررسی درخواست‌های خود را مشاهده کنید."
            textSize = 13f
            setTextColor(ink)
            gravity = Gravity.RIGHT
            setPadding(dp(2), 0, dp(2), dp(14))
        })

        val loading = makeMessage("در حال دریافت درخواست‌ها...")
        content.addView(loading, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        content.addView(Button(this).apply {
            text = "← بازگشت به صفحه کارمند"
            styleButton(this, false)
            setOnClickListener { showEmployeeDashboard(employeeName) }
        }, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(8) })

        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        db.collection("leaveRequests")
            .whereEqualTo("employeeId", uid)
            .get()
            .addOnSuccessListener { snapshot ->
                content.removeView(loading)
                val requests = snapshot.documents.sortedByDescending {
                    it.getTimestamp("createdAt")?.toDate()?.time ?: 0L
                }
                if (requests.isEmpty()) {
                    content.addView(makeMessage("هنوز درخواستی ثبت نکرده‌اید."), 2)
                    return@addOnSuccessListener
                }

                requests.forEachIndexed { index, doc ->
                    val status = doc.getString("status") ?: "در انتظار بررسی"
                    val statusLabel = when (status) {
                        "تأیید شد" -> "✓ تأیید شده"
                        "رد شد" -> "✕ رد شده"
                        else -> "◷ در انتظار بررسی"
                    }
                    val statusColor = when (status) {
                        "تأیید شد" -> Color.rgb(32, 139, 83)
                        "رد شد" -> Color.rgb(190, 55, 55)
                        else -> Color.rgb(190, 125, 25)
                    }
                    val card = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
                        background = rounded(Color.WHITE, silver)
                        setPadding(dp(14), dp(12), dp(14), dp(12))
                    }
                    val topRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }
                    topRow.addView(TextView(this).apply {
                        text = "درخواست " + persianDigits((index + 1).toString())
                        textSize = 15f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(navy)
                        gravity = Gravity.RIGHT
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    topRow.addView(TextView(this).apply {
                        text = statusLabel
                        textSize = 13f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(statusColor)
                        gravity = Gravity.LEFT
                    })
                    card.addView(topRow)
                    card.addView(TextView(this).apply {
                        text = "از " + (doc.getString("startDate") ?: "—") + " تا " + (doc.getString("endDate") ?: "—")
                        textSize = 13f
                        setTextColor(ink)
                        gravity = Gravity.RIGHT
                        setPadding(0, dp(10), 0, dp(8))
                    })
                    card.addView(TextView(this).apply {
                        text = "علت مرخصی"
                        textSize = 12f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(navy)
                        gravity = Gravity.RIGHT
                    })
                    card.addView(TextView(this).apply {
                        text = doc.getString("reason")?.takeIf { it.isNotBlank() } ?: "—"
                        textSize = 14f
                        setTextColor(ink)
                        gravity = Gravity.RIGHT
                        setPadding(0, dp(4), 0, dp(8))
                    })
                    card.addView(TextView(this).apply {
                        text = "نتیجه بررسی مدیر: " + statusLabel
                        textSize = 12f
                        setTextColor(statusColor)
                        gravity = Gravity.RIGHT
                    })
                    content.addView(card, 2 + index, LinearLayout.LayoutParams(-1, -2).apply {
                        bottomMargin = dp(10)
                    })
                }
            }
            .addOnFailureListener { error ->
                content.removeView(loading)
                content.addView(makeMessage("دریافت درخواست‌ها ناموفق بود. لطفاً دوباره تلاش کنید."), 2)
                Toast.makeText(this, "خطا در دریافت وضعیت مرخصی: " + error.message, Toast.LENGTH_LONG).show()
            }
    }

    private fun showEmployeeTasksDialog() {
        val uid = auth.currentUser?.uid ?: return
        db.collection("tasks").whereEqualTo("employeeId", uid).get()
            .addOnSuccessListener { snapshot ->
                val tasks = snapshot.documents.sortedByDescending {
                    it.getTimestamp("createdAt")?.toDate()?.time ?: 0L
                }
                if (tasks.isEmpty()) {
                    AlertDialog.Builder(this).setTitle("وظایف من")
                        .setMessage("فعلاً وظیفه‌ای برای شما ثبت نشده است.")
                        .setPositiveButton("باشه", null).show()
                    return@addOnSuccessListener
                }
                val labels = tasks.map { doc ->
                    (doc.getString("title") ?: "بدون عنوان") + "\nوضعیت: " +
                        (doc.getString("status") ?: "جدید")
                }.toTypedArray()
                AlertDialog.Builder(this).setTitle("وظایف من")
                    .setItems(labels) { _, which ->
                        val task = tasks[which]
                        val options = arrayOf("جدید", "در حال انجام", "انجام شد")
                        AlertDialog.Builder(this).setTitle(task.getString("title") ?: "وظیفه")
                            .setMessage(task.getString("description") ?: "")
                            .setItems(options) { _, selected ->
                                if (selected == 0) return@setItems
                                task.reference.update(
                                    mapOf(
                                        "status" to options[selected],
                                        "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                                    )
                                ).addOnSuccessListener {
                                    Toast.makeText(this, "وضعیت وظیفه به‌روزرسانی شد.", Toast.LENGTH_SHORT).show()
                                }.addOnFailureListener { e ->
                                    Toast.makeText(this, "خطا: " + e.message, Toast.LENGTH_LONG).show()
                                }
                            }.setNegativeButton("بستن", null).show()
                    }.setPositiveButton("بستن", null).show()
            }
            .addOnFailureListener { e ->
                Toast.makeText(this, "دریافت وظایف ناموفق بود: " + e.message, Toast.LENGTH_LONG).show()
            }
    }

    private fun showAssignTaskDialog() {
        db.collection("employees").whereEqualTo("active", true).get()
            .addOnSuccessListener { snapshot ->
                val people = snapshot.documents.filter { it.id != managerUid }
                if (people.isEmpty()) {
                    Toast.makeText(this, "کارمند فعالی برای انتخاب وجود ندارد.", Toast.LENGTH_LONG).show()
                    return@addOnSuccessListener
                }
                val names = people.map { it.getString("name") ?: "بدون نام" }.toTypedArray()
                val form = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(18), dp(8), dp(18), 0)
                }
                val jobTitle = EditText(this).apply {
                    hint = "سمت یا وظیفه شغلی؛ مثل امور اداری، مکانیک"
                    setSingleLine(true)
                }
                styleInput(jobTitle)
                form.addView(jobTitle, LinearLayout.LayoutParams(-1, dp(54)).apply {
                    bottomMargin = dp(8)
                })
                var selected = 0
                val chooser = Button(this).apply {
                    text = "انتخاب کارمند: " + names[0]
                    styleButton(this, false)
                    setOnClickListener {
                        AlertDialog.Builder(this@MainActivity).setTitle("انتخاب کارمند")
                            .setItems(names) { _, which ->
                                selected = which
                                text = "انتخاب کارمند: " + names[which]
                                jobTitle.setText(people[which].getString("jobTitle") ?: "")
                            }.show()
                    }
                }
                form.addView(chooser, 0, LinearLayout.LayoutParams(-1, dp(50)).apply {
                    bottomMargin = dp(8)
                })
                jobTitle.setText(people[0].getString("jobTitle") ?: "")
                val dialog = AlertDialog.Builder(this)
                    .setTitle("تعیین وظیفه کارمند")
                    .setMessage("سمت یا مسئولیت اصلی کارمند را وارد کنید.")
                    .setView(form)
                    .setNegativeButton("انصراف", null)
                    .setPositiveButton("ذخیره", null)
                    .create()
                dialog.setOnShowListener {
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                        val value = jobTitle.text.toString().trim()
                        if (value.isBlank()) {
                            jobTitle.error = "سمت یا وظیفه را وارد کنید."
                            return@setOnClickListener
                        }
                        val employee = people[selected]
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                        db.collection("employees").document(employee.id)
                            .update("jobTitle", value)
                            .addOnSuccessListener {
                                dialog.dismiss()
                                Toast.makeText(this, "سمت کارمند ذخیره شد.", Toast.LENGTH_SHORT).show()
                                loadManagerData()
                            }
                            .addOnFailureListener { error ->
                                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                                Toast.makeText(this, "ذخیره سمت ناموفق بود: " + error.message, Toast.LENGTH_LONG).show()
                            }
                    }
                }
                dialog.show()
            }.addOnFailureListener { error ->
                Toast.makeText(this, "دریافت فهرست کارکنان ناموفق بود: " + error.message, Toast.LENGTH_LONG).show()
            }
    }

    private fun showManagerLeaveRequestsScreen() {
        // Leave requests are intentionally kept off the manager dashboard.
        stopManagerClock()
        root = makeRoot()
        root.setPadding(dp(14), dp(14), dp(14), dp(12))
        root.addView(Button(this).apply {
            text = "← بازگشت به صفحه مدیر"
            styleButton(this, false)
            setOnClickListener { showManagerDashboard() }
        }, LinearLayout.LayoutParams(-1, dp(50)).apply { bottomMargin = dp(12) })
        root.addView(sectionHeading("درخواست‌های مرخصی کارکنان"))
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = "leaveScreenContent"
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        val leaveContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            tag = "leaveContainer"
        }
        content.addView(leaveContainer)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        loadManagerLeaveRequests()
    }

    private fun loadManagerLeaveRequests() {
        val container = findManagerContainer("leaveContainer")
        container?.removeAllViews()
        db.collection("leaveRequests").get()
            .addOnSuccessListener { snapshot ->
                // Remove exact historical duplicates, keeping the newest record in each group.
                val grouped = snapshot.documents
                    .sortedByDescending { it.getTimestamp("createdAt")?.toDate()?.time ?: 0L }
                    .groupBy { doc ->
                        listOf(
                            doc.getString("employeeId") ?: doc.getString("employeeName").orEmpty(),
                            doc.getString("startDate").orEmpty(),
                            doc.getString("endDate").orEmpty(),
                            doc.getString("reason").orEmpty()
                        ).joinToString("|")
                    }
                val docs = grouped.values.mapNotNull { group -> group.firstOrNull() }
                val duplicateDocs = grouped.values.flatMap { group -> group.drop(1) }
                duplicateDocs.chunked(450).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { duplicate -> batch.delete(duplicate.reference) }
                    batch.commit()
                }
                val pendingCount = docs.count {
                    (it.getString("status") ?: "در انتظار بررسی") == "در انتظار بررسی"
                }
                managerLeaveButton?.text = if (pendingCount > 0) {
                    "✉ درخواست‌های مرخصی  🔴 ${persianDigits(pendingCount.toString())}"
                } else {
                    "✉ درخواست‌های مرخصی"
                }
                if (container == null) return@addOnSuccessListener
                if (docs.isEmpty()) {
                    container.addView(makeMessage("درخواستی برای مرخصی ثبت نشده است."))
                    return@addOnSuccessListener
                }
                docs.forEach { doc ->
                    val name = doc.getString("employeeName") ?: "کارمند"
                    val status = doc.getString("status") ?: "در انتظار بررسی"
                    val card = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        background = rounded(Color.WHITE, silver)
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                    }
                    card.addView(TextView(this).apply {
                        text = name + "\nاز " + (doc.getString("startDate") ?: "") +
                            " تا " + (doc.getString("endDate") ?: "") +
                            "\nعلت: " + (doc.getString("reason") ?: "") + "\nوضعیت: " + status
                        textSize = 14f; setTextColor(ink); gravity = Gravity.RIGHT
                    })
                    if (status == "در انتظار بررسی") {
                        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                        listOf("تأیید" to "تأیید شد", "رد درخواست" to "رد شد").forEach { (label, value) ->
                            buttons.addView(Button(this).apply {
                                text = label; styleButton(this, value == "تأیید شد")
                                setOnClickListener {
                                    doc.reference.update(
                                        mapOf(
                                            "status" to value,
                                            "reviewedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp(),
                                            "reviewedBy" to managerUid
                                        )
                                    ).addOnSuccessListener { loadManagerLeaveRequests() }
                                        .addOnFailureListener { e ->
                                            Toast.makeText(this@MainActivity, "خطا: " + e.message, Toast.LENGTH_LONG).show()
                                        }
                                }
                            }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(4) })
                        }
                        card.addView(buttons)
                    }
                    container.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
                }
            }
            .addOnFailureListener { e ->
                container?.addView(makeMessage("دریافت درخواست‌ها ناموفق بود: " + e.message))
            }
    }

    private fun loadManagerTasks() {
        val container = findManagerContainer("tasksContainer") ?: return
        container.removeAllViews()
        db.collection("tasks").get()
            .addOnSuccessListener { snapshot ->
                val docs = snapshot.documents.sortedByDescending {
                    it.getTimestamp("createdAt")?.toDate()?.time ?: 0L
                }
                if (docs.isEmpty()) {
                    container.addView(makeMessage("هنوز وظیفه‌ای تعیین نشده است."))
                    return@addOnSuccessListener
                }
                docs.forEach { doc ->
                    val card = LinearLayout(this).apply {
                        orientation = LinearLayout.VERTICAL
                        background = rounded(Color.WHITE, silver)
                        setPadding(dp(8), dp(6), dp(8), dp(8))
                    }
                    card.addView(makePersonCard(
                        doc.getString("employeeName") ?: "کارمند",
                        doc.getString("title") ?: "بدون عنوان",
                        doc.getString("status") ?: "جدید",
                        R.drawable.avatar_male,
                        doc.getString("status") == "انجام شد"
                    ))
                    val actions = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
                    }
                    actions.addView(Button(this).apply {
                        text = "ویرایش وظیفه"
                        styleButton(this, true)
                        setOnClickListener { showEditTaskDialog(doc) }
                    }, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                        marginEnd = dp(5)
                    })
                    actions.addView(Button(this).apply {
                        text = "حذف وظیفه"
                        styleButton(this, false)
                        setOnClickListener {
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle("حذف وظیفه")
                                .setMessage("آیا از حذف این وظیفه برای «${doc.getString("employeeName") ?: "کارمند"}» مطمئن هستید؟ این عمل قابل بازگشت نیست.")
                                .setNegativeButton("انصراف", null)
                                .setPositiveButton("حذف") { _, _ ->
                                    doc.reference.delete()
                                        .addOnSuccessListener {
                                            Toast.makeText(this@MainActivity, "وظیفه حذف شد.", Toast.LENGTH_SHORT).show()
                                            loadManagerTasks()
                                        }
                                        .addOnFailureListener { error ->
                                            Toast.makeText(this@MainActivity, "حذف وظیفه ناموفق بود: ${error.message}", Toast.LENGTH_LONG).show()
                                        }
                                }
                                .show()
                        }
                    }, LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                        marginStart = dp(5)
                    })
                    card.addView(actions)
                    container.addView(card, LinearLayout.LayoutParams(-1, -2).apply {
                        bottomMargin = dp(10)
                    })
                }
            }
            .addOnFailureListener { e ->
                container.addView(makeMessage("دریافت وظایف ناموفق بود: " + e.message))
            }
    }

    private fun showEditTaskDialog(task: DocumentSnapshot) {
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), 0)
        }
        val title = EditText(this).apply {
            hint = "عنوان وظیفه"
            setText(task.getString("title") ?: "")
        }
        val description = EditText(this).apply {
            hint = "توضیحات وظیفه"
            minLines = 2
            gravity = Gravity.TOP or Gravity.RIGHT
            setText(task.getString("description") ?: "")
        }
        styleInput(title)
        styleInput(description)
        form.addView(title, LinearLayout.LayoutParams(-1, dp(54)).apply {
            bottomMargin = dp(8)
        })
        form.addView(description, LinearLayout.LayoutParams(-1, dp(90)))
        val dialog = AlertDialog.Builder(this)
            .setTitle("ویرایش وظیفه")
            .setView(form)
            .setNegativeButton("انصراف", null)
            .setPositiveButton("ذخیره تغییرات", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (title.text.isBlank()) {
                    Toast.makeText(this, "عنوان وظیفه را وارد کنید.", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                task.reference.update(
                    mapOf(
                        "title" to title.text.toString().trim(),
                        "description" to description.text.toString().trim(),
                        "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                    )
                ).addOnSuccessListener {
                    dialog.dismiss()
                    Toast.makeText(this, "تغییرات وظیفه ذخیره شد.", Toast.LENGTH_SHORT).show()
                    loadManagerTasks()
                }.addOnFailureListener { error ->
                    dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                    Toast.makeText(this, "ویرایش وظیفه ناموفق بود: ${error.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
        dialog.show()
    }

    private fun loadEmployeeEvents(
        employees: List<DocumentSnapshot>,
        index: Int,
        allEvents: MutableList<AttendanceItem>
    ) {
        // دریافت سوابق همه کارکنان به‌صورت هم‌زمان، نه زنجیره‌ای
        if (employees.isEmpty()) {
            renderManagerReports(allEvents)
            return
        }

        // فقط رویدادهای ماه جاری دریافت می‌شوند؛ از دانلود کل تاریخچه هر کارمند جلوگیری می‌کند.
        val zone = TimeZone.getTimeZone("Asia/Tehran")
        val calendar = java.util.Calendar.getInstance(zone)
        calendar.set(java.util.Calendar.DAY_OF_MONTH, 1)
        calendar.set(java.util.Calendar.HOUR_OF_DAY, 0)
        calendar.set(java.util.Calendar.MINUTE, 0)
        calendar.set(java.util.Calendar.SECOND, 0)
        calendar.set(java.util.Calendar.MILLISECOND, 0)
        val monthStart = calendar.timeInMillis
        calendar.add(java.util.Calendar.MONTH, 1)
        val monthEnd = calendar.timeInMillis

        val requests = employees.map { employee ->
            db.collection("attendance")
                .document(employee.id)
                .collection("events")
                .whereGreaterThanOrEqualTo("deviceTimestamp", monthStart)
                .whereLessThan("deviceTimestamp", monthEnd)
                .orderBy("deviceTimestamp", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(200)
                .get()
        }

        com.google.android.gms.tasks.Tasks.whenAllComplete(requests)
            .addOnSuccessListener { completedTasks ->
                completedTasks.forEachIndexed { employeeIndex, task ->
                    val employee = employees[employeeIndex]
                    val employeeName = employee.getString("name") ?: "بدون نام"

                    if (task.isSuccessful) {
                        val eventSnapshot = task.result as? com.google.firebase.firestore.QuerySnapshot
                        eventSnapshot?.documents?.forEach { eventDoc ->
                            val serverMillis = eventDoc.getTimestamp("timestamp")?.toDate()?.time
                            val deviceMillis = eventDoc.getLong("deviceTimestamp")
                            val sortTime = deviceMillis ?: serverMillis ?: 0L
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
                                    sortTime = sortTime,
                                    source = eventDoc.getString("source") ?: "AUTO_GEOFENCE",
                                    reason = eventDoc.getString("reason") ?: ""
                                )
                            )
                        }
                    } else {
                        allEvents.add(
                            AttendanceItem(
                                employeeName = employeeName,
                                eventType = "خطا در دریافت سوابق",
                                displayTime = "",
                                sortTime = 0L
                            )
                        )
                    }
                }
                renderManagerReports(allEvents)
            }
    }

    private fun showMonthlyWorkReportScreen() {
        stopManagerClock()
        root = makeRoot()
        root.layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        root.setPadding(dp(14), dp(14), dp(14), dp(14))
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        topRow.addView(managerActionButton("بازگشت") { showManagerDashboard() },
            LinearLayout.LayoutParams(dp(104), dp(48)).apply { marginEnd = dp(8) })
        topRow.addView(TextView(this).apply {
            text = "گزارش کارکرد ماهانه کارکنان"
            textSize = 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(navy)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(topRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        val status = TextView(this).apply {
            text = "در حال محاسبه ساعت‌های کاری..."
            textSize = 13f
            setTextColor(ink)
            gravity = Gravity.RIGHT
            setPadding(dp(4), dp(6), dp(4), dp(10))
        }
        root.addView(status)
        val scroll = ScrollView(this)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        scroll.addView(list)
        root.addView(managerActionButton("به‌روزرسانی گزارش") {
            loadMonthlyWorkReport(status, list)
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        loadMonthlyWorkReport(status, list)
    }

    private fun loadMonthlyWorkReport(status: TextView, container: LinearLayout) {
        if (auth.currentUser?.uid != managerUid) {
            showLoginScreen("دسترسی مدیر تأیید نشد. دوباره وارد شوید.")
            return
        }
        status.text = "در حال دریافت اطلاعات کارکنان و محاسبه کارکرد..."
        container.removeAllViews()
        val zone = TimeZone.getTimeZone("Asia/Tehran")
        val monthCal = java.util.Calendar.getInstance(zone)
        monthCal.set(java.util.Calendar.DAY_OF_MONTH, 1)
        monthCal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        monthCal.set(java.util.Calendar.MINUTE, 0)
        monthCal.set(java.util.Calendar.SECOND, 0)
        monthCal.set(java.util.Calendar.MILLISECOND, 0)
        val monthStart = monthCal.timeInMillis
        monthCal.add(java.util.Calendar.MONTH, 1)
        val monthEnd = monthCal.timeInMillis
        val monthLabel = SimpleDateFormat("MMMM yyyy", Locale("fa", "IR")).apply { timeZone = zone }.format(Date(monthStart))

        db.collection("employees").get().addOnSuccessListener { employeeSnapshot ->
            val employees = employeeSnapshot.documents.filter { it.id != managerUid }
            if (employees.isEmpty()) {
                container.addView(makeMessage("هنوز کارمندی ثبت نشده است."))
                status.text = "فهرست کارکنان خالی است."
                return@addOnSuccessListener
            }
            val requests = mutableListOf<com.google.android.gms.tasks.Task<com.google.firebase.firestore.QuerySnapshot>>()
            employees.forEach { employee ->
                requests.add(db.collection("attendance").document(employee.id).collection("events")
                    .whereGreaterThanOrEqualTo("deviceTimestamp", monthStart)
                    .whereLessThan("deviceTimestamp", monthEnd)
                    .orderBy("deviceTimestamp", com.google.firebase.firestore.Query.Direction.ASCENDING)
                    .limit(500).get())
                requests.add(db.collection("attendanceDayStatus").whereEqualTo("employeeId", employee.id).get())
            }
            com.google.android.gms.tasks.Tasks.whenAllComplete(requests).addOnSuccessListener { completed ->
                container.removeAllViews()
                container.addView(makeMessage("گزارش " + monthLabel + " • ساعت کاری ۰۸:۳۰ تا ۱۹:۰۰ • جمعه‌ها تعطیل • ساعت تهران"))
                val todayCal = java.util.Calendar.getInstance(zone)
                todayCal.set(java.util.Calendar.HOUR_OF_DAY, 0)
                todayCal.set(java.util.Calendar.MINUTE, 0)
                todayCal.set(java.util.Calendar.SECOND, 0)
                todayCal.set(java.util.Calendar.MILLISECOND, 0)
                val todayStart = todayCal.timeInMillis
                val now = System.currentTimeMillis()
                val keyFormat = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = zone }
                val labelFormat = SimpleDateFormat("EEEE، yyyy/MM/dd", Locale("fa", "IR")).apply { timeZone = zone }
                var allPresent = 0
                var allPotential = 0
                var allConfirmed = 0
                var allLeave = 0
                var allMission = 0

                employees.forEachIndexed { index, employee ->
                    val employeeName = employee.getString("name") ?: "بدون نام"
                    val eventTask = completed[index * 2]
                    val statusTask = completed[index * 2 + 1]
                    if (!eventTask.isSuccessful) {
                        container.addView(makePersonCard(employeeName, "دریافت سوابق تردد ناموفق بود.", "خطا", R.drawable.avatar_male, false))
                        return@forEachIndexed
                    }
                    val docs = (eventTask.result as? com.google.firebase.firestore.QuerySnapshot)?.documents.orEmpty()
                    val events = docs.mapNotNull { doc ->
                        val time = doc.getLong("deviceTimestamp") ?: doc.getTimestamp("timestamp")?.toDate()?.time ?: return@mapNotNull null
                        val type = doc.getString("eventType") ?: return@mapNotNull null
                        if (type == "ورود" || type == "خروج") Pair(type, time) else null
                    }.sortedBy { it.second }
                    val savedStatuses = if (statusTask.isSuccessful) {
                        (statusTask.result as? com.google.firebase.firestore.QuerySnapshot)?.documents.orEmpty()
                            .mapNotNull { doc ->
                                val key = doc.getString("dayKey")
                                val value = doc.getString("status")
                                if (key.isNullOrBlank() || value.isNullOrBlank()) null else key to value
                            }.toMap()
                    } else emptyMap()
                    val byDay = events.groupBy { keyFormat.format(Date(it.second)) }
                    val card = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        background = rounded(Color.WHITE, silver)
                        setPadding(dp(12), dp(10), dp(12), dp(10))
                    }
                    card.addView(makePersonCard(employeeName, "ریز کارکرد روزانه و تعیین وضعیت غیبت", "گزارش ماه جاری",
                        if (employeeName.startsWith("خانم")) R.drawable.avatar_female else R.drawable.avatar_male, true))
                    var totalMillis = 0L
                    var present = 0
                    var potential = 0
                    var confirmed = 0
                    var leave = 0
                    var mission = 0
                    val dayCal = java.util.Calendar.getInstance(zone).apply { timeInMillis = monthStart }
                    while (dayCal.timeInMillis <= todayStart && dayCal.timeInMillis < monthEnd) {
                        val dayStart = dayCal.timeInMillis
                        val dayKey = keyFormat.format(Date(dayStart))
                        if (dayCal.get(java.util.Calendar.DAY_OF_WEEK) == java.util.Calendar.FRIDAY) {
                            card.addView(TextView(this@MainActivity).apply {
                                text = labelFormat.format(Date(dayStart)) + "    تعطیل هفتگی"
                                textSize = 12f; setTextColor(Color.GRAY); gravity = Gravity.RIGHT
                                setPadding(dp(4), dp(7), dp(4), dp(7))
                            })
                        } else {
                            val dayEvents = byDay[dayKey].orEmpty()
                            var entry: Long? = null
                            var worked = 0L
                            dayEvents.forEach { event ->
                                if (event.first == "ورود") {
                                    if (entry == null) entry = event.second
                                } else {
                                    val startTime = entry
                                    if (startTime != null && event.second > startTime) {
                                        worked += event.second - startTime
                                        entry = null
                                    }
                                }
                            }
                            val hasEntry = dayEvents.any { it.first == "ورود" }
                            if (entry != null) {
                                val endOfWork = java.util.Calendar.getInstance(zone).apply {
                                    timeInMillis = dayStart
                                    set(java.util.Calendar.HOUR_OF_DAY, 19); set(java.util.Calendar.MINUTE, 0)
                                    set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
                                }.timeInMillis
                                val until = minOf(now, endOfWork)
                                if (until > entry!!) worked += until - entry!!
                            }
                            totalMillis += worked
                            val saved = savedStatuses[dayKey]
                            val isToday = dayStart == todayStart
                            val endOfWork = java.util.Calendar.getInstance(zone).apply {
                                timeInMillis = dayStart
                                set(java.util.Calendar.HOUR_OF_DAY, 19); set(java.util.Calendar.MINUTE, 0)
                                set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
                            }.timeInMillis
                            val label = saved ?: when {
                                hasEntry -> if (entry != null) "حضور (در حال کار)" else "حضور"
                                !isToday || now >= endOfWork -> "غیبت احتمالی"
                                else -> "در انتظار پایان ساعت کاری"
                            }
                            when (saved) {
                                "غیبت غیرموجه" -> { confirmed++; allConfirmed++ }
                                "غیبت موجه" -> { confirmed++; allConfirmed++ }
                                "مرخصی" -> { leave++; allLeave++ }
                                "مأموریت" -> { mission++; allMission++ }
                                null -> if (hasEntry) { present++; allPresent++ }
                                    else if (!isToday || now >= endOfWork) { potential++; allPotential++ }
                            }
                            val row = LinearLayout(this@MainActivity).apply {
                                orientation = LinearLayout.HORIZONTAL
                                gravity = Gravity.CENTER_VERTICAL
                                layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
                            }
                            val hours = worked / 3600000L
                            val minutes = (worked % 3600000L) / 60000L
                            row.addView(TextView(this@MainActivity).apply {
                                text = labelFormat.format(Date(dayStart)) + "\n" +
                                    persianDigits(hours.toString()) + " ساعت و " + persianDigits(minutes.toString()) +
                                    " دقیقه • " + label
                                textSize = 12f
                                setTextColor(when {
                                    label.contains("غیبت") -> Color.rgb(190, 48, 61)
                                    label == "مرخصی" -> Color.rgb(190, 125, 20)
                                    label == "مأموریت" -> Color.rgb(25, 105, 150)
                                    label.contains("حضور") -> Color.rgb(17, 139, 96)
                                    else -> ink
                                })
                                gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
                                setPadding(dp(4), dp(6), dp(4), dp(6))
                            }, LinearLayout.LayoutParams(0, -2, 1f))
                            row.addView(Button(this@MainActivity).apply {
                                text = if (saved == null) "تعیین وضعیت" else "ویرایش"
                                styleButton(this, saved == null); textSize = 10f
                                setPadding(dp(4), dp(2), dp(4), dp(2))
                                setOnClickListener {
                                    showAttendanceDayStatusDialog(employee.id, employeeName, dayKey, saved) {
                                        loadMonthlyWorkReport(status, container)
                                    }
                                }
                            }, LinearLayout.LayoutParams(dp(94), dp(42)).apply { marginStart = dp(5) })
                            card.addView(row)
                        }
                        dayCal.add(java.util.Calendar.DAY_OF_MONTH, 1)
                    }
                    val hours = totalMillis / 3600000L
                    val minutes = (totalMillis % 3600000L) / 60000L
                    card.addView(TextView(this@MainActivity).apply {
                        text = "حضور " + persianDigits(present.toString()) +
                            " روز | غیبت احتمالی " + persianDigits(potential.toString()) +
                            " | غیبت قطعی/موجه " + persianDigits(confirmed.toString()) +
                            " | مرخصی " + persianDigits(leave.toString()) +
                            " | مأموریت " + persianDigits(mission.toString()) +
                            "\nمجموع کارکرد: " + persianDigits(hours.toString()) + " ساعت و " +
                            persianDigits(minutes.toString()) + " دقیقه"
                        textSize = 13f; typeface = Typeface.DEFAULT_BOLD; setTextColor(navy)
                        gravity = Gravity.RIGHT; setPadding(dp(4), dp(12), dp(4), dp(8))
                    })
                    container.addView(card, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
                }
                status.text = "گزارش آماده شد • حضور " + persianDigits(allPresent.toString()) +
                    " روز • غیبت احتمالی " + persianDigits(allPotential.toString()) +
                    " • غیبت قطعی/موجه " + persianDigits(allConfirmed.toString()) +
                    " • مرخصی " + persianDigits(allLeave.toString()) +
                    " • مأموریت " + persianDigits(allMission.toString())
            }.addOnFailureListener { error ->
                status.text = "خطا در محاسبه گزارش: " + error.message
            }
        }.addOnFailureListener { error ->
            status.text = "دریافت فهرست کارکنان ناموفق بود: " + error.message
        }
    }

    private fun showAttendanceDayStatusDialog(
        employeeId: String,
        employeeName: String,
        dayKey: String,
        currentStatus: String?,
        onSaved: () -> Unit
    ) {
        if (auth.currentUser?.uid != managerUid) {
            Toast.makeText(this, "فقط مدیر می‌تواند وضعیت روزانه را تغییر دهد.", Toast.LENGTH_LONG).show()
            return
        }
        val options = arrayOf("غیبت غیرموجه", "غیبت موجه", "مرخصی", "مأموریت", "حذف تعیین وضعیت")
        AlertDialog.Builder(this)
            .setTitle("تعیین وضعیت روز • " + employeeName)
            .setMessage("تاریخ: " + persianDigits(dayKey) + "\nوضعیت فعلی: " + (currentStatus ?: "تعیین‌نشده"))
            .setItems(options) { _, which ->
                val ref = db.collection("attendanceDayStatus").document(employeeId + "_" + dayKey)
                if (which == 4) {
                    ref.delete().addOnSuccessListener {
                        Toast.makeText(this, "تعیین وضعیت حذف شد.", Toast.LENGTH_SHORT).show()
                        onSaved()
                    }.addOnFailureListener { error ->
                        Toast.makeText(this, "حذف وضعیت ناموفق بود: " + error.message, Toast.LENGTH_LONG).show()
                    }
                } else {
                    ref.set(mapOf(
                        "employeeId" to employeeId,
                        "employeeName" to employeeName,
                        "dayKey" to dayKey,
                        "status" to options[which],
                        "managerUid" to managerUid,
                        "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                    )).addOnSuccessListener {
                        Toast.makeText(this, "وضعیت روز ذخیره شد.", Toast.LENGTH_SHORT).show()
                        onSaved()
                    }.addOnFailureListener { error ->
                        Toast.makeText(this, "ذخیره وضعیت ناموفق بود: " + error.message, Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNegativeButton("انصراف", null)
            .show()
    }

    private fun showAttendanceHistoryScreen() {
        stopManagerClock()
        root = makeRoot()
        root.layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        root.setPadding(dp(14), dp(14), dp(14), dp(14))

        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        topRow.addView(managerActionButton("بازگشت") { showManagerDashboard() },
            LinearLayout.LayoutParams(dp(104), dp(48)).apply { marginEnd = dp(8) })
        topRow.addView(TextView(this).apply {
            text = "تاریخچه ورود و خروج‌ها"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(navy)
            gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(topRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })

        val searchInput = EditText(this).apply {
            hint = "جست‌وجو بر اساس نام کارمند، ورود یا خروج..."
            textSize = 14f
            maxLines = 1
            setSingleLine(true)
        }
        styleInput(searchInput)
        root.addView(searchInput, LinearLayout.LayoutParams(-1, dp(54)).apply { bottomMargin = dp(8) })

        val countText = TextView(this).apply {
            text = "در حال دریافت همه ترددها..."
            textSize = 13f
            setTextColor(ink)
            gravity = Gravity.RIGHT
            setPadding(dp(4), dp(4), dp(4), dp(8))
        }
        root.addView(countText)

        val scroll = ScrollView(this)
        val historyList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        val refreshButton = managerActionButton("به‌روزرسانی سوابق") { loadAttendanceHistoryPage(searchInput, countText, historyList) }
        root.addView(refreshButton, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })
        scroll.addView(historyList)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)

        searchInput.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                renderAttendanceHistoryRows(historyList, countText, attendanceHistoryCache, s?.toString().orEmpty())
            }
            override fun afterTextChanged(s: android.text.Editable?) {}
        })
        loadAttendanceHistoryPage(searchInput, countText, historyList)
    }

    private var attendanceHistoryCache: List<AttendanceItem> = emptyList()

    private fun loadAttendanceHistoryPage(searchInput: EditText, countText: TextView, historyList: LinearLayout) {
        countText.text = "در حال دریافت سوابق همه کارکنان..."
        historyList.removeAllViews()
        db.collection("employees").get()
            .addOnSuccessListener { employeeSnapshot ->
                val employees = employeeSnapshot.documents.filter { it.id != managerUid }
                if (employees.isEmpty()) {
                    attendanceHistoryCache = emptyList()
                    renderAttendanceHistoryRows(historyList, countText, attendanceHistoryCache, searchInput.text.toString())
                    return@addOnSuccessListener
                }
                val allEvents = java.util.Collections.synchronizedList(mutableListOf<AttendanceItem>())
                var remaining = employees.size
                employees.forEach { employee ->
                    val employeeName = employee.getString("name") ?: "بدون نام"
                    db.collection("attendance").document(employee.id).collection("events").get()
                        .addOnCompleteListener { task ->
                            if (task.isSuccessful) {
                                task.result?.documents?.forEach { eventDoc ->
                                    val millis = eventDoc.getLong("deviceTimestamp")
                                        ?: eventDoc.getTimestamp("timestamp")?.toDate()?.time ?: 0L
                                    val displayTime = eventDoc.getString("deviceTime")
                                        ?: if (millis > 0L) SimpleDateFormat("yyyy/MM/dd - HH:mm:ss", Locale.getDefault()).format(Date(millis))
                                        else "زمان نامشخص"
                                    allEvents.add(AttendanceItem(
                                        employeeName = employeeName,
                                        eventType = eventDoc.getString("eventType") ?: "نامشخص",
                                        displayTime = displayTime,
                                        sortTime = millis,
                                        source = eventDoc.getString("source") ?: "AUTO_GEOFENCE",
                                        reason = eventDoc.getString("reason") ?: ""
                                    ))
                                }
                            }
                            remaining--
                            if (remaining == 0) {
                                attendanceHistoryCache = allEvents.sortedByDescending { it.sortTime }
                                renderAttendanceHistoryRows(historyList, countText, attendanceHistoryCache, searchInput.text.toString())
                            }
                        }
                }
            }
            .addOnFailureListener { error ->
                countText.text = "دریافت سوابق ناموفق بود: ${error.message}"
            }
    }

    private fun renderAttendanceHistoryRows(
        container: LinearLayout,
        countText: TextView,
        events: List<AttendanceItem>,
        query: String
    ) {
        container.removeAllViews()
        val term = query.trim()
        val filtered = if (term.isBlank()) events else events.filter {
            it.employeeName.contains(term, ignoreCase = true) ||
                it.eventType.contains(term, ignoreCase = true) ||
                it.displayTime.contains(term, ignoreCase = true) ||
                (if (it.source == "MANUAL") "دستی" else "خودکار gps").contains(term, ignoreCase = true)
        }
        countText.text = "تعداد کل: ${persianDigits(events.size.toString())}  |  نمایش: ${persianDigits(filtered.size.toString())}"
        if (filtered.isEmpty()) {
            container.addView(makeMessage(if (events.isEmpty()) "هنوز ورود یا خروجی ثبت نشده است." else "موردی با این عبارت پیدا نشد."))
            return
        }
        filtered.forEach { event ->
            val sourceLabel = if (event.source == "MANUAL") "ثبت دستی" else "ثبت خودکار GPS"
            val subtitle = event.displayTime + " • " + sourceLabel +
                (if (event.reason.isNotBlank()) " • علت: ${event.reason}" else "")
            container.addView(makePersonCard(
                event.employeeName,
                subtitle,
                event.eventType,
                if (event.employeeName.startsWith("خانم")) R.drawable.avatar_female else R.drawable.avatar_male,
                event.eventType == "ورود"
            ))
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
        // نمایش آخرین ۱۰ رویداد برای سبک ماندن پنل؛ محاسبه ماهانه از داده‌های ماه جاری انجام می‌شود.
        events.take(10).forEach { event ->
            val typeLabel = when (event.eventType) {
                "ورود" -> "ورود"
                "خروج" -> "خروج"
                else -> event.eventType
            }
            val isFemale = event.employeeName.startsWith("خانم")
            reportsContainer.addView(makePersonCard(
                event.employeeName,
                event.displayTime + " • " +
                    (if (event.source == "MANUAL") "ثبت دستی" else "ثبت خودکار GPS") +
                    (if (event.reason.isNotBlank()) " • علت: ${event.reason}" else ""),
                typeLabel,
                if (isFemale) R.drawable.avatar_female else R.drawable.avatar_male,
                typeLabel == "ورود"
            ))
        }
        statusText.text = "گزارش دریافت شد: ${events.size} رویداد."
    }

    private fun makeStatCard(label: String, value: String, color: Int, tagName: String): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            tag = tagName
            setPadding(dp(6), dp(10), dp(6), dp(10))
            background = rounded(color)
            addView(TextView(this@MainActivity).apply {
                text = label
                textSize = 12f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
            })
            addView(TextView(this@MainActivity).apply {
                text = value
                textSize = 25f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                tag = "${tagName}Value"
            })
        }
    }

    private fun updateStat(tagName: String, value: String) {
        val stats = findViewById<android.view.View>(android.R.id.content)
        fun search(view: android.view.View): TextView? {
            if (view is TextView && view.tag == "${tagName}Value") return view
            if (view is ViewGroup) {
                for (i in 0 until view.childCount) {
                    search(view.getChildAt(i))?.let { return it }
                }
            }
            return null
        }
        search(stats)?.text = value
    }

    private var pendingEmployeePhotoId: String? = null

    private fun chooseEmployeePhoto(employeeId: String) {
        pendingEmployeePhotoId = employeeId
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "image/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        try {
            startActivityForResult(Intent.createChooser(intent, "انتخاب عکس کارمند"), 202)
        } catch (_: Exception) {
            pendingEmployeePhotoId = null
            Toast.makeText(this, "امکان باز کردن گالری وجود ندارد.", Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Android, retained for compatibility with the current Activity")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 202) return
        val employeeId = pendingEmployeePhotoId
        pendingEmployeePhotoId = null
        if (resultCode != Activity.RESULT_OK || employeeId == null) return
        val uri = data?.data ?: return
        saveEmployeePhoto(employeeId, uri)
    }

    private fun saveEmployeePhoto(employeeId: String, uri: Uri) {
        try {
            val input = contentResolver.openInputStream(uri)
                ?: throw IllegalStateException("فایل عکس قابل خواندن نیست.")
            val original = input.use { BitmapFactory.decodeStream(it) }
                ?: throw IllegalArgumentException("فایل انتخاب‌شده تصویر معتبر نیست.")
            val maxSide = 420
            val scale = minOf(1f, maxSide.toFloat() / maxOf(original.width, original.height))
            val width = (original.width * scale).toInt().coerceAtLeast(1)
            val height = (original.height * scale).toInt().coerceAtLeast(1)
            val resized = if (width != original.width || height != original.height)
                Bitmap.createScaledBitmap(original, width, height, true) else original
            val output = ByteArrayOutputStream()
            resized.compress(Bitmap.CompressFormat.JPEG, 78, output)
            if (resized !== original) resized.recycle()
            if (original !== resized) original.recycle()
            val encoded = Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            if (encoded.length > 850_000) {
                Toast.makeText(this, "حجم عکس پس از فشرده‌سازی زیاد است؛ عکس دیگری انتخاب کنید.", Toast.LENGTH_LONG).show()
                return
            }
            db.collection("employees").document(employeeId)
                .update("photoBase64", encoded)
                .addOnSuccessListener {
                    Toast.makeText(this, "عکس کارمند ذخیره شد.", Toast.LENGTH_SHORT).show()
                    loadManagerData()
                }
                .addOnFailureListener { error ->
                    Toast.makeText(this, "ذخیره عکس ناموفق بود: " + (error.message ?: ""), Toast.LENGTH_LONG).show()
                }
        } catch (error: Exception) {
            Toast.makeText(this, "خواندن یا آماده‌سازی عکس ناموفق بود: " + (error.message ?: ""), Toast.LENGTH_LONG).show()
        }
    }

    private fun makePersonCard(
        name: String,
        subtitle: String,
        status: String,
        avatarRes: Int,
        positive: Boolean,
        photoBase64: String? = null,
        onAvatarClick: (() -> Unit)? = null
    ): LinearLayout {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = rounded(Color.WHITE, silver)
            layoutDirection = android.view.View.LAYOUT_DIRECTION_LTR
        }
        val avatar = ImageView(this).apply {
            setImageResource(avatarRes)
            scaleType = ImageView.ScaleType.CENTER_CROP
            photoBase64?.takeIf { it.isNotBlank() }?.let { encoded ->
                try {
                    val bytes = Base64.decode(encoded, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { setImageBitmap(it) }
                } catch (_: Exception) {
                    setImageResource(avatarRes)
                }
            }
            if (onAvatarClick != null) {
                isClickable = true
                isFocusable = true
                setOnClickListener { onAvatarClick() }
            }
        }
        card.addView(avatar, LinearLayout.LayoutParams(dp(54), dp(54)).apply {
            marginEnd = dp(12)
        })
        val details = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            layoutDirection = android.view.View.LAYOUT_DIRECTION_RTL
        }
        details.addView(TextView(this).apply {
            text = name
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(navy)
            gravity = Gravity.RIGHT
        })
        details.addView(TextView(this).apply {
            text = subtitle
            textSize = 12f
            setTextColor(Color.rgb(112, 126, 145))
            gravity = Gravity.RIGHT
            setPadding(0, dp(4), 0, dp(4))
        })
        details.addView(TextView(this).apply {
            text = status
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (positive) Color.rgb(17, 139, 96) else Color.rgb(190, 62, 72))
            gravity = Gravity.RIGHT
        })
        card.addView(details, LinearLayout.LayoutParams(0, -2, 1f))
        return card.apply {
            val params = LinearLayout.LayoutParams(-1, -2)
            params.bottomMargin = dp(10)
            layoutParams = params
        }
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

    private fun showManualAttendanceDialog(eventType: String) {
        val userId = attendancePrefs.getString("userId", null)
        if (userId.isNullOrBlank()) {
            Toast.makeText(this, "ابتدا وارد حساب کارمندی شوید.", Toast.LENGTH_LONG).show()
            return
        }
        val targetState = if (eventType == "ورود") "inside" else "outside"
        if (attendancePrefs.getString("workplaceState", null) == targetState) {
            Toast.makeText(this, "وضعیت فعلی شما قبلاً ثبت شده است.", Toast.LENGTH_LONG).show()
            return
        }
        if (ActivityCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "برای ثبت دستی، مجوز مکان‌یابی دقیق را فعال کنید.", Toast.LENGTH_LONG).show()
            return
        }
        val reasonInput = EditText(this).apply { hint = "علت ثبت دستی (اجباری)"; minLines = 2; gravity = Gravity.TOP or Gravity.RIGHT }
        styleInput(reasonInput)
        val dialog = AlertDialog.Builder(this)
            .setTitle("ثبت دستی " + eventType)
            .setMessage("ثبت دستی فقط پس از تأیید حضور GPS در محدوده محل کار امکان‌پذیر است.")
            .setView(reasonInput).setNegativeButton("انصراف", null)
            .setPositiveButton("بررسی موقعیت و ثبت", null).create()
        dialog.setOnShowListener {
            val submitButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            submitButton.setOnClickListener {
                val reason = reasonInput.text.toString().trim()
                if (reason.isBlank()) { reasonInput.error = "علت ثبت دستی را وارد کنید."; return@setOnClickListener }
                submitButton.isEnabled = false
                submitButton.text = "در حال بررسی GPS..."
                val tokenSource = CancellationTokenSource()
                LocationServices.getFusedLocationProviderClient(this)
                    .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, tokenSource.token)
                    .addOnSuccessListener { location ->
                        if (location == null) {
                            submitButton.isEnabled = true; submitButton.text = "بررسی موقعیت و ثبت"
                            Toast.makeText(this, "موقعیت GPS دریافت نشد. GPS را روشن کنید و دوباره تلاش کنید.", Toast.LENGTH_LONG).show()
                            return@addOnSuccessListener
                        }
                        val accuracy = location.accuracy
                        val distance = FloatArray(1)
                        android.location.Location.distanceBetween(location.latitude, location.longitude, effectiveLatitude, effectiveLongitude, distance)
                        if (!accuracy.isFinite() || accuracy > 50f || distance[0] + accuracy > radius) {
                            submitButton.isEnabled = true; submitButton.text = "بررسی موقعیت و ثبت"
                            Toast.makeText(this, "در محل کار قرار بگیرید و سپس ثبت " + eventType + " را بزنید. خارج از محدوده امکان ثبت وجود ندارد.", Toast.LENGTH_LONG).show()
                            return@addOnSuccessListener
                        }
                        saveManualAttendance(userId, eventType, targetState, reason, dialog)
                    }
                    .addOnFailureListener { error ->
                        submitButton.isEnabled = true; submitButton.text = "بررسی موقعیت و ثبت"
                        Toast.makeText(this, "بررسی GPS ناموفق بود؛ ثبت انجام نشد. " + (error.message ?: ""), Toast.LENGTH_LONG).show()
                    }
            }
        }
        dialog.show()
    }

    private fun saveManualAttendance(userId: String, eventType: String, targetState: String, reason: String, dialog: AlertDialog) {
        if (attendancePrefs.getString("workplaceState", null) == targetState) {
            Toast.makeText(this, "این وضعیت قبلاً ثبت شده است.", Toast.LENGTH_LONG).show(); dialog.dismiss(); return
        }
        val now = System.currentTimeMillis()
        val employeeName = attendancePrefs.getString("employeeName", "کارمند") ?: "کارمند"
        val eventId = java.util.UUID.randomUUID().toString()
        val deviceTime = SimpleDateFormat("yyyy/MM/dd - HH:mm:ss", Locale("fa", "IR")).format(Date(now))
        val record = hashMapOf(
            "eventId" to eventId, "userId" to userId, "employeeName" to employeeName,
            "eventType" to eventType, "source" to "MANUAL", "reason" to reason,
            "deviceTime" to deviceTime, "deviceTimestamp" to now,
            "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp()
        )
        val localEvents = eventType + " | " + deviceTime + " | " + employeeName + " | ثبت دستی\n" + (attendancePrefs.getString("events", "") ?: "")
        val saved = attendancePrefs.edit().putString("workplaceState", targetState)
            .putString("lastTransitionType", eventType).putLong("lastTransitionAt", now)
            .putString("events", localEvents.take(4000)).commit()
        if (!saved) { Toast.makeText(this, "ذخیره محلی انجام نشد؛ دوباره تلاش کنید.", Toast.LENGTH_LONG).show(); return }
        db.collection("attendance").document(userId).collection("events").document(eventId).set(record)
            .addOnSuccessListener {
                val successMessage = if (eventType == "ورود") "ورود شما با موفقیت ثبت شد." else "خروج شما با موفقیت ثبت شد."
                Toast.makeText(this, successMessage, Toast.LENGTH_LONG).show(); refreshHistory()
            }
            .addOnFailureListener { error ->
                Toast.makeText(this, "رویداد در صف همگام‌سازی قرار گرفت: " + error.message, Toast.LENGTH_LONG).show(); refreshHistory()
            }
        dialog.dismiss()
    }
    private fun logout() {
        stopManagerClock()
        GeofenceRegistration.remove(this)
        attendancePrefs.edit()
            .remove("userId")
            .remove("employeeName")
            .remove("lastTransitionType")
            .remove("lastTransitionAt")
            .remove("workplaceState")
            .apply()
        auth.signOut()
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
        if (requestCode == 101 && pendingTestLocationPermission) {
            pendingTestLocationPermission = false
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                captureTemporaryTestLocation()
            } else {
                Toast.makeText(this, "برای ثبت موقعیت آزمایشی، مجوز مکان‌یابی دقیق لازم است.", Toast.LENGTH_LONG).show()
            }
            return
        }
        if (requestCode == this.requestCode &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            checkPermissionsAndActivate()
        } else if (requestCode == this.requestCode) {
            statusText.text = "مجوز مکان‌یابی داده نشد."
        }
    }

    private fun activateGeofence() {
        GeofenceRegistration.register(this, effectiveLatitude, effectiveLongitude, radius)
            .addOnSuccessListener {
                statusText.text = "محدوده محل کار فعال شد؛ ثبت ورود و خروج خودکار آماده است."
                Toast.makeText(this, "محدوده حضور و غیاب فعال شد", Toast.LENGTH_LONG).show()
            }
            .addOnFailureListener { error ->
                statusText.text = "فعال‌سازی ناموفق بود: ${error.message}"
            }
    }

    private fun refreshHistory() {
        if (!::historyText.isInitialized) return
        val userId = attendancePrefs.getString("userId", null)
        if (userId.isNullOrBlank()) {
            historyText.text = "برای مشاهده سوابق وارد حساب کاربری شوید."
            return
        }
        historyText.text = "در حال دریافت سوابق..."
        db.collection("attendance").document(userId).collection("events")
            .orderBy("deviceTimestamp", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(40)
            .get()
            .addOnSuccessListener { snapshot ->
                if (!::historyText.isInitialized) return@addOnSuccessListener
                val zone = TimeZone.getTimeZone("Asia/Tehran")
                val today = SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = zone }.format(Date())
                var firstEntry = ""
                var lastExit = ""
                val lines = mutableListOf<String>()
                snapshot.documents.forEach { doc ->
                    val type = doc.getString("eventType") ?: "رویداد"
                    val millis = doc.getLong("deviceTimestamp") ?: doc.getTimestamp("timestamp")?.toDate()?.time ?: 0L
                    val date = if (millis > 0L) Date(millis) else null
                    val dayKey = if (date != null) SimpleDateFormat("yyyyMMdd", Locale.US).apply { timeZone = zone }.format(date) else ""
                    val display = if (date != null) SimpleDateFormat("yyyy/MM/dd - HH:mm", Locale("fa", "IR")).apply { timeZone = zone }.format(date) else (doc.getString("deviceTime") ?: "زمان نامشخص")
                    val clock = if (date != null) SimpleDateFormat("HH:mm", Locale("fa", "IR")).apply { timeZone = zone }.format(date) else "--:--"
                    if (dayKey == today) {
                        if (type == "ورود" && firstEntry.isBlank()) firstEntry = clock
                        if (type == "خروج" && lastExit.isBlank()) lastExit = clock
                    }
                    if (lines.size < 12) lines.add("• $type  |  $display")
                }
                todayEntryText.text = if (firstEntry.isBlank()) "--:--" else firstEntry
                todayExitText.text = if (lastExit.isBlank()) "--:--" else lastExit
                historyText.text = if (lines.isEmpty()) "هنوز ورود یا خروجی در سوابق ابری ثبت نشده است." else lines.joinToString("\n")
            }
            .addOnFailureListener {
                if (!::historyText.isInitialized) return@addOnFailureListener
                val local = attendancePrefs.getString("events", "") ?: ""
                historyText.text = if (local.isBlank()) "دریافت سوابق ابری ممکن نشد. اتصال اینترنت را بررسی کنید." else "سوابق ذخیره‌شده روی این گوشی:\n$local"
            }
    }
}