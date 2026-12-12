package dev.dimension.flare.ui.component

import android.graphics.BlendMode
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import android.view.RoundedCorner
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Android AGSL + hardware RenderEffect + Compose Canvas renderer ported 1:1 from
 * Jakub Antalik's Libraries.dev (DistortionWavesKit / packages/distortion-waves), MIT License.
 * Copyright (c) 2026 Jakub Antalik.
 */

private const val NEAR_BLUR_VIRTUAL_PT: Float = 7f

@Stable
public class RefreshDistortionWaveController {
    public var trigger: Int by mutableIntStateOf(0)
        private set

    public var sourceInWindowPx: GlassDistortionWaveRect? by mutableStateOf(null)
        private set

    public fun triggerWave(sourceInWindowPx: GlassDistortionWaveRect? = null) {
        this.sourceInWindowPx = sourceInWindowPx
        trigger += 1
    }
}

public val LocalRefreshDistortionWaveController: ProvidableCompositionLocal<RefreshDistortionWaveController?> =
    staticCompositionLocalOf { null }

@Composable
public fun GlassDistortionWaveBox(
    trigger: Any?,
    modifier: Modifier = Modifier,
    style: GlassDistortionWaveStyle = GlassDistortionWaveStyle.VerticalDown,
    source: GlassDistortionWaveRect? = null,
    sourceInWindowPx: GlassDistortionWaveRect? = null,
    focus: GlassDistortionWavePoint? = null,
    appearance: GlassDistortionWaveAppearance = GlassDistortionWaveAppearance.Dark,
    useWindowCorners: Boolean = false,
    cornerRadiusDp: Double? = null,
    playOnMount: Boolean = false,
    reduceMotionOverride: Boolean? = null,
    progressOverride: Float? = null,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val reduceMotion = reduceMotionOverride ?: glassReducesMotion()
    val surfaceIsLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val resolvedLight = appearance.isLight(surfaceIsLight)
    val density = LocalDensity.current.density.coerceAtLeast(1f)
    val hostView = LocalView.current
    var containerSizePx by remember { mutableStateOf(IntSize.Zero) }
    var boxOriginInWindowPx by remember { mutableStateOf(Offset.Zero) }
    var hasMounted by remember { mutableStateOf(false) }
    var lastHandledTrigger by remember { mutableStateOf(trigger) }
    var activeLightSurface by remember { mutableStateOf(resolvedLight) }
    val progressAnim = remember { Animatable(0f) }
    var isRunning by remember { mutableStateOf(false) }

    LaunchedEffect(trigger, enabled, reduceMotion, playOnMount, progressOverride, style.durationMillis) {
        if (progressOverride != null) {
            isRunning = false
            activeLightSurface = resolvedLight
            progressAnim.snapTo(progressOverride.coerceIn(0f, 1f))
            return@LaunchedEffect
        }
        val shouldStart =
            if (!hasMounted) {
                hasMounted = true
                lastHandledTrigger = trigger
                playOnMount
            } else if (trigger != lastHandledTrigger) {
                lastHandledTrigger = trigger
                true
            } else {
                false
            }
        if (!shouldStart) return@LaunchedEffect
        if (!enabled || reduceMotion) {
            isRunning = false
            progressAnim.snapTo(0f)
            return@LaunchedEffect
        }
        activeLightSurface = resolvedLight
        isRunning = true
        progressAnim.snapTo(0f)
        try {
            progressAnim.animateTo(
                targetValue = 1f,
                animationSpec =
                    tween(
                        durationMillis = style.durationMillis,
                        easing = LinearEasing,
                    ),
            )
        } finally {
            isRunning = false
            progressAnim.snapTo(0f)
        }
    }

    val scrubActive = progressOverride != null && progressOverride > 0f && progressOverride < 1f
    val waveActive =
        enabled &&
            !reduceMotion &&
            (isRunning || scrubActive) &&
            containerSizePx.width > 0 &&
            containerSizePx.height > 0
    val effectiveLight = if (progressOverride != null) resolvedLight else activeLightSurface
    val widthDp = (containerSizePx.width / density).coerceAtLeast(1f)
    val heightDp = (containerSizePx.height / density).coerceAtLeast(1f)
    val virtualScale = computeDistortionWaveVirtualScale(widthDp, heightDp)
    val virtualWidth = widthDp / virtualScale
    val virtualHeight = heightDp / virtualScale
    val pxPerPt = density * virtualScale

    val windowCornerDp =
        if (useWindowCorners) {
            resolveWindowCornerRadiusDp(hostView, density)
        } else {
            null
        }
    val effectiveStyle =
        remember(style, effectiveLight, windowCornerDp, cornerRadiusDp, widthDp, heightDp, virtualScale) {
            val adapted = if (effectiveLight) style.light() else style
            val rawCornerDp =
                when {
                    cornerRadiusDp != null && cornerRadiusDp >= 0.0 -> cornerRadiusDp
                    windowCornerDp != null && windowCornerDp > 0.0 -> windowCornerDp
                    else -> adapted.cornerRadius
                }
            val clampedCornerDp = min(rawCornerDp, min(widthDp, heightDp).toDouble() * 0.45)
            val thinScale = sqrt(virtualScale.toDouble())
            adapted.copy(
                cornerRadius = clampedCornerDp / virtualScale.toDouble(),
                hairlineWidth = adapted.hairlineWidth / thinScale,
                particleSize = adapted.particleSize / thinScale,
            )
        }
    val resolvedSource =
        remember(
            source,
            sourceInWindowPx,
            boxOriginInWindowPx,
            density,
            virtualScale,
            effectiveStyle.type,
            virtualWidth,
            virtualHeight,
        ) {
            when {
                source != null -> {
                    GlassDistortionWaveRect(
                        x = source.x / virtualScale,
                        y = source.y / virtualScale,
                        width = source.width / virtualScale,
                        height = source.height / virtualScale,
                    )
                }

                sourceInWindowPx != null -> {
                    GlassDistortionWaveRect(
                        x = (sourceInWindowPx.x - boxOriginInWindowPx.x) / pxPerPt,
                        y = (sourceInWindowPx.y - boxOriginInWindowPx.y) / pxPerPt,
                        width = sourceInWindowPx.width / pxPerPt,
                        height = sourceInWindowPx.height / pxPerPt,
                    )
                }

                else -> {
                    defaultDistortionWaveSource(effectiveStyle.type, virtualWidth, virtualHeight)
                }
            }
        }
    val resolvedFocus =
        remember(focus, virtualScale) {
            focus?.let { GlassDistortionWavePoint(it.x / virtualScale, it.y / virtualScale) }
        }
    val particles =
        remember(effectiveStyle.particleCount, effectiveStyle.particleSize, effectiveStyle.particleLife) {
            List(effectiveStyle.particleCount) { idx -> GlassWaveParticle(idx, effectiveStyle) }
        }
    val packedPalette =
        remember(effectiveStyle.palette) {
            effectiveStyle.palette.packedOklab7()
        }
    val agslHolder =
        if (Build.VERSION.SDK_INT >= 33) {
            remember { DistortionWaveAgslHolder() }
        } else {
            null
        }

    // Defer progressAnim.value reads into graphicsLayer / Canvas draw scopes so the wrapped
    // content tree incurs zero recompositions during the 3.6-4.2s wave + rim residue animation.
    val contentModifier =
        if (Build.VERSION.SDK_INT >= 33 && waveActive && agslHolder != null) {
            Modifier.applyDistortionWaveLens(
                holder = agslHolder,
                progressProvider = { progressOverride ?: progressAnim.value },
                source = resolvedSource,
                focus = resolvedFocus,
                style = effectiveStyle,
                virtualWidth = virtualWidth,
                virtualHeight = virtualHeight,
                sizePx = containerSizePx,
                pxPerPt = pxPerPt,
            )
        } else {
            Modifier
        }

    Box(
        modifier =
            modifier.onGloballyPositioned { coords ->
                containerSizePx = coords.size
                boxOriginInWindowPx = coords.positionInWindow()
            },
        propagateMinConstraints = true,
    ) {
        Box(
            modifier = contentModifier,
            propagateMinConstraints = true,
            content = content,
        )
        if (waveActive) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val progress = (progressOverride ?: progressAnim.value).coerceIn(0f, 1f)
                if (progress <= 0f || progress >= 1f) return@Canvas
                val front =
                    GlassWaveFront.compute(
                        progress = progress.toDouble(),
                        source = resolvedSource,
                        widthDp = virtualWidth,
                        heightDp = virtualHeight,
                        style = effectiveStyle,
                        focus = resolvedFocus,
                    )
                val lumps =
                    GlassWaveRim.lumps(
                        time = front.time,
                        widthDp = front.width,
                        heightDp = front.height,
                        cornerRadius = effectiveStyle.cornerRadius,
                        pulse = effectiveStyle.rimPulse,
                    )
                var drewAgslBand = false
                if (Build.VERSION.SDK_INT >= 33 && agslHolder != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                    drewAgslBand =
                        drawAgslWaveBand(
                            holder = agslHolder,
                            front = front,
                            style = effectiveStyle,
                            packedPalette = packedPalette,
                            lumps = lumps,
                            pxPerPt = pxPerPt,
                            isLight = effectiveLight,
                        )
                }
                if (!drewAgslBand) {
                    drawFallbackWaveBand(
                        front = front,
                        style = effectiveStyle,
                        lumps = lumps,
                        pxPerPt = pxPerPt,
                        isLight = effectiveLight,
                    )
                }
                drawWaveParticles(
                    front = front,
                    source = resolvedSource,
                    particles = particles,
                    pxPerPt = pxPerPt,
                    isLight = effectiveLight,
                )
            }
        }
    }
}

