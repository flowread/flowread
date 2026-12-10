package com.flowread.app.ui.editor

import android.content.ClipboardManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.flowread.app.data.TextFileReader
import com.flowread.app.ui.components.MessageBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    onSaved: (Long) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val (name, size) = withContext(Dispatchers.IO) {
                TextFileReader.queryDisplayName(context, uri) to
                    TextFileReader.querySize(context, uri)
            }
            val suggestedTitle = name
                ?.substringBeforeLast('.')
                ?.replace('_', ' ')
                ?.trim()
                ?.takeIf { it.isNotBlank() }

            // A multi-megabyte string inside a text field makes Compose run out
            // of memory. Large books go straight to the background importer.
            if (size != null && size > EditorLimits.MAX_BYTES) {
                viewModel.importLargeFile(uri, name)
                return@launch
            }

            val text = runCatching {
                withContext(Dispatchers.IO) { TextFileReader.read(context, uri) }
            }.getOrElse { error ->
                Toast.makeText(
                    context,
                    error.message ?: "读取文件失败",
                    Toast.LENGTH_LONG,
                ).show()
                return@launch
            }
            if (text.isBlank()) {
                Toast.makeText(context, "文件为空", Toast.LENGTH_SHORT).show()
                return@launch
            }
            if (text.length > EditorLimits.MAX_CHARS) {
                viewModel.importLargeText(text, name)
                return@launch
            }
            viewModel.onImportedText(text, suggestedTitle)
            Toast.makeText(context, "已导入 ${text.length} 个字符", Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(state.savedArticleId) {
        val savedId = state.savedArticleId ?: return@LaunchedEffect
        state.savedWarning?.let { warning ->
            Toast.makeText(context, warning, Toast.LENGTH_LONG).show()
        }
        viewModel.consumeSaved()
        onSaved(savedId)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (state.editing) "编辑文章" else "导入文章")
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(
                        onClick = viewModel::save,
                        enabled = !state.saving && !state.loading && !state.tooLarge,
                    ) {
                        if (state.saving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (state.saving) "处理中" else "保存")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        if (state.loading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            OutlinedTextField(
                value = state.title,
                onValueChange = viewModel::onTitleChange,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("标题（可选）") },
                placeholder = { Text("留空则自动取第一句") },
                singleLine = true,
                enabled = !state.saving,
            )

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        filePicker.launch(arrayOf("text/plain", "text/*", "application/octet-stream"))
                    },
                    enabled = !state.saving,
                ) {
                    Icon(
                        Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("从文件导入")
                }
                OutlinedButton(
                    onClick = {
                        val clipboard = context.getSystemService(ClipboardManager::class.java)
                        val text = clipboard?.primaryClip
                            ?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)
                            ?.coerceToText(context)
                            ?.toString()
                            .orEmpty()
                        if (text.isBlank()) {
                            Toast.makeText(context, "剪贴板里没有文本", Toast.LENGTH_SHORT).show()
                        } else if (text.length > EditorLimits.MAX_CHARS) {
                            // Same limit as the text field: a huge paste goes
                            // through the background importer instead of Compose.
                            viewModel.importLargeText(text, null)
                        } else {
                            viewModel.onImportedText(text, null)
                            Toast.makeText(context, "已粘贴", Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = !state.saving,
                ) {
                    Icon(
                        Icons.Rounded.ContentPaste,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("粘贴")
                }
            }

            Spacer(Modifier.height(14.dp))

            OutlinedTextField(
                value = state.content,
                onValueChange = viewModel::onContentChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 320.dp),
                label = { Text("英文文章") },
                placeholder = { Text("在这里粘贴或导入英文文章…") },
                enabled = !state.saving,
                textStyle = MaterialTheme.typography.bodyLarge,
            )

            Spacer(Modifier.height(10.dp))
            Text(
                text = "支持 .txt 文本。保存时会自动按句拆分，并调用端上翻译生成中文译文（首次使用需下载约 30 MB 模型）。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "${state.content.length} 个字符",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            state.progress?.let { progress ->
                Spacer(Modifier.height(14.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = when {
                                    progress.label.isNotBlank() -> progress.label
                                    progress.downloadingModel ->
                                        "首次使用，正在下载中英翻译模型（约 30 MB）…"

                                    else -> "正在生成译文 ${progress.done}/${progress.total}…"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        if (progress.downloadingModel) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(
                                progress = {
                                    if (progress.total == 0) {
                                        0f
                                    } else {
                                        progress.done.toFloat() / progress.total
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            state.error?.let { error ->
                Spacer(Modifier.height(12.dp))
                MessageBanner(message = error)
            }

            Spacer(Modifier.height(28.dp))
        }
    }

    val activeProgress = state.progress
    if (state.saving && activeProgress != null) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(if (state.editing) "正在保存" else "正在导入") },
            text = {
                Column {
                    Text(
                        text = when {
                            activeProgress.label.isNotBlank() -> activeProgress.label
                            activeProgress.downloadingModel ->
                                "首次使用，正在下载中英翻译模型（约 30 MB）…"

                            else -> "正在生成译文 ${activeProgress.done}/${activeProgress.total}…"
                        },
                    )
                    Spacer(Modifier.height(12.dp))
                    if (activeProgress.total > 0 && !activeProgress.downloadingModel) {
                        LinearProgressIndicator(
                            progress = {
                                activeProgress.done.toFloat() / activeProgress.total
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            },
            confirmButton = {},
        )
    }
}
