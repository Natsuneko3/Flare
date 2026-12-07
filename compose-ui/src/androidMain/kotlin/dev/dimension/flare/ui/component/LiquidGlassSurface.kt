package dev.dimension.flare.ui.component

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import dev.chrisbanes.haze.HazeState
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

public enum class GlassMaterial { Clear, Tinted }

public enum class GlassSize(
    internal val height: Dp,
    internal val fontSize: TextUnit,
    internal val iconSize: Dp,
) {
    Sm(32.dp, 13.sp, 14.dp),
    Md(40.dp, 14.sp, 16.dp),
    Lg(48.dp, 15.sp, 18.dp),
    Xl(64.dp, 18.sp, 20.dp),
}

private val LocalGlassCohesion = staticCompositionLocalOf<GlassCohesion?> { null }

@Composable
public fun GlassCohesionScope(content: @Composable () -> Unit) {
    val neighbors = remember { GlassCohesion() }
    CompositionLocalProvider(LocalGlassCohesion provides neighbors, content = content)
}

internal class GlassCohesion {
    val members = mutableStateListOf<GlassCohesionMember>()
}

internal class GlassCohesionMember(
    val motion: GlassMotion,
    val action: Boolean,
) {
    var position by mutableStateOf(Offset.Zero)
    var size by mutableStateOf(Size.Zero)
}

internal data class GlassLens(
    val center: Offset,
    val half: Offset,
) {
    val rect: Rect get() = Rect(center - half, center + half)
}

internal data class GlassNeighbor(
    val lens: GlassLens,
    val bridge: Float,
    val light: Offset,
    val intensity: Float,
    val drawnOver: Boolean,
)

internal data class GlassScene(
    val lens: GlassLens,
    val droplet: Offset,
    val dropRadius: Float,
    val bridge: Float,
    val neighbors: List<GlassNeighbor>,
)

internal data class LiquidGlassStyle(
    val material: GlassMaterial,
    val surface: Color,
    val color: Color,
    val tint: Float,
    val opaque: Boolean,
    val motion: GlassMotion,
    val group: GlassCohesion?,
    val member: GlassCohesionMember,
    val reduced: Boolean,
    val sampleBackdrop: Boolean,
    val elevation: Dp,
    val pass: LiquidGlassDrawPass,
) {
    val dark: Boolean get() = surface.luminance() < 0.5f

    fun scene(
        bounds: Rect,
        density: Float,
    ): GlassScene {
        val frame = motion.frame
        val lens = lensAt(bounds, frame, member.action, density, reduced)
        val t = frame.drop.coerceIn(0f, 1f)
        val drop = Offset(bounds.right - bounds.height / 2f - 3f * density * t, bounds.center.y) + frame.pull
        val neighbors =
            if (group == null || member.size.isEmpty()) {
                emptyList()
            } else {
                val ownOrder = group.members.indexOf(member)
                group.members
                    .mapIndexedNotNull { order, other ->
                        if (other === member || other.size.isEmpty()) return@mapIndexedNotNull null
                        val offset = bounds.topLeft + other.position - member.position
                        val otherBounds = Rect(offset, other.size)
                        val otherFrame = other.motion.frame
                        val candidate = lensAt(otherBounds, otherFrame, other.action, density, reduced)
                        val gap = capsuleGap(lens, candidate)
                        val bridge = cohesionSoftness(gap, min(bounds.height, other.size.height), 6f * density)
                        if (bridge <= 0f) return@mapIndexedNotNull null
                        GlassNeighbor(
                            candidate,
                            bridge,
                            otherFrame.anchor.localTo(otherBounds),
                            0.07f * max(otherFrame.light, (otherFrame.flashes.maxOfOrNull { it.intensity } ?: 0f).coerceAtMost(1f)),
                            order > ownOrder,
                        )
                    }.sortedBy { (it.lens.center - lens.center).getDistanceSquared() }
                    .take(2)
            }
        return GlassScene(
            lens = lens,
            droplet = drop,
            dropRadius = if (member.action && t < 1f) bounds.height / 2f else 0f,
            bridge = dropletBridge(bounds.height, t),
            neighbors = neighbors,
        )
    }
}

private fun capsuleGap(
    a: GlassLens,
    b: GlassLens,
): Float {
    val radiusA = min(a.half.x, a.half.y)
    val radiusB = min(b.half.x, b.half.y)
    val x = (abs(a.center.x - b.center.x) - a.half.x - b.half.x + radiusA + radiusB).coerceAtLeast(0f)
    val y = (abs(a.center.y - b.center.y) - a.half.y - b.half.y + radiusA + radiusB).coerceAtLeast(0f)
    return sqrt(x * x + y * y) - radiusA - radiusB
}

