import CoreGraphics
import Foundation
import XCTest

final class FlareGlassPhysicsTests: XCTestCase {
    func testAnalyticSpringIsIndependentOfFrameRateAndSleepsAtRest() {
        for tuning in [FlareGlassSpring.press, FlareGlassSpring.hoverX, FlareGlassSpring.hoverY, FlareGlassSpring.dropletIn, FlareGlassSpring.pullFollow(90)] {
            var sixty = FlareGlassSpring()
            var oneTwenty = FlareGlassSpring()
            for _ in 0..<12 { _ = sixty.step(toward: 1, tuning: tuning, dt: 1.0 / 60) }
            for _ in 0..<24 { _ = oneTwenty.step(toward: 1, tuning: tuning, dt: 1.0 / 120) }
            XCTAssertEqual(sixty.value, oneTwenty.value, accuracy: 1e-12)
            XCTAssertEqual(sixty.velocity, oneTwenty.velocity, accuracy: 1e-12)
            for _ in 0..<1200 { _ = sixty.step(toward: 1, tuning: tuning, dt: 1.0 / 120) }
            XCTAssertFalse(sixty.step(toward: 1, tuning: tuning, dt: 1.0 / 60))
            XCTAssertEqual(sixty.value, 1)
            XCTAssertEqual(sixty.velocity, 0)
        }

        var engine = FlareGlassPhysics()
        XCTAssertFalse(engine.isActive)
        engine.press(at: .zero)
        XCTAssertTrue(engine.isActive)
        engine.advance(to: 0, size: CGSize(width: 90, height: 40))
        engine.release()
        engine.advance(to: 10, size: CGSize(width: 90, height: 40))
        XCTAssertFalse(engine.isActive)
        XCTAssertEqual(engine.pressSpring.value, 0)
    }

    func testWideCapsuleKeepsPullingAfterButtonPressLeavesItsBounds() {
        let size = CGSize(width: 160, height: 48)
        let origin = CGPoint(x: 80, y: 24)
        var physics = FlareGlassPhysics()
        physics.updatePress(pressed: true, touchAnchor: nil, size: size)
        physics.updatePress(pressed: false, touchAnchor: origin, size: size)
        physics.follow(CGPoint(x: 235, y: 24), size: size, pull: true)
        physics.advance(to: 0, size: size)
        physics.advance(to: 0.2, size: size)
        XCTAssertTrue(physics.held)
        XCTAssertGreaterThan(physics.geometry(size: size, hasDrop: false, reduced: false, reversed: false).translation.x, 5)

        physics.updatePress(pressed: false, touchAnchor: nil, size: size)
        XCTAssertFalse(physics.held)
        physics.advance(to: 10, size: size)
        XCTAssertEqual(physics.geometry(size: size, hasDrop: false, reduced: false, reversed: false).translation, .zero)
    }

    func testPullAndCircularCapsuleEndcaps() {
        let size = CGSize(width: 100, height: 40)
        XCTAssertEqual(FlareGlassPhysics.rubberBand(-8, limit: 7), -FlareGlassPhysics.rubberBand(8, limit: 7))
        XCTAssertLessThan(FlareGlassPhysics.rubberBand(1000, limit: 7), 7)
        XCTAssertEqual(FlareGlassPhysics.pullTarget(at: CGPoint(x: 70, y: 20), anchor: .zero, size: size), .zero)
        let stretch = FlareGlassPhysics.stretch(size: size, pull: CGPoint(x: 8, y: 0), velocity: .zero)
        XCTAssertGreaterThan(stretch.width, 1)
        XCTAssertEqual(stretch.width * stretch.height * stretch.height, 1, accuracy: 1e-12)
        let lens = FlareGlassLens(center: .zero, half: CGSize(width: 50 * stretch.width, height: 20 * stretch.height))
        XCTAssertEqual(lens.radius, lens.half.height)
        XCTAssertEqual(lens.distance(to: CGPoint(x: lens.half.width, y: 0)), 0, accuracy: 1e-12)
    }

    func testCohesionLimitsAndLight() {
        XCTAssertEqual(FlareGlassPhysics.cohesion(gap: 6, height: 40), 0)
        XCTAssertEqual(FlareGlassPhysics.cohesion(gap: 2.5, height: 40), 6)
        XCTAssertTrue((0..<6).contains(FlareGlassPhysics.cohesion(gap: 4, height: 40)))
        XCTAssertEqual(FlareGlassPhysics.transmittedLight(gap: 2, height: 40), 0.07 * exp(-0.1), accuracy: 1e-12)
    }

    func testDropletPassesThroughABridgeAndReturnsToASeparateCircle() {
        let size = CGSize(width: 160, height: 40)
        var engine = FlareGlassPhysics(apart: true)
        func geometry() -> FlareGlassPhysics.Geometry {
            engine.geometry(size: size, hasDrop: true, reduced: false, reversed: false)
        }
        let initial = geometry()
        let bodyEdge = initial.lens.center.x + initial.lens.half.width
        let dropletEdge = initial.dropCenter.x - initial.dropRadius
        XCTAssertEqual(initial.dropRadius, 20)
        XCTAssertEqual(dropletEdge - bodyEdge, 10, accuracy: 1e-12)
        engine.press(at: CGPoint(x: 15, y: 15))
        for step in 0..<10 { engine.advance(to: Double(step) / 60, size: size) }
        XCTAssertGreaterThan(geometry().dropBridge, 0)
        engine.separate(false)
        engine.release()
        engine.advance(to: 10, size: size)
        XCTAssertEqual(geometry().dropRadius, 0)
        XCTAssertFalse(engine.isActive)
        engine.separate(true)
        engine.advance(to: 11, size: size)
        engine.advance(to: 21, size: size)
        XCTAssertEqual(geometry().dropRadius, 20)
        XCTAssertFalse(engine.isActive)
    }

    func testActionTransitionRejectsStaleCompletionsAndSplitsAfterError() throws {
        var state = FlareGlassActionState()
        XCTAssertTrue(state.isApart)
        let first = try XCTUnwrap(state.begin())
        XCTAssertEqual(state.phase, .pending)
        XCTAssertFalse(state.isApart)
        XCTAssertNil(state.begin())
        XCTAssertTrue(state.finish(first, succeeded: true))
        XCTAssertEqual(state.phase, .success)
        state.reset()
        let second = try XCTUnwrap(state.begin())
        XCTAssertFalse(state.finish(first, succeeded: true))
        XCTAssertTrue(state.finish(second, succeeded: false))
        XCTAssertEqual(state.phase, .error)
        XCTAssertTrue(state.isApart)
        XCTAssertNotNil(state.begin())
    }

    func testSwapKeepsExtendedGraphemeClusters() {
        XCTAssertEqual(flareGlassCharacters("中👩‍👩‍👧‍👦e\u{301}🇯🇵"), ["中", "👩‍👩‍👧‍👦", "e\u{301}", "🇯🇵"])
    }
}
