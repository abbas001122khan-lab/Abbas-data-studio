package com.example.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class StudioWindowSize {
    COMPACT,
    MEDIUM,
    EXPANDED
}

fun classifyWindowWidth(maxWidth: Dp): StudioWindowSize = when {
    maxWidth < 600.dp -> StudioWindowSize.COMPACT
    maxWidth < 900.dp -> StudioWindowSize.MEDIUM
    else -> StudioWindowSize.EXPANDED
}

/**
 * Centers content horizontally inside wide laptop/desktop windows while
 * filling 100% width on phones.
 */
@Composable
fun StudioResponsiveContainer(
    modifier: Modifier = Modifier,
    maxContentWidth: Dp = 1160.dp,
    content: @Composable BoxScope.(windowSize: StudioWindowSize, availableWidth: Dp) -> Unit
) {
    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val availableWidth = maxWidth
        val windowSize = classifyWindowWidth(availableWidth)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = maxContentWidth)
                .fillMaxHeight()
        ) {
            content(windowSize, availableWidth)
        }
    }
}
