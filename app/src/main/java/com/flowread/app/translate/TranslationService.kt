package com.flowread.app.translate

import com.google.android.gms.tasks.Task
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    // ML Kit's translator is used by the editor, batch import and the remote
    // server; serialise access so two imports cannot race on the same client.
    private val mutex = Mutex()

    suspend fun prepareModel() = mutex.withLock { ensureModel() }

    suspend fun translate(text: String): String = mutex.withLock {
        if (text.isBlank()) return@withLock ""
        ensureModel()
        translator.translate(text).awaitTask()
    }

    private suspend fun ensureModel() {
        if (modelReady) return
        translator.downloadModelIfNeeded().awaitTask()
        modelReady = true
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
