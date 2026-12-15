package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.CurrencyFormatter
import com.example.domain.DailyTrackerRow
import com.example.domain.DayOutcome
import com.example.domain.TrackerCalculationResult
import com.example.ui.theme.NumericFontFamily
import kotlin.math.pow

@Composable
fun OfflineLocalBadge(
    modifier: Modifier = Modifier
) {
    val containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
    val contentColor = MaterialTheme.colorScheme.onPrimaryContainer

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = containerColor,
        border = BorderStroke(1.dp, contentColor.copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.OfflinePin,
                contentDescription = stringResource(R.string.cd_sync_status),
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = stringResource(R.string.status_offline_ready),
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun StreakFlameBadge(
    streak: Int,
    bestStreak: Int,
    modifier: Modifier = Modifier
) {
    val active = streak > 0
    val bg = if (active) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = if (active) {
        MaterialTheme.colorScheme.secondary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = bg,
        border = BorderStroke(1.dp, fg.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.LocalFireDepartment,
                contentDescription = stringResource(R.string.cd_streak_flame),
                tint = fg,
                modifier = Modifier.size(20.dp)
            )
            Column {
                Text(
                    text = "$streak Win${if (streak == 1) "" else "s"}",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = NumericFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (active) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Best: $bestStreak",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun MetricCard(
    label: String,
    value: String,
    subtitle: String,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(accentColor)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = NumericFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun AnimatedCycleProgressBar(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val animated by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 260f),
        label = "cycle_progress"
    )
    val trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val fillBrush = Brush.horizontalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.secondary
        )
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(10.dp)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animated.coerceAtLeast(if (progress > 0f) 0.03f else 0f))
                .height(10.dp)
                .clip(RoundedCornerShape(50))
                .background(fillBrush)
        )
    }
}

