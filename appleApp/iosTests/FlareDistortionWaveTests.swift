import CoreGraphics
import Foundation
import XCTest

final class FlareDistortionWaveTests: XCTestCase {
    func testVerticalPresetMatchesLibrariesDevParameters() {
        let style = FlareDistortionWaveStyle.vertical
        XCTAssertEqual(style.type, .vertical)
        XCTAssertEqual(style.anticipation, 0.5, accuracy: 1e-6)
        XCTAssertEqual(style.travel, 2.28, accuracy: 1e-6)
        XCTAssertEqual(style.linger, -0.35, accuracy: 1e-6)
        XCTAssertEqual(style.rimFade, 3.03, accuracy: 1e-6)
        XCTAssertEqual(style.hairlineLinger, 0.47, accuracy: 1e-6)
        XCTAssertEqual(style.hairlineFade, 3.0, accuracy: 1e-6)
        XCTAssertEqual(style.duration, 3.62, accuracy: 1e-6)
        XCTAssertEqual(style.amplitude, 34.0, accuracy: 1e-6)
        XCTAssertEqual(style.lensWidth, 150.0, accuracy: 1e-6)
        XCTAssertEqual(style.aberration, 0.78, accuracy: 1e-6)
        XCTAssertEqual(style.blur, 18.0, accuracy: 1e-6)
        XCTAssertEqual(style.particleCount, 64)
        XCTAssertEqual(style.bandPalette.count, 27)
    }

    func testLightSurfaceAdaptationScalesOpacitiesBlurAndPalette() {
        let dark = FlareDistortionWaveStyle.vertical
        let light = dark.light()
        XCTAssertEqual(light.palette, .lightColorful)
        XCTAssertEqual(light.strength, dark.strength * 0.6, accuracy: 1e-6)
        XCTAssertEqual(light.rimStrength, dark.rimStrength * 0.6, accuracy: 1e-6)
        XCTAssertEqual(light.hairlineOpacity, dark.hairlineOpacity * 0.6, accuracy: 1e-6)
        XCTAssertEqual(light.gatherGlow, dark.gatherGlow * 0.6, accuracy: 1e-6)
        XCTAssertEqual(light.blur, dark.blur * 0.35, accuracy: 1e-6)
        XCTAssertEqual(light.blurBehind, dark.blurBehind * 0.5, accuracy: 1e-6)
    }

    func testWaveFrontProgressesFromAnticipationToTravelAndClear() {
        let style = FlareDistortionWaveStyle.vertical
        let size = CGSize(width: 393, height: 852)
        let source = flareDefaultDistortionWaveSource(type: .vertical, in: size)

        let anticipation = FlareDistortionWaveFront(progress: 0.08, source: source, size: size, style: style)
        XCTAssertFalse(anticipation.launched)
        XCTAssertGreaterThan(anticipation.gravity, 0)
        XCTAssertEqual(anticipation.energy, 0, accuracy: 1e-6)

        let midTravel = FlareDistortionWaveFront(progress: 0.25, source: source, size: size, style: style)
        XCTAssertTrue(midTravel.launched)
        XCTAssertGreaterThan(midTravel.energy, 0.1)
        XCTAssertGreaterThan(midTravel.glow, 0.1)
        XCTAssertGreaterThan(midTravel.squash, 1.0)
        XCTAssertEqual(midTravel.packed.count, 19)

        let settled = FlareDistortionWaveFront(progress: 0.95, source: source, size: size, style: style)
        XCTAssertTrue(settled.hasCleared)
        XCTAssertEqual(settled.energy, 0, accuracy: 1e-6)
        XCTAssertEqual(settled.glow, 0, accuracy: 1e-6)
    }

    func testRimLumpsAndParticlesAreDeterministic() {
        let style = FlareDistortionWaveStyle.vertical
        let size = CGSize(width: 393, height: 852)
        let lumpsA = FlareDistortionWaveRim.lumps(time: 1.2, size: size, cornerRadius: 55, pulse: 0.6)
        let lumpsB = FlareDistortionWaveRim.lumps(time: 1.2, size: size, cornerRadius: 55, pulse: 0.6)
        XCTAssertEqual(lumpsA.count, 21)
        XCTAssertEqual(lumpsA, lumpsB)

        let source = flareDefaultDistortionWaveSource(type: .vertical, in: size)
        let front = FlareDistortionWaveFront(progress: 0.22, source: source, size: size, style: style)
        let pA = FlareDistortionWaveParticle(index: 7, style: style)
        let pB = FlareDistortionWaveParticle(index: 7, style: style)
        XCTAssertEqual(pA.opacity(on: front), pB.opacity(on: front), accuracy: 1e-6)
        XCTAssertEqual(pA.point(on: front, source: source), pB.point(on: front, source: source))
    }
}
