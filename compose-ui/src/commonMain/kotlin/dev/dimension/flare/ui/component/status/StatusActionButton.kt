package dev.dimension.flare.ui.component.status

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.dimension.flare.ui.component.FAIcon
import dev.dimension.flare.ui.component.GLASS_MAX_PRESS
import dev.dimension.flare.ui.component.GlassSwap
import dev.dimension.flare.ui.component.GlassTempo
import dev.dimension.flare.ui.component.LocalTimelineAppearance
import dev.dimension.flare.ui.component.glassPointer
import dev.dimension.flare.ui.component.platform.PlatformDropdownMenu
import dev.dimension.flare.ui.component.platform.PlatformDropdownMenuScope
import dev.dimension.flare.ui.component.platform.PlatformText
import dev.dimension.flare.ui.component.platform.PlatformTextStyle
import dev.dimension.flare.ui.component.platform.platformReducesMotion
import dev.dimension.flare.ui.component.platform.rippleIndication
import dev.dimension.flare.ui.component.rememberGlassMotion
import dev.dimension.flare.ui.model.UiNumber
import dev.dimension.flare.ui.theme.PlatformContentColor
import dev.dimension.flare.ui.theme.PlatformTheme

internal fun UiNumber?.visibleActionNumber(showNumbers: Boolean): UiNumber? = this?.takeIf { showNumbers && it.humanized.isNotEmpty() }

@Composable
public fun StatusActionButton(
    icon: ImageVector,
    number: UiNumber?,
    onClicked: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = PlatformContentColor.current,
    contentDescription: String? = null,
    enabled: Boolean = true,
    withTextMinWidth: Boolean = false,
    isStretched: Boolean = false,
    iconSize: Dp = StatusComponentDefaults.actionIconSize,
    iconWidth: Dp = minOf(iconSize, StatusComponentDefaults.actionIconSlotWidth),
) {
    val interactionSource = remember { MutableInteractionSource() }
    val motionReduced = platformReducesMotion()
    val motion = rememberGlassMotion(motionReduced, pull = false)
    val appearanceSettings = LocalTimelineAppearance.current
    val iconSlotWidth = maxOf(StatusComponentDefaults.actionIconSlotWidth, iconWidth)
    val displayNumber = number.visibleActionNumber(appearanceSettings.showNumbers)
    val actionDescription = contentDescription?.takeIf { it.isNotBlank() }
    val accessibilityDescription =
        listOfNotNull(
            actionDescription,
            displayNumber?.humanized,
        ).joinToString(separator = ", ")
    val accessibilityModifier =
        if (actionDescription != null) {
            Modifier
                // Keep the action separate from the clickable post that contains it.
                .semantics(mergeDescendants = true) {}
                .clearAndSetSemantics {
                    this.contentDescription = accessibilityDescription
                    role = Role.Button
                    if (!enabled) {
                        disabled()
                    }
                    onClick {
                        if (enabled) {
                            onClicked.invoke()
                            true
                        } else {
                            false
                        }
                    }
                }
        } else {
            Modifier
        }
    val actionIcon: @Composable () -> Unit = {
        // Keep the icon mounted across scroll transitions; animate only color changes.
        val contentColor = PlatformContentColor.current
        AnimatedContent(
            color,
            transitionSpec = {
                if (targetState == contentColor) {
                    fadeIn() togetherWith fadeOut()
                } else {
                    fadeIn() +
                        scaleIn(
                            animationSpec =
                                spring(
                                    stiffness = Spring.StiffnessMediumLow,
                                    dampingRatio = Spring.DampingRatioMediumBouncy,
                                ),
                        ) togetherWith scaleOut() + fadeOut()
                }.using(SizeTransform(clip = false))
            },
        ) { color ->
            FAIcon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier =
                    Modifier
                        .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
                        .clickable(
                            onClick = onClicked,
                            enabled = enabled,
                            interactionSource = interactionSource,
                            indication =
                                rippleIndication(
                                    bounded = false,
                                    radius = 20.dp,
                                    color = Color.Unspecified,
                                ),
                        ).size(
                            width = iconSlotWidth,
                            height = maxOf(iconSize, StatusComponentDefaults.actionIconSize),
                        ).wrapContentSize()
                        .size(width = iconWidth, height = iconSize),
                tint = color,
            )
        }
    }
    Row(
        modifier =
            modifier
                .then(accessibilityModifier)
                .glassPointer(motion, enabled)
                .graphicsLayer {
                    val scale =
                        if (motionReduced) {
                            1f
                        } else {
                            minOf(
                                1f + (GLASS_MAX_PRESS - 1f) * motion.frame.press,
                                1f + 12.dp.toPx() / size.width.coerceAtLeast(1f),
                            )
                        }
                    scaleX = scale
                    scaleY = scale
                }.drawBehind {
                    val frame = motion.frame
                    if (frame.light > 0.005f || frame.flashes.isNotEmpty()) {
                        val anchor = if (frame.anchor == Offset.Unspecified) center else frame.anchor
                        val pressProgress = frame.light
                        val radius = size.height / 2f
                        val cornerRadius = CornerRadius(radius, radius)
                        frame.flashes.forEach { flash ->
                            drawRoundRect(
                                brush =
                                    Brush.radialGradient(
                                        0f to color.copy(alpha = (0.18f * flash.intensity).coerceAtMost(1f)),
                                        1f to Color.Transparent,
                                        center = if (flash.point == Offset.Unspecified) center else flash.point,
                                        radius = (size.maxDimension * flash.spread).coerceAtLeast(1f),
                                    ),
                                cornerRadius = cornerRadius,
                            )
                        }
                        drawRoundRect(
                            brush =
                                Brush.radialGradient(
                                    0f to Color.White.copy(alpha = 0.22f * pressProgress),
                                    0.65f to color.copy(alpha = 0.14f * pressProgress),
                                    1f to Color.Transparent,
                                    center = anchor,
                                    radius = (size.maxDimension * 0.9f).coerceAtLeast(1f),
                                ),
                            cornerRadius = cornerRadius,
                        )
                        drawRoundRect(
                            brush =
                                Brush.linearGradient(
                                    0f to Color.White.copy(alpha = 0.52f * pressProgress),
                                    0.5f to Color.White.copy(alpha = 0.05f * pressProgress),
                                    1f to color.copy(alpha = 0.24f * pressProgress),
                                    start = Offset.Zero,
                                    end = Offset(size.width, size.height),
                                ),
                            cornerRadius = cornerRadius,
                            style = Stroke(width = 0.75.dp.toPx()),
                        )
                    }
                }.alpha(if (enabled) 1f else 0.4f)
                .padding(StatusComponentDefaults.actionButtonPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StatusComponentDefaults.actionLabelSpacing),
    ) {
        if (withTextMinWidth && displayNumber == null) {
            Box(
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(StatusComponentDefaults.actionLabelSpacing),
                ) {
                    Spacer(Modifier.width(iconSlotWidth))
                    PlatformText(
                        "0000",
                        color = Color.Transparent,
                    )
                }
                actionIcon()
            }
        } else {
            actionIcon()
        }
        if (displayNumber != null) {
            Box(
                modifier = Modifier.align(Alignment.CenterVertically),
            ) {
                if (withTextMinWidth) {
                    PlatformText(
                        "0000",
                        color = Color.Transparent,
                    )
                }
                GlassSwap(
                    value = displayNumber.humanized,
                    style = PlatformTextStyle.current.copy(color = color),
                    tempo = GlassTempo.Quick,
                    blur = false,
                    overflow = if (isStretched) TextOverflow.Ellipsis else TextOverflow.Clip,
                    softWrap = !isStretched,
                    modifier =
                        Modifier
                            .then(if (isStretched) Modifier.clipToBounds() else Modifier)
                            .pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)
                            .clickable(
                                onClick = onClicked,
                                enabled = enabled,
                                interactionSource = interactionSource,
                                indication = null,
                            ),
                )
            }
        }
    }
}

