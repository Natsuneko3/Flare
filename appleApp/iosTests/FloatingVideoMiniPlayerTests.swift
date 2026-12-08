import CoreGraphics
import KotlinSharedUI
import SwiftUI
import XCTest

final class FloatingVideoMiniPlayerTests: XCTestCase {
    @MainActor
    func testControllerPresentToggleCloseAndDismissForFullScreenFlow() {
        let controller = FloatingVideoMiniPlayerController()
        let video = makeMiniPlayerTestVideo(url: "https://example.invalid/video-1.mp4", width: 1280, height: 720)
        let payload = FloatingVideoMiniPlayerSessionPayload(
            video: video,
            medias: [video],
            selectedIndex: 0,
            preview: video.thumbnailUrl,
            playbackRate: 1.25
        )

        XCTAssertFalse(controller.isPresented)
        XCTAssertNil(controller.activePayload)
        XCTAssertEqual(controller.corner, .bottomTrailing)

        controller.present(payload, position: 18.5, isPlaying: true, isMuted: false)
        XCTAssertTrue(controller.isPresented)
        XCTAssertEqual(controller.activePayload?.id, payload.id)
        XCTAssertEqual(controller.currentPosition, 18.5, accuracy: 0.001)
        XCTAssertTrue(controller.isPlaying)
        XCTAssertFalse(controller.isMuted)
        XCTAssertTrue(controller.controlsVisible)

        controller.togglePlayPause()
        XCTAssertFalse(controller.isPlaying)
        controller.setPlaying(true)
        XCTAssertTrue(controller.isPlaying)

        controller.toggleMute()
        XCTAssertTrue(controller.isMuted)
        controller.setMuted(false)
        XCTAssertFalse(controller.isMuted)

        controller.updatePosition(24.25)
        XCTAssertEqual(controller.currentPosition, 24.25, accuracy: 0.001)

        controller.toggleControls()
        XCTAssertFalse(controller.controlsVisible)
        controller.setControlsVisible(true)
        XCTAssertTrue(controller.controlsVisible)

        controller.dismissForFullScreenViewer()
        XCTAssertFalse(controller.isPresented)
        XCTAssertNil(controller.activePayload)
        XCTAssertFalse(controller.isPlaying)
    }

    @MainActor
    func testExpandToFullScreenHandsOffPayloadAndPreservesPosition() {
        let controller = FloatingVideoMiniPlayerController()
        let video = makeMiniPlayerTestVideo(url: "https://example.invalid/video-2.mp4", width: 1080, height: 1920)
        let payload = FloatingVideoMiniPlayerSessionPayload(
            video: video,
            medias: [video],
            selectedIndex: 0,
            preview: video.thumbnailUrl
        )

        controller.present(payload, position: 42.0, isPlaying: true, isMuted: true)
        let expanded = controller.expandToFullScreen()

        XCTAssertEqual(expanded?.id, payload.id)
        XCTAssertFalse(controller.isPresented)
        XCTAssertNil(controller.activePayload)
        XCTAssertEqual(controller.expandedPayload?.id, payload.id)
        XCTAssertEqual(controller.currentPosition, 42.0, accuracy: 0.001)

        controller.dismissExpandedFullScreen()
        XCTAssertNil(controller.expandedPayload)
    }

