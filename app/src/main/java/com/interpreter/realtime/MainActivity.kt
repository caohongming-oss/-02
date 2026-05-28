package com.interpreter.realtime

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.View
import android.view.animation.AnimationUtils
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import okhttp3.*
import org.json.JSONObject
import java.io.IOException
import java.util.*
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    // --- UI ---
    private lateinit var tvStatus: TextView
    private lateinit var tvOriginal: TextView
    private lateinit var tvTranslated: TextView
    private lateinit var spinnerFrom: Spinner
    private lateinit var spinnerTo: Spinner
    private lateinit var btnSwap: ImageButton
    private lateinit var btnRecord: ImageButton
    private lateinit var btnSpeak: ImageButton
    private lateinit var progressBar: ProgressBar
    private lateinit var waveView: WaveAnimView
    private lateinit var cardOriginal: View
    private lateinit var cardTranslated: View
    private lateinit var tvOriginalLabel: TextView
    private lateinit var tvTranslatedLabel: TextView
    private lateinit var switchContinuous: Switch

    // --- STT ---
    private lateinit var speechRecognizer: SpeechRecognizer
    private var isListening = false
    private var isContinuousMode = false

    // --- TTS ---
    private lateinit var tts: TextToSpeech
    private var ttsReady = false

    // --- Network ---
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    // --- State ---
    private var currentTranslation = ""
    private val handler = Handler(Looper.getMainLooper())
    private var autoSpeakAfterTranslation = true

    // --- Language Data ---
    data class Language(
        val name: String,
        val code: String,          // MyMemory API code
        val bcp47: String,         // STT locale
        val ttsLocale: Locale      // TTS locale
    )

    private val languages = listOf(
        Language("中文",     "zh-CN", "zh-CN", Locale.SIMPLIFIED_CHINESE),
        Language("English",  "en",    "en-US", Locale.US),
        Language("Русский",  "ru",    "ru-RU", Locale("ru", "RU")),
        Language("العربية",  "ar",    "ar-SA", Locale("ar", "SA"))
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        bindViews()
        setupLanguageSpinners()
        setupSpeechRecognizer()
        setupButtons()
        tts = TextToSpeech(this, this)

        checkPermissions()
    }

    private fun bindViews() {
        tvStatus        = findViewById(R.id.tv_status)
        tvOriginal      = findViewById(R.id.tv_original)
        tvTranslated    = findViewById(R.id.tv_translated)
        spinnerFrom     = findViewById(R.id.spinner_from)
        spinnerTo       = findViewById(R.id.spinner_to)
        btnSwap         = findViewById(R.id.btn_swap)
        btnRecord       = findViewById(R.id.btn_record)
        btnSpeak        = findViewById(R.id.btn_speak)
        progressBar     = findViewById(R.id.progress_bar)
        waveView        = findViewById(R.id.wave_view)
        cardOriginal    = findViewById(R.id.card_original)
        cardTranslated  = findViewById(R.id.card_translated)
        tvOriginalLabel = findViewById(R.id.tv_original_label)
        tvTranslatedLabel = findViewById(R.id.tv_translated_label)
        switchContinuous = findViewById(R.id.switch_continuous)
    }

    private fun setupLanguageSpinners() {
        val names = languages.map { it.name }
        val adapter = ArrayAdapter(this, R.layout.spinner_item, names).also {
            it.setDropDownViewResource(R.layout.spinner_dropdown_item)
        }
        spinnerFrom.adapter = adapter
        spinnerTo.adapter   = adapter

        spinnerFrom.setSelection(0) // 中文
        spinnerTo.setSelection(1)   // English

        val langListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                updateLabels()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        spinnerFrom.onItemSelectedListener = langListener
        spinnerTo.onItemSelectedListener   = langListener

        updateLabels()
    }

    private fun updateLabels() {
        val from = languages[spinnerFrom.selectedItemPosition]
        val to   = languages[spinnerTo.selectedItemPosition]
        tvOriginalLabel.text    = "🎤  ${from.name}"
        tvTranslatedLabel.text  = "🔊  ${to.name}"
    }

    private fun setupSpeechRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setStatus("⚠️ 设备不支持语音识别")
            return
        }
        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) {
                setStatus("🎙️ 正在聆听…")
                waveView.startAnimation()
                btnRecord.setImageResource(R.drawable.ic_stop)
            }
            override fun onBeginningOfSpeech() { setStatus("🗣️ 检测到语音…") }
            override fun onRmsChanged(rms: Float) { waveView.setAmplitude(rms) }
            override fun onBufferReceived(buf: ByteArray?) {}
            override fun onEndOfSpeech() {
                setStatus("⏳ 处理中…")
                waveView.stopAnimation()
            }
            override fun onError(err: Int) {
                waveView.stopAnimation()
                val msg = when (err) {
                    SpeechRecognizer.ERROR_NO_MATCH          -> "未检测到语音，请重试"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT    -> "语音超时，请重试"
                    SpeechRecognizer.ERROR_NETWORK           -> "网络错误，请检查连接"
                    SpeechRecognizer.ERROR_AUDIO             -> "录音错误"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY   -> "识别器忙碌"
                    else -> "错误代码 $err"
                }
                setStatus("❌ $msg")
                isListening = false
                btnRecord.setImageResource(R.drawable.ic_mic)
                if (isContinuousMode && switchContinuous.isChecked) {
                    handler.postDelayed({ startListening() }, 800)
                }
            }
            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull() ?: return
                tvOriginal.text = text
                translateText(text)
                isListening = false
                if (!isContinuousMode || !switchContinuous.isChecked) {
                    btnRecord.setImageResource(R.drawable.ic_mic)
                }
            }
            override fun onPartialResults(partial: Bundle?) {
                val matches = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val text = matches?.firstOrNull() ?: return
                tvOriginal.text = "$text…"
            }
            override fun onEvent(type: Int, params: Bundle?) {}
        })
    }

    private fun setupButtons() {
        btnRecord.setOnClickListener {
            if (isListening) stopListening()
            else startListening()
        }

        btnSpeak.setOnClickListener {
            if (currentTranslation.isNotEmpty()) speakTranslation(currentTranslation)
            else Toast.makeText(this, "还没有翻译结果", Toast.LENGTH_SHORT).show()
        }

        btnSwap.setOnClickListener {
            val fromPos = spinnerFrom.selectedItemPosition
            val toPos   = spinnerTo.selectedItemPosition
            spinnerFrom.setSelection(toPos)
            spinnerTo.setSelection(fromPos)
            // Swap text
            val tmp = tvOriginal.text
            tvOriginal.text = tvTranslated.text
            tvTranslated.text = tmp
            currentTranslation = tvTranslated.text.toString()
            updateLabels()
        }

        switchContinuous.setOnCheckedChangeListener { _, checked ->
            isContinuousMode = checked
            if (checked) {
                Toast.makeText(this, "连续翻译模式：开启", Toast.LENGTH_SHORT).show()
                if (!isListening) startListening()
            } else {
                Toast.makeText(this, "连续翻译模式：关闭", Toast.LENGTH_SHORT).show()
                if (isListening) stopListening()
            }
        }
    }

    private fun startListening() {
        if (!::speechRecognizer.isInitialized) {
            setupSpeechRecognizer()
        }
        val fromLang = languages[spinnerFrom.selectedItemPosition]
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, fromLang.bcp47)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, fromLang.bcp47)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_INDEPENDENT_RESULTS, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }
        isListening = true
        speechRecognizer.startListening(intent)
    }

    private fun stopListening() {
        isListening = false
        speechRecognizer.stopListening()
        waveView.stopAnimation()
        btnRecord.setImageResource(R.drawable.ic_mic)
        setStatus("⏹ 已停止")
    }

    private fun translateText(text: String) {
        if (text.isBlank()) return
        val from = languages[spinnerFrom.selectedItemPosition]
        val to   = languages[spinnerTo.selectedItemPosition]
        if (from.code == to.code) {
            tvTranslated.text = text
            currentTranslation = text
            return
        }

        progressBar.visibility = View.VISIBLE
        setStatus("🔄 翻译中…")

        val encodedText = java.net.URLEncoder.encode(text, "UTF-8")
        val url = "https://api.mymemory.translated.net/get?q=$encodedText&langpair=${from.code}|${to.code}&de=interpreter@app.com"

        val request = Request.Builder().url(url).build()
        httpClient.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                handler.post {
                    progressBar.visibility = View.GONE
                    setStatus("❌ 网络错误：${e.message}")
                }
            }
            override fun onResponse(call: Call, response: Response) {
                val body = response.body?.string() ?: return
                handler.post {
                    progressBar.visibility = View.GONE
                    try {
                        val json = JSONObject(body)
                        val status = json.getJSONObject("responseStatus").optInt("responseStatus", 0)
                        // MyMemory returns translation in responseData
                        val translated = json.getJSONObject("responseData")
                            .getString("translatedText")
                        currentTranslation = translated
                        tvTranslated.text = translated
                        setStatus("✅ 翻译完成")

                        // Animate
                        cardTranslated.startAnimation(
                            AnimationUtils.loadAnimation(this@MainActivity, R.anim.slide_in_bottom)
                        )

                        if (autoSpeakAfterTranslation) {
                            handler.postDelayed({ speakTranslation(translated) }, 300)
                        }

                        // Continue listening in continuous mode
                        if (isContinuousMode && switchContinuous.isChecked) {
                            handler.postDelayed({ startListening() }, 1200)
                        }
                    } catch (e: Exception) {
                        setStatus("❌ 解析错误：${e.message}")
                    }
                }
            }
        })
    }

    private fun speakTranslation(text: String) {
        if (!ttsReady) { Toast.makeText(this, "TTS 尚未准备就绪", Toast.LENGTH_SHORT).show(); return }
        val toLang = languages[spinnerTo.selectedItemPosition]
        val result = tts.setLanguage(toLang.ttsLocale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            // Fallback to English
            tts.setLanguage(Locale.ENGLISH)
        }
        tts.setSpeechRate(0.9f)
        tts.setPitch(1.0f)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "TRANSLATION_${System.currentTimeMillis()}")
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) {
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    handler.post { btnSpeak.setImageResource(R.drawable.ic_volume_up) }
                }
                override fun onDone(utteranceId: String?) {
                    handler.post { btnSpeak.setImageResource(R.drawable.ic_volume) }
                }
                override fun onError(utteranceId: String?) {
                    handler.post { btnSpeak.setImageResource(R.drawable.ic_volume) }
                }
            })
        }
    }

    private fun setStatus(msg: String) {
        handler.post { tvStatus.text = msg }
    }

    private fun checkPermissions() {
        val perms = arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.INTERNET)
        val denied = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (denied.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, denied.toTypedArray(), 100)
        }
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (results.any { it != PackageManager.PERMISSION_GRANTED }) {
            Toast.makeText(this, "需要麦克风权限才能使用语音识别", Toast.LENGTH_LONG).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::speechRecognizer.isInitialized) speechRecognizer.destroy()
        if (ttsReady) tts.shutdown()
        httpClient.dispatcher.executorService.shutdown()
    }
}
