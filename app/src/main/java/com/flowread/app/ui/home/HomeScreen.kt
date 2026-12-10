package com.flowread.app.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.flowread.app.ui.components.MonthCalendar
import com.flowread.app.ui.stats.StatsContent
import com.flowread.app.util.toChineseLabel
import com.flowread.app.util.toLocalDate
import com.flowread.app.util.toMonthDayLabel
import com.flowread.app.util.weekdayLabel
import java.time.LocalDate
import java.time.YearMonth

private enum class HomeTab { ARTICLES, CALENDAR, STATS }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    onOpenReader: (Long) -> Unit,
    onEditArticle: (Long) -> Unit,
    onCreateArticle: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: HomeViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var tabName by rememberSaveable { mutableStateOf(HomeTab.ARTICLES.name) }
    val tab = runCatching { HomeTab.valueOf(tabName) }.getOrDefault(HomeTab.ARTICLES)
    var calendarMonthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var selectedDateText by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<ArticleItem?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "流水听读",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "逐句听读 · 跟读评分",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "设置")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            if (tab != HomeTab.STATS) {
                ExtendedFloatingActionButton(
                    onClick = onCreateArticle,
                    icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                    text = { Text("导入文章") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            SingleChoiceSegmentedButtonRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
            ) {
                SegmentedButton(
                    selected = tab == HomeTab.ARTICLES,
                    onClick = { tabName = HomeTab.ARTICLES.name },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("按月列表")
                }
                SegmentedButton(
                    selected = tab == HomeTab.CALENDAR,
                    onClick = { tabName = HomeTab.CALENDAR.name },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("日历")
                }
                SegmentedButton(
                    selected = tab == HomeTab.STATS,
                    onClick = { tabName = HomeTab.STATS.name },
                    shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("足迹")
                }
            }

            if (tab != HomeTab.STATS && !state.loading && state.items.isNotEmpty()) {
                Text(
                    text = "共 ${state.items.size} 篇文章 · 点击条目开始跟读",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
            }

            when {
                state.loading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.material3.CircularProgressIndicator()
                    }
                }

                tab == HomeTab.STATS -> {
                    StatsContent(
                        onGoToArticles = { tabName = HomeTab.ARTICLES.name },
                    )
                }

                state.items.isEmpty() -> {
                    EmptyHomeState(
                        onCreateArticle = onCreateArticle,
                        onLoadSample = viewModel::addSampleArticle,
                    )
                }

                tab == HomeTab.CALENDAR -> {
                    CalendarContent(
                        state = state,
                        month = runCatching { YearMonth.parse(calendarMonthText) }
                            .getOrDefault(YearMonth.now()),
                        selectedDate = selectedDateText?.let {
                            runCatching { LocalDate.parse(it) }.getOrNull()
                        },
                        onMonthChange = { calendarMonthText = it.toString() },
                        onSelectDate = { selectedDateText = it?.toString() },
                        onOpenReader = onOpenReader,
                        onEditArticle = onEditArticle,
                        onDelete = { pendingDelete = it },
                    )
                }

                else -> {
                    MonthlyListContent(
                        groups = state.groups,
                        onOpenReader = onOpenReader,
                        onEditArticle = onEditArticle,
                        onDelete = { pendingDelete = it },
                    )
                }
            }
        }
    }

    pendingDelete?.let { article ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除文章") },
            text = { Text("确定删除《${article.title}》吗？删除后无法恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteArticle(article.id)
                        pendingDelete = null
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("取消")
                }
            },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MonthlyListContent(
    groups: List<MonthGroup>,
    onOpenReader: (Long) -> Unit,
    onEditArticle: (Long) -> Unit,
    onDelete: (ArticleItem) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        groups.forEach { group ->
            stickyHeader(key = "month-${group.month}") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = group.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${group.items.size} 篇",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(group.items, key = { it.id }) { item ->
                ArticleCard(
                    item = item,
                    onOpen = { onOpenReader(item.id) },
                    onEdit = { onEditArticle(item.id) },
                    onDelete = { onDelete(item) },
                )
            }
        }
    }
}

