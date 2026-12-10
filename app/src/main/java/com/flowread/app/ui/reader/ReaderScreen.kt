package com.flowread.app.ui.reader

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Celebration
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flowread.app.domain.CompareResult
import com.flowread.app.speech.TtsEngine
import com.flowread.app.ui.components.KeepScreenOn
import com.flowread.app.ui.components.MessageBanner
import com.flowread.app.ui.components.accuracyColor
import com.flowread.app.ui.theme.ChineseTranslationStyle
import com.flowread.app.ui.theme.EnglishReaderStyle
import com.flowread.app.ui.theme.MatchGreen
import com.flowread.app.ui.theme.MatchGreenDark
import com.flowread.app.ui.theme.MissRed
import com.flowread.app.ui.theme.MissRedDark

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    viewModel: ReaderViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var requestedPermission by rememberSaveable { mutableStateOf(false) }
    var editingTranslation by remember { mutableStateOf(false) }
    var translationDraft by remember { mutableStateOf("") }
    var manualInputOpen by remember { mutableStateOf(false) }
    var manualDraft by remember { mutableStateOf("") }
    var sentenceListOpen by remember { mutableStateOf(false) }

    KeepScreenOn()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.onPermissionResult(granted)
    }

    DisposableEffect(lifecycleOwner) {
        fun checkPermission() {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
            viewModel.setPermission(granted)
        }

        checkPermission()
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> checkPermission()
                Lifecycle.Event.ON_STOP -> viewModel.onHostStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.awaitingPermission) {
        if (state.awaitingPermission && !requestedPermission) {
            requestedPermission = true
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = state.title.ifBlank { "跟读" },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    val canReplay = !state.loading &&
                        !state.ttsUnavailable &&
                        state.phase != ReaderPhase.Error &&
                        state.phase != ReaderPhase.Finished
                    if (canReplay) {
                        IconButton(
                            onClick = {
                                viewModel.pauseForPicker()
                                sentenceListOpen = true
                            },
                        ) {
                            Icon(
                                Icons.Rounded.FormatListNumbered,
                                contentDescription = "跳到句子",
                            )
                        }
                        IconButton(
                            onClick = viewModel::replayCurrent,
                            enabled = state.phase != ReaderPhase.Speaking,
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = "再听一遍",
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when {
                state.loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                state.phase == ReaderPhase.Error -> {
                    ErrorContent(
                        message = state.error ?: "无法打开这篇文章",
                        onBack = onBack,
                    )
                }

                state.phase == ReaderPhase.Finished -> {
                    SummaryContent(
                        state = state,
                        onRetryWhole = viewModel::retryWholeArticle,
                        onBack = onBack,
                    )
                }

                else -> {
                    ReaderContent(
                        state = state,
                        onMicClick = viewModel::onMicClick,
                        onRetry = viewModel::retryCurrent,
                        onNext = viewModel::nextSentence,
                        onEditTranslation = {
                            translationDraft = state.current?.translation.orEmpty()
                            editingTranslation = true
                        },
                        onOpenSettings = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null),
                            )
                            context.startActivity(intent)
                        },
                        onOpenTtsSettings = {
                            runCatching {
                                context.startActivity(TtsEngine.voiceDataIntent(context))
                            }
                        },
                        onManualInput = {
                            viewModel.prepareManualInput()
                            manualDraft = state.partialText
                            manualInputOpen = true
                        },
                        onOpenSentenceList = {
                            viewModel.pauseForPicker()
                            sentenceListOpen = true
                        },
                    )
                }
            }
        }
    }

    if (editingTranslation) {
        AlertDialog(
            onDismissRequest = { editingTranslation = false },
            title = { Text("编辑中文译文") },
            text = {
                OutlinedTextField(
                    value = translationDraft,
                    onValueChange = { translationDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    placeholder = { Text("输入这一句的中文译文") },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateCurrentTranslation(translationDraft)
                        editingTranslation = false
                    },
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingTranslation = false }) {
                    Text("取消")
                }
            },
        )
    }

    if (manualInputOpen) {
        AlertDialog(
            onDismissRequest = { manualInputOpen = false },
            title = { Text("手动输入跟读内容") },
            text = {
                Column {
                    Text(
                        text = "如果语音识别不准，可以把刚才读的内容输入进来，同样会标出对错并计算准确率。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = manualDraft,
                        onValueChange = { manualDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        placeholder = { Text("输入你刚才读的英文句子") },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.submitManualTranscript(manualDraft)
                        manualInputOpen = false
                    },
                    enabled = manualDraft.isNotBlank(),
                ) {
                    Text("评分")
                }
            },
            dismissButton = {
                TextButton(onClick = { manualInputOpen = false }) {
                    Text("取消")
                }
            },
        )
    }

    if (sentenceListOpen) {
        SentencePickerDialog(
            sentences = state.sentences,
            currentIndex = state.index,
            onSelect = { index ->
                sentenceListOpen = false
                viewModel.jumpTo(index)
            },
            onDismiss = { sentenceListOpen = false },
        )
    }
}

