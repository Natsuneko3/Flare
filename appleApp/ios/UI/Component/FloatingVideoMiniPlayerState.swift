import CoreGraphics
import Foundation
import KotlinSharedUI
import Observation
import SwiftUI

nonisolated enum FloatingVideoMiniPlayerCorner: String, CaseIterable, Equatable, Sendable {
    case topLeading
    case topTrailing
    case bottomLeading
    case bottomTrailing
}

nonisolated enum FloatingVideoMiniPlayerGeometry: Sendable {
    static let defaultEdgeMargin: CGFloat = 12
    static let defaultTopExtraInset: CGFloat = 52
    static let defaultBottomExtraInset: CGFloat = 64
    static let defaultAspectRatio: CGFloat = 16.0 / 9.0

    static func playerSize(containerWidth: CGFloat, aspectRatio: CGFloat?) -> CGSize {
        let safeWidth = max(containerWidth, 240)
        let resolvedAspect: CGFloat
        if let aspectRatio, aspectRatio.isFinite, aspectRatio > 0 {
            resolvedAspect = min(max(aspectRatio, 0.65), 2.0)
        } else {
            resolvedAspect = defaultAspectRatio
        }

        if resolvedAspect >= 1 {
            let width = min(216, max(148, safeWidth * 0.56))
            let height = min(max(width / resolvedAspect, 104), 160)
            return CGSize(width: width.rounded(), height: height.rounded())
        } else {
            let width = min(136, max(112, safeWidth * 0.36))
            let height = min(max(width / resolvedAspect, 150), 210)
            return CGSize(width: width.rounded(), height: height.rounded())
        }
    }

    static func safeRect(
        containerSize: CGSize,
        safeAreaInsets: EdgeInsets,
        edgeMargin: CGFloat = defaultEdgeMargin,
        topExtraInset: CGFloat = defaultTopExtraInset,
        bottomExtraInset: CGFloat = defaultBottomExtraInset
    ) -> CGRect {
        let minX = safeAreaInsets.leading + edgeMargin
        let maxX = max(minX, containerSize.width - safeAreaInsets.trailing - edgeMargin)
        let minY = safeAreaInsets.top + topExtraInset
        let maxY = max(minY, containerSize.height - safeAreaInsets.bottom - bottomExtraInset)
        return CGRect(x: minX, y: minY, width: max(0, maxX - minX), height: max(0, maxY - minY))
    }

    static func restingCenter(
        for corner: FloatingVideoMiniPlayerCorner,
        containerSize: CGSize,
        safeAreaInsets: EdgeInsets,
        playerSize: CGSize,
        edgeMargin: CGFloat = defaultEdgeMargin,
        topExtraInset: CGFloat = defaultTopExtraInset,
        bottomExtraInset: CGFloat = defaultBottomExtraInset
    ) -> CGPoint {
        let rect = safeRect(
            containerSize: containerSize,
            safeAreaInsets: safeAreaInsets,
            edgeMargin: edgeMargin,
            topExtraInset: topExtraInset,
            bottomExtraInset: bottomExtraInset
        )
        let halfWidth = playerSize.width / 2
        let halfHeight = playerSize.height / 2

        let leadingX = min(rect.minX + halfWidth, rect.midX)
        let trailingX = max(rect.maxX - halfWidth, rect.midX)
        let topY = min(rect.minY + halfHeight, rect.midY)
        let bottomY = max(rect.maxY - halfHeight, rect.midY)

        switch corner {
        case .topLeading:
            return CGPoint(x: leadingX, y: topY)
        case .topTrailing:
            return CGPoint(x: trailingX, y: topY)
        case .bottomLeading:
            return CGPoint(x: leadingX, y: bottomY)
        case .bottomTrailing:
            return CGPoint(x: trailingX, y: bottomY)
        }
    }

    static func clampedCenter(
        _ point: CGPoint,
        containerSize: CGSize,
        safeAreaInsets: EdgeInsets,
        playerSize: CGSize,
        edgeMargin: CGFloat = defaultEdgeMargin,
        topExtraInset: CGFloat = defaultTopExtraInset,
        bottomExtraInset: CGFloat = defaultBottomExtraInset
    ) -> CGPoint {
        let topLeading = restingCenter(
            for: .topLeading,
            containerSize: containerSize,
            safeAreaInsets: safeAreaInsets,
            playerSize: playerSize,
            edgeMargin: edgeMargin,
            topExtraInset: topExtraInset,
            bottomExtraInset: bottomExtraInset
        )
        let bottomTrailing = restingCenter(
            for: .bottomTrailing,
            containerSize: containerSize,
            safeAreaInsets: safeAreaInsets,
            playerSize: playerSize,
            edgeMargin: edgeMargin,
            topExtraInset: topExtraInset,
            bottomExtraInset: bottomExtraInset
        )

        let clampedX = min(max(point.x, topLeading.x), bottomTrailing.x)
        let clampedY = min(max(point.y, topLeading.y), bottomTrailing.y)
        return CGPoint(x: clampedX, y: clampedY)
    }

    static func nearestCorner(
        for predictedEndCenter: CGPoint,
        containerSize: CGSize,
        safeAreaInsets: EdgeInsets,
        playerSize: CGSize,
        edgeMargin: CGFloat = defaultEdgeMargin,
        topExtraInset: CGFloat = defaultTopExtraInset,
        bottomExtraInset: CGFloat = defaultBottomExtraInset
    ) -> FloatingVideoMiniPlayerCorner {
        var bestCorner: FloatingVideoMiniPlayerCorner = .bottomTrailing
        var bestDistance = CGFloat.greatestFiniteMagnitude

        for candidate in FloatingVideoMiniPlayerCorner.allCases {
            let center = restingCenter(
                for: candidate,
                containerSize: containerSize,
                safeAreaInsets: safeAreaInsets,
                playerSize: playerSize,
                edgeMargin: edgeMargin,
                topExtraInset: topExtraInset,
                bottomExtraInset: bottomExtraInset
            )
            let dx = predictedEndCenter.x - center.x
            let dy = predictedEndCenter.y - center.y
            let distanceSquared = dx * dx + dy * dy
            if distanceSquared < bestDistance {
                bestDistance = distanceSquared
                bestCorner = candidate
            }
        }
        return bestCorner
    }
}

