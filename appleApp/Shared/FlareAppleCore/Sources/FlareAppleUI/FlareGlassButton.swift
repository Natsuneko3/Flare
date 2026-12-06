import SwiftUI
import SwiftUIBackports
#if os(iOS)
import ObjectiveC
import UIKit
#endif

nonisolated public enum FlareGlassButtonVariant: Equatable, Hashable, Sendable {
    case prominent
    case regular
    case destructive
}

nonisolated public enum FlareGlassBadgeStyle: Equatable, Hashable, Sendable {
    /// Crisp solid circular status-orb badge on the leading side of text CTAs.
    case dot
    /// Wraps a `Label`'s icon inside a leading solid circular badge (Control Center Wi-Fi capsule style).
    case labelIcon
    /// Wraps an icon-only button's symbol inside a centered circular badge within a clear glass circle.
    case iconOnly
}

nonisolated public enum FlareGlassButtonRenderMode: Equatable, Hashable, Sendable {
    case reducedTransparency
    case nativeLiquidGlass
    case fallbackLiquidGlass
}

nonisolated public struct FlareGlassVisualSpec: Equatable, Sendable {
    public let mode: FlareGlassButtonRenderMode
    public let variant: FlareGlassButtonVariant
    public let usesClearGlass: Bool
    public let usesSolidSlabFill: Bool
    public let badgeStyle: FlareGlassBadgeStyle?
    public let outerTintOpacity: Double
    public let fallbackBaseTintOpacity: Double
    public let fallbackBorderLineWidth: CGFloat
    public let fallbackPressScale: CGFloat
}

public enum FlareGlassButtonPolicy {
    public nonisolated static let fallbackPressScale: CGFloat = 1.045
    public nonisolated static let uikitPressScale: CGFloat = 1.04
    public nonisolated static let fallbackBorderLineWidth: CGFloat = 0.8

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

    public nonisolated static func visualSpec(
        for variant: FlareGlassButtonVariant,
        badge: FlareGlassBadgeStyle = .dot,
        reduceTransparency: Bool,
        reduceMotion: Bool = false,
        supportsNativeLiquidGlass: Bool = defaultSupportsNativeLiquidGlass
    ) -> FlareGlassVisualSpec {
        let mode = resolveRenderMode(
            reduceTransparency: reduceTransparency,
            supportsNativeLiquidGlass: supportsNativeLiquidGlass
        )
        switch mode {
        case .reducedTransparency:
            return FlareGlassVisualSpec(
                mode: mode,
                variant: variant,
                usesClearGlass: false,
                usesSolidSlabFill: variant != .regular,
                badgeStyle: nil,
                outerTintOpacity: variant == .regular ? 0 : 1.0,
                fallbackBaseTintOpacity: variant == .regular ? 0 : 1.0,
                fallbackBorderLineWidth: 0,
                fallbackPressScale: 1.0
            )
        case .nativeLiquidGlass, .fallbackLiquidGlass:
            let resolvedBadge: FlareGlassBadgeStyle? = variant == .regular ? nil : badge
            let outerTint = variant == .destructive ? 0.10 : 0.0
            let fallbackTint = variant == .destructive ? 0.08 : 0.06
            return FlareGlassVisualSpec(
                mode: mode,
                variant: variant,
                usesClearGlass: true,
                usesSolidSlabFill: false,
                badgeStyle: resolvedBadge,
                outerTintOpacity: outerTint,
                fallbackBaseTintOpacity: fallbackTint,
                fallbackBorderLineWidth: fallbackBorderLineWidth,
                fallbackPressScale: reduceMotion ? 1.0 : fallbackPressScale
            )
        }
    }
}

// MARK: - Shared Clear Liquid Glass Badge & Label Primitives

