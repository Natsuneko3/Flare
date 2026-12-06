package dev.dimension.flare.ui.component

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState

/** The backdrop belongs to a sibling layer, never an ancestor capturing this control. */
public val LocalSurfaceHazeState: ProvidableCompositionLocal<HazeState?> = compositionLocalOf { null }

/** Indicates that controls are hosted inside a merged [GlassButtonGroup] capsule. */
public val LocalInsideGlassButtonGroup: ProvidableCompositionLocal<Boolean> = compositionLocalOf { false }

internal val GlassPill: RoundedCornerShape = RoundedCornerShape(50)
internal const val TEXT_CONTRAST: Float = 4.5f
internal const val GLASS_PRESS_SCALE: Float = 1.045f
internal const val GLASS_PRESS_DAMPING_RATIO: Float = 0.56f
internal const val GLASS_PRESS_STIFFNESS: Float = 460f
internal const val GLASS_OPAQUE_FALLBACK_ALPHA: Float = 0.90f
internal const val GLASS_CRYSTAL_FALLBACK_ALPHA: Float = 0.06f
internal const val GLASS_CAUSTIC_LIGHT_TOP_ALPHA: Float = 0.68f
internal const val GLASS_CAUSTIC_DARK_TOP_ALPHA: Float = 0.48f
internal const val GLASS_CAUSTIC_MID_ALPHA: Float = 0.05f
internal const val GLASS_CAUSTIC_LIGHT_BOTTOM_ALPHA: Float = 0.30f
internal const val GLASS_CAUSTIC_DARK_BOTTOM_ALPHA: Float = 0.22f

@Composable
public fun GlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    hazeState: HazeState? = LocalSurfaceHazeState.current,
    color: Color = Color.White.copy(alpha = CLEAR_GLASS_DEFAULT_TINT_ALPHA),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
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
    color: Color = Color.White.copy(alpha = CLEAR_GLASS_DEFAULT_TINT_ALPHA),
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable () -> Unit,
) {
    if (LocalInsideGlassButtonGroup.current) {
        GlassGroupActionItem(
            onClick = onClick,
            modifier = modifier.defaultMinSize(minWidth = 40.dp, minHeight = 40.dp),
            enabled = enabled,
            contentColor = contentColor,
            content = content,
        )
    } else {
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
}

/**
 * Merged navigation bar / HUD Clear Liquid Glass capsule that groups multiple action icons
 * into one continuous water-droplet lens while giving each pressed item an independent liquid glow.
 */
@Composable
public fun GlassButtonGroup(
    modifier: Modifier = Modifier,
    hazeState: HazeState? = LocalSurfaceHazeState.current,
    elevation: Dp = 3.dp,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable RowScope.() -> Unit,
) {
    SubcomposeLayout(modifier = modifier) { constraints ->
        val itemsPlaceables =
            subcompose("group_items") {
                CompositionLocalProvider(
                    LocalInsideGlassButtonGroup provides true,
                    LocalContentColor provides contentColor,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        content = content,
                    )
                }
            }.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }

        val rawWidth = itemsPlaceables.maxOfOrNull { it.width } ?: 0
        val rawHeight = itemsPlaceables.maxOfOrNull { it.height } ?: 0
        if (rawWidth <= 0 || rawHeight <= 0) {
            layout(0, 0) {}
        } else {
            val horizontalPad = 4.dp.roundToPx()
            val totalWidth = (rawWidth + horizontalPad * 2).coerceIn(constraints.minWidth, constraints.maxWidth)
            val totalHeight = rawHeight.coerceIn(constraints.minHeight, constraints.maxHeight)
            val surfaceConstraints = Constraints.fixed(totalWidth, totalHeight)
            val backgroundPlaceables =
                subcompose("group_backdrop") {
                    GlassControlSurface(
                        onClick = null,
                        modifier = Modifier.fillMaxSize(),
                        enabled = true,
                        shape = GlassPill,
                        color = Color.White.copy(alpha = CLEAR_GLASS_DEFAULT_TINT_ALPHA),
                        contentColor = contentColor,
                        hazeState = hazeState,
                        elevation = elevation,
                    ) {}
                }.map { it.measure(surfaceConstraints) }

            layout(totalWidth, totalHeight) {
                backgroundPlaceables.forEach { it.placeRelative(0, 0) }
                val itemX = (totalWidth - rawWidth) / 2
                val itemY = (totalHeight - rawHeight) / 2
                itemsPlaceables.forEach { it.placeRelative(itemX, itemY) }
            }
        }
    }
}

