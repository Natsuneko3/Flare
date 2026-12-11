import CoreGraphics
import Foundation
import SwiftUI
import UIKit
import XCTest

@MainActor
final class FlareGlassWaveTests: XCTestCase {
    func testWaveMetricsProgressBandStrengthAndVoiceLevel() {
        XCTAssertEqual(FlareGlassWaveMetrics.distortionProgress(elapsed: -0.1), 0, accuracy: 0.0001)
        XCTAssertEqual(FlareGlassWaveMetrics.distortionProgress(elapsed: 0), 0, accuracy: 0.0001)
        let quarter = FlareGlassWaveMetrics.distortionProgress(elapsed: FlareGlassWaveMetrics.distortionDuration * 0.25)
        let half = FlareGlassWaveMetrics.distortionProgress(elapsed: FlareGlassWaveMetrics.distortionDuration * 0.5)
        XCTAssertGreaterThan(quarter, 0.5)
        XCTAssertGreaterThan(half, quarter)
        XCTAssertLessThan(half, 1.0)
        XCTAssertEqual(
            FlareGlassWaveMetrics.distortionProgress(elapsed: FlareGlassWaveMetrics.distortionDuration),
            1.0,
            accuracy: 0.0001
        )

        XCTAssertEqual(FlareGlassWaveMetrics.distortionBandStrength(progress: 0), 0, accuracy: 0.0001)
        XCTAssertEqual(FlareGlassWaveMetrics.distortionBandStrength(progress: 0.5), 1.0, accuracy: 0.001)
        XCTAssertEqual(FlareGlassWaveMetrics.distortionBandStrength(progress: 1.0), 0, accuracy: 0.0001)

        XCTAssertEqual(
            FlareGlassWaveMetrics.syntheticVoiceLevel(elapsed: 0.5, active: false, reducedMotion: false),
            0,
            accuracy: 0.0001
        )
        XCTAssertEqual(
            FlareGlassWaveMetrics.syntheticVoiceLevel(elapsed: 0.5, active: true, reducedMotion: true),
            FlareGlassWaveMetrics.reducedMotionVoiceLevel,
            accuracy: 0.0001
        )

        let samples = (0...24).map { step in
            FlareGlassWaveMetrics.syntheticVoiceLevel(
                elapsed: Double(step) * 0.1,
                active: true,
                reducedMotion: false
            )
        }
        XCTAssertTrue(samples.allSatisfy { $0 >= 0.23 && $0 <= 0.93 })
        XCTAssertGreaterThan((samples.max() ?? 0) - (samples.min() ?? 0), 0.25)
    }

    func testVoiceGlowAndDistortionWaveMeasureAcrossColorSchemes() {
        let proposal = CGSize(width: 360, height: 140)
        for scheme in [ColorScheme.light, .dark] {
            for reduceMotion in [false, true] {
                let voiceSize = measuredSize(
                    of: FlareVoiceWaveGlow(
                        active: true,
                        level: 0.75,
                        reduceMotionOverride: reduceMotion,
                        phaseOverride: 0.8
                    ) {
                        Text("Agent Composer")
                            .padding()
                            .frame(maxWidth: .infinity)
                    }
                    .environment(\.colorScheme, scheme),
                    in: proposal
                )
                XCTAssertGreaterThan(voiceSize.width, 100)
                XCTAssertGreaterThan(voiceSize.height, 40)

                for direction in [FlareGlassWaveDirection.center, .horizontal, .vertical] {
                    let waveSize = measuredSize(
                        of: FlareDistortionWaveOverlay(
                            trigger: "demo",
                            direction: direction,
                            reduceMotionOverride: reduceMotion,
                            progressOverride: 0.45
                        ) {
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .fill(Color.secondary.opacity(0.2))
                                .frame(height: 96)
                        }
                        .environment(\.colorScheme, scheme),
                        in: proposal
                    )
                    XCTAssertGreaterThan(waveSize.width, 100)
                    XCTAssertEqual(waveSize.height, 96, accuracy: 2)
                }
            }
        }
    }

