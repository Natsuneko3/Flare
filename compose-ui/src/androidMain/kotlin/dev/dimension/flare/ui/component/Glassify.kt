package dev.dimension.flare.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState

/** Draws Clear Liquid Glass over a separate backdrop or uses a crystal-clear optical fallback when unavailable. */
@Composable
public fun Glassify(
    hazeState: HazeState?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    shape: RoundedCornerShape = RoundedCornerShape(50),
    color: Color = Color.White.copy(alpha = CLEAR_GLASS_DEFAULT_TINT_ALPHA),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    shadowElevation: Dp = 4.dp,
    content: @Composable () -> Unit,
) {
    GlassControlSurface(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        color = color,
        contentColor = contentColor,
        hazeState = hazeState,
        elevation = shadowElevation,
        content = content,
    )
}

@Composable
public fun Glassify(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RectangleShape,
    color: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = contentColorFor(color),
    @Suppress("UNUSED_PARAMETER") tonalElevation: Dp = 4.dp,
    shadowElevation: Dp = 4.dp,
    @Suppress("UNUSED_PARAMETER") border: BorderStroke? = null,
    @Suppress("UNUSED_PARAMETER") interactionSource: MutableInteractionSource? = null,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable () -> Unit,
) {
    val roundedShape = (shape as? RoundedCornerShape) ?: RoundedCornerShape(24.dp)
    GlassControlSurface(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = roundedShape,
        color = Color.White.copy(alpha = CLEAR_GLASS_DEFAULT_TINT_ALPHA),
        contentColor = contentColor,
        hazeState = LocalSurfaceHazeState.current,
        elevation = shadowElevation,
    ) {
        Box(contentAlignment = contentAlignment) {
            content()
        }
    }
}

@Composable
public fun Glassify(
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    color: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = contentColorFor(color),
    @Suppress("UNUSED_PARAMETER") tonalElevation: Dp = 4.dp,
    shadowElevation: Dp = 4.dp,
    @Suppress("UNUSED_PARAMETER") border: BorderStroke? = null,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable () -> Unit,
) {
    val roundedShape = (shape as? RoundedCornerShape) ?: RoundedCornerShape(24.dp)
    GlassControlSurface(
        onClick = null,
        modifier = modifier,
        enabled = true,
        shape = roundedShape,
        color = Color.White.copy(alpha = CLEAR_GLASS_DEFAULT_TINT_ALPHA),
        contentColor = contentColor,
        hazeState = LocalSurfaceHazeState.current,
        elevation = shadowElevation,
    ) {
        Box(contentAlignment = contentAlignment) {
            content()
        }
    }
}
