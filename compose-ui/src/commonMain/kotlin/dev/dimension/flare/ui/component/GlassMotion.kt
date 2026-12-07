package dev.dimension.flare.ui.component

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sqrt

internal data class GlassFlash(
    val point: Offset,
    val intensity: Float,
    val spread: Float,
)

internal data class GlassFrame(
    val press: Float = 0f,
    val hover: Offset = Offset.Zero,
    val pull: Offset = Offset.Zero,
    val stretch: Offset = Offset(1f, 1f),
    val drop: Float = 0f,
    val light: Float = 0f,
    val anchor: Offset = Offset.Unspecified,
    val pointer: Offset = Offset.Unspecified,
    val flashes: List<GlassFlash> = emptyList(),
)

internal class GlassMotion(
    initiallyMerged: Boolean,
) {
    private val press = GlassSpring()
    private val hoverX = GlassSpring()
    private val hoverY = GlassSpring()
    private val pullX = GlassSpring()
    private val pullY = GlassSpring()
    private val drop = GlassSpring(if (initiallyMerged) 1f else 0f)
    private val light = GlassSpring()

    private data class Flash(
        val point: Offset,
        var age: Float = 0f,
    )

    private val flashes = ArrayDeque<Flash>(3)
    private var pressTail = 0f
    private var hasAnchor = false
    private var pulse = 0f
    private var anchor = Offset.Unspecified
    private var position = Offset.Zero
    private var pressed = false
    private var pointer = Offset.Unspecified
    private var density = 1f
    private var size = IntSize.Zero
    var revision by mutableIntStateOf(0)
        private set
    var down by mutableStateOf(false)
        private set
    var frame by mutableStateOf(GlassFrame(drop = drop.x))
        private set

    fun press(
        point: Offset,
        size: IntSize,
        density: Float,
    ) {
        this.size = size
        this.density = density
        position = point
        down = true
        pressed = true
        pressTail = 0.045f
        flash(point)
    }

    private fun flash(point: Offset) {
        anchor = point
        hasAnchor = true
        if (flashes.size == 3) flashes.removeFirst()
        flashes.addLast(Flash(point))
        revision++
    }

    fun pulse(seconds: Float) {
        pulse = seconds
        flash(Offset.Unspecified)
    }

    fun move(point: Offset) {
        if (position != point) {
            position = point
            revision++
        }
    }

    fun release() {
        down = false
        pressed = false
        revision++
    }

    fun hover(point: Offset) {
        if (point != pointer) {
            pointer = point
            revision++
        }
    }

    fun step(
        dt: Float,
        reduced: Boolean,
        pull: Boolean,
        merged: Boolean,
    ): Boolean {
        pulse = (pulse - dt).coerceAtLeast(0f)
        pressTail = (pressTail - dt).coerceAtLeast(0f)
        val tail = !reduced && pressTail > 0f
        val lit = down || pulse > 0f || tail
        val width = size.width.toFloat()
        val height = size.height.toFloat()
        val longer = maxOf(width, height) / density
        val small = longer <= 72f
        val limit = density * if (small) 4f + 0.15f * longer else min(10f, 3f + 0.04f * longer)
        val target =
            if (down && pull && !reduced) {
                val offset =
                    if (small) {
                        position - anchor
                    } else {
                        position -
                            Offset(position.x.coerceIn(0f, width), position.y.coerceIn(0f, height))
                    }
                Offset(rubberBand(offset.x, limit), rubberBand(offset.y, limit))
            } else {
                Offset.Zero
            }
        var running = false

        fun update(
            spring: GlassSpring,
            value: Float,
            spec: GlassSpringSpec,
        ) {
            running = (if (reduced) spring.snap(value) else stepSpring(spring, value, spec, dt)) || running
        }
        update(press, if (pressed || pulse > 0f || tail) 1f else 0f, GlassSprings.press)
        val hover = if (pointer != Offset.Unspecified || pulse > 0f) 1f else 0f
        update(hoverX, hover, GlassSprings.hoverX)
        update(hoverY, hover, GlassSprings.hoverY)
        val pullSpec = if (down) GlassSprings.pullFollow(longer) else GlassSprings.pullRelease
        update(pullX, target.x, pullSpec)
        update(pullY, target.y, pullSpec)
        update(drop, if (merged) 1f else 0f, if (merged) GlassSprings.dropletIn else GlassSprings.dropletOut)
        update(light, if (lit && hasAnchor) 1f else 0f, if (lit) GlassSprings.lightRise else GlassSprings.lightFade)
        if (reduced) flashes.clear()
        flashes.forEach { it.age += dt }
        while (flashes.firstOrNull()?.age?.let { it > 1.6f } == true) flashes.removeFirst()
        val most = if (small) 0.20f else 0.12f
        val x = pullStretch(pullX.x / density, pullX.v / density, width / density, most)
        val y = pullStretch(pullY.x / density, pullY.v / density, height / density, most)
        frame =
            GlassFrame(
                press = press.x,
                hover = Offset(hoverX.x, hoverY.x),
                pull = Offset(pullX.x, pullY.x),
                stretch = Offset(x / sqrt(y), y / sqrt(x)),
                drop = drop.x,
                light = light.x.coerceIn(0f, 1f),
                anchor = anchor,
                pointer = pointer,
                flashes =
                    flashes.map {
                        val rise = 1f - exp(-60f * it.age)
                        val decay = exp(-5.5f * (it.age - 0.2f).coerceAtLeast(0f))
                        GlassFlash(it.point, 3.55f * rise * decay, 1f - 0.8f * exp(-5f * it.age))
                    },
            )
        return !reduced && (running || flashes.isNotEmpty() || pulse > 0f || pressTail > 0f)
    }
}

@Composable
internal fun rememberGlassMotion(
    reduced: Boolean,
    pull: Boolean = true,
    merged: Boolean = false,
    mergeOnPress: Boolean = false,
): GlassMotion {
    val motion = remember { GlassMotion(merged) }
    LaunchedEffect(motion, reduced, pull, merged, mergeOnPress) {
        fun target() = merged || (mergeOnPress && motion.down)
        snapshotFlow { motion.revision }.collect {
            // Consume new input in the current animation without cancelling or restarting its clock.
            if (motion.step(0f, reduced, pull, target())) {
                var previous = withFrameNanos { it }
                do {
                    val now = withFrameNanos { it }
                    val active = motion.step((now - previous) / 1e9f, reduced, pull, target())
                    previous = now
                } while (active)
            }
        }
    }
    return motion
}

internal fun Modifier.glassPointer(
    motion: GlassMotion,
    enabled: Boolean,
): Modifier =
    if (!enabled) {
        this
    } else {
        pointerInput(motion) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    when (event.type) {
                        PointerEventType.Enter, PointerEventType.Move -> {
                            val change = event.changes.firstOrNull()
                            if (change?.type == PointerType.Mouse && !change.pressed) motion.hover(change.position)
                        }

                        PointerEventType.Exit -> {
                            motion.hover(Offset.Unspecified)
                        }
                    }
                }
            }
        }.pointerInput(motion) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                motion.press(down.position, size, density)
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.previousPressed && change.pressed) continue
                        if (!change.pressed || change.isConsumed) break
                        motion.move(change.position)
                    }
                } finally {
                    motion.release()
                }
            }
        }
    }