@Composable
public fun GlassFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = LocalSurfaceHazeState.current,
    elevation: Dp = 5.dp,
    badgeIcon: Boolean = true,
    content: @Composable () -> Unit,
) {
    GlassControlSurface(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minWidth = 56.dp, minHeight = 56.dp),
        enabled = true,
        shape = CircleShape,
        color = Color.White.copy(alpha = CLEAR_GLASS_DEFAULT_TINT_ALPHA),
        contentColor = MaterialTheme.colorScheme.onSurface,
        hazeState = hazeState,
        elevation = elevation,
    ) {
        if (badgeIcon) {
            GlassLeadingIconBadge(
                size = 30.dp,
                icon = content,
            )
        } else {
            content()
        }
    }
}

@Composable
public fun GlassFloatingActionButton(
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    text: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    hazeState: HazeState? = LocalSurfaceHazeState.current,
    elevation: Dp = 5.dp,
    badgeIcon: Boolean = true,
) {
    TintedGlassButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 56.dp),
        enabled = true,
        color = Color.White.copy(alpha = CLEAR_GLASS_DEFAULT_TINT_ALPHA),
        contentColor = MaterialTheme.colorScheme.onSurface,
        contentPadding =
            if (badgeIcon) {
                PaddingValues(start = 12.dp, top = 8.dp, end = 20.dp, bottom = 8.dp)
            } else {
                PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            },
        hazeState = hazeState,
        elevation = elevation,
    ) {
        if (badgeIcon) {
            GlassLeadingIconBadge(
                size = 32.dp,
                icon = icon,
            )
        } else {
            icon()
        }
        Box(Modifier.padding(start = 10.dp)) { text() }
    }
}

@Composable
internal fun GlassLeadingDotBadge(
    color: Color,
    glowColor: Color = color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .size(8.dp)
                .drawBehind {
                    drawCircle(
                        brush =
                            Brush.radialGradient(
                                0f to glowColor.copy(alpha = 0.45f),
                                1f to Color.Transparent,
                            ),
                        radius = size.minDimension * 1.15f,
                    )
                }.background(color = color, shape = CircleShape),
    )
}

@Composable
public fun GlassLeadingIconBadge(
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 30.dp,
    enabled: Boolean = true,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.surface.luminance() < 0.5f
    val baseContainer =
        if (containerColor != Color.Unspecified) {
            containerColor
        } else if (dark) {
            Color.White
        } else {
            scheme.primary
        }
    val baseContent =
        if (contentColor != Color.Unspecified) {
            contentColor
        } else if (dark) {
            scheme.primary
        } else {
            Color.White
        }
    val resolvedContainer = if (enabled) baseContainer else baseContainer.copy(alpha = 0.38f)
    val resolvedContent = if (enabled) baseContent else baseContent.copy(alpha = 0.38f)
    Box(
        modifier =
            modifier
                .size(size)
                .then(
                    if (enabled) {
                        Modifier.shadow(
                            elevation = 2.dp,
                            shape = CircleShape,
                            clip = false,
                            ambientColor = resolvedContainer.copy(alpha = 0.28f),
                            spotColor = resolvedContainer.copy(alpha = 0.34f),
                        )
                    } else {
                        Modifier
                    },
                ).background(color = resolvedContainer, shape = CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides resolvedContent) {
            icon()
        }
    }
}

