package dev.dimension.flare.ui.component

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

internal class GlassSpring(
    var x: Float = 0f,
    var v: Float = 0f,
) {
    fun snap(target: Float): Boolean {
        x = target
        v = 0f
        return false
    }
}

internal data class GlassSpringSpec(
    val omega: Float,
    val zeta: Float,
)

internal object GlassSprings {
    val press = GlassSpringSpec(16f, 0.60f)
    val hoverX = GlassSpringSpec(17f, 0.42f)
    val hoverY = GlassSpringSpec(12f, 0.34f)
    val dropletOut = GlassSpringSpec(5f, 0.72f)
    val dropletIn = GlassSpringSpec(13f, 0.70f)
    val pullRelease = GlassSpringSpec(2f * PI.toFloat() / 0.50f, 0.58f)
    val lightRise = GlassSpringSpec(2f * PI.toFloat() / 0.24f, 0.80f)
    val lightFade = GlassSpringSpec(2f * PI.toFloat() / 0.42f, 1f)

    fun pullFollow(longerSideDp: Float) = GlassSpringSpec(2f * PI.toFloat() / (0.18f + 5e-4f * longerSideDp), 1f)
}

internal fun stepSpring(
    s: GlassSpring,
    target: Float,
    spec: GlassSpringSpec,
    dt: Float,
): Boolean {
    val (omega, zeta) = spec
    val d = s.x - target
    val v = s.v
    if (zeta > 0.9995f) {
        val b = v + omega * d
        val e = exp(-omega * dt)
        s.x = target + (d + b * dt) * e
        s.v = (v - omega * b * dt) * e
    } else {
        val wd = omega * sqrt(1f - zeta * zeta)
        val b = (v + zeta * omega * d) / wd
        val e = exp(-zeta * omega * dt)
        val c = cos(wd * dt)
        val n = sin(wd * dt)
        val u = (d * c + b * n) * e
        s.x = target + u
        s.v = e * wd * (b * c - d * n) - zeta * omega * u
    }
    val scale = max(1f, abs(target))
    return if (abs(s.x - target) < 5e-4f * scale && abs(s.v) < 0.005f * scale) {
        s.snap(target)
    } else {
        true
    }
}

internal const val GLASS_MAX_PRESS = 1.08f
internal const val GLASS_MAX_HOVER = 1.04f
internal const val GLASS_HOVER_GROW = 0.08f

internal fun rubberBand(
    offset: Float,
    limit: Float,
    resistance: Float = 0.55f,
): Float = sign(offset) * limit * (1f - 1f / (abs(offset) * resistance / limit + 1f))

internal fun pullStretch(
    displacement: Float,
    velocity: Float,
    side: Float,
    most: Float,
): Float = 1f + min(most, 0.5f * abs(displacement) / side.coerceAtLeast(1f) + 7e-5f * abs(velocity))

internal fun glassSmoothstep(
    start: Float,
    end: Float,
    value: Float,
): Float {
    val t = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal fun cohesionSoftness(
    gap: Float,
    height: Float,
    maxReach: Float = 6f,
): Float {
    val soft = min(maxReach, 1.2f * height)
    return if (soft > 0f) soft * (1f - glassSmoothstep(0.5f, 1f, gap / soft)) else 0f
}

internal fun dropletBridge(
    height: Float,
    progress: Float,
): Float = height * 0.34f * glassSmoothstep(0f, 0.15f, progress) * (1f - glassSmoothstep(0.8f, 1f, progress))
