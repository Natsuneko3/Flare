import AVFoundation
import Combine
import FlareAppleCore
import FlareAppleUI
import KotlinSharedUI
import LazyPager
import SwiftUI
import UIKit

struct FloatingVideoMiniPlayerOverlay: View {
    @State private var controller = FloatingVideoMiniPlayerController.shared
    @State private var dragTranslation: CGSize = .zero
    @State private var isDragging = false

    var body: some View {
        Group {
            if let payload = controller.activePayload {
                GeometryReader { proxy in
                    let playerSize = FloatingVideoMiniPlayerGeometry.playerSize(
                        containerWidth: proxy.size.width,
                        aspectRatio: resolvedAspectRatio(for: payload)
                    )
                    let restingCenter = FloatingVideoMiniPlayerGeometry.restingCenter(
                        for: controller.corner,
                        containerSize: proxy.size,
                        safeAreaInsets: proxy.safeAreaInsets,
                        playerSize: playerSize
                    )
                    let liveCenter = FloatingVideoMiniPlayerGeometry.clampedCenter(
                        CGPoint(
                            x: restingCenter.x + dragTranslation.width,
                            y: restingCenter.y + dragTranslation.height
                        ),
                        containerSize: proxy.size,
                        safeAreaInsets: proxy.safeAreaInsets,
                        playerSize: playerSize
                    )

                    FloatingVideoMiniPlayerCard(
                        controller: controller,
                        payload: payload,
                        size: playerSize
                    )
                    .position(liveCenter)
                    .gesture(
                        DragGesture(minimumDistance: 4)
                            .onChanged { value in
                                isDragging = true
                                dragTranslation = value.translation
                            }
                            .onEnded { value in
                                let predictedCenter = CGPoint(
                                    x: restingCenter.x + value.predictedEndTranslation.width,
                                    y: restingCenter.y + value.predictedEndTranslation.height
                                )
                                let snappedCorner = FloatingVideoMiniPlayerGeometry.nearestCorner(
                                    for: predictedCenter,
                                    containerSize: proxy.size,
                                    safeAreaInsets: proxy.safeAreaInsets,
                                    playerSize: playerSize
                                )
                                withAnimation(.spring(response: 0.34, dampingFraction: 0.82)) {
                                    controller.snap(to: snappedCorner)
                                    dragTranslation = .zero
                                    isDragging = false
                                }
                            }
                    )
                    .transition(.scale(scale: 0.86).combined(with: .opacity))
                }
                .ignoresSafeArea()
            }
        }
        .animation(.spring(response: 0.32, dampingFraction: 0.86), value: controller.isPresented)
        .fullScreenCover(item: $controller.expandedPayload) { payload in
            NavigationStack {
                MediaViewerScreen(
                    medias: payload.medias,
                    initialIndex: payload.selectedIndex,
                    preview: payload.preview,
                    previewProxy: payload.previewProxy,
                    previewAspectRatio: payload.previewAspectRatio,
                    previewIsImage: false,
                    shareContext: MediaViewerShareContext(
                        statusKey: payload.statusKey,
                        userHandle: payload.userHandle
                    ),
                    post: payload.post,
                    quotes: payload.quotes
                )
            }
            .background(ClearFullScreenBackground())
            .colorScheme(.dark)
        }
    }

    private func resolvedAspectRatio(for payload: FloatingVideoMiniPlayerSessionPayload) -> CGFloat? {
        if let ratio = payload.video.aspectRatio, ratio.isFinite, ratio > 0 {
            return CGFloat(ratio)
        }
        return payload.previewAspectRatio
    }
}

private struct FloatingVideoMiniPlayerCard: View {
    @Environment(\.scenePhase) private var scenePhase
    let controller: FloatingVideoMiniPlayerController
    let payload: FloatingVideoMiniPlayerSessionPayload
    let size: CGSize

    @State private var session = VideoPlaybackSession()
    @State private var arbiterOwner = MiniPlayerArbiterOwner()
    @State private var autoHideTask: Task<Void, Never>?

