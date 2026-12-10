package com.flowread.app.translate

import com.google.android.gms.tasks.Task
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * On-device English -> Chinese translation backed by ML Kit.
 *
 * The first call downloads the model (about 30 MB); after that translation works offline.
 */
class TranslationService {

    private val translator: Translator by lazy {
        Translation.getClient(
            TranslatorOptions.Builder()
                .setSourceLanguage(TranslateLanguage.ENGLISH)
                .setTargetLanguage(TranslateLanguage.CHINESE)
                .build(),
        )
    }

    @Volatile
    private var modelReady = false

    suspend fun prepareModel() {
        if (modelReady) return
        translator.downloadModelIfNeeded().awaitTask()
        modelReady = true
    }

    suspend fun translate(text: String): String {
        prepareModel()
        if (text.isBlank()) return ""
        return translator.translate(text).awaitTask()
    }

    fun close() {
        translator.close()
    }

    private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { value ->
            if (continuation.isActive) continuation.resume(value)
        }
        addOnFailureListener { error ->
            if (continuation.isActive) continuation.resumeWithException(error)
        }
        addOnCanceledListener {
            continuation.cancel()
        }
    }
}
