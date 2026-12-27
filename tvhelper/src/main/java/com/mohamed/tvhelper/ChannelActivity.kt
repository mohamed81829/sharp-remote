package com.mohamed.tvhelper

import android.app.Activity
import android.content.Intent
import android.media.tv.TvContract
import android.media.tv.TvView
import android.os.Bundle
import android.widget.FrameLayout

/**
 * Full-screen TvView for one channel. The TvView callback is the only
 * confirmation we trust: onVideoAvailable -> status=confirmed in
 * ResultStore; onVideoUnavailable -> status=failed with the reason.
 * Until either fires the result stays status=unknown.
 */
class ChannelActivity : Activity() {

    private var tvView: TvView? = null
    private var channelName: String = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val inputId = intent?.getStringExtra(EXTRA_INPUT_ID).orEmpty()
        val channelId = intent?.getLongExtra(EXTRA_CHANNEL_ID, -1L) ?: -1L
        channelName = intent?.getStringExtra(EXTRA_CHANNEL_NAME).orEmpty()
        if (inputId.isBlank() || channelId < 0) {
            ResultStore.record(false, "channel:$channelName", "status=failed missing input/channel id")
            finish()
            return
        }
        val view = TvView(this)
        tvView = view
        setContentView(
            FrameLayout(this).apply {
                addView(
                    view,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
            }
        )
        view.setCallback(object : TvView.TvInputCallback() {
            override fun onVideoAvailable(inputId: String) {
                ResultStore.record(
                    true, "channel:$channelName",
                    "status=confirmed video available for $channelName"
                )
            }

            override fun onVideoUnavailable(inputId: String, reason: Int) {
                ResultStore.record(
                    false, "channel:$channelName",
                    "status=failed video unavailable for $channelName (reason=$reason)"
                )
                showFailure("القناة $channelName مش متاحة دلوقتي (سبب $reason)")
            }

            override fun onConnectionFailed(inputId: String) {
                ResultStore.record(
                    false, "channel:$channelName",
                    "status=failed tuner connection failed for $channelName"
                )
                showFailure("الاتصال بالتيونر فشل أثناء فتح $channelName")
            }

            override fun onDisconnected(inputId: String) {
                ResultStore.record(
                    false, "channel:$channelName",
                    "status=unknown tuner disconnected for $channelName"
                )
            }
        })
        tune(inputId, channelId)
    }

    // singleTask: a second channel command reuses this screen and
    // retunes the same TvView instead of stacking activities/tuners.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        channelName = intent.getStringExtra(EXTRA_CHANNEL_NAME).orEmpty()
        val inputId = intent.getStringExtra(EXTRA_INPUT_ID).orEmpty()
        val channelId = intent.getLongExtra(EXTRA_CHANNEL_ID, -1L)
        if (inputId.isBlank() || channelId < 0) {
            ResultStore.record(false, "channel:$channelName", "status=failed missing input/channel id")
            return
        }
        tune(inputId, channelId)
    }

    private fun showFailure(message: String) {
        startActivity(
            Intent(this, ResultActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(ResultActivity.EXTRA_TITLE, "متمش فتح القناة")
                .putExtra(ResultActivity.EXTRA_MESSAGE, message)
        )
        finish()
    }

    private fun tune(inputId: String, channelId: Long) {
        try {
            tvView?.tune(inputId, TvContract.buildChannelUri(channelId))
        } catch (e: Exception) {
            ResultStore.record(
                false, "channel:$channelName",
                "status=failed tune threw: ${e.message}"
            )
            finish()
        }
    }

    override fun onDestroy() {
        try {
            tvView?.reset()
        } catch (_: Exception) {
        }
        tvView = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_INPUT_ID = "inputId"
        const val EXTRA_CHANNEL_ID = "channelId"
        const val EXTRA_CHANNEL_NAME = "channelName"
    }
}