private fun lensAt(
    bounds: Rect,
    frame: GlassFrame,
    action: Boolean,
    density: Float,
    reduced: Boolean,
): GlassLens {
    val dropPull = if (action) bounds.height * 1.25f * (1f - frame.drop.coerceIn(0f, 1f)) else 0f
    val width = (bounds.width - dropPull).coerceAtLeast(1f)
    val k = if (reduced) 1f else (1f + (GLASS_MAX_PRESS - 1f) * frame.press).coerceAtMost(1f + 12f * density / width)
    val grow = if (reduced) 0f else min(6f * density, bounds.height * GLASS_HOVER_GROW / 2f)
    val scaleX = min(6f * density, width * (GLASS_MAX_HOVER - 1f) / 2f)
    val half =
        Offset(
            min(width / 2f + 6f * density, width / 2f * k + min(grow, scaleX) * frame.hover.x) * frame.stretch.x,
            (bounds.height / 2f * k + grow * frame.hover.y) * frame.stretch.y,
        )
    return GlassLens(bounds.center - Offset(dropPull / 2f, 0f) + frame.pull, half)
}

internal class LiquidGlassDrawPass {
    var rendered = false
}

internal fun GraphicsLayerScope.applyGlassFrame(
    frame: GlassFrame,
    reduced: Boolean,
) {
    translationX = frame.pull.x
    translationY = frame.pull.y
    val bend = if (reduced) 1f else 1f + 0.025f * (frame.press + frame.hover.x)
    scaleX = bend * sqrt(frame.stretch.x)
    scaleY = bend * sqrt(frame.stretch.y)
}

@Composable
internal fun LiquidGlassSurface(
    motion: GlassMotion,
    modifier: Modifier,
    material: GlassMaterial,
    color: Color,
    tint: Float?,
    contentColor: Color,
    hazeState: HazeState?,
    enabled: Boolean,
    onClick: (() -> Unit)?,
    elevation: Dp,
    borderWidth: Dp = 0.75.dp,
    action: Boolean = false,
    trackPointer: Boolean = true,
    clickEnabled: Boolean = enabled,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val surface = colors.surface
    val dark = surface.luminance() < 0.5f
    val opaque = glassNeedsOpaqueSurface()
    val reduced = glassReducesMotion()
    val desired = if (contentColor == Color.Unspecified) colors.onSurface else contentColor
    val tintColor =
        if (color == Color.Unspecified) {
            if (material == GlassMaterial.Tinted && dark) Color.Black else Color.White
        } else {
            color
        }
    val base =
        when {
            !enabled -> colors.onSurface.copy(alpha = 0.12f).compositeOver(surface)
            material == GlassMaterial.Tinted -> tintColor.copy(alpha = 1f)
            opaque -> tintColor.copy(alpha = 0.18f).compositeOver(surface)
            else -> tintColor.copy(alpha = 1f)
        }
    val foreground =
        when {
            !enabled -> colors.onSurface.copy(alpha = 0.38f)
            opaque || material == GlassMaterial.Tinted -> resolveAccessibleForeground(desired, base, colors.onSurface)
            else -> desired
        }
    val group = LocalGlassCohesion.current.takeIf { enabled && !LocalInsideGlassButtonGroup.current }
    val member = remember(motion, action) { GlassCohesionMember(motion, action) }
    DisposableEffect(group, member) {
        group?.members?.add(member)
        onDispose { group?.members?.remove(member) }
    }
    val source = hazeState?.takeIf { material == GlassMaterial.Clear && !opaque && enabled }
    val pass = remember { LiquidGlassDrawPass() }
    val defaultTint = if (dark) 0.10f else 0.08f
    val style =
        LiquidGlassStyle(
            material = material,
            surface = surface,
            color = base,
            tint = (tint ?: color.takeIf { it != Color.Unspecified && it.alpha < 1f }?.alpha ?: defaultTint).coerceIn(0f, 1f),
            opaque = opaque || !enabled,
            motion = motion,
            group = group,
            member = member,
            reduced = reduced,
            sampleBackdrop = source != null,
            elevation = elevation,
            pass = pass,
        )
    val click =
        if (onClick == null) {
            Modifier
        } else {
            Modifier.clickable(
                interactionSource = null,
                indication = null,
                enabled = clickEnabled,
                role = Role.Button,
                onClick = onClick,
            )
        }
    val tracking =
        if (group == null) {
            Modifier
        } else {
            Modifier.onGloballyPositioned { coordinates ->
                member.position = coordinates.positionInRoot()
                member.size = coordinates.size.toSize()
            }
        }
    val pointer = if (trackPointer) Modifier.glassPointer(motion, clickEnabled && onClick != null) else Modifier
    Box(
        modifier.then(tracking).then(pointer).then(click),
        contentAlignment = Alignment.Center,
        propagateMinConstraints = action,
    ) {
        val backdrop =
            when {
                Build.VERSION.SDK_INT >= 33 -> {
                    Modifier.liquidGlassAgsl(style, source, borderWidth)
                }

                else -> {
                    val refraction =
                        if (Build.VERSION.SDK_INT >= 31 && source != null) {
                            Modifier.opticalGlass(source, GlassPill, color, control = true)
                        } else {
                            Modifier
                        }
                    Modifier
                        .drawWithContent {
                            val bounds = Rect(Offset.Zero, size)
                            val scene = style.scene(bounds, density)
                            val outline = scene.outline()
                            clipPath(outline) { this@drawWithContent.drawContent() }
                            drawLiquidGlassFallback(style, bounds, borderWidth, scene, outline)
                        }.then(refraction)
                }
            }
        Box(Modifier.matchParentSize().then(backdrop))
        CompositionLocalProvider(LocalContentColor provides foreground) {
            Box(
                modifier = Modifier.graphicsLayer { applyGlassFrame(motion.frame, reduced) },
                contentAlignment = Alignment.Center,
                propagateMinConstraints = action,
                content = content,
            )
        }
    }
}