    private let cornerRadius: CGFloat = 16

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)

        ZStack {
            Color.black

            if !session.hasDisplayedFrame {
                NetworkImage(data: payload.video.preview, contentMode: .fill)
                    .scaledToFill()
                    .allowsHitTesting(false)
            }

            if let player = session.player {
                FloatingMiniPlayerSurface(
                    player: player,
                    canDisplayFrame: session.hasRestoredPosition,
                    onReady: session.surfaceReady
                )
                .id(payload.video.url)
                .allowsHitTesting(false)
            }

            FlareVoiceWaveGlow(
                active: controller.isPlaying && !controller.isMuted,
                level: 0.28,
                height: 36
            ) {
                Color.clear
            }
            .allowsHitTesting(false)

            if controller.controlsVisible {
                controlsOverlay
                    .transition(.opacity)
            }
        }
        .frame(width: size.width, height: size.height)
        .clipShape(shape)
        .overlay {
            shape
                .strokeBorder(
                    LinearGradient(
                        colors: [
                            Color.white.opacity(0.45),
                            Color.white.opacity(0.16),
                            Color.white.opacity(0.28),
                        ],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    ),
                    lineWidth: 1
                )
                .allowsHitTesting(false)
        }
        .shadow(color: .black.opacity(0.32), radius: 16, x: 0, y: 8)
        .contentShape(shape)
        .onTapGesture {
            withAnimation(.easeInOut(duration: 0.18)) {
                controller.toggleControls()
            }
            scheduleAutoHideIfNeeded()
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("floating_video_mini_player")
        .onAppear {
            startPlayback()
            scheduleAutoHideIfNeeded()
        }
        .onChange(of: payload.id) { _, _ in
            startPlayback()
            scheduleAutoHideIfNeeded()
        }
        .onChange(of: controller.isPlaying) { _, playing in
            session.setPlaying(playing, rate: payload.playbackRate)
            scheduleAutoHideIfNeeded()
        }
        .onChange(of: controller.isMuted) { _, muted in
            session.setMuted(muted)
        }
        .onChange(of: scenePhase) { _, phase in
            if phase != .active {
                session.setPlaying(false, rate: payload.playbackRate)
            } else if controller.isPlaying {
                startPlayback()
            }
        }
        .onReceive(session.updates) { _ in
            if session.position.isFinite, session.position >= 0 {
                controller.updatePosition(session.position)
            }
        }
        .onDisappear {
            autoHideTask?.cancel()
            autoHideTask = nil
            stopPlayback(continuingHandoff: false)
        }
    }

    private var controlsOverlay: some View {
        ZStack {
            Color.black.opacity(0.30)
                .allowsHitTesting(false)

            VStack {
                HStack {
                    glassControlButton(
                        systemImage: "arrow.up.left.and.arrow.down.right",
                        accessibilityLabel: "Expand video to full screen",
                        identifier: "floating_mini_player_expand_button"
                    ) {
                        expandToFullScreen()
                    }
                    Spacer()
                    glassControlButton(
                        systemImage: "xmark",
                        accessibilityLabel: "Close mini player",
                        identifier: "floating_mini_player_close_button"
                    ) {
                        closeMiniPlayer()
                    }
                }

                Spacer()

                HStack(spacing: 12) {
                    glassControlButton(
                        systemImage: controller.isPlaying ? "pause.fill" : "play.fill",
                        accessibilityLabel: controller.isPlaying ? "Pause video" : "Play video",
                        identifier: "floating_mini_player_play_pause_button"
                    ) {
                        controller.togglePlayPause()
                        scheduleAutoHideIfNeeded()
                    }

                    glassControlButton(
                        systemImage: controller.isMuted ? "speaker.slash.fill" : "speaker.wave.2.fill",
                        accessibilityLabel: controller.isMuted ? "Unmute video" : "Mute video",
                        identifier: "floating_mini_player_mute_button"
                    ) {
                        controller.toggleMute()
                        scheduleAutoHideIfNeeded()
                    }
                }
            }
            .padding(8)
        }
    }

    private func glassControlButton(
        systemImage: String,
        accessibilityLabel: String,
        identifier: String,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(.white)
                .frame(width: 30, height: 30)
                .background(.ultraThinMaterial, in: Circle())
                .overlay {
                    Circle()
                        .strokeBorder(Color.white.opacity(0.32), lineWidth: 0.75)
                }
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Text(verbatim: accessibilityLabel))
        .accessibilityIdentifier(identifier)
    }

    private func startPlayback() {
        let video = payload.video
        let activeSession = session
        VideoPlaybackArbiter.shared.register(
            arbiterOwner,
            stop: { [weak activeSession] in
                activeSession?.detach()
            },
            reconsider: {},
            willHandoff: { url in
                VideoPlaybackSession.continuePlayback(to: url)
            }
        )
        VideoPlaybackArbiter.shared.present(arbiterOwner, selectedMediaURL: video.url)
        guard VideoPlaybackArbiter.shared.acquire(arbiterOwner) else { return }
        session.play(
            media: video,
            position: controller.currentPosition > 0 ? controller.currentPosition : nil,
            muted: controller.isMuted,
            rate: payload.playbackRate,
            playing: controller.isPlaying
        )
    }

    private func stopPlayback(continuingHandoff: Bool) {
        let url = payload.video.url
        if session.position.isFinite, session.position >= 0 {
            MediaPlaybackMemory.shared.save(session.position, for: url)
            controller.updatePosition(session.position)
        }
        if continuingHandoff {
            VideoPlaybackSession.continuePlayback(to: url)
        }
        session.detach()
        VideoPlaybackArbiter.shared.withdraw(arbiterOwner, mediaURLs: [url], selectedMediaURL: url)
        if !continuingHandoff {
            VideoPlaybackSession.finishHandoff()
        }
    }

    private func expandToFullScreen() {
        autoHideTask?.cancel()
        stopPlayback(continuingHandoff: true)
        controller.expandToFullScreen()
    }

    private func closeMiniPlayer() {
        autoHideTask?.cancel()
        stopPlayback(continuingHandoff: false)
        controller.close()
    }

    private func scheduleAutoHideIfNeeded() {
        autoHideTask?.cancel()
        guard controller.controlsVisible, controller.isPlaying else { return }
        autoHideTask = Task { @MainActor in
            try? await Task.sleep(for: .seconds(3.5))
            guard !Task.isCancelled, controller.isPresented, controller.isPlaying else { return }
            withAnimation(.easeInOut(duration: 0.2)) {
                controller.setControlsVisible(false)
            }
        }
    }
}

@MainActor
private final class MiniPlayerArbiterOwner {}

private struct FloatingMiniPlayerSurface: UIViewRepresentable {
    let player: AVPlayer
    let canDisplayFrame: Bool
    let onReady: () -> Void

    func makeUIView(context: Context) -> VideoPlaybackSurfaceView {
        let view = VideoPlaybackSurfaceView()
        view.playerLayer.videoGravity = .resizeAspectFill
        view.onReady = onReady
        view.canDisplayFrame = canDisplayFrame
        view.player = player
        return view
    }

    func updateUIView(_ uiView: VideoPlaybackSurfaceView, context: Context) {
        uiView.playerLayer.videoGravity = .resizeAspectFill
        uiView.onReady = onReady
        uiView.canDisplayFrame = canDisplayFrame
        uiView.player = player
    }

    static func dismantleUIView(_ uiView: VideoPlaybackSurfaceView, coordinator: ()) {
        uiView.player = nil
    }
}