@Composable
private fun SentencePickerDialog(
    sentences: List<ReaderSentence>,
    currentIndex: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = currentIndex.coerceIn(
            0,
            (sentences.size - 1).coerceAtLeast(0),
        ),
    )
    var number by rememberSaveable { mutableStateOf((currentIndex + 1).toString()) }
    val typed = number.toIntOrNull()
    val valid = typed != null && typed in 1..sentences.size

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("跳到句子", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "共 ${sentences.size} 句，可输入序号或上下滑动选择",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭")
                    }
                }

                Spacer(Modifier.height(12.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = number,
                        onValueChange = { value ->
                            number = value.filter { it.isDigit() }.take(7)
                        },
                        modifier = Modifier.weight(1f),
                        label = { Text("句子序号") },
                        supportingText = { Text("1 – ${sentences.size}") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Spacer(Modifier.width(12.dp))
                    Button(
                        onClick = { typed?.let { onSelect(it - 1) } },
                        enabled = valid,
                        modifier = Modifier.height(56.dp),
                    ) {
                        Text("跳转")
                    }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider()

                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f),
                ) {
                    itemsIndexed(sentences) { index, sentence ->
                        SentencePickerRow(
                            index = index,
                            sentence = sentence,
                            isCurrent = index == currentIndex,
                            onClick = { onSelect(index) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun SentencePickerRow(
    index: Int,
    sentence: ReaderSentence,
    isCurrent: Boolean,
    onClick: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "${index + 1}",
            modifier = Modifier.width(56.dp),
            style = MaterialTheme.typography.labelLarge,
            color = if (isCurrent) primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = sentence.text,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            sentence.accuracy?.let { accuracy ->
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "本句 $accuracy%",
                    style = MaterialTheme.typography.labelSmall,
                    color = accuracyColor(accuracy),
                )
            }
        }
        if (isCurrent) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = "当前",
                style = MaterialTheme.typography.labelSmall,
                color = primary,
            )
        }
    }
}

