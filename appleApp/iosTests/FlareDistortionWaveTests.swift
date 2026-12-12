import CoreGraphics
import Foundation
import SwiftUI
import XCTest

final class FlareDistortionWaveTests: XCTestCase {
    func testVerticalAndVerticalDownPresetsMatchLibrariesDevShowcaseParameters() {
        let up = FlareDistortionWaveStyle.vertical
        XCTAssertEqual(up.type, .vertical)
        XCTAssertEqual(up.anticipation, 0.45, accuracy: 1e-6)
        XCTAssertEqual(up.duration, 3.65, accuracy: 1e-6)
        XCTAssertEqual(up.palette, .colorful)
        XCTAssertEqual(up.bandPalette.count, 27)

        let down = FlareDistortionWaveStyle.verticalDown
        XCTAssertEqual(down.type, .verticalDown)
        XCTAssertEqual(down.anticipation, 0.24, accuracy: 1e-6)
        XCTAssertEqual(down.inhale, 48.0, accuracy: 1e-6)
        XCTAssertEqual(down.travel, 2.36, accuracy: 1e-6)
        XCTAssertEqual(down.linger, 0.92, accuracy: 1e-6)
        XCTAssertEqual(down.rimFade, 2.45, accuracy: 1e-6)
        XCTAssertEqual(down.hairlineLinger, 0.46, accuracy: 1e-6)
        XCTAssertEqual(down.hairlineFade, 2.55, accuracy: 1e-6)
        XCTAssertEqual(down.duration, 4.17, accuracy: 1e-6)
        XCTAssertEqual(down.amplitude, 38.0, accuracy: 1e-6)
        XCTAssertEqual(down.lensWidth, 162.0, accuracy: 1e-6)
        XCTAssertEqual(down.aberration, 0.84, accuracy: 1e-6)
        XCTAssertEqual(down.swell, 48.0, accuracy: 1e-6)
        XCTAssertEqual(down.blur, 26.0, accuracy: 1e-6)
        XCTAssertEqual(down.blurAhead, 105.0, accuracy: 1e-6)
        XCTAssertEqual(down.blurBehind, 340.0, accuracy: 1e-6)
        XCTAssertEqual(down.rimWidth, 22.0, accuracy: 1e-6)
        XCTAssertEqual(down.rimUnevenness, 1.55, accuracy: 1e-6)
        XCTAssertEqual(down.rimSoftness, 420.0, accuracy: 1e-6)
        XCTAssertEqual(down.particleCount, 72)
        XCTAssertEqual(down.palette, .colorful)
    }

    func testLightSurfaceAdaptationAndDarkShowcaseDefault() {
        XCTAssertFalse(FlareDistortionWaveAppearance.dark.isLight(in: .light))
        XCTAssertTrue(FlareDistortionWaveAppearance.automatic.isLight(in: .light))
        let dark = FlareDistortionWaveStyle.verticalDown
        let light = dark.light()
        XCTAssertEqual(light.palette, .lightColorful)
        XCTAssertEqual(light.strength, dark.strength * 0.6, accuracy: 1e-6)
        XCTAssertEqual(light.rimStrength, dark.rimStrength * 0.6, accuracy: 1e-6)
        XCTAssertEqual(light.hairlineOpacity, dark.hairlineOpacity * 0.6, accuracy: 1e-6)
        XCTAssertEqual(light.gatherGlow, dark.gatherGlow * 0.6, accuracy: 1e-6)
        XCTAssertEqual(light.blur, dark.blur * 0.35, accuracy: 1e-6)
        XCTAssertEqual(light.blurBehind, dark.blurBehind * 0.5, accuracy: 1e-6)
    }

    func testVerticalDownLocksOriginToLoadingIconAndSweepsTopToBottomWithWideParticles() {
        let style = FlareDistortionWaveStyle.verticalDown
        let size = CGSize(width: 393, height: 852)
        let loadingIconRect = CGRect(x: 196.5 - 22, y: 118 - 22, width: 44, height: 44)

        let anticipation = FlareDistortionWaveFront(
            progress: 0.04,
            source: loadingIconRect,
            size: size,
            style: style
        )
        XCTAssertFalse(anticipation.launched)
        XCTAssertTrue(anticipation.downward)
        XCTAssertEqual(anticipation.origin.x, Double(loadingIconRect.midX), accuracy: 1e-6)
        XCTAssertEqual(anticipation.origin.y, Double(loadingIconRect.midY), accuracy: 1e-6)
        XCTAssertGreaterThan(anticipation.gravity, 0)

        let midTravel = FlareDistortionWaveFront(
            progress: 0.22,
            source: loadingIconRect,
            size: size,
            style: style
        )
        XCTAssertTrue(midTravel.launched)
        XCTAssertEqual(midTravel.origin.x, Double(loadingIconRect.midX), accuracy: 1e-6)
        XCTAssertEqual(midTravel.origin.y, Double(loadingIconRect.midY), accuracy: 1e-6)
        XCTAssertGreaterThan(midTravel.tilt, 3.18)
        XCTAssertGreaterThan(midTravel.squash, 1.08)
        XCTAssertLessThan(midTravel.squash, 1.28)
        XCTAssertGreaterThan(midTravel.swell, 35.0)
        XCTAssertGreaterThan(midTravel.energy, 0.75)
        XCTAssertGreaterThan(midTravel.glow, 0.75)
        XCTAssertEqual(midTravel.packed.count, 19)

        let particles = (0..<style.particleCount).map {
            FlareDistortionWaveParticle(index: $0, style: style)
        }
        var minX = Double.greatestFiniteMagnitude
        var maxX = -Double.greatestFiniteMagnitude
        var downwardCount = 0
        for particle in particles {
            let p = particle.point(on: midTravel, source: loadingIconRect)
            minX = min(minX, Double(p.x))
            maxX = max(maxX, Double(p.x))
            if p.y > loadingIconRect.midY {
                downwardCount += 1
            }
        }
        XCTAssertGreaterThan(maxX - minX, 140.0)
        XCTAssertGreaterThan(downwardCount, 50)

        let residueStage = FlareDistortionWaveFront(
            progress: 0.56,
            source: loadingIconRect,
            size: size,
            style: style
        )
        XCTAssertEqual(residueStage.energy, 0, accuracy: 1e-6)
        XCTAssertEqual(residueStage.glow, 0, accuracy: 1e-6)
        XCTAssertGreaterThan(residueStage.rim, 0.85)

        let settled = FlareDistortionWaveFront(
            progress: 0.97,
            source: loadingIconRect,
            size: size,
            style: style
        )
        XCTAssertTrue(settled.hasCleared)
        XCTAssertEqual(settled.energy, 0, accuracy: 1e-6)
        XCTAssertEqual(settled.glow, 0, accuracy: 1e-6)
        XCTAssertLessThan(settled.rim, 0.08)
    }

