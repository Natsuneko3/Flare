import CoreGraphics
import Foundation

// Physics adapted from bilalgursen/liquid-glass (MIT); see the resource notice.
nonisolated public struct FlareGlassSpring: Sendable {
    public struct Tuning: Sendable {
        let omega: Double
        let zeta: Double
    }

    public var value: Double
    public var velocity = 0.0

    public init(_ value: Double = 0) { self.value = value }

    public static let press = Tuning(omega: 16, zeta: 0.60)
    static let hoverX = Tuning(omega: 17, zeta: 0.42)
    static let hoverY = Tuning(omega: 12, zeta: 0.34)
    static let dropletOut = Tuning(omega: 5, zeta: 0.72)
    static let dropletIn = Tuning(omega: 13, zeta: 0.70)
    static let pullRelease = Tuning(omega: 2 * .pi / 0.50, zeta: 0.58)
    static let lightRise = Tuning(omega: 2 * .pi / 0.24, zeta: 0.80)
    static let lightFade = Tuning(omega: 2 * .pi / 0.42, zeta: 1)

    static func pullFollow(_ longerSide: Double) -> Tuning {
        Tuning(omega: 2 * .pi / (0.18 + 5e-4 * longerSide), zeta: 1)
    }

    @discardableResult
    public mutating func step(toward target: Double, tuning: Tuning, dt: Double) -> Bool {
        let d = value - target
        let (omega, zeta) = (tuning.omega, tuning.zeta)
        if zeta > 0.9995 {
            let b = velocity + omega * d
            let e = exp(-omega * dt)
            value = target + (d + b * dt) * e
            velocity = (velocity - omega * b * dt) * e
        } else {
            let wd = omega * sqrt(1 - zeta * zeta)
            let b = (velocity + zeta * omega * d) / wd
            let e = exp(-zeta * omega * dt)
            let c = cos(wd * dt), s = sin(wd * dt)
            let u = (d * c + b * s) * e
            value = target + u
            velocity = e * wd * (b * c - d * s) - zeta * omega * u
        }
        let scale = max(1, abs(target))
        if abs(value - target) < 5e-4 * scale && abs(velocity) < 0.005 * scale {
            value = target
            velocity = 0
            return false
        }
        return true
    }
}

nonisolated struct FlareGlassLens: Equatable, Sendable {
    var center: CGPoint
    var half: CGSize
    var radius: CGFloat { min(half.width, half.height) }

    func distance(to point: CGPoint) -> CGFloat {
        let x = abs(point.x - center.x) - half.width + radius
        let y = abs(point.y - center.y) - half.height + radius
        return hypot(max(x, 0), max(y, 0)) + min(max(x, y), 0) - radius
    }
}