private fun resolveWindowCornerRadiusDp(
    view: View,
    density: Float,
): Double {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 38.0
    val insets = view.rootWindowInsets ?: return 38.0
    val topLeft = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
    val topRight = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius ?: 0
    val bottomLeft = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0
    val bottomRight = insets.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0
    val maxPx = maxOf(topLeft, topRight, bottomLeft, bottomRight)
    return if (maxPx > 0) (maxPx.toFloat() / density).toDouble().coerceIn(18.0, 64.0) else 38.0
}

@RequiresApi(33)
private class DistortionWaveAgslHolder {
    var lensShader: RuntimeShader? = null
    var nearBlurMaskShader: RuntimeShader? = null
    var farBlurMaskShader: RuntimeShader? = null
    var bandShader: RuntimeShader? = null
    var bandBrush: ShaderBrush? = null
    var lensFailed: Boolean = false
    var blurMaskFailed: Boolean = false
    var bandFailed: Boolean = false

    fun obtainLensShader(): RuntimeShader? {
        if (lensFailed) return null
        lensShader?.let { return it }
        return try {
            RuntimeShader(GLASS_DISTORTION_WAVE_LENS_AGSL).also { lensShader = it }
        } catch (e: IllegalArgumentException) {
            Log.e("GlassDistortionWave", "Lens AGSL compile failed", e)
            lensFailed = true
            null
        }
    }

    fun obtainBlurMaskShaders(): Pair<RuntimeShader, RuntimeShader>? {
        if (blurMaskFailed) return null
        val near = nearBlurMaskShader
        val far = farBlurMaskShader
        if (near != null && far != null) {
            return near to far
        }
        return try {
            val createdNear = RuntimeShader(GLASS_DISTORTION_WAVE_BLUR_MASK_AGSL)
            val createdFar = RuntimeShader(GLASS_DISTORTION_WAVE_BLUR_MASK_AGSL)
            nearBlurMaskShader = createdNear
            farBlurMaskShader = createdFar
            createdNear to createdFar
        } catch (e: IllegalArgumentException) {
            Log.e("GlassDistortionWave", "BlurMask AGSL compile failed", e)
            blurMaskFailed = true
            null
        }
    }

    fun obtainBandShaderAndBrush(): Pair<RuntimeShader, ShaderBrush>? {
        if (bandFailed) return null
        val existingShader = bandShader
        val existingBrush = bandBrush
        if (existingShader != null && existingBrush != null) {
            return existingShader to existingBrush
        }
        return try {
            val created = RuntimeShader(GLASS_DISTORTION_WAVE_BAND_AGSL)
            val brush = ShaderBrush(created)
            bandShader = created
            bandBrush = brush
            created to brush
        } catch (e: IllegalArgumentException) {
            Log.e("GlassDistortionWave", "Band AGSL compile failed", e)
            bandFailed = true
            null
        }
    }
}

