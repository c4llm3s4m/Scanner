package com.siam.perpradarscanner.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.siam.perpradarscanner.data.model.KlineCandle
import com.siam.perpradarscanner.ui.theme.AccentBlue
import com.siam.perpradarscanner.ui.theme.CardBackground
import com.siam.perpradarscanner.ui.theme.CoralNegative
import com.siam.perpradarscanner.ui.theme.ElevatedBorder
import com.siam.perpradarscanner.ui.theme.EmeraldBull
import com.siam.perpradarscanner.ui.theme.GoldNeutral
import com.siam.perpradarscanner.ui.theme.GrayText
import com.siam.perpradarscanner.ui.theme.GreenPositive
import com.siam.perpradarscanner.ui.theme.LightText
import com.siam.perpradarscanner.ui.theme.TabularStyle
import kotlin.math.max
import kotlin.math.min

@Composable
fun MinimalCandleChart(
    klines: List<KlineCandle>,
    livePrice: Double,
    timeframe: String,
    modifier: Modifier = Modifier
) {
    if (klines.isEmpty()) return

    var selectedIndex by remember { mutableStateOf<Int?>(null) }
    var chartWidthPx by remember { mutableFloatStateOf(0f) }
    val latestKlines by rememberUpdatedState(klines)

    val safeSelectedIndex = selectedIndex?.coerceIn(0, klines.lastIndex)
    val activeCandle = safeSelectedIndex?.let { klines[it] } ?: klines.last()
    val candleDeltaColor = if (activeCandle.priceChangePct >= 0.0) GreenPositive else CoralNegative
    val volDeltaPct = if (activeCandle.volume > 0.0) {
        (activeCandle.volumeDelta / activeCandle.volume) * 100.0
    } else {
        0.0
    }
    val volDeltaColor = if (volDeltaPct >= 0.0) GreenPositive else CoralNegative

    val textMeasurer = rememberTextMeasurer()
    val axisLabelStyle = MaterialTheme.typography.labelSmall.merge(TabularStyle).copy(
        fontSize = 9.5.sp,
        color = GrayText
    )
    val pillLabelStyle = MaterialTheme.typography.labelSmall.merge(TabularStyle).copy(
        fontSize = 9.5.sp,
        fontWeight = FontWeight.Bold,
        color = LightText
    )

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(216.dp),
        color = CardBackground,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ElevatedBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Compact OHLC + Δ% + Vol Delta % header readout
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val badgeText = if (safeSelectedIndex != null) {
                    "$timeframe • #${safeSelectedIndex + 1}/${klines.size} • ${TelemetryFormat.timeHms(activeCandle.openTime)}"
                } else {
                    "$timeframe • ${klines.size}b • LIVE"
                }
                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                    color = if (safeSelectedIndex != null) GoldNeutral else EmeraldBull,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Δ ${TelemetryFormat.signedPct(activeCandle.priceChangePct)}",
                        style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                        color = candleDeltaColor,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = "VolΔ ${TelemetryFormat.signedPct(volDeltaPct, decimals = 1)}",
                        style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
                        color = volDeltaColor,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                OhlcReadoutItem(label = "O", value = TelemetryFormat.price(activeCandle.open))
                OhlcReadoutItem(label = "H", value = TelemetryFormat.price(activeCandle.high))
                OhlcReadoutItem(label = "L", value = TelemetryFormat.price(activeCandle.low))
                OhlcReadoutItem(
                    label = "C",
                    value = TelemetryFormat.price(activeCandle.close),
                    valueColor = candleDeltaColor
                )
            }

            Spacer(modifier = Modifier.height(1.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { offset ->
                                val idx = xToCandleIndex(
                                    x = offset.x,
                                    chartWidth = chartWidthPx,
                                    count = latestKlines.size
                                )
                                selectedIndex = if (selectedIndex == idx) null else idx
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                selectedIndex = xToCandleIndex(
                                    x = offset.x,
                                    chartWidth = chartWidthPx,
                                    count = latestKlines.size
                                )
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                selectedIndex = xToCandleIndex(
                                    x = change.position.x,
                                    chartWidth = chartWidthPx,
                                    count = latestKlines.size
                                )
                            },
                            onDragEnd = { selectedIndex = null },
                            onDragCancel = { selectedIndex = null }
                        )
                    }
            ) {
                val effectiveLive = if (livePrice > 0.0) livePrice else klines.last().close

                var rawMin = Double.POSITIVE_INFINITY
                var rawMax = Double.NEGATIVE_INFINITY
                var maxVol = 0.0
                for (candle in klines) {
                    if (candle.low < rawMin) rawMin = candle.low
                    if (candle.high > rawMax) rawMax = candle.high
                    if (candle.volume > maxVol) maxVol = candle.volume
                }
                if (effectiveLive > 0.0) {
                    rawMin = min(rawMin, effectiveLive)
                    rawMax = max(rawMax, effectiveLive)
                }
                val baseRange = rawMax - rawMin
                val fallbackRange = (rawMax * 0.005).coerceAtLeast(1e-6)
                val effectiveRange = if (baseRange > 0.0) baseRange else fallbackRange
                val verticalPad = effectiveRange * 0.06
                val minPrice = rawMin - verticalPad
                val maxPrice = rawMax + verticalPad
                val totalPriceRange = (maxPrice - minPrice).coerceAtLeast(1e-9)

                val sampleLabelLayout = textMeasurer.measure(
                    text = TelemetryFormat.price(maxPrice),
                    style = axisLabelStyle,
                    maxLines = 1,
                    softWrap = false
                )
                val rightAxisWidth = (sampleLabelLayout.size.width + 12.dp.toPx())
                    .coerceIn(52.dp.toPx(), 78.dp.toPx())
                val plotWidth = (size.width - rightAxisWidth).coerceAtLeast(1f)
                chartWidthPx = plotWidth

                val dividerY = size.height * 0.78f
                val priceTop = 4.dp.toPx()
                val priceBottom = (dividerY - 4.dp.toPx()).coerceAtLeast(priceTop + 1f)
                val priceHeight = (priceBottom - priceTop).coerceAtLeast(1f)

                val volTop = dividerY + 4.dp.toPx()
                val volBottom = (size.height - 2.dp.toPx()).coerceAtLeast(volTop + 1f)
                val volHeight = (volBottom - volTop).coerceAtLeast(1f)

                fun priceToY(price: Double): Float {
                    val norm = ((price - minPrice) / totalPriceRange).toFloat().coerceIn(0f, 1f)
                    return priceBottom - norm * priceHeight
                }

                // 3 subtle horizontal gridlines + right-aligned price labels
                val gridFractions = floatArrayOf(0.15f, 0.50f, 0.85f)
                for (frac in gridFractions) {
                    val gridY = priceTop + frac * priceHeight
                    val gridPrice = maxPrice - frac * totalPriceRange
                    drawLine(
                        color = ElevatedBorder.copy(alpha = 0.65f),
                        start = Offset(0f, gridY),
                        end = Offset(plotWidth, gridY),
                        strokeWidth = 1f
                    )
                    val labelLayout = textMeasurer.measure(
                        text = TelemetryFormat.price(gridPrice),
                        style = axisLabelStyle,
                        maxLines = 1,
                        softWrap = false
                    )
                    val labelX = (size.width - labelLayout.size.width - 2.dp.toPx())
                        .coerceAtLeast(plotWidth + 2.dp.toPx())
                    val labelY = (gridY - labelLayout.size.height / 2f)
                        .coerceIn(0f, (priceBottom - labelLayout.size.height).coerceAtLeast(0f))
                    drawText(
                        textLayoutResult = labelLayout,
                        topLeft = Offset(labelX, labelY)
                    )
                }

                // Hairline divider separating price pane and volume strip
                drawLine(
                    color = ElevatedBorder,
                    start = Offset(0f, dividerY),
                    end = Offset(size.width, dividerY),
                    strokeWidth = 1f
                )

                // Candles & Volume Bars
                val count = klines.size
                val slotWidth = plotWidth / count.coerceAtLeast(1)
                val bodyWidth = (slotWidth * 0.64f).coerceIn(2.dp.toPx(), 10.dp.toPx())
                val wickStroke = 1.dp.toPx()
                val safeMaxVol = maxVol.coerceAtLeast(1e-9)

                for (i in 0 until count) {
                    val candle = klines[i]
                    val centerX = i * slotWidth + slotWidth / 2f
                    val isBull = candle.close >= candle.open
                    val candleColor = if (isBull) GreenPositive else CoralNegative

                    val highY = priceToY(candle.high)
                    val lowY = priceToY(candle.low)
                    val openY = priceToY(candle.open)
                    val closeY = priceToY(candle.close)

                    drawLine(
                        color = candleColor,
                        start = Offset(centerX, highY),
                        end = Offset(centerX, lowY),
                        strokeWidth = wickStroke
                    )

                    val bodyTop = min(openY, closeY)
                    val bodyHeight = (max(openY, closeY) - bodyTop).coerceAtLeast(1.5.dp.toPx())
                    drawRect(
                        color = candleColor,
                        topLeft = Offset(centerX - bodyWidth / 2f, bodyTop),
                        size = Size(bodyWidth, bodyHeight)
                    )

                    val volRatio = (candle.volume / safeMaxVol).toFloat().coerceIn(0f, 1f)
                    val barHeight = (volRatio * volHeight).coerceAtLeast(1.dp.toPx())
                    val isSelectedBar = safeSelectedIndex == i
                    val volAlpha = if (isSelectedBar) 0.90f else 0.45f
                    val volBarColor = if (candle.volumeDelta >= 0.0) {
                        GreenPositive.copy(alpha = volAlpha)
                    } else {
                        CoralNegative.copy(alpha = volAlpha)
                    }
                    drawRect(
                        color = volBarColor,
                        topLeft = Offset(centerX - bodyWidth / 2f, volBottom - barHeight),
                        size = Size(bodyWidth, barHeight)
                    )
                }

                // Dashed horizontal live-price line + right-edge pill badge
                if (effectiveLive > 0.0) {
                    val liveY = priceToY(effectiveLive)
                    val lastIsBull = effectiveLive >= klines.last().open
                    val liveLineColor = if (lastIsBull) GreenPositive else CoralNegative
                    drawLine(
                        color = liveLineColor.copy(alpha = 0.85f),
                        start = Offset(0f, liveY),
                        end = Offset(plotWidth, liveY),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(5.dp.toPx(), 4.dp.toPx()),
                            0f
                        )
                    )

                    val pillText = TelemetryFormat.price(effectiveLive)
                    val pillLayout = textMeasurer.measure(
                        text = pillText,
                        style = pillLabelStyle,
                        maxLines = 1,
                        softWrap = false
                    )
                    val padH = 4.dp.toPx()
                    val padV = 1.5.dp.toPx()
                    val pillW = (pillLayout.size.width + padH * 2f)
                        .coerceAtMost((size.width - plotWidth - 2.dp.toPx()).coerceAtLeast(1f))
                    val pillH = pillLayout.size.height + padV * 2f
                    val pillX = (size.width - pillW).coerceAtLeast(plotWidth + 2.dp.toPx())
                    val pillY = (liveY - pillH / 2f)
                        .coerceIn(0f, (priceBottom - pillH).coerceAtLeast(0f))

                    drawRoundRect(
                        color = AccentBlue,
                        topLeft = Offset(pillX, pillY),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                    )
                    drawText(
                        textLayoutResult = pillLayout,
                        topLeft = Offset(
                            x = pillX + ((pillW - pillLayout.size.width) / 2f).coerceAtLeast(0f),
                            y = pillY + padV
                        )
                    )
                }

                // Touch/drag crosshair
                if (safeSelectedIndex != null) {
                    val candle = klines[safeSelectedIndex]
                    val centerX = safeSelectedIndex * slotWidth + slotWidth / 2f
                    val closeY = priceToY(candle.close)

                    drawLine(
                        color = GrayText.copy(alpha = 0.7f),
                        start = Offset(centerX, priceTop),
                        end = Offset(centerX, volBottom),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(3.dp.toPx(), 3.dp.toPx()),
                            0f
                        )
                    )
                    drawLine(
                        color = GrayText.copy(alpha = 0.45f),
                        start = Offset(0f, closeY),
                        end = Offset(plotWidth, closeY),
                        strokeWidth = 1f
                    )
                    drawCircle(
                        color = GoldNeutral,
                        radius = 3.dp.toPx(),
                        center = Offset(centerX, closeY)
                    )
                }
            }
        }
    }
}

@Composable
private fun OhlcReadoutItem(
    label: String,
    value: String,
    valueColor: Color = LightText
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = GrayText,
            fontSize = 10.sp
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.merge(TabularStyle),
            color = valueColor,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            maxLines = 1
        )
    }
}

private fun xToCandleIndex(x: Float, chartWidth: Float, count: Int): Int? {
    if (chartWidth <= 0f || count <= 0) return null
    val clampedX = x.coerceIn(0f, chartWidth - 0.01f)
    return ((clampedX / chartWidth) * count).toInt().coerceIn(0, count - 1)
}
