import CoreGraphics
import Foundation
import SwiftUI
import UIKit
import XCTest

@MainActor
final class FlareGlassLoadingTests: XCTestCase {
    func testLoadingMetricsPeriodsDeterminateTrimAndShimmerPhaseConsistency() {
        XCTAssertEqual(FlareGlassLoadingMetrics.rotationPeriod, 1.15, accuracy: 0.0001)
        XCTAssertEqual(FlareGlassLoadingMetrics.sweepPeriod, 1.60, accuracy: 0.0001)
        XCTAssertEqual(FlareGlassLoadingMetrics.shimmerPeriod, 1.55, accuracy: 0.0001)
        XCTAssertEqual(FlareGlassLoadingMetrics.minTrim, 0.15, accuracy: 0.0001)
        XCTAssertEqual(FlareGlassLoadingMetrics.maxTrim, 0.68, accuracy: 0.0001)
        XCTAssertEqual(FlareGlassLoadingMetrics.reducedMotionTrim, 0.40, accuracy: 0.0001)

        // Rotation wraps cleanly every 1.15s, including negative elapsed offsets.
        XCTAssertEqual(FlareGlassLoadingMetrics.rotationDegrees(at: 0), 0, accuracy: 0.001)
        XCTAssertEqual(
            FlareGlassLoadingMetrics.rotationDegrees(at: FlareGlassLoadingMetrics.rotationPeriod / 2.0),
            180.0,
            accuracy: 0.001
        )
        XCTAssertEqual(
            FlareGlassLoadingMetrics.rotationDegrees(at: FlareGlassLoadingMetrics.rotationPeriod),
            0,
            accuracy: 0.001
        )
        let negativeRotation = FlareGlassLoadingMetrics.rotationDegrees(at: -0.25)
        XCTAssertGreaterThanOrEqual(negativeRotation, 0)
        XCTAssertLessThan(negativeRotation, 360)

        // Breathing arc trim oscillates smoothly between minTrim and maxTrim.
        XCTAssertEqual(
            FlareGlassLoadingMetrics.sweepTrim(at: 0),
            FlareGlassLoadingMetrics.minTrim,
            accuracy: 0.001
        )
        XCTAssertEqual(
            FlareGlassLoadingMetrics.sweepTrim(at: FlareGlassLoadingMetrics.sweepPeriod),
            FlareGlassLoadingMetrics.maxTrim,
            accuracy: 0.001
        )
        XCTAssertEqual(
            FlareGlassLoadingMetrics.sweepTrim(at: FlareGlassLoadingMetrics.sweepPeriod * 2.0),
            FlareGlassLoadingMetrics.minTrim,
            accuracy: 0.001
        )

        // Determinate progress clamps cleanly and guarantees a visible minimum arc for tiny > 0 values.
        XCTAssertEqual(FlareGlassLoadingMetrics.determinateTrim(for: -0.5), 0, accuracy: 0.0001)
        XCTAssertEqual(FlareGlassLoadingMetrics.determinateTrim(for: 0), 0, accuracy: 0.0001)
        XCTAssertEqual(FlareGlassLoadingMetrics.determinateTrim(for: 0.01), 0.05, accuracy: 0.0001)
        XCTAssertEqual(FlareGlassLoadingMetrics.determinateTrim(for: 0.5), 0.44, accuracy: 0.0001)
        XCTAssertEqual(FlareGlassLoadingMetrics.determinateTrim(for: 1.0), 0.88, accuracy: 0.0001)
        XCTAssertEqual(FlareGlassLoadingMetrics.determinateTrim(for: 2.0), 0.88, accuracy: 0.0001)

        // Shimmer phase sweeps [-0.6, 1.6) with exact 1.55s periodicity.
        let t = 0.42
        let p0 = FlareGlassLoadingMetrics.shimmerPhase(at: t)
        let p1 = FlareGlassLoadingMetrics.shimmerPhase(at: t + FlareGlassLoadingMetrics.shimmerPeriod)
        XCTAssertEqual(p0, p1, accuracy: 0.0001)
        XCTAssertGreaterThanOrEqual(p0, FlareGlassLoadingMetrics.shimmerMinPhase)
        XCTAssertLessThan(p0, FlareGlassLoadingMetrics.shimmerMaxPhase)
    }

