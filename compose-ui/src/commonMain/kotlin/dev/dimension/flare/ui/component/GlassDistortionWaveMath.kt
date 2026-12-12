package dev.dimension.flare.ui.component

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Distortion Waves optical and motion model ported from Jakub Antalik's
 * Libraries.dev (DistortionWavesKit / packages/distortion-waves), MIT License.
 * Copyright (c) 2026 Jakub Antalik.
 */

public enum class GlassDistortionWaveType {
    Vertical,
    VerticalDown,
    Horizontal,
    Center,
}

public enum class GlassDistortionWaveAppearance {
    Automatic,
    Light,
    Dark,
    ;

    public fun isLight(surfaceIsLight: Boolean): Boolean =
        when (this) {
            Automatic -> surfaceIsLight
            Light -> true
            Dark -> false
        }
}

public data class GlassDistortionWaveRect(
    public val x: Float,
    public val y: Float,
    public val width: Float,
    public val height: Float,
) {
    public val midX: Float get() = x + width * 0.5f
    public val midY: Float get() = y + height * 0.5f
}

public data class GlassDistortionWavePoint(
    public val x: Float,
    public val y: Float,
)

public data class GlassDistortionWaveColor(
    public val r: Double,
    public val g: Double,
    public val b: Double,
) {
    public constructor(r: Int, g: Int, b: Int) : this(r.toDouble(), g.toDouble(), b.toDouble())

    public fun mixedWith(
        other: GlassDistortionWaveColor,
        amount: Double,
    ): GlassDistortionWaveColor =
        GlassDistortionWaveColor(
            r = r + (other.r - r) * amount,
            g = g + (other.g - g) * amount,
            b = b + (other.b - b) * amount,
        )

    public fun toOklab(): FloatArray {
        fun linear(channel: Double): Double {
            val c = channel / 255.0
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        val lr = linear(r)
        val lg = linear(g)
        val lb = linear(b)
        val l = cbrt(0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb)
        val m = cbrt(0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb)
        val s = cbrt(0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb)
        return floatArrayOf(
            (0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s).toFloat(),
            (1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s).toFloat(),
            (0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s).toFloat(),
        )
    }

    public companion object {
        public val White: GlassDistortionWaveColor = GlassDistortionWaveColor(255, 255, 255)
        public val Black: GlassDistortionWaveColor = GlassDistortionWaveColor(0, 0, 0)
    }
}

public data class GlassDistortionWaveEasing(
    public val x1: Double,
    public val y1: Double,
    public val x2: Double,
    public val y2: Double,
) {
    public fun evaluate(x: Double): Double {
        if (x <= 0.0) return 0.0
        if (x >= 1.0) return 1.0
        var low = 0.0
        var high = 1.0
        repeat(24) {
            val mid = (low + high) * 0.5
            if (bezier(mid, x1, x2) < x) {
                low = mid
            } else {
                high = mid
            }
        }
        return bezier((low + high) * 0.5, y1, y2)
    }

    private fun bezier(
        s: Double,
        a: Double,
        b: Double,
    ): Double {
        val r = 1.0 - s
        return 3.0 * r * r * s * a + 3.0 * r * s * s * b + s * s * s
    }
}

public data class GlassDistortionWavePalette(
    public val colors: List<GlassDistortionWaveColor>,
    public val ahead: GlassDistortionWaveColor,
    public val behind: GlassDistortionWaveColor,
) {
    /** Returns 7 ring colors in OKLab (21 floats) + ahead (3) + behind (3) = 27 floats. */
    public fun packedOklab7(): FloatArray {
        val out = FloatArray(27)
        val source = colors.ifEmpty { listOf(ahead) }
        for (i in 0 until 7) {
            val lab = source[i % source.size].toOklab()
            out[i * 3] = lab[0]
            out[i * 3 + 1] = lab[1]
            out[i * 3 + 2] = lab[2]
        }
        val aheadLab = ahead.toOklab()
        out[21] = aheadLab[0]
        out[22] = aheadLab[1]
        out[23] = aheadLab[2]
        val behindLab = behind.toOklab()
        out[24] = behindLab[0]
        out[25] = behindLab[1]
        out[26] = behindLab[2]
        return out
    }

    public fun light(): GlassDistortionWavePalette =
        when (this) {
            Colorful -> LightColorful
            Green -> LightGreen
            Ocean -> LightOcean
            Sunset -> LightSunset
            Mono -> LightMono
            else -> this
        }

    public companion object {
        public val Colorful: GlassDistortionWavePalette =
            GlassDistortionWavePalette(
                colors =
                    listOf(
                        GlassDistortionWaveColor(255, 201, 21),
                        GlassDistortionWaveColor(126, 196, 255),
                        GlassDistortionWaveColor(180, 40, 230),
                        GlassDistortionWaveColor(235, 100, 160),
                        GlassDistortionWaveColor(255, 176, 122),
                        GlassDistortionWaveColor(154, 160, 255),
                        GlassDistortionWaveColor(127, 217, 238),
                    ),
                ahead = GlassDistortionWaveColor(255, 122, 182),
                behind = GlassDistortionWaveColor(90, 190, 255),
            )

        public val LightColorful: GlassDistortionWavePalette =
            GlassDistortionWavePalette(
                colors =
                    listOf(
                        GlassDistortionWaveColor(255, 186, 0),
                        GlassDistortionWaveColor(70, 160, 255),
                        GlassDistortionWaveColor(180, 40, 230),
                        GlassDistortionWaveColor(235, 90, 150),
                        GlassDistortionWaveColor(255, 140, 80),
                        GlassDistortionWaveColor(120, 110, 255),
                        GlassDistortionWaveColor(40, 190, 220),
                    ),
                ahead = GlassDistortionWaveColor(235, 90, 150),
                behind = GlassDistortionWaveColor(70, 160, 255),
            )

        public val Green: GlassDistortionWavePalette =
            GlassDistortionWavePalette(
                colors =
                    listOf(
                        GlassDistortionWaveColor(53, 186, 0),
                        GlassDistortionWaveColor(140, 235, 90),
                        GlassDistortionWaveColor(0, 196, 110),
                        GlassDistortionWaveColor(190, 250, 130),
                        GlassDistortionWaveColor(40, 160, 60),
                        GlassDistortionWaveColor(110, 225, 160),
                        GlassDistortionWaveColor(90, 210, 40),
                    ),
                ahead = GlassDistortionWaveColor(196, 255, 120),
                behind = GlassDistortionWaveColor(0, 150, 70),
            )

        public val LightGreen: GlassDistortionWavePalette =
            GlassDistortionWavePalette(
                colors =
                    listOf(
                        GlassDistortionWaveColor(53, 186, 0),
                        GlassDistortionWaveColor(40, 160, 60),
                        GlassDistortionWaveColor(0, 196, 110),
                        GlassDistortionWaveColor(90, 210, 40),
                        GlassDistortionWaveColor(0, 150, 70),
                        GlassDistortionWaveColor(60, 200, 120),
                        GlassDistortionWaveColor(70, 180, 20),
                    ),
                ahead = GlassDistortionWaveColor(53, 186, 0),
                behind = GlassDistortionWaveColor(0, 150, 70),
            )

        public val Ocean: GlassDistortionWavePalette =
            GlassDistortionWavePalette(
                colors =
                    listOf(
                        GlassDistortionWaveColor(40, 120, 255),
                        GlassDistortionWaveColor(90, 200, 255),
                        GlassDistortionWaveColor(20, 80, 200),
                        GlassDistortionWaveColor(120, 230, 240),
                        GlassDistortionWaveColor(60, 150, 255),
                        GlassDistortionWaveColor(150, 180, 255),
                        GlassDistortionWaveColor(0, 180, 220),
                    ),
                ahead = GlassDistortionWaveColor(150, 230, 255),
                behind = GlassDistortionWaveColor(30, 70, 220),
            )

        public val LightOcean: GlassDistortionWavePalette =
            GlassDistortionWavePalette(
                colors =
                    listOf(
                        GlassDistortionWaveColor(40, 120, 255),
                        GlassDistortionWaveColor(20, 80, 200),
                        GlassDistortionWaveColor(60, 150, 255),
                        GlassDistortionWaveColor(0, 140, 220),
                        GlassDistortionWaveColor(30, 70, 220),
                        GlassDistortionWaveColor(90, 130, 255),
                        GlassDistortionWaveColor(0, 160, 230),
                    ),
                ahead = GlassDistortionWaveColor(60, 150, 255),
                behind = GlassDistortionWaveColor(30, 70, 220),
            )

        public val Sunset: GlassDistortionWavePalette =
            GlassDistortionWavePalette(
                colors =
                    listOf(
                        GlassDistortionWaveColor(255, 140, 60),
                        GlassDistortionWaveColor(255, 90, 120),
                        GlassDistortionWaveColor(255, 200, 80),
                        GlassDistortionWaveColor(240, 70, 90),
                        GlassDistortionWaveColor(255, 170, 120),
                        GlassDistortionWaveColor(220, 90, 200),
                        GlassDistortionWaveColor(255, 120, 80),
                    ),
                ahead = GlassDistortionWaveColor(255, 220, 120),
                behind = GlassDistortionWaveColor(200, 60, 160),
            )

        public val LightSunset: GlassDistortionWavePalette =
            GlassDistortionWavePalette(
                colors =
                    listOf(
                        GlassDistortionWaveColor(255, 140, 60),
                        GlassDistortionWaveColor(255, 90, 120),
                        GlassDistortionWaveColor(240, 150, 40),
                        GlassDistortionWaveColor(240, 70, 90),
                        GlassDistortionWaveColor(255, 120, 80),
                        GlassDistortionWaveColor(220, 90, 200),
                        GlassDistortionWaveColor(235, 100, 60),
                    ),
                ahead = GlassDistortionWaveColor(255, 140, 60),
                behind = GlassDistortionWaveColor(200, 60, 160),
            )

        public val Mono: GlassDistortionWavePalette =
            GlassDistortionWavePalette(
                colors =
                    listOf(
                        GlassDistortionWaveColor(240, 240, 245),
                        GlassDistortionWaveColor(200, 205, 215),
                        GlassDistortionWaveColor(255, 255, 255),
                        GlassDistortionWaveColor(170, 175, 190),
                        GlassDistortionWaveColor(225, 228, 235),
                        GlassDistortionWaveColor(190, 195, 205),
                        GlassDistortionWaveColor(245, 245, 250),
                    ),
                ahead = GlassDistortionWaveColor(255, 255, 255),
                behind = GlassDistortionWaveColor(160, 165, 180),
            )

        public val LightMono: GlassDistortionWavePalette =
            GlassDistortionWavePalette(
                colors =
                    listOf(
                        GlassDistortionWaveColor(150, 154, 162),
                        GlassDistortionWaveColor(120, 124, 134),
                        GlassDistortionWaveColor(175, 178, 186),
                        GlassDistortionWaveColor(105, 109, 118),
                        GlassDistortionWaveColor(140, 144, 152),
                        GlassDistortionWaveColor(165, 168, 176),
                        GlassDistortionWaveColor(128, 132, 140),
                    ),
                ahead = GlassDistortionWaveColor(175, 178, 186),
                behind = GlassDistortionWaveColor(100, 104, 112),
            )
    }
}

public data class GlassDistortionWaveStyle(
    public val type: GlassDistortionWaveType = GlassDistortionWaveType.Vertical,
    public val anticipation: Double = 0.45,
    public val travel: Double = 2.28,
    public val launchGap: Double = 0.0,
    public val linger: Double = 0.22,
    public val rimFade: Double = 2.55,
    public val rimEasing: GlassDistortionWaveEasing = GlassDistortionWaveEasing(0.42, 0.0, 0.58, 1.0),
    public val returnSpeed: Double = 1.45,
    public val easing: GlassDistortionWaveEasing = GlassDistortionWaveEasing(0.22, 1.0, 0.36, 1.0),
    public val pull: Double = 24.0,
    public val inhale: Double = 56.0,
    public val gatherGlow: Double = 0.38,
    public val gatherDots: Double = 1.0,
    public val amplitude: Double = 36.0,
    public val lensWidth: Double = 150.0,
    public val aberration: Double = 0.82,
    public val swell: Double = 38.0,
    public val blur: Double = 18.0,
    public val blurAhead: Double = 90.0,
    public val blurBehind: Double = 240.0,
    public val lead: Double = 118.0,
    public val tail: Double = 295.0,
    public val strength: Double = 0.94,
    public val rimWidth: Double = 13.5,
    public val rimUnevenness: Double = 1.12,
    public val rimStrength: Double = 0.84,
    public val rimSoftness: Double = 340.0,
    public val cornerRadius: Double = 44.0,
    public val rimPulse: Double = 0.65,
    public val hairlineWidth: Double = 1.5,
    public val hairlineOpacity: Double = 0.92,
    public val hairlineWhite: Double = 0.95,
    public val hairlineLinger: Double = 0.48,
    public val hairlineFade: Double = 2.50,
    public val orientation: Double = 0.5,
    public val defaultLean: Double = -0.14,
    public val particleCount: Int = 68,
    public val particleSize: Double = 2.25,
    public val particleReach: Double = 150.0,
    public val particleFlight: Double = 30.0,
    public val particleGap: Double = 24.0,
    public val particleLife: Double = 2.25,
    public val particleSpread: Double = 1.0,
    public val holdSource: Boolean = true,
    public val palette: GlassDistortionWavePalette = GlassDistortionWavePalette.Colorful,
) {
    public val durationSeconds: Double
        get() =
            anticipation +
                maxOf(
                    travel * 0.6,
                    linger + rimFade,
                    linger + hairlineLinger + hairlineFade,
                    particleLife,
                )

    public val durationMillis: Int
        get() = (durationSeconds * 1000.0).toInt()

    public fun light(): GlassDistortionWaveStyle {
        val nextHairOpacity =
            if (palette == GlassDistortionWavePalette.Mono || palette == GlassDistortionWavePalette.LightMono) {
                0.0
            } else {
                hairlineOpacity * 0.6
            }
        return copy(
            strength = strength * 0.6,
            rimStrength = rimStrength * 0.6,
            hairlineOpacity = nextHairOpacity,
            gatherGlow = gatherGlow * 0.6,
            blur = blur * 0.35,
            blurBehind = blurBehind * 0.5,
            palette = palette.light(),
        )
    }

    public companion object {
        public val Vertical: GlassDistortionWaveStyle = GlassDistortionWaveStyle(type = GlassDistortionWaveType.Vertical)

        public val VerticalDown: GlassDistortionWaveStyle =
            GlassDistortionWaveStyle(
                type = GlassDistortionWaveType.VerticalDown,
                anticipation = 0.24,
                travel = 2.36,
                linger = 0.92,
                rimFade = 2.45,
                inhale = 48.0,
                amplitude = 38.0,
                lensWidth = 162.0,
                aberration = 0.84,
                swell = 48.0,
                blur = 26.0,
                blurAhead = 105.0,
                blurBehind = 340.0,
                lead = 118.0,
                tail = 305.0,
                strength = 0.94,
                rimWidth = 15.5,
                rimUnevenness = 1.22,
                rimStrength = 0.86,
                rimSoftness = 420.0,
                rimPulse = 0.72,
                hairlineWidth = 1.4,
                hairlineOpacity = 0.90,
                hairlineWhite = 0.92,
                hairlineLinger = 0.46,
                hairlineFade = 2.55,
                orientation = 0.68,
                defaultLean = 0.36,
                particleCount = 72,
                particleSize = 2.2,
                particleLife = 2.65,
            )

        public val Horizontal: GlassDistortionWaveStyle =
            GlassDistortionWaveStyle(
                type = GlassDistortionWaveType.Horizontal,
                anticipation = 0.36,
                travel = 2.32,
                linger = 0.45,
                rimFade = 2.55,
                amplitude = 36.0,
                lensWidth = 152.0,
                aberration = 0.82,
                swell = 42.0,
                blur = 20.0,
                blurAhead = 96.0,
                blurBehind = 260.0,
                lead = 116.0,
                tail = 295.0,
                strength = 0.94,
                rimWidth = 14.5,
                rimUnevenness = 1.18,
                rimStrength = 0.85,
                rimSoftness = 360.0,
                rimPulse = 0.68,
                hairlineWidth = 1.5,
                hairlineOpacity = 0.92,
                hairlineWhite = 0.95,
                hairlineLinger = 0.48,
                hairlineFade = 2.55,
                particleCount = 70,
                particleSize = 2.2,
                particleLife = 2.40,
            )

        public val Center: GlassDistortionWaveStyle =
            GlassDistortionWaveStyle(
                type = GlassDistortionWaveType.Center,
                anticipation = 0.25,
                travel = 3.43,
                linger = -0.35,
                rimFade = 2.51,
                hairlineLinger = 0.96,
                strength = 0.6,
                rimStrength = 0.6,
                aberration = 0.0,
                gatherGlow = 0.0,
                gatherDots = 0.0,
                defaultLean = 0.0,
                particleCount = 89,
                particleSize = 1.8,
                particleLife = 3.93,
                particleSpread = 0.64,
                holdSource = true,
                palette = GlassDistortionWavePalette.Green,
                cornerRadius = 48.0,
                pull = 14.4,
                inhale = 33.6,
                amplitude = 20.4,
                lensWidth = 90.0,
                swell = 26.0,
                blur = 10.8,
                blurAhead = 54.0,
                blurBehind = 144.0,
                lead = 78.0,
                tail = 180.0,
                rimSoftness = 205.8,
                particleReach = 90.0,
                particleFlight = 18.0,
                particleGap = 11.0,
            )

        /**
         * Full-screen / card showcase center wave aligned 1:1 with Libraries.dev's colorful
         * optical stack: organic multi-harmonic wave front, 5-tap spectral chromatic aberration,
         * progressive Gaussian blur, OKLab luminous core, star particles, and lingering 7-lump
         * irregular border glow + hairline residue.
         */
        public val CenterShowcase: GlassDistortionWaveStyle =
            GlassDistortionWaveStyle(
                type = GlassDistortionWaveType.Center,
                anticipation = 0.28,
                travel = 2.40,
                linger = 0.55,
                rimFade = 2.50,
                pull = 22.0,
                inhale = 48.0,
                gatherGlow = 0.35,
                gatherDots = 1.0,
                amplitude = 36.0,
                lensWidth = 152.0,
                aberration = 0.82,
                swell = 44.0,
                blur = 22.0,
                blurAhead = 96.0,
                blurBehind = 275.0,
                lead = 116.0,
                tail = 295.0,
                strength = 0.92,
                rimWidth = 14.5,
                rimUnevenness = 1.18,
                rimStrength = 0.85,
                rimSoftness = 370.0,
                cornerRadius = 44.0,
                rimPulse = 0.68,
                hairlineWidth = 1.5,
                hairlineOpacity = 0.92,
                hairlineWhite = 0.95,
                hairlineLinger = 0.48,
                hairlineFade = 2.55,
                defaultLean = 0.0,
                particleCount = 72,
                particleSize = 2.1,
                particleReach = 150.0,
                particleFlight = 30.0,
                particleGap = 24.0,
                particleLife = 2.50,
                particleSpread = 0.95,
                holdSource = false,
                palette = GlassDistortionWavePalette.Colorful,
            )
    }
}

private const val PHONE_REFERENCE_AREA: Double = 393.0 * 852.0

/**
 * Computes the virtual coordinate scale factor matching Libraries.dev `controller.ts`
 * (`clamp(sqrt((w * h) / (393 * 852)), 0.6, 2.2)`), so both full-screen layouts and
 * compact cards preserve the same optical wave proportions and crisp border residue.
 */
public fun computeDistortionWaveVirtualScale(
    widthDp: Float,
    heightDp: Float,
): Float {
    val w = max(widthDp.toDouble(), 1.0)
    val h = max(heightDp.toDouble(), 1.0)
    return sqrt((w * h) / PHONE_REFERENCE_AREA).coerceIn(0.6, 2.2).toFloat()
}

public fun defaultDistortionWaveSource(
    type: GlassDistortionWaveType,
    widthDp: Float,
    heightDp: Float,
): GlassDistortionWaveRect =
    when (type) {
        GlassDistortionWaveType.Center -> {
            GlassDistortionWaveRect(
                x = widthDp * 0.5f - 29f,
                y = heightDp * 0.5f - 29f,
                width = 58f,
                height = 58f,
            )
        }

        GlassDistortionWaveType.Horizontal -> {
            val len = min(heightDp * 0.5f, 240f).coerceAtLeast(40f)
            GlassDistortionWaveRect(
                x = -20f,
                y = (heightDp - len) * 0.5f,
                width = 40f,
                height = len,
            )
        }

        GlassDistortionWaveType.VerticalDown -> {
            val diameter = 44f
            val centerY = min(114f, max(heightDp * 0.16f, diameter * 0.5f))
            GlassDistortionWaveRect(
                x = widthDp * 0.5f - diameter * 0.5f,
                y = (centerY - diameter * 0.5f).coerceAtLeast(0f),
                width = diameter,
                height = diameter,
            )
        }

        GlassDistortionWaveType.Vertical -> {
            val len = min(max(widthDp - 44f, 58f), 360f)
            GlassDistortionWaveRect(
                x = (widthDp - len) * 0.5f,
                y = (heightDp - 80f).coerceAtLeast(0f),
                width = len,
                height = 54f,
            )
        }
    }

public data class GlassWaveFront(
    public val originX: Double,
    public val originY: Double,
    public val tilt: Double,
    public val spine: Double,
    public val radius: Double,
    public val moved: Double,
    public val squash: Double,
    public val time: Double,
    public val energy: Double,
    public val swell: Double,
    public val width: Double,
    public val height: Double,
    public val gravity: Double,
    public val glow: Double,
    public val clearRadius: Double,
    public val hairClearRadius: Double,
    public val rim: Double,
    public val fallen: Double,
    public val sparkle: Double,
    public val flying: Double,
    public val launched: Boolean,
    public val hasCleared: Boolean,
    public val ring: Boolean,
    public val sideways: Boolean,
    public val downward: Boolean,
    public val hold: Double,
) {
    public fun packed(): FloatArray =
        floatArrayOf(
            originX.toFloat(),
            originY.toFloat(),
            spine.toFloat(),
            radius.toFloat(),
            squash.toFloat(),
            time.toFloat(),
            energy.toFloat(),
            swell.toFloat(),
            width.toFloat(),
            height.toFloat(),
            gravity.toFloat(),
            glow.toFloat(),
            clearRadius.toFloat(),
            rim.toFloat(),
            tilt.toFloat(),
            if (ring) 1f else 0f,
            hold.toFloat(),
            if (launched) 1f else 0f,
            hairClearRadius.toFloat(),
        )

    public companion object {
        public const val COVER_ZONE: Double = 60.0
        private const val BASE_ARC_SQUASH: Double = 1.4
        private const val DOWNWARD_DOME_SQUASH: Double = 1.14
        private const val SHOWCASE_CARD_ASPECT: Double = 1.33
        private const val DOWNWARD_PHONE_ASPECT: Double = 1.85
        private const val MAX_ASPECT_SQUASH: Double = 1.68
        private const val MIN_DOWNWARD_ASPECT_SQUASH: Double = 0.96
        private const val MAX_DOWNWARD_ASPECT_SQUASH: Double = 1.08
        private const val RELEASE_SECONDS: Double = 0.22
        private const val GATHERED_GLOW_PEAK: Double = 0.5
        private const val OVERSHOOT_PT: Double = 100.0
        private const val MAX_TILT_RAD: Double = 0.45
        private const val SETTLE_START: Double = 0.22
        private const val SETTLE_END: Double = 0.58
        private const val DOWNWARD_SETTLE_START: Double = 0.30
        private const val DOWNWARD_SETTLE_END: Double = 0.68

        public fun smooth(
            a: Double,
            b: Double,
            x: Double,
        ): Double {
            val denom = b - a
            if (abs(denom) < 1e-9) return if (x >= b) 1.0 else 0.0
            val t = ((x - a) / denom).coerceIn(0.0, 1.0)
            return t * t * (3.0 - 2.0 * t)
        }

        public fun compute(
            progress: Double,
            source: GlassDistortionWaveRect,
            widthDp: Float,
            heightDp: Float,
            style: GlassDistortionWaveStyle,
            focus: GlassDistortionWavePoint? = null,
        ): GlassWaveFront {
            val totalDuration = style.durationSeconds
            val t = progress.coerceIn(0.0, 1.0) * totalDuration
            val sinceLaunch = t - style.anticipation
            val gathered = smooth(0.0, max(style.anticipation, 0.001), t)
            val x = (sinceLaunch / max(style.travel, 0.001)).coerceIn(0.0, 1.0)
            val moved = style.easing.evaluate(x)

            val ring = style.type == GlassDistortionWaveType.Center
            val sideways = style.type == GlassDistortionWaveType.Horizontal
            val downward = style.type == GlassDistortionWaveType.VerticalDown
            val w = max(widthDp.toDouble(), 1.0)
            val h = max(heightDp.toDouble(), 1.0)
            val aspectRatio = if (sideways) w / h else h / w
            val fullSquash =
                when {
                    ring -> {
                        1.0
                    }

                    downward -> {
                        val factor =
                            (aspectRatio / DOWNWARD_PHONE_ASPECT)
                                .coerceIn(MIN_DOWNWARD_ASPECT_SQUASH, MAX_DOWNWARD_ASPECT_SQUASH)
                        DOWNWARD_DOME_SQUASH * factor
                    }

                    else -> {
                        val aspectSquash = (aspectRatio / SHOWCASE_CARD_ASPECT).coerceIn(1.0, MAX_ASPECT_SQUASH)
                        BASE_ARC_SQUASH * aspectSquash
                    }
                }
            val startRadius = min(source.width, source.height).toDouble() * 0.5
            val length = (if (sideways) source.height else source.width).toDouble()
            val startSpine = if (ring) 0.0 else max(0.0, length * 0.5 - startRadius)
            val turned =
                when {
                    sideways -> PI * 0.5
                    downward -> PI
                    else -> 0.0
                }
            val spineAxisX = cos(turned)
            val spineAxisY = sin(turned)

            val lean =
                if (ring) {
                    0.0
                } else if (focus != null) {
                    val rawOff = if (sideways) (focus.y - source.midY).toDouble() else (focus.x - source.midX).toDouble()
                    val off = if (downward) -rawOff else rawOff
                    (off / max(length * 0.5, 1.0)).coerceIn(-1.0, 1.0)
                } else {
                    style.defaultLean
                }
            val pinOrigin = downward || length <= 64.0
            val fullShift = if (pinOrigin) 0.0 else lean * length * 0.5 * style.orientation
            val fullLean = lean * style.orientation * MAX_TILT_RAD
            val fullTilt = turned + fullLean
            val opening = smooth(0.0, 0.24, moved)

            val cs = cos(fullTilt)
            val sn = sin(fullTilt)
            val cornersX = doubleArrayOf(0.0, w, 0.0, w)
            val cornersY = doubleArrayOf(0.0, 0.0, h, h)
            var reach = 0.0
            for (idx in 0 until 4) {
                val dx = cornersX[idx] - source.midX.toDouble() - fullShift * spineAxisX
                val dy = cornersY[idx] - source.midY.toDouble() - fullShift * spineAxisY
                val d = hypot((cs * dx + sn * dy) * fullSquash, -sn * dx + cs * dy)
                if (d > reach) reach = d
            }

            val maxDynamicSwell = style.swell + min(reach * 0.20, 118.0)
            val crossed = reach + (maxDynamicSwell + COVER_ZONE) * fullSquash
            val settleFrom = if (downward) DOWNWARD_SETTLE_START else SETTLE_START
            val settleTo = if (downward) DOWNWARD_SETTLE_END else SETTLE_END
            val settling = 1.0 - smooth(settleFrom, settleTo, x)
            val facing = smooth(0.0, 0.1, moved)

            val originX = source.midX.toDouble() + fullShift * facing * spineAxisX
            val originY = source.midY.toDouble() + fullShift * facing * spineAxisY
            val tilt = turned + fullLean * facing
            val spine = startSpine * (1.0 - opening)
            val launchRadius = startRadius + max(style.launchGap, 0.0)
            val radius =
                if (sinceLaunch < 0.0) {
                    launchRadius + style.inhale * (1.0 - gathered)
                } else {
                    launchRadius + (crossed + OVERSHOOT_PT - launchRadius) * moved
                }
            val squashEnd = if (downward) 0.22 else 0.28
            val squash = 1.0 + (fullSquash - 1.0) * smooth(0.0, squashEnd, moved)
            val energy = smooth(0.0, 0.05, x) * settling
            val swellRampEnd = if (downward) 0.10 else 0.20
            val currentSwell = style.swell * smooth(0.0, swellRampEnd, moved)
            val gravity = style.pull * gathered * (1.0 - smooth(0.0, RELEASE_SECONDS, sinceLaunch))
            val gatheredGlow = min(GATHERED_GLOW_PEAK * max(style.gatherGlow, 0.0), 1.0)
            val glow =
                if (sinceLaunch < 0.0) {
                    gatheredGlow * gathered
                } else {
                    (gatheredGlow + (1.0 - gatheredGlow) * smooth(0.0, 0.07, x)) * settling
                }

            val clearStart = startRadius - style.rimSoftness
            val clearEnd = reach + (style.rimSoftness + maxDynamicSwell) * fullSquash
            val clearRadius =
                clearStart +
                    (clearEnd - clearStart) *
                    style.rimEasing.evaluate((sinceLaunch - style.linger) / max(style.rimFade, 0.01))
            val hairClearRadius =
                clearStart +
                    (clearEnd - clearStart) *
                    style.rimEasing.evaluate(
                        (sinceLaunch - style.linger - style.hairlineLinger) / max(style.hairlineFade, 0.01),
                    )
            val rimEndFadeStart = if (downward) 0.76 else 0.91
            val rim =
                style.rimStrength *
                    smooth(0.0, 0.09, x) *
                    (1.0 - smooth(rimEndFadeStart, 1.0, t / max(totalDuration, 0.001)))

            val falling = min(t / max(style.anticipation, 0.001), 1.0)
            val fallen = falling * falling
            val sparkle = smooth(0.0, max(style.anticipation, 0.001) * 0.35, t)

            return GlassWaveFront(
                originX = originX,
                originY = originY,
                tilt = tilt,
                spine = spine,
                radius = radius,
                moved = moved,
                squash = squash,
                time = t,
                energy = energy,
                swell = currentSwell,
                width = w,
                height = h,
                gravity = gravity,
                glow = glow,
                clearRadius = clearRadius,
                hairClearRadius = hairClearRadius,
                rim = rim,
                fallen = fallen,
                sparkle = sparkle,
                flying = max(sinceLaunch, 0.0),
                launched = sinceLaunch > 0.0,
                hasCleared = radius > crossed,
                ring = ring,
                sideways = sideways,
                downward = downward,
                hold = if (ring && style.holdSource) startRadius else 0.0,
            )
        }
    }
}

public object GlassWaveRim {
    public const val LUMP_COUNT: Int = 7

    public fun lumps(
        time: Double,
        widthDp: Double,
        heightDp: Double,
        cornerRadius: Double,
        pulse: Double = 0.0,
    ): FloatArray {
        val ex = max(widthDp * 0.5 - cornerRadius, 0.0)
        val ey = max(heightDp * 0.5 - cornerRadius, 0.0)
        val perimeter = 4.0 * (ex + ey + 0.5 * PI * cornerRadius)
        val n = LUMP_COUNT.toDouble()
        val out = FloatArray(LUMP_COUNT * 3)
        for (i in 0 until LUMP_COUNT) {
            val fi = i.toDouble()
            val a = fractHash(fi, 12.9898, 1.3)
            val b = fractHash(fi, 78.233, 4.1)
            val c = fractHash(fi, 39.425, 2.7)
            val centre = perimeter * (fi + 0.35 * a) / n + time * (-22.0 + 44.0 * b) * (1.0 + 2.0 * pulse)
            val length = perimeter / n * (0.2 + 0.25 * c)
            val breath = (0.25 + 0.3 * pulse) * sin(time * (1.1 + 1.2 * a) * (1.0 + pulse) + fi * 2.4)
            val depth = (0.2 + 2.6 * b) * (1.0 + breath)
            out[i * 3] = centre.toFloat()
            out[i * 3 + 1] = max(length, 1.0).toFloat()
            out[i * 3 + 2] = depth.toFloat()
        }
        return out
    }

    private fun fractHash(
        i: Double,
        a: Double,
        b: Double,
    ): Double {
        val x = sin(i * a + b) * 43758.5453
        return x - floor(x)
    }
}

public class GlassWaveParticle(
    index: Int,
    style: GlassDistortionWaveStyle,
) {
    private val particleIndex: Double = (index + 1).toDouble()
    private val column: Double
    private val heading: Double
    private val pace: Double
    private val drift: Double
    private val sway: Double
    private val swayRate: Double
    private val twinkleRate: Double
    private val phase: Double
    private val life: Double
    public val sizeDp: Float
    private val brightness: Double
    private val hop: Double
    private val hopOffset: Double
    private val reach: Double = style.particleReach
    private val flight: Double = style.particleFlight
    private val gap: Double = style.particleGap
    private val anticipation: Double = style.anticipation
    private val gatherDots: Double = style.gatherDots
    private val spread: Double = style.particleSpread.coerceIn(0.0, 1.0)

    init {
        fun scatter(step: Double): Double {
            val prod = particleIndex * step
            return prod - floor(prod)
        }
        column = (scatter(0.7548776662) * 2.0 - 1.0) * 0.92
        heading = scatter(0.7548776662) * 2.0 * PI
        pace = 0.35 + 0.72 * sqrt(scatter(0.8191725134))
        drift = 15.0 + 50.0 * scatter(0.6710436067)
        sway = 3.0 + 11.0 * scatter(0.4142135624)
        swayRate = 2.5 + 3.5 * scatter(0.7320508076)
        twinkleRate = 8.0 + 12.0 * scatter(0.2360679775)
        phase = scatter(0.6180339887) * 2.0 * PI
        life = style.particleLife * (0.4 + 0.6 * scatter(0.6457513111))
        val small = scatter(0.5497004779)
        sizeDp = (style.particleSize * (0.55 + 0.45 * small * small)).toFloat()
        brightness = 0.34 + 0.66 * scatter(0.6055512755)
        hop = 0.16 + 0.14 * scatter(0.1231056256)
        hopOffset = scatter(0.4721359550)
    }

    public fun opacity(front: GlassWaveFront): Float {
        val twinkle = 0.5 + 0.5 * sin(front.time * twinkleRate + phase)
        val glint = brightness * (0.7 + 0.3 * twinkle)
        val value =
            if (!front.launched) {
                val along = hopAlong(front.time)
                val hopping =
                    GlassWaveFront.smooth(0.0, 0.25, along) *
                        (1.0 - GlassWaveFront.smooth(0.55, 1.0, along))
                val ending = 1.0 - GlassWaveFront.smooth(anticipation * 0.75, anticipation, front.time)
                front.sparkle * hopping * ending * glint * gatherDots
            } else {
                val burning = 1.0 - GlassWaveFront.smooth(life * 0.55, life, front.flying)
                burning * glint
            }
        return value.coerceIn(0.0, 1.0).toFloat()
    }

    public fun positionDp(
        front: GlassWaveFront,
        source: GlassDistortionWaveRect,
    ): GlassDistortionWavePoint =
        if (front.ring) {
            if (front.launched) ringOutflow(front, source) else ringInflow(front, source)
        } else if (front.downward) {
            if (front.launched) outflow(front, source) else ringInflow(front, source)
        } else {
            if (front.launched) outflow(front, source) else inflow(front, source)
        }

    private fun hopCount(time: Double): Double = floor(time / hop + hopOffset)

    private fun hopAlong(time: Double): Double {
        val hops = time / hop + hopOffset
        return hops - floor(hops)
    }

    private fun onSource(
        source: GlassDistortionWaveRect,
        sideways: Boolean,
        along: Double,
        out: Double,
    ): GlassDistortionWavePoint =
        if (sideways) {
            GlassDistortionWavePoint(
                x = (source.midX.toDouble() + out).toFloat(),
                y = (source.midY.toDouble() + along).toFloat(),
            )
        } else {
            GlassDistortionWavePoint(
                x = (source.midX.toDouble() + along).toFloat(),
                y = (source.midY.toDouble() - out).toFloat(),
            )
        }

    private fun inflow(
        front: GlassWaveFront,
        source: GlassDistortionWaveRect,
    ): GlassDistortionWavePoint {
        val count = hopCount(front.time)
        val along = hopAlong(front.time)
        val half = (if (front.sideways) source.height else source.width).toDouble() * 0.5
        val face = (if (front.sideways) source.width else source.height).toDouble() * 0.5
        val x = (hash(particleIndex, count, 1.0) * 2.0 - 1.0) * (half + 24.0)
        val nearest = gap + flight
        val away = nearest + max(reach - nearest, 0.0) * hash(particleIndex, count, 2.0)
        val start = onSource(source, front.sideways, x, face + away)
        val corner = min(source.width, source.height).toDouble() * 0.5
        val clampedAlong = x.coerceIn(-half + corner, half - corner)
        val target = onSource(source, front.sideways, clampedAlong, face)
        val dx = (target.x - start.x).toDouble()
        val dy = (target.y - start.y).toDouble()
        val length = max(hypot(dx, dy), 1.0)
        val travelled = flight * along * along
        return GlassDistortionWavePoint(
            x = (start.x.toDouble() + dx / length * travelled).toFloat(),
            y = (start.y.toDouble() + dy / length * travelled).toFloat(),
        )
    }

    private fun outflow(
        front: GlassWaveFront,
        source: GlassDistortionWaveRect,
    ): GlassDistortionWavePoint {
        val start = min(source.width, source.height).toDouble() * 0.5
        val widening = 1.0 + FAN * front.moved * pace * spread
        val swaying = sway * sin(swayRate * front.flying + phase) * min(front.flying / 0.25, 1.0)
        val sourceHalf = (if (front.sideways) source.height else source.width).toDouble() * 0.5
        val screenHalf = max((if (front.sideways) front.height else front.width) * 0.46, sourceHalf)
        val radialExpand = ((front.radius - start) / max(screenHalf, 1.0)).coerceIn(0.0, 1.0)
        val baseHalf = sourceHalf + (screenHalf - sourceHalf) * radialExpand
        val x = column * baseHalf * widening + swaying
        val effectiveBow = BOW + 0.12 * ((front.squash - 1.4) / 0.9).coerceIn(0.0, 1.0)
        val height =
            (start + (front.radius - start) * pace * spread) * (1.0 - effectiveBow * column * column) +
                drift * front.flying * spread
        val cs = cos(front.tilt)
        val sn = sin(front.tilt)
        return GlassDistortionWavePoint(
            x = (front.originX + cs * x + sn * height).toFloat(),
            y = (front.originY + sn * x - cs * height).toFloat(),
        )
    }

    private fun ringInflow(
        front: GlassWaveFront,
        source: GlassDistortionWaveRect,
    ): GlassDistortionWavePoint {
        val count = hopCount(front.time)
        val along = hopAlong(front.time)
        val angle = hash(particleIndex, count, 1.0) * 2.0 * PI
        val nearest = min(source.width, source.height).toDouble() * 0.5 + gap + flight
        val away = nearest + max(reach - nearest, 0.0) * hash(particleIndex, count, 2.0)
        val distance = away - flight * along * along
        return GlassDistortionWavePoint(
            x = (source.midX.toDouble() + cos(angle) * distance).toFloat(),
            y = (source.midY.toDouble() + sin(angle) * distance).toFloat(),
        )
    }

    private fun ringOutflow(
        front: GlassWaveFront,
        source: GlassDistortionWaveRect,
    ): GlassDistortionWavePoint {
        val edge = min(source.width, source.height).toDouble() * 0.5
        val distance = edge + ((front.radius - edge) * pace + drift * front.flying) * spread
        val swaying = sway * sin(swayRate * front.flying + phase) * min(front.flying / 0.25, 1.0)
        val dx = cos(heading)
        val dy = sin(heading)
        return GlassDistortionWavePoint(
            x = (front.originX + dx * distance - dy * swaying).toFloat(),
            y = (front.originY + dy * distance + dx * swaying).toFloat(),
        )
    }

    public companion object {
        private const val FAN: Double = 0.22
        private const val BOW: Double = 0.3

        private fun hash(
            i: Double,
            n: Double,
            salt: Double,
        ): Double {
            val x = sin(i * 12.9898 + n * 78.233 + salt * 37.719) * 43758.5453
            return x - floor(x)
        }
    }
}
