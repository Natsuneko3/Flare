import CoreGraphics
import Foundation
import Metal
import SwiftUI
#if canImport(FlareAppleCore)
import FlareAppleCore
#endif

private enum FlareSpectralPalette {
    static let cyan = Color(red: 0x38 / 255.0, green: 0xBD / 255.0, blue: 0xF8 / 255.0)
    static let violet = Color(red: 0x8B / 255.0, green: 0x5C / 255.0, blue: 0xF6 / 255.0)
    static let magenta = Color(red: 0xEC / 255.0, green: 0x48 / 255.0, blue: 0x99 / 255.0)
    static let amber = Color(red: 0xF5 / 255.0, green: 0x9E / 255.0, blue: 0x0B / 255.0)
}

nonisolated public enum FlareGlassWaveDirection: Int, Equatable, Hashable, Sendable {
    case vertical = 0
    case horizontal = 1
    case center = 2
}

nonisolated public enum FlareGlassWaveMetrics: Sendable {
    public static let distortionDuration: TimeInterval = 0.46
    public static let voiceEnergyPeriod: TimeInterval = 2.4
    public static let reducedMotionVoiceLevel: Double = 0.32

    public static func distortionProgress(
        elapsed: TimeInterval,
        duration: TimeInterval = distortionDuration
    ) -> Double {
        guard duration > 0 else { return 1 }
        let linear = min(max(elapsed / duration, 0), 1)
        let inv = 1.0 - linear
        return 1.0 - inv * inv * inv
    }

    public static func distortionBandStrength(progress: Double) -> Double {
        let clamped = min(max(progress, 0), 1)
        guard clamped > 0, clamped < 1 else { return 0 }
        return pow(max(0, sin(clamped * .pi)), 0.85)
    }

    public static func syntheticVoiceLevel(
        elapsed: TimeInterval,
        active: Bool,
        reducedMotion: Bool
    ) -> Double {
        guard active else { return 0 }
        if reducedMotion { return reducedMotionVoiceLevel }
        let phase = (elapsed / voiceEnergyPeriod) * (2.0 * .pi)
        let primary = 0.5 + 0.5 * sin(phase)
        let harmonic = 0.5 + 0.5 * sin(phase * 1.73 + 0.9)
        let shimmer = 0.5 + 0.5 * sin(phase * 2.85 + 2.1)
        let combined = 0.52 * primary + 0.31 * harmonic + 0.17 * shimmer
        return min(max(0.24 + 0.68 * combined, 0), 1)
    }

    public static func clampedLevel(_ level: Double) -> Double {
        min(max(level, 0), 1)
    }
}

@MainActor
private enum FlareGlassWaveShaders {
    static let library: ShaderLibrary? = {
        guard let device = MTLCreateSystemDefaultDevice() else { return nil }
        var bundles: [Bundle] = []
        #if canImport(FlareAppleCore)
        bundles.append(FlareAppleResource.bundle)
        #endif
        if let url = Bundle.main.url(forResource: "FlareAppleResource", withExtension: "bundle"),
           let resources = Bundle(url: url) {
            bundles.append(resources)
        }
        bundles.append(.main)
        let required = Set(["flareVoiceWaveGlow", "flareDistortionWave"])
        for bundle in bundles {
            if let library = try? device.makeDefaultLibrary(bundle: bundle),
               required.isSubset(of: library.functionNames) {
                return .bundle(bundle)
            }
        }
        return nil
    }()
}

// MARK: - Voice Wave Glow

public struct FlareVoiceWaveGlow<Content: View>: View {
    @Environment(\.self) private var environment
    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion
    @Environment(\.colorScheme) private var colorScheme

    private let active: Bool
    private let level: Double?
    private let height: CGFloat
    private let primaryColor: Color
    private let secondaryColor: Color
    private let reduceMotionOverride: Bool?
    private let phaseOverride: TimeInterval?
    private let content: Content

