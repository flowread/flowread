package com.flowread.app.speech

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID

/**
 * Wraps the platform TextToSpeech engine and makes the best effort to find an
 * engine that actually has English voice data installed.
 */
class TtsEngine(
    private val context: Context,
    private val onReady: (available: Boolean) -> Unit,
    private val onSpeakDone: (utteranceId: String) -> Unit,
    private val onSpeakError: (utteranceId: String, message: String) -> Unit,
) : TextToSpeech.OnInitListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var engineCandidates: List<String?> = emptyList()
    private var candidateIndex = 0
    private var assigning = false
    private var pendingInitStatus: Int? = null
    private var configured = false
    private var initialized = false
    private var announced = false
    private var sawMissingData = false

    var languageAvailable: Boolean = false
        private set

    /** True when an engine was found but its English voice data is not installed. */
    var needsVoiceData: Boolean = false
        private set

    init {
        val installed = runCatching {
            context.packageManager
                .queryIntentServices(
                    Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE),
                    0,
                )
                .mapNotNull { info -> info.serviceInfo?.packageName }
        }.getOrDefault(emptyList())
        engineCandidates = buildList<String?> {
            add(null) // system default first
            installed.forEach { engine -> add(engine) }
        }.distinct()
        createEngine()
    }

    private fun createEngine() {
        val engineName = engineCandidates.getOrNull(candidateIndex)
        if (candidateIndex >= engineCandidates.size) {
            finishReady(false)
            return
        }

        tts?.let { previous -> runCatching { previous.shutdown() } }
        tts = null
        configured = false
        initialized = false
        languageAvailable = false

        assigning = true
        pendingInitStatus = null
        val created = runCatching {
            if (engineName == null) {
                TextToSpeech(context.applicationContext, this)
            } else {
                TextToSpeech(context.applicationContext, this, engineName)
            }
        }.getOrNull()
        tts = created
        assigning = false

        if (created == null) {
            tryNextEngine()
            return
        }
        pendingInitStatus?.let { status ->
            pendingInitStatus = null
            handleInit(created, status)
        }
    }

    override fun onInit(status: Int) {
        if (assigning) {
            pendingInitStatus = status
            return
        }
        val engine = tts ?: return
        handleInit(engine, status)
    }

    private fun handleInit(engine: TextToSpeech, status: Int) {
        if (configured) return
        configured = true

        if (status != TextToSpeech.SUCCESS) {
            tryNextEngine()
            return
        }

        val languageResult = engine.setLanguage(Locale.US)
        val available = languageResult != TextToSpeech.LANG_MISSING_DATA &&
            languageResult != TextToSpeech.LANG_NOT_SUPPORTED

        if (!available) {
            if (languageResult == TextToSpeech.LANG_MISSING_DATA) {
                sawMissingData = true
            }
            tryNextEngine()
            return
        }

        engine.setOnUtteranceProgressListener(
            object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit

                override fun onDone(utteranceId: String?) {
                    val id = utteranceId ?: return
                    mainHandler.post { onSpeakDone(id) }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    val id = utteranceId ?: return
                    mainHandler.post {
                        onSpeakError(id, "朗读引擎出错，请稍后重试")
                    }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    val id = utteranceId ?: return
                    mainHandler.post {
                        onSpeakError(id, "朗读引擎出错（$errorCode）")
                    }
                }
            },
        )
        engine.setPitch(1.0f)
        initialized = true
        languageAvailable = true
        needsVoiceData = false
        finishReady(true)
    }

    private fun tryNextEngine() {
        candidateIndex++
        if (candidateIndex < engineCandidates.size) {
            createEngine()
        } else {
            needsVoiceData = sawMissingData
            finishReady(false)
        }
    }

    private fun finishReady(available: Boolean) {
        if (announced) return
        announced = true
        languageAvailable = available
        mainHandler.post { onReady(available) }
    }

    fun speak(text: String, rate: Float, utteranceId: String = UUID.randomUUID().toString()): Boolean {
        val engine = tts
        if (!initialized || engine == null || !languageAvailable) return false
        engine.setSpeechRate(rate.coerceIn(0.5f, 1.5f))
        val result = engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        return result == TextToSpeech.SUCCESS
    }

    fun stop() {
        if (initialized) {
            tts?.stop()
        }
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        initialized = false
    }

    companion object {
        /**
         * Best-effort intent that lets the user install English voice data.
         * Falls back to the system TTS settings, then general settings.
         */
        fun voiceDataIntent(context: Context): Intent {
            val candidates = listOf(
                Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA),
                Intent("com.android.settings.TTS_SETTINGS"),
                Intent(Settings.ACTION_SETTINGS),
            )
            val packageManager = context.packageManager
            val resolved = candidates.firstOrNull { intent ->
                runCatching { intent.resolveActivity(packageManager) != null }
                    .getOrDefault(false)
            } ?: candidates.last()
            return Intent(resolved).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
}