    func testContainedRingProgressAndReduceMotionMeasureAcrossColorSchemes() {
        let schemes: [ColorScheme] = [.light, .dark]
        for scheme in schemes {
            for reduceMotion in [false, true] {
                let containedDefault = measuredSize(
                    of: FlareGlassLoadingView(
                        style: .contained,
                        reduceMotionOverride: reduceMotion
                    )
                    .environment(\.colorScheme, scheme)
                )
                XCTAssertEqual(containedDefault.width, 52, accuracy: 0.5)
                XCTAssertEqual(containedDefault.height, 52, accuracy: 0.5)

                let containedCustom = measuredSize(
                    of: FlareGlassLoadingView(
                        style: .contained,
                        progress: 0.65,
                        size: 64,
                        reduceMotionOverride: reduceMotion
                    )
                    .environment(\.colorScheme, scheme)
                )
                XCTAssertEqual(containedCustom.width, 64, accuracy: 0.5)
                XCTAssertEqual(containedCustom.height, 64, accuracy: 0.5)

                let ringDefault = measuredSize(
                    of: FlareGlassLoadingView(
                        style: .ring,
                        reduceMotionOverride: reduceMotion
                    )
                    .environment(\.colorScheme, scheme)
                )
                XCTAssertEqual(ringDefault.width, 24, accuracy: 0.5)
                XCTAssertEqual(ringDefault.height, 24, accuracy: 0.5)

                for side in [CGFloat(16), CGFloat(24), CGFloat(32)] {
                    let ringSized = measuredSize(
                        of: FlareGlassLoadingView(
                            style: .ring,
                            progress: 0.45,
                            size: side,
                            tint: .cyan,
                            reduceMotionOverride: reduceMotion
                        )
                        .environment(\.colorScheme, scheme)
                    )
                    XCTAssertEqual(ringSized.width, side, accuracy: 0.5)
                    XCTAssertEqual(ringSized.height, side, accuracy: 0.5)
                }
            }
        }
    }

    func testUIKitBridgeIntrinsicSizeAndDynamicPropertyUpdates() {
        let indicator = FlareGlassLoadingUIView(style: .contained)
        XCTAssertEqual(indicator.intrinsicContentSize, CGSize(width: 52, height: 52))
        XCTAssertFalse(indicator.isUserInteractionEnabled)

        indicator.style = .ring
        XCTAssertEqual(indicator.intrinsicContentSize, CGSize(width: 24, height: 24))

        indicator.indicatorSize = 32
        indicator.progress = 0.72
        indicator.tint = .purple
        indicator.reduceMotionOverride = true
        XCTAssertEqual(indicator.intrinsicContentSize, CGSize(width: 32, height: 32))

        indicator.frame = CGRect(origin: .zero, size: indicator.intrinsicContentSize)
        indicator.setNeedsLayout()
        indicator.layoutIfNeeded()
        XCTAssertEqual(indicator.bounds.size, CGSize(width: 32, height: 32))
    }

    func testSkeletonCardsAndSynchronizedShimmerPhaseConsistency() {
        let proposal = CGSize(width: 375, height: 1200)
        for scheme in [ColorScheme.light, .dark] {
            for reduceMotion in [false, true] {
                let timelineSize = measuredSize(
                    of: FlareGlassTimelineSkeletonList(itemCount: 3)
                        .environment(\.colorScheme, scheme)
                        .environment(\.flareGlassSkeletonReduceMotionOverride, reduceMotion),
                    in: proposal
                )
                XCTAssertGreaterThan(timelineSize.width, 200)
                XCTAssertGreaterThan(timelineSize.height, 300)

                let profileSize = measuredSize(
                    of: FlareGlassProfileSkeleton()
                        .environment(\.colorScheme, scheme)
                        .environment(\.flareGlassSkeletonReduceMotionOverride, reduceMotion),
                    in: proposal
                )
                XCTAssertGreaterThan(profileSize.width, 200)
                XCTAssertGreaterThan(profileSize.height, 200)

                let detailSize = measuredSize(
                    of: FlareGlassDetailSkeleton()
                        .environment(\.colorScheme, scheme)
                        .environment(\.flareGlassSkeletonReduceMotionOverride, reduceMotion),
                    in: proposal
                )
                XCTAssertGreaterThan(detailSize.width, 200)
                XCTAssertGreaterThan(detailSize.height, 350)
            }
        }

        // Verify sibling skeleton blocks inside one FlareGlassShimmerScope share an identical phase.
        let captured = PhaseCaptureBox()
        let syncedView = FlareGlassShimmerScope(phaseOverride: 0.42, reduceMotionOverride: false) {
            VStack(spacing: 8) {
                ShimmerPhaseProbe(id: "blockA", box: captured)
                ShimmerPhaseProbe(id: "blockB", box: captured)
                FlareGlassSkeletonCard {
                    ShimmerPhaseProbe(id: "cardBlock", box: captured)
                    FlareGlassSkeletonBlock().frame(height: 14)
                }
            }
        }
        renderOffscreen(syncedView, size: CGSize(width: 320, height: 160))

        XCTAssertEqual(captured.values["blockA"] ?? -99, 0.42, accuracy: 0.0001)
        XCTAssertEqual(captured.values["blockB"] ?? -99, 0.42, accuracy: 0.0001)
        XCTAssertEqual(captured.values["cardBlock"] ?? -99, 0.42, accuracy: 0.0001)

        // Verify reduceMotionOverride clamps live scope phase to static 0.5 across all children.
        let reducedCaptured = PhaseCaptureBox()
        let reducedScopeView = FlareGlassShimmerScope(reduceMotionOverride: true) {
            HStack {
                ShimmerPhaseProbe(id: "left", box: reducedCaptured)
                ShimmerPhaseProbe(id: "right", box: reducedCaptured)
            }
        }
        renderOffscreen(reducedScopeView, size: CGSize(width: 240, height: 60))

        XCTAssertEqual(reducedCaptured.values["left"] ?? -99, 0.5, accuracy: 0.0001)
        XCTAssertEqual(reducedCaptured.values["right"] ?? -99, 0.5, accuracy: 0.0001)
    }

