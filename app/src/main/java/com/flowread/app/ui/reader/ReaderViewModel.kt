package com.flowread.app.ui.reader

import android.app.Application
import android.speech.SpeechRecognizer
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.flowread.app.articleRepository
import com.flowread.app.data.db.ReadingSessionEntity
import com.flowread.app.domain.CompareResult
import com.flowread.app.domain.TextComparer
import com.flowread.app.readingStatsRepository
import com.flowread.app.settingsRepository
import com.flowread.app.speech.AsrEngine
import com.flowread.app.speech.TtsEngine
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ReaderSentence(
    val id: Long,
    val text: String,
    val translation: String,
    val accuracy: Int? = null,
    val totalWords: Int = 0,
    val correctWords: Int = 0,
)

enum class ReaderPhase {
    Loading,
    Speaking,
    Ready,
    Listening,
    Result,
    Finished,
    Error,
}

data class SessionSummary(
    val averageAccuracy: Int,
    val completedSentences: Int,
    val totalSentences: Int,
)

data class ReaderUiState(
    val loading: Boolean = true,
    val title: String = "",
    val sentences: List<ReaderSentence> = emptyList(),
    val index: Int = 0,
    val phase: ReaderPhase = ReaderPhase.Loading,
    val result: CompareResult? = null,
    val partialText: String = "",
    val error: String? = null,
    val autoMic: Boolean = true,
    val speechRate: Float = 0.95f,
    val awaitingPermission: Boolean = false,
    val ttsUnavailable: Boolean = false,
    val ttsNeedsVoiceData: Boolean = false,
    val asrUnavailable: Boolean = false,
    val replayOnly: Boolean = false,
    val preparingListen: Boolean = false,
    val summary: SessionSummary? = null,
) {
    val current: ReaderSentence? get() = sentences.getOrNull(index)
    val completedSentences: Int get() = sentences.count { it.accuracy != null }
    val progress: Float
        get() = if (sentences.isEmpty()) 0f else completedSentences.toFloat() / sentences.size
}

