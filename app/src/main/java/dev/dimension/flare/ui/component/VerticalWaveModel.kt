package dev.dimension.flare.ui.component

import androidx.compose.ui.geometry.Rect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// Libraries.dev, distortion-waves/src/model.ts (Vertical, no tilt).
// Copyright (c) 2026 Jakub Antalik. MIT license in assets/licenses/distortion-waves.txt.
internal data class VerticalWaveFrame(
    val time: Float,
    val radius: Float,
    val spine: Float,
    val squash: Float,
    val moved: Float,
    val energy: Float,
    val swell: Float,
    val gravity: Float,
    val glow: Float,
    val clearRadius: Float,
    val hairClearRadius: Float,
    val rim: Float,
)

internal class VerticalWaveModel(
    val width: Float,
    val height: Float,
    val centerX: Float,
    val centerY: Float,
    val sourceWidth: Float,
    sourceHeight: Float,
    val cornerRadius: Float,
    val scale: Float = 1f,
) {
    private val start = min(sourceWidth, sourceHeight) / 2.0
    private val spine = sourceWidth / 2.0 - start
    private val reach = hypot(max(centerX, width - centerX) * 1.4, max(centerY, height - centerY).toDouble())
    private val perimeter = 2.0 * (width + height - 4 * cornerRadius + PI * cornerRadius)
    val thinScale = sqrt(scale)

    fun frame(seconds: Float): VerticalWaveFrame {
        val t = seconds.toDouble().coerceIn(0.0, DURATION_MS / 1000.0)
        val flight = t - GATHER
        val gathered = smooth(0.0, GATHER, t)
        val travel = (flight / 2.28).coerceIn(0.0, 1.0)
        val moved = ease(travel, 0.22, 1.0, 0.36, 1.0)
        val settling = 1 - smooth(0.2, 0.55, travel)
        val launchGlow = 0.5 * 0.33
        val glow =
            if (flight < 0) {
                launchGlow * gathered
            } else {
                (launchGlow + (1 - launchGlow) * smooth(0.0, 0.07, travel)) * settling
            }
        val end = reach + (22 + 60) * 1.4 + 100
        val radius = if (flight < 0) start + 56 * (1 - gathered) else start + (end - start) * moved

        // The thin highlight lingers after the broader glow has left the edge.
        fun clear(progress: Double): Float {
            val from = start - 343
            val to = reach + (343 + 22) * 1.4
            return (from + (to - from) * ease(progress, 0.42, 0.0, 0.58, 1.0)).toFloat()
        }
        return VerticalWaveFrame(
            time = t.toFloat(),
            radius = radius.toFloat(),
            spine = (spine * (1 - smooth(0.0, 0.45, moved))).toFloat(),
            squash = (1 + 0.4 * smooth(0.0, 0.5, moved)).toFloat(),
            moved = moved.toFloat(),
            energy = (smooth(0.0, 0.05, travel) * settling).toFloat(),
            swell = (22 * smooth(0.0, 0.3, moved)).toFloat(),
            gravity = (24 * gathered * (1 - smooth(0.0, 0.22, flight))).toFloat(),
            glow = glow.toFloat(),
            clearRadius = clear((flight + 0.35) / 3.03),
            hairClearRadius = clear((flight + 0.35 - 0.47) / 3.0),
            rim = (0.82 * smooth(0.0, 0.1, travel) * (1 - smooth(0.9, 1.0, t * 1000 / DURATION_MS))).toFloat(),
        )
    }

    // Seven moving regions of extra thickness along the window perimeter.
    fun fillLumps(
        seconds: Float,
        out: FloatArray,
    ) {
        val time = seconds.toDouble()
        for (i in 0 until 7) {
            val a = hash(i * 12.9898 + 1.3)
            val b = hash(i * 78.233 + 4.1)
            val c = hash(i * 39.425 + 2.7)
            val breath = 0.43 * sin(time * (1.1 + 1.2 * a) * 1.6 + i * 2.4)
            out[3 * i] = (perimeter * (i + 0.35 * a) / 7 + time * (-22 + 44 * b) * 2.2).toFloat()
            out[3 * i + 1] = (perimeter / 7 * (0.2 + 0.25 * c)).toFloat()
            out[3 * i + 2] = ((0.2 + 2.6 * b) * (1 + breath)).toFloat()
        }
    }

    fun interface ParticleDrawer {
        fun draw(
            x: Float,
            y: Float,
            diameter: Float,
            alpha: Float,
        )
    }

    fun forEachParticle(
        frame: VerticalWaveFrame,
        draw: ParticleDrawer,
    ) {
        val t = frame.time.toDouble()
        val flight = t - GATHER
        if (flight >= 2.19) return
        for (p in particles) {
            if (flight >= p.life) continue
            val twinkle = 0.5 + 0.5 * sin(t * p.twinkleRate + p.phase)
            val glint = p.brightness * (0.7 + 0.3 * twinkle)
            val x: Double
            val y: Double
            val alpha: Double
            if (flight <= 0) {
                val hops = t / p.hop + p.hopOffset
                val count = floor(hops)
                val along = hops - count
                val hopping = smooth(0.0, 0.25, along) * (1 - smooth(0.55, 1.0, along))
                alpha = smooth(0.0, GATHER * 0.35, t) * hopping * (1 - smooth(GATHER * 0.75, GATHER, t)) * glint
                val seed = p.index * 12.9898 + count * 78.233
                val offset = (hash(seed + 37.719) * 2 - 1) * (sourceWidth / 2.0 + 24)
                val away = 54 + 96 * hash(seed + 2 * 37.719)
                val dx = offset.coerceIn(-spine, spine) - offset
                val progress = 30 * along * along / hypot(dx, away)
                x = centerX + offset + dx * progress
                y = centerY - start - away + away * progress
            } else {
                alpha = (1 - smooth(p.life * 0.55, p.life, flight)) * glint
                val sway = p.sway * sin(p.swayRate * flight + p.phase) * min(flight / 0.25, 1.0)
                val widening = 1 + 0.22 * frame.moved * p.pace
                x = centerX + p.column * sourceWidth / 2 * widening + sway
                val bow = 1 - 0.3 * p.column * p.column
                y = centerY - (start + (frame.radius - start) * p.pace) * bow - p.drift * flight
            }
            if (alpha > 0.002) draw.draw(x.toFloat(), y.toFloat(), p.diameter / thinScale, alpha.toFloat())
        }
    }

    private class Particle(
        val index: Int,
    ) {
        private fun scatter(step: Double) = (index * step) % 1

        val column = (scatter(0.7548776662) * 2 - 1) * 0.92
        val pace = 0.35 + 0.72 * sqrt(scatter(0.8191725134))
        val drift = 15 + 50 * scatter(0.6710436067)
        val sway = 3 + 11 * scatter(0.4142135624)
        val swayRate = 2.5 + 3.5 * scatter(0.7320508076)
        val twinkleRate = 8 + 12 * scatter(0.2360679775)
        val phase = scatter(0.6180339887) * 2 * PI
        val life = 2.19 * (0.4 + 0.6 * scatter(0.6457513111))
        val diameter = (1.8 * (0.55 + 0.45 * scatter(0.5497004779) * scatter(0.5497004779))).toFloat()
        val brightness = 0.3 + 0.7 * scatter(0.6055512755)
        val hop = 0.16 + 0.14 * scatter(0.1231056256)
        val hopOffset = scatter(0.472135955)
    }

    companion object {
        const val DURATION_MS = 3620
        internal const val GATHER = 0.5
        internal const val REVEAL_END_SECONDS = 2.85f
        private val particles = Array(64) { Particle(it + 1) }

        fun fromWindow(
            bounds: Rect,
            ring: Rect,
            density: Float,
            cornerPx: Float,
        ): VerticalWaveModel {
            // controller.ts uses the geometric mean relative to a 393 x 852 phone.
            val scale = (sqrt(bounds.width * bounds.height / (393f * 852f)) / density).coerceIn(0.6f, 2.2f)
            val px = density * scale
            val center = ring.center - bounds.topLeft
            // The Confirm card has a 338-wide source on a 380-wide surface. Keep that
            // span for the shoulders and particle fan, anchored on the measured ring.
            val span = min(bounds.width * 338f / 380f, 2 * min(center.x, bounds.width - center.x))
            return VerticalWaveModel(
                width = bounds.width / px,
                height = bounds.height / px,
                centerX = center.x / px,
                centerY = (bounds.height - center.y) / px,
                sourceWidth = span.coerceAtLeast(ring.width) / px,
                sourceHeight = ring.height / px,
                cornerRadius = cornerPx / px,
                scale = scale,
            )
        }
    }
}

private fun hash(seed: Double): Double {
    val v = sin(seed) * 43758.5453
    return v - floor(v)
}

private fun smooth(
    a: Double,
    b: Double,
    x: Double,
): Double {
    val t = ((x - a) / (b - a)).coerceIn(0.0, 1.0)
    return t * t * (3 - 2 * t)
}

// Match the 24 bisections used by the reference's CSS cubic-bezier solver.
private fun ease(
    x: Double,
    x1: Double,
    y1: Double,
    x2: Double,
    y2: Double,
): Double {
    if (x <= 0.0 || x >= 1.0) return x.coerceIn(0.0, 1.0)

    fun cubic(
        s: Double,
        a: Double,
        b: Double,
    ): Double {
        val r = 1 - s
        return 3 * r * r * s * a + 3 * r * s * s * b + s * s * s
    }
    var low = 0.0
    var high = 1.0
    repeat(24) {
        val mid = (low + high) * 0.5
        if (cubic(mid, x1, x2) < x) low = mid else high = mid
    }
    return cubic((low + high) * 0.5, y1, y2)
}