@Composable
internal fun GlassGroupActionItem(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentColor: Color = LocalContentColor.current,
    shape: RoundedCornerShape = CircleShape,
    content: @Composable () -> Unit,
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
        label = "Glass group item scale",
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec =
            if (motionReduced) {
                snap()
            } else {
                spring(dampingRatio = GLASS_PRESS_DAMPING_RATIO, stiffness = GLASS_PRESS_STIFFNESS)
            },
        label = "Glass group item glow",
    )
    val resolvedForeground = if (enabled) contentColor else contentColor.copy(alpha = 0.38f)
    Box(
        modifier =
            modifier
                .semantics { role = Role.Button }
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }.clip(shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ).drawWithCache {
                    val outline = shape.createOutline(size, layoutDirection, this)
                    val rimBrush =
                        Brush.linearGradient(
                            0f to Color.White.copy(alpha = 0.52f * glowAlpha),
                            0.5f to Color.White.copy(alpha = 0.06f * glowAlpha),
                            1f to Color.White.copy(alpha = 0.24f * glowAlpha),
                            start = Offset.Zero,
                            end = Offset(size.width, size.height),
                        )
                    onDrawBehind {
                        if (glowAlpha > 0.005f) {
                            val centerPoint =
                                if (pressOffset != Offset.Unspecified) {
                                    pressOffset
                                } else {
                                    center
                                }
                            drawRect(
                                brush =
                                    Brush.radialGradient(
                                        0f to Color.White.copy(alpha = 0.28f * glowAlpha),
                                        0.6f to resolvedForeground.copy(alpha = 0.12f * glowAlpha),
                                        1f to Color.Transparent,
                                        center = centerPoint,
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
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides resolvedForeground) {
            content()
        }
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
    borderWidth: Dp = 0.75.dp,
    elevation: Dp = 0.dp,
    content: @Composable RowScope.() -> Unit,
) {
    val opaque = glassNeedsOpaqueSurface()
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
        val currentForeground = LocalContentColor.current
        val baseStyle = MaterialTheme.typography.labelLarge
        val textStyle =
            if (opaque || !enabled) {
                baseStyle
            } else {
                baseStyle.copy(shadow = glassTextShadow(currentForeground))
            }
        ProvideTextStyle(textStyle) {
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
    borderWidth: Dp = 0.75.dp,
    elevation: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val surface = MaterialTheme.colorScheme.surface
    val onSurface = MaterialTheme.colorScheme.onSurface
    val dark = surface.luminance() < 0.5f
    val opaque = glassNeedsOpaqueSurface()
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressed = enabled && isPressed
    val motionReduced = glassReducesMotion()
    var pressOffset by remember { mutableStateOf(Offset.Unspecified) }
    if (onClick != null) {
        LaunchedEffect(interactionSource) {
            interactionSource.interactions.collect { interaction ->
                if (interaction is PressInteraction.Press) {
                    pressOffset = interaction.pressPosition
                }
            }
        }
    }

    val scaled =
        if (onClick != null && !motionReduced) {
            val scale by animateFloatAsState(
                targetValue = if (pressed) GLASS_PRESS_SCALE else 1f,
                animationSpec = spring(dampingRatio = GLASS_PRESS_DAMPING_RATIO, stiffness = GLASS_PRESS_STIFFNESS),
                label = "Glass liquid press scale",
            )
            modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
        } else {
            modifier
        }

    val glowAlpha by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec =
            if (motionReduced) {
                snap()
            } else {
                spring(dampingRatio = GLASS_PRESS_DAMPING_RATIO, stiffness = GLASS_PRESS_STIFFNESS)
            },
        label = "Glass press radial glow",
    )

    val desired = if (contentColor == Color.Unspecified) onSurface else contentColor
    val opaqueBase =
        if (enabled) {
            val candidate = if (color == Color.Unspecified) surface else color.copy(alpha = 0.18f).compositeOver(surface)
            candidate
        } else {
            onSurface.copy(alpha = 0.12f).compositeOver(surface)
        }
    val foreground =
        when {
            !enabled -> onSurface.copy(alpha = 0.38f)
            opaque -> resolveAccessibleForeground(desired = desired, background = opaqueBase, fallback = onSurface)
            else -> desired
        }

    val causticTopAlpha =
        if (pressed) {
            0.84f
        } else if (dark) {
            GLASS_CAUSTIC_DARK_TOP_ALPHA
        } else {
            GLASS_CAUSTIC_LIGHT_TOP_ALPHA
        }
    val causticBottomAlpha = if (dark) GLASS_CAUSTIC_DARK_BOTTOM_ALPHA else GLASS_CAUSTIC_LIGHT_BOTTOM_ALPHA
    val accentTint = if (color != Color.Unspecified && color.alpha < 1f) color else Color.White
    val bottomCausticColor =
        if (color != Color.Unspecified && color.red > color.blue + 0.25f) {
            color.copy(alpha = causticBottomAlpha.coerceAtLeast(0.32f))
        } else {
            Color.White.copy(alpha = causticBottomAlpha)
        }

    val border =
        BorderStroke(
            borderWidth,
            if (opaque) {
                Brush.linearGradient(
                    listOf(foreground.copy(alpha = 0.65f), foreground.copy(alpha = 0.45f)),
                )
            } else {
                Brush.linearGradient(
                    0f to Color.White.copy(alpha = causticTopAlpha),
                    0.5f to Color.White.copy(alpha = GLASS_CAUSTIC_MID_ALPHA),
                    1f to bottomCausticColor,
                    start = Offset.Zero,
                    end = Offset.Infinite,
                )
            },
        )

    val controlModifier =
        if (enabled && !opaque && elevation > 0.dp) {
            scaled.shadow(
                elevation = elevation,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = if (dark) 0.26f else 0.12f),
                spotColor = Color.Black.copy(alpha = if (dark) 0.32f else 0.16f),
            )
        } else {
            scaled
        }

    val useOpticalHaze = !opaque && hazeState != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val glassContent: @Composable () -> Unit = {
        Box(contentAlignment = Alignment.Center) {
            val backdropModifier =
                when {
                    opaque -> {
                        Modifier.background(opaqueBase.copy(alpha = GLASS_OPAQUE_FALLBACK_ALPHA))
                    }

                    useOpticalHaze -> {
                        Modifier.opticalGlass(
                            hazeState = hazeState,
                            shape = shape,
                            tint = resolveClearGlassTint(tint = color, dark = dark),
                            control = true,
                        )
                    }

                    else -> {
                        Modifier.crystalGlassFallback(
                            shape = shape,
                            dark = dark,
                            accent = accentTint,
                        )
                    }
                }
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .then(backdropModifier)
                        .drawWithCache {
                            onDrawWithContent {
                                drawContent()
                                if (glowAlpha > 0.005f && !opaque) {
                                    val centerPoint =
                                        if (pressOffset != Offset.Unspecified) {
                                            pressOffset
                                        } else {
                                            center
                                        }
                                    drawRect(
                                        brush =
                                            Brush.radialGradient(
                                                0f to Color.White.copy(alpha = 0.30f * glowAlpha),
                                                0.55f to accentTint.copy(alpha = 0.12f * glowAlpha),
                                                1f to Color.Transparent,
                                                center = centerPoint,
                                                radius = (size.maxDimension * 0.9f).coerceAtLeast(1f),
                                            ),
                                    )
                                }
                            }
                        },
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

private fun Modifier.crystalGlassFallback(
    shape: RoundedCornerShape,
    dark: Boolean,
    accent: Color,
): Modifier =
    drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val tintMid =
            if (accent == Color.Unspecified) {
                Color.White.copy(alpha = 0.03f)
            } else {
                accent.copy(alpha = accent.alpha.coerceIn(0.02f, GLASS_CRYSTAL_FALLBACK_ALPHA))
            }
        val bodyBrush =
            Brush.linearGradient(
                0f to Color.White.copy(alpha = GLASS_CRYSTAL_FALLBACK_ALPHA),
                0.5f to tintMid,
                1f to Color.White.copy(alpha = if (dark) 0.04f else GLASS_CRYSTAL_FALLBACK_ALPHA),
                start = Offset.Zero,
                end = Offset(size.width, size.height),
            )
        val innerArcBrush =
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.68f to Color.Transparent,
                1f to Color.White.copy(alpha = if (dark) 0.18f else 0.28f),
                startY = 0f,
                endY = size.height,
            )
        val innerArcStroke = Stroke(width = 1.1.dp.toPx())
        onDrawBehind {
            drawOutline(outline = outline, brush = bodyBrush)
            drawOutline(outline = outline, brush = innerArcBrush, style = innerArcStroke)
        }
    }

internal fun resolveAccessibleForeground(
    desired: Color,
    background: Color,
    fallback: Color = Color.White,
): Color =
    when {
        glassContrast(desired, background) >= TEXT_CONTRAST -> desired
        glassContrast(fallback, background) >= TEXT_CONTRAST -> fallback
        glassContrast(Color.White, background) >= TEXT_CONTRAST -> Color.White
        else -> Color.Black
    }

internal fun glassTextShadow(foreground: Color): Shadow =
    if (foreground.luminance() > 0.5f) {
        Shadow(
            color = Color.Black.copy(alpha = 0.30f),
            offset = Offset(0f, 1f),
            blurRadius = 4f,
        )
    } else {
        Shadow(
            color = Color.White.copy(alpha = 0.50f),
            offset = Offset(0f, 0.5f),
            blurRadius = 4f,
        )
    }

internal fun glassContrast(
    foreground: Color,
    background: Color,
): Float {
    val foregroundLuminance = foreground.compositeOver(background).luminance() + 0.05f
    val backgroundLuminance = background.luminance() + 0.05f
    return maxOf(foregroundLuminance, backgroundLuminance) / minOf(foregroundLuminance, backgroundLuminance)
}