private enum FlareGlassMetrics {
    static func contentInsets(for controlSize: ControlSize, badge: FlareGlassBadgeStyle?) -> EdgeInsets {
        if badge == .iconOnly {
            switch controlSize {
            case .mini:
                return EdgeInsets(top: 4, leading: 4, bottom: 4, trailing: 4)
            case .small:
                return EdgeInsets(top: 5, leading: 5, bottom: 5, trailing: 5)
            case .regular:
                return EdgeInsets(top: 6, leading: 6, bottom: 6, trailing: 6)
            case .large:
                return EdgeInsets(top: 8, leading: 8, bottom: 8, trailing: 8)
            default:
                return EdgeInsets(top: 9, leading: 9, bottom: 9, trailing: 9)
            }
        }

        let hasLeadingIconCircle = badge == .labelIcon
        switch controlSize {
        case .mini:
            return EdgeInsets(top: 4, leading: hasLeadingIconCircle ? 6 : 10, bottom: 4, trailing: 10)
        case .small:
            return EdgeInsets(top: 6, leading: hasLeadingIconCircle ? 8 : 12, bottom: 6, trailing: 12)
        case .regular:
            return EdgeInsets(top: 8, leading: hasLeadingIconCircle ? 10 : 15, bottom: 8, trailing: 16)
        case .large:
            return EdgeInsets(top: 11, leading: hasLeadingIconCircle ? 12 : 18, bottom: 11, trailing: 20)
        default:
            return EdgeInsets(top: 13, leading: hasLeadingIconCircle ? 14 : 22, bottom: 13, trailing: 24)
        }
    }

    static func dotDiameter(for controlSize: ControlSize) -> CGFloat {
        switch controlSize {
        case .mini:
            return 7
        case .small:
            return 8.5
        case .regular:
            return 10
        case .large:
            return 11.5
        default:
            return 12.5
        }
    }

    static func iconBadgeDiameter(for controlSize: ControlSize, iconOnly: Bool = false) -> CGFloat {
        let base: CGFloat
        switch controlSize {
        case .mini:
            base = 18
        case .small:
            base = 21
        case .regular:
            base = 24
        case .large:
            base = 28
        default:
            base = 30
        }
        return iconOnly ? base + 6 : base
    }

    static func badgeSpacing(for controlSize: ControlSize) -> CGFloat {
        switch controlSize {
        case .mini:
            return 6
        case .small:
            return 7
        default:
            return 8
        }
    }

    static func badgeBaseColor(for variant: FlareGlassButtonVariant) -> Color {
        switch variant {
        case .prominent:
            return Color.accentColor
        case .destructive:
            return Color.red
        case .regular:
            return Color.clear
        }
    }

    static func labelForegroundColor(
        for variant: FlareGlassButtonVariant,
        colorScheme: ColorScheme
    ) -> Color {
        switch variant {
        case .regular, .prominent:
            return colorScheme == .dark ? Color.white : Color.primary
        case .destructive:
            return colorScheme == .dark
                ? Color(red: 1.0, green: 0.42, blue: 0.40)
                : Color.red
        }
    }

    static func labelShadowColor(for colorScheme: ColorScheme) -> Color {
        Color.black.opacity(colorScheme == .dark ? 0.24 : 0.12)
    }

    static func causticBorderColors(
        variant: FlareGlassButtonVariant,
        colorScheme: ColorScheme,
        isPressed: Bool
    ) -> [Color] {
        let boost: Double = isPressed ? 0.14 : 0
        let topLeadingOpacity = min(1.0, (colorScheme == .dark ? 0.48 : 0.68) + boost)
        let middleOpacity = 0.05
        let bottomTrailingOpacity = min(1.0, (colorScheme == .dark ? 0.22 : 0.30) + boost * 0.5)
        let trailingTint = variant == .destructive
            ? Color(red: 1.0, green: 0.66, blue: 0.66)
            : Color.white
        return [
            Color.white.opacity(topLeadingOpacity),
            Color.white.opacity(middleOpacity),
            trailingTint.opacity(bottomTrailingOpacity),
        ]
    }
}

private struct FlareGlassOrbBadge: View {
    let variant: FlareGlassButtonVariant
    let diameter: CGFloat
    let isPressed: Bool

