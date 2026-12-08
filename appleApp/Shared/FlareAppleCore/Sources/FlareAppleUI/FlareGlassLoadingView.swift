import CoreGraphics
import Foundation
import SwiftUI
#if os(iOS)
import UIKit
#endif

nonisolated public enum FlareGlassLoadingStyle: Equatable, Hashable, Sendable {
    case contained
    case ring
}

nonisolated public enum FlareGlassLoadingMetrics: Sendable {
    public static let rotationPeriod: TimeInterval = 1.15
    public static let sweepPeriod: TimeInterval = 1.60
    public static let minTrim: Double = 0.15
    public static let maxTrim: Double = 0.68
    public static let reducedMotionTrim: Double = 0.40
    public static let shimmerPeriod: TimeInterval = 1.55
    public static let shimmerMinPhase: CGFloat = -0.6
    public static let shimmerMaxPhase: CGFloat = 1.6
    public static let defaultContainedSize: CGFloat = 52
    public static let defaultRingSize: CGFloat = 24

    public static func normalizedCycle(_ elapsed: TimeInterval, period: TimeInterval) -> Double {
        guard period > 0 else { return 0 }
        let remainder = elapsed.truncatingRemainder(dividingBy: period)
        let positive = remainder < 0 ? remainder + period : remainder
        return positive / period
    }

    public static func rotationDegrees(at elapsed: TimeInterval) -> Double {
        normalizedCycle(elapsed, period: rotationPeriod) * 360.0
    }

    public static func sweepTrim(at elapsed: TimeInterval) -> Double {
        let sweepCycle = normalizedCycle(elapsed, period: sweepPeriod * 2.0) * 2.0
        let triangle = sweepCycle <= 1.0 ? sweepCycle : (2.0 - sweepCycle)
        let eased = 0.5 - 0.5 * cos(triangle * .pi)
        return minTrim + (maxTrim - minTrim) * eased
    }

    public static func determinateTrim(for progress: Double) -> Double {
        let clamped = min(max(progress, 0), 1)
        return clamped > 0 ? max(0.05, clamped * 0.88) : 0
    }

    public static func shimmerPhase(at elapsed: TimeInterval) -> CGFloat {
        let normalized = normalizedCycle(elapsed, period: shimmerPeriod)
        return shimmerMinPhase + CGFloat(normalized) * (shimmerMaxPhase - shimmerMinPhase)
    }
}

public struct FlareGlassLoadingView: View {
    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion
    @Environment(\.colorScheme) private var colorScheme

    private let style: FlareGlassLoadingStyle
    private let progress: Double?
    private let size: CGFloat
    private let tint: Color?
    private let reduceMotionOverride: Bool?

    private static let prismColors: [Color] = [
        Color(red: 0x38 / 255.0, green: 0xBD / 255.0, blue: 0xF8 / 255.0),
        Color(red: 0xA8 / 255.0, green: 0x55 / 255.0, blue: 0xF7 / 255.0),
        Color(red: 0xFB / 255.0, green: 0x71 / 255.0, blue: 0x85 / 255.0),
        Color(red: 0x38 / 255.0, green: 0xBD / 255.0, blue: 0xF8 / 255.0),
    ]

    public init(
        style: FlareGlassLoadingStyle = .contained,
        progress: Double? = nil,
        size: CGFloat? = nil,
        tint: Color? = nil,
        reduceMotionOverride: Bool? = nil
    ) {
        self.style = style
        self.progress = progress
        self.size = size ?? (style == .contained ? FlareGlassLoadingMetrics.defaultContainedSize : FlareGlassLoadingMetrics.defaultRingSize)
        self.tint = tint
        self.reduceMotionOverride = reduceMotionOverride
    }

    private var reduceMotion: Bool {
        reduceMotionOverride ?? systemReduceMotion
    }

    private var accessibilityProgressValue: Text {
        if let progress {
            let percent = Int((min(max(progress, 0), 1) * 100).rounded())
            return Text("\(percent)%")
        }
        return Text("")
    }

