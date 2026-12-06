import SwiftUI
import UIKit
import XCTest

@MainActor
final class FlareGlassButtonTests: XCTestCase {
    func testPolicyResolvesRenderModesAndClearLiquidGlassV2VisualSpec() {
        XCTAssertEqual(
            FlareGlassButtonPolicy.resolveRenderMode(
                reduceTransparency: true,
                supportsNativeLiquidGlass: true
            ),
            .reducedTransparency
        )
        XCTAssertEqual(
            FlareGlassButtonPolicy.resolveRenderMode(
                reduceTransparency: true,
                supportsNativeLiquidGlass: false
            ),
            .reducedTransparency
        )
        XCTAssertEqual(
            FlareGlassButtonPolicy.resolveRenderMode(
                reduceTransparency: false,
                supportsNativeLiquidGlass: true
            ),
            .nativeLiquidGlass
        )
        XCTAssertEqual(
            FlareGlassButtonPolicy.resolveRenderMode(
                reduceTransparency: false,
                supportsNativeLiquidGlass: false
            ),
            .fallbackLiquidGlass
        )

        if #available(iOS 26.0, *) {
            XCTAssertTrue(FlareGlassButtonPolicy.defaultSupportsNativeLiquidGlass)
        } else {
            XCTAssertFalse(FlareGlassButtonPolicy.defaultSupportsNativeLiquidGlass)
        }

        for supportsNative in [true, false] {
            let regularSpec = FlareGlassButtonPolicy.visualSpec(
                for: .regular,
                reduceTransparency: false,
                supportsNativeLiquidGlass: supportsNative
            )
            XCTAssertTrue(regularSpec.usesClearGlass)
            XCTAssertFalse(regularSpec.usesSolidSlabFill)
            XCTAssertNil(regularSpec.badgeStyle)
            XCTAssertEqual(regularSpec.outerTintOpacity, 0, accuracy: 0.001)
            XCTAssertLessThanOrEqual(regularSpec.fallbackBaseTintOpacity, 0.10)
            XCTAssertEqual(regularSpec.fallbackBorderLineWidth, 0.8, accuracy: 0.001)
            XCTAssertEqual(regularSpec.fallbackPressScale, 1.045, accuracy: 0.001)

            for badge in [FlareGlassBadgeStyle.dot, .labelIcon, .iconOnly] {
                let prominentSpec = FlareGlassButtonPolicy.visualSpec(
                    for: .prominent,
                    badge: badge,
                    reduceTransparency: false,
                    supportsNativeLiquidGlass: supportsNative
                )
                XCTAssertTrue(prominentSpec.usesClearGlass)
                XCTAssertFalse(prominentSpec.usesSolidSlabFill)
                XCTAssertEqual(prominentSpec.badgeStyle, badge)
                XCTAssertEqual(prominentSpec.outerTintOpacity, 0, accuracy: 0.001)
                XCTAssertLessThanOrEqual(prominentSpec.fallbackBaseTintOpacity, 0.10)

                let destructiveSpec = FlareGlassButtonPolicy.visualSpec(
                    for: .destructive,
                    badge: badge,
                    reduceTransparency: false,
                    supportsNativeLiquidGlass: supportsNative
                )
                XCTAssertTrue(destructiveSpec.usesClearGlass)
                XCTAssertFalse(destructiveSpec.usesSolidSlabFill)
                XCTAssertEqual(destructiveSpec.badgeStyle, badge)
                XCTAssertEqual(destructiveSpec.outerTintOpacity, 0.10, accuracy: 0.001)
                XCTAssertLessThanOrEqual(destructiveSpec.fallbackBaseTintOpacity, 0.10)
            }

            let reduceMotionSpec = FlareGlassButtonPolicy.visualSpec(
                for: .prominent,
                reduceTransparency: false,
                reduceMotion: true,
                supportsNativeLiquidGlass: supportsNative
            )
            XCTAssertEqual(reduceMotionSpec.fallbackPressScale, 1.0, accuracy: 0.001)
        }

