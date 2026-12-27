package dev.dimension.flare.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState

/** A source-backed glass surface; its icons and labels stay outside the optical effect. */
@Composable
internal fun GlassNavigationSurface(
    hazeState: HazeState,
    floating: Boolean,
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(50),
    tint: Color = MaterialTheme.colorScheme.surface,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
    treatment: (@Composable (Color) -> Modifier)? = null,
    content: @Composable () -> Unit,
) {
    val border =
        BorderStroke(
            0.5.dp,
            if (floating) {
                Brush.linearGradient(
                    0f to Color.White.copy(alpha = 0.58f),
                    0.36f to Color.White.copy(alpha = 0.12f),
                    0.7f to Color.Black.copy(alpha = 0.08f),
                    1f to Color.White.copy(alpha = 0.35f),
                )
            } else {
                Brush.verticalGradient(
                    listOf(Color.White.copy(alpha = 0.38f), Color.White.copy(alpha = 0.08f)),
                )
            },
        )
    val glassContent: @Composable () -> Unit = {
        val background =
            when {
                treatment != null -> treatment(tint)
                floating -> Modifier.portableDockGlass(hazeState, tint)
                else -> Modifier.navigationGlass(hazeState, shape, tint)
            }
        Box(
            modifier = if (floating) background.dockTouchLight() else background,
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
    if (onClick == null) {
        Surface(
            modifier = modifier,
            shape = shape,
            color = Color.Transparent,
            contentColor = contentColor,
            shadowElevation = 6.dp,
            border = border,
            content = glassContent,
        )
    } else {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = shape,
            color = Color.Transparent,
            contentColor = contentColor,
            shadowElevation = 6.dp,
            border = border,
            content = glassContent,
        )
    }
}

@Composable
internal fun Modifier.navigationGlass(
    hazeState: HazeState,
    shape: RoundedCornerShape,
    tint: Color = MaterialTheme.colorScheme.surface,
    dispersion: Boolean = false,
): Modifier = opticalGlass(hazeState, shape, tint, dispersion)