@Composable
fun ActiveCycleDayStrip(
    cycleDays: List<DailyTrackerRow>,
    onDayClick: (DailyTrackerRow) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        cycleDays.forEach { row ->
            val bg = when {
                row.outcome == DayOutcome.WIN -> MaterialTheme.colorScheme.primaryContainer
                row.outcome == DayOutcome.BUSTED -> MaterialTheme.colorScheme.errorContainer
                row.isNextActiveDay -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f)
                else -> MaterialTheme.colorScheme.surfaceContainer
            }
            val borderColor = when {
                row.outcome == DayOutcome.WIN -> MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                row.outcome == DayOutcome.BUSTED -> MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                row.isNextActiveDay -> MaterialTheme.colorScheme.secondary
                row.dayCatchUpExtra > 0.0 -> MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)
                else -> MaterialTheme.colorScheme.outlineVariant
            }
            val textColor = when {
                row.outcome == DayOutcome.WIN -> MaterialTheme.colorScheme.onPrimaryContainer
                row.outcome == DayOutcome.BUSTED -> MaterialTheme.colorScheme.onErrorContainer
                row.isNextActiveDay -> MaterialTheme.colorScheme.onSecondaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(bg)
                    .border(
                        width = if (row.isNextActiveDay) 1.5.dp else 1.dp,
                        color = borderColor,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .clickable { onDayClick(row) }
                    .padding(vertical = 8.dp, horizontal = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "D${row.dayInCycle}",
                    style = MaterialTheme.typography.labelSmall,
                    color = textColor,
                    fontWeight = if (row.isNextActiveDay || row.dayCatchUpExtra > 0.0) FontWeight.Bold else FontWeight.Medium
                )
                Box(
                    modifier = Modifier.size(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when (row.outcome) {
                        DayOutcome.WIN -> Icon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = stringResource(R.string.cd_win_icon),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        DayOutcome.BUSTED -> Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_busted_icon),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        null -> Text(
                            text = if (row.dayCatchUpExtra > 0.0) "+" else "•",
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                            color = if (row.dayCatchUpExtra > 0.0) MaterialTheme.colorScheme.secondary else textColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CompoundingGrowthChart(
    result: TrackerCalculationResult,
    modifier: Modifier = Modifier
) {
    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    val sym = result.config.currencySymbol

    val loggedPoints = buildList {
        add(result.config.startingBalance)
        result.dailyRows.forEach { row ->
            if (row.actualBalance != null) add(row.actualBalance)
        }
    }

    val horizonDays = maxOf(loggedPoints.size - 1, result.config.cycleDays)
    val dailyRate = result.config.dailyTargetPct / 100.0
    val targetPoints = (0..horizonDays).map { d ->
        result.config.startingBalance * (1.0 + dailyRate).pow(d.toDouble())
    }

    val allVals = loggedPoints + targetPoints
    val minVal = (allVals.minOrNull() ?: 0.0) * 0.96
    val maxVal = maxOf((allVals.maxOrNull() ?: 100.0) * 1.04, minVal + 10.0)
    val span = maxVal - minVal

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.label_growth_curve),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LegendDot(color = primaryColor, text = "Actual")
                    LegendDot(color = secondaryColor, text = "Target")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "High: ${CurrencyFormatter.formatCompact(maxVal, sym)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Horizon: $horizonDays day(s)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(150.dp)
            ) {
                val w = size.width
                val h = size.height
                val padY = 10.dp.toPx()
                val usableH = (h - padY * 2).coerceAtLeast(1f)

                fun yFor(value: Double): Float {
                    val norm = ((value - minVal) / span).toFloat().coerceIn(0f, 1f)
                    return h - padY - norm * usableH
                }

                // Subtle horizontal reference grid
                for (i in 0..3) {
                    val gy = padY + (usableH / 3f) * i
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, gy),
                        end = Offset(w, gy),
                        strokeWidth = 1.dp.toPx()
                    )
                }

                // Dashed target compounding curve
                val targetPath = Path()
                targetPoints.forEachIndexed { idx, value ->
                    val x = (idx.toFloat() / horizonDays.toFloat()) * w
                    val y = yFor(value)
                    if (idx == 0) targetPath.moveTo(x, y) else targetPath.lineTo(x, y)
                }
                drawPath(
                    path = targetPath,
                    color = secondaryColor.copy(alpha = 0.85f),
                    style = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                    )
                )

                // Area fill & line for Actual balance
                if (loggedPoints.size >= 2) {
                    val actualPath = Path()
                    val fillPath = Path()
                    loggedPoints.forEachIndexed { idx, value ->
                        val x = (idx.toFloat() / horizonDays.toFloat()) * w
                        val y = yFor(value)
                        if (idx == 0) {
                            actualPath.moveTo(x, y)
                            fillPath.moveTo(x, h - padY)
                            fillPath.lineTo(x, y)
                        } else {
                            actualPath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    val lastX = ((loggedPoints.size - 1).toFloat() / horizonDays.toFloat()) * w
                    fillPath.lineTo(lastX, h - padY)
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                primaryColor.copy(alpha = 0.28f),
                                Color.Transparent
                            )
                        )
                    )
                    drawPath(
                        path = actualPath,
                        color = primaryColor,
                        style = Stroke(
                            width = 2.8.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }

                // Plot dots on actual points (if reasonable density)
                val step = if (loggedPoints.size > 40) (loggedPoints.size / 25).coerceAtLeast(1) else 1
                loggedPoints.forEachIndexed { idx, value ->
                    if (idx % step == 0 || idx == loggedPoints.lastIndex) {
                        val x = (idx.toFloat() / horizonDays.toFloat()) * w
                        val y = yFor(value)
                        drawCircle(
                            color = primaryColor,
                            radius = if (idx == loggedPoints.lastIndex) 5.dp.toPx() else 3.dp.toPx(),
                            center = Offset(x, y)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Start: ${CurrencyFormatter.format(result.config.startingBalance, sym)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Day $horizonDays Target: ${CurrencyFormatter.formatCompact(targetPoints.last(), sym)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryColor
                )
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
