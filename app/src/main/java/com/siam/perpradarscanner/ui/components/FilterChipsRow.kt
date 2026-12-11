package com.siam.perpradarscanner.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.siam.perpradarscanner.data.model.ScannerFilter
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

@Composable
fun FilterChipsRow(
    selectedFilter: ScannerFilter,
    filterCounts: Map<ScannerFilter, Int>,
    onSelectFilter: (ScannerFilter) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ScannerFilter.entries.forEach { filter ->
            val selected = filter == selectedFilter
            val count = filterCounts[filter] ?: 0
            val accentColor = filterAccentColor(filter)

            val bgColor = if (selected) {
                accentColor.copy(alpha = 0.22f)
            } else {
                CardBackground
            }
            val borderColor = if (selected) accentColor else ElevatedBorder
            val textColor = if (selected) accentColor else LightText.copy(alpha = 0.85f)

            Surface(
                color = bgColor,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.clickable { onSelectFilter(filter) }
            ) {
                Text(
                    text = "${filter.label} ($count)",
                    style = MaterialTheme.typography.labelMedium.merge(TabularStyle),
                    color = if (count == 0 && !selected) GrayText else textColor,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp)
                )
            }
        }
    }
}

private fun filterAccentColor(filter: ScannerFilter): Color = when (filter) {
    ScannerFilter.ALL -> AccentBlue
    ScannerFilter.PINNED_ONLY -> GoldNeutral
    ScannerFilter.VOL_ACTIVE -> GreenPositive
    ScannerFilter.EARLY_BULL_ONLY -> EmeraldBull
    ScannerFilter.CLEAN_EARLY_BULL -> GreenPositive
    ScannerFilter.A_PLUS_LONG -> GreenPositive
    ScannerFilter.NEAR_EARLY_BULL -> GoldNeutral
    ScannerFilter.EARLY_BEAR_ONLY -> CoralNegative
    ScannerFilter.CLEAN_EARLY_BEAR -> CoralNegative
    ScannerFilter.A_PLUS_SHORT -> CoralNegative
    ScannerFilter.HIGH_TRADEABILITY -> AccentBlue
}