    func testRimLumpsAndParticlesAreDeterministic() {
        let style = FlareDistortionWaveStyle.verticalDown
        let size = CGSize(width: 393, height: 852)
        let lumpsA = FlareDistortionWaveRim.lumps(time: 1.2, size: size, cornerRadius: 55, pulse: 0.65)
        let lumpsB = FlareDistortionWaveRim.lumps(time: 1.2, size: size, cornerRadius: 55, pulse: 0.65)
        XCTAssertEqual(lumpsA.count, 21)
        XCTAssertEqual(lumpsA, lumpsB)

        let source = flareDefaultDistortionWaveSource(type: .verticalDown, in: size)
        let front = FlareDistortionWaveFront(progress: 0.24, source: source, size: size, style: style)
        let pA = FlareDistortionWaveParticle(index: 7, style: style)
        let pB = FlareDistortionWaveParticle(index: 7, style: style)
        XCTAssertEqual(pA.opacity(on: front), pB.opacity(on: front), accuracy: 1e-6)
        XCTAssertEqual(pA.point(on: front, source: source), pB.point(on: front, source: source))
    }

    func testCenterShowcaseAndHorizontalHaveOrganicDispersionAndPostWaveRimResidue() {
        let size = CGSize(width: 393, height: 852)
        let center = FlareDistortionWaveStyle.centerShowcase
        XCTAssertEqual(center.type, .center)
        XCTAssertEqual(center.palette, .colorful)
        XCTAssertFalse(center.holdSource)
        XCTAssertGreaterThan(center.aberration, 0.75)
        XCTAssertGreaterThanOrEqual(center.swell, 30.0)
        XCTAssertGreaterThan(center.rimUnevenness, 1.2)
        XCTAssertGreaterThan(center.duration, 3.5)

        let centerSource = flareDefaultDistortionWaveSource(type: center.type, in: size)
        let midCenter = FlareDistortionWaveFront(progress: 0.20, source: centerSource, size: size, style: center)
        XCTAssertTrue(midCenter.launched)
        XCTAssertEqual(midCenter.hold, 0.0, accuracy: 1e-6)
        XCTAssertGreaterThan(midCenter.energy, 0.6)
        XCTAssertGreaterThan(midCenter.glow, 0.6)
        XCTAssertEqual(midCenter.packed(virtualScale: 1.0).count, 20)

        let residueCenter = FlareDistortionWaveFront(progress: 0.58, source: centerSource, size: size, style: center)
        XCTAssertEqual(residueCenter.energy, 0.0, accuracy: 1e-6)
        XCTAssertEqual(residueCenter.glow, 0.0, accuracy: 1e-6)
        XCTAssertGreaterThan(residueCenter.rim, 0.85)

        let horizontal = FlareDistortionWaveStyle.horizontal
        XCTAssertEqual(horizontal.type, .horizontal)
        XCTAssertGreaterThan(horizontal.aberration, 0.75)
        XCTAssertGreaterThanOrEqual(horizontal.swell, 28.0)
        XCTAssertGreaterThan(horizontal.duration, 3.5)
        let horizSource = flareDefaultDistortionWaveSource(type: horizontal.type, in: size)
        let residueHoriz = FlareDistortionWaveFront(progress: 0.58, source: horizSource, size: size, style: horizontal)
        XCTAssertEqual(residueHoriz.energy, 0.0, accuracy: 1e-6)
        XCTAssertGreaterThan(residueHoriz.rim, 0.85)

        XCTAssertEqual(flareDistortionWaveVirtualScale(for: size), 1.0, accuracy: 0.001)
        XCTAssertEqual(flareDistortionWaveVirtualScale(for: CGSize(width: 320, height: 100)), 0.6, accuracy: 0.001)
    }
}