nonisolated struct FlareGlassPhysics: Sendable {
    struct Flash: Sendable {
        let point: CGPoint
        var age: Double = 0
        var energy = FlareGlassSpring()
        var spread = FlareGlassSpring()

        mutating func advance(_ dt: Double, held: Bool) -> Bool {
            let hold = held ? dt : min(dt, max(0, 0.2 - age))
            age += dt
            let rising = hold > 0 && energy.step(toward: 3.55, tuning: .init(omega: 60, zeta: 1), dt: hold)
            let fading = !held && age >= 0.2
            let decaying = fading && energy.step(toward: 0, tuning: .init(omega: 5.5, zeta: 1), dt: dt - hold)
            let widening = spread.step(toward: 1, tuning: .init(omega: 5, zeta: 1), dt: dt)
            return age < 0.2 || rising || decaying || (widening && energy.value > 0.004)
        }
    }

    private(set) var isActive = false
    private var lastTime: Double?
    private(set) var held = false
    private var hasTouchAnchor = false
    private(set) var hovering = false
    private var apart: Bool
    private var pulseRemaining = 0.0
    private(set) var anchor = CGPoint.zero
    private(set) var pointer = CGPoint.zero
    private var pullTarget = CGPoint.zero
    private(set) var pressSpring = FlareGlassSpring()
    private var hoverX = FlareGlassSpring()
    private var hoverY = FlareGlassSpring()
    private var pullX = FlareGlassSpring()
    private var pullY = FlareGlassSpring()
    private var drop: FlareGlassSpring
    private(set) var light = FlareGlassSpring()
    private(set) var flashes: [Flash] = []

    init(apart: Bool = false) {
        self.apart = apart
        drop = FlareGlassSpring(apart ? 1 : 0)
    }

    mutating func press(at point: CGPoint, replacingCenter: Bool = false) {
        if held {
            guard replacingCenter, !hasTouchAnchor else { return }
            if flashes.last?.point == anchor { flashes.removeLast() }
        }
        held = true
        hasTouchAnchor = replacingCenter
        anchor = point
        pointer = point
        flash(at: point)
    }

    mutating func updatePress(pressed: Bool, touchAnchor: CGPoint?, size: CGSize) {
        if let touchAnchor { press(at: touchAnchor, replacingCenter: true) }
        else if pressed { press(at: CGPoint(x: size.width / 2, y: size.height / 2)) }
        else { release() }
    }

    mutating func follow(_ point: CGPoint, size: CGSize, pull: Bool) {
        pointer = point
        if pull { pullTarget = Self.pullTarget(at: point, anchor: anchor, size: size) }
        isActive = true
    }

    mutating func release() {
        guard held else { return }
        held = false
        pullTarget = .zero
        isActive = true
    }

    mutating func hover(_ hovering: Bool, at point: CGPoint? = nil) {
        if let point, !held { pointer = point }
        guard self.hovering != hovering else { return }
        self.hovering = hovering
        isActive = true
    }

    mutating func separate(_ apart: Bool) {
        guard self.apart != apart else { return }
        self.apart = apart
        isActive = true
    }

    mutating func pulse(at point: CGPoint, entrance: Double) {
        pulseRemaining = max(entrance, 0.54) + 0.6
        hoverX.velocity += 24
        hoverY.velocity += 20
        flash(at: point)
    }

    private mutating func flash(at point: CGPoint) {
        if flashes.count == 3 { flashes.removeFirst() }
        flashes.append(Flash(point: point))
        isActive = true
    }

    mutating func advance(to time: Double, size: CGSize) {
        guard isActive else { return }
        let dt = max(0, time - (lastTime ?? time - 1.0 / 60))
        lastTime = time
        pulseRemaining = max(0, pulseRemaining - dt)
        let pulsing = pulseRemaining > 0
        let swell = hovering || pulsing
        let press = held || pulsing ? 1.0 : (swell ? 0.5 : 0)
        let pull = held ? FlareGlassSpring.pullFollow(max(size.width, size.height)) : FlareGlassSpring.pullRelease
        let moving = [
            pressSpring.step(toward: press, tuning: FlareGlassSpring.press, dt: dt),
            hoverX.step(toward: swell ? 1 : 0, tuning: FlareGlassSpring.hoverX, dt: dt),
            hoverY.step(toward: swell ? 1 : 0, tuning: FlareGlassSpring.hoverY, dt: dt),
            pullX.step(toward: pullTarget.x, tuning: pull, dt: dt),
            pullY.step(toward: pullTarget.y, tuning: pull, dt: dt),
            drop.step(toward: apart && !held ? 1 : 0, tuning: apart && !held ? FlareGlassSpring.dropletOut : FlareGlassSpring.dropletIn, dt: dt),
            light.step(toward: held ? 1 : 0, tuning: held ? FlareGlassSpring.lightRise : FlareGlassSpring.lightFade, dt: dt),
        ]
        let heldFlash = held ? flashes.indices.last : nil
        var changingGlow = false
        flashes = flashes.enumerated().compactMap { index, flash in
            var flash = flash
            let lit = index == heldFlash
            let changing = flash.advance(dt, held: lit)
            changingGlow = changingGlow || changing
            return lit || changing ? flash : nil
        }
        isActive = pulsing || changingGlow || moving.contains(true)
        if !isActive { lastTime = nil }
    }

    struct Geometry: Sendable {
        let lens: FlareGlassLens
        let dropCenter: CGPoint
        let dropRadius: CGFloat
        let dropBridge: CGFloat
        let separation: CGFloat
        let labelScale: CGSize
        let translation: CGPoint
    }

    func geometry(size: CGSize, hasDrop: Bool, reduced: Bool, reversed: Bool) -> Geometry {
        let w = max(1, size.width), h = max(1, size.height)
        let p = reduced ? 0 : min(1.15, max(-0.12, pressSpring.value))
        let k = 1 + min(0.08, 12 / w) * p
        let xGrowth = reduced ? 0 : hoverX.value
        let yGrowth = reduced ? 0 : hoverY.value
        let grow = h * 0.08
        let pull = reduced ? .zero : CGPoint(x: pullX.value, y: pullY.value)
        let stretch = Self.stretch(size: size, pull: pull, velocity: reduced ? .zero : CGPoint(x: pullX.velocity, y: pullY.velocity))
        let t = hasDrop ? (reduced ? (apart ? 1.0 : 0) : min(1.06, max(0, drop.value))) : 0
        let extensionWidth = h * 1.25 * t
        let sign = reversed ? -1.0 : 1.0
        let center = CGPoint(x: w / 2 + pull.x, y: h / 2 + pull.y)
        let hx = max(1, ((w / 2 - extensionWidth / 2) * k + grow * xGrowth) * stretch.width)
        let hy = max(1, (h / 2 * k + grow * yGrowth) * stretch.height)
        let fx = ((w / 2 - h / 2) * k + grow * (xGrowth - yGrowth)) * stretch.width
        let widthShift = extensionWidth / 2 * k * stretch.width * sign
        let bridge = h * 0.34 * stretch.height * flareGlassSmooth(0, 0.15, t) * (1 - flareGlassSmooth(0.8, 1, t))
        let dip = hypot(hy, abs(widthShift)) - hy
        let cap = min(bridge, 4 * dip)
        let closing = 1 - flareGlassSmooth(0.15, 0.5, t)
        return Geometry(
            lens: FlareGlassLens(center: CGPoint(x: center.x - widthShift, y: center.y), half: CGSize(width: hx, height: hy)),
            dropCenter: CGPoint(x: center.x + sign * fx, y: center.y),
            dropRadius: t > 0.001 ? hy : 0,
            dropBridge: bridge + (cap - bridge) * closing,
            separation: min(t, 1),
            labelScale: CGSize(width: 1 + (k - 1) * 0.35 + xGrowth * 0.08 * h / w, height: 1 + (k - 1) * 0.35 + yGrowth * 0.08),
            translation: pull
        )
    }

    static func rubberBand(_ offset: CGFloat, limit: CGFloat) -> CGFloat {
        guard limit > 0 else { return 0 }
        return (offset < 0 ? -limit : limit) * (1 - 1 / (abs(offset) * 0.55 / limit + 1))
    }

    static func pullTarget(at point: CGPoint, anchor: CGPoint, size: CGSize) -> CGPoint {
        let side = max(size.width, size.height)
        if side <= 72 {
            let limit = 4 + 0.15 * side
            return CGPoint(x: rubberBand(point.x - anchor.x, limit: limit), y: rubberBand(point.y - anchor.y, limit: limit))
        }
        let limit = min(10, 3 + 0.04 * side)
        return CGPoint(
            x: rubberBand(point.x - min(max(0, point.x), size.width), limit: limit),
            y: rubberBand(point.y - min(max(0, point.y), size.height), limit: limit)
        )
    }

    static func stretch(size: CGSize, pull: CGPoint, velocity: CGPoint) -> CGSize {
        let most = max(size.width, size.height) <= 72 ? 0.20 : 0.12
        let kx = min(most, 0.5 * abs(pull.x) / max(1, size.width) + 7e-5 * abs(velocity.x))
        let ky = min(most, 0.5 * abs(pull.y) / max(1, size.height) + 7e-5 * abs(velocity.y))
        return CGSize(width: (1 + kx) / sqrt(1 + ky), height: (1 + ky) / sqrt(1 + kx))
    }

    static func cohesion(gap: CGFloat, height: CGFloat) -> CGFloat {
        let reach = min(6, 1.2 * height)
        guard reach > 0 else { return 0 }
        return reach * (1 - flareGlassSmooth(reach / 2, reach, gap))
    }

    static func transmittedLight(gap: CGFloat, height: CGFloat) -> CGFloat {
        guard cohesion(gap: gap, height: height) > 0 else { return 0 }
        return 0.07 * exp(-max(0, gap) / max(1, height / 2))
    }
}

nonisolated func flareGlassSmooth(_ lower: CGFloat, _ upper: CGFloat, _ value: CGFloat) -> CGFloat {
    let t = min(1, max(0, (value - lower) / (upper - lower)))
    return t * t * (3 - 2 * t)
}

nonisolated struct FlareGlassActionState: Sendable {
    enum Phase: Equatable, Sendable { case idle, pending, success, error }
    private(set) var phase = Phase.idle
    private(set) var generation = 0
    var isApart: Bool { phase == .idle || phase == .error }

    mutating func begin() -> Int? {
        guard isApart else { return nil }
        generation &+= 1
        phase = .pending
        return generation
    }

    mutating func finish(_ run: Int, succeeded: Bool) -> Bool {
        guard run == generation, phase == .pending else { return false }
        phase = succeeded ? .success : .error
        return true
    }

    mutating func reset() {
        generation &+= 1
        phase = .idle
    }
}

nonisolated func flareGlassCharacters(_ text: String) -> [String] { text.map(String.init) }