@Composable
private fun CalendarContent(
    state: HomeUiState,
    month: YearMonth,
    selectedDate: LocalDate?,
    onMonthChange: (YearMonth) -> Unit,
    onSelectDate: (LocalDate?) -> Unit,
    onOpenReader: (Long) -> Unit,
    onEditArticle: (Long) -> Unit,
    onDelete: (ArticleItem) -> Unit,
) {
    val items = state.items
    val datesWithArticles = remember(items, month) {
        items
            .map { it.createdAt.toLocalDate() }
            .filter { YearMonth.from(it) == month }
            .distinct()
            .sorted()
    }

    LaunchedEffect(month, datesWithArticles) {
        if (selectedDate == null || YearMonth.from(selectedDate) != month) {
            val today = LocalDate.now()
            val preferred = if (today in datesWithArticles) {
                today
            } else {
                datesWithArticles.lastOrNull()
            }
            onSelectDate(preferred)
        }
    }

    val dayItems = remember(items, selectedDate) {
        if (selectedDate == null) {
            emptyList()
        } else {
            items.filter { it.createdAt.toLocalDate() == selectedDate }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "calendar") {
            MonthCalendar(
                month = month,
                counts = state.countsByDate,
                selectedDate = selectedDate,
                onPrevious = { onMonthChange(month.minusMonths(1)) },
                onNext = { onMonthChange(month.plusMonths(1)) },
                onToday = {
                    onMonthChange(YearMonth.now())
                    onSelectDate(LocalDate.now())
                },
                onSelect = onSelectDate,
            )
        }

        item(key = "day-header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = when {
                        selectedDate == null -> "${month.toChineseLabel()}还没有文章"
                        else -> "${selectedDate.toMonthDayLabel()} ${selectedDate.weekdayLabel()}"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (selectedDate != null) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${dayItems.size} 篇",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        if (selectedDate == null) {
            item(key = "no-day") {
                CalendarHint("点击有圆点的日期，查看当天导入的文章")
            }
        } else if (dayItems.isEmpty()) {
            item(key = "empty-day") {
                CalendarHint("这一天还没有文章")
            }
        } else {
            items(dayItems, key = { "day-${it.id}" }) { item ->
                ArticleCard(
                    item = item,
                    onOpen = { onOpenReader(item.id) },
                    onEdit = { onEditArticle(item.id) },
                    onDelete = { onDelete(item) },
                )
            }
        }
    }
}

@Composable
private fun CalendarHint(text: String) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(18.dp),
        )
    }
}

@Composable
private fun ArticleCard(
    item: ArticleItem,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val date = item.createdAt.toLocalDate()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, top = 14.dp, end = 8.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = item.preview,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "更多")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("编辑") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onEdit()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onDelete()
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = buildString {
                        append(date.toMonthDayLabel())
                        append(" · ")
                        append("${item.sentenceCount} 句")
                        if (item.readCount > 0) append(" · 已读")
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                FilledTonalButton(
                    onClick = onOpen,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                    modifier = Modifier.height(36.dp),
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("跟读")
                }
            }
        }
    }
}

@Composable
private fun EmptyHomeState(
    onCreateArticle: () -> Unit,
    onLoadSample: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 40.dp),
        ) {
            Icon(
                Icons.Rounded.AutoStories,
                contentDescription = null,
                modifier = Modifier.size(72.dp),
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
            )
            Spacer(Modifier.height(18.dp))
            Text(
                text = "还没有文章",
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "导入一篇英文文章，自动分句、生成译文，然后一句一句跟读。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(20.dp))
            FilledTonalButton(onClick = onCreateArticle) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("导入第一篇文章")
            }
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onLoadSample) {
                Text("先载入示例文章试试")
            }
        }
    }
}
