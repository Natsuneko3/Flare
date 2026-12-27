package dev.dimension.flare.ui.component

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshContainerOffsetTest {
    @Test
    fun movingPageChangesDrawCoordinatesWithoutInvalidatingTheRevealGuard() {
        val position = mutableStateOf(Offset.Zero)
        val finite = refreshPositionValidity { position.value }
        val observer = SnapshotStateObserver { it() }
        val guard = Any()
        val draw = Any()
        var guardChanges = 0
        var drawChanges = 0
        val invalidate: (Any) -> Unit = { if (it === guard) guardChanges++ else drawChanges++ }

        fun observe(valid: Boolean) {
            observer.observeReads(guard, invalidate) {
                val state = evaluateBaselineGuard(isPlayingWave = true, hasFiniteContentPosition = finite.value)
                assertEquals(valid, state.playingDualLayerReveal)
            }
            observer.observeReads(draw, invalidate) { position.value }
        }

        observer.start()
        try {
            observe(true)
            repeat(120) {
                Snapshot.withMutableSnapshot { position.value = Offset(it + 1f, 200f) }
                observe(true)
            }
            assertEquals(120, drawChanges)
            assertEquals(0, guardChanges)
            Snapshot.withMutableSnapshot { position.value = Offset(1f, Float.POSITIVE_INFINITY) }
            observe(false)
            Snapshot.withMutableSnapshot { position.value = Offset.Zero }
            observe(true)
            assertEquals(2, guardChanges)
        } finally {
            observer.stop()
            observer.clear()
        }
    }

    @Test
    fun hiddenStateRetractsIndicatorAboveTopBar() {
        val indicatorHeight = 52f
        assertEquals(
            -indicatorHeight,
            calculatePullToRefreshTranslationY(
                distanceFraction = 0f,
                isRefreshing = false,
                restingOffsetPx = 14f,
                maxOverpullOffsetPx = 14f,
                indicatorHeightPx = indicatorHeight,
            ),
            0.001f,
        )
        assertEquals(
            -indicatorHeight,
            calculatePullToRefreshTranslationY(
                distanceFraction = PULL_TO_REFRESH_VISIBILITY_THRESHOLD,
                isRefreshing = false,
                restingOffsetPx = 14f,
                maxOverpullOffsetPx = 14f,
                indicatorHeightPx = indicatorHeight,
            ),
            0.001f,
        )
    }

    @Test
    fun refreshingStateRestsCompactlyBelowTopBar() {
        val restingOffset = 14f
        assertEquals(
            restingOffset,
            calculatePullToRefreshTranslationY(
                distanceFraction = 0f,
                isRefreshing = true,
                restingOffsetPx = restingOffset,
                maxOverpullOffsetPx = 14f,
                indicatorHeightPx = 52f,
            ),
            0.001f,
        )
        assertEquals(
            restingOffset,
            calculatePullToRefreshTranslationY(
                distanceFraction = 1f,
                isRefreshing = false,
                restingOffsetPx = restingOffset,
                maxOverpullOffsetPx = 14f,
                indicatorHeightPx = 52f,
            ),
            0.001f,
        )
        assertTrue(PullToRefreshRestingOffset.value in 12f..18f)
    }

    @Test
    fun pullProgressInterpolatesSmoothlyToRestingOffset() {
        val indicatorHeight = 52f
        val restingOffset = 14f
        val quarter =
            calculatePullToRefreshTranslationY(
                distanceFraction = 0.25f,
                isRefreshing = false,
                restingOffsetPx = restingOffset,
                maxOverpullOffsetPx = 14f,
                indicatorHeightPx = indicatorHeight,
            )
        val half =
            calculatePullToRefreshTranslationY(
                distanceFraction = 0.5f,
                isRefreshing = false,
                restingOffsetPx = restingOffset,
                maxOverpullOffsetPx = 14f,
                indicatorHeightPx = indicatorHeight,
            )
        val full =
            calculatePullToRefreshTranslationY(
                distanceFraction = 1f,
                isRefreshing = false,
                restingOffsetPx = restingOffset,
                maxOverpullOffsetPx = 14f,
                indicatorHeightPx = indicatorHeight,
            )

        assertTrue(quarter > -indicatorHeight)
        assertTrue(half > quarter)
        assertTrue(full > half)
        assertEquals(-indicatorHeight + 0.5f * (indicatorHeight + restingOffset), half, 0.001f)
    }

    @Test
    fun overpullAppliesElasticDampingWithoutDroppingIntoContent() {
        val restingOffset = 14f
        val maxOverpull = 14f
        val mildOverpull =
            calculatePullToRefreshTranslationY(
                distanceFraction = 1.35f,
                isRefreshing = false,
                restingOffsetPx = restingOffset,
                maxOverpullOffsetPx = maxOverpull,
                indicatorHeightPx = 52f,
            )
        val heavyOverpull =
            calculatePullToRefreshTranslationY(
                distanceFraction = 3.0f,
                isRefreshing = false,
                restingOffsetPx = restingOffset,
                maxOverpullOffsetPx = maxOverpull,
                indicatorHeightPx = 52f,
            )

        assertTrue(mildOverpull > restingOffset)
        assertTrue(heavyOverpull > mildOverpull)
        assertTrue(heavyOverpull < restingOffset + maxOverpull)
    }

    private fun validHostBounds() = Rect(0f, 0f, 1080f, 2400f)

    private fun validRingBounds() = Rect(490f, 120f, 590f, 220f)

    private fun validWaveModel() =
        VerticalWaveModel.fromWindow(
            bounds = validHostBounds(),
            ring = validRingBounds(),
            density = 2.75f,
            cornerPx = 48f,
        )

    private fun evaluateBaselineGuard(
        revealEnabled: Boolean = true,
        userDismissedReveal: Boolean = false,
        snapshotCaptureFailed: Boolean = false,
        isRefreshing: Boolean = false,
        pulled: Boolean = false,
        pending: Boolean = false,
        isPlayingWave: Boolean = false,
        hasValidSnapshot: Boolean = true,
        hasRecordedLayer: Boolean = true,
        captureLayerSize: IntSize = IntSize(1080, 2200),
        contentSize: IntSize = IntSize(1080, 2200),
        hasFiniteContentPosition: Boolean = true,
        ringBounds: Rect = validRingBounds(),
        hostBounds: Rect? = validHostBounds(),
        activePxPerPoint: Float = 2.75f,
        activeWaveSource: Rect? = validRingBounds(),
        activeModel: VerticalWaveModel? = validWaveModel(),
    ) = evaluateRefreshRevealGuard(
        revealEnabled = revealEnabled,
        userDismissedReveal = userDismissedReveal,
        snapshotCaptureFailed = snapshotCaptureFailed,
        isRefreshing = isRefreshing,
        pulled = pulled,
        pending = pending,
        isPlayingWave = isPlayingWave,
        hasValidSnapshot = hasValidSnapshot,
        hasRecordedLayer = hasRecordedLayer,
        captureLayerSize = captureLayerSize,
        contentSize = contentSize,
        hasFiniteContentPosition = hasFiniteContentPosition,
        ringBounds = ringBounds,
        hostBounds = hostBounds,
        activePxPerPoint = activePxPerPoint,
        activeWaveSource = activeWaveSource,
        activeModel = activeModel,
    )

    @Test
    fun validWindowRectRejectsEmptyInfiniteAndNaNBounds() {
        assertTrue(hasValidWindowRect(validHostBounds()))
        assertFalse(hasValidWindowRect(Rect.Zero))
        assertFalse(hasValidWindowRect(Rect(100f, 100f, 100f, 200f)))
        assertFalse(hasValidWindowRect(Rect(0f, 0f, Float.NaN, 200f)))
        assertFalse(hasValidWindowRect(Rect(0f, 0f, 200f, Float.POSITIVE_INFINITY)))
        assertFalse(hasValidWindowRect(Rect(-Float.MAX_VALUE, 0f, Float.MAX_VALUE, 200f)))
    }

    @Test
    fun snapshotFailureOrMissingSnapshotNeverHidesOrClipsNewContent() {
        // Wave playing after snapshot capture failed -> falls back to live content wave without hiding/clipping
        val failedCaptureDuringWave =
            evaluateBaselineGuard(
                snapshotCaptureFailed = true,
                isPlayingWave = true,
                hasValidSnapshot = false,
            )
        assertFalse(failedCaptureDuringWave.holdingOldBeforeWave)
        assertFalse(failedCaptureDuringWave.playingDualLayerReveal)
        assertFalse(failedCaptureDuringWave.showOldSnapshot)

        // Holding window after snapshot capture failed -> immediately shows live content
        val failedCaptureBeforeWave =
            evaluateBaselineGuard(
                snapshotCaptureFailed = true,
                pending = true,
                hasValidSnapshot = false,
            )
        assertFalse(failedCaptureBeforeWave.awaitingWaveAfterRefresh)
        assertFalse(failedCaptureBeforeWave.holdingOldBeforeWave)
        assertFalse(failedCaptureBeforeWave.showOldSnapshot)

        // Wave playing with null/empty validSnapshot -> never activates dual-layer clip/shader
        val nullSnapshotDuringWave =
            evaluateBaselineGuard(
                isPlayingWave = true,
                hasValidSnapshot = false,
            )
        assertFalse(nullSnapshotDuringWave.playingDualLayerReveal)
        assertFalse(nullSnapshotDuringWave.showOldSnapshot)
    }

    @Test
    fun unrecordedOrZeroSizedLayerNeverHidesNewContentBeforeSnapshotExists() {
        val unrecorded =
            evaluateBaselineGuard(
                pending = true,
                hasValidSnapshot = false,
                hasRecordedLayer = false,
            )
        assertFalse(unrecorded.holdingOldBeforeWave)
        assertFalse(unrecorded.showOldSnapshot)

        val zeroLayerSize =
            evaluateBaselineGuard(
                pending = true,
                hasValidSnapshot = false,
                hasRecordedLayer = true,
                captureLayerSize = IntSize(1080, 0),
            )
        assertFalse(zeroLayerSize.hasValidCaptureLayer)
        assertFalse(zeroLayerSize.holdingOldBeforeWave)
        assertFalse(zeroLayerSize.showOldSnapshot)

        // Once valid layer is recorded and pending ring overlaps host, brief pre-wave hold is allowed
        val validLayerHold =
            evaluateBaselineGuard(
                pending = true,
                hasValidSnapshot = false,
                hasRecordedLayer = true,
                captureLayerSize = IntSize(1080, 2200),
            )
        assertTrue(validLayerHold.holdingOldBeforeWave)
        assertTrue(validLayerHold.showOldSnapshot)
    }

    @Test
    fun invalidContentHostOrWaveGeometrySafelyFallsBackToLiveContent() {
        // Zero content size
        val zeroContent =
            evaluateBaselineGuard(
                isPlayingWave = true,
                contentSize = IntSize.Zero,
            )
        assertFalse(zeroContent.playingDualLayerReveal)
        assertFalse(zeroContent.showOldSnapshot)

        // Non-finite content offset
        val nanOffset =
            evaluateBaselineGuard(
                isPlayingWave = true,
                hasFiniteContentPosition = refreshPositionValidity { Offset(Float.NaN, 100f) }.value,
            )
        assertFalse(nanOffset.playingDualLayerReveal)
        assertFalse(nanOffset.showOldSnapshot)

        // Missing or NaN host bounds or non-positive pxPerPoint
        assertFalse(evaluateBaselineGuard(isPlayingWave = true, hostBounds = null).playingDualLayerReveal)
        assertFalse(
            evaluateBaselineGuard(
                isPlayingWave = true,
                hostBounds = Rect(0f, 0f, Float.NaN, 2400f),
            ).playingDualLayerReveal,
        )
        assertFalse(evaluateBaselineGuard(isPlayingWave = true, activePxPerPoint = 0f).playingDualLayerReveal)

        // Missing active wave model or disjoint wave source never freezes newContent at alpha=0
        assertFalse(evaluateBaselineGuard(isPlayingWave = true, activeModel = null).playingDualLayerReveal)
        assertFalse(
            evaluateBaselineGuard(
                isPlayingWave = true,
                activeWaveSource = Rect(2000f, 2500f, 2100f, 2600f),
            ).playingDualLayerReveal,
        )

        // Empty or disjoint pending ringBounds skips pre-wave hold so content never stalls without a wave
        assertFalse(
            evaluateBaselineGuard(
                pending = true,
                ringBounds = Rect.Zero,
            ).holdingOldBeforeWave,
        )
    }

    @Test
    fun reduceMotionUserDismissAndLiveRefreshingPathsKeepContentLive() {
        // During isRefreshing == true, timeline stays 100% live and records frames
        val liveRefreshing =
            evaluateBaselineGuard(
                isRefreshing = true,
                pending = true,
                hasValidSnapshot = false,
            )
        assertFalse(liveRefreshing.holdingOldBeforeWave)
        assertFalse(liveRefreshing.playingDualLayerReveal)
        assertFalse(liveRefreshing.showOldSnapshot)
        assertTrue(liveRefreshing.shouldRecordLiveFrame)

        // Reduce motion (revealEnabled == false) disables recording, holding, and dual-layer reveal
        val reduceMotion =
            evaluateBaselineGuard(
                revealEnabled = false,
                pending = true,
                isPlayingWave = true,
            )
        assertFalse(reduceMotion.holdingOldBeforeWave)
        assertFalse(reduceMotion.playingDualLayerReveal)
        assertFalse(reduceMotion.showOldSnapshot)
        assertFalse(reduceMotion.shouldRecordLiveFrame)

        // User touch dismissal immediately drops old snapshot overlay
        val dismissed =
            evaluateBaselineGuard(
                userDismissedReveal = true,
                isPlayingWave = true,
            )
        assertFalse(dismissed.holdingOldBeforeWave)
        assertFalse(dismissed.playingDualLayerReveal)
        assertFalse(dismissed.showOldSnapshot)

        // Valid dual-layer wave active state
        val validDualLayer =
            evaluateBaselineGuard(
                isPlayingWave = true,
            )
        assertTrue(validDualLayer.playingDualLayerReveal)
        assertTrue(validDualLayer.showOldSnapshot)
        assertFalse(validDualLayer.shouldRecordLiveFrame)
    }
}