    var body: some View {
        let baseColor = FlareGlassMetrics.badgeBaseColor(for: variant)
        Circle()
            .fill(baseColor)
            .overlay {
                Circle()
                    .fill(
                        LinearGradient(
                            colors: [
                                Color.white.opacity(isPressed ? 0.48 : 0.34),
                                Color.clear,
                            ],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
            }
            .overlay {
                Circle()
                    .strokeBorder(Color.white.opacity(0.45), lineWidth: 0.5)
            }
            .frame(width: diameter, height: diameter)
            .shadow(color: baseColor.opacity(isPressed ? 0.52 : 0.34), radius: 3.5, x: 0, y: 1)
            .accessibilityHidden(true)
    }
}

private struct FlareGlassIconCircleBadge<Icon: View>: View {
    let variant: FlareGlassButtonVariant
    let diameter: CGFloat
    let isPressed: Bool
    @ViewBuilder let icon: () -> Icon

    var body: some View {
        let baseColor = FlareGlassMetrics.badgeBaseColor(for: variant)
        ZStack {
            Circle()
                .fill(baseColor)
            Circle()
                .fill(
                    LinearGradient(
                        colors: [
                            Color.white.opacity(isPressed ? 0.34 : 0.22),
                            Color.clear,
                        ],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                )
            Circle()
                .strokeBorder(Color.white.opacity(0.38), lineWidth: 0.5)
            icon()
                .font(.caption.weight(.bold))
                .imageScale(.small)
                .foregroundStyle(Color.white)
        }
        .frame(width: diameter, height: diameter)
        .shadow(color: baseColor.opacity(isPressed ? 0.46 : 0.30), radius: 4, x: 0, y: 1)
    }
}

private struct FlareGlassBadgeLabelStyle: LabelStyle {
    let variant: FlareGlassButtonVariant
    let controlSize: ControlSize
    let colorScheme: ColorScheme
    let isPressed: Bool

    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: FlareGlassMetrics.badgeSpacing(for: controlSize)) {
            FlareGlassIconCircleBadge(
                variant: variant,
                diameter: FlareGlassMetrics.iconBadgeDiameter(for: controlSize),
                isPressed: isPressed
            ) {
                configuration.icon
            }

            configuration.title
                .fontWeight(.semibold)
                .foregroundStyle(FlareGlassMetrics.labelForegroundColor(for: variant, colorScheme: colorScheme))
                .shadow(
                    color: FlareGlassMetrics.labelShadowColor(for: colorScheme),
                    radius: 2.5,
                    x: 0,
                    y: 1
                )
        }
    }
}

private struct FlareGlassButtonInnerContent<LabelContent: View>: View {
    let variant: FlareGlassButtonVariant
    let badge: FlareGlassBadgeStyle
    let controlSize: ControlSize
    let colorScheme: ColorScheme
    let isPressed: Bool
    @ViewBuilder let label: () -> LabelContent

    var body: some View {
        switch variant {
        case .regular:
            label()
                .fontWeight(.medium)
                .foregroundStyle(FlareGlassMetrics.labelForegroundColor(for: .regular, colorScheme: colorScheme))
                .shadow(
                    color: FlareGlassMetrics.labelShadowColor(for: colorScheme),
                    radius: 2.5,
                    x: 0,
                    y: 1
                )
        case .prominent, .destructive:
            switch badge {
            case .iconOnly:
                FlareGlassIconCircleBadge(
                    variant: variant,
                    diameter: FlareGlassMetrics.iconBadgeDiameter(for: controlSize, iconOnly: true),
                    isPressed: isPressed
                ) {
                    label()
                }
            case .labelIcon:
                label()
                    .labelStyle(
                        FlareGlassBadgeLabelStyle(
                            variant: variant,
                            controlSize: controlSize,
                            colorScheme: colorScheme,
                            isPressed: isPressed
                        )
                    )
            case .dot:
                HStack(spacing: FlareGlassMetrics.badgeSpacing(for: controlSize)) {
                    FlareGlassOrbBadge(
                        variant: variant,
                        diameter: FlareGlassMetrics.dotDiameter(for: controlSize),
                        isPressed: isPressed
                    )
                    label()
                        .fontWeight(.semibold)
                        .foregroundStyle(FlareGlassMetrics.labelForegroundColor(for: variant, colorScheme: colorScheme))
                        .shadow(
                            color: FlareGlassMetrics.labelShadowColor(for: colorScheme),
                            radius: 2.5,
                            x: 0,
                            y: 1
                        )
                }
            }
        }
    }
}

// MARK: - iOS 26+ Native Clear Liquid Glass Badge ButtonStyle

@available(iOS 26.0, macOS 26.0, *)
private struct FlareNativeClearGlassBadgeButtonStyle: ButtonStyle {
    let variant: FlareGlassButtonVariant
    let badge: FlareGlassBadgeStyle

    @Environment(\.isEnabled) private var isEnabled
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.controlSize) private var controlSize

