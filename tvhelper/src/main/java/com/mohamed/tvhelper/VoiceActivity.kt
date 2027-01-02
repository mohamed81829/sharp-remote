package com.mohamed.tvhelper

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * Arabic voice-command screen for the TV helper.
 *
 * Listens with SpeechRecognizer (ar-EG; needs a mic — remote mic or USB —
 * and a recognition service on the TV), parses the short Egyptian command
 * with VoiceCommandParser, executes it through HelperCore / ChannelStore,
 * and shows a short Arabic text reply. On success it closes itself after
 * a moment so it never blocks the TV; on failure it stays open with the
 * reason and the listen button focused for another try.
 *
 * No invoices, no reminders — TV control only.
 */
class VoiceActivity : Activity() {

    private lateinit var statusView: TextView
    private lateinit var heardView: TextView
    private lateinit var replyView: TextView
    private lateinit var listenButton: Button
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private val handler = Handler(Looper.getMainLooper())
    private val finishRunnable = Runnable { finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        HelperService.start(this)

        statusView = TextView(this).apply {
            text = "الأوامر الصوتية"
            textSize = 34f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        heardView = TextView(this).apply {
            textSize = 26f
            setTextColor(Color.rgb(190, 215, 255))
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 0)
        }
        replyView = TextView(this).apply {
            textSize = 26f
            setTextColor(Color.rgb(220, 230, 245))
            gravity = Gravity.CENTER
            setPadding(0, 20, 0, 0)
        }
        listenButton = Button(this).apply {
            text = "اتكلم"
            textSize = 28f
            isFocusable = true
            setOnClickListener { startListening() }
        }
        val examples = TextView(this).apply {
            text = "قول مثلًا: هوم • رجوع • علي الصوت • وطي الصوت مرتين • " +
                "افتح المتصفح • افتح الإعدادات • افتح يوتيوب • قناة ناشيونال • " +
                "دور في يوتيوب على … • آخر قناة • المفضلة"
            textSize = 20f
            setTextColor(Color.rgb(160, 180, 205))
            gravity = Gravity.CENTER
            setPadding(0, 36, 0, 0)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(72, 56, 72, 56)
            setBackgroundColor(Color.rgb(18, 24, 38))
            addView(statusView)
            addView(heardView)
            addView(replyView)
            addView(
                listenButton,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = 40; gravity = Gravity.CENTER_HORIZONTAL }
            )
            addView(examples)
        }
        setContentView(ScrollView(this).apply { addView(column) })
        listenButton.requestFocus()

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            statusView.text = "التعرف على الصوت مش متاح على الشاشة دي"
            replyView.text = "محتاج خدمة تعرف صوتي ومايك (ريموت بصوت أو مايك USB)."
            listenButton.isEnabled = false
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startListening()
        } else {
            statusView.text = "محتاج إذن المايك مرة واحدة"
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_MIC) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startListening()
        } else {
            statusView.text = "إذن المايك اترفض"
            replyView.text = "فعّله من إعدادات التطبيقات ← مساعد الشاشة ← الأذونات، وبعدين دوس «اتكلم»."
        }
    }

    private fun startListening() {
        handler.removeCallbacks(finishRunnable)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            statusView.text = "التعرف على الصوت مش متاح على الشاشة دي"
            return
        }
        val rec = recognizer ?: SpeechRecognizer.createSpeechRecognizer(this).also {
            it.setRecognitionListener(listener)
            recognizer = it
        }
        if (listening) rec.cancel()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "ar-EG")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "قول الأمر")
        }
        statusView.text = "بسمعك… قول الأمر"
        heardView.text = ""
        replyView.text = ""
        listening = true
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            listening = false
            statusView.text = "مقدرتش أبدأ السمع"
            replyView.text = e.message ?: "حاول تاني بدوسة «اتكلم»."
        }
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            statusView.text = "بسمعك… قول الأمر"
        }

        override fun onBeginningOfSpeech() {
            statusView.text = "سامعك…"
        }

        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() {
            statusView.text = "بفهم الأمر…"
        }

        override fun onError(error: Int) {
            listening = false
            statusView.text = "مسمعتش كويس"
            replyView.text = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                    "مفيش كلام واضح وصل. دوس «اتكلم» وقول الأمر تاني."
                SpeechRecognizer.ERROR_AUDIO ->
                    "المايك مش شغال أو مش متوصل. جرّب مايك الريموت أو مايك USB."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                    "إذن المايك مش مفعّل لمساعد الشاشة."
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                    "خدمة التعرف محتاجة نت، والشبكة مش واصلة."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                    "خدمة التعرف مشغولة، استنى ثانية ودوس «اتكلم»."
                else -> "حصل خطأ في التعرف على الصوت (كود $error). حاول تاني."
            }
            listenButton.requestFocus()
        }

        override fun onResults(results: Bundle?) {
            listening = false
            val heard = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                .orEmpty()
                .filter { it.isNotBlank() }
            if (heard.isEmpty()) {
                statusView.text = "مسمعتش كويس"
                replyView.text = "دوس «اتكلم» وقول الأمر تاني."
                return
            }
            heardView.text = "سمعت: ${heard.first()}"
            // Prefer the first alternative that parses to a real command;
            // a bare channel name is the last resort.
            val parsed = heard.map { VoiceCommandParser.parse(it) }
            val command = parsed.firstOrNull {
                it.kind != VoiceCommandParser.Kind.UNKNOWN &&
                    it.kind != VoiceCommandParser.Kind.CHANNEL
            } ?: parsed.first()
            execute(command)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
            if (!partial.isNullOrBlank()) heardView.text = "سمعت: $partial"
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun execute(command: VoiceCommandParser.Command) {
        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        when (command.kind) {
            VoiceCommandParser.Kind.UNKNOWN -> showStay(command.reply)
            VoiceCommandParser.Kind.HELP -> showStay(command.reply)
            VoiceCommandParser.Kind.FAVORITES -> {
                val favorites = prefs.getStringSet(KEY_FAVORITES, emptySet())
                    .orEmpty().sorted()
                showStay(
                    if (favorites.isEmpty()) {
                        "المفضلة فاضية. قول: ضيف قناة ناشيونال للمفضلة."
                    } else {
                        "قنواتك المفضلة: " + favorites.joinToString("، ") +
                            ". قول اسم القناة عشان أشغلها."
                    }
                )
            }
            VoiceCommandParser.Kind.ADD_FAVORITE -> {
                val favorites = prefs.getStringSet(KEY_FAVORITES, emptySet())
                    .orEmpty().toMutableSet()
                favorites += command.arg
                prefs.edit().putStringSet(KEY_FAVORITES, favorites).apply()
                showStay(command.reply)
            }
            VoiceCommandParser.Kind.CHANNEL_LIST -> {
                val read = ChannelStore.read(this)
                showStay(
                    when {
                        read.error != null ->
                            "مقدرتش أقرأ قائمة القنوات من الشاشة."
                        read.channels.isEmpty() ->
                            "قائمة قنوات الشاشة فاضية عند المساعد؛ التيونر حافظها في قاعدة خاصة."
                        else -> "القنوات: " + read.channels.take(12).joinToString("، ") {
                            if (it.displayNumber.isBlank()) it.displayName
                            else "${it.displayName} (${it.displayNumber})"
                        }
                    }
                )
            }
            VoiceCommandParser.Kind.LAST_CHANNEL -> {
                val last = prefs.getString(KEY_LAST_CHANNEL, "").orEmpty()
                if (last.isBlank()) {
                    showStay("لسه مفيش قناة أخيرة محفوظة. شغّل قناة بالاسم الأول.")
                } else {
                    runHelper("channel", last, command.reply, saveChannel = last)
                }
            }
            VoiceCommandParser.Kind.CHANNEL -> {
                val (ok, detail) = HelperCore.execute(this, "channel", command.arg)
                if (ok) {
                    prefs.edit().putString(KEY_LAST_CHANNEL, command.arg).apply()
                    showAndClose(command.reply)
                } else if (!command.explicit) {
                    // Bare phrase might be an app label instead of a channel.
                    val (appOk, _) = HelperCore.execute(this, "label", command.arg)
                    if (appOk) showAndClose("فتحت ${command.arg}")
                    else showStay(cleanDetail(detail))
                } else {
                    showStay(cleanDetail(detail))
                }
            }
            VoiceCommandParser.Kind.APP_LABEL -> {
                val (ok, detail) = HelperCore.execute(this, "label", command.arg)
                if (ok) {
                    showAndClose(command.reply)
                } else {
                    // «افتح ناشيونال» is probably a channel, not an app.
                    val (channelOk, channelDetail) =
                        HelperCore.execute(this, "channel", command.arg)
                    if (channelOk) {
                        prefs.edit().putString(KEY_LAST_CHANNEL, command.arg).apply()
                        showAndClose("شغلت قناة ${command.arg}")
                    } else {
                        showStay(cleanDetail(channelDetail).ifBlank { cleanDetail(detail) })
                    }
                }
            }
            VoiceCommandParser.Kind.YOUTUBE_SEARCH -> {
                val url = "https://www.youtube.com/results?search_query=" +
                    Uri.encode(command.arg)
                runHelper("url", url, command.reply)
            }
            VoiceCommandParser.Kind.BROWSER ->
                runHelper("browser", "-", command.reply)
            VoiceCommandParser.Kind.SETTINGS ->
                runHelper("settings", command.arg, command.reply)
            VoiceCommandParser.Kind.TUNING ->
                runHelper("tuning", "-", command.reply)
            VoiceCommandParser.Kind.APP ->
                runHelper("start", command.arg, command.reply)
            VoiceCommandParser.Kind.HOME ->
                runHelper("home", "-", command.reply)
            VoiceCommandParser.Kind.BACK -> {
                val (ok, _) = HelperCore.execute(this, "back", "-")
                // Even without the accessibility service, closing this
                // screen returns to whatever was underneath: that is back.
                showAndClose(command.reply)
                if (!ok) handler.postDelayed(finishRunnable, 700)
            }
            VoiceCommandParser.Kind.VOLUME_UP ->
                runHelper("volume_up", command.count.toString(), command.reply)
            VoiceCommandParser.Kind.VOLUME_DOWN ->
                runHelper("volume_down", command.count.toString(), command.reply)
            VoiceCommandParser.Kind.MUTE ->
                runHelper("mute", "-", command.reply)
        }
    }

    private fun runHelper(
        type: String, arg: String, successReply: String, saveChannel: String? = null
    ) {
        val (ok, detail) = HelperCore.execute(this, type, arg)
        if (ok) {
            if (saveChannel != null) {
                getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putString(KEY_LAST_CHANNEL, saveChannel).apply()
            }
            showAndClose(successReply)
        } else {
            showStay(cleanDetail(detail))
        }
    }

    /** Success: show the short reply, then close so the TV is unblocked. */
    private fun showAndClose(reply: String) {
        statusView.text = "تمام"
        replyView.text = reply
        handler.removeCallbacks(finishRunnable)
        handler.postDelayed(finishRunnable, 1400)
    }

    /** Failure / list / help: stay open, listen button ready again. */
    private fun showStay(reply: String) {
        statusView.text = "الأوامر الصوتية"
        replyView.text = reply
        listenButton.requestFocus()
    }

    private fun cleanDetail(detail: String): String =
        detail.removePrefix("status=failed").removePrefix("status=unknown")
            .trim().ifBlank { "متمش الأمر. حاول تاني." }

    override fun onPause() {
        super.onPause()
        if (listening) {
            recognizer?.cancel()
            listening = false
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(finishRunnable)
        recognizer?.destroy()
        recognizer = null
        super.onDestroy()
    }

    companion object {
        private const val REQ_MIC = 41
        private const val PREFS = "voice"
        private const val KEY_LAST_CHANNEL = "lastChannel"
        private const val KEY_FAVORITES = "favoriteChannels"
    }
}
