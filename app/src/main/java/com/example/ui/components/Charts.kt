package com.example.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.util.Formatters
import com.example.ui.theme.NumericMediumStyle
import com.example.ui.theme.NumericSmallStyle

data class MonthlyChartPoint(
    val monthKey: String,
    val label: String,
    val amount: Double
)

data class CategoryChartSlice(
    val categoryName: String,
    val amount: Double,
    val colorHex: Long,
    val count: Int
)

@Composable
fun MonthlyExpenseChartCard(
    points: List<MonthlyChartPoint>,
    currencyCode: String,
    modifier: Modifier = Modifier
) {
    var selectedIndex by remember(points) { mutableIntStateOf(points.lastIndex.coerceAtLeast(0)) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.dashboard_monthly_chart),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "6-month expenditure velocity",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (points.isNotEmpty() && selectedIndex in points.indices) {
                    val selected = points[selectedIndex]
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "${selected.label} · ${Formatters.formatCompactCurrency(selected.amount, currencyCode)}",
                            style = NumericSmallStyle,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            if (points.isEmpty() || points.all { it.amount <= 0.0 }) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Monthly bars appear once expenses are logged.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val maxVal = (points.maxOfOrNull { it.amount } ?: 1.0).coerceAtLeast(1.0)
                val primaryStart = MaterialTheme.colorScheme.primary
                val primaryEnd = Color(0xFFFFA048)
                val inactiveTop = MaterialTheme.colorScheme.surfaceContainerHigh
                val inactiveBottom = MaterialTheme.colorScheme.surfaceContainerLow
                val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                var animateIn by remember(points) { mutableStateOf(false) }
                LaunchedEffect(points) { animateIn = true }
                val revealScale by animateFloatAsState(
                    targetValue = if (animateIn) 1f else 0.15f,
                    animationSpec = spring(dampingRatio = 0.78f, stiffness = 240f),
                    label = "monthlyBarReveal"
                )

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(156.dp)
                ) {
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f), 0f)
                    val topPad = 14f
                    val chartHeight = size.height - topPad - 4f

                    for (i in 0..2) {
                        val y = topPad + (chartHeight / 2f) * i
                        drawLine(
                            color = gridColor,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.2f,
                            pathEffect = dashEffect
                        )
                    }

                    val slotWidth = size.width / points.size
                    val barWidth = (slotWidth * 0.50f).coerceAtMost(34.dp.toPx())
                    val radius = CornerRadius(11.dp.toPx(), 11.dp.toPx())

                    points.forEachIndexed { idx, point ->
                        val fraction = (point.amount / maxVal).toFloat().coerceIn(0f, 1f) * revealScale
                        val barH = (chartHeight * fraction).coerceAtLeast(if (point.amount > 0) 10f else 4f)
                        val left = idx * slotWidth + (slotWidth - barWidth) / 2f
                        val top = topPad + (chartHeight - barH)
                        if (idx == selectedIndex && point.amount > 0.0) {
                            drawRoundRect(
                                color = primaryStart.copy(alpha = 0.22f),
                                topLeft = Offset(left - 3.dp.toPx(), top - 2.dp.toPx()),
                                size = Size(barWidth + 6.dp.toPx(), barH + 2.dp.toPx()),
                                cornerRadius = CornerRadius(13.dp.toPx(), 13.dp.toPx())
                            )
                        }
                        val brush = if (idx == selectedIndex) {
                            Brush.verticalGradient(listOf(primaryEnd, primaryStart), startY = top, endY = top + barH)
                        } else {
                            Brush.verticalGradient(listOf(inactiveTop, inactiveBottom), startY = top, endY = top + barH)
                        }

                        drawRoundRect(
                            brush = brush,
                            topLeft = Offset(left, top),
                            size = Size(barWidth, barH),
                            cornerRadius = radius
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    points.forEachIndexed { idx, point ->
                        val isSelected = idx == selectedIndex
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.onBackground
                                    else Color.Transparent
                                )
                                .clickable { selectedIndex = idx }
                                .padding(vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = point.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.background
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CategoryBreakdownChartCard(
    slices: List<CategoryChartSlice>,
    currencyCode: String,
    modifier: Modifier = Modifier
) {
    val total = slices.sumOf { it.amount }
    var selectedIdx by remember(slices) { mutableIntStateOf(-1) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        shadowElevation = 1.dp
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.dashboard_category_chart),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Tap any category to inspect",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (slices.isNotEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = "${slices.size} categories",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (slices.isEmpty() || total <= 0.0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(126.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Category breakdown appears once expenses are added.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val trackColor = MaterialTheme.colorScheme.surfaceContainerLow
                val activeSlice = slices.getOrNull(selectedIdx)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(136.dp)
                            .clickable { selectedIdx = -1 },
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(136.dp)) {
                            val strokeW = 16.dp.toPx()
                            val inset = strokeW / 2f + 2.dp.toPx()
                            val arcSize = Size(size.width - inset * 2, size.height - inset * 2)
                            drawArc(
                                color = trackColor,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = strokeW)
                            )
                            var startAngle = -90f
                            slices.forEachIndexed { idx, slice ->
                                val sweep = ((slice.amount / total) * 360.0).toFloat()
                                val isHighlighted = selectedIdx == -1 || selectedIdx == idx
                                if (sweep > 0.8f) {
                                    drawArc(
                                        color = Color(slice.colorHex).copy(alpha = if (isHighlighted) 1f else 0.25f),
                                        startAngle = startAngle,
                                        sweepAngle = (sweep - 2.2f).coerceAtLeast(1f),
                                        useCenter = false,
                                        topLeft = Offset(inset, inset),
                                        size = arcSize,
                                        style = Stroke(
                                            width = if (selectedIdx == idx) strokeW + 3.dp.toPx() else strokeW,
                                            cap = StrokeCap.Round
                                        )
                                    )
                                }
                                startAngle += sweep
                            }
                        }
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(horizontal = 14.dp)
                        ) {
                            Text(
                                text = activeSlice?.categoryName?.uppercase() ?: "TOTAL",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = Formatters.formatCompactCurrency(activeSlice?.amount ?: total, currencyCode),
                                style = NumericMediumStyle,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        slices.take(5).forEachIndexed { idx, slice ->
                            val pct = (slice.amount / total) * 100.0
                            val isSelected = selectedIdx == idx
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.surfaceContainerLow
                                        else Color.Transparent
                                    )
                                    .clickable { selectedIdx = if (isSelected) -1 else idx }
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(Color(slice.colorHex))
                                        )
                                        Text(
                                            text = slice.categoryName,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = String.format("%.0f%%", pct),
                                        style = NumericSmallStyle,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth((pct / 100.0).toFloat().coerceIn(0.04f, 1f))
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(Color(slice.colorHex))
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
