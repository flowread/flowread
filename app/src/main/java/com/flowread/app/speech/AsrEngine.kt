package com.flowread.app.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Thin wrapper around the platform SpeechRecognizer, configured for English.
 *
 * All calls must happen on the main thread (SpeechRecognizer requirement).
 */
class AsrEngine(private val context: Context) {

    interface Listener {
        fun onReadyForSpeech()
        fun onBeginningOfSpeech() = Unit
        fun onEndOfSpeech() = Unit
        fun onRmsChanged(rms: Float) = Unit
        fun onPartial(text: String) = Unit
        fun onFinal(text: String)
        fun onError(message: String, code: Int)
    }

    private var recognizer: SpeechRecognizer? = null
    private var listener: Listener? = null
    private var started = false

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    /** True while a recognition session owns the microphone. */
    val isListening: Boolean get() = started

    fun start(newListener: Listener): Boolean {
        if (!isAvailable()) {
            newListener.onError("当前设备没有可用的语音识别服务，请安装或启用 Google 语音服务", ERROR_NO_SERVICE)
            return false
        }
        if (started) {
            cancel()
        }

        val speechRecognizer = recognizer ?: run {
            val created = SpeechRecognizer.createSpeechRecognizer(context)
            recognizer = created
            created
        }

        listener = newListener
        speechRecognizer.setRecognitionListener(innerListener)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                SILENCE_TIMEOUT_MS,
            )
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                SILENCE_TIMEOUT_MS,
            )
            putExtra(
                RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS,
                MINIMUM_SPEECH_MS,
            )
        }

        return try {
            speechRecognizer.startListening(intent)
            started = true
            true
        } catch (error: Exception) {
            started = false
            newListener.onError("启动语音识别失败：${error.message ?: "未知错误"}", ERROR_START_FAILED)
            false
        }
    }

    fun stop() {
        if (!started) return
        runCatching { recognizer?.stopListening() }
    }

    fun cancel() {
        started = false
        listener = null
        runCatching { recognizer?.cancel() }
    }

    fun destroy() {
        started = false
        listener = null
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    private val innerListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            listener?.onReadyForSpeech()
        }

        override fun onBeginningOfSpeech() {
            listener?.onBeginningOfSpeech()
        }

        override fun onRmsChanged(rmsdB: Float) {
            listener?.onRmsChanged(rmsdB)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            listener?.onEndOfSpeech()
        }

        override fun onError(error: Int) {
            started = false
            val current = listener
            listener = null
            if (error == SpeechRecognizer.ERROR_CLIENT) {
                // Often fired after an intentional stop/cancel; the UI already knows.
                current?.onError("识别已取消", error)
            } else {
                current?.onError(messageFor(error), error)
            }
        }

        override fun onResults(results: Bundle?) {
            started = false
            val current = listener
            listener = null
            val text = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isEmpty()) {
                current?.onError("没有听清，请再试一次", SpeechRecognizer.ERROR_NO_MATCH)
            } else {
                current?.onFinal(text)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) listener?.onPartial(text)
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun messageFor(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "录音出错，请再试一次"
        SpeechRecognizer.ERROR_CLIENT -> "识别已取消"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "缺少麦克风权限"
        SpeechRecognizer.ERROR_NETWORK -> "语音识别需要网络，请检查网络连接"
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "网络超时，请稍后重试"
        SpeechRecognizer.ERROR_NO_MATCH -> "没有听清，请再试一次"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "识别服务正忙，请稍后再试"
        SpeechRecognizer.ERROR_SERVER -> "语音服务暂时不可用"
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "没有检测到语音，请再试一次"
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "当前识别服务不支持英语"
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "英语识别暂不可用"
        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "请求过于频繁，请稍后再试"
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "语音服务连接中断"
        SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT -> "无法检查语音识别支持情况"
        else -> "识别失败（错误码 $code）"
    }

    companion object {
        /**
         * How long the recognizer waits after the last detected speech before it
         * finalizes the utterance. The reader may pause to think mid-sentence,
         * so a short 1s endpoint would truncate real reading. The app enforces
         * the same window in ReaderViewModel as a second safety net.
         */
        const val SILENCE_TIMEOUT_MS = 5_000L

        /**
         * Some recognizers otherwise close the mic after roughly one second of
         * silence, truncating a reader who pauses between phrases. Keep the
         * session alive; the app's watchdog decides when to finalize.
         */
        const val MINIMUM_SPEECH_MS = 30_000L

        const val ERROR_NO_SERVICE = -100
        const val ERROR_START_FAILED = -101
    }
}