@RequiresApi(33)
private fun configureBlurMaskShader(
    shader: RuntimeShader,
    front: GlassWaveFront,
    style: GlassDistortionWaveStyle,
    pxPerPt: Float,
    blurTotalVirtual: Float,
    fromVirtual: Float,
    toVirtual: Float,
) {
    shader.setFloatUniform("uPxPerPt", pxPerPt)
    shader.setFloatUniform(
        "uField0",
        front.originX.toFloat(),
        front.originY.toFloat(),
        front.spine.toFloat(),
        front.radius.toFloat(),
    )
    shader.setFloatUniform(
        "uField1",
        front.squash.toFloat(),
        front.time.toFloat(),
        front.energy.toFloat(),
        front.swell.toFloat(),
    )
    shader.setFloatUniform(
        "uField2",
        front.gravity.toFloat(),
        front.tilt.toFloat(),
        if (front.ring) 1f else 0f,
        front.hold.toFloat(),
    )
    shader.setFloatUniform(
        "uBlurRange",
        style.blurAhead.toFloat(),
        style.blurBehind.toFloat(),
    )
    shader.setFloatUniform(
        "uBlurParams",
        blurTotalVirtual,
        fromVirtual,
        toVirtual,
    )
}

@RequiresApi(33)
private fun Modifier.applyDistortionWaveLens(
    holder: DistortionWaveAgslHolder,
    progressProvider: () -> Float,
    source: GlassDistortionWaveRect,
    focus: GlassDistortionWavePoint?,
    style: GlassDistortionWaveStyle,
    virtualWidth: Float,
    virtualHeight: Float,
    sizePx: IntSize,
    pxPerPt: Float,
): Modifier =
    graphicsLayer {
        val progress = progressProvider().coerceIn(0f, 1f)
        if (progress <= 0f || progress >= 1f || sizePx.width <= 0 || sizePx.height <= 0) {
            renderEffect = null
            return@graphicsLayer
        }
        val front =
            GlassWaveFront.compute(
                progress = progress.toDouble(),
                source = source,
                widthDp = virtualWidth,
                heightDp = virtualHeight,
                style = style,
                focus = focus,
            )
        val lensActive = front.energy > 0.0005 || front.gravity > 0.01
        if (!lensActive) {
            renderEffect = null
            return@graphicsLayer
        }
        val lensShader = holder.obtainLensShader()
        if (lensShader == null) {
            renderEffect = null
            return@graphicsLayer
        }
        lensShader.setFloatUniform("uSizePx", sizePx.width.toFloat(), sizePx.height.toFloat())
        lensShader.setFloatUniform("uPxPerPt", pxPerPt)
        lensShader.setFloatUniform(
            "uField0",
            front.originX.toFloat(),
            front.originY.toFloat(),
            front.spine.toFloat(),
            front.radius.toFloat(),
        )
        lensShader.setFloatUniform(
            "uField1",
            front.squash.toFloat(),
            front.time.toFloat(),
            front.energy.toFloat(),
            front.swell.toFloat(),
        )
        lensShader.setFloatUniform(
            "uField2",
            front.gravity.toFloat(),
            front.tilt.toFloat(),
            if (front.ring) 1f else 0f,
            front.hold.toFloat(),
        )
        lensShader.setFloatUniform(
            "uLensParams",
            style.amplitude.toFloat(),
            style.lensWidth.toFloat(),
            style.aberration.toFloat(),
        )
        val lensEffect = RenderEffect.createRuntimeShaderEffect(lensShader, "content")

        // 1:1 Libraries.dev progressive Gaussian blur stack: sharp -> near blur (7pt) -> far blur
        // using hardware separable RenderEffect.createBlurEffect masked by waveBlurMask, then
        // fed into the 5-tap spectral chromatic aberration lens pass.
        val blurMasks =
            if (front.energy > 0.0005 && style.blur > 0.5) {
                holder.obtainBlurMaskShaders()
            } else {
                null
            }
        val composedEffect =
            if (blurMasks != null) {
                runCatching {
                    val nearVirtual = min(NEAR_BLUR_VIRTUAL_PT, max(style.blur.toFloat() * 0.45f, 1.5f))
                    val farVirtual = max(style.blur.toFloat(), nearVirtual + 0.5f)
                    val nearPx = (nearVirtual * pxPerPt).coerceIn(1f, 140f)
                    val farPx = (farVirtual * pxPerPt).coerceIn(nearPx + 0.5f, 220f)

                    configureBlurMaskShader(
                        shader = blurMasks.first,
                        front = front,
                        style = style,
                        pxPerPt = pxPerPt,
                        blurTotalVirtual = farVirtual,
                        fromVirtual = 0f,
                        toVirtual = nearVirtual,
                    )
                    configureBlurMaskShader(
                        shader = blurMasks.second,
                        front = front,
                        style = style,
                        pxPerPt = pxPerPt,
                        blurTotalVirtual = farVirtual,
                        fromVirtual = nearVirtual,
                        toVirtual = farVirtual,
                    )

                    val sharp = RenderEffect.createOffsetEffect(0f, 0f)
                    val nearBlur = RenderEffect.createBlurEffect(nearPx, nearPx, Shader.TileMode.CLAMP)
                    val nearMask = RenderEffect.createRuntimeShaderEffect(blurMasks.first, "content")
                    val nearLayer = RenderEffect.createChainEffect(nearMask, nearBlur)
                    val withNear = RenderEffect.createBlendModeEffect(sharp, nearLayer, BlendMode.SRC_OVER)

                    val farBlur = RenderEffect.createBlurEffect(farPx, farPx, Shader.TileMode.CLAMP)
                    val farMask = RenderEffect.createRuntimeShaderEffect(blurMasks.second, "content")
                    val farLayer = RenderEffect.createChainEffect(farMask, farBlur)
                    val progressiveBlurred = RenderEffect.createBlendModeEffect(withNear, farLayer, BlendMode.SRC_OVER)

                    RenderEffect.createChainEffect(lensEffect, progressiveBlurred)
                }.getOrDefault(lensEffect)
            } else {
                lensEffect
            }
        renderEffect = composedEffect.asComposeRenderEffect()
    }

