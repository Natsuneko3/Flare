package dev.dimension.flare.ui.component

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState

/** The backdrop belongs to a sibling layer, never an ancestor capturing this control. */
public val LocalSurfaceHazeState: ProvidableCompositionLocal<HazeState?> = compositionLocalOf { null }

private val GlassPill = RoundedCornerShape(50)
private const val TEXT_CONTRAST = 4.5f
private const val BACKDROP_TINT_OPACITY = 0.84f

@Composable
public fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hazeState: HazeState? = LocalSurfaceHazeState.current,
    color: Color = MaterialTheme.colorScheme.primaryContainer,
    contentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    content: @Composable RowScope.() -> Unit,
) {
    TintedGlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        color = color,
        contentColor = contentColor,
        contentPadding = ButtonDefaults.ContentPadding,
        hazeState = hazeState,
        elevation = 3.dp,
        content = content,
    )
}

@Composable
public fun GlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hazeState: HazeState? = LocalSurfaceHazeState.current,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable () -> Unit,
) {
    GlassControlSurface(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minWidth = 40.dp, minHeight = 40.dp),
        enabled = enabled,
        shape = CircleShape,
        color = color,
        contentColor = contentColor,
        hazeState = hazeState,
        elevation = 3.dp,
        content = content,
    )
}

@Composable
public fun GlassFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = LocalSurfaceHazeState.current,
    elevation: Dp = 5.dp,
    content: @Composable () -> Unit,
) {
    GlassControlSurface(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minWidth = 56.dp, minHeight = 56.dp),
        enabled = true,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        hazeState = hazeState,
        elevation = elevation,
        content = content,
    )
}

@Composable
public fun GlassFloatingActionButton(
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    text: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = LocalSurfaceHazeState.current,
    elevation: Dp = 5.dp,
) {
    TintedGlassButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 56.dp),
        enabled = true,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        contentPadding = PaddingValues(horizontal = 16.dp),
        hazeState = hazeState,
        elevation = elevation,
    ) {
        icon()
        Box(Modifier.padding(start = 12.dp)) { text() }
    }
}

@Composable
internal fun TintedGlassButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    color: Color,
    contentColor: Color,
    contentPadding: PaddingValues,
    hazeState: HazeState? = LocalSurfaceHazeState.current,
    borderWidth: Dp = 0.65.dp,
    elevation: Dp = 0.dp,
    content: @Composable RowScope.() -> Unit,
) {
    GlassControlSurface(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = GlassPill,
        color = color,
        contentColor = contentColor,
        hazeState = hazeState,
        borderWidth = borderWidth,
        elevation = elevation,
    ) {
        ProvideTextStyle(MaterialTheme.typography.labelLarge) {
            Row(
                modifier =
                    Modifier
                        .defaultMinSize(minWidth = ButtonDefaults.MinWidth, minHeight = ButtonDefaults.MinHeight)
                        .padding(contentPadding),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

@Composable
internal fun GlassControlSurface(
    onClick: (() -> Unit)?,
    modifier: Modifier,
    enabled: Boolean,
    shape: RoundedCornerShape,
    color: Color,
    contentColor: Color,
    hazeState: HazeState?,
    borderWidth: Dp = 0.65.dp,
    elevation: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val opaque = glassNeedsOpaqueSurface()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressed = enabled && isPressed
    val motionReduced = glassReducesMotion()
    val scaled =
        if (onClick != null && !motionReduced) {
            val scale by animateFloatAsState(
                targetValue = if (pressed) 0.96f else 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                label = "Glass press",
            )
            modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
        } else {
            modifier
        }

    val base = if (enabled) color.compositeOver(surface) else onSurface.copy(alpha = 0.12f).compositeOver(surface)
    val desired = if (contentColor == Color.Unspecified) onSurface else contentColor
    val foreground =
        when {
            !enabled -> onSurface.copy(alpha = 0.38f)
            glassContrast(desired, base) >= TEXT_CONTRAST -> desired
            glassContrast(Color.White, base) >= TEXT_CONTRAST -> Color.White
            else -> Color.Black
        }
    val pressedTop = readableTint(base, Color.White, 0.14f, foreground)
    val restingTop = readableTint(base, Color.White, 0.09f, foreground)
    val top = if (pressed) pressedTop else restingTop
    val bottom = readableTint(base, Color.Black, 0.055f, foreground)
    val opacity =
        if (hazeState != null && enabled && !opaque && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            glassBackdropOpacity(foreground, listOf(restingTop, pressedTop, bottom))
        } else {
            1f
        }
    val dark = base.luminance() < 0.35f
    val border =
        BorderStroke(
            borderWidth,
            if (opaque) {
                Brush.verticalGradient(listOf(foreground.copy(alpha = 0.65f), foreground.copy(alpha = 0.45f)))
            } else {
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(
                            alpha =
                                if (pressed) {
                                    0.86f
                                } else if (dark) {
                                    0.48f
                                } else {
                                    0.77f
                                },
                        ),
                        Color.White.copy(alpha = if (dark) 0.19f else 0.34f),
                        foreground.copy(alpha = if (dark) 0.22f else 0.55f),
                    ),
                )
            },
        )
    val controlModifier =
        if (enabled && !opaque && elevation > 0.dp) {
            scaled.shadow(elevation, shape, clip = false, ambientColor = base, spotColor = base)
        } else {
            scaled
        }
    val glassContent: @Composable () -> Unit = {
        Box(contentAlignment = Alignment.Center) {
            val backdrop =
                if (opacity < 1f && hazeState != null) {
                    Modifier.opticalGlass(hazeState, shape, base, control = true)
                } else {
                    Modifier
                }
            Box(
                Modifier.matchParentSize().then(backdrop).background(
                    Brush.verticalGradient(listOf(top.copy(alpha = opacity), bottom.copy(alpha = opacity))),
                ),
            )
            content()
        }
    }
    if (onClick == null) {
        Surface(
            modifier = controlModifier,
            color = Color.Transparent,
            shape = shape,
            contentColor = foreground,
            border = border,
            content = glassContent,
        )
    } else {
        Surface(
            onClick = onClick,
            modifier = controlModifier.semantics { role = Role.Button },
            enabled = enabled,
            color = Color.Transparent,
            shape = shape,
            contentColor = foreground,
            interactionSource = interactionSource,
            border = border,
            content = glassContent,
        )
    }
}

private fun readableTint(
    base: Color,
    highlight: Color,
    fraction: Float,
    foreground: Color,
): Color {
    val tint = lerp(base, highlight, fraction)
    return if (glassContrast(foreground, tint) >= TEXT_CONTRAST) tint else base
}

// Check both extremes of the unknown backdrop. Keep opacity stable throughout a press.
internal fun glassBackdropOpacity(
    foreground: Color,
    tints: List<Color>,
): Float =
    if (tints.all { tint ->
            glassContrast(foreground, tint.copy(alpha = BACKDROP_TINT_OPACITY).compositeOver(Color.Black)) >= TEXT_CONTRAST &&
                glassContrast(foreground, tint.copy(alpha = BACKDROP_TINT_OPACITY).compositeOver(Color.White)) >= TEXT_CONTRAST
        }
    ) {
        BACKDROP_TINT_OPACITY
    } else {
        1f
    }

internal fun glassContrast(
    foreground: Color,
    background: Color,
): Float {
    val foregroundLuminance = foreground.compositeOver(background).luminance() + 0.05f
    val backgroundLuminance = background.luminance() + 0.05f
    return maxOf(foregroundLuminance, backgroundLuminance) / minOf(foregroundLuminance, backgroundLuminance)
}