    @MainActor
    func testGeometrySnapsToAllFourSafeAreaCornersAndClampsOutOfBoundsPoints() {
        let containerSize = CGSize(width: 393, height: 852)
        let safeInsets = EdgeInsets(top: 59, leading: 0, bottom: 34, trailing: 0)
        let landscapeSize = FloatingVideoMiniPlayerGeometry.playerSize(containerWidth: containerSize.width, aspectRatio: 16.0 / 9.0)
        let portraitSize = FloatingVideoMiniPlayerGeometry.playerSize(containerWidth: containerSize.width, aspectRatio: 9.0 / 16.0)

        XCTAssertGreaterThan(landscapeSize.width, landscapeSize.height)
        XCTAssertGreaterThan(portraitSize.height, portraitSize.width)

        let topLeading = FloatingVideoMiniPlayerGeometry.restingCenter(
            for: .topLeading,
            containerSize: containerSize,
            safeAreaInsets: safeInsets,
            playerSize: landscapeSize
        )
        let topTrailing = FloatingVideoMiniPlayerGeometry.restingCenter(
            for: .topTrailing,
            containerSize: containerSize,
            safeAreaInsets: safeInsets,
            playerSize: landscapeSize
        )
        let bottomLeading = FloatingVideoMiniPlayerGeometry.restingCenter(
            for: .bottomLeading,
            containerSize: containerSize,
            safeAreaInsets: safeInsets,
            playerSize: landscapeSize
        )
        let bottomTrailing = FloatingVideoMiniPlayerGeometry.restingCenter(
            for: .bottomTrailing,
            containerSize: containerSize,
            safeAreaInsets: safeInsets,
            playerSize: landscapeSize
        )

        let safeRect = FloatingVideoMiniPlayerGeometry.safeRect(
            containerSize: containerSize,
            safeAreaInsets: safeInsets
        )
        for center in [topLeading, topTrailing, bottomLeading, bottomTrailing] {
            XCTAssertGreaterThanOrEqual(center.x - landscapeSize.width / 2, safeRect.minX - 0.5)
            XCTAssertLessThanOrEqual(center.x + landscapeSize.width / 2, safeRect.maxX + 0.5)
            XCTAssertGreaterThanOrEqual(center.y - landscapeSize.height / 2, safeRect.minY - 0.5)
            XCTAssertLessThanOrEqual(center.y + landscapeSize.height / 2, safeRect.maxY + 0.5)
        }

        XCTAssertEqual(
            FloatingVideoMiniPlayerGeometry.nearestCorner(
                for: CGPoint(x: 40, y: 120),
                containerSize: containerSize,
                safeAreaInsets: safeInsets,
                playerSize: landscapeSize
            ),
            .topLeading
        )
        XCTAssertEqual(
            FloatingVideoMiniPlayerGeometry.nearestCorner(
                for: CGPoint(x: 360, y: 140),
                containerSize: containerSize,
                safeAreaInsets: safeInsets,
                playerSize: landscapeSize
            ),
            .topTrailing
        )
        XCTAssertEqual(
            FloatingVideoMiniPlayerGeometry.nearestCorner(
                for: CGPoint(x: 60, y: 740),
                containerSize: containerSize,
                safeAreaInsets: safeInsets,
                playerSize: landscapeSize
            ),
            .bottomLeading
        )
        XCTAssertEqual(
            FloatingVideoMiniPlayerGeometry.nearestCorner(
                for: CGPoint(x: 350, y: 760),
                containerSize: containerSize,
                safeAreaInsets: safeInsets,
                playerSize: landscapeSize
            ),
            .bottomTrailing
        )

        let clampedTopLeft = FloatingVideoMiniPlayerGeometry.clampedCenter(
            CGPoint(x: -500, y: -500),
            containerSize: containerSize,
            safeAreaInsets: safeInsets,
            playerSize: landscapeSize
        )
        XCTAssertEqual(clampedTopLeft.x, topLeading.x, accuracy: 0.5)
        XCTAssertEqual(clampedTopLeft.y, topLeading.y, accuracy: 0.5)

        let clampedBottomRight = FloatingVideoMiniPlayerGeometry.clampedCenter(
            CGPoint(x: 2_000, y: 2_000),
            containerSize: containerSize,
            safeAreaInsets: safeInsets,
            playerSize: landscapeSize
        )
        XCTAssertEqual(clampedBottomRight.x, bottomTrailing.x, accuracy: 0.5)
        XCTAssertEqual(clampedBottomRight.y, bottomTrailing.y, accuracy: 0.5)
    }

    @MainActor
    func testNegativeOrNonFinitePositionClampsToZeroOnPresent() {
        let controller = FloatingVideoMiniPlayerController()
        let video = makeMiniPlayerTestVideo(url: "https://example.invalid/video-3.mp4", width: 640, height: 360)
        let payload = FloatingVideoMiniPlayerSessionPayload(
            video: video,
            medias: [video],
            selectedIndex: 0,
            preview: video.thumbnailUrl
        )

        controller.present(payload, position: -10, isPlaying: false, isMuted: true)
        XCTAssertEqual(controller.currentPosition, 0)
        XCTAssertFalse(controller.isPlaying)
        XCTAssertTrue(controller.isMuted)

        controller.snap(to: .topLeading)
        XCTAssertEqual(controller.corner, .topLeading)

        controller.close()
        XCTAssertFalse(controller.isPresented)
    }
}

@MainActor
private func makeMiniPlayerTestVideo(url: String, width: Int64, height: Int64) -> UiMediaVideo {
    UiMediaVideo(
        url: url,
        thumbnailUrl: "",
        description: nil,
        height: Float(height),
        width: Float(width),
        customHeaders: nil,
        proxy: ProxyRef.System.shared,
        downloadUrl: nil,
        kind: .video,
        durationMillis: nil,
        livePhotoCoverUrl: nil
    )
}