@RequiresApi(33)
private fun DrawScope.drawAgslWaveBand(
    holder: DistortionWaveAgslHolder,
    front: GlassWaveFront,
    style: GlassDistortionWaveStyle,
    packedPalette: FloatArray,
    lumps: FloatArray,
    pxPerPt: Float,
    isLight: Boolean,
): Boolean {
    val pair = holder.obtainBandShaderAndBrush() ?: return false
    val shader = pair.first
    val brush = pair.second
    shader.setFloatUniform("uSizeDp", front.width.toFloat(), front.height.toFloat())
    shader.setFloatUniform("uPxPerPt", pxPerPt)
    shader.setFloatUniform(
        "uField0",
        front.originX.toFloat(),
        front.originY.toFloat(),
        front.spine.toFloat(),
        front.radius.toFloat(),
    )
    shader.setFloatUniform(
        "uField1",
        front.squash.toFloat(),
        front.time.toFloat(),
        front.glow.toFloat(),
        front.swell.toFloat(),
    )
    shader.setFloatUniform(
        "uField2",
        front.clearRadius.toFloat(),
        front.rim.toFloat(),
        front.tilt.toFloat(),
        if (front.ring) 1f else 0f,
    )
    shader.setFloatUniform(
        "uField3",
        front.hold.toFloat(),
        front.hairClearRadius.toFloat(),
        if (isLight) 1f else 0f,
    )
    shader.setFloatUniform(
        "uBandParams",
        style.lead.toFloat(),
        style.tail.toFloat(),
        style.strength.toFloat(),
    )
    shader.setFloatUniform(
        "uRimParams",
        style.rimWidth.toFloat(),
        style.rimSoftness.toFloat(),
        style.cornerRadius.toFloat(),
        style.rimUnevenness.toFloat(),
    )
    shader.setFloatUniform(
        "uHairParams",
        style.rimPulse.toFloat(),
        style.hairlineWidth.toFloat(),
        style.hairlineOpacity.toFloat(),
        style.hairlineWhite.toFloat(),
    )
    for (idx in 0 until 7) {
        shader.setFloatUniform(
            "pal$idx",
            packedPalette[idx * 3],
            packedPalette[idx * 3 + 1],
            packedPalette[idx * 3 + 2],
        )
        shader.setFloatUniform(
            "lump$idx",
            lumps[idx * 3],
            lumps[idx * 3 + 1],
            lumps[idx * 3 + 2],
        )
    }
    shader.setFloatUniform("palAhead", packedPalette[21], packedPalette[22], packedPalette[23])
    shader.setFloatUniform("palBehind", packedPalette[24], packedPalette[25], packedPalette[26])
    drawRect(brush = brush)
    return true
}

private fun DrawScope.drawWaveParticles(
    front: GlassWaveFront,
    source: GlassDistortionWaveRect,
    particles: List<GlassWaveParticle>,
    pxPerPt: Float,
    isLight: Boolean,
) {
    val coreColor = if (isLight) Color(0.05f, 0.05f, 0.05f, 1f) else Color.White
    val haloColor = if (isLight) Color(0.05f, 0.05f, 0.05f, 0.22f) else Color(1f, 0.96f, 1f, 0.26f)
    for (particle in particles) {
        val alpha = particle.opacity(front)
        if (alpha <= 0.002f) continue
        val pointPt = particle.positionDp(front, source)
        val center = Offset(pointPt.x * pxPerPt, pointPt.y * pxPerPt)
        if (center.x < -10f || center.x > size.width + 10f || center.y < -10f || center.y > size.height + 10f) {
            continue
        }
        val radiusPx = (particle.sizeDp * pxPerPt * 0.5f).coerceAtLeast(1.1f)
        drawCircle(
            color = haloColor.copy(alpha = (haloColor.alpha * alpha).coerceIn(0f, 1f)),
            radius = radiusPx * 1.85f,
            center = center,
        )
        drawCircle(
            color = coreColor.copy(alpha = alpha),
            radius = radiusPx,
            center = center,
        )
    }
}