@Composable
internal fun StatusActionGroup(
    icon: ImageVector,
    number: UiNumber?,
    iconSize: Dp,
    iconWidth: Dp,
    modifier: Modifier = Modifier,
    color: Color = PlatformContentColor.current,
    contentDescription: String? = null,
    enabled: Boolean = true,
    withTextMinWidth: Boolean = false,
    isStretched: Boolean = false,
    subMenus: @Composable PlatformDropdownMenuScope.(closeMenu: () -> Unit, isMenuShown: Boolean) -> Unit,
) {
    var showMenu by remember { mutableStateOf(false) }
    Box(
        modifier = modifier,
    ) {
        StatusActionButton(
            icon = icon,
            number = number,
            contentDescription = contentDescription,
            onClicked = {
                showMenu = true
            },
            color = color,
            enabled = enabled,
            withTextMinWidth = withTextMinWidth,
            isStretched = isStretched,
            iconSize = iconSize,
            iconWidth = iconWidth,
        )
        PlatformDropdownMenu(
            expanded = showMenu,
            onDismissRequest = { showMenu = false },
        ) {
            CompositionLocalProvider(
                PlatformContentColor provides PlatformTheme.colorScheme.text,
                PlatformTextStyle provides PlatformTheme.typography.body,
            ) {
                subMenus.invoke(
                    this,
                    { showMenu = false },
                    showMenu,
                )
            }
        }
    }
}
