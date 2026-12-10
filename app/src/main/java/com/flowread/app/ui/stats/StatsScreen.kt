package com.flowread.app.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.flowread.app.domain.ArticleProgress
import com.flowread.app.domain.DailyReading
import com.flowread.app.domain.ReadingRecord
import com.flowread.app.ui.components.accuracyColor
import com.flowread.app.util.toChineseLabel
import com.flowread.app.util.toMonthDayLabel
import com.flowread.app.util.toTimeLabel
import com.flowread.app.util.weekdayLabel
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

private enum class ChartMetric { ARTICLES, ACCURACY }

@Composable
fun StatsContent(
    onGoToArticles: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: StatsViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var range by rememberSaveable { mutableIntStateOf(7) }
    var metricName by rememberSaveable { mutableStateOf(ChartMetric.ARTICLES.name) }
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var selectedDateText by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }

    val today = LocalDate.now()
    val metric = runCatching { ChartMetric.valueOf(metricName) }
        .getOrDefault(ChartMetric.ARTICLES)
    val month = runCatching { YearMonth.parse(monthText) }.getOrDefault(YearMonth.now())
    val selectedDate = runCatching { LocalDate.parse(selectedDateText) }.getOrNull() ?: today
    val chartDays = remember(state.daily, range, today) {
        buildChartDays(state.daily, today, range)
    }

    LaunchedEffect(month, state.daily) {
        if (YearMonth.from(selectedDate) != month) {
            val candidate = if (YearMonth.from(today) == month) {
                today
            } else {
                state.daily.keys
                    .filter { YearMonth.from(it) == month }
                    .maxOrNull()
                    ?: month.atDay(1)
            }
            selectedDateText = candidate.toString()
        }
    }

    if (state.loading) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val selectedDay = state.daily[selectedDate]

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "today") {
            TodayCard(state = state, today = today)
        }

        if (state.daily.isEmpty()) {
            item(key = "empty") {
                EmptyStatsCard(onGoToArticles = onGoToArticles)
            }
        } else {
            item(key = "chart") {
                ProgressCard(
                    days = chartDays,
                    range = range,
                    metric = metric,
                    onRangeChange = { range = it },
                    onMetricChange = { metricName = it.name },
                )
            }

            item(key = "calendar") {
                FootprintCalendarCard(
                    month = month,
                    selectedDate = selectedDate,
                    daily = state.daily,
                    onMonthChange = { monthText = it.toString() },
                    onSelectDate = { selectedDateText = it.toString() },
                )
            }

            item(key = "day-header") {
                DayHeader(date = selectedDate, day = selectedDay)
            }

            if (selectedDay == null) {
                item(key = "day-empty") {
                    DayEmptyCard(isToday = selectedDate == today)
                }
            } else {
                items(selectedDay.sessions, key = { "session-${it.id}" }) { record ->
                    SessionCard(record = record)
                }
            }

            item(key = "articles") {
                ArticleProgressSection(state = state)
            }
        }
    }
}