private fun DrawScope.drawFallbackWaveBand(
    front: GlassWaveFront,
    style: GlassDistortionWaveStyle,
    lumps: FloatArray,
    pxPerPt: Float,
    isLight: Boolean,
) {
    val colors =
        style.palette.colors.map { c ->
            Color(
                red = (c.r / 255.0).toFloat().coerceIn(0f, 1f),
                green = (c.g / 255.0).toFloat().coerceIn(0f, 1f),
                blue = (c.b / 255.0).toFloat().coerceIn(0f, 1f),
            )
        }
    if (front.glow > 0.005) {
        val bandAlpha = (front.glow * style.strength).toFloat().coerceIn(0f, 1f)
        val centerPx = Offset(front.originX.toFloat() * pxPerPt, front.originY.toFloat() * pxPerPt)
        val radiusPx = (front.radius.toFloat() * pxPerPt).coerceAtLeast(12f)
        val leadPx = style.lead.toFloat() * pxPerPt
        val tailPx = style.tail.toFloat() * pxPerPt
        val inner = ((radiusPx - tailPx) / (radiusPx + leadPx)).coerceIn(0f, 0.85f)
        val peak = (radiusPx / (radiusPx + leadPx)).coerceIn(inner + 0.03f, 0.96f)
        val coreColor = if (isLight) colors[2 % colors.size] else Color.White
        val brush =
            Brush.radialGradient(
                colorStops =
                    arrayOf(
                        0f to Color.Transparent,
                        inner to Color.Transparent,
                        ((inner + peak) * 0.5f) to colors[1 % colors.size].copy(alpha = bandAlpha * 0.68f),
                        (peak - 0.02f).coerceAtLeast(inner) to coreColor.copy(alpha = bandAlpha * 0.72f),
                        peak to colors[3 % colors.size].copy(alpha = bandAlpha),
                        1f to Color.Transparent,
                    ),
                center = centerPx,
                radius = (radiusPx + leadPx).coerceAtLeast(24f),
            )
        drawRect(brush = brush)
    }
    if (front.rim > 0.01) {
        val rimAlpha = front.rim.toFloat().coerceIn(0f, 1f)
        val halfW = front.width * 0.5
        val halfH = front.height * 0.5
        val r = min(style.cornerRadius, min(halfW, halfH))
        val ex = max(halfW - r, 0.0)
        val ey = max(halfH - r, 0.0)
        val arc = 0.5 * PI * r
        val perimeter = max(4.0 * (ex + ey + arc), 1.0)

        // Draw each of the 7 irregular breathing/drifting rim lumps at its true perimeter location.
        for (idx in 0 until GlassWaveRim.LUMP_COUNT) {
            val rawCentre = lumps[idx * 3].toDouble()
            val lengthPt = max(lumps[idx * 3 + 1].toDouble(), 1.0)
            val depth = max(lumps[idx * 3 + 2].toDouble(), 0.05)
            val sMod = rawCentre - perimeter * floor(rawCentre / perimeter)
            val pt = pointOnRoundedPerimeter(sMod, halfW, halfH, r, ex, ey, arc)
            val distFromOrigin = hypot(pt.x - front.originX, pt.y - front.originY)
            val d = distFromOrigin - front.radius
            val reached = 1.0 - GlassWaveFront.smooth(-style.lead * 0.75, style.lead * 0.55, d)
            val kept = GlassWaveFront.smooth(-style.rimSoftness, style.rimSoftness, distFromOrigin - front.clearRadius)
            val shimmer = 0.5 + 0.5 * sin(front.time * 3.1 - (sMod / perimeter) * 4.0 * PI)
            val lumpAlpha =
                (rimAlpha * reached * kept * (0.45 + 0.55 * min(depth / 2.2, 1.0)) * (0.72 + 0.28 * shimmer))
                    .toFloat()
                    .coerceIn(0f, 0.92f)
            if (lumpAlpha <= 0.01f) continue
            val lumpRadiusPx =
                max(
                    (style.rimWidth * (1.2 + depth * style.rimUnevenness) * pxPerPt).toFloat(),
                    (lengthPt * 0.65 * pxPerPt).toFloat(),
                ).coerceAtLeast(18f)
            val lumpCenterPx = Offset(pt.x * pxPerPt, pt.y * pxPerPt)
            val lumpColor = colors[idx % colors.size]
            drawCircle(
                brush =
                    Brush.radialGradient(
                        0f to lumpColor.copy(alpha = lumpAlpha),
                        0.55f to lumpColor.copy(alpha = lumpAlpha * 0.42f),
                        1f to Color.Transparent,
                        center = lumpCenterPx,
                        radius = lumpRadiusPx,
                    ),
                radius = lumpRadiusPx,
                center = lumpCenterPx,
            )
        }

        if (style.hairlineWidth > 0.0 && style.hairlineOpacity > 0.0) {
            val hairReach =
                GlassWaveFront.smooth(
                    -style.rimSoftness,
                    style.rimSoftness,
                    max(front.width, front.height) - front.hairClearRadius,
                )
            val hairAlpha = (rimAlpha * style.hairlineOpacity * hairReach).toFloat().coerceIn(0f, 1f)
            if (hairAlpha > 0.01f) {
                val cornerPx = (r * pxPerPt).toFloat()
                val hairColor = if (isLight) Color(0.05f, 0.05f, 0.05f, 1f) else Color.White
                drawRoundRect(
                    color = hairColor.copy(alpha = hairAlpha),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                    style = Stroke(width = (style.hairlineWidth * pxPerPt).toFloat().coerceAtLeast(1f)),
                )
            }
        }
    }
}

private fun pointOnRoundedPerimeter(
    s: Double,
    halfW: Double,
    halfH: Double,
    r: Double,
    ex: Double,
    ey: Double,
    arc: Double,
): GlassDistortionWavePoint {
    val seg0 = ex
    val seg1 = seg0 + arc
    val seg2 = seg1 + 2.0 * ey
    val seg3 = seg2 + arc
    val seg4 = seg3 + 2.0 * ex
    val seg5 = seg4 + arc
    val seg6 = seg5 + 2.0 * ey
    val seg7 = seg6 + arc
    val cx: Double
    val cy: Double
    when {
        s < seg0 -> {
            cx = s
            cy = -halfH
        }

        s < seg1 && r > 0.0 -> {
            val a = (s - seg0) / r
            cx = ex + r * sin(a)
            cy = -ey - r * cos(a)
        }

        s < seg2 -> {
            cx = halfW
            cy = -ey + (s - seg1)
        }

        s < seg3 && r > 0.0 -> {
            val a = (s - seg2) / r
            cx = ex + r * cos(a)
            cy = ey + r * sin(a)
        }

        s < seg4 -> {
            cx = ex - (s - seg3)
            cy = halfH
        }

        s < seg5 && r > 0.0 -> {
            val a = (s - seg4) / r
            cx = -ex - r * sin(a)
            cy = ey + r * cos(a)
        }

        s < seg6 -> {
            cx = -halfW
            cy = ey - (s - seg5)
        }

        s < seg7 && r > 0.0 -> {
            val a = (s - seg6) / r
            cx = -ex - r * cos(a)
            cy = -ey - r * sin(a)
        }

        else -> {
            cx = -ex + (s - seg7)
            cy = -halfH
        }
    }
    return GlassDistortionWavePoint((halfW + cx).toFloat(), (halfH + cy).toFloat())
}

