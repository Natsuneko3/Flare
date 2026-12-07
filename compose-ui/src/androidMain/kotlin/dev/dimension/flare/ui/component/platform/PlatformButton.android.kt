package dev.dimension.flare.ui.component.platform

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import dev.dimension.flare.ui.component.CLEAR_GLASS_DEFAULT_TINT_ALPHA
import dev.dimension.flare.ui.component.CLEAR_GLASS_DESTRUCTIVE_TINT_ALPHA
import dev.dimension.flare.ui.component.GLASS_PRESS_DAMPING_RATIO
import dev.dimension.flare.ui.component.GLASS_PRESS_SCALE
import dev.dimension.flare.ui.component.GLASS_PRESS_STIFFNESS
import dev.dimension.flare.ui.component.GlassGroupActionItem
import dev.dimension.flare.ui.component.GlassIconButton
import dev.dimension.flare.ui.component.GlassLeadingDotBadge
import dev.dimension.flare.ui.component.GlassLeadingIconBadge
import dev.dimension.flare.ui.component.GlassPill
import dev.dimension.flare.ui.component.LocalInsideGlassButtonGroup
import dev.dimension.flare.ui.component.LocalSurfaceHazeState
import dev.dimension.flare.ui.component.TintedGlassButton
import dev.dimension.flare.ui.component.glassReducesMotion

// Android callers can customize padding without changing the shared button signatures.
@Composable
internal actual fun PlatformButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable RowScope.() -> Unit,
) {
    PlatformButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = ButtonDefaults.ContentPadding,
        content = content,
    )
}

/**
 * Primary Clear Liquid Glass CTA capsule featuring an embedded high-contrast leading badge
 * (Apple Control Center Wi-Fi capsule style) rather than painting the glass solid.
 */
@Composable
public fun PlatformButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    showLeadingBadge: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val badgeColor = if (dark) Color.White else colors.primary
    TintedGlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        color = Color.White.copy(alpha = CLEAR_GLASS_DEFAULT_TINT_ALPHA),
        contentColor = if (dark) Color.White else colors.onSurface,
        contentPadding = contentPadding,
        elevation = 3.dp,
    ) {
        if (showLeadingBadge) {
            GlassLeadingDotBadge(
                color = if (enabled) badgeColor else badgeColor.copy(alpha = 0.38f),
                glowColor = colors.primary,
            )
            Spacer(Modifier.width(8.dp))
        }
        content()
    }
}

/**
 * Primary Clear Liquid Glass CTA capsule with a 28dp solid circular leading icon badge.
 */
@Composable
public fun PlatformButton(
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    text: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    TintedGlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        color = Color.White.copy(alpha = CLEAR_GLASS_DEFAULT_TINT_ALPHA),
        contentColor = if (dark) Color.White else colors.onSurface,
        contentPadding = PaddingValues(start = 8.dp, top = 6.dp, end = 18.dp, bottom = 6.dp),
        elevation = 3.dp,
    ) {
        GlassLeadingIconBadge(
            size = 28.dp,
            enabled = enabled,
            icon = icon,
        )
        Box(Modifier.padding(start = 10.dp)) {
            text()
        }
    }
}

@Composable
internal actual fun PlatformFilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable RowScope.() -> Unit,
) {
    PlatformFilledTonalButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = ButtonDefaults.ContentPadding,
        content = content,
    )
}

@Composable
public fun PlatformFilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    TintedGlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        color = Color.White.copy(alpha = 0.05f),
        contentColor = colors.onSurface,
        contentPadding = contentPadding,
        elevation = 2.dp,
        content = content,
    )
}

@Composable
internal actual fun PlatformOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable RowScope.() -> Unit,
) {
    PlatformOutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = ButtonDefaults.ContentPadding,
        content = content,
    )
}

@Composable
public fun PlatformOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    TintedGlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        color = Color.White.copy(alpha = CLEAR_GLASS_DEFAULT_TINT_ALPHA),
        contentColor = colors.onSurface,
        contentPadding = contentPadding,
        borderWidth = 0.90.dp,
        content = content,
    )
}

@Composable
internal actual fun PlatformErrorButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable RowScope.() -> Unit,
) {
    PlatformErrorButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = ButtonDefaults.ContentPadding,
        content = content,
    )
}

@Composable
public fun PlatformErrorButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < 0.5f
    val errorForeground = if (dark) lerp(colors.error, Color.White, 0.24f) else colors.error
    TintedGlassButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        color = colors.error.copy(alpha = CLEAR_GLASS_DESTRUCTIVE_TINT_ALPHA),
        contentColor = errorForeground,
        contentPadding = contentPadding,
        elevation = 2.dp,
    ) {
        GlassLeadingDotBadge(
            color = if (enabled) colors.error else colors.error.copy(alpha = 0.38f),
            glowColor = colors.error,
        )
        Spacer(Modifier.width(8.dp))
        content()
    }
}

@Composable
internal actual fun PlatformTextButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable RowScope.() -> Unit,
) {
    PlatformTextButtonImpl(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        content = content,
    )
}

@Composable
public fun PlatformTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    PlatformTextButtonImpl(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentPadding = contentPadding,
        content = content,
    )
}

