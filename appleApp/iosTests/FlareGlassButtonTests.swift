import SwiftUI
import UIKit
import XCTest

@MainActor
final class FlareGlassButtonTests: XCTestCase {
    func testPolicyResolvesRenderModesAcrossAvailabilityAndReduceTransparency() {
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
    }

    func testSwiftUIButtonModifiersAndContainerRenderAcrossModesAndColorSchemes() {
        let variants: [FlareGlassButtonVariant] = [.prominent, .regular, .destructive]
        let schemes: [ColorScheme] = [.light, .dark]

        for scheme in schemes {
            for reduceTransparency in [false, true] {
                for supportsNative in [true, false] {
                    for variant in variants {
                        for disabled in [false, true] {
                            let view = Button("Action", action: {})
                                .modifier(
                                    FlareGlassButtonModifier(
                                        variant: variant,
                                        reduceTransparencyOverride: reduceTransparency,
                                        supportsNativeLiquidGlassOverride: supportsNative
                                    )
                                )
                                .disabled(disabled)
                                .environment(\.colorScheme, scheme)

                            let size = measuredSize(of: view)
                            XCTAssertGreaterThan(size.width, 0)
                            XCTAssertGreaterThan(size.height, 0)
                        }
                    }
                }
            }

            let containerView = HStack(spacing: 8) {
                Button("Primary", action: {}).flareProminentGlassButton()
                Button("Secondary", action: {}).flareGlassButton()
                Button("Delete", role: .destructive, action: {}).flareDestructiveGlassButton()
            }
            .flareGlassContainer()
            .environment(\.colorScheme, scheme)

            let containerSize = measuredSize(of: containerView, in: CGSize(width: 400, height: 120))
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

    func testUIKitGlassButtonConfigurationRespectsVariantsAndReduceTransparency() {
        for variant in [FlareGlassButtonVariant.prominent, .regular, .destructive] {
            let fallback = UIButton.Configuration.flareGlass(
                variant,
                reduceTransparency: false,
                supportsNativeLiquidGlass: false
            )
            XCTAssertEqual(fallback.cornerStyle, .capsule)
            XCTAssertTrue(fallback.background.visualEffect is UIBlurEffect)
            XCTAssertEqual(fallback.background.strokeWidth, 0.6, accuracy: 0.01)

            let reduced = UIButton.Configuration.flareGlass(
                variant,
                reduceTransparency: true,
                supportsNativeLiquidGlass: true
            )
            XCTAssertEqual(reduced.cornerStyle, .capsule)
            XCTAssertNil(reduced.background.visualEffect)

            let native = UIButton.Configuration.flareGlass(
                variant,
                reduceTransparency: false,
                supportsNativeLiquidGlass: true
            )
            XCTAssertEqual(native.cornerStyle, .capsule)

            if variant == .destructive {
                XCTAssertEqual(fallback.baseBackgroundColor, .systemRed)
                XCTAssertEqual(fallback.baseForegroundColor, .white)
                XCTAssertEqual(reduced.baseBackgroundColor, .systemRed)
                XCTAssertEqual(reduced.baseForegroundColor, .white)
                XCTAssertEqual(native.baseBackgroundColor, .systemRed)
                XCTAssertEqual(native.baseForegroundColor, .white)
            }
        }
    }

    private func measuredSize<V: View>(
        of view: V,
        in proposed: CGSize = CGSize(width: 240, height: 120)
    ) -> CGSize {
        UIHostingController(rootView: view).sizeThatFits(in: proposed)
    }
}