    func testRenderOffscreenWaveEffectsGalleryPNG() throws {
        let gallery = FlareGlassWaveGalleryView()
        let canvasSize = CGSize(width: 920, height: 760)
        let host = UIHostingController(rootView: gallery)
        host.view.backgroundColor = .clear
        host.view.frame = CGRect(origin: .zero, size: canvasSize)

        var temporaryWindow: UIWindow?
        if let scene = UIApplication.shared.connectedScenes
            .compactMap({ $0 as? UIWindowScene })
            .first {
            let window = UIWindow(windowScene: scene)
            window.frame = CGRect(origin: .zero, size: canvasSize)
            window.rootViewController = host
            window.isHidden = false
            temporaryWindow = window
        }
        defer {
            temporaryWindow?.isHidden = true
            temporaryWindow?.rootViewController = nil
        }

        host.view.setNeedsLayout()
        host.view.layoutIfNeeded()
        RunLoop.main.run(until: Date().addingTimeInterval(0.08))

        let rendererFormat = UIGraphicsImageRendererFormat()
        rendererFormat.scale = 2.0
        rendererFormat.opaque = true
        let renderer = UIGraphicsImageRenderer(size: canvasSize, format: rendererFormat)
        let image = renderer.image { ctx in
            let drewHierarchy = host.view.drawHierarchy(
                in: CGRect(origin: .zero, size: canvasSize),
                afterScreenUpdates: true
            )
            if !drewHierarchy {
                host.view.layer.render(in: ctx.cgContext)
            }
        }

        let pngData = try XCTUnwrap(image.pngData())
        XCTAssertGreaterThan(pngData.count, 10_000)

        let outputURL = URL(fileURLWithPath: "/tmp/flare_ios_wave_verify.png")
        try pngData.write(to: outputURL, options: .atomic)
        XCTAssertTrue(FileManager.default.fileExists(atPath: outputURL.path))
    }

    private func measuredSize<V: View>(
        of view: V,
        in proposed: CGSize
    ) -> CGSize {
        UIHostingController(rootView: view).sizeThatFits(in: proposed)
    }
}

private struct FlareGlassWaveGalleryView: View {
    var body: some View {
        HStack(spacing: 0) {
            galleryColumn(title: "Light Mode", scheme: .light)
            galleryColumn(title: "Dark Mode", scheme: .dark)
        }
        .frame(width: 920, height: 760)
    }

    private func galleryColumn(title: String, scheme: ColorScheme) -> some View {
        let backdrop = LinearGradient(
            colors: scheme == .dark
                ? [Color(red: 0.06, green: 0.08, blue: 0.14), Color(red: 0.11, green: 0.12, blue: 0.22)]
                : [Color(red: 0.89, green: 0.94, blue: 0.99), Color(red: 0.96, green: 0.92, blue: 0.98)],
            startPoint: .topLeading,
            endPoint: .bottomTrailing
        )

        return ZStack {
            backdrop
            VStack(alignment: .leading, spacing: 20) {
                Text(verbatim: "Flare Wave Effects — \(title)")
                    .font(.headline)
                    .foregroundStyle(scheme == .dark ? Color.white : Color.black)

                FlareDistortionWaveOverlay(
                    trigger: "demo",
                    direction: .center,
                    reduceMotionOverride: false,
                    progressOverride: 0.45
                ) {
                    HStack {
                        Text(verbatim: "Distortion Wave (Center)")
                        Spacer()
                        Text(verbatim: "45%")
                            .foregroundStyle(.secondary)
                    }
                    .padding(18)
                    .frame(maxWidth: .infinity, minHeight: 112)
                    .background(
                        scheme == .dark ? Color.white.opacity(0.08) : Color.white.opacity(0.65),
                        in: RoundedRectangle(cornerRadius: 18, style: .continuous)
                    )
                }
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))

                FlareDistortionWaveOverlay(
                    trigger: "demo",
                    direction: .horizontal,
                    reduceMotionOverride: false,
                    progressOverride: 0.50
                ) {
                    HStack {
                        Text(verbatim: "Distortion Wave (Horizontal)")
                        Spacer()
                        Text(verbatim: "50%")
                            .foregroundStyle(.secondary)
                    }
                    .padding(18)
                    .frame(maxWidth: .infinity, minHeight: 112)
                    .background(
                        scheme == .dark ? Color.white.opacity(0.08) : Color.white.opacity(0.65),
                        in: RoundedRectangle(cornerRadius: 18, style: .continuous)
                    )
                }
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))

                FlareVoiceWaveGlow(
                    active: true,
                    level: 0.78,
                    height: 84,
                    reduceMotionOverride: false,
                    phaseOverride: 0.85
                ) {
                    HStack {
                        Text(verbatim: "AI Agent Thinking… (Voice Wave Glow)")
                        Spacer()
                    }
                    .padding(18)
                    .frame(maxWidth: .infinity, minHeight: 96)
                }
                .background(
                    scheme == .dark ? Color.white.opacity(0.06) : Color.white.opacity(0.58),
                    in: RoundedRectangle(cornerRadius: 18, style: .continuous)
                )
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))

                Spacer(minLength: 0)
            }
            .padding(22)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .environment(\.colorScheme, scheme)
    }
}