@Composable
private fun ReaderContent(
    state: ReaderUiState,
    onMicClick: () -> Unit,
    onRetry: () -> Unit,
    onNext: () -> Unit,
    onEditTranslation: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenTtsSettings: () -> Unit,
    onManualInput: () -> Unit,
    onOpenSentenceList: () -> Unit,
) {
    val sentence = state.current ?: return
    val dark = isSystemInDarkTheme()
    val green = if (dark) MatchGreenDark else MatchGreen
    val red = if (dark) MissRedDark else MissRed
    val neutral = MaterialTheme.colorScheme.onSurface
    val isLast = state.index >= state.sentences.lastIndex

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
    ) {
        LinearProgressIndicator(
            progress = { state.progress },
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp)),
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )

        Spacer(Modifier.height(10.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onOpenSentenceList)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Text(
                    text = "第 ${state.index + 1} 句 / 共 ${state.sentences.size} 句",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                    Icons.Rounded.ChevronRight,
                    contentDescription = "跳到句子",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.weight(1f))
            PhaseBadge(state.phase, state.preparingListen)
        }

        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
        ) {
            SentenceCard(
                sentence = sentence,
                result = state.result,
                green = green,
                red = red,
                neutral = neutral,
                onEditTranslation = onEditTranslation,
            )

            Spacer(Modifier.height(12.dp))

            when (state.phase) {
                ReaderPhase.Listening -> LiveTranscript(state.partialText)

                ReaderPhase.Result -> {
                    state.result?.let { result ->
                        ResultCard(result = result)
                    }
                }

                else -> {
                    Text(
                        text = when {
                            state.phase == ReaderPhase.Speaking ->
                                "正在朗读… 点击话筒可以立即开始跟读"

                            state.preparingListen ->
                                "准备录音…即将开始，也可以点话筒立即跟读"

                            state.replayOnly -> "已播放完成，点击下方话筒开始跟读"
                            state.ttsUnavailable -> "无法自动朗读，请看着上面的句子直接跟读"
                            state.autoMic -> "朗读结束后会自动开始录音"
                            else -> "点击下方话筒开始跟读"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            if (state.ttsUnavailable && state.error == null) {
                Spacer(Modifier.height(12.dp))
                MessageBanner(
                    message = if (state.ttsNeedsVoiceData) {
                        "未检测到英语语音数据，安装后即可自动朗读；也可以直接点话筒跟读"
                    } else {
                        "系统朗读暂不可用，可以直接点话筒跟读"
                    },
                    isError = false,
                    actionLabel = "语音设置",
                    onAction = onOpenTtsSettings,
                )
            }

            state.error?.let { message ->
                Spacer(Modifier.height(12.dp))
                MessageBanner(
                    message = message,
                    actionLabel = if (message.contains("权限")) "去设置" else null,
                    onAction = if (message.contains("权限")) onOpenSettings else null,
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (state.phase == ReaderPhase.Result) {
            ResultActions(
                isLast = isLast,
                onRetry = onRetry,
                onNext = onNext,
            )
            Spacer(Modifier.height(16.dp))
        } else {
            MicControls(
                state = state,
                onMicClick = onMicClick,
                onManualInput = onManualInput,
            )
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
private fun SentenceCard(
    sentence: ReaderSentence,
    result: CompareResult?,
    green: Color,
    red: Color,
    neutral: Color,
    onEditTranslation: () -> Unit,
) {
    val annotated = remember(sentence.text, result, green, red, neutral) {
        buildAnnotatedString {
            if (result == null || result.tokens.isEmpty()) {
                append(sentence.text)
            } else {
                result.tokens.forEachIndexed { index, token ->
                    if (index > 0) append(" ")
                    when {
                        !token.isWord -> withStyle(
                            SpanStyle(color = neutral.copy(alpha = 0.65f)),
                        ) {
                            append(token.raw)
                        }

                        token.matched -> withStyle(
                            SpanStyle(color = green, fontWeight = FontWeight.Medium),
                        ) {
                            append(token.raw)
                        }

                        else -> withStyle(
                            SpanStyle(color = red, fontWeight = FontWeight.SemiBold),
                        ) {
                            append(token.raw)
                        }
                    }
                }
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "ENGLISH",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                letterSpacing = 1.5.sp,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = annotated,
                style = EnglishReaderStyle,
                color = neutral,
            )
            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onEditTranslation)
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "中文译文",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.tertiary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = sentence.translation.ifBlank { "点击添加中文译文" },
                        style = ChineseTranslationStyle,
                        color = if (sentence.translation.isBlank()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = "编辑译文",
                    modifier = Modifier
                        .padding(top = 18.dp, start = 8.dp)
                        .size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LiveTranscript(partialText: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "正在聆听",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = partialText.ifBlank { "请朗读上面的英文句子…" },
                style = MaterialTheme.typography.titleMedium,
                fontStyle = if (partialText.isBlank()) FontStyle.Normal else FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
private fun ResultCard(result: CompareResult) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AccuracyRing(accuracy = result.accuracy, size = 72.dp)
            Spacer(Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "本句准确率",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "${result.matchedWords} / ${result.totalWords} 个单词读对" +
                        if (result.isPerfect) " · 很棒！" else "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (result.recognizedText.isNotBlank() && !result.isPerfect) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "识别：${result.recognizedText}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun AccuracyRing(
    accuracy: Int,
    size: androidx.compose.ui.unit.Dp,
    strokeWidth: androidx.compose.ui.unit.Dp = 7.dp,
) {
    val color = accuracyColor(accuracy)
    Box(
        modifier = Modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(
            progress = { accuracy / 100f },
            modifier = Modifier.fillMaxSize(),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            strokeWidth = strokeWidth,
        )
        Text(
            text = "$accuracy%",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color,
        )
    }
}

@Composable
private fun ResultActions(
    isLast: Boolean,
    onRetry: () -> Unit,
    onNext: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedButton(
            onClick = onRetry,
            modifier = Modifier
                .weight(1f)
                .height(52.dp),
        ) {
            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("重读")
        }
        Button(
            onClick = onNext,
            modifier = Modifier
                .weight(1f)
                .height(52.dp),
        ) {
            Text(if (isLast) "完成" else "下一句")
            Spacer(Modifier.width(6.dp))
            Icon(
                if (isLast) Icons.Rounded.CheckCircle else Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun MicControls(
    state: ReaderUiState,
    onMicClick: () -> Unit,
    onManualInput: () -> Unit,
) {
    val listening = state.phase == ReaderPhase.Listening
    val pulse = if (listening) {
        val transition = rememberInfiniteTransition(label = "mic-pulse")
        transition.animateFloat(
            initialValue = 1f,
            targetValue = 1.22f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "pulse-scale",
        ).value
    } else {
        1f
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = when (state.phase) {
                ReaderPhase.Speaking -> "正在朗读"
                ReaderPhase.Listening -> "正在聆听"
                else -> when {
                    state.preparingListen -> "准备录音"
                    state.ttsUnavailable -> "手动跟读"
                    state.autoMic -> "自动跟读"
                    else -> "手动跟读"
                }
            },
            style = MaterialTheme.typography.labelMedium,
            color = if (listening) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Spacer(Modifier.height(8.dp))

        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(112.dp)) {
            if (listening) {
                Box(
                    modifier = Modifier
                        .size(82.dp)
                        .graphicsLayer {
                            scaleX = pulse
                            scaleY = pulse
                            alpha = 0.18f
                        }
                        .background(MaterialTheme.colorScheme.error, CircleShape),
                )
            }
            FloatingActionButton(
                onClick = onMicClick,
                modifier = Modifier.size(78.dp),
                shape = CircleShape,
                containerColor = if (listening) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
                contentColor = if (listening) {
                    MaterialTheme.colorScheme.onError
                } else {
                    MaterialTheme.colorScheme.onPrimary
                },
            ) {
                Icon(
                    imageVector = if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                    contentDescription = if (listening) "停止录音" else "开始跟读",
                    modifier = Modifier.size(34.dp),
                )
            }
        }

        Text(
            text = when (state.phase) {
                ReaderPhase.Listening -> "停顿 5 秒自动比对 · 点击立即结束"
                ReaderPhase.Speaking -> "点击话筒可立即跟读"
                else -> when {
                    state.preparingListen -> "马上开始录音，点话筒可立即开始"
                    state.replayOnly -> "已播放完成，点击话筒开始跟读"
                    state.ttsUnavailable -> "点击话筒开始跟读"
                    state.autoMic -> "朗读结束后自动开始录音"
                    else -> "点击话筒开始跟读"
                }
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        TextButton(
            onClick = onManualInput,
            modifier = Modifier.padding(top = 2.dp),
        ) {
            Text("识别不准？手动输入")
        }
    }
}

@Composable
private fun PhaseBadge(phase: ReaderPhase, preparing: Boolean) {
    val (label, color) = when {
        preparing && phase == ReaderPhase.Ready ->
            "准备录音" to MaterialTheme.colorScheme.error

        phase == ReaderPhase.Speaking -> "朗读中" to MaterialTheme.colorScheme.primary
        phase == ReaderPhase.Listening -> "录音中" to MaterialTheme.colorScheme.error
        phase == ReaderPhase.Result -> "已评分" to MaterialTheme.colorScheme.tertiary
        phase == ReaderPhase.Ready -> "准备跟读" to MaterialTheme.colorScheme.onSurfaceVariant
        else -> "" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    if (label.isBlank()) return
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.12f),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun SummaryContent(
    state: ReaderUiState,
    onRetryWhole: () -> Unit,
    onBack: () -> Unit,
) {
    val summary = state.summary ?: return
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(40.dp))
        Icon(
            Icons.Rounded.Celebration,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.tertiary,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "本篇完成",
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = state.title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(24.dp))
        AccuracyRing(
            accuracy = summary.averageAccuracy,
            size = 132.dp,
            strokeWidth = 10.dp,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "平均准确率 · 完成 ${summary.completedSentences}/${summary.totalSentences} 句",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.weight(1f))
        Button(
            onClick = onRetryWhole,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(6.dp))
            Text("再读整篇")
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onBack,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
        ) {
            Text("返回文章列表")
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ErrorContent(
    message: String,
    onBack: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            Icons.AutoMirrored.Rounded.VolumeUp,
            contentDescription = null,
            modifier = Modifier.size(56.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onBack) {
            Text("返回")
        }
    }
}