    public init(
        active: Bool,
        level: Double? = nil,
        height: CGFloat = 76,
        primaryColor: Color = .accentColor,
        secondaryColor: Color = Color(red: 0x8B / 255.0, green: 0x5C / 255.0, blue: 0xF6 / 255.0),
        reduceMotionOverride: Bool? = nil,
        phaseOverride: TimeInterval? = nil,
        @ViewBuilder content: () -> Content
    ) {
        self.active = active
        self.level = level
        self.height = height
        self.primaryColor = primaryColor
        self.secondaryColor = secondaryColor
        self.reduceMotionOverride = reduceMotionOverride
        self.phaseOverride = phaseOverride
        self.content = content()
    }

    private var reduceMotion: Bool {
        reduceMotionOverride ?? systemReduceMotion
    }

    private var shouldAnimate: Bool {
        active && !reduceMotion && phaseOverride == nil
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            if active {
                SwiftUI.TimelineView(.animation(paused: !shouldAnimate)) { timeline in
                    let elapsed = phaseOverride ?? timeline.date.timeIntervalSinceReferenceDate
                    let resolvedLevel: Double = if let level {
                        FlareGlassWaveMetrics.clampedLevel(level)
                    } else {
                        FlareGlassWaveMetrics.syntheticVoiceLevel(
                            elapsed: elapsed,
                            active: active,
                            reducedMotion: reduceMotion
                        )
                    }
                    glowSurface(elapsed: elapsed, level: resolvedLevel)
                }
                .frame(height: height)
                .allowsHitTesting(false)
                .accessibilityHidden(true)
                .transition(.opacity)
            }
            content
        }
        .animation(reduceMotion ? .easeInOut(duration: 0.12) : .easeInOut(duration: 0.32), value: active)
    }

    @ViewBuilder
    private func glowSurface(elapsed: TimeInterval, level: Double) -> some View {
        if !reduceMotion, let library = FlareGlassWaveShaders.library {
            GeometryReader { proxy in
                let size = proxy.size
                let primary = primaryColor.resolve(in: environment)
                let secondary = secondaryColor.resolve(in: environment)
                let wrappedTime = elapsed.truncatingRemainder(dividingBy: 3600)
                Color.clear
                    .colorEffect(
                        Shader(
                            function: library.flareVoiceWaveGlow,
                            arguments: [
                                .float4(Float(size.width), Float(size.height), Float(wrappedTime), 0),
                                .float4(primary.red, primary.green, primary.blue, primary.opacity),
                                .float4(secondary.red, secondary.green, secondary.blue, secondary.opacity),
                                .float4(Float(level), 1.0, colorScheme == .dark ? 1.0 : 0.0, 0),
                            ]
                        )
                    )
            }
        } else {
            fallbackCanvas(elapsed: elapsed, level: level)
        }
    }

    private func fallbackCanvas(elapsed: TimeInterval, level: Double) -> some View {
        let isDark = colorScheme == .dark
        let alphaScale = isDark ? 0.62 : 0.48

        return Canvas { context, size in
            guard size.width > 0, size.height > 0 else { return }
            let drift = reduceMotion ? 0 : sin(elapsed * 1.9) * size.width * 0.14
            let secondaryDrift = reduceMotion ? 0 : sin(elapsed * 1.35 + 1.4) * size.width * 0.18
            let tertiaryDrift = reduceMotion ? 0 : sin(elapsed * 2.4 + 2.7) * size.width * 0.12
            let glowRadius = max(1, size.width * (0.44 + 0.20 * level))

            context.fill(
                Path(CGRect(origin: .zero, size: size)),
                with: .linearGradient(
                    Gradient(stops: [
                        .init(color: .clear, location: 0),
                        .init(color: FlareSpectralPalette.violet.opacity(alphaScale * (0.28 + 0.34 * level)), location: 0.48),
                        .init(color: FlareSpectralPalette.magenta.opacity(alphaScale * (0.42 + 0.38 * level)), location: 0.78),
                        .init(color: FlareSpectralPalette.cyan.opacity(alphaScale * (0.62 + 0.38 * level)), location: 1),
                    ]),
                    startPoint: .zero,
                    endPoint: CGPoint(x: 0, y: size.height)
                )
            )

            let primaryCenter = CGPoint(x: size.width * 0.35 + drift, y: size.height * 0.98)
            context.fill(
                Path(ellipseIn: CGRect(
                    x: primaryCenter.x - glowRadius,
                    y: primaryCenter.y - glowRadius,
                    width: glowRadius * 2,
                    height: glowRadius * 2
                )),
                with: .radialGradient(
                    Gradient(colors: [
                        FlareSpectralPalette.cyan.opacity(alphaScale * (0.68 + 0.32 * level)),
                        primaryColor.opacity(alphaScale * 0.35),
                        .clear,
                    ]),
                    center: primaryCenter,
                    startRadius: 0,
                    endRadius: glowRadius
                )
            )

            let secondaryRadius = max(1, glowRadius * 0.88)
            let secondaryCenter = CGPoint(x: size.width * 0.65 - secondaryDrift, y: size.height * 0.96)
            context.fill(
                Path(ellipseIn: CGRect(
                    x: secondaryCenter.x - secondaryRadius,
                    y: secondaryCenter.y - secondaryRadius,
                    width: secondaryRadius * 2,
                    height: secondaryRadius * 2
                )),
                with: .radialGradient(
                    Gradient(colors: [
                        FlareSpectralPalette.magenta.opacity(alphaScale * (0.58 + 0.32 * level)),
                        secondaryColor.opacity(alphaScale * 0.30),
                        .clear,
                    ]),
                    center: secondaryCenter,
                    startRadius: 0,
                    endRadius: secondaryRadius
                )
            )

            let tertiaryRadius = max(1, glowRadius * 0.68)
            let tertiaryCenter = CGPoint(x: size.width * 0.5 + tertiaryDrift, y: size.height * 1.02)
            context.fill(
                Path(ellipseIn: CGRect(
                    x: tertiaryCenter.x - tertiaryRadius,
                    y: tertiaryCenter.y - tertiaryRadius,
                    width: tertiaryRadius * 2,
                    height: tertiaryRadius * 2
                )),
                with: .radialGradient(
                    Gradient(colors: [
                        FlareSpectralPalette.amber.opacity(alphaScale * (0.34 + 0.28 * level)),
                        .clear,
                    ]),
                    center: tertiaryCenter,
                    startRadius: 0,
                    endRadius: tertiaryRadius
                )
            )
        }
    }
}