class ReaderViewModel(
    application: Application,
    private val articleId: Long,
) : AndroidViewModel(application) {

    private val repository = application.articleRepository
    private val statsRepository = application.readingStatsRepository
    private val settingsRepository = application.settingsRepository
    private val asr = AsrEngine(application)
    private val audioManager =
        application.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
    private val tts: TtsEngine

    private val _state = MutableStateFlow(ReaderUiState())
    val state = _state.asStateFlow()

    private var settingsReady = false
    private var articleReady = false
    private var ttsReady = false
    private var ttsAvailable = false
    private var sessionStarted = false
    private var hasPermission = false
    private var hasMarkedRead = false
    private var currentUtteranceId: String? = null
    private var utteranceCounter = 0
    private var autoListenJob: Job? = null
    private var autoListenAfterSpeech = true
    private var sessionRowId: Long? = null
    private var sessionStartedAt = System.currentTimeMillis()
    private var sessionWriteJob: Job? = null
    init {
        tts = TtsEngine(
            context = application,
            onReady = { available ->
                ttsReady = true
                ttsAvailable = available
                _state.update {
                    it.copy(
                        ttsUnavailable = !available,
                        ttsNeedsVoiceData = if (available) false else tts.needsVoiceData,
                    )
                }
                maybeStartSession()
            },
            onSpeakDone = { utteranceId -> handleTtsDone(utteranceId) },
            onSpeakError = { utteranceId, message -> handleTtsError(utteranceId, message) },        )

        viewModelScope.launch {
            val settings = settingsRepository.settings.first()
            settingsReady = true
            _state.update {
                it.copy(
                    autoMic = settings.autoMic,
                    speechRate = settings.speechRate,
                )
            }
            maybeStartSession()
        }

        viewModelScope.launch {
            val article = repository.getArticle(articleId)
            if (article == null) {
                _state.update {
                    it.copy(
                        loading = false,
                        phase = ReaderPhase.Error,
                        error = "文章不存在或已被删除",
                    )
                }
                return@launch
            }

            val sentences = article.sentences
                .sortedBy { it.position }
                .map { ReaderSentence(id = it.id, text = it.text, translation = it.translation) }

            _state.update {
                it.copy(
                    loading = false,
                    title = article.article.title,
                    sentences = sentences,
                )
            }
            articleReady = true
            maybeStartSession()
        }

        // If a TTS engine never answers, don't strand the user on a loading screen.
        viewModelScope.launch {
            delay(6_000)
            if (!ttsReady) {
                ttsReady = true
                ttsAvailable = false
                _state.update {
                    it.copy(
                        ttsUnavailable = true,
                        ttsNeedsVoiceData = false,
                    )
                }
                maybeStartSession()
            }
        }
    }

    fun setPermission(granted: Boolean) {
        hasPermission = granted
    }

    fun onPermissionResult(granted: Boolean) {
        hasPermission = granted
        val wasAwaiting = _state.value.awaitingPermission
        _state.update { it.copy(awaitingPermission = false) }
        if (granted) {
            if (wasAwaiting) startListening()
        } else {
            _state.update {
                it.copy(
                    phase = ReaderPhase.Ready,
                    error = "麦克风权限被拒绝，无法跟读。可在系统设置中开启。",
                )
            }
        }
    }

    fun onMicClick() {
        when (_state.value.phase) {
            ReaderPhase.Speaking -> {
                cancelSpeaking()
                startListening()
            }

            ReaderPhase.Listening -> {
                asr.stop()
            }

            ReaderPhase.Ready, ReaderPhase.Result -> startListening()
            else -> Unit
        }
    }

    fun retryCurrent() {
        val snapshot = _state.value
        val sentence = snapshot.current ?: return
        autoListenJob?.cancel()
        asr.cancel()
        cancelSpeaking()
        val updated = snapshot.sentences.toMutableList()
        updated[snapshot.index] = sentence.copy(accuracy = null)
        _state.update {
            it.copy(
                sentences = updated,
                result = null,
                partialText = "",
                error = null,
                phase = ReaderPhase.Ready,
                preparingListen = false,
            )
        }
        speakCurrent()
    }

    /** Replays the current sentence without scoring or advancing. */
    fun replayCurrent() {
        val phase = _state.value.phase
        if (phase == ReaderPhase.Loading || phase == ReaderPhase.Finished || phase == ReaderPhase.Error) {
            return
        }
        autoListenJob?.cancel()
        asr.cancel()
        cancelSpeaking()
        speakCurrent(autoListen = false)
    }

    fun nextSentence() {
        val snapshot = _state.value
        if (snapshot.index >= snapshot.sentences.lastIndex) {
            finishSession()
            return
        }
        autoListenJob?.cancel()
        asr.cancel()
        cancelSpeaking()
        _state.update {
            it.copy(
                index = snapshot.index + 1,
                phase = ReaderPhase.Ready,
                result = null,
                partialText = "",
                error = null,
                preparingListen = false,
            )
        }
        speakCurrent()
    }

    fun retryWholeArticle() {
        autoListenJob?.cancel()
        asr.cancel()
        cancelSpeaking()
        resetSessionTracking()
        _state.update { current ->
            current.copy(
                sentences = current.sentences.map {
                    it.copy(accuracy = null, totalWords = 0, correctWords = 0)
                },
                index = 0,
                phase = ReaderPhase.Ready,
                result = null,
                partialText = "",
                error = null,
                summary = null,
                preparingListen = false,
            )
        }
        speakCurrent()
    }

    fun updateCurrentTranslation(translation: String) {
        val snapshot = _state.value
        val sentence = snapshot.current ?: return
        val trimmed = translation.trim()
        val updated = snapshot.sentences.toMutableList()
        updated[snapshot.index] = sentence.copy(translation = trimmed)
        _state.update { it.copy(sentences = updated) }
        viewModelScope.launch {
            runCatching { repository.updateSentenceTranslation(sentence.id, trimmed) }
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun onHostStop() {
        autoListenJob?.cancel()
        asr.cancel()
        cancelSpeaking()
        val phase = _state.value.phase
        _state.update {
            it.copy(
                preparingListen = false,
                phase = if (phase == ReaderPhase.Speaking || phase == ReaderPhase.Listening) {
                    ReaderPhase.Ready
                } else {
                    it.phase
                },
                partialText = if (phase == ReaderPhase.Speaking || phase == ReaderPhase.Listening) {
                    ""
                } else {
                    it.partialText
                },
            )
        }
    }

    private fun maybeStartSession() {
        if (!settingsReady || !articleReady || !ttsReady || sessionStarted) return
        sessionStarted = true
        val snapshot = _state.value
        if (snapshot.sentences.isEmpty()) {
            _state.update {
                it.copy(
                    phase = ReaderPhase.Error,
                    error = "这篇文章没有可朗读的句子",
                )
            }
            return
        }
        if (ttsAvailable) {
            speakCurrent()
        } else {
            _state.update { it.copy(phase = ReaderPhase.Ready) }
        }
    }

    private fun speakCurrent(autoListen: Boolean = true) {
        val snapshot = _state.value
        val sentence = snapshot.current ?: return
        autoListenAfterSpeech = autoListen
        if (snapshot.ttsUnavailable) {
            _state.update { it.copy(phase = ReaderPhase.Ready) }
            return
        }

        autoListenJob?.cancel()
        utteranceCounter++
        val utteranceId = "sentence-${snapshot.index}-$utteranceCounter"
        currentUtteranceId = utteranceId
        _state.update {
            it.copy(
                phase = ReaderPhase.Speaking,
                partialText = "",
                error = null,
                replayOnly = !autoListen,
                preparingListen = false,
            )
        }
        val started = tts.speak(sentence.text, snapshot.speechRate, utteranceId)
        if (!started) {
            currentUtteranceId = null
            _state.update {
                it.copy(
                    phase = ReaderPhase.Ready,
                    ttsUnavailable = true,
                    error = "语音朗读启动失败，请检查系统 TTS 设置",
                )
            }
        }
    }

    private fun handleTtsDone(utteranceId: String) {
        if (utteranceId != currentUtteranceId) return
        currentUtteranceId = null
        if (_state.value.phase != ReaderPhase.Speaking) return
        onSentenceSpoken()
    }

    private fun handleTtsError(utteranceId: String, message: String) {
        if (utteranceId != currentUtteranceId) return
        currentUtteranceId = null
        if (_state.value.phase != ReaderPhase.Speaking) return
        _state.update {
            it.copy(
                phase = ReaderPhase.Ready,
                error = message,
            )
        }
    }

    private fun onSentenceSpoken() {
        val snapshot = _state.value
        _state.update { it.copy(phase = ReaderPhase.Ready) }
        if (!snapshot.autoMic || !autoListenAfterSpeech) return

        val expectedIndex = snapshot.index
        autoListenJob?.cancel()
        _state.update { it.copy(preparingListen = true) }
        autoListenJob = viewModelScope.launch {
            // TTS's onDone marks the end of synthesis, not the end of playback;
            // the speaker can still be playing for a while. Wait until it is
            // actually quiet, then open the mic almost immediately.
            awaitSpeakerIdle()
            delay(10)
            val current = _state.value
            if (
                current.index == expectedIndex &&
                current.phase == ReaderPhase.Ready &&
                current.autoMic
            ) {
                startListening()
            } else {
                _state.update {
                    if (it.preparingListen) it.copy(preparingListen = false) else it
                }
            }
        }
    }

    private suspend fun awaitSpeakerIdle() {
        val deadline = android.os.SystemClock.elapsedRealtime() + 5_000
        while (audioManager.isMusicActive && android.os.SystemClock.elapsedRealtime() < deadline) {
            delay(20)
        }
    }

    private fun startListening() {
        val snapshot = _state.value
        if (snapshot.phase == ReaderPhase.Listening) return

        if (!hasPermission) {
            _state.update {
                it.copy(
                    phase = ReaderPhase.Ready,
                    awaitingPermission = true,
                    error = "需要麦克风权限才能跟读",
                )
            }
            return
        }

        if (!asr.isAvailable()) {
            _state.update {
                it.copy(
                    phase = ReaderPhase.Ready,
                    asrUnavailable = true,
                    error = "当前设备没有可用的语音识别服务，请安装或启用 Google 语音服务",
                )
            }
            return
        }

        autoListenJob?.cancel()
        cancelSpeaking()
        _state.update {
            it.copy(
                phase = ReaderPhase.Listening,
                partialText = "",
                result = null,
                error = null,
                awaitingPermission = false,
                replayOnly = false,
                preparingListen = false,
            )
        }

        val started = asr.start(
            object : AsrEngine.Listener {
                override fun onReadyForSpeech() = Unit

                override fun onPartial(text: String) {
                    _state.update {
                        if (it.phase == ReaderPhase.Listening) {
                            it.copy(partialText = text)
                        } else {
                            it
                        }
                    }
                }

                override fun onFinal(text: String) {
                    handleRecognitionResult(text)
                }

                override fun onError(message: String, code: Int) {
                    if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        hasPermission = false
                    }
                    _state.update {
                        if (it.phase == ReaderPhase.Listening) {
                            it.copy(
                                phase = ReaderPhase.Ready,
                                partialText = "",
                                error = message,
                                awaitingPermission =
                                    code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                            )
                        } else {
                            it
                        }
                    }
                }
            },
        )

        if (!started && _state.value.phase == ReaderPhase.Listening) {
            _state.update { it.copy(phase = ReaderPhase.Ready) }
        }
    }

    private fun handleRecognitionResult(text: String) {
        val snapshot = _state.value
        if (snapshot.phase != ReaderPhase.Listening) return
        applyTranscript(text)
    }

    /**
     * Stops the current speech/recognition before showing the manual input
     * dialog, so the engine does not keep talking over the user.
     */
    fun prepareManualInput() {
        autoListenJob?.cancel()
        asr.cancel()
        cancelSpeaking()
        val snapshot = _state.value
        _state.update { it.copy(preparingListen = false) }
        if (snapshot.phase == ReaderPhase.Speaking || snapshot.phase == ReaderPhase.Listening) {
            _state.update {
                it.copy(
                    phase = ReaderPhase.Ready,
                    partialText = "",
                    error = null,
                )
            }
        }
    }

    /**
     * Lets the user correct a bad speech-recognition result (or use the app in
     * a noisy place) by typing what they actually read.
     */
    fun submitManualTranscript(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        autoListenJob?.cancel()
        asr.cancel()
        cancelSpeaking()
        applyTranscript(trimmed)
    }

    private fun applyTranscript(text: String) {
        val snapshot = _state.value
        val sentence = snapshot.current ?: return

        hasPermission = true
        val result = TextComparer.compare(sentence.text, text)
        val updated = snapshot.sentences.toMutableList()
        updated[snapshot.index] = sentence.copy(
            accuracy = result.accuracy,
            totalWords = result.totalWords,
            correctWords = result.matchedWords,
        )

        _state.update {
            current ->
            current.copy(
                phase = ReaderPhase.Result,
                result = result,
                partialText = "",
                sentences = updated,
                error = null,
            )
        }
        markReadOnce()
        persistSession(finished = false)
    }

    private fun finishSession() {
        autoListenJob?.cancel()
        asr.cancel()
        cancelSpeaking()
        val snapshot = _state.value
        val accuracies = snapshot.sentences.mapNotNull { it.accuracy }
        val average = if (accuracies.isEmpty()) 0 else accuracies.average().roundToInt()
        _state.update {
            it.copy(
                phase = ReaderPhase.Finished,
                result = null,
                partialText = "",
                error = null,
                summary = SessionSummary(
                    averageAccuracy = average,
                    completedSentences = accuracies.size,
                    totalSentences = snapshot.sentences.size,
                ),
            )
        }
        markReadOnce()
        persistSession(finished = true)
    }

    /**
     * Stores (or refreshes) the current run in the reading history. Writes are
     * chained so the first insert completes before later updates run.
     */
    private fun persistSession(finished: Boolean) {
        val snapshot = _state.value
        val scored = snapshot.sentences.filter { it.accuracy != null }
        if (scored.isEmpty()) return
        val totalWords = scored.sumOf { it.totalWords }
        val correctWords = scored.sumOf { it.correctWords }
        val average = scored.mapNotNull { it.accuracy }.average().roundToInt()
        // Assign the row id ourselves so it is known synchronously. This makes
        // insert/update ordering safe even when a whole-article retry starts a
        // new session while the previous session's last write is still queued.
        val isNew = sessionRowId == null
        val rowId = sessionRowId ?: newSessionRowId().also { sessionRowId = it }
        val entity = ReadingSessionEntity(
            id = rowId,
            articleId = articleId,
            articleTitle = snapshot.title.ifBlank { "未命名文章" },
            startedAt = sessionStartedAt,
            finishedAt = if (finished) System.currentTimeMillis() else null,
            totalSentences = snapshot.sentences.size,
            completedSentences = scored.size,
            totalWords = totalWords,
            correctWords = correctWords,
            perfectSentences = scored.count { it.accuracy == 100 },
            averageAccuracy = average,
        )

        val previous = sessionWriteJob
        sessionWriteJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            previous?.join()
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching {
                    if (isNew) {
                        statsRepository.insertSession(entity)
                    } else {
                        statsRepository.updateSession(entity)
                    }
                }
            }
        }
    }

    private fun resetSessionTracking() {
        sessionRowId = null
        sessionStartedAt = System.currentTimeMillis()
    }

    private fun newSessionRowId(): Long =
        (UUID.randomUUID().mostSignificantBits and Long.MAX_VALUE).coerceAtLeast(1L)

    private fun cancelSpeaking() {
        currentUtteranceId = null
        tts.stop()
    }

    private fun markReadOnce() {
        if (hasMarkedRead) return
        hasMarkedRead = true
        viewModelScope.launch {
            runCatching { repository.markRead(articleId) }
        }
    }

    override fun onCleared() {
        autoListenJob?.cancel()
        asr.cancel()
        asr.destroy()
        tts.shutdown()
        super.onCleared()
    }

    class Factory(
        private val application: Application,
        private val articleId: Long,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ReaderViewModel(application, articleId) as T
    }
}
