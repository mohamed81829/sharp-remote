package com.mohamed.tvhelper

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Status screen shown when the helper is opened from the TV apps row:
 * confirms it is installed and lists every app label it can see, which
 * is exactly what label matching works from.
 */
class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HelperService.start(this)
        val apps = AppLauncher.installedApps(this).sortedBy { it.label.lowercase() }
        val text = buildString {
            appendLine("مساعد الشاشة شغّال ✅")
            appendLine("بيستقبل أوامر من الريموت: فتح أي تطبيق بالاسم، وفتح أقسام الإعدادات،")
            appendLine("وفتح متجر Play والمتصفح وتنزيل البرامج (التثبيت بتأكيدك).")
            appendLine("وفيه أوامر صوتية بالعربي من الزرار اللي تحت: هوم، علي الصوت، افتح المتصفح، قناة بالاسم.")
            appendLine()
            appendLine("عنوان التحكم على الشبكة: http://${HelperService.localIp()}:${HelperService.PORT}")
            appendLine("توكن الربط: ${HelperToken.get(this@MainActivity)}")
            appendLine("(ابعت التوكن ده لـ Muse مرة واحدة عشان يعرف نتيجة كل أمر)")
            appendLine()
            if (ScreenshotService.isReady) {
                appendLine("تصوير الشاشة: مفعّل ✅ Muse يقدر يطلب صورة من الشاشة.")
            } else {
                appendLine("تصوير الشاشة: مش مفعّل لسه.")
                appendLine("فعّله مرة واحدة: الإعدادات ← إمكانية الوصول ← «مساعد الشاشة — تصوير الشاشة» ← تشغيل.")
                appendLine("بعدها Muse يقدر يشوف الشاشة من غير ما تصوّرها بموبايلك.")
            }
            appendLine()
            appendLine("التطبيقات اللي شايفها على الشاشة (${apps.size}):")
            for (app in apps) appendLine("• ${app.label}")
        }
        val view = TextView(this).apply {
            this.text = text
            textSize = 20f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.rgb(18, 18, 24))
            gravity = Gravity.START
            setPadding(64, 48, 64, 48)
        }
        val voiceButton = Button(this).apply {
            text = "الأوامر الصوتية"
            textSize = 24f
            isFocusable = true
            setOnClickListener {
                startActivity(Intent(this@MainActivity, VoiceActivity::class.java))
            }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(18, 18, 24))
            addView(
                ScrollView(this@MainActivity).apply { addView(view) },
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
                )
            )
            addView(
                voiceButton,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                    topMargin = 16
                    bottomMargin = 32
                }
            )
        }
        setContentView(root)
        voiceButton.requestFocus()
    }
}