    func makeBody(configuration: Configuration) -> some View {
        let isPressed = configuration.isPressed && isEnabled
        let resolvedBadge: FlareGlassBadgeStyle? = variant == .regular ? nil : badge
        let inner = FlareGlassButtonInnerContent(
            variant: variant,
            badge: badge,
            controlSize: controlSize,
            colorScheme: colorScheme,
            isPressed: isPressed
        ) {
            configuration.label
        }
        .padding(FlareGlassMetrics.contentInsets(for: controlSize, badge: resolvedBadge))

        let glass: Glass = switch variant {
        case .prominent, .regular:
            Glass.clear.interactive(isEnabled)
        case .destructive:
            Glass.clear.tint(.red.opacity(0.10)).interactive(isEnabled)
        }

        Group {
            if resolvedBadge == .iconOnly {
                inner
                    .contentShape(Circle())
                    .glassEffect(glass, in: Circle())
            } else {
                inner
                    .contentShape(Capsule(style: .continuous))
                    .glassEffect(glass, in: .capsule)
            }
        }
        .opacity(isEnabled ? 1.0 : 0.48)
        .saturation(isEnabled ? 1.0 : 0.55)
    }
}

// MARK: - < iOS 26 Clear Liquid Glass Fallback ButtonStyle

public struct FlareLiquidGlassFallbackButtonStyle: ButtonStyle {
    public let variant: FlareGlassButtonVariant
    public let badge: FlareGlassBadgeStyle

    @Environment(\.isEnabled) private var isEnabled
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.controlSize) private var controlSize
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    public init(
        variant: FlareGlassButtonVariant = .regular,
        badge: FlareGlassBadgeStyle = .dot
    ) {
        self.variant = variant
        self.badge = badge
    }

    public func makeBody(configuration: Configuration) -> some View {
        let isPressed = configuration.isPressed && isEnabled
        let resolvedBadge: FlareGlassBadgeStyle? = variant == .regular ? nil : badge
        let isCircular = resolvedBadge == .iconOnly

        FlareGlassButtonInnerContent(
            variant: variant,
            badge: badge,
            controlSize: controlSize,
            colorScheme: colorScheme,
            isPressed: isPressed
        ) {
            configuration.label
        }
        .padding(FlareGlassMetrics.contentInsets(for: controlSize, badge: resolvedBadge))
        .background {
            if isCircular {
                glassSurface(in: Circle(), isPressed: isPressed)
            } else {
                glassSurface(in: Capsule(style: .continuous), isPressed: isPressed)
            }
        }
        .overlay {
            if isCircular {
                causticBorder(in: Circle(), isPressed: isPressed)
            } else {
                causticBorder(in: Capsule(style: .continuous), isPressed: isPressed)
            }
        }
        .shadow(
            color: ambientShadowColor,
            radius: isPressed ? 8 : 5,
            x: 0,
            y: isPressed ? 2 : 2.5
        )
        .contentShape(isCircular ? AnyShape(Circle()) : AnyShape(Capsule(style: .continuous)))
        .scaleEffect(isPressed && !reduceMotion ? FlareGlassButtonPolicy.fallbackPressScale : 1.0)
        .opacity(isEnabled ? 1.0 : 0.48)
        .saturation(isEnabled ? 1.0 : 0.55)
        .animation(
            reduceMotion
                ? .easeOut(duration: 0.12)
                : .spring(response: 0.26, dampingFraction: 0.58),
            value: isPressed
        )
    }

    @ViewBuilder
    private func glassSurface<S: Shape>(in shape: S, isPressed: Bool) -> some View {
        ZStack {
            shape.fill(.ultraThinMaterial)

            // Ultra-light 0.04~0.08 refractive specular sheen (zero solid block tint)
            shape.fill(
                LinearGradient(
                    colors: [
                        Color.white.opacity(colorScheme == .dark ? 0.08 : 0.07),
                        Color.white.opacity(0.02),
                        Color.white.opacity(colorScheme == .dark ? 0.04 : 0.05),
                    ],
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                )
            )

            if variant == .destructive {
                shape.fill(Color.red.opacity(colorScheme == .dark ? 0.10 : 0.08))
            }

            if isPressed {
                shape.fill(
                    RadialGradient(
                        colors: [
                            Color.white.opacity(colorScheme == .dark ? 0.24 : 0.30),
                            Color.white.opacity(colorScheme == .dark ? 0.08 : 0.10),
                            Color.clear,
                        ],
                        center: .center,
                        startRadius: 2,
                        endRadius: 88
                    )
                )
            }
        }
    }

    @ViewBuilder
    private func causticBorder<S: InsettableShape>(in shape: S, isPressed: Bool) -> some View {
        shape
            .strokeBorder(
                LinearGradient(
                    colors: FlareGlassMetrics.causticBorderColors(
                        variant: variant,
                        colorScheme: colorScheme,
                        isPressed: isPressed
                    ),
                    startPoint: .topLeading,
                    endPoint: .bottomTrailing
                ),
                lineWidth: FlareGlassButtonPolicy.fallbackBorderLineWidth
            )
            .allowsHitTesting(false)
    }

    private var ambientShadowColor: Color {
        switch (variant, colorScheme) {
        case (.destructive, .dark):
            Color.red.opacity(0.18)
        case (.destructive, _):
            Color.red.opacity(0.12)
        case (_, .dark):
            Color.black.opacity(0.28)
        default:
            Color.black.opacity(0.10)
        }
    }
}