    public var body: some View {
        switch style {
        case .contained:
            let ringPadding = max(8, size * (11.0 / 52.0))
            FlareGlassSurface(
                material: .clear,
                tint: 0,
                pull: false,
                tempo: .default,
                pressed: false
            ) { _ in
                ringContent(strokeWidth: size >= 44 ? 3 : 2.5)
                    .padding(ringPadding)
                    .frame(width: size, height: size)
            }
            .frame(width: size, height: size)
            .allowsHitTesting(false)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(Text("Loading"))
            .accessibilityValue(accessibilityProgressValue)

        case .ring:
            ringContent(strokeWidth: size >= 36 ? 3 : (size <= 16 ? 2 : 2.5))
                .frame(width: size, height: size)
                .allowsHitTesting(false)
                .accessibilityElement(children: .ignore)
                .accessibilityLabel(Text("Loading"))
                .accessibilityValue(accessibilityProgressValue)
        }
    }

    @ViewBuilder
    private func ringContent(strokeWidth: CGFloat) -> some View {
        let trackColor: Color = colorScheme == .dark
            ? Color.white.opacity(0.12)
            : Color.black.opacity(0.12)

        let gradient = AngularGradient(
            gradient: Gradient(colors: arcColors),
            center: .center
        )

        if let progress {
            let clamped = min(max(progress, 0), 1)
            let trimEnd = FlareGlassLoadingMetrics.determinateTrim(for: clamped)
            ZStack {
                Circle()
                    .stroke(trackColor, lineWidth: strokeWidth)
                if clamped > 0 {
                    Circle()
                        .trim(from: 0, to: trimEnd)
                        .stroke(
                            gradient,
                            style: StrokeStyle(lineWidth: strokeWidth, lineCap: .round)
                        )
                        .rotationEffect(.degrees(-90 + clamped * 90))
                }
            }
        } else if reduceMotion {
            ZStack {
                Circle()
                    .stroke(trackColor, lineWidth: strokeWidth)
                Circle()
                    .trim(from: 0, to: FlareGlassLoadingMetrics.reducedMotionTrim)
                    .stroke(
                        gradient,
                        style: StrokeStyle(lineWidth: strokeWidth, lineCap: .round)
                    )
                    .rotationEffect(.degrees(-90))
            }
        } else {
            SwiftUI.TimelineView(.animation(paused: false)) { timeline in
                let elapsed = timeline.date.timeIntervalSinceReferenceDate
                let rotationDegrees = FlareGlassLoadingMetrics.rotationDegrees(at: elapsed)
                let trimEnd = FlareGlassLoadingMetrics.sweepTrim(at: elapsed)

                ZStack {
                    Circle()
                        .stroke(trackColor, lineWidth: strokeWidth)
                    Circle()
                        .trim(from: 0, to: trimEnd)
                        .stroke(
                            gradient,
                            style: StrokeStyle(lineWidth: strokeWidth, lineCap: .round)
                        )
                        .rotationEffect(.degrees(rotationDegrees - 90))
                }
            }
        }
    }

    private var arcColors: [Color] {
        if let tint {
            return [
                tint.opacity(0.25),
                tint,
                tint,
                tint.opacity(0.25),
            ]
        }
        return Self.prismColors
    }
}

#if os(iOS)
@MainActor
public final class FlareGlassLoadingUIView: UIView {
    private var hostingController: UIHostingController<FlareGlassLoadingView>

    public var style: FlareGlassLoadingStyle {
        didSet { updateRootView() }
    }

    public var progress: Double? {
        didSet { updateRootView() }
    }

    public var indicatorSize: CGFloat? {
        didSet { updateRootView() }
    }

    public var tint: Color? {
        didSet { updateRootView() }
    }

    public var reduceMotionOverride: Bool? {
        didSet { updateRootView() }
    }

