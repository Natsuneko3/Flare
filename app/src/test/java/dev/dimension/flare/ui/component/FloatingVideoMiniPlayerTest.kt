package dev.dimension.flare.ui.component

import dev.dimension.flare.ui.model.UiMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingVideoMiniPlayerTest {
    private fun sampleVideo(
        url: String = "video://sample.mp4",
        width: Float = 1920f,
        height: Float = 1080f,
    ) = UiMedia.Video(
        url = url,
        thumbnailUrl = "video://preview.jpg",
        description = "Sample video",
        height = height,
        width = width,
    )

    @Test
    fun controllerManagesOpenToggleExpandAndDismissLifecycle() {
        val controller = FloatingVideoController()
        var expandCalls = 0
        val video = sampleVideo()

        assertNull(controller.activeSession)

        controller.openMiniPlayer(
            media = video,
            initialPositionMs = 12_500L,
            muted = true,
            onExpandToFullScreen = { expandCalls += 1 },
        )

        val session = controller.activeSession
        assertNotNull(session)
        assertEquals(video.url, session?.media?.url)
        assertEquals(12_500L, session?.initialPositionMs)
        assertTrue(controller.isMuted)
        assertFalse(controller.isPaused)

        controller.toggleMute()
        assertFalse(controller.isMuted)

        controller.togglePlayPause()
        assertTrue(controller.isPaused)

        controller.expandToFullScreen()
        assertEquals(1, expandCalls)
        assertNull(controller.activeSession)
        assertFalse(controller.isPaused)
    }

    @Test
    fun dismissIfMatchingOnlyClosesSameVideoUrl() {
        val controller = FloatingVideoController()
        val video = sampleVideo(url = "video://v1.mp4")

        controller.openMiniPlayer(
            media = video,
            initialPositionMs = -500L,
            muted = false,
            onExpandToFullScreen = {},
        )
        assertEquals(0L, controller.activeSession?.initialPositionMs)

        controller.dismissIfMatching("video://v2.mp4")
        assertNotNull(controller.activeSession)

        controller.dismissIfMatching("video://v1.mp4")
        assertNull(controller.activeSession)
    }

    @Test
    fun miniPlayerSizeClampsAspectRatioBetweenThreeByFourAndSixteenByNine() {
        val (wideWidth, wideHeight) = resolveMiniPlayerSizeDp(aspectRatio = 2.5f)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP, wideWidth, 0.001f)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP / FLOATING_MINI_PLAYER_MAX_ASPECT_RATIO, wideHeight, 0.01f)

        val (tallWidth, tallHeight) = resolveMiniPlayerSizeDp(aspectRatio = 0.4f)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP, tallWidth, 0.001f)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP / FLOATING_MINI_PLAYER_MIN_ASPECT_RATIO, tallHeight, 0.01f)

        val (squareWidth, squareHeight) = resolveMiniPlayerSizeDp(aspectRatio = 1f)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP, squareWidth, 0.001f)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP, squareHeight, 0.01f)

        val (invalidWidth, invalidHeight) = resolveMiniPlayerSizeDp(aspectRatio = Float.NaN)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP, invalidWidth, 0.001f)
        assertEquals(FLOATING_MINI_PLAYER_WIDTH_DP / FLOATING_MINI_PLAYER_MAX_ASPECT_RATIO, invalidHeight, 0.01f)
    }

    @Test
    fun snapPositionSnapsToNearestHorizontalEdgeAndClampsSafeAreaY() {
        val (leftX, clampedTopY) =
            calculateMiniPlayerSnapPosition(
                currentX = 80f,
                currentY = 10f,
                containerWidth = 1080f,
                playerWidth = 400f,
                minX = 24f,
                maxX = 656f,
                minY = 96f,
                maxY = 1800f,
            )
        assertEquals(24f, leftX, 0.001f)
        assertEquals(96f, clampedTopY, 0.001f)

        val (rightX, clampedBottomY) =
            calculateMiniPlayerSnapPosition(
                currentX = 520f,
                currentY = 2100f,
                containerWidth = 1080f,
                playerWidth = 400f,
                minX = 24f,
                maxX = 656f,
                minY = 96f,
                maxY = 1800f,
            )
        assertEquals(656f, rightX, 0.001f)
        assertEquals(1800f, clampedBottomY, 0.001f)
    }

    @Test
    fun dragDismissTriggersOnUpwardOrSidewaysFlingBeyondThreshold() {
        assertTrue(
            shouldDismissMiniPlayerOnDragEnd(
                currentX = 600f,
                currentY = 20f,
                containerWidth = 1080f,
                playerWidth = 400f,
                minY = 100f,
                totalDragX = 0f,
                totalDragY = -120f,
                dismissThresholdPx = 72f,
            ),
        )
        assertTrue(
            shouldDismissMiniPlayerOnDragEnd(
                currentX = -180f,
                currentY = 500f,
                containerWidth = 1080f,
                playerWidth = 400f,
                minY = 100f,
                totalDragX = -150f,
                totalDragY = 0f,
                dismissThresholdPx = 72f,
            ),
        )
        assertTrue(
            shouldDismissMiniPlayerOnDragEnd(
                currentX = 860f,
                currentY = 500f,
                containerWidth = 1080f,
                playerWidth = 400f,
                minY = 100f,
                totalDragX = 160f,
                totalDragY = 0f,
                dismissThresholdPx = 72f,
            ),
        )
        assertFalse(
            shouldDismissMiniPlayerOnDragEnd(
                currentX = 500f,
                currentY = 600f,
                containerWidth = 1080f,
                playerWidth = 400f,
                minY = 100f,
                totalDragX = 40f,
                totalDragY = -20f,
                dismissThresholdPx = 72f,
            ),
        )
    }
}