@Composable
private fun TodayCard(state: StatsUiState, today: LocalDate) {
    val day = state.today
    val accuracy = day?.accuracy ?: 0
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "今日朗读",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${today.toMonthDayLabel()} ${today.weekdayLabel()}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (state.streak > 0) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Rounded.LocalFireDepartment,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "连续 ${state.streak} 天",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                MetricTile(
                    label = "文章",
                    value = "${day?.articleCount ?: 0}",
                    unit = "篇",
                    tint = MaterialTheme.colorScheme.primary,
                )
                MetricTile(
                    label = "朗读",
                    value = "${day?.sessionCount ?: 0}",
                    unit = "次",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                MetricTile(
                    label = "句子",
                    value = "${day?.sentenceCount ?: 0}",
                    unit = "句",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                MetricTile(
                    label = "准确率",
                    value = "$accuracy",
                    unit = "%",
                    tint = if (day == null) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        accuracyColor(accuracy)
                    },
                )
            }

            Spacer(Modifier.height(14.dp))
            LinearProgressIndicator(
                progress = { accuracy / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(RoundedCornerShape(4.dp)),
                color = accuracyColor(accuracy),
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (day == null) {
                    "今天还没有朗读记录，跟读一篇开始积累足迹吧。"
                } else {
                    "今天读对 ${day.correctWords} / ${day.totalWords} 个单词 · 完成 ${day.perfectSentences} 个满分句子"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun RowScope.MetricTile(label: String, value: String, unit: String, tint: Color) {
    Column(
        modifier = Modifier.weight(1f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = tint,
            )
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 3.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProgressCard(
    days: List<ChartDay>,
    range: Int,
    metric: ChartMetric,
    onRangeChange: (Int) -> Unit,
    onMetricChange: (ChartMetric) -> Unit,
) {
    val totalArticles = days.sumOf { it.articles }
    val totalSessions = days.sumOf { it.sessions }
    val accuracies = days.mapNotNull { it.accuracy }
    val averageAccuracy = if (accuracies.isEmpty()) 0 else accuracies.average().roundToInt()

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "进步曲线",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                FilterChip(
                    selected = range == 7,
                    onClick = { onRangeChange(7) },
                    label = { Text("近7天") },
                )
                Spacer(Modifier.width(6.dp))
                FilterChip(
                    selected = range == 30,
                    onClick = { onRangeChange(30) },
                    label = { Text("近30天") },
                )
            }
            Text(
                text = "每天读了多少、读得怎么样",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(10.dp))
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = metric == ChartMetric.ARTICLES,
                    onClick = { onMetricChange(ChartMetric.ARTICLES) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("朗读篇数")
                }
                SegmentedButton(
                    selected = metric == ChartMetric.ACCURACY,
                    onClick = { onMetricChange(ChartMetric.ACCURACY) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("平均准确率")
                }
            }

            Spacer(Modifier.height(14.dp))
            if (metric == ChartMetric.ARTICLES) {
                ArticlesBarChart(days = days)
            } else {
                AccuracyLineChart(days = days)
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = buildString {
                    append("近 $range 天：$totalArticles 篇 · $totalSessions 次")
                    if (accuracies.isNotEmpty()) {
                        append(" · 平均准确率 $averageAccuracy%")
                    }
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun FootprintCalendarCard(
    month: YearMonth,
    selectedDate: LocalDate,
    daily: Map<LocalDate, DailyReading>,
    onMonthChange: (YearMonth) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
) {
    val today = LocalDate.now()
    val firstDay = month.atDay(1)
    val leadingEmpty = firstDay.dayOfWeek.value - 1
    val daysInMonth = month.lengthOfMonth()
    val rows = ((leadingEmpty + daysInMonth) + 6) / 7
    val activeDays = daily.keys.count { YearMonth.from(it) == month }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onMonthChange(month.minusMonths(1)) }) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "上个月")
                }
                Text(
                    text = month.toChineseLabel(),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = {
                        onMonthChange(YearMonth.now())
                        onSelectDate(LocalDate.now())
                    },
                ) {
                    Text("本月")
                }
                IconButton(onClick = { onMonthChange(month.plusMonths(1)) }) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "下个月")
                }
            }

            Spacer(Modifier.height(4.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
                    Box(
                        modifier = Modifier.weight(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))

            repeat(rows) { week ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    repeat(7) { weekday ->
                        val dayNumber = week * 7 + weekday - leadingEmpty + 1
                        if (dayNumber in 1..daysInMonth) {
                            val date = month.atDay(dayNumber)
                            FootprintDayCell(
                                date = date,
                                day = daily[date],
                                selected = date == selectedDate,
                                isToday = date == today,
                                onClick = { onSelectDate(date) },
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "准确率",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(8.dp))
                LegendDot(color = accuracyColor(95), label = "≥90%")
                Spacer(Modifier.width(8.dp))
                LegendDot(color = accuracyColor(80), label = "70–89%")
                Spacer(Modifier.width(8.dp))
                LegendDot(color = accuracyColor(50), label = "<70%")
                Spacer(Modifier.weight(1f))
                Text(
                    text = "$activeDays 天有记录",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FootprintDayCell(
    date: LocalDate,
    day: DailyReading?,
    selected: Boolean,
    isToday: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val dotColor = day?.let { accuracyColor(it.accuracy) } ?: Color.Transparent
    Box(
        modifier = modifier
            .height(46.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .then(
                    when {
                        selected -> Modifier.background(MaterialTheme.colorScheme.primary)
                        day != null -> Modifier.background(dotColor.copy(alpha = 0.16f))
                        else -> Modifier
                    },
                )
                .then(
                    if (isToday && !selected) {
                        Modifier.border(1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = date.dayOfMonth.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
                if (day != null) {
                    Spacer(Modifier.height(1.dp))
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.onPrimary else dotColor,
                            ),
                    )
                }
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DayHeader(date: LocalDate, day: DailyReading?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${date.toMonthDayLabel()} ${date.weekdayLabel()}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (day != null) {
                Text(
                    text = "${day.sessionCount} 次朗读 · ${day.sentenceCount} 句 · 读对 ${day.correctWords} / ${day.totalWords} 词",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (day != null) {
            AccuracyChip(value = day.accuracy)
        }
    }
}

@Composable
private fun SessionCard(record: ReadingRecord) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = record.articleTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (!record.isFinished) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "未完成",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = buildString {
                        append(record.startedAt.toTimeLabel())
                        append(" · ${record.completedSentences}/${record.totalSentences} 句")
                        if (record.totalWords > 0) {
                            append(" · 读对 ${record.correctWords}/${record.totalWords} 词")
                        }
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            AccuracyChip(value = record.wordAccuracy)
        }
    }
}

@Composable
private fun AccuracyChip(value: Int) {
    val color = accuracyColor(value)
    Surface(
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.14f),
        contentColor = color,
    ) {
        Text(
            text = "$value%",
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun DayEmptyCard(isToday: Boolean) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Text(
            text = if (isToday) {
                "今天还没有朗读记录，跟读一篇开始记录吧。"
            } else {
                "这一天还没有朗读记录。"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(18.dp),
        )
    }
}

@Composable
private fun ArticleProgressSection(state: StatsUiState) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "文章累计",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (state.totalSessions > 0) {
                Text(
                    text = "平均 ${state.overallAccuracy}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = accuracyColor(state.overallAccuracy),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Text(
            text = "共 ${state.totalArticles} 篇 · ${state.totalSessions} 次朗读 · " +
                "累计读对 ${state.correctWords}/${state.totalWords} 词 · 坚持 ${state.activeDays} 天",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        ) {
            Column {
                state.articleProgress.forEachIndexed { index, progress ->
                    ArticleProgressRow(progress)
                    if (index != state.articleProgress.lastIndex) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArticleProgressRow(progress: ArticleProgress) {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = progress.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = "朗读 ${progress.sessionCount} 次 · 读对 ${progress.correctWords}/${progress.totalWords} 词 · 最佳 ${progress.bestAccuracy}%",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        AccuracyChip(value = progress.accuracy)
    }
}

@Composable
private fun EmptyStatsCard(onGoToArticles: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Rounded.Insights,
                contentDescription = null,
                modifier = Modifier.size(44.dp),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "还没有朗读足迹",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "跟读任意一篇英文文章，这里会记录每天读了几篇、读对多少，并用图表展示你的进步。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.height(14.dp))
            FilledTonalButton(onClick = onGoToArticles) {
                Icon(Icons.Rounded.AutoStories, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("去选一篇文章")
            }
        }
    }
}