        let reducedProminentSpec = FlareGlassButtonPolicy.visualSpec(
            for: .prominent,
            reduceTransparency: true,
            supportsNativeLiquidGlass: true
        )
        XCTAssertFalse(reducedProminentSpec.usesClearGlass)
        XCTAssertTrue(reducedProminentSpec.usesSolidSlabFill)
        XCTAssertNil(reducedProminentSpec.badgeStyle)
        XCTAssertEqual(reducedProminentSpec.fallbackPressScale, 1.0, accuracy: 0.001)
    }

    func testSwiftUIButtonModifiersBadgeStylesAndClearSurfacesRenderAcrossModes() {
        let variants: [FlareGlassButtonVariant] = [.prominent, .regular, .destructive]
        let badges: [FlareGlassBadgeStyle] = [.dot, .labelIcon, .iconOnly]
        let schemes: [ColorScheme] = [.light, .dark]

        for scheme in schemes {
            for reduceTransparency in [false, true] {
                for supportsNative in [true, false] {
                    for variant in variants {
                        for disabled in [false, true] {
                            let textButton = Button("Action", action: {})
                                .modifier(
                                    FlareGlassButtonModifier(
                                        variant: variant,
                                        badge: .dot,
                                        reduceTransparencyOverride: reduceTransparency,
                                        supportsNativeLiquidGlassOverride: supportsNative
                                    )
                                )
                                .disabled(disabled)
                                .environment(\.colorScheme, scheme)

                            let textSize = measuredSize(of: textButton)
                            XCTAssertGreaterThan(textSize.width, 0)
                            XCTAssertGreaterThan(textSize.height, 0)
                        }

                        if variant != .regular {
                            for badge in badges {
                                let badgedView = Group {
                                    switch badge {
                                    case .dot:
                                        Button("Follow", action: {})
                                    case .labelIcon:
                                        Button(action: {}) {
                                            Label("Ask AI", systemImage: "sparkles")
                                        }
                                    case .iconOnly:
                                        Button(action: {}) {
                                            Image(systemName: "paperplane.fill")
                                        }
                                    }
                                }
                                .modifier(
                                    FlareGlassButtonModifier(
                                        variant: variant,
                                        badge: badge,
                                        reduceTransparencyOverride: reduceTransparency,
                                        supportsNativeLiquidGlassOverride: supportsNative
                                    )
                                )
                                .environment(\.colorScheme, scheme)

                                let badgedSize = measuredSize(of: badgedView)
                                XCTAssertGreaterThan(badgedSize.width, 0)
                                XCTAssertGreaterThan(badgedSize.height, 0)

                                if badge == .iconOnly && !reduceTransparency {
                                    XCTAssertEqual(badgedSize.width, badgedSize.height, accuracy: 2.0)
                                }
                            }
                        }
                    }
                }
            }

            // Fallback prominent/destructive capsules embed a leading orb badge, making them wider than plain regular for identical text.
            let regularFallbackWidth = measuredSize(
                of: Button("Follow", action: {})
                    .buttonStyle(FlareLiquidGlassFallbackButtonStyle(variant: .regular))
                    .environment(\.colorScheme, scheme)
            ).width
            let prominentFallbackWidth = measuredSize(
                of: Button("Follow", action: {})
                    .buttonStyle(FlareLiquidGlassFallbackButtonStyle(variant: .prominent, badge: .dot))
                    .environment(\.colorScheme, scheme)
            ).width
            let destructiveFallbackWidth = measuredSize(
                of: Button("Follow", action: {})
                    .buttonStyle(FlareLiquidGlassFallbackButtonStyle(variant: .destructive, badge: .dot))
                    .environment(\.colorScheme, scheme)
            ).width
            XCTAssertGreaterThan(prominentFallbackWidth, regularFallbackWidth)
            XCTAssertGreaterThan(destructiveFallbackWidth, regularFallbackWidth)

            let containerView = HStack(spacing: 8) {
                Button("Primary", action: {}).flareProminentGlassButton()
                Button("Secondary", action: {}).flareGlassButton()
                Button("Delete", role: .destructive, action: {}).flareDestructiveGlassButton()
                Text("12 / 48")
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .flareClearGlassSurface(in: Capsule(style: .continuous), interactive: false)
                Image(systemName: "gearshape")
                    .frame(width: 44, height: 44)
                    .flareGlassOverlaySurface()
            }
            .flareGlassContainer(spacing: 8)
            .environment(\.colorScheme, scheme)

            let containerSize = measuredSize(of: containerView, in: CGSize(width: 600, height: 120))
            XCTAssertGreaterThan(containerSize.width, 0)
            XCTAssertGreaterThan(containerSize.height, 0)
        }
    }

    func testFallbackStyleScalesWithControlSizeAndPreservesTouchTargets() {
        for variant in [FlareGlassButtonVariant.prominent, .regular, .destructive] {
            let miniSize = measuredSize(
                of: Button("Retry", action: {})
                    .buttonStyle(FlareLiquidGlassFallbackButtonStyle(variant: variant))
                    .controlSize(.mini)
            )
            let smallSize = measuredSize(
                of: Button("Retry", action: {})
                    .buttonStyle(FlareLiquidGlassFallbackButtonStyle(variant: variant))
                    .controlSize(.small)
            )
            let regularSize = measuredSize(
                of: Button("Retry", action: {})
                    .buttonStyle(FlareLiquidGlassFallbackButtonStyle(variant: variant))
                    .controlSize(.regular)
            )
            let largeSize = measuredSize(
                of: Button("Retry", action: {})
                    .buttonStyle(FlareLiquidGlassFallbackButtonStyle(variant: variant))
                    .controlSize(.large)
            )

            XCTAssertLessThanOrEqual(miniSize.height, smallSize.height)
            XCTAssertLessThanOrEqual(smallSize.height, regularSize.height)
            XCTAssertLessThanOrEqual(regularSize.height, largeSize.height)

            let rowActionSize = measuredSize(
                of: Button(action: {}) {
                    Text("Update")
                        .frame(minWidth: 32, minHeight: 32)
                }
                .buttonStyle(FlareLiquidGlassFallbackButtonStyle(variant: variant))
                .dynamicTypeSize(.small)
            )
            XCTAssertGreaterThanOrEqual(rowActionSize.width, 44)
            XCTAssertGreaterThanOrEqual(rowActionSize.height, 44)
        }
    }

    func testUIKitClearGlassConfigurationBadgesLowAlphaFallbackAndReduceTransparency() throws {
        for variant in [FlareGlassButtonVariant.prominent, .regular, .destructive] {
            let fallback = UIButton.Configuration.flareGlass(
                variant,
                reduceTransparency: false,
                supportsNativeLiquidGlass: false
            )
            XCTAssertEqual(fallback.cornerStyle, .capsule)
            XCTAssertTrue(fallback.background.visualEffect is UIBlurEffect)
            XCTAssertEqual(fallback.background.strokeWidth, 0.8, accuracy: 0.01)

            let fallbackAlpha = try XCTUnwrap(fallback.baseBackgroundColor).cgColor.alpha
            XCTAssertGreaterThanOrEqual(fallbackAlpha, 0.05)
            XCTAssertLessThanOrEqual(fallbackAlpha, 0.10)

            let transformedColor = fallback.background.resolvedBackgroundColor(for: .systemBlue)
            XCTAssertGreaterThanOrEqual(transformedColor.cgColor.alpha, 0.05)
            XCTAssertLessThanOrEqual(transformedColor.cgColor.alpha, 0.10)

            let reduced = UIButton.Configuration.flareGlass(
                variant,
                reduceTransparency: true,
                supportsNativeLiquidGlass: true
            )
            XCTAssertEqual(reduced.cornerStyle, .capsule)
            XCTAssertNil(reduced.background.visualEffect)
            XCTAssertNil(reduced.image)

            let native = UIButton.Configuration.flareGlass(
                variant,
                reduceTransparency: false,
                supportsNativeLiquidGlass: true
            )
            XCTAssertEqual(native.cornerStyle, .capsule)

            if #available(iOS 26.0, *) {
                let glassEffect = try XCTUnwrap(native.background.visualEffect as? UIGlassEffect)
                XCTAssertTrue(glassEffect.isInteractive)
                XCTAssertEqual(native.baseBackgroundColor, .clear)
                if variant == .destructive {
                    let redTint = try XCTUnwrap(glassEffect.tintColor)
                    XCTAssertEqual(redTint.cgColor.alpha, 0.10, accuracy: 0.02)
                } else {
                    XCTAssertNil(glassEffect.tintColor)
                }
            }

            switch variant {
            case .regular:
                XCTAssertNil(fallback.image)
                XCTAssertNil(native.image)
            case .prominent:
                XCTAssertNotNil(fallback.image)
                XCTAssertEqual(fallback.imagePlacement, .leading)
                XCTAssertNotNil(native.image)
                XCTAssertEqual(native.imagePlacement, .leading)
            case .destructive:
                XCTAssertNotNil(fallback.image)
                XCTAssertEqual(fallback.imagePlacement, .leading)
                XCTAssertEqual(fallback.baseForegroundColor, .systemRed)
                XCTAssertNotNil(native.image)
                XCTAssertEqual(native.imagePlacement, .leading)
                XCTAssertEqual(native.baseForegroundColor, .systemRed)

                // Reduced transparency preserves solid high-contrast destructive styling.
                XCTAssertEqual(reduced.baseBackgroundColor, .systemRed)
                XCTAssertEqual(reduced.baseForegroundColor, .white)
            }
        }

        let badgedIcon = UIImage.flareGlassBadgedIcon(
            UIImage(systemName: "eye"),
            variant: .prominent,
            diameter: 22
        )
        XCTAssertNotNil(badgedIcon)
        XCTAssertEqual(badgedIcon?.size.width ?? 0, 22, accuracy: 0.1)
        XCTAssertEqual(badgedIcon?.size.height ?? 0, 22, accuracy: 0.1)
    }

    func testUIButtonPressInteractionAppliesSpringMicroExpansionAndRespectsAccessibility() {
        let interactiveButton = UIButton(configuration: .flareGlass(.prominent))
        interactiveButton.applyFlareGlassPressInteraction(
            reduceTransparency: { false },
            reduceMotion: { false }
        )

        interactiveButton.isHighlighted = true
        interactiveButton.updateConfiguration()
        XCTAssertEqual(interactiveButton.transform.a, 1.04, accuracy: 0.001)
        XCTAssertEqual(interactiveButton.transform.d, 1.04, accuracy: 0.001)

        interactiveButton.isHighlighted = false
        interactiveButton.updateConfiguration()
        XCTAssertEqual(interactiveButton.transform, .identity)

        let reducedMotionButton = UIButton(configuration: .flareGlass(.regular))
        reducedMotionButton.applyFlareGlassPressInteraction(
            reduceTransparency: { false },
            reduceMotion: { true }
        )
        reducedMotionButton.isHighlighted = true
        reducedMotionButton.updateConfiguration()
        XCTAssertEqual(reducedMotionButton.transform, .identity)

        let reducedTransparencyButton = UIButton(configuration: .flareGlass(.prominent, reduceTransparency: true))
        reducedTransparencyButton.applyFlareGlassPressInteraction(
            reduceTransparency: { true },
            reduceMotion: { false }
        )
        reducedTransparencyButton.isHighlighted = true
        reducedTransparencyButton.updateConfiguration()
        XCTAssertEqual(reducedTransparencyButton.transform, .identity)
    }

    private func measuredSize<V: View>(
        of view: V,
        in proposed: CGSize = CGSize(width: 240, height: 120)
    ) -> CGSize {
        UIHostingController(rootView: view).sizeThatFits(in: proposed)
    }
}
