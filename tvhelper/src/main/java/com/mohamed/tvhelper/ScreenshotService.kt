package com.mohamed.tvhelper

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.os.Build
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Screenshot capture for Muse, via AccessibilityService.takeScreenshot
 * (Android 11 / API 30+). Mohamed enables this service once in the TV's
 * Accessibility settings; after that the helper's token-protected
 * GET /screenshot returns a JPEG of whatever is on screen, so Mohamed
 * does not have to photograph the TV with his phone.
 *
 * Honest limits:
 * - The service does nothing until Mohamed turns it on himself; Android
 *   does not let an app enable its own accessibility service.
 * - FLAG_SECURE windows (some banking/DRM/payment screens) come back
 *   black or fail; that is Android protecting them, not a bug here.
 * - Live TV / HDMI input is a hardware overlay on many TVs and may also
 *   come back black. App screens and settings are what this is for.
 * - takeScreenshot is rate-limited by Android (about 1 per second).
 */
class ScreenshotService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    // We only take screenshots; we never read or react to screen content.
    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    companion object {
        @Volatile
        var instance: ScreenshotService? = null
            private set

        val isReady: Boolean get() = instance != null

        /**
         * Global BACK for voice commands, through the same accessibility
         * service Mohamed already enabled for screenshots. Still never
         * reads screen content; returns false until the service is on.
         */
        fun performGlobalBack(): Boolean =
            instance?.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK) == true

        sealed interface Result {
            data class Ok(val jpeg: ByteArray) : Result
            data class Failed(val error: String, val detail: String) : Result
        }

        private val executor = Executors.newSingleThreadExecutor()

        /**
         * Blocking capture for the HTTP handler thread. Waits at most
         * [timeoutMs] for Android's async callback.
         */
        fun capture(timeoutMs: Long = 6_000): Result {
            val service = instance ?: return Result.Failed(
                "accessibility_not_enabled",
                "خدمة تصوير الشاشة مش مفعّلة. فعّل «مساعد الشاشة» من إعدادات إمكانية الوصول على التلفزيون مرة واحدة."
            )
            if (Build.VERSION.SDK_INT < 30) return Result.Failed(
                "unsupported_android",
                "تصوير الشاشة محتاج أندرويد 11 أو أحدث."
            )
            val latch = CountDownLatch(1)
            var outcome: Result = Result.Failed("timeout", "الشاشة ما ردتش بصورة في الوقت المحدد.")
            try {
                service.takeScreenshot(
                    Display.DEFAULT_DISPLAY,
                    executor,
                    object : TakeScreenshotCallback {
                        override fun onSuccess(result: ScreenshotResult) {
                            outcome = try {
                                val hardware = Bitmap.wrapHardwareBuffer(
                                    result.hardwareBuffer, result.colorSpace
                                )
                                // Hardware bitmaps cannot be compressed
                                // directly; copy to a software bitmap first.
                                val software = hardware?.copy(Bitmap.Config.ARGB_8888, false)
                                result.hardwareBuffer.close()
                                if (software == null) {
                                    Result.Failed("capture_failed", "الصورة رجعت فاضية.")
                                } else {
                                    Result.Ok(encodeJpeg(software))
                                }
                            } catch (e: Exception) {
                                Result.Failed("capture_failed", e.message ?: "خطأ غير معروف")
                            }
                            latch.countDown()
                        }

                        override fun onFailure(errorCode: Int) {
                            outcome = Result.Failed(
                                "capture_failed",
                                when (errorCode) {
                                    ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT ->
                                        "طلبات تصوير كتير ورا بعض. استنى ثانية وحاول تاني."
                                    ERROR_TAKE_SCREENSHOT_INVALID_DISPLAY ->
                                        "الشاشة المطلوبة مش موجودة."
                                    ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS ->
                                        "الخدمة مش مفعّلة أو صلاحية التصوير مش متاحة."
                                    else ->
                                        "أندرويد رفض التصوير (كود $errorCode). " +
                                            "ممكن الشاشة الحالية محمية (FLAG_SECURE)."
                                }
                            )
                            latch.countDown()
                        }
                    }
                )
            } catch (e: Exception) {
                return Result.Failed("capture_failed", e.message ?: "خطأ غير معروف")
            }
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
            return outcome
        }

        /** Downscale to at most 1280px wide: readable text, small file. */
        private fun encodeJpeg(bitmap: Bitmap): ByteArray {
            val maxWidth = 1280
            val scaled = if (bitmap.width > maxWidth) {
                val height = (bitmap.height.toLong() * maxWidth / bitmap.width).toInt()
                Bitmap.createScaledBitmap(bitmap, maxWidth, height, true)
            } else bitmap
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
            return out.toByteArray()
        }
    }
}