    public init(
        style: FlareGlassLoadingStyle = .contained,
        progress: Double? = nil,
        size: CGFloat? = nil,
        tint: Color? = nil,
        reduceMotionOverride: Bool? = nil
    ) {
        self.style = style
        self.progress = progress
        self.indicatorSize = size
        self.tint = tint
        self.reduceMotionOverride = reduceMotionOverride
        let rootView = FlareGlassLoadingView(
            style: style,
            progress: progress,
            size: size,
            tint: tint,
            reduceMotionOverride: reduceMotionOverride
        )
        self.hostingController = UIHostingController(rootView: rootView)
        super.init(frame: .zero)
        backgroundColor = .clear
        isUserInteractionEnabled = false
        hostingController.view.backgroundColor = .clear
        hostingController.view.isUserInteractionEnabled = false
        hostingController.view.translatesAutoresizingMaskIntoConstraints = false
        addSubview(hostingController.view)
        NSLayoutConstraint.activate([
            hostingController.view.leadingAnchor.constraint(equalTo: leadingAnchor),
            hostingController.view.trailingAnchor.constraint(equalTo: trailingAnchor),
            hostingController.view.topAnchor.constraint(equalTo: topAnchor),
            hostingController.view.bottomAnchor.constraint(equalTo: bottomAnchor),
        ])
    }

    @available(*, unavailable)
    public required init?(coder: NSCoder) {
        fatalError("init(coder:) has not been implemented")
    }

    public override var intrinsicContentSize: CGSize {
        let side = indicatorSize ?? (style == .contained ? FlareGlassLoadingMetrics.defaultContainedSize : FlareGlassLoadingMetrics.defaultRingSize)
        return CGSize(width: side, height: side)
    }

    private func updateRootView() {
        hostingController.rootView = FlareGlassLoadingView(
            style: style,
            progress: progress,
            size: indicatorSize,
            tint: tint,
            reduceMotionOverride: reduceMotionOverride
        )
        invalidateIntrinsicContentSize()
    }
}
#endif

// MARK: - Liquid Glass Shimmer Skeleton

public extension EnvironmentValues {
    @Entry var flareGlassShimmerPhase: CGFloat = 0.5
    @Entry var flareGlassShimmerPhaseOverride: CGFloat? = nil
    @Entry var flareGlassSkeletonReduceMotionOverride: Bool? = nil
}

public struct FlareGlassShimmerScope<Content: View>: View {
    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion
    @Environment(\.flareGlassShimmerPhaseOverride) private var envPhaseOverride
    @Environment(\.flareGlassSkeletonReduceMotionOverride) private var envReduceMotionOverride
    private let phaseOverride: CGFloat?
    private let reduceMotionOverride: Bool?
    private let content: Content

    public init(
        phaseOverride: CGFloat? = nil,
        reduceMotionOverride: Bool? = nil,
        @ViewBuilder content: () -> Content
    ) {
        self.phaseOverride = phaseOverride
        self.reduceMotionOverride = reduceMotionOverride
        self.content = content()
    }

    private var effectivePhaseOverride: CGFloat? {
        phaseOverride ?? envPhaseOverride
    }

    private var effectiveReduceMotion: Bool {
        reduceMotionOverride ?? envReduceMotionOverride ?? systemReduceMotion
    }

    public var body: some View {
        Group {
            if let resolvedPhase = effectivePhaseOverride {
                content
                    .environment(\.flareGlassShimmerPhase, resolvedPhase)
            } else if effectiveReduceMotion {
                content
                    .environment(\.flareGlassShimmerPhase, 0.5)
            } else {
                SwiftUI.TimelineView(.animation(paused: false)) { timeline in
                    let elapsed = timeline.date.timeIntervalSinceReferenceDate
                    let phase = FlareGlassLoadingMetrics.shimmerPhase(at: elapsed)
                    content.environment(\.flareGlassShimmerPhase, phase)
                }
            }
        }
        .environment(\.flareGlassShimmerPhaseOverride, effectivePhaseOverride)
        .environment(\.flareGlassSkeletonReduceMotionOverride, reduceMotionOverride ?? envReduceMotionOverride)
    }
}

