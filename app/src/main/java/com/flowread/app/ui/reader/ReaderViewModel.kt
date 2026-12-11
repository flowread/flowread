package com.flowread.app.ui.reader

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.flowread.app.articleRepository
import com.flowread.app.data.db.ReadingSessionEntity
import com.flowread.app.domain.CompareResult
import com.flowread.app.domain.PcmAudio
import com.flowread.app.domain.SilenceTracker
import com.flowread.app.domain.TextComparer
import com.flowread.app.domain.resumeIndex
import com.flowread.app.readingStatsRepository
import com.flowread.app.settingsRepository
import com.flowread.app.speech.OfflineAsr
import com.flowread.app.speech.TtsEngine
import com.flowread.app.speech.VoiceRecorder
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
import kotlinx.coroutines.isActive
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
    Recognizing,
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
    val micLevel: Float = 0f,
    val error: String? = null,
    val autoMic: Boolean = true,
    val speechRate: Float = 0.95f,
    val awaitingPermission: Boolean = false,
    val ttsUnavailable: Boolean = false,
    val ttsNeedsVoiceData: Boolean = false,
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
    private val asr = OfflineAsr(application)
    private val recorder = VoiceRecorder()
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
    private var positionWriteJob: Job? = null
    private var listenWatchdogJob: Job? = null
    private var recognitionJob: Job? = null
    private var asrPrepareJob: Job? = null
    private var asrError: String? = null
    private var listeningToken = 0
    private val silenceTracker = SilenceTracker(SILENCE_TIMEOUT_MS)
    private var recordingStartedAt = 0L
    private var finishingListen = false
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
            val article = repository.getReadingArticle(articleId)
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
                .map { ReaderSentence(id = it.id, text = it.text, translation = it.translation) }
            val startIndex = resumeIndex(article.meta.lastPosition, sentences.size)

            _state.update {
                it.copy(
                    loading = false,
                    title = article.meta.title,
                    sentences = sentences,
                    index = startIndex,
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

        // The offline model lives in assets; copying and loading it takes a
        // moment, so warm it up while the first sentence is read aloud.
        asrPrepareJob = viewModelScope.launch(Dispatchers.IO) {
            runCatching { asr.prepare() }
                .onFailure { error ->
                    asrError = error.message ?: "离线识别模型加载失败"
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

            ReaderPhase.Listening -> finishRecording(listeningToken)

            ReaderPhase.Ready, ReaderPhase.Result -> startListening()
            else -> Unit
        }
    }

    fun retryCurrent() {
        val snapshot = _state.value
        val sentence = snapshot.current ?: return
        autoListenJob?.cancel()
        cancelListenSession()
        cancelSpeaking()
        val updated = snapshot.sentences.toMutableList()
        updated[snapshot.index] = sentence.copy(accuracy = null)
        _state.update {
            it.copy(
                sentences = updated,
                result = null,
                error = null,
                phase = ReaderPhase.Ready,
                preparingListen = false,
            )
        }
        persistPosition(snapshot.index)
        speakCurrent()
    }

    /** Replays the current sentence without scoring or advancing. */
    fun replayCurrent() {
        val phase = _state.value.phase
        if (phase == ReaderPhase.Loading || phase == ReaderPhase.Finished || phase == ReaderPhase.Error) {
            return
        }
        autoListenJob?.cancel()
        cancelListenSession()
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
        cancelListenSession()
        cancelSpeaking()
        _state.update {
            it.copy(
                index = snapshot.index + 1,
                phase = ReaderPhase.Ready,
                result = null,
                micLevel = 0f,
                error = null,
                preparingListen = false,
            )
        }
        persistPosition(snapshot.index + 1)
        speakCurrent()
    }

    /** Jumps to any sentence and starts reading from there. */
    fun jumpTo(index: Int) {
        val snapshot = _state.value
        if (snapshot.sentences.isEmpty()) return
        if (snapshot.loading || snapshot.phase == ReaderPhase.Error) return
        val target = resumeIndex(index, snapshot.sentences.size)
        autoListenJob?.cancel()
        cancelListenSession()
        cancelSpeaking()
        _state.update {
            it.copy(
                index = target,
                phase = ReaderPhase.Ready,
                result = null,
                micLevel = 0f,
                error = null,
                preparingListen = false,
            )
        }
        persistPosition(target)
        speakCurrent()
    }

    fun retryWholeArticle() {
        autoListenJob?.cancel()
        cancelListenSession()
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
                micLevel = 0f,
                error = null,
                summary = null,
                preparingListen = false,
            )
        }
        persistPosition(0)
        speakCurrent()
    }

    /**
     * Stops speech/recognition while the sentence picker is open, so the mic is
     * not left running behind the dialog.
     */
    fun pauseForPicker() {
        autoListenJob?.cancel()
        cancelListenSession()
        cancelSpeaking()
        _state.update {
            val idle = it.phase == ReaderPhase.Speaking ||
                it.phase == ReaderPhase.Listening ||
                it.phase == ReaderPhase.Recognizing
            it.copy(
                preparingListen = false,
                phase = if (idle) ReaderPhase.Ready else it.phase,
                micLevel = 0f,
            )
        }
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
        cancelListenSession()
        cancelSpeaking()
        persistPosition(currentResumeIndex())
        val phase = _state.value.phase
        val active = phase == ReaderPhase.Speaking ||
            phase == ReaderPhase.Listening ||
            phase == ReaderPhase.Recognizing
        _state.update {
            it.copy(
                preparingListen = false,
                phase = if (active) ReaderPhase.Ready else it.phase,
                micLevel = 0f,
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
                micLevel = 0f,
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
        val deadline = SystemClock.elapsedRealtime() + 5_000
        while (audioManager.isMusicActive && SystemClock.elapsedRealtime() < deadline) {
            delay(20)
        }
        // The recognizer is shared with other audio apps: give the speaker's
        // last buffer a moment to drain before opening the mic.
        delay(TTS_TAIL_MS)
    }

    private fun startListening() {
        val snapshot = _state.value
        if (snapshot.phase == ReaderPhase.Listening || snapshot.phase == ReaderPhase.Recognizing) return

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

        autoListenJob?.cancel()
        cancelSpeaking()
        cancelListenSession()
        val token = ++listeningToken
        val now = SystemClock.elapsedRealtime()
        silenceTracker.reset(now)
        recordingStartedAt = now
        _state.update {
            it.copy(
                phase = ReaderPhase.Listening,
                micLevel = 0f,
                result = null,
                error = null,
                awaitingPermission = false,
                replayOnly = false,
                preparingListen = false,
            )
        }

        val failure = recorder.start { db -> onRecordedLevel(token, db) }
        if (failure != null) {
            _state.update {
                it.copy(phase = ReaderPhase.Ready, micLevel = 0f, error = failure)
            }
            return
        }
        startListenWatchdog(token)
    }

    /** Called on the recorder thread: only the level meter and silence clock. */
    private fun onRecordedLevel(token: Int, db: Float) {
        if (token != listeningToken) return
        if (db > VOICE_DB) silenceTracker.onVoice(SystemClock.elapsedRealtime())
        val level = ((db + 60f) / 60f).coerceIn(0f, 1f)
        _state.update {
            if (it.phase == ReaderPhase.Listening) it.copy(micLevel = level) else it
        }
    }

    /**
     * No speech engine is running while the reader talks, so only the app's own
     * rule can end a recording: the user taps stop, five seconds of real silence
     * pass, or the clip reaches the safety limit.
     */
    private fun startListenWatchdog(token: Int) {
        listenWatchdogJob?.cancel()
        listenWatchdogJob = viewModelScope.launch {
            while (isActive) {
                delay(WATCHDOG_TICK_MS)
                if (
                    token != listeningToken ||
                    _state.value.phase != ReaderPhase.Listening
                ) {
                    return@launch
                }
                val now = SystemClock.elapsedRealtime()
                if (
                    silenceTracker.shouldStop(now) ||
                    now - recordingStartedAt >= MAX_RECORDING_MS
                ) {
                    finishRecording(token)
                    return@launch
                }
            }
        }
    }

    private fun stopListenWatchdog() {
        listenWatchdogJob?.cancel()
        listenWatchdogJob = null
    }

    /**
     * The user tapped stop, or five seconds of real silence elapsed. Everything
     * captured since the mic opened is handed to the recognizer in one piece,
     * so an engine pause can never truncate a long sentence again.
     */
    private fun finishRecording(token: Int) {
        if (token != listeningToken || _state.value.phase != ReaderPhase.Listening) return
        if (finishingListen) return
        finishingListen = true
        stopListenWatchdog()

        _state.update {
            if (it.phase == ReaderPhase.Listening) {
                it.copy(phase = ReaderPhase.Recognizing, micLevel = 0f, error = null)
            } else {
                it
            }
        }

        recognitionJob?.cancel()
        recognitionJob = viewModelScope.launch {
            // Releasing the mic can block for a moment; keep the UI responsive.
            val samples = withContext(Dispatchers.IO) { recorder.stop() }
            if (token != listeningToken) return@launch

            if (PcmAudio.durationMs(samples.size) < MIN_RECORDING_MS) {
                finishRecognition(token, text = "", noSpeech = true)
                return@launch
            }

            asrPrepareJob?.join()
            val prepareError = asrError
            if (prepareError != null) {
                finishRecognition(token, text = null, error = prepareError)
                return@launch
            }

            val result = withContext(Dispatchers.Default) {
                runCatching { asr.transcribe(samples) }
            }
            if (token != listeningToken) return@launch
            result.fold(
                onSuccess = { finishRecognition(token, it) },
                onFailure = {
                    finishRecognition(
                        token,
                        text = null,
                        error = it.message ?: "识别失败，请再试一次",
                    )
                },
            )
        }
    }

    private fun finishRecognition(
        token: Int,
        text: String?,
        noSpeech: Boolean = false,
        error: String? = null,
    ) {
        if (token != listeningToken) return
        finishingListen = false
        stopListenWatchdog()
        val value = text?.trim().orEmpty()
        when {
            error != null -> _state.update {
                it.copy(phase = ReaderPhase.Ready, micLevel = 0f, error = error)
            }

            noSpeech || value.isEmpty() -> _state.update {
                it.copy(
                    phase = ReaderPhase.Ready,
                    micLevel = 0f,
                    error = "没有听清，请再试一次",
                )
            }

            else -> applyTranscript(value)
        }
    }

    /**
     * Invalidates any in-flight recording or recognition. The next session gets
     * a fresh token, so late results are ignored and the mic is always released.
     */
    private fun cancelListenSession() {
        listenWatchdogJob?.cancel()
        listenWatchdogJob = null
        recognitionJob?.cancel()
        recognitionJob = null
        listeningToken++
        finishingListen = false
        recorder.cancel()
        _state.update { if (it.micLevel == 0f) it else it.copy(micLevel = 0f) }
    }

    /**
     * Stops the current speech/recognition before showing the manual input
     * dialog, so the engine does not keep talking over the user.
     */
    fun prepareManualInput() {
        autoListenJob?.cancel()
        cancelListenSession()
        cancelSpeaking()
        val snapshot = _state.value
        _state.update { it.copy(preparingListen = false) }
        if (snapshot.phase == ReaderPhase.Speaking ||
            snapshot.phase == ReaderPhase.Listening ||
            snapshot.phase == ReaderPhase.Recognizing
        ) {
            _state.update {
                it.copy(
                    phase = ReaderPhase.Ready,
                    micLevel = 0f,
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
        cancelListenSession()
        cancelSpeaking()
        applyTranscript(trimmed)
    }

    private fun applyTranscript(text: String) {
        stopListenWatchdog()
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
                micLevel = 0f,
                sentences = updated,
                error = null,
            )
        }
        markReadOnce()
        persistSession(finished = false)
        persistPosition(resumeIndexAfterScore(snapshot))
    }

    private fun finishSession() {
        autoListenJob?.cancel()
        cancelListenSession()
        cancelSpeaking()
        val snapshot = _state.value
        val accuracies = snapshot.sentences.mapNotNull { it.accuracy }
        val average = if (accuracies.isEmpty()) 0 else accuracies.average().roundToInt()
        _state.update {
            it.copy(
                phase = ReaderPhase.Finished,
                result = null,
                micLevel = 0f,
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
        persistPosition(0)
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

    /**
     * Remembers where to resume. Writes are chained so a quick sequence of
     * jumps cannot land in the database out of order.
     */
    private fun persistPosition(index: Int) {
        if (_state.value.sentences.isEmpty()) return
        val previous = positionWriteJob
        positionWriteJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            previous?.join()
            withContext(NonCancellable + Dispatchers.IO) {
                runCatching { repository.updatePosition(articleId, index.coerceAtLeast(0)) }
            }
        }
    }

    /** After scoring, reading continues with the next sentence. */
    private fun resumeIndexAfterScore(snapshot: ReaderUiState): Int =
        resumeIndex(snapshot.index + 1, snapshot.sentences.size)

    private fun currentResumeIndex(): Int {
        val snapshot = _state.value
        return when (snapshot.phase) {
            ReaderPhase.Result -> resumeIndexAfterScore(snapshot)
            // A finished article starts from the top next time.
            ReaderPhase.Finished -> 0
            else -> snapshot.index
        }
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
        cancelListenSession()
        asr.close()
        tts.shutdown()
        super.onCleared()
    }

    private companion object {
        /** How long the reader may stay quiet before the clip is finalized. */
        const val SILENCE_TIMEOUT_MS = 5_000L

        /** Levels above this (dBFS) count as speech for the silence rule. */
        const val VOICE_DB = -45f

        const val WATCHDOG_TICK_MS = 150L

        /** A tap can leave a few milliseconds of audio; ignore those clips. */
        const val MIN_RECORDING_MS = 300L

        /** Safety cap so a forgotten mic cannot buffer forever. */
        const val MAX_RECORDING_MS = 90_000L

        /** Let the last TTS buffer drain before opening the mic. */
        const val TTS_TAIL_MS = 350L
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