private const val GLASS_DISTORTION_WAVE_FIELD_AGSL: String = """
struct Field {
    float d;
    float2 n;
    float2 q;
    float2 raw;
    float g;
};

float heldAt(float2 p, float2 origin, float hold) {
    if (hold <= 0.0) return 1.0;
    return smoothstep(hold * 0.9, hold * 1.8, length(p - origin));
}

float2 organicDistAndG(
    float2 q,
    float spine,
    float radius,
    float squash,
    float time,
    float swell,
    float ringFlag
) {
    float mx = q.x * squash;
    float2 v = float2(max(abs(mx) - spine, 0.0), q.y);
    float l = max(length(v), 0.001);
    float sx = q.x >= 0.0 ? 1.0 : -1.0;
    float2 grad = float2(v.x * sx * squash, v.y) / l;
    float g = max(length(grad), 0.001);

    float a = ringFlag > 0.5 ? atan(q.y, q.x) : atan(q.y, mx);
    float aWarp = a
        + 0.42 * sin(2.0 * a + time * 1.15 + 0.50)
        + 0.28 * cos(3.0 * a - time * 1.45 + 1.70);

    float angular =
        0.32 * sin(2.0 * aWarp + time * 1.35 + 0.40) +
        0.30 * cos(3.0 * aWarp - time * 1.75 + 1.90) +
        0.24 * sin(4.0 * aWarp + time * 2.10 - 0.80) +
        0.18 * cos(5.0 * aWarp - time * 2.45 + 2.50) +
        0.12 * sin(6.0 * aWarp + time * 1.65 + 1.10);

    float fx = q.x * 0.017;
    float fy = q.y * 0.015;
    float flowShape =
        0.52 * sin(fx + 0.65 * sin(fy - time * 1.40) + time * 1.55) +
        0.48 * cos(fy * 1.15 - 0.70 * cos(fx + time * 1.25) - time * 1.85 + 1.30);
    float bend = 0.62 * angular + 0.38 * flowShape;

    float radiusAmp = swell + min(max(radius, 0.0) * 0.20, 118.0) * smoothstep(24.0, 150.0, radius);
    float safeLocalAmp = min(radiusAmp, l * 0.26) * smoothstep(18.0, 75.0, l);
    float d = (l - radius) / g + safeLocalAmp * bend;
    return float2(d, g);
}

Field fieldAt(
    float2 p,
    float2 origin,
    float spine,
    float radius,
    float squash,
    float time,
    float swell,
    float tilt,
    float ringFlag
) {
    float2 raw = p - origin;
    float cs = cos(tilt);
    float sn = sin(tilt);
    float2 q = float2(cs * raw.x + sn * raw.y, -sn * raw.x + cs * raw.y);

    float2 dg = organicDistAndG(q, spine, radius, squash, time, swell, ringFlag);
    float d = dg.x;
    float g = dg.y;
    float dx = organicDistAndG(q + float2(4.0, 0.0), spine, radius, squash, time, swell, ringFlag).x - d;
    float dy = organicDistAndG(q + float2(0.0, 4.0), spine, radius, squash, time, swell, ringFlag).x - d;
    float2 n = normalize(float2(dx, dy) + float2(0.00001, 0.0));

    Field outField;
    outField.d = d;
    outField.n = float2(cs * n.x - sn * n.y, sn * n.x + cs * n.y);
    outField.q = q;
    outField.raw = raw;
    outField.g = g;
    return outField;
}
"""

private const val GLASS_DISTORTION_WAVE_BLUR_MASK_AGSL: String =
    """
uniform shader content;
uniform float uPxPerPt;
uniform float4 uField0;
uniform float4 uField1;
uniform float4 uField2;
uniform float2 uBlurRange;
uniform float3 uBlurParams;
""" + GLASS_DISTORTION_WAVE_FIELD_AGSL + """
half4 main(float2 fragCoord) {
    float2 p = fragCoord / max(uPxPerPt, 0.001);
    Field w = fieldAt(p, uField0.xy, uField0.z, uField0.w, uField1.x, uField1.y, uField1.w, uField2.y, uField2.z);
    float u = w.d / max(w.d > 0.0 ? uBlurRange.x : uBlurRange.y, 0.001);
    float radius = uField1.z * uBlurParams.x * exp(-u * u) * heldAt(p, uField0.xy, uField2.w);
    float t = clamp((radius - uBlurParams.y) / max(uBlurParams.z - uBlurParams.y, 0.001), 0.0, 1.0);
    float mask = t * t * (3.0 - 2.0 * t);
    if (mask <= 0.001) {
        return half4(0.0);
    }
    return content.eval(fragCoord) * half(mask);
}
"""

private const val GLASS_DISTORTION_WAVE_LENS_AGSL: String =
    """
uniform shader content;
uniform float2 uSizePx;
uniform float uPxPerPt;
uniform float4 uField0;
uniform float4 uField1;
uniform float4 uField2;
uniform float3 uLensParams;
""" + GLASS_DISTORTION_WAVE_FIELD_AGSL + """
half4 sampleClamped(float2 px) {
    float2 clamped = clamp(px, float2(0.5), max(uSizePx - 0.5, float2(0.5)));
    return content.eval(clamped);
}

half4 main(float2 fragCoord) {
    float scale = max(uPxPerPt, 0.001);
    float2 p = fragCoord / scale;
    Field w = fieldAt(p, uField0.xy, uField0.z, uField0.w, uField1.x, uField1.y, uField1.w, uField2.y, uField2.z);
    float energy = uField1.z;
    float gravity = uField2.x;
    float held = heldAt(p, uField0.xy, uField2.w);

    float lensScale = uLensParams.y * (w.d > 0.0 ? 0.85 : 1.5);
    float u = w.d / max(lensScale, 0.001);
    float lift = exp(-u * u);
    float r = max(length(w.raw), 1.0);

    float2 swollen = w.n * (energy * uLensParams.x * lift * held);
    float2 inward = w.raw / r;
    float2 s = p - swollen + inward * (gravity * exp(-r / 900.0) * held);
    float2 split = (swollen - inward * (gravity * exp(-r / 240.0) * held)) * uLensParams.z;

    if (dot(split, split) < 0.0625) {
        return sampleClamped(s * scale);
    }

    half4 c0 = sampleClamped((s - split) * scale);
    half4 c1 = sampleClamped((s - split * 0.5) * scale);
    half4 c2 = sampleClamped(s * scale);
    half4 c3 = sampleClamped((s + split * 0.5) * scale);
    half4 c4 = sampleClamped((s + split) * scale);

    half3 rgb =
        c0.rgb * half3(0.571, 0.000, 0.000) +
        c1.rgb * half3(0.343, 0.206, 0.000) +
        c2.rgb * half3(0.086, 0.588, 0.086) +
        c3.rgb * half3(0.000, 0.206, 0.343) +
        c4.rgb * half3(0.000, 0.000, 0.571);
    half alpha = (c0.a + c1.a + c2.a + c3.a + c4.a) * half(0.2);
    return half4(rgb, alpha);
}
"""

