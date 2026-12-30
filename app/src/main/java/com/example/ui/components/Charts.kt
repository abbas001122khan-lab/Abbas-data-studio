package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.ChartSpec
import com.example.model.ChartType
import com.example.model.ForecastResult
import com.example.ui.theme.ChartPaletteChoice
import com.example.workers.ValueParsers
import kotlin.math.max
import kotlin.math.min

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioChartCard(
    chart: ChartSpec,
    palette: ChartPaletteChoice,
    modifier: Modifier = Modifier
) {
    val progress = remember(chart.id) { Animatable(0f) }
    LaunchedEffect(chart.id) {
        progress.animateTo(1f, animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing))
    }

    val colors = palette.colors
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    val surfaceColor = MaterialTheme.colorScheme.surface

    StudioCard(modifier = modifier) {
        Text(
            text = chart.title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "${chart.xLabel} • ${chart.yLabel}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))

        when (chart.type) {
            ChartType.LINE -> {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(175.dp)
                ) {
                    val pts = chart.points
                    if (pts.size < 2) return@Canvas
                    val padL = 12f
                    val padR = 12f
                    val padT = 14f
                    val padB = 14f
                    val w = size.width - padL - padR
                    val h = size.height - padT - padB
                    val minY = min(0.0, pts.minOf { it.y })
                    val maxY = max(pts.maxOf { it.y }, minY + 1.0)
                    val range = maxY - minY

                    // Subtle dashed gridlines
                    val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                    for (g in 0..3) {
                        val gy = padT + (h * g / 3f)
                        drawLine(gridColor, Offset(padL, gy), Offset(size.width - padR, gy), strokeWidth = 1f, pathEffect = dash)
                    }

                    val stepX = w / (pts.size - 1)
                    val linePath = Path()
                    val areaPath = Path()
                    val coords = pts.mapIndexed { i, p ->
                        val cx = padL + i * stepX
                        val norm = ((p.y - minY) / range).toFloat() * progress.value
                        val cy = padT + h - norm * h
                        Offset(cx, cy)
                    }
                    coords.forEachIndexed { idx, off ->
                        if (idx == 0) {
                            linePath.moveTo(off.x, off.y)
                            areaPath.moveTo(off.x, padT + h)
                            areaPath.lineTo(off.x, off.y)
                        } else {
                            val prev = coords[idx - 1]
                            val midX = (prev.x + off.x) / 2f
                            linePath.cubicTo(midX, prev.y, midX, off.y, off.x, off.y)
                            areaPath.cubicTo(midX, prev.y, midX, off.y, off.x, off.y)
                        }
                    }
                    areaPath.lineTo(coords.last().x, padT + h)
                    areaPath.close()

                    drawPath(
                        areaPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(colors[0].copy(alpha = 0.30f), colors[0].copy(alpha = 0.02f))
                        )
                    )
                    drawPath(linePath, color = colors[0], style = Stroke(width = 5f, cap = StrokeCap.Round))
                    val peakIdx = pts.indices.maxByOrNull { pts[it].y } ?: 0
                    coords.forEachIndexed { idx, off ->
                        if (idx == peakIdx) {
                            drawCircle(colors[0].copy(alpha = 0.22f), radius = 14f, center = off)
                            drawCircle(surfaceColor, radius = 8f, center = off)
                            drawCircle(colors[0], radius = 5.2f, center = off)
                        } else {
                            drawCircle(surfaceColor, radius = 6f, center = off)
                            drawCircle(colors[0], radius = 3.8f, center = off)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(chart.points.firstOrNull()?.label.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        ValueParsers.formatCompact(chart.points.maxOfOrNull { it.y } ?: 0.0),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors[0]
                    )
                    Text(chart.points.lastOrNull()?.label.orEmpty(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            ChartType.BAR -> {
                val maxVal = max(chart.points.maxOfOrNull { it.y } ?: 1.0, 1.0)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    chart.points.take(7).forEachIndexed { idx, pt ->
                        val ratio = ((pt.y.coerceAtLeast(0.0) / maxVal).toFloat() * progress.value).coerceIn(0f, 1f)
                        val barColor = colors[idx % colors.size]
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    pt.label.take(22),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    ValueParsers.formatCompact(pt.y),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = barColor
                                )
                            }
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                            ) {
                                drawRoundRect(
                                    color = gridColor.copy(alpha = 0.3f),
                                    cornerRadius = CornerRadius(6f, 6f),
                                    size = size
                                )
                                drawRoundRect(
                                    color = barColor,
                                    cornerRadius = CornerRadius(6f, 6f),
                                    size = Size(size.width * ratio, size.height)
                                )
                            }
                        }
                    }
                }
            }

            ChartType.PIE -> {
                val total = max(chart.points.sumOf { it.y.coerceAtLeast(0.0) }, 1e-6)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Canvas(modifier = Modifier.size(132.dp)) {
                        var startAngle = -90f
                        chart.points.forEachIndexed { idx, pt ->
                            val sweep = ((pt.y.coerceAtLeast(0.0) / total) * 360f * progress.value).toFloat()
                            drawArc(
                                color = colors[idx % colors.size],
                                startAngle = startAngle,
                                sweepAngle = sweep,
                                useCenter = false,
                                style = Stroke(width = 30f, cap = StrokeCap.Butt),
                                topLeft = Offset(15f, 15f),
                                size = Size(size.width - 30f, size.height - 30f)
                            )
                            startAngle += sweep
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        chart.points.take(6).forEachIndexed { idx, pt ->
                            val pct = (pt.y.coerceAtLeast(0.0) / total) * 100.0
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(colors[idx % colors.size])
                                )
                                Text(
                                    "${pt.label.take(14)} (${String.format("%.0f%%", pct)})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            ChartType.SCATTER -> {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(175.dp)
                ) {
                    val pts = chart.points
                    if (pts.isEmpty()) return@Canvas
                    val minX = pts.minOf { it.x }
                    val maxX = max(pts.maxOf { it.x }, minX + 1.0)
                    val minY = pts.minOf { it.y }
                    val maxY = max(pts.maxOf { it.y }, minY + 1.0)
                    val pad = 16f
                    val w = size.width - pad * 2
                    val h = size.height - pad * 2

                    for (g in 0..3) {
                        val gy = pad + h * g / 3f
                        drawLine(gridColor, Offset(pad, gy), Offset(size.width - pad, gy), 1f)
                    }
                    pts.forEachIndexed { idx, p ->
                        val cx = pad + (((p.x - minX) / (maxX - minX)).toFloat() * w)
                        val cy = pad + h - (((p.y - minY) / (maxY - minY)).toFloat() * h)
                        drawCircle(
                            color = colors[idx % 2].copy(alpha = 0.78f * progress.value),
                            radius = 6f * progress.value.coerceAtLeast(0.2f),
                            center = Offset(cx, cy)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ForecastChartCard(
    forecast: ForecastResult,
    palette: ChartPaletteChoice,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    val actualColor = palette.colors[0]
    val predColor = palette.colors.getOrElse(1) { Color(0xFF10B981) }

    StudioCard(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("Forecast: ${ValueParsers.toTitleCase(forecast.valueColumn.replace('_', ' '))}", style = MaterialTheme.typography.titleMedium)
                Text("Linear Regression + Moving Avg", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                "${forecast.confidence.label} (R²=${String.format("%.2f", forecast.rSquared)})",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = predColor
            )
        }
        Spacer(Modifier.height(12.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(170.dp)
        ) {
            val series = forecast.series
            if (series.size < 2) return@Canvas
            val allVals = series.flatMap { listOfNotNull(it.actual, it.predicted) }
            val minY = min(0.0, allVals.minOrNull() ?: 0.0)
            val maxY = max(allVals.maxOrNull() ?: 1.0, minY + 1.0)
            val range = maxY - minY
            val pad = 16f
            val w = size.width - pad * 2
            val h = size.height - pad * 2
            val stepX = w / (series.size - 1)

            for (g in 0..3) {
                val gy = pad + h * g / 3f
                drawLine(gridColor, Offset(pad, gy), Offset(size.width - pad, gy), 1f)
            }

            // Predicted dashed trend line
            val predPath = Path()
            series.forEachIndexed { idx, pt ->
                val v = pt.predicted ?: return@forEachIndexed
                val x = pad + idx * stepX
                val y = pad + h - (((v - minY) / range).toFloat() * h)
                if (idx == 0) predPath.moveTo(x, y) else predPath.lineTo(x, y)
            }
            drawPath(
                predPath,
                color = predColor,
                style = Stroke(width = 4f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
            )

            // Actual solid line
            val actPath = Path()
            var started = false
            series.forEachIndexed { idx, pt ->
                val v = pt.actual ?: return@forEachIndexed
                val x = pad + idx * stepX
                val y = pad + h - (((v - minY) / range).toFloat() * h)
                if (!started) { actPath.moveTo(x, y); started = true } else actPath.lineTo(x, y)
                drawCircle(actualColor, radius = 5f, center = Offset(x, y))
            }
            drawPath(actPath, color = actualColor, style = Stroke(width = 4.5f, cap = StrokeCap.Round))
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            forecast.forecasts.forEach { (label, value) ->
                Text(
                    "$label: ${ValueParsers.formatCompact(value)}",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = predColor
                )
            }
        }
    }
}

@Composable
fun EarningsTrendChart(
    points: List<Pair<String, Double>>,
    modifier: Modifier = Modifier
) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
    val surfaceColor = MaterialTheme.colorScheme.surface

    StudioCard(modifier = modifier) {
        Text(
            text = com.example.ui.theme.StudioTheme.strings.trendLast6Months,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(12.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(165.dp)
        ) {
            if (points.size < 2) return@Canvas
            val maxY = max(points.maxOf { it.second }, 10.0)
            val pad = 16f
            val w = size.width - pad * 2
            val h = size.height - pad * 2
            val stepX = w / (points.size - 1)

            for (g in 0..3) {
                val gy = pad + h * g / 3f
                drawLine(gridColor, Offset(pad, gy), Offset(size.width - pad, gy), 1f)
            }
            val path = Path()
            val area = Path()
            val coords = points.mapIndexed { idx, (_, v) ->
                Offset(pad + idx * stepX, pad + h - ((v / maxY).toFloat() * h))
            }
            coords.forEachIndexed { idx, off ->
                if (idx == 0) {
                    path.moveTo(off.x, off.y)
                    area.moveTo(off.x, pad + h)
                    area.lineTo(off.x, off.y)
                } else {
                    path.lineTo(off.x, off.y)
                    area.lineTo(off.x, off.y)
                }
            }
            area.lineTo(coords.last().x, pad + h)
            area.close()
            drawPath(
                area,
                brush = Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.28f), Color.Transparent))
            )
            drawPath(path, lineColor, style = Stroke(width = 5f, cap = StrokeCap.Round))
            coords.forEach { off ->
                drawCircle(surfaceColor, radius = 7f, center = off)
                drawCircle(lineColor, radius = 4.5f, center = off)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            points.forEach { (label, _) ->
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