// MARK: - ViewModifiers & Public SwiftUI API

public struct FlareGlassButtonModifier: ViewModifier {
    public let variant: FlareGlassButtonVariant
    public let badge: FlareGlassBadgeStyle
    private let reduceTransparencyOverride: Bool?
    private let supportsNativeLiquidGlassOverride: Bool?

    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    public init(
        variant: FlareGlassButtonVariant,
        badge: FlareGlassBadgeStyle = .dot,
        reduceTransparencyOverride: Bool? = nil,
        supportsNativeLiquidGlassOverride: Bool? = nil
    ) {
        self.variant = variant
        self.badge = badge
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
            content.buttonStyle(FlareLiquidGlassFallbackButtonStyle(variant: variant, badge: badge))
        }
    }

    @ViewBuilder
    private func reducedTransparencyView(_ content: Content) -> some View {
        switch variant {
        case .prominent:
            if badge == .iconOnly {
                content
                    .buttonStyle(.borderedProminent)
                    .buttonBorderShape(.circle)
            } else {
                content
                    .buttonStyle(.borderedProminent)
                    .flareCapsuleButtonBorderShape()
            }
        case .regular:
            content
                .buttonStyle(.bordered)
                .flareCapsuleButtonBorderShape()
        case .destructive:
            if badge == .iconOnly {
                content
                    .tint(.red)
                    .buttonStyle(.borderedProminent)
                    .buttonBorderShape(.circle)
            } else {
                content
                    .tint(.red)
                    .buttonStyle(.borderedProminent)
                    .flareCapsuleButtonBorderShape()
            }
        }
    }

    @ViewBuilder
    private func nativeLiquidGlassView(_ content: Content) -> some View {
        if #available(iOS 26.0, macOS 26.0, *) {
            switch variant {
            case .regular:
                content
                    .buttonStyle(.glass(.clear))
                    .flareCapsuleButtonBorderShape()
            case .prominent, .destructive:
                content
                    .buttonStyle(FlareNativeClearGlassBadgeButtonStyle(variant: variant, badge: badge))
            }
        } else {
            content.buttonStyle(FlareLiquidGlassFallbackButtonStyle(variant: variant, badge: badge))
        }
    }
}

private struct FlareGlassContainerModifier: ViewModifier {
    let spacing: CGFloat?

    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency

    func body(content: Content) -> some View {
        if reduceTransparency {
            content
        } else if #available(iOS 26.0, macOS 26.0, *) {
            GlassEffectContainer(spacing: spacing) {
                content
            }
        } else {
            content
        }
    }
}

private struct FlareClearGlassSurfaceModifier<S: Shape, FallbackFill: ShapeStyle>: ViewModifier {
    let shape: S
    let interactive: Bool
    let reduceTransparencyFill: FallbackFill

    @Environment(\.accessibilityReduceTransparency) private var reduceTransparency
    @Environment(\.colorScheme) private var colorScheme

    func body(content: Content) -> some View {
        if reduceTransparency {
            content.background(reduceTransparencyFill, in: shape)
        } else if #available(iOS 26.0, macOS 26.0, *) {
            content.glassEffect(interactive ? .clear.interactive() : .clear, in: shape)
        } else {
            content
                .background {
                    ZStack {
                        shape.fill(.ultraThinMaterial)
                        shape.fill(
                            LinearGradient(
                                colors: [
                                    Color.white.opacity(colorScheme == .dark ? 0.08 : 0.07),
                                    Color.white.opacity(0.02),
                                    Color.white.opacity(colorScheme == .dark ? 0.04 : 0.05),
                                ],
                                startPoint: .topLeading,
                                endPoint: .bottomTrailing
                            )
                        )
                    }
                }
                .overlay {
                    shape
                        .stroke(
                            LinearGradient(
                                colors: FlareGlassMetrics.causticBorderColors(
                                    variant: .regular,
                                    colorScheme: colorScheme,
                                    isPressed: false
                                ),
                                startPoint: .topLeading,
                                endPoint: .bottomTrailing
                            ),
                            lineWidth: FlareGlassButtonPolicy.fallbackBorderLineWidth * 2
                        )
                        .clipShape(shape)
                        .allowsHitTesting(false)
                }
        }
    }
}