private const val GLASS_DISTORTION_WAVE_BAND_AGSL: String =
    """
uniform float2 uSizeDp;
uniform float uPxPerPt;
uniform float4 uField0;
uniform float4 uField1;
uniform float4 uField2;
uniform float3 uField3;
uniform float3 uBandParams;
uniform float4 uRimParams;
uniform float4 uHairParams;
uniform float3 pal0;
uniform float3 pal1;
uniform float3 pal2;
uniform float3 pal3;
uniform float3 pal4;
uniform float3 pal5;
uniform float3 pal6;
uniform float3 palAhead;
uniform float3 palBehind;
uniform float3 lump0;
uniform float3 lump1;
uniform float3 lump2;
uniform float3 lump3;
uniform float3 lump4;
uniform float3 lump5;
uniform float3 lump6;

const float PI = 3.14159265;

float sq(float x) {
    return x * x;
}
""" + GLASS_DISTORTION_WAVE_FIELD_AGSL + """
float continuousRectSDF(float2 p, float2 halfSize, float radius) {
    float a = min(radius * 1.528665, min(halfSize.x, halfSize.y));
    float2 q = abs(p) - (halfSize - a);
    if (q.x <= 0.0 || q.y <= 0.0) {
        return max(abs(p.x) - halfSize.x, abs(p.y) - halfSize.y);
    }
    float2 u = max(q / max(a, 0.001), float2(0.0001));
    float norm = pow(pow(u.x, 3.26) + pow(u.y, 3.26), 1.0 / 3.26);
    float2 base = max(u / max(norm, 0.0001), float2(0.0001));
    float2 gg = float2(pow(base.x, 2.26), pow(base.y, 2.26));
    return (norm - 1.0) * a / max(length(gg), 0.001);
}

float lumpTerm(float s, float P, float3 lump) {
    float ds = s - lump.x;
    ds -= P * floor(ds / P + 0.5);
    float k = ds / max(lump.y, 0.001);
    return lump.z * exp(-k * k);
}

float rimThickness(float s, float P, float time) {
    float t = 0.02 +
        lumpTerm(s, P, lump0) +
        lumpTerm(s, P, lump1) +
        lumpTerm(s, P, lump2) +
        lumpTerm(s, P, lump3) +
        lumpTerm(s, P, lump4) +
        lumpTerm(s, P, lump5) +
        lumpTerm(s, P, lump6);
    float u = (s / max(P, 1.0)) * 2.0 * PI;
    float organic = 1.0 + 0.28 * sin(3.0 * u + time * 1.15) + 0.18 * cos(5.0 * u - time * 1.45 + 0.9);
    return (t / 1.0498) * organic;
}

float3 pickPalette(int idx) {
    if (idx <= 0) return pal0;
    if (idx == 1) return pal1;
    if (idx == 2) return pal2;
    if (idx == 3) return pal3;
    if (idx == 4) return pal4;
    if (idx == 5) return pal5;
    return pal6;
}

float3 paletteAt(float u) {
    float x = fract(u) * 7.0;
    int i = int(floor(x));
    if (i < 0) i = 0;
    if (i > 6) i = 6;
    int j = i == 6 ? 0 : i + 1;
    float m = fract(x);
    m = m * m * (3.0 - 2.0 * m);
    return mix(pickPalette(i), pickPalette(j), m);
}

float linearToSrgb1(float c) {
    return c <= 0.0031308 ? 12.92 * c : 1.055 * pow(max(c, 0.00001), 1.0 / 2.4) - 0.055;
}

float3 oklabToSRGB(float3 c) {
    float l = c.x + 0.3963377774 * c.y + 0.2158037573 * c.z;
    float m = c.x - 0.1055613458 * c.y - 0.0638541728 * c.z;
    float s = c.x - 0.0894841775 * c.y - 1.2914855480 * c.z;
    l = l * l * l;
    m = m * m * m;
    s = s * s * s;
    float3 lin = clamp(
        float3(
            4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
            -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
            -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
        ),
        0.0,
        1.0
    );
    return float3(linearToSrgb1(lin.r), linearToSrgb1(lin.g), linearToSrgb1(lin.b));
}

float dither(float2 px) {
    return fract(52.9829189 * fract(dot(px, float2(0.06711056, 0.00583715)))) - 0.5;
}

half4 main(float2 fragCoord) {
    float2 p = fragCoord / max(uPxPerPt, 0.001);
    float glow = uField1.z;
    float rim = uField2.y;
    float rimWidth = uRimParams.x;
    float rimSoftness = uRimParams.y;
    float cornerRadius = uRimParams.z;
    float unevenness = uRimParams.w;
    float pulse = uHairParams.x;
    float hairWidth = uHairParams.y;
    float hairOpacity = uHairParams.z;
    float hairWhite = uHairParams.w;
    float light = uField3.z;

    float2 c = p - uSizeDp * 0.5;
    float inset = max(-continuousRectSDF(c, uSizeDp * 0.5, cornerRadius), 0.0);
    float halfMinDim = min(uSizeDp.x, uSizeDp.y) * 0.5;
    float maxRimInset = min(
        max(rimWidth * 2.4 * (1.0 + 1.15 * unevenness), hairWidth * 0.5 + 1.5),
        halfMinDim * 0.42
    );
    bool nearEdge = rim > 0.0 && inset < maxRimInset;
    if (glow <= 0.0 && !nearEdge) {
        return half4(0.0);
    }

    Field w = fieldAt(p, uField0.xy, uField0.z, uField0.w, uField1.x, uField1.y, uField1.w, uField2.z, uField2.w);
    float d = w.d;
    float time = uField1.y;
    float lead = uBandParams.x;
    float tail = uBandParams.y;
    float strength = uBandParams.z;

    bool ring = uField2.w > 0.5;
    float turn = atan(w.q.y, w.q.x);
    float arcTurn = atan(w.q.y, w.q.x * uField1.x);
    float spanAxis = ring ? uSizeDp.x : (abs(sin(uField2.z)) > 0.7 ? uSizeDp.y : uSizeDp.x);
    float orientSign = cos(uField2.z) < 0.0 ? -1.0 : 1.0;
    float along = (w.q.x * orientSign) * (3.628 / max(spanAxis, 1.0));
    float lobes = ring
        ? 0.5 + 0.5 * (
            0.62 * sin(2.0 * turn + time * 1.4) * cos(turn - time * 0.7 + 1.2) +
            0.38 * sin(3.0 * turn - time * 1.1 + 0.8)
        )
        : 0.5 + 0.5 * (
            0.58 * sin(along * 1.7 + arcTurn * 2.0 + time * 1.42) * cos(along * 0.8 - arcTurn + time * 0.72 + 1.1) +
            0.42 * sin(3.0 * arcTurn - time * 1.18 + 0.6)
        );

    float localLead = lead * mix(0.58, 1.45, lobes);
    float bandA = 0.0;
    if (glow > 0.0 && d < localLead) {
        if (d >= 0.0) {
            float k = 1.0 - d / max(localLead, 0.001);
            bandA = k * k * k * (k * (k * 6.0 - 15.0) + 10.0);
        } else {
            float tailSpan = max(tail * mix(0.42, 1.52, lobes), 0.001);
            float base = max(1.0 - clamp(-d / tailSpan, 0.0, 1.0), 0.00001);
            bandA = pow(base, 2.15);
        }
        bandA *= glow * strength * mix(0.62, 1.0, exp(-inset / 150.0)) * heldAt(p, uField0.xy, uField3.x);
    }

    float around = atan(c.y / max(uSizeDp.y, 1.0), c.x / max(uSizeDp.x, 1.0));
    float rimA = 0.0;
    float hairA = 0.0;
    float shimmer = 0.5;
    if (nearEdge) {
        float rr = min(cornerRadius, halfMinDim);
        float P = max(4.0 * (max(uSizeDp.x * 0.5 - rr, 0.0) + max(uSizeDp.y * 0.5 - rr, 0.0) + 0.5 * PI * rr), 1.0);
        float sSmooth = fract(around / (2.0 * PI) + 0.25) * P;
        float thickness = 1.0;
        if (unevenness > 0.0) {
            thickness = clamp(1.0 + (rimThickness(sSmooth, P, time) - 1.0) * unevenness, 0.02, 2.85);
        }
        float wRim = clamp(rimWidth * thickness, 0.001, halfMinDim * 0.24);
        float kCore = inset / wRim;
        float kHalo = inset / (wRim * 1.42);
        float edgeGuard = 1.0 - smoothstep(maxRimInset * 0.48, maxRimInset, inset);
        float hug = (0.78 * exp(-kCore * kCore) + 0.22 * exp(-kHalo * kHalo)) * edgeGuard;
        float lumpPresence = unevenness > 0.0 ? smoothstep(0.18, 0.95, thickness) : 1.0;
        float reached = 1.0 - smoothstep(-lead * 0.75, lead * 0.55, d);
        float lumpHold = (min(thickness, 2.8) - 1.0) * rimSoftness * 0.40;
        float kept = smoothstep(-rimSoftness, rimSoftness, d + (uField0.w - uField2.x) / w.g + lumpHold);
        shimmer = 0.5 + 0.5 * sin(time * 3.1 - (sSmooth / P) * 4.0 * PI);
        rimA = hug * lumpPresence * reached * kept * rim * mix(1.0, 0.68 + 0.32 * shimmer, pulse);

        if (hairWidth > 0.0) {
            float line = 1.0 - smoothstep(hairWidth * 0.5, hairWidth * 0.5 + 0.85, inset);
            float hairKept = smoothstep(-rimSoftness, rimSoftness, d + (uField0.w - uField3.y) / w.g + lumpHold * 0.5);
            hairA = line * reached * hairKept * rim * hairOpacity
                * mix(0.28, 1.0, smoothstep(0.12, 1.50, thickness))
                * mix(1.0, 0.52 + 0.48 * shimmer, pulse);
        }
    }

    float a = 1.0 - (1.0 - bandA) * (1.0 - rimA);
    float total = 1.0 - (1.0 - a) * (1.0 - hairA);
    if (total <= 0.0005) {
        return half4(0.0);
    }

    float originFade = smoothstep(20.0, 110.0, length(w.q));
    float flow = 0.58 + (ring ? turn / (2.0 * PI) * originFade : along * 0.19 + 0.07 * sin(arcTurn * 2.0 + time * 0.95) * originFade) +
        time * 0.13 + d * 0.0012 + (ring ? 0.0 : 0.05 * sin(w.q.y * 0.009 + time));
    float3 lab = paletteAt(flow);
    lab = mix(lab, palAhead, 0.22 * exp(-sq((d - 26.0) / 56.0)));
    lab = mix(lab, palBehind, 0.26 * exp(-sq((d + 84.0) / 82.0)));
    lab.yz *= 1.18;
    float crestW = mix(22.0, 44.0, lobes);
    float crest = 0.54 * exp(-sq((d + 4.0) / crestW)) + 0.26 * exp(-sq((d + 16.0) / (crestW * 2.0)));
    lab = mix(lab, float3(0.99, 0.0, 0.0), crest * (1.0 - light));

    float3 rimLab = paletteAt(around / (2.0 * PI) + time * (0.11 + 0.22 * pulse) + inset * 0.0022);
    rimLab.yz *= 1.22;
    lab = mix(lab, rimLab, rimA / (rimA + bandA + 0.0001));

    float3 rgb = oklabToSRGB(lab);
    if (hairA > 0.0) {
        float3 hairTarget = mix(float3(1.0), float3(0.05), light);
        float3 hair = mix(oklabToSRGB(rimLab), hairTarget, hairWhite * (0.45 + 0.55 * shimmer));
        rgb = (rgb * a * (1.0 - hairA) + hair * hairA) / total;
    }

    float noise = dither(fragCoord) * 2.0 / 255.0;
    float outAlpha = clamp(total + noise, 0.0, 1.0);
    float3 outRgb = clamp(rgb + noise, 0.0, 1.0);
    return half4(half3(outRgb * outAlpha), half(outAlpha));
}
"""