@Composable
private fun PlatformTextButtonImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressed = enabled && isPressed
    val motionReduced = glassReducesMotion()
    var pressOffset by remember { mutableStateOf(Offset.Unspecified) }
    LaunchedEffect(interactionSource) {
        interactionSource.interactions.collect { interaction ->
            if (interaction is PressInteraction.Press) {
                pressOffset = interaction.pressPosition
            }
        }
    }
    val scale by animateFloatAsState(
        targetValue = if (pressed && !motionReduced) GLASS_PRESS_SCALE else 1f,
        animationSpec =
            if (motionReduced) {
                snap()
            } else {
                spring(dampingRatio = GLASS_PRESS_DAMPING_RATIO, stiffness = GLASS_PRESS_STIFFNESS)
            },
        label = "TextButton liquid scale",
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec =
            if (motionReduced) {
                snap()
            } else {
                spring(dampingRatio = GLASS_PRESS_DAMPING_RATIO, stiffness = GLASS_PRESS_STIFFNESS)
            },
        label = "TextButton liquid glow",
    )
    val primary = MaterialTheme.colorScheme.primary
    TextButton(
        onClick = onClick,
        modifier =
            modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.drawWithCache {
                    val outline = GlassPill.createOutline(size, layoutDirection, this)
                    val rimBrush =
                        Brush.linearGradient(
                            0f to Color.White.copy(alpha = 0.50f * glowAlpha),
                            0.5f to Color.White.copy(alpha = 0.05f * glowAlpha),
                            1f to primary.copy(alpha = 0.24f * glowAlpha),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height),
                        )
                    onDrawBehind {
                        if (glowAlpha > 0.005f) {
                            val centerPoint = if (pressOffset != Offset.Unspecified) pressOffset else center
                            drawOutline(
                                outline = outline,
                                brush =
                                    Brush.radialGradient(
                                        0f to Color.White.copy(alpha = 0.24f * glowAlpha),
                                        0.6f to primary.copy(alpha = 0.14f * glowAlpha),
                                        1f to Color.Transparent,
                                        center = centerPoint,
                                        radius = (size.maxDimension * 0.9f).coerceAtLeast(1f),
                                    ),
                            )
                            drawOutline(
                                outline = outline,
                                brush = rimBrush,
                                style = Stroke(width = 0.75.dp.toPx()),
                            )
                        }
                    }
                },
        enabled = enabled,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        colors = ButtonDefaults.textButtonColors(containerColor = Color.Transparent),
        content = content,
    )
}

@Composable
internal actual fun PlatformIconButton(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    PlatformIconButtonImpl(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        interactionSource = null,
        content = content,
    )
}

@Composable
public fun PlatformIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    PlatformIconButtonImpl(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        interactionSource = interactionSource,
        content = content,
    )
}

@Composable
private fun PlatformIconButtonImpl(
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    interactionSource: MutableInteractionSource?,
    content: @Composable () -> Unit,
) {
    val surfaceHazeState = LocalSurfaceHazeState.current
    val insideGroup = LocalInsideGlassButtonGroup.current
    when {
        insideGroup -> {
            GlassGroupActionItem(
                onClick = onClick,
                modifier = modifier.defaultMinSize(minWidth = 40.dp, minHeight = 40.dp),
                enabled = enabled,
                content = content,
            )
        }

        surfaceHazeState != null -> {
            GlassIconButton(
                onClick = onClick,
                modifier = modifier,
                enabled = enabled,
                hazeState = surfaceHazeState,
                content = content,
            )
        }

        else -> {
            // Inside LazyColumn / timeline rows: zero resting blur to preserve 120fps scrolling,
            // blooming a lightweight liquid capsule glow on press.
            val resolvedInteractionSource = interactionSource ?: remember { MutableInteractionSource() }
            val isPressed by resolvedInteractionSource.collectIsPressedAsState()
            val pressed = enabled && isPressed
            val motionReduced = glassReducesMotion()
            val scale by animateFloatAsState(
                targetValue = if (pressed && !motionReduced) GLASS_PRESS_SCALE else 1f,
                animationSpec =
                    if (motionReduced) {
                        snap()
                    } else {
                        spring(dampingRatio = GLASS_PRESS_DAMPING_RATIO, stiffness = GLASS_PRESS_STIFFNESS)
                    },
                label = "IconButton liquid scale",
            )
            val glowAlpha by animateFloatAsState(
                targetValue = if (pressed) 1f else 0f,
                animationSpec =
                    if (motionReduced) {
                        snap()
                    } else {
                        spring(dampingRatio = GLASS_PRESS_DAMPING_RATIO, stiffness = GLASS_PRESS_STIFFNESS)
                    },
                label = "IconButton liquid glow",
            )
            val onSurface = MaterialTheme.colorScheme.onSurface
            IconButton(
                onClick = onClick,
                modifier =
                    modifier
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }.drawWithCache {
                            val outline = CircleShape.createOutline(size, layoutDirection, this)
                            val rimBrush =
                                Brush.linearGradient(
                                    0f to Color.White.copy(alpha = 0.52f * glowAlpha),
                                    0.5f to Color.White.copy(alpha = 0.05f * glowAlpha),
                                    1f to onSurface.copy(alpha = 0.20f * glowAlpha),
                                    start = Offset.Zero,
                                    end = Offset(size.width, size.height),
                                )
                            onDrawBehind {
                                if (glowAlpha > 0.005f) {
                                    drawOutline(
                                        outline = outline,
                                        brush =
                                            Brush.radialGradient(
                                                0f to Color.White.copy(alpha = 0.26f * glowAlpha),
                                                0.65f to onSurface.copy(alpha = 0.12f * glowAlpha),
                                                1f to Color.Transparent,
                                                center = center,
                                                radius = (size.maxDimension * 0.85f).coerceAtLeast(1f),
                                            ),
                                    )
                                    drawOutline(
                                        outline = outline,
                                        brush = rimBrush,
                                        style = Stroke(width = 0.75.dp.toPx()),
                                    )
                                }
                            }
                        },
                enabled = enabled,
                interactionSource = resolvedInteractionSource,
                colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Transparent),
                content = content,
            )
        }
    }
}
