package dev.dimension.flare.ui.component

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Isolates a visual backdrop layer from interactive glass controls floating above it
 * so controls refract the underlying banner/artwork without sampling themselves.
 */
@Composable
public expect fun GlassBackdropSection(
    modifier: Modifier = Modifier,
    backdrop: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
)