public struct FlareGlassSkeletonBlock: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion
    @Environment(\.flareGlassSkeletonReduceMotionOverride) private var reduceMotionOverride
    @Environment(\.flareGlassShimmerPhase) private var phase

    private let cornerRadius: CGFloat
    private let isCircle: Bool

    public init(cornerRadius: CGFloat = 6, isCircle: Bool = false) {
        self.cornerRadius = cornerRadius
        self.isCircle = isCircle
    }

    private var reduceMotion: Bool {
        reduceMotionOverride ?? systemReduceMotion
    }

    public var body: some View {
        let baseColor: Color = colorScheme == .dark
            ? Color.white.opacity(0.10)
            : Color(red: 0x78 / 255.0, green: 0x82 / 255.0, blue: 0x96 / 255.0).opacity(0.16)

        let shimmerColors: [Color] = colorScheme == .dark
            ? [
                .clear,
                Color.white.opacity(0.22),
                Color(red: 0x7D / 255.0, green: 0xD3 / 255.0, blue: 0xFC / 255.0).opacity(0.18),
                .clear,
            ]
            : [
                .clear,
                Color.white.opacity(0.55),
                Color(red: 0xBA / 255.0, green: 0xE6 / 255.0, blue: 0xFD / 255.0).opacity(0.35),
                .clear,
            ]

        GeometryReader { proxy in
            ZStack {
                baseColor
                if !reduceMotion && proxy.size.width > 0 && proxy.size.height > 0 {
                    let bandWidth = max(proxy.size.width * 0.75, 120)
                    let travel = proxy.size.width + proxy.size.height + bandWidth
                    let offsetX = phase * travel - bandWidth
                    LinearGradient(
                        colors: shimmerColors,
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                    .frame(width: bandWidth)
                    .offset(x: offsetX - proxy.size.width * 0.5)
                }
            }
        }
        .clipShape(shape)
    }

    private var shape: AnyShape {
        if isCircle {
            return AnyShape(Circle())
        }
        return AnyShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
    }
}

public struct FlareGlassSkeletonCard<Content: View>: View {
    @Environment(\.colorScheme) private var colorScheme
    private let padding: EdgeInsets
    private let content: Content

    public init(
        padding: EdgeInsets = EdgeInsets(top: 16, leading: 16, bottom: 16, trailing: 16),
        @ViewBuilder content: () -> Content
    ) {
        self.padding = padding
        self.content = content()
    }

    public var body: some View {
        let fill: Color = colorScheme == .dark
            ? Color.white.opacity(0.08)
            : Color.white.opacity(0.54)
        let border: Color = colorScheme == .dark
            ? Color.white.opacity(0.14)
            : Color.white.opacity(0.65)
        let shape = RoundedRectangle(cornerRadius: 16, style: .continuous)

        VStack(alignment: .leading, spacing: 0) {
            content
        }
        .padding(padding)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(fill, in: shape)
        .overlay(shape.strokeBorder(border, lineWidth: 1))
    }
}

public struct FlareGlassTimelineSkeletonList: View {
    private let itemCount: Int
    private let topPadding: CGFloat

    public init(itemCount: Int = 5, topPadding: CGFloat = 12) {
        self.itemCount = itemCount
        self.topPadding = topPadding
    }

    public var body: some View {
        FlareGlassShimmerScope {
            VStack(spacing: 12) {
                ForEach(0..<itemCount, id: \.self) { index in
                    timelineRow(showMedia: index % 2 == 1)
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, topPadding)
            .padding(.bottom, 12)
        }
        .accessibilityHidden(true)
    }

    private func timelineRow(showMedia: Bool) -> some View {
        FlareGlassSkeletonCard {
            HStack(spacing: 12) {
                FlareGlassSkeletonBlock(isCircle: true)
                    .frame(width: 42, height: 42)
                VStack(alignment: .leading, spacing: 6) {
                    FlareGlassSkeletonBlock()
                        .frame(maxWidth: 140)
                        .frame(height: 14)
                    FlareGlassSkeletonBlock()
                        .frame(maxWidth: 96)
                        .frame(height: 11)
                }
                Spacer()
                FlareGlassSkeletonBlock()
                    .frame(width: 34, height: 11)
            }

            Spacer().frame(height: 12)

            VStack(alignment: .leading, spacing: 8) {
                FlareGlassSkeletonBlock()
                    .frame(height: 13)
                FlareGlassSkeletonBlock()
                    .frame(maxWidth: 280)
                    .frame(height: 13)
                FlareGlassSkeletonBlock()
                    .frame(maxWidth: 190)
                    .frame(height: 13)
            }

            if showMedia {
                Spacer().frame(height: 12)
                FlareGlassSkeletonBlock(cornerRadius: 12)
                    .frame(height: 168)
            }

            Spacer().frame(height: 14)

            HStack {
                ForEach(0..<4, id: \.self) { idx in
                    FlareGlassSkeletonBlock(cornerRadius: 999)
                        .frame(width: 44, height: 14)
                    if idx < 3 {
                        Spacer()
                    }
                }
            }
        }
    }
}

public struct FlareGlassProfileSkeleton: View {
    public init() {}

