package com.flowread.app.ui.reader

import android.app.Application
import android.os.SystemClock
import android.speech.SpeechRecognizer
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.flowread.app.articleRepository
import com.flowread.app.data.db.ReadingSessionEntity
import com.flowread.app.domain.CompareResult
import com.flowread.app.domain.SilenceTracker
import com.flowread.app.domain.TextComparer
import com.flowread.app.domain.TranscriptMerger
import com.flowread.app.domain.resumeIndex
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
    private var positionWriteJob: Job? = null
    private var listenWatchdogJob: Job? = null
    private var listenRestartJob: Job? = null
    private var listeningToken = 0
    private val silenceTracker = SilenceTracker(AsrEngine.SILENCE_TIMEOUT_MS)
    private var accumulatedTranscript = ""
    private var latestPartial = ""
    private var finishingListen = false
    private var restartCount = 0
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
            val startIndex = resumeIndex(article.article.lastPosition, sentences.size)

            _state.update {
                it.copy(
                    loading = false,
                    title = article.article.title,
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

            ReaderPhase.Listening -> requestFinalTranscript(listeningToken)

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
                partialText = "",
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
                partialText = "",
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
                partialText = "",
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
                partialText = "",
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
            val idle = it.phase == ReaderPhase.Speaking || it.phase == ReaderPhase.Listening
            it.copy(
                preparingListen = false,
                phase = if (idle) ReaderPhase.Ready else it.phase,
                partialText = if (idle) "" else it.partialText,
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
        cancelListenSession()
        val token = ++listeningToken
        silenceTracker.reset(SystemClock.elapsedRealtime())
        restartCount = 0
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

        val listener = buildAsrListener(token)
        if (asr.start(listener)) {
            startListenWatchdog(token)
        } else if (_state.value.phase == ReaderPhase.Listening) {
            _state.update { it.copy(phase = ReaderPhase.Ready) }
        }
    }

    /**
     * The recognizer has its own endpointing, but not every engine honours the
     * silence extras. This watchdog mirrors the 5s rule in-app: as long as any
     * voice is heard (RMS or partial transcript), the deadline keeps moving;
     * only five seconds of real silence close the microphone.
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
                if (silenceTracker.shouldStop(SystemClock.elapsedRealtime())) {
                    // Five seconds of real silence: ask the recognizer for its
                    // final transcript. The fallback covers engines that never
                    // answer the stop call.
                    requestFinalTranscript(token)
                    return@launch
                }
            }
        }
    }

    private fun stopListenWatchdog() {
        listenWatchdogJob?.cancel()
        listenWatchdogJob = null
    }

    /** The user tapped stop, or the silence watchdog fired. */
    private fun requestFinalTranscript(token: Int) {
        if (finishingListen) return
        finishingListen = true
        stopListenWatchdog()
        listenRestartJob?.cancel()
        listenRestartJob = null
        if (asr.isListening) {
            // A graceful stop still returns the final transcript of
            // everything the reader said, unlike cancel().
            asr.stop()
            listenRestartJob = viewModelScope.launch {
                delay(STOP_FALLBACK_MS)
                if (token == listeningToken && _state.value.phase == ReaderPhase.Listening) {
                    finishListening(heardSoFar())
                }
            }
        } else {
            // The engine already closed its session and a restart was pending.
            finishListening(heardSoFar())
        }
    }

    /**
     * One listener per recognition session. If the engine finalizes on its own
     * while the reader is merely pausing, [handleFinalChunk] restarts it and
     * keeps the same token, so a pause never ends the read.
     *
     * `onBeginningOfSpeech` is deliberately ignored as voice evidence: some
     * offline engines (Soda) report it on room noise. Partial results and RMS
     * above [VOICE_RMS_DB] are the reliable signals.
     */
    private fun buildAsrListener(token: Int) = object : AsrEngine.Listener {
        override fun onReadyForSpeech() = Unit

        override fun onRmsChanged(rms: Float) {
            // Audible speech pushes the silence deadline forward, so the
            // watchdog never cuts the reader off mid-sentence.
            if (token == listeningToken && rms > VOICE_RMS_DB) {
                silenceTracker.onVoice(SystemClock.elapsedRealtime())
            }
        }

        override fun onPartial(text: String) {
            if (token != listeningToken) return
            silenceTracker.onVoice(SystemClock.elapsedRealtime())
            latestPartial = text
            _state.update {
                if (it.phase == ReaderPhase.Listening) it.copy(partialText = text) else it
            }
        }

        override fun onFinal(text: String) = handleFinalChunk(token, text)

        override fun onError(message: String, code: Int) = handleAsrError(token, message, code)
    }

    private fun heardSoFar(tail: String = ""): String {
        val session = TranscriptMerger.merge(latestPartial, tail)
        return TranscriptMerger.combine(
            accumulatedTranscript,
            session,
            _state.value.current?.text.orEmpty(),
        )
    }

    private fun handleFinalChunk(token: Int, text: String) {
        if (token != listeningToken || _state.value.phase != ReaderPhase.Listening) return

        val merged = heardSoFar(text)
        if (finishingListen || silenceTracker.shouldStop(SystemClock.elapsedRealtime())) {
            // Five seconds of silence have passed (or the user asked to stop):
            // this is the end of the read.
            finishListening(merged)
            return
        }

        // The engine closed the mic after its own short pause. Keep what was
        // heard and reopen it, so the reader can carry on mid-sentence.
        accumulatedTranscript = merged
        latestPartial = ""
        _state.update {
            if (it.phase == ReaderPhase.Listening) it.copy(partialText = merged) else it
        }
        restartRecognizer(token)
    }

    private fun handleAsrError(token: Int, message: String, code: Int) {
        if (token != listeningToken || _state.value.phase != ReaderPhase.Listening) return
        if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) hasPermission = false

        val recoverable =
            code == SpeechRecognizer.ERROR_NO_MATCH ||
                code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                code == SpeechRecognizer.ERROR_CLIENT ||
                code == SpeechRecognizer.ERROR_AUDIO ||
                code == SpeechRecognizer.ERROR_RECOGNIZER_BUSY
        if (
            recoverable &&
            !finishingListen &&
            !silenceTracker.shouldStop(SystemClock.elapsedRealtime()) &&
            restartCount < MAX_LISTEN_RESTARTS
        ) {
            // A transient engine hiccup, not the end of the read: keep going.
            restartRecognizer(token)
            return
        }

        if (finishingListen || accumulatedTranscript.isNotBlank() || latestPartial.isNotBlank()) {
            // Preserve what the reader already said instead of discarding the
            // whole attempt because the last segment failed.
            finishListening(heardSoFar())
            return
        }

        _state.update {
            if (it.phase == ReaderPhase.Listening) {
                it.copy(
                    phase = ReaderPhase.Ready,
                    partialText = "",
                    error = message,
                    awaitingPermission = code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                )
            } else {
                it
            }
        }
    }

    private fun restartRecognizer(token: Int) {
        restartCount++
        listenRestartJob?.cancel()
        listenRestartJob = viewModelScope.launch {
            // Give the speech service a moment to release the old session;
            // starting while it is still closing returns ERROR_RECOGNIZER_BUSY.
            delay(RESTART_DELAY_MS)
            if (
                token != listeningToken ||
                _state.value.phase != ReaderPhase.Listening ||
                finishingListen
            ) {
                return@launch
            }
            if (!asr.start(buildAsrListener(token))) {
                finishListening(heardSoFar())
            }
        }
    }

    private fun finishListening(raw: String) {
        finishingListen = true
        listenRestartJob?.cancel()
        listenRestartJob = null
        stopListenWatchdog()
        // Release the mic even if the engine ignored stopListening().
        asr.cancel()
        val text = raw.trim()
        accumulatedTranscript = ""
        latestPartial = ""
        if (text.isEmpty()) {
            _state.update {
                if (it.phase == ReaderPhase.Listening) {
                    it.copy(
                        phase = ReaderPhase.Ready,
                        partialText = "",
                        error = "没有听清，请再试一次",
                    )
                } else {
                    it
                }
            }
            return
        }
        applyTranscript(text)
    }

    /**
     * Invalidates any in-flight session and clears its transcript. The next
     * listening session gets a fresh token, so late callbacks are ignored.
     */
    private fun cancelListenSession() {
        listenRestartJob?.cancel()
        listenRestartJob = null
        stopListenWatchdog()
        listeningToken++
        finishingListen = false
        accumulatedTranscript = ""
        latestPartial = ""
        asr.cancel()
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
                partialText = "",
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
        asr.destroy()
        tts.shutdown()
        super.onCleared()
    }

    private companion object {
        /**
         * `onRmsChanged` values above this are treated as audible speech.
         * Room noise sits well below 1 dB (0.04–0.6 on the test device),
         * while normal reading peaks around 3–10 dB.
         */
        const val VOICE_RMS_DB = 1.0f

        const val WATCHDOG_TICK_MS = 200L

        /** Pause before reopening the mic after the engine closed it early. */
        const val RESTART_DELAY_MS = 250L

        /**
         * How many times a sentence may be stitched back together. A single
         * sentence needs only a handful; the cap stops a misbehaving engine
         * from looping forever.
         */
        const val MAX_LISTEN_RESTARTS = 40

        /** If the recognizer ignores stopListening(), score what we have. */
        const val STOP_FALLBACK_MS = 1_500L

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
