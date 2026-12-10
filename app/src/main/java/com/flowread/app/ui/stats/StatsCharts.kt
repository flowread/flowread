package com.flowread.app.ui.stats

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.flowread.app.ui.theme.AccuracyAmber
import com.flowread.app.ui.theme.AccuracyAmberDark
import com.flowread.app.ui.theme.MatchGreen
import com.flowread.app.ui.theme.MatchGreenDark
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.min

private val chartHeight: Dp = 138.dp
private val yAxisWidth: Dp = 28.dp

@Composable
fun ArticlesBarChart(
    days: List<ChartDay>,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val labelPaint = chartLabelPaint(labelColor, Paint.Align.RIGHT)
    val top = niceAxisMax(days.maxOfOrNull { it.articles } ?: 0)
    val today = LocalDate.now()

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight),
        ) {
            val left = yAxisWidth.toPx()
            val right = 4.dp.toPx()
            val topPad = 8.dp.toPx()
            val bottomPad = 5.dp.toPx()
            val plotWidth = size.width - left - right
            val plotHeight = size.height - topPad - bottomPad

            repeat(3) { index ->
                val fraction = index / 2f
                val y = topPad + plotHeight * fraction
                drawLine(
                    color = grid,
                    start = Offset(left, y),
                    end = Offset(size.width - right, y),
                    strokeWidth = 1.dp.toPx(),
                )
                val value = (top * (1f - fraction)).toInt()
                drawContext.canvas.nativeCanvas.drawText(
                    value.toString(),
                    left - 7.dp.toPx(),
                    y + labelPaint.textSize * 0.36f,
                    labelPaint,
                )
            }

            if (days.isEmpty()) return@Canvas
            val slot = plotWidth / days.size
            val barWidth = min(slot * 0.54f, 18.dp.toPx())
            days.forEachIndexed { index, day ->
                val centerX = left + slot * (index + 0.5f)
                if (day.articles > 0) {
                    val barHeight = max(plotHeight * day.articles / top, 3.dp.toPx())
                    drawRoundRect(
                        color = if (day.date == today) primary else primary.copy(alpha = 0.55f),
                        topLeft = Offset(centerX - barWidth / 2, topPad + plotHeight - barHeight),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                    )
                } else {
                    drawLine(
                        color = grid,
                        start = Offset(centerX - barWidth / 2, topPad + plotHeight - 1.dp.toPx()),
                        end = Offset(centerX + barWidth / 2, topPad + plotHeight - 1.dp.toPx()),
                        strokeWidth = 2.dp.toPx(),
                    )
                }
            }
        }
        ChartAxisLabels(days)
    }
}

@Composable
fun AccuracyLineChart(
    days: List<ChartDay>,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val labelPaint = chartLabelPaint(labelColor, Paint.Align.RIGHT)
    val emptyPaint = chartLabelPaint(labelColor, Paint.Align.CENTER)
    val dark = isSystemInDarkTheme()
    val green = if (dark) MatchGreenDark else MatchGreen
    val amber = if (dark) AccuracyAmberDark else AccuracyAmber
    val red = MaterialTheme.colorScheme.error

    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartHeight),
        ) {
            val left = yAxisWidth.toPx()
            val right = 4.dp.toPx()
            val topPad = 8.dp.toPx()
            val bottomPad = 5.dp.toPx()
            val plotWidth = size.width - left - right
            val plotHeight = size.height - topPad - bottomPad

            listOf(100, 50, 0).forEachIndexed { index, value ->
                val fraction = index / 2f
                val y = topPad + plotHeight * fraction
                drawLine(
                    color = grid,
                    start = Offset(left, y),
                    end = Offset(size.width - right, y),
                    strokeWidth = 1.dp.toPx(),
                )
                drawContext.canvas.nativeCanvas.drawText(
                    value.toString(),
                    left - 7.dp.toPx(),
                    y + labelPaint.textSize * 0.36f,
                    labelPaint,
                )
            }

            if (days.none { it.accuracy != null }) {
                drawContext.canvas.nativeCanvas.drawText(
                    "还没有足够的数据",
                    size.width / 2f,
                    topPad + plotHeight / 2f,
                    emptyPaint,
                )
                return@Canvas
            }

            val slot = plotWidth / days.size
            fun pointAt(index: Int, accuracy: Int) = Offset(
                left + slot * (index + 0.5f),
                topPad + plotHeight * (1f - accuracy / 100f),
            )

            val path = Path()
            var drawing = false
            days.forEachIndexed { index, day ->
                val accuracy = day.accuracy
                if (accuracy == null) {
                    drawing = false
                } else {
                    val point = pointAt(index, accuracy)
                    if (drawing) {
                        path.lineTo(point.x, point.y)
                    } else {
                        path.moveTo(point.x, point.y)
                        drawing = true
                    }
                }
            }
            drawPath(
                path = path,
                color = primary,
                style = Stroke(
                    width = 2.dp.toPx(),
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            days.forEachIndexed { index, day ->
                val accuracy = day.accuracy ?: return@forEachIndexed
                val color = when {
                    accuracy >= 90 -> green
                    accuracy >= 70 -> amber
                    else -> red
                }
                val point = pointAt(index, accuracy)
                drawCircle(color = color, radius = 3.5.dp.toPx(), center = point)
                drawCircle(
                    color = color.copy(alpha = 0.18f),
                    radius = 6.5.dp.toPx(),
                    center = point,
                )
                drawCircle(color = color, radius = 3.5.dp.toPx(), center = point)
            }
        }
        ChartAxisLabels(days)
    }
}

@Composable
private fun ChartAxisLabels(days: List<ChartDay>) {
    if (days.isEmpty()) return
    val style = MaterialTheme.typography.labelSmall
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier = Modifier.fillMaxWidth()) {
        Spacer(Modifier.width(yAxisWidth))
        Text(text = days.first().date.toChartLabel(), style = style, color = color)
        Spacer(Modifier.weight(1f))
        Text(text = days.last().date.toChartLabel(), style = style, color = color)
    }
}

@Composable
private fun chartLabelPaint(color: Color, align: Paint.Align): Paint {
    val textSize = with(LocalDensity.current) { 9.sp.toPx() }
    return remember(color, align, textSize) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color.toArgb()
            this.textSize = textSize
            textAlign = align
        }
    }
}

private fun niceAxisMax(value: Int): Int {
    if (value <= 4) return 4
    val step = if (value <= 10) 2 else 5
    var rounded = ((value + step - 1) / step) * step
    if (rounded % 2 != 0) rounded++
    return rounded
}

private fun LocalDate.toChartLabel(): String = "$monthValue/$dayOfMonth"