internal fun DrawScope.drawGlassEnvironment(
    style: LiquidGlassStyle,
    bounds: Rect,
) {
    val cool = if (style.dark) Color(0xFF718AB8) else Color(0xFFBEDBFF)
    val warm = if (style.dark) Color(0xFFC4967F) else Color(0xFFFFDAC1)
    drawRect(
        Brush.linearGradient(
            0f to lerp(style.surface, cool, if (style.dark) 0.13f else 0.25f),
            0.50f to style.surface,
            1f to lerp(style.surface, warm, if (style.dark) 0.15f else 0.22f),
            start = bounds.topLeft,
            end = bounds.bottomRight,
        ),
    )
    drawRect(
        Brush.radialGradient(
            listOf(Color.White.copy(alpha = if (style.dark) 0.06f else 0.19f), Color.Transparent),
            center = Offset(bounds.left + bounds.width * 0.25f, bounds.top),
            radius = bounds.size.maxDimension.coerceAtLeast(1f),
        ),
    )
}

internal fun DrawScope.drawLiquidGlassFallback(
    style: LiquidGlassStyle,
    bounds: Rect,
    borderWidth: Dp = 0.75.dp,
    scene: GlassScene = style.scene(bounds, density),
    shape: Path = scene.outline(),
) {
    val frame = style.motion.frame
    val base =
        if (style.material == GlassMaterial.Tinted ||
            style.opaque
        ) {
            style.color
        } else {
            style.color.copy(alpha = 0.07f + style.tint * 0.33f)
        }
    drawPath(shape, base)
    val top = if (style.dark) 0.52f else 0.68f
    drawPath(
        shape,
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = top),
            0.38f to Color.Black.copy(alpha = 0.08f),
            0.66f to Color.Black.copy(alpha = 0.12f),
            1f to Color(0xFFFFEBDD).copy(alpha = 0.58f),
            startY = scene.lens.rect.top,
            endY = scene.lens.rect.bottom,
        ),
        style = Stroke(borderWidth.toPx()),
    )
    if (!style.opaque && (frame.light > 0f || frame.flashes.isNotEmpty() || scene.neighbors.isNotEmpty())) {
        clipPath(shape) {
            val longest = bounds.size.maxDimension
            frame.flashes.forEach { flash ->
                drawRadialGlassLight(flash.point.localTo(bounds), longest * flash.spread, style.color, flash.intensity * 0.12f)
            }
            drawRadialGlassLight(
                frame.anchor.localTo(bounds),
                (0.9f * longest).coerceIn(36.dp.toPx(), 180.dp.toPx()),
                Color.White,
                frame.light * if (style.dark) 0.16f else 0.30f,
            )
            scene.neighbors.forEach { drawRadialGlassLight(it.light, longest, Color.White, it.intensity) }
        }
    }
}

private fun GlassScene.outline(): Path {
    val shape = capsulePath(lens)
    if (dropRadius > 0f) {
        val drop = capsulePath(GlassLens(droplet, Offset(dropRadius, dropRadius)))
        shape.op(shape, drop, PathOperation.Union)
        if (bridge > 0f) {
            val half = Offset(bridge * 1.5f, bridge / 2f)
            val point = Offset((lens.rect.right + droplet.x - dropRadius) / 2f, droplet.y)
            shape.op(shape, capsulePath(GlassLens(point, half)), PathOperation.Union)
        }
    }
    return shape
}

private fun capsulePath(lens: GlassLens): Path =
    Path().apply { addRoundRect(RoundRect(lens.rect, CornerRadius(min(lens.half.x, lens.half.y)))) }

private fun DrawScope.drawRadialGlassLight(
    point: Offset,
    radius: Float,
    color: Color,
    intensity: Float,
) {
    if (intensity <= 0f) return
    drawRect(
        Brush.radialGradient(
            0f to color.copy(alpha = intensity.coerceAtMost(1f)),
            0.5f to color.copy(alpha = (0.24f * intensity).coerceAtMost(1f)),
            1f to Color.Transparent,
            center = point,
            radius = radius.coerceAtLeast(1f),
        ),
    )
}