private struct FlareGlassOverlaySurfaceModifier: ViewModifier {
    func body(content: Content) -> some View {
        content.modifier(
            FlareClearGlassSurfaceModifier(
                shape: Capsule(style: .continuous),
                interactive: true,
                reduceTransparencyFill: Color(white: 0.14)
            )
        )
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
    /// Primary Clear Liquid Glass button with an embedded leading badge (Control Center Wi-Fi capsule style).
    func flareProminentGlassButton(badge: FlareGlassBadgeStyle = .dot) -> some View {
        modifier(FlareGlassButtonModifier(variant: .prominent, badge: badge))
    }

    /// Regular 100% Clear Liquid Glass droplet button for secondary, capsule pill, close, and overlay actions.
    func flareGlassButton() -> some View {
        modifier(FlareGlassButtonModifier(variant: .regular))
    }

    /// Destructive Clear Liquid Glass button with subtle red edge dispersion and a leading warning badge.
    func flareDestructiveGlassButton(badge: FlareGlassBadgeStyle = .dot) -> some View {
        modifier(FlareGlassButtonModifier(variant: .destructive, badge: badge))
    }

    /// Wraps adjacent floating Liquid Glass controls so iOS 26+ merges their clear glass droplets seamlessly.
    func flareGlassContainer(spacing: CGFloat? = nil) -> some View {
        modifier(FlareGlassContainerModifier(spacing: spacing))
    }

    /// Styles a floating capsule of white media/HUD controls with interactive Clear Liquid Glass.
    func flareGlassOverlaySurface() -> some View {
        modifier(FlareGlassOverlaySurfaceModifier())
    }

    /// Styles an arbitrary capsule or rounded bar surface with Clear Liquid Glass refraction and Reduce Transparency fallback.
    func flareClearGlassSurface<S: Shape, FallbackFill: ShapeStyle>(
        in shape: S = Capsule(style: .continuous),
        interactive: Bool = false,
        reduceTransparencyFill: FallbackFill = Color.secondary.opacity(0.18)
    ) -> some View {
        modifier(
            FlareClearGlassSurfaceModifier(
                shape: shape,
                interactive: interactive,
                reduceTransparencyFill: reduceTransparencyFill
            )
        )
    }
}

// MARK: - UIKit Clear Liquid Glass Configuration & Press Physics

#if os(iOS)
private nonisolated(unsafe) var flareGlassPressInteractionBoxKey: UInt8 = 0

@MainActor
private final class FlareGlassPressInteractionBox {
    var reduceTransparency: @MainActor () -> Bool
    var reduceMotion: @MainActor () -> Bool
    var supportsNativeLiquidGlass: @MainActor () -> Bool
    let baseHandler: UIButton.ConfigurationUpdateHandler?

    init(
        reduceTransparency: @escaping @MainActor () -> Bool,
        reduceMotion: @escaping @MainActor () -> Bool,
        supportsNativeLiquidGlass: @escaping @MainActor () -> Bool,
        baseHandler: UIButton.ConfigurationUpdateHandler?
    ) {
        self.reduceTransparency = reduceTransparency
        self.reduceMotion = reduceMotion
        self.supportsNativeLiquidGlass = supportsNativeLiquidGlass
        self.baseHandler = baseHandler
    }
}

public extension UIImage {
    @MainActor
    private static func resolvedBadgeFillColor(
        for variant: FlareGlassButtonVariant,
        tintColor: UIColor?
    ) -> UIColor {
        if variant == .destructive {
            return .systemRed
        }
        if let tintColor {
            return tintColor
        }
        if let namedAccent = UIColor(named: "AccentColor") {
            return namedAccent
        }
        let swiftUIAccent = UIColor(Color.accentColor)
        return swiftUIAccent.cgColor.alpha > 0 ? swiftUIAccent : .systemBlue
    }