    public var body: some View {
        FlareGlassShimmerScope {
            FlareGlassSkeletonCard(padding: EdgeInsets()) {
                FlareGlassSkeletonBlock(cornerRadius: 0)
                    .frame(height: 136)

                VStack(alignment: .leading, spacing: 12) {
                    HStack {
                        FlareGlassSkeletonBlock(isCircle: true)
                            .frame(width: 72, height: 72)
                        Spacer()
                        FlareGlassSkeletonBlock(cornerRadius: 999)
                            .frame(width: 104, height: 34)
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        FlareGlassSkeletonBlock()
                            .frame(maxWidth: 170)
                            .frame(height: 18)
                        FlareGlassSkeletonBlock()
                            .frame(maxWidth: 120)
                            .frame(height: 13)
                    }

                    VStack(alignment: .leading, spacing: 7) {
                        FlareGlassSkeletonBlock()
                            .frame(height: 13)
                        FlareGlassSkeletonBlock()
                            .frame(maxWidth: 240)
                            .frame(height: 13)
                    }

                    HStack(spacing: 20) {
                        ForEach(0..<3, id: \.self) { _ in
                            FlareGlassSkeletonBlock(cornerRadius: 999)
                                .frame(width: 68, height: 14)
                        }
                    }
                }
                .padding(16)
            }
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        .accessibilityHidden(true)
    }
}

public struct FlareGlassDetailSkeleton: View {
    public init() {}

    public var body: some View {
        FlareGlassShimmerScope {
            VStack(spacing: 12) {
                FlareGlassSkeletonCard {
                    HStack(spacing: 12) {
                        FlareGlassSkeletonBlock(isCircle: true)
                            .frame(width: 48, height: 48)
                        VStack(alignment: .leading, spacing: 6) {
                            FlareGlassSkeletonBlock()
                                .frame(maxWidth: 160)
                                .frame(height: 15)
                            FlareGlassSkeletonBlock()
                                .frame(maxWidth: 112)
                                .frame(height: 12)
                        }
                        Spacer()
                    }

                    Spacer().frame(height: 16)

                    VStack(alignment: .leading, spacing: 9) {
                        FlareGlassSkeletonBlock()
                            .frame(height: 15)
                        FlareGlassSkeletonBlock()
                            .frame(maxWidth: 300)
                            .frame(height: 15)
                        FlareGlassSkeletonBlock()
                            .frame(maxWidth: 220)
                            .frame(height: 15)
                    }

                    Spacer().frame(height: 14)

                    FlareGlassSkeletonBlock(cornerRadius: 12)
                        .frame(height: 210)

                    Spacer().frame(height: 14)

                    FlareGlassSkeletonBlock()
                        .frame(maxWidth: 140)
                        .frame(height: 12)

                    Spacer().frame(height: 14)

                    HStack {
                        ForEach(0..<4, id: \.self) { idx in
                            FlareGlassSkeletonBlock(cornerRadius: 999)
                                .frame(width: 52, height: 16)
                            if idx < 3 {
                                Spacer()
                            }
                        }
                    }
                }

                ForEach(0..<2, id: \.self) { _ in
                    FlareGlassSkeletonCard {
                        HStack(spacing: 12) {
                            FlareGlassSkeletonBlock(isCircle: true)
                                .frame(width: 38, height: 38)
                            VStack(alignment: .leading, spacing: 6) {
                                FlareGlassSkeletonBlock()
                                    .frame(maxWidth: 128)
                                    .frame(height: 13)
                                FlareGlassSkeletonBlock()
                                    .frame(height: 12)
                                FlareGlassSkeletonBlock()
                                    .frame(maxWidth: 210)
                                    .frame(height: 12)
                            }
                            Spacer()
                        }
                    }
                }
            }
            .padding(16)
        }
        .accessibilityHidden(true)
    }
}