    func testRenderOffscreenLoadingAndSkeletonGalleryPNG() throws {
        let gallery = FlareGlassLoadingGalleryView()
        let canvasSize = CGSize(width: 920, height: 1080)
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

        let outputURL = URL(fileURLWithPath: "/tmp/flare_ios_loading_verify.png")
        try pngData.write(to: outputURL, options: .atomic)
        XCTAssertTrue(FileManager.default.fileExists(atPath: outputURL.path))
    }

    private func renderOffscreen<V: View>(_ view: V, size: CGSize) {
        let host = UIHostingController(rootView: view)
        host.view.frame = CGRect(origin: .zero, size: size)

        var temporaryWindow: UIWindow?
        if let scene = UIApplication.shared.connectedScenes
            .compactMap({ $0 as? UIWindowScene })
            .first {
            let window = UIWindow(windowScene: scene)
            window.frame = CGRect(origin: .zero, size: size)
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
        RunLoop.main.run(until: Date().addingTimeInterval(0.05))

        if temporaryWindow == nil {
            let renderer = ImageRenderer(content: view.frame(width: size.width, height: size.height))
            _ = renderer.uiImage
        }
    }

    private func measuredSize<V: View>(
        of view: V,
        in proposed: CGSize = CGSize(width: 240, height: 120)
    ) -> CGSize {
        UIHostingController(rootView: view).sizeThatFits(in: proposed)
    }
}

@MainActor
private final class PhaseCaptureBox {
    var values: [String: CGFloat] = [:]
}

private struct ShimmerPhaseProbe: View {
    @Environment(\.flareGlassShimmerPhase) private var phase
    let id: String
    let box: PhaseCaptureBox

    var body: some View {
        let _ = { box.values[id] = phase }()
        Color.clear.frame(width: 12, height: 12)
    }
}

private struct FlareGlassLoadingGalleryView: View {
    var body: some View {
        HStack(spacing: 0) {
            galleryColumn(title: "Light Mode", scheme: .light)
            galleryColumn(title: "Dark Mode", scheme: .dark)
        }
        .frame(width: 920, height: 1080)
    }

    private func galleryColumn(title: String, scheme: ColorScheme) -> some View {
        let backdropGradient = LinearGradient(
            colors: scheme == .dark
                ? [
                    Color(red: 0.06, green: 0.08, blue: 0.14),
                    Color(red: 0.10, green: 0.11, blue: 0.20),
                    Color(red: 0.05, green: 0.07, blue: 0.12),
                ]
                : [
                    Color(red: 0.88, green: 0.94, blue: 0.99),
                    Color(red: 0.94, green: 0.91, blue: 0.99),
                    Color(red: 0.96, green: 0.93, blue: 0.95),
                ],
            startPoint: .topLeading,
            endPoint: .bottomTrailing
        )

        return ZStack {
            backdropGradient
            VStack(alignment: .leading, spacing: 18) {
                Text(verbatim: "Flare Liquid Glass Loading — \(title)")
                    .font(.headline)
                    .foregroundStyle(scheme == .dark ? Color.white : Color.black)

                // Contained + Ring + Determinate Progress + Reduced Motion showcase
                HStack(spacing: 18) {
                    VStack(spacing: 6) {
                        FlareGlassLoadingView(style: .contained, reduceMotionOverride: true)
                        Text(verbatim: "Contained")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    VStack(spacing: 6) {
                        FlareGlassLoadingView(style: .contained, progress: 0.68)
                        Text(verbatim: "68%")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    VStack(spacing: 6) {
                        FlareGlassLoadingView(style: .ring, size: 32, reduceMotionOverride: true)
                        Text(verbatim: "Ring 32")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    VStack(spacing: 6) {
                        FlareGlassLoadingView(style: .ring, progress: 0.55, size: 24)
                        Text(verbatim: "Ring 55%")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                    VStack(spacing: 6) {
                        FlareGlassLoadingView(style: .ring, progress: 0.80, size: 16, tint: .cyan)
                        Text(verbatim: "Tint 16")
                            .font(.caption2)
                            .foregroundStyle(.secondary)
                    }
                }
                .padding(.vertical, 8)
                .padding(.horizontal, 14)
                .background(
                    (scheme == .dark ? Color.white.opacity(0.06) : Color.white.opacity(0.45)),
                    in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                )

                // Glass Shimmer Skeleton showcase with deterministic mid-sweep phase
                FlareGlassShimmerScope(phaseOverride: 0.38, reduceMotionOverride: false) {
                    VStack(spacing: 14) {
                        FlareGlassProfileSkeleton()
                        FlareGlassTimelineSkeletonList(itemCount: 2)
                    }
                }

                Spacer(minLength: 0)
            }
            .padding(20)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .environment(\.colorScheme, scheme)
    }
}