    @MainActor
    static func flareGlassBadgeDot(
        variant: FlareGlassButtonVariant,
        tintColor: UIColor? = nil,
        diameter: CGFloat = 10
    ) -> UIImage? {
        guard variant != .regular else { return nil }
        let resolvedBase = resolvedBadgeFillColor(for: variant, tintColor: tintColor)
        let size = CGSize(width: diameter, height: diameter)
        let renderer = UIGraphicsImageRenderer(size: size)
        return renderer.image { context in
            let rect = CGRect(origin: .zero, size: size)
            let cgContext = context.cgContext
            resolvedBase.setFill()
            cgContext.fillEllipse(in: rect)

            UIColor.white.withAlphaComponent(0.42).setStroke()
            cgContext.setLineWidth(0.5)
            cgContext.strokeEllipse(in: rect.insetBy(dx: 0.25, dy: 0.25))
        }.withRenderingMode(.alwaysOriginal)
    }

    @MainActor
    static func flareGlassBadgedIcon(
        _ icon: UIImage?,
        variant: FlareGlassButtonVariant,
        tintColor: UIColor? = nil,
        diameter: CGFloat = 22
    ) -> UIImage? {
        guard let icon else {
            return flareGlassBadgeDot(variant: variant, tintColor: tintColor)
        }
        guard variant != .regular else { return icon }
        let fillColor = resolvedBadgeFillColor(for: variant, tintColor: tintColor)
        let size = CGSize(width: diameter, height: diameter)
        let renderer = UIGraphicsImageRenderer(size: size)
        return renderer.image { context in
            let rect = CGRect(origin: .zero, size: size)
            let cgContext = context.cgContext
            fillColor.setFill()
            cgContext.fillEllipse(in: rect)

            UIColor.white.withAlphaComponent(0.38).setStroke()
            cgContext.setLineWidth(0.5)
            cgContext.strokeEllipse(in: rect.insetBy(dx: 0.25, dy: 0.25))

            let maxIconSide = diameter * 0.54
            let aspect = icon.size.width > 0 && icon.size.height > 0
                ? icon.size.width / icon.size.height
                : 1.0
            let iconSize = aspect >= 1
                ? CGSize(width: maxIconSide, height: maxIconSide / aspect)
                : CGSize(width: maxIconSide * aspect, height: maxIconSide)
            let iconRect = CGRect(
                x: (diameter - iconSize.width) / 2,
                y: (diameter - iconSize.height) / 2,
                width: iconSize.width,
                height: iconSize.height
            )
            icon.withTintColor(.white, renderingMode: .alwaysOriginal).draw(in: iconRect)
        }.withRenderingMode(.alwaysOriginal)
    }
}

public extension UIButton.Configuration {
    @MainActor
    static func flareGlass(
        _ variant: FlareGlassButtonVariant = .regular,
        tintColor: UIColor? = nil,
        reduceTransparency: Bool = UIAccessibility.isReduceTransparencyEnabled,
        supportsNativeLiquidGlass: Bool = FlareGlassButtonPolicy.defaultSupportsNativeLiquidGlass
    ) -> UIButton.Configuration {
        let mode = FlareGlassButtonPolicy.resolveRenderMode(
            reduceTransparency: reduceTransparency,
            supportsNativeLiquidGlass: supportsNativeLiquidGlass
        )

        var configuration: UIButton.Configuration
        switch mode {
        case .reducedTransparency:
            switch variant {
            case .prominent:
                configuration = .borderedProminent()
                if let tintColor {
                    configuration.baseBackgroundColor = tintColor
                }
            case .regular:
                configuration = .bordered()
            case .destructive:
                configuration = .borderedProminent()
                configuration.baseBackgroundColor = .systemRed
                configuration.baseForegroundColor = .white
            }
            configuration.cornerStyle = .capsule
            return configuration

        case .nativeLiquidGlass:
            if #available(iOS 26.0, *) {
                configuration = .clearGlass()
                let glassEffect = UIGlassEffect(style: .clear)
                glassEffect.isInteractive = true
                if variant == .destructive {
                    glassEffect.tintColor = UIColor.systemRed.withAlphaComponent(0.10)
                }
                configuration.background.visualEffect = glassEffect
                configuration.baseBackgroundColor = .clear
                configuration.cornerStyle = .capsule

                switch variant {
                case .regular:
                    configuration.baseForegroundColor = .label
                case .prominent:
                    configuration.baseForegroundColor = .label
                    configuration.image = .flareGlassBadgeDot(variant: .prominent, tintColor: tintColor)
                    configuration.imagePlacement = .leading
                    configuration.imagePadding = 7
                case .destructive:
                    configuration.baseForegroundColor = .systemRed
                    configuration.image = .flareGlassBadgeDot(variant: .destructive, tintColor: tintColor)
                    configuration.imagePlacement = .leading
                    configuration.imagePadding = 7
                }
                return configuration
            }
            return Self.flareFallbackClearGlassConfiguration(for: variant, tintColor: tintColor)

        case .fallbackLiquidGlass:
            return Self.flareFallbackClearGlassConfiguration(for: variant, tintColor: tintColor)
        }
    }