// MARK: - Distortion Wave Transition Overlay

public struct FlareDistortionWaveOverlay<Trigger: Equatable, Content: View>: View {
    @Environment(\.self) private var environment
    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion
    @Environment(\.colorScheme) private var colorScheme

    private let trigger: Trigger
    private let direction: FlareGlassWaveDirection
    private let duration: TimeInterval
    private let primaryColor: Color
    private let secondaryColor: Color
    private let playOnAppear: Bool
    private let reduceMotionOverride: Bool?
    private let progressOverride: Double?
    private let content: Content

    @State private var waveStartDate: Date?
    @State private var isAnimating = false
    @State private var hasAppeared = false
    @State private var boundsSize: CGSize = .zero

    public init(
        trigger: Trigger,
        direction: FlareGlassWaveDirection = .center,
        duration: TimeInterval = FlareGlassWaveMetrics.distortionDuration,
        primaryColor: Color = .accentColor,
        secondaryColor: Color = Color(red: 0x8B / 255.0, green: 0x5C / 255.0, blue: 0xF6 / 255.0),
        playOnAppear: Bool = false,
        reduceMotionOverride: Bool? = nil,
        progressOverride: Double? = nil,
        @ViewBuilder content: () -> Content
    ) {
        self.trigger = trigger
        self.direction = direction
        self.duration = duration
        self.primaryColor = primaryColor
        self.secondaryColor = secondaryColor
        self.playOnAppear = playOnAppear
        self.reduceMotionOverride = reduceMotionOverride
        self.progressOverride = progressOverride
        self.content = content()
    }

