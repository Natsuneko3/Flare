import SwiftUI
import KotlinSharedUI
import FlareAppleCore
import FlareAppleUI
import AVFAudio
import UIKit

@main
struct FlareApp: App {
    @Environment(\.scenePhase) private var scenePhase
    @State private var hasTriggeredColdStartWave = false

    init() {
        MediaCacheMaintenance.configure()
        configureAudioSessionForMixing()
        let firebaseEnabled = FirebaseBootstrap.configureIfAvailable()
        if firebaseEnabled {
            AppleSharedHelper.shared.setupCrashlytics()
        }
        ProxySessionConfigurator.install()
        AppleSharedHelper.shared.installSilentWebCookieRenewer(renewer: AppleSilentWebCookieRenewer.shared)
        AppleSharedHelper.shared.initialize(
            inAppNotification: SwiftInAppNotification.shared,
            swiftFormatter: Formatter.shared,
            swiftPlatformTextRenderer: PlatformTextRenderer.shared,
            swiftOnDeviceAI: FoundationModelOnDeviceAI.shared
        )
    }
    var body: some Scene {
        WindowGroup {
            FlareTheme {
                root
            }
            .overlay {
                FloatingVideoMiniPlayerOverlay()
            }
            .overlay {
                FlareRootDistortionWaveHost()
            }
            .modifier(IOSTimelineListEnvironment())
        .ugoiraExportStatus()
            .onChange(of: scenePhase, initial: true) { _, phase in
                MediaCacheMaintenance.handleScenePhase(phase)
                PluginRuntimeLifecycleFacadeV1().setForeground(active: phase == .active)
            }
            .onReceive(NotificationCenter.default.publisher(for: UIApplication.didEnterBackgroundNotification)) { _ in
                MediaProxy.shared.setRelayForeground(active: false)
            }
            .onReceive(NotificationCenter.default.publisher(for: UIApplication.willEnterForegroundNotification)) { _ in
                MediaProxy.shared.setRelayForeground(active: true)
            }
            .onReceive(NotificationCenter.default.publisher(for: UIApplication.didReceiveMemoryWarningNotification)) { _ in
                Task.detached {
                    try? await PluginRuntimeLifecycleFacadeV1().onMemoryPressure()
                }
            }
        }
    }

    @ViewBuilder
    private var root: some View {
        #if DEBUG
        if ProcessInfo.processInfo.arguments.contains("--media-viewer-test") {
            MediaViewerTestFixture()
        } else if ProcessInfo.processInfo.arguments.contains("--timeline-media-scroll-test") {
            TimelineMediaScrollTestFixture()
        } else if ProcessInfo.processInfo.arguments.contains("--post-appearance-preview") {
            PostAppearancePreview()
        } else {
            appRoot
        }
        #else
        appRoot
        #endif
    }

    @ViewBuilder
    private var appRoot: some View {
        Group {
            if #available(iOS 18.0, *) {
                FlareRoot()
            } else {
                BackportFlareRoot()
            }
        }
        .task {
            guard !hasTriggeredColdStartWave else { return }
            hasTriggeredColdStartWave = true
            try? await Task.sleep(for: .milliseconds(120))
            FlareDistortionWaveCoordinator.shared.triggerWave(style: .centerShowcase)
        }
    }
    
    func configureAudioSessionForMixing() {
        AudioSessionManager.shared.activateAmbient()
    }
}
