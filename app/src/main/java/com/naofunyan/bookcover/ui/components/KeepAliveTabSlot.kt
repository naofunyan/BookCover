package com.naofunyan.bookcover.ui.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics

/**
 * Keeps a tab's composition and remembered state alive while avoiding measure/layout/draw/touch
 * work when inactive. Uses unplaced children + [clearAndSetSemantics] for Compose 1.7.4 compat.
 */
@Composable
internal fun KeepAliveTabSlot(
    isSelected: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Layout(
        content = content,
        modifier = modifier
            .fillMaxSize()
            .then(if (!isSelected) Modifier.clearAndSetSemantics {} else Modifier)
    ) { measurables, constraints ->
        if (!isSelected) {
            layout(0, 0) {}
        } else {
            val placeables = measurables.map { it.measure(constraints) }
            layout(constraints.maxWidth, constraints.maxHeight) {
                placeables.forEach { it.placeRelative(0, 0) }
            }
        }
    }
}
