package com.mohamed.tvhelper

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/** Readable result screen that closes itself so it never blocks later commands. */
class ResultActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val title = intent?.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "مساعد الشاشة" }
        val message = intent?.getStringExtra(EXTRA_MESSAGE).orEmpty()
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(72, 72, 72, 72)
            setBackgroundColor(Color.rgb(18, 24, 38))
            addView(TextView(context).apply {
                text = title
                textSize = 34f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
            })
            addView(TextView(context).apply {
                text = message
                textSize = 26f
                setTextColor(Color.rgb(220, 230, 245))
                gravity = Gravity.CENTER
                setPadding(0, 36, 0, 36)
            })
            addView(TextView(context).apply {
                text = "هتقفل لوحدها"
                textSize = 20f
                setTextColor(Color.rgb(160, 180, 205))
                gravity = Gravity.CENTER
            })
        })
        Handler(Looper.getMainLooper()).postDelayed({ finish() }, 3000)
    }

    companion object {
        const val EXTRA_TITLE = "title"
        const val EXTRA_MESSAGE = "message"
    }
}