    private var reduceMotion: Bool {
        reduceMotionOverride ?? systemReduceMotion
    }

    @ViewBuilder
    public var body: some View {
        if direction == .vertical, progressOverride == nil {
            FlareLibrariesDistortionWaveView(
                trigger: trigger,
                style: .verticalDown,
                appearance: .dark,
                playOnAppear: playOnAppear,
                reduceMotionOverride: reduceMotionOverride
            ) {
                content
            }
        } else {
            legacyBody
        }
    }

    private var legacyBody: some View {
        SwiftUI.TimelineView(.animation(paused: !isAnimating || reduceMotion || progressOverride != nil)) { timeline in
            let progress = resolvedProgress(at: timeline.date)
            let strength = FlareGlassWaveMetrics.distortionBandStrength(progress: progress)
            let active = !reduceMotion && strength > 0.001

            applyWaveEffect(
                active: active,
                progress: progress,
                strength: strength
            )
            .onChange(of: timeline.date) { _, now in
                if isAnimating, resolvedProgress(at: now) >= 1.0 {
                    isAnimating = false
                    waveStartDate = nil
                }
            }
        }
        .onGeometryChange(for: CGSize.self) { $0.size } action: { boundsSize = $0 }
        .onAppear {
            guard !hasAppeared else { return }
            hasAppeared = true
            guard playOnAppear, progressOverride == nil, !reduceMotion, duration > 0 else { return }
            waveStartDate = Date()
            isAnimating = true
        }
        .onChange(of: trigger) { _, _ in
            guard progressOverride == nil, !reduceMotion, duration > 0 else { return }
            waveStartDate = Date()
            isAnimating = true
        }
    }

    private func resolvedProgress(at date: Date) -> Double {
        if let progressOverride {
            return min(max(progressOverride, 0), 1)
        }
        guard isAnimating, let waveStartDate else { return 1.0 }
        return FlareGlassWaveMetrics.distortionProgress(
            elapsed: date.timeIntervalSince(waveStartDate),
            duration: duration
        )
    }

    @ViewBuilder
    private func applyWaveEffect(active: Bool, progress: Double, strength: Double) -> some View {
        if !active {
            content
        } else if let library = FlareGlassWaveShaders.library, boundsSize.width > 0, boundsSize.height > 0 {
            let primary = primaryColor.resolve(in: environment)
            let secondary = secondaryColor.resolve(in: environment)
            content
                .layerEffect(
                    Shader(
                        function: library.flareDistortionWave,
                        arguments: [
                            .float4(Float(boundsSize.width), Float(boundsSize.height), Float(progress), Float(strength)),
                            .float4(primary.red, primary.green, primary.blue, primary.opacity),
                            .float4(secondary.red, secondary.green, secondary.blue, secondary.opacity),
                            .float4(Float(direction.rawValue), colorScheme == .dark ? 1.0 : 0.0, 0, 0),
                        ]
                    ),
                    maxSampleOffset: CGSize(width: 34, height: 34)
                )
        } else {
            content.overlay {
                fallbackWaveOverlay(progress: progress, strength: strength)
                    .allowsHitTesting(false)
                    .accessibilityHidden(true)
            }
        }
    }