struct FloatingVideoMiniPlayerSessionPayload: Identifiable {
    let id: UUID
    let video: UiMediaVideo
    let medias: [any UiMedia]
    let selectedIndex: Int
    let preview: String?
    let previewProxy: ProxyRef
    let previewAspectRatio: CGFloat?
    let statusKey: String?
    let userHandle: String?
    let post: UiTimelineV2.Post?
    let quotes: [UiTimelineV2.Post]
    let playbackRate: Float

    init(
        id: UUID = UUID(),
        video: UiMediaVideo,
        medias: [any UiMedia],
        selectedIndex: Int,
        preview: String?,
        previewProxy: ProxyRef = ProxyRef.Global.shared,
        previewAspectRatio: CGFloat? = nil,
        statusKey: String? = nil,
        userHandle: String? = nil,
        post: UiTimelineV2.Post? = nil,
        quotes: [UiTimelineV2.Post] = [],
        playbackRate: Float = 1
    ) {
        self.id = id
        self.video = video
        self.medias = medias
        self.selectedIndex = selectedIndex
        self.preview = preview
        self.previewProxy = previewProxy
        self.previewAspectRatio = previewAspectRatio
        self.statusKey = statusKey
        self.userHandle = userHandle
        self.post = post
        self.quotes = quotes
        self.playbackRate = playbackRate
    }
}

@MainActor
@Observable
final class FloatingVideoMiniPlayerController {
    static let shared = FloatingVideoMiniPlayerController()

    private(set) var activePayload: FloatingVideoMiniPlayerSessionPayload?
    var expandedPayload: FloatingVideoMiniPlayerSessionPayload?
    private(set) var isPlaying: Bool = true
    private(set) var isMuted: Bool = false
    private(set) var currentPosition: Double = 0
    private(set) var corner: FloatingVideoMiniPlayerCorner = .bottomTrailing
    private(set) var controlsVisible: Bool = true

    var isPresented: Bool {
        activePayload != nil
    }

    init() {}

    func present(
        _ payload: FloatingVideoMiniPlayerSessionPayload,
        position: Double,
        isPlaying: Bool = true,
        isMuted: Bool = false
    ) {
        expandedPayload = nil
        activePayload = payload
        currentPosition = position.isFinite && position > 0 ? position : 0
        self.isPlaying = isPlaying
        self.isMuted = isMuted
        controlsVisible = true
    }

    func togglePlayPause() {
        guard isPresented else { return }
        isPlaying.toggle()
    }

    func setPlaying(_ playing: Bool) {
        guard isPresented else { return }
        isPlaying = playing
    }

    func toggleMute() {
        guard isPresented else { return }
        isMuted.toggle()
    }

    func setMuted(_ muted: Bool) {
        guard isPresented else { return }
        isMuted = muted
    }

    func updatePosition(_ seconds: Double) {
        guard isPresented, seconds.isFinite, seconds >= 0 else { return }
        currentPosition = seconds
    }

    func toggleControls() {
        guard isPresented else { return }
        controlsVisible.toggle()
    }

    func setControlsVisible(_ visible: Bool) {
        guard isPresented else { return }
        controlsVisible = visible
    }

    func snap(to corner: FloatingVideoMiniPlayerCorner) {
        self.corner = corner
    }

    @discardableResult
    func expandToFullScreen() -> FloatingVideoMiniPlayerSessionPayload? {
        guard let payload = activePayload else { return nil }
        activePayload = nil
        controlsVisible = true
        expandedPayload = payload
        return payload
    }

    func dismissExpandedFullScreen() {
        expandedPayload = nil
    }

    func close() {
        activePayload = nil
        isPlaying = false
        controlsVisible = true
    }

    func dismissForFullScreenViewer() {
        guard isPresented else { return }
        close()
    }
}