    @MainActor
    private static func flareFallbackClearGlassConfiguration(
        for variant: FlareGlassButtonVariant,
        tintColor: UIColor?
    ) -> UIButton.Configuration {
        var configuration = UIButton.Configuration.plain()
        configuration.cornerStyle = .capsule
        configuration.contentInsets = NSDirectionalEdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16)
        configuration.background.visualEffect = UIBlurEffect(style: .systemUltraThinMaterial)

        let tintAlpha: CGFloat = variant == .destructive ? 0.08 : 0.06
        let tintBase: UIColor = variant == .destructive ? .systemRed : .white
        let subtleTint = tintBase.withAlphaComponent(tintAlpha)
        configuration.baseBackgroundColor = subtleTint
        configuration.background.backgroundColor = subtleTint
        configuration.background.backgroundColorTransformer = UIConfigurationColorTransformer { _ in
            subtleTint
        }
        configuration.background.strokeColor = UIColor.white.withAlphaComponent(0.48)
        configuration.background.strokeWidth = FlareGlassButtonPolicy.fallbackBorderLineWidth

        switch variant {
        case .regular:
            configuration.baseForegroundColor = .label
        case .prominent:
            configuration.baseForegroundColor = .label
            configuration.image = .flareGlassBadgeDot(variant: .prominent, tintColor: tintColor)
            configuration.imagePlacement = .leading
            configuration.imagePadding = 7
        case .destructive:
            configuration.baseForegroundColor = .systemRed
            configuration.image = .flareGlassBadgeDot(variant: .destructive, tintColor: tintColor)
            configuration.imagePlacement = .leading
            configuration.imagePadding = 7
        }
        return configuration
    }
}

public extension UIButton {
    /// Installs the `< iOS 26` fallback `1.04x` spring micro-expansion idempotently while skipping on iOS 26+ native interactive glass.
    @MainActor
    func applyFlareGlassPressInteraction(
        reduceTransparency: @escaping @MainActor () -> Bool = { UIAccessibility.isReduceTransparencyEnabled },
        reduceMotion: @escaping @MainActor () -> Bool = { UIAccessibility.isReduceMotionEnabled },
        supportsNativeLiquidGlass: @escaping @MainActor () -> Bool = { FlareGlassButtonPolicy.defaultSupportsNativeLiquidGlass }
    ) {
        if let existingBox = objc_getAssociatedObject(self, &flareGlassPressInteractionBoxKey) as? FlareGlassPressInteractionBox {
            existingBox.reduceTransparency = reduceTransparency
            existingBox.reduceMotion = reduceMotion
            existingBox.supportsNativeLiquidGlass = supportsNativeLiquidGlass
            return
        }

        let box = FlareGlassPressInteractionBox(
            reduceTransparency: reduceTransparency,
            reduceMotion: reduceMotion,
            supportsNativeLiquidGlass: supportsNativeLiquidGlass,
            baseHandler: configurationUpdateHandler
        )
        objc_setAssociatedObject(
            self,
            &flareGlassPressInteractionBoxKey,
            box,
            .OBJC_ASSOCIATION_RETAIN_NONATOMIC
        )

        configurationUpdateHandler = { button in
            box.baseHandler?(button)

            // iOS 26+ UIGlassEffect.isInteractive already provides native liquid bounce; avoid double-scaling.
            if box.supportsNativeLiquidGlass() || box.reduceTransparency() || box.reduceMotion() {
                if button.transform != .identity {
                    button.transform = .identity
                }
                return
            }

            let shouldExpand = button.isHighlighted && button.isEnabled
            let scale = FlareGlassButtonPolicy.uikitPressScale
            let targetTransform = shouldExpand
                ? CGAffineTransform(scaleX: scale, y: scale)
                : .identity
            guard button.transform != targetTransform else { return }
            UIView.animate(
                withDuration: 0.26,
                delay: 0,
                usingSpringWithDamping: 0.58,
                initialSpringVelocity: 0,
                options: [.beginFromCurrentState, .allowUserInteraction]
            ) {
                button.transform = targetTransform
            }
        }
    }
}
#endif
