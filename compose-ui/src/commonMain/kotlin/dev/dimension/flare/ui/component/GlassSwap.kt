package dev.dimension.flare.ui.component

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.dimension.flare.ui.component.platform.platformReducesMotion

public enum class GlassTempo(
    internal val duration: Int,
) {
    Default(400),
    Quick(250),
}

private val glassEntranceEasing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

internal expect fun glassGraphemes(text: String): List<String>

private class GlassEntrance(
    initialTime: Float,
) {
    var elapsed by mutableFloatStateOf(initialTime)
}

private class GlassEntranceHistory : RememberObserver {
    var rendered = false

    override fun onRemembered() = Unit

    override fun onForgotten() {
        rendered = false
    }

    override fun onAbandoned() {
        rendered = false
    }
}

@Composable
private fun glassEntrance(
    value: Any?,
    duration: Int,
    reduced: Boolean,
): GlassEntrance {
    val history = remember { GlassEntranceHistory() }
    val initial = remember(value) { !history.rendered }
    val entrance = remember(value) { GlassEntrance(if (initial || reduced) Float.POSITIVE_INFINITY else 0f) }
    SideEffect { history.rendered = true }
    LaunchedEffect(entrance, duration, reduced) {
        if (initial || reduced) {
            entrance.elapsed = Float.POSITIVE_INFINITY
        } else if (entrance.elapsed.isFinite()) {
            val started = withFrameNanos { it }
            do {
                val now = withFrameNanos { it }
                entrance.elapsed = (now - started) / 1e6f
            } while (entrance.elapsed < duration)
            entrance.elapsed = Float.POSITIVE_INFINITY
        }
    }
    return entrance
}

@Composable
public fun GlassSwap(
    value: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
    tempo: GlassTempo = GlassTempo.Default,
    softWrap: Boolean = false,
    overflow: TextOverflow = TextOverflow.Clip,
    blur: Boolean = true,
) {
    val graphemes = remember(value) { glassGraphemes(value) }
    val duration = glassLabelEntranceMillis(graphemes.size, tempo)
    val entrance = glassEntrance(value, duration, platformReducesMotion())
    if (entrance.elapsed >= duration || value.isBlank()) {
        BasicText(value, modifier = modifier, style = style, softWrap = softWrap, overflow = overflow)
    } else {
        Box(modifier.clearAndSetSemantics { text = AnnotatedString(value) }) {
            val animated = if (blur) Modifier.glassFeather() else Modifier
            Row(animated) {
                graphemes.forEachIndexed { index, glyph ->
                    val progress = glassEntranceEasing.transform(((entrance.elapsed - index * 10f) / tempo.duration).coerceIn(0f, 1f))
                    val color = style.color
                    val brightness = 0.92f + 0.08f * progress
                    val glyphStyle =
                        if (color == Color.Unspecified) {
                            style
                        } else {
                            style.copy(
                                color =
                                    color.copy(
                                        red = color.red * brightness,
                                        green = color.green * brightness,
                                        blue =
                                            color.blue * brightness,
                                    ),
                            )
                        }
                    BasicText(
                        text = glyph,
                        modifier =
                            Modifier
                                .graphicsLayer {
                                    alpha = progress
                                    compositingStrategy = CompositingStrategy.ModulateAlpha
                                }.then(if (blur) Modifier.glassEntranceBlur(10.dp * (1f - progress)) else Modifier),
                        style = glyphStyle,
                        softWrap = false,
                    )
                }
            }
        }
    }
}

internal fun glassLabelEntranceMillis(
    graphemes: Int,
    tempo: GlassTempo,
): Int = tempo.duration + (graphemes - 1).coerceAtLeast(0) * 10

@Composable
public fun GlassSwapIcon(
    identity: Any?,
    modifier: Modifier = Modifier,
    tempo: GlassTempo = GlassTempo.Default,
    content: @Composable () -> Unit,
) {
    val entrance = glassEntrance(identity, tempo.duration, platformReducesMotion())
    val amount = glassEntranceEasing.transform((entrance.elapsed / tempo.duration).coerceIn(0f, 1f))
    val effect =
        if (amount >= 1f) {
            Modifier
        } else {
            Modifier
                .graphicsLayer {
                    alpha = amount
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    translationY = 4.dp.toPx() * (1f - amount)
                }.glassEntranceBlur(3.dp * (1f - amount))
        }
    Box(modifier.then(effect)) { content() }
}

private val hasGlassRenderBlur by lazy { BlurEffect(1f, 1f).isSupported() }

private fun Modifier.glassEntranceBlur(radius: Dp): Modifier {
    if (radius <= 0.dp) return this
    if (hasGlassRenderBlur) return blur(radius, BlurredEdgeTreatment.Unbounded)
    return drawWithContent {
        val pixels = radius.toPx()
        val bounds = Rect(Offset.Zero, size).inflate(pixels)
        val sample = Paint().apply { blendMode = BlendMode.Plus }
        drawIntoCanvas { canvas ->
            canvas.saveLayer(bounds, Paint())
            for (x in -1..1) {
                for (y in -1..1) {
                    sample.alpha = (if (x == 0) 0.5f else 0.25f) * (if (y == 0) 0.5f else 0.25f)
                    canvas.saveLayer(bounds, sample)
                    translate(x * pixels * 0.55f, y * pixels * 0.55f) { this@drawWithContent.drawContent() }
                    canvas.restore()
                }
            }
            canvas.restore()
        }
    }
}

private fun Modifier.glassFeather(): Modifier =
    layout { measurable, constraints ->
        val inset = 8.dp.roundToPx()
        val child =
            measurable.measure(
                Constraints(
                    maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth + 2 * inset else Constraints.Infinity,
                    maxHeight = if (constraints.hasBoundedHeight) constraints.maxHeight + 2 * inset else Constraints.Infinity,
                ),
            )
        layout(
            (child.width - 2 * inset).coerceIn(constraints.minWidth, constraints.maxWidth),
            (child.height - 2 * inset).coerceIn(constraints.minHeight, constraints.maxHeight),
        ) { child.place(-inset, -inset) }
    }.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val x = (8.dp.toPx() / size.width).coerceIn(0f, 0.5f)
            val y = (8.dp.toPx() / size.height).coerceIn(0f, 0.5f)
            drawRect(
                Brush.horizontalGradient(0f to Color.Transparent, x to Color.Black, 1f - x to Color.Black, 1f to Color.Transparent),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                Brush.verticalGradient(0f to Color.Transparent, y to Color.Black, 1f - y to Color.Black, 1f to Color.Transparent),
                blendMode = BlendMode.DstIn,
            )
        }.padding(8.dp)
