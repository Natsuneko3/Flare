import SwiftUI
import SwiftUIBackports
#if os(iOS)
import UIKit
#endif

public enum FlareGlassButtonVariant: Equatable, Hashable, Sendable {
    case prominent
    case regular
    case destructive
}

public enum FlareGlassButtonRenderMode: Equatable, Hashable, Sendable {
    case reducedTransparency
    case nativeLiquidGlass
    case fallbackLiquidGlass
}

public enum FlareGlassButtonPolicy {
    public nonisolated static var defaultSupportsNativeLiquidGlass: Bool {
        if #available(iOS 26.0, macOS 26.0, *) {
            return true
        }
        return false
    }

    public nonisolated static func resolveRenderMode(
        reduceTransparency: Bool,
        supportsNativeLiquidGlass: Bool = defaultSupportsNativeLiquidGlass
    ) -> FlareGlassButtonRenderMode {
        if reduceTransparency {
            return .reducedTransparency
        }
        return supportsNativeLiquidGlass ? .nativeLiquidGlass : .fallbackLiquidGlass
    }
}

public struct FlareLiquidGlassFallbackButtonStyle: ButtonStyle {
    public let variant: FlareGlassButtonVariant

    @Environment(\.isEnabled) private var isEnabled
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.controlSize) private var controlSize
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    public init(variant: FlareGlassButtonVariant = .regular) {
        self.variant = variant
    }

    public func makeBody(configuration: Configuration) -> some View {
        let isPressed = configuration.isPressed && isEnabled

        configuration.label
            .fontWeight(variant == .regular ? .medium : .semibold)
            .foregroundStyle(foregroundStyle)
            .padding(contentInsets)
            .background {
                glassBackground(isPressed: isPressed)
            }
            .overlay {
                Capsule(style: .continuous)
                    .strokeBorder(
                        LinearGradient(
                            colors: specularBorderColors(isPressed: isPressed),
                            startPoint: .top,
                            endPoint: .bottom
                        ),
                        lineWidth: 0.6
                    )
                    .allowsHitTesting(false)
            }
            .shadow(
                color: ambientShadowColor,
                radius: isPressed ? 2 : 6,
                x: 0,
                y: isPressed ? 1 : 3
            )
            .contentShape(Capsule(style: .continuous))
            .scaleEffect(isPressed && !reduceMotion ? 0.96 : 1.0)
            .opacity(isEnabled ? 1.0 : 0.48)
            .saturation(isEnabled ? 1.0 : 0.55)
            .animation(
                reduceMotion
                    ? .easeOut(duration: 0.12)
                    : .spring(response: 0.24, dampingFraction: 0.72),
                value: isPressed
            )
    }

    @ViewBuilder
    private func glassBackground(isPressed: Bool) -> some View {
        ZStack {
            Capsule(style: .continuous)
                .fill(.ultraThinMaterial)

            switch variant {
            case .prominent:
                Capsule(style: .continuous)
                    .fill(.tint.opacity(colorScheme == .dark ? 0.74 : 0.82))
                Capsule(style: .continuous)
                    .fill(
                        LinearGradient(
                            colors: [
                                Color.white.opacity(colorScheme == .dark ? 0.22 : 0.28),
                                Color.clear,
                                Color.black.opacity(colorScheme == .dark ? 0.14 : 0.08),
                            ],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )
            case .regular:
                Capsule(style: .continuous)
                    .fill(
                        LinearGradient(
                            colors: [
                                Color.white.opacity(colorScheme == .dark ? 0.16 : 0.44),
                                Color.white.opacity(colorScheme == .dark ? 0.05 : 0.14),
                            ],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )
            case .destructive:
                Capsule(style: .continuous)
                    .fill(
                        LinearGradient(
                            colors: [
                                Color.red.opacity(colorScheme == .dark ? 0.78 : 0.84),
                                Color.red.opacity(colorScheme == .dark ? 0.62 : 0.70),
                            ],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )
                Capsule(style: .continuous)
                    .fill(
                        LinearGradient(
                            colors: [
                                Color.white.opacity(0.20),
                                Color.clear,
                                Color.black.opacity(0.10),
                            ],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )
            }

            if isPressed {
                Capsule(style: .continuous)
                    .fill(Color.white.opacity(colorScheme == .dark ? 0.16 : 0.22))
            }
        }
    }

    private var foregroundStyle: AnyShapeStyle {
        switch variant {
        case .prominent, .destructive:
            AnyShapeStyle(Color.white)
        case .regular:
            AnyShapeStyle(Color.primary)
        }
    }

    private func specularBorderColors(isPressed: Bool) -> [Color] {
        let boost: Double = isPressed ? 0.16 : 0
        switch (variant, colorScheme) {
        case (.regular, .dark):
            return [
                Color.white.opacity(min(1, 0.42 + boost)),
                Color.white.opacity(min(1, 0.14 + boost * 0.5)),
                Color.white.opacity(0.06),
            ]
        case (.regular, _):
            return [
                Color.white.opacity(min(1, 0.76 + boost)),
                Color.white.opacity(min(1, 0.30 + boost * 0.5)),
                Color.black.opacity(0.08),
            ]
        case (.prominent, _), (.destructive, _):
            return [
                Color.white.opacity(min(1, 0.58 + boost)),
                Color.white.opacity(min(1, 0.20 + boost * 0.5)),
                Color.white.opacity(0.08),
            ]
        }
    }

    private var ambientShadowColor: Color {
        switch (variant, colorScheme) {
        case (.destructive, .dark):
            Color.red.opacity(0.24)
        case (.destructive, _):
            Color.red.opacity(0.18)
        case (_, .dark):
            Color.black.opacity(0.32)
        default:
            Color.black.opacity(0.12)
        }
    }

    private var contentInsets: EdgeInsets {
        switch controlSize {
        case .mini:
            EdgeInsets(top: 4, leading: 10, bottom: 4, trailing: 10)
        case .small:
            EdgeInsets(top: 6, leading: 12, bottom: 6, trailing: 12)
        case .regular:
            EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16)
        case .large:
            EdgeInsets(top: 12, leading: 20, bottom: 12, trailing: 20)
        default:
            EdgeInsets(top: 14, leading: 24, bottom: 14, trailing: 24)
        }
    }
}

public struct FlareGlassButtonModifier: ViewModifier {
    public let variant: FlareGlassButtonVariant
    private let reduceTransparencyOverride: Bool?
    private let supportsNativeLiquidGlassOverride: Bool?

    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    public init(
        variant: FlareGlassButtonVariant,
        reduceTransparencyOverride: Bool? = nil,
        supportsNativeLiquidGlassOverride: Bool? = nil
    ) {
        self.variant = variant
        self.reduceTransparencyOverride = reduceTransparencyOverride
        self.supportsNativeLiquidGlassOverride = supportsNativeLiquidGlassOverride
    }

    public func body(content: Content) -> some View {
        let mode = FlareGlassButtonPolicy.resolveRenderMode(
            reduceTransparency: reduceTransparencyOverride ?? reduceTransparency,
            supportsNativeLiquidGlass: supportsNativeLiquidGlassOverride ?? FlareGlassButtonPolicy.defaultSupportsNativeLiquidGlass
        )

        switch mode {
        case .reducedTransparency:
            reducedTransparencyView(content)
        case .nativeLiquidGlass:
            nativeLiquidGlassView(content)
        case .fallbackLiquidGlass:
            content.buttonStyle(FlareLiquidGlassFallbackButtonStyle(variant: variant))
        }
    }

    @ViewBuilder
    private func reducedTransparencyView(_ content: Content) -> some View {
        switch variant {
        case .prominent:
            content
                .buttonStyle(.borderedProminent)
                .flareCapsuleButtonBorderShape()
        case .regular:
            content
                .buttonStyle(.bordered)
                .flareCapsuleButtonBorderShape()
        case .destructive:
            content
                .tint(.red)
                .buttonStyle(.borderedProminent)
                .flareCapsuleButtonBorderShape()
        }
    }

    @ViewBuilder
    private func nativeLiquidGlassView(_ content: Content) -> some View {
        switch variant {
        case .prominent:
            content
                .backport
                .glassProminentButtonStyle()
                .flareCapsuleButtonBorderShape()
        case .regular:
            content
                .backport
                .glassButtonStyle()
                .flareCapsuleButtonBorderShape()
        case .destructive:
            content
                .tint(.red)
                .backport
                .glassProminentButtonStyle()
                .flareCapsuleButtonBorderShape()
        }
    }
}

private struct FlareGlassContainerModifier: ViewModifier {
    let spacing: CGFloat?

    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    func body(content: Content) -> some View {
        if reduceTransparency {
            content
        } else {
            content
                .backport
                .glassEffectContainer(spacing: spacing)
        }
    }
}

private struct FlareGlassOverlaySurfaceModifier: ViewModifier {
    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    func body(content: Content) -> some View {
        if reduceTransparency {
            content.background(Color(white: 0.14), in: Capsule())
        } else {
            content
                .backport
                .glassEffect(.regularInteractive, in: .capsule, fallbackBackground: .regularMaterial)
        }
    }
}

private extension View {
    @ViewBuilder
    func flareCapsuleButtonBorderShape() -> some View {
        if #available(iOS 15.0, macOS 14.0, *) {
            buttonBorderShape(.capsule)
        } else {
            self
        }
    }
}

public extension View {
    /// Primary Liquid Glass button for CTAs, retries, confirmations, and submit actions.
    func flareProminentGlassButton() -> some View {
        modifier(FlareGlassButtonModifier(variant: .prominent))
    }

    /// Regular Liquid Glass button for secondary, bordered, capsule pill, close, and overlay actions.
    func flareGlassButton() -> some View {
        modifier(FlareGlassButtonModifier(variant: .regular))
    }

    /// Destructive Liquid Glass button with translucent red semantic tint for delete/block/disconnect actions.
    func flareDestructiveGlassButton() -> some View {
        modifier(FlareGlassButtonModifier(variant: .destructive))
    }

    /// Wraps adjacent floating Liquid Glass buttons so iOS 26+ merges their glass surfaces seamlessly.
    func flareGlassContainer(spacing: CGFloat? = nil) -> some View {
        modifier(FlareGlassContainerModifier(spacing: spacing))
    }

    /// Styles a floating capsule of white media controls without changing their layout.
    func flareGlassOverlaySurface() -> some View {
        modifier(FlareGlassOverlaySurfaceModifier())
    }
}

#if os(iOS)
public extension UIButton.Configuration {
    @MainActor
    static func flareGlass(
        _ variant: FlareGlassButtonVariant = .regular,
        reduceTransparency: Bool = UIAccessibility.isReduceTransparencyEnabled,
        supportsNativeLiquidGlass: Bool = FlareGlassButtonPolicy.defaultSupportsNativeLiquidGlass
    ) -> UIButton.Configuration {
        let mode = FlareGlassButtonPolicy.resolveRenderMode(
            reduceTransparency: reduceTransparency,
            supportsNativeLiquidGlass: supportsNativeLiquidGlass
        )
        var configuration: UIButton.Configuration
        switch (mode, variant) {
        case (.nativeLiquidGlass, .prominent):
            if #available(iOS 26.0, *) {
                configuration = .prominentGlass()
            } else {
                configuration = .borderedProminent()
            }
        case (.nativeLiquidGlass, .regular):
            if #available(iOS 26.0, *) {
                configuration = .glass()
            } else {
                configuration = .bordered()
            }
        case (.nativeLiquidGlass, .destructive):
            if #available(iOS 26.0, *) {
                configuration = .prominentGlass()
            } else {
                configuration = .borderedProminent()
            }
            configuration.baseBackgroundColor = .systemRed
            configuration.baseForegroundColor = .white
        case (.reducedTransparency, .prominent), (.fallbackLiquidGlass, .prominent):
            configuration = .borderedProminent()
        case (.reducedTransparency, .regular), (.fallbackLiquidGlass, .regular):
            configuration = .bordered()
        case (.reducedTransparency, .destructive), (.fallbackLiquidGlass, .destructive):
            configuration = .borderedProminent()
            configuration.baseBackgroundColor = .systemRed
            configuration.baseForegroundColor = .white
        }
        configuration.cornerStyle = .capsule
        if mode == .fallbackLiquidGlass {
            configuration.background.visualEffect = UIBlurEffect(style: .systemUltraThinMaterial)
            configuration.background.strokeColor = UIColor.white.withAlphaComponent(0.35)
            configuration.background.strokeWidth = 0.6
        }
        return configuration
    }
}
#endif
