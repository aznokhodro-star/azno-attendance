package ir.aznokhodro.attendance

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }
        layout.addView(TextView(this).apply {
            text = "از نو خودرو\nسامانه حضور و غیاب\n\nنسخه اولیه پروژه؛ امکانات GPS، همگام‌سازی ابری و پنل مدیریت هنوز باید پیاده‌سازی و آزمایش شوند."
            textSize = 20f
            gravity = Gravity.CENTER
        })
        setContentView(layout)
    }
}