    private func fallbackWaveOverlay(progress: Double, strength: Double) -> some View {
        let alpha = (colorScheme == .dark ? 0.42 : 0.34) * strength

        return Canvas { context, size in
            guard size.width > 0, size.height > 0 else { return }
            switch direction {
            case .center:
                let maxRadius = hypot(size.width, size.height) * 0.68
                let radius = max(1, progress * maxRadius)
                let inner = max(0, radius - maxRadius * 0.24) / radius
                let mid1 = min(max(inner + (1 - inner) * 0.30, 0.05), 0.92)
                let mid2 = min(max(inner + (1 - inner) * 0.62, 0.08), 0.95)
                let mid3 = min(max(inner + (1 - inner) * 0.85, 0.12), 0.98)
                let center = CGPoint(x: size.width / 2, y: size.height / 2)
                context.fill(
                    Path(ellipseIn: CGRect(x: center.x - radius, y: center.y - radius, width: radius * 2, height: radius * 2)),
                    with: .radialGradient(
                        Gradient(stops: [
                            .init(color: .clear, location: 0),
                            .init(color: .clear, location: min(max(inner, 0), 0.88)),
                            .init(color: FlareSpectralPalette.magenta.opacity(alpha * 0.72), location: mid1),
                            .init(color: FlareSpectralPalette.violet.opacity(alpha * 0.95), location: mid2),
                            .init(color: FlareSpectralPalette.cyan.opacity(alpha), location: mid3),
                            .init(color: .clear, location: 1),
                        ]),
                        center: center,
                        startRadius: 0,
                        endRadius: radius
                    )
                )
            case .horizontal:
                let band = size.width * 0.32
                let frontX = -band + progress * (size.width + band * 2)
                context.fill(
                    Path(CGRect(origin: .zero, size: size)),
                    with: .linearGradient(
                        Gradient(colors: [
                            .clear,
                            FlareSpectralPalette.amber.opacity(alpha * 0.55),
                            FlareSpectralPalette.magenta.opacity(alpha * 0.82),
                            FlareSpectralPalette.violet.opacity(alpha * 0.95),
                            FlareSpectralPalette.cyan.opacity(alpha),
                            primaryColor.opacity(alpha * 0.55),
                            .clear,
                        ]),
                        startPoint: CGPoint(x: frontX - band, y: 0),
                        endPoint: CGPoint(x: frontX + band, y: 0)
                    )
                )
            case .vertical:
                let band = size.height * 0.32
                let frontY = -band + progress * (size.height + band * 2)
                context.fill(
                    Path(CGRect(origin: .zero, size: size)),
                    with: .linearGradient(
                        Gradient(colors: [
                            .clear,
                            FlareSpectralPalette.amber.opacity(alpha * 0.55),
                            FlareSpectralPalette.magenta.opacity(alpha * 0.82),
                            FlareSpectralPalette.violet.opacity(alpha * 0.95),
                            FlareSpectralPalette.cyan.opacity(alpha),
                            secondaryColor.opacity(alpha * 0.55),
                            .clear,
                        ]),
                        startPoint: CGPoint(x: 0, y: frontY - band),
                        endPoint: CGPoint(x: 0, y: frontY + band)
                    )
                )
            }
        }
    }
}

public extension View {
    func flareVoiceWaveGlow(
        active: Bool,
        level: Double? = nil,
        height: CGFloat = 76,
        primaryColor: Color = .accentColor,
        secondaryColor: Color = Color(red: 0x8B / 255.0, green: 0x5C / 255.0, blue: 0xF6 / 255.0),
        reduceMotionOverride: Bool? = nil,
        phaseOverride: TimeInterval? = nil
    ) -> some View {
        FlareVoiceWaveGlow(
            active: active,
            level: level,
            height: height,
            primaryColor: primaryColor,
            secondaryColor: secondaryColor,
            reduceMotionOverride: reduceMotionOverride,
            phaseOverride: phaseOverride
        ) {
            self
        }
    }

    func flareDistortionWave<Trigger: Equatable>(
        trigger: Trigger,
        direction: FlareGlassWaveDirection = .center,
        duration: TimeInterval = FlareGlassWaveMetrics.distortionDuration,
        primaryColor: Color = .accentColor,
        secondaryColor: Color = Color(red: 0x8B / 255.0, green: 0x5C / 255.0, blue: 0xF6 / 255.0),
        playOnAppear: Bool = false,
        reduceMotionOverride: Bool? = nil,
        progressOverride: Double? = nil
    ) -> some View {
        FlareDistortionWaveOverlay(
            trigger: trigger,
            direction: direction,
            duration: duration,
            primaryColor: primaryColor,
            secondaryColor: secondaryColor,
            playOnAppear: playOnAppear,
            reduceMotionOverride: reduceMotionOverride,
            progressOverride: progressOverride
        ) {
            self
        }
    }
}
