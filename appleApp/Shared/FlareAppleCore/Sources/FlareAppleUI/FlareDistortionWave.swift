import CoreGraphics
import Foundation
import Metal
import Observation
import SwiftUI
#if os(iOS)
import UIKit
#endif
#if canImport(FlareAppleCore)
import FlareAppleCore
#endif

/*
 * Distortion Waves optical and motion design ported 1:1 from Jakub Antalik's
 * Libraries.dev (DistortionWavesKit / packages/distortion-waves), MIT License.
 * Copyright (c) 2026 Jakub Antalik.
 */

nonisolated public enum FlareDistortionWaveType: String, CaseIterable, Equatable, Sendable {
    case vertical
    case verticalDown
    case horizontal
    case center
}

nonisolated public enum FlareDistortionWaveAppearance: String, CaseIterable, Equatable, Sendable {
    case automatic
    case light
    case dark

    public func isLight(in colorScheme: ColorScheme) -> Bool {
        switch self {
        case .automatic: colorScheme == .light
        case .light: true
        case .dark: false
        }
    }
}

nonisolated public struct FlareDistortionWaveColor: Equatable, Sendable {
    public var r: Double
    public var g: Double
    public var b: Double

    public init(_ r: Double, _ g: Double, _ b: Double) {
        self.r = r
        self.g = g
        self.b = b
    }

    public init(hex: UInt32) {
        self.init(
            Double((hex >> 16) & 0xFF),
            Double((hex >> 8) & 0xFF),
            Double(hex & 0xFF)
        )
    }

    public static let white = FlareDistortionWaveColor(255, 255, 255)
    public static let black = FlareDistortionWaveColor(0, 0, 0)

    public func mixed(with other: FlareDistortionWaveColor, _ amount: Double) -> FlareDistortionWaveColor {
        FlareDistortionWaveColor(
            r + (other.r - r) * amount,
            g + (other.g - g) * amount,
            b + (other.b - b) * amount
        )
    }

    public var oklab: [Float] {
        func linear(_ v: Double) -> Double {
            let c = v / 255.0
            return c <= 0.04045 ? c / 12.92 : pow((c + 0.055) / 1.055, 2.4)
        }
        let (lr, lg, lb) = (linear(r), linear(g), linear(b))
        let l = cbrt(0.4122214708 * lr + 0.5363325363 * lg + 0.0514459929 * lb)
        let m = cbrt(0.2119034982 * lr + 0.6806995451 * lg + 0.1073969566 * lb)
        let s = cbrt(0.0883024619 * lr + 0.2817188376 * lg + 0.6299787005 * lb)
        return [
            Float(0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s),
            Float(1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s),
            Float(0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s),
        ]
    }
}

nonisolated public struct FlareDistortionWaveEasing: Equatable, Sendable {
    public var x1: Double
    public var y1: Double
    public var x2: Double
    public var y2: Double

    public init(_ x1: Double, _ y1: Double, _ x2: Double, _ y2: Double) {
        self.x1 = x1
        self.y1 = y1
        self.x2 = x2
        self.y2 = y2
    }

    public func evaluate(_ x: Double) -> Double {
        guard x > 0 else { return 0 }
        guard x < 1 else { return 1 }
        var low = 0.0
        var high = 1.0
        for _ in 0..<24 {
            let s = (low + high) * 0.5
            if Self.bezier(s, x1, x2) < x { low = s } else { high = s }
        }
        return Self.bezier((low + high) * 0.5, y1, y2)
    }

    private static func bezier(_ s: Double, _ a: Double, _ b: Double) -> Double {
        let r = 1.0 - s
        return 3.0 * r * r * s * a + 3.0 * r * s * s * b + s * s * s
    }
}

nonisolated public struct FlareDistortionWavePalette: Equatable, Sendable {
    public var colors: [FlareDistortionWaveColor]
    public var ahead: FlareDistortionWaveColor
    public var behind: FlareDistortionWaveColor

    public init(
        colors: [FlareDistortionWaveColor],
        ahead: FlareDistortionWaveColor,
        behind: FlareDistortionWaveColor
    ) {
        self.colors = colors.isEmpty ? [ahead] : colors
        self.ahead = ahead
        self.behind = behind
    }

    public static let colorful = FlareDistortionWavePalette(
        colors: [
            FlareDistortionWaveColor(255, 201, 21),
            FlareDistortionWaveColor(126, 196, 255),
            FlareDistortionWaveColor(180, 40, 230),
            FlareDistortionWaveColor(235, 100, 160),
            FlareDistortionWaveColor(255, 176, 122),
            FlareDistortionWaveColor(154, 160, 255),
            FlareDistortionWaveColor(127, 217, 238),
        ],
        ahead: FlareDistortionWaveColor(255, 122, 182),
        behind: FlareDistortionWaveColor(90, 190, 255)
    )

    public static let lightColorful = FlareDistortionWavePalette(
        colors: [
            FlareDistortionWaveColor(255, 186, 0),
            FlareDistortionWaveColor(70, 160, 255),
            FlareDistortionWaveColor(180, 40, 230),
            FlareDistortionWaveColor(235, 90, 150),
            FlareDistortionWaveColor(255, 140, 80),
            FlareDistortionWaveColor(120, 110, 255),
            FlareDistortionWaveColor(40, 190, 220),
        ],
        ahead: FlareDistortionWaveColor(235, 90, 150),
        behind: FlareDistortionWaveColor(70, 160, 255)
    )

    public static let green = FlareDistortionWavePalette(
        colors: [
            FlareDistortionWaveColor(53, 186, 0),
            FlareDistortionWaveColor(140, 235, 90),
            FlareDistortionWaveColor(0, 196, 110),
            FlareDistortionWaveColor(190, 250, 130),
            FlareDistortionWaveColor(40, 160, 60),
            FlareDistortionWaveColor(110, 225, 160),
            FlareDistortionWaveColor(90, 210, 40),
        ],
        ahead: FlareDistortionWaveColor(196, 255, 120),
        behind: FlareDistortionWaveColor(0, 150, 70)
    )

    public static let lightGreen = FlareDistortionWavePalette(
        colors: [
            FlareDistortionWaveColor(53, 186, 0),
            FlareDistortionWaveColor(40, 160, 60),
            FlareDistortionWaveColor(0, 196, 110),
            FlareDistortionWaveColor(90, 210, 40),
            FlareDistortionWaveColor(0, 150, 70),
            FlareDistortionWaveColor(60, 200, 120),
            FlareDistortionWaveColor(70, 180, 20),
        ],
        ahead: FlareDistortionWaveColor(53, 186, 0),
        behind: FlareDistortionWaveColor(0, 150, 70)
    )

    public static let ocean = FlareDistortionWavePalette(
        colors: [
            FlareDistortionWaveColor(40, 120, 255),
            FlareDistortionWaveColor(90, 200, 255),
            FlareDistortionWaveColor(20, 80, 200),
            FlareDistortionWaveColor(120, 230, 240),
            FlareDistortionWaveColor(60, 150, 255),
            FlareDistortionWaveColor(150, 180, 255),
            FlareDistortionWaveColor(0, 180, 220),
        ],
        ahead: FlareDistortionWaveColor(150, 230, 255),
        behind: FlareDistortionWaveColor(30, 70, 220)
    )

    public static let lightOcean = FlareDistortionWavePalette(
        colors: [
            FlareDistortionWaveColor(40, 120, 255),
            FlareDistortionWaveColor(20, 80, 200),
            FlareDistortionWaveColor(60, 150, 255),
            FlareDistortionWaveColor(0, 140, 220),
            FlareDistortionWaveColor(30, 70, 220),
            FlareDistortionWaveColor(90, 130, 255),
            FlareDistortionWaveColor(0, 160, 230),
        ],
        ahead: FlareDistortionWaveColor(60, 150, 255),
        behind: FlareDistortionWaveColor(30, 70, 220)
    )

    public static let sunset = FlareDistortionWavePalette(
        colors: [
            FlareDistortionWaveColor(255, 140, 60),
            FlareDistortionWaveColor(255, 90, 120),
            FlareDistortionWaveColor(255, 200, 80),
            FlareDistortionWaveColor(240, 70, 90),
            FlareDistortionWaveColor(255, 170, 120),
            FlareDistortionWaveColor(220, 90, 200),
            FlareDistortionWaveColor(255, 120, 80),
        ],
        ahead: FlareDistortionWaveColor(255, 220, 120),
        behind: FlareDistortionWaveColor(200, 60, 160)
    )

    public static let lightSunset = FlareDistortionWavePalette(
        colors: [
            FlareDistortionWaveColor(255, 140, 60),
            FlareDistortionWaveColor(255, 90, 120),
            FlareDistortionWaveColor(240, 150, 40),
            FlareDistortionWaveColor(240, 70, 90),
            FlareDistortionWaveColor(255, 120, 80),
            FlareDistortionWaveColor(220, 90, 200),
            FlareDistortionWaveColor(235, 100, 60),
        ],
        ahead: FlareDistortionWaveColor(255, 140, 60),
        behind: FlareDistortionWaveColor(200, 60, 160)
    )

    public static let mono = FlareDistortionWavePalette(
        colors: [
            FlareDistortionWaveColor(240, 240, 245),
            FlareDistortionWaveColor(200, 205, 215),
            FlareDistortionWaveColor(255, 255, 255),
            FlareDistortionWaveColor(170, 175, 190),
            FlareDistortionWaveColor(225, 228, 235),
            FlareDistortionWaveColor(190, 195, 205),
            FlareDistortionWaveColor(245, 245, 250),
        ],
        ahead: FlareDistortionWaveColor(255, 255, 255),
        behind: FlareDistortionWaveColor(160, 165, 180)
    )

    public static let lightMono = FlareDistortionWavePalette(
        colors: [
            FlareDistortionWaveColor(150, 154, 162),
            FlareDistortionWaveColor(120, 124, 134),
            FlareDistortionWaveColor(175, 178, 186),
            FlareDistortionWaveColor(105, 109, 118),
            FlareDistortionWaveColor(140, 144, 152),
            FlareDistortionWaveColor(165, 168, 176),
            FlareDistortionWaveColor(128, 132, 140),
        ],
        ahead: FlareDistortionWaveColor(175, 178, 186),
        behind: FlareDistortionWaveColor(100, 104, 112)
    )

    public func light() -> FlareDistortionWavePalette {
        if self == .colorful { return .lightColorful }
        if self == .green { return .lightGreen }
        if self == .ocean { return .lightOcean }
        if self == .sunset { return .lightSunset }
        if self == .mono { return .lightMono }
        return self
    }
}

nonisolated public struct FlareDistortionWaveStyle: Equatable, Sendable {
    public var type: FlareDistortionWaveType = .vertical
    public var anticipation: Double = 0.45
    public var travel: Double = 2.28
    public var launchGap: Double = 0.0
    public var linger: Double = 0.22
    public var rimFade: Double = 2.55
    public var rimEasing = FlareDistortionWaveEasing(0.42, 0, 0.58, 1)
    public var returnSpeed: Double = 1.45
    public var easing = FlareDistortionWaveEasing(0.22, 1, 0.36, 1)

    public var pull: Double = 24.0
    public var inhale: Double = 56.0
    public var gatherGlow: Double = 0.38
    public var gatherDots: Double = 1.0

    public var amplitude: Double = 36.0
    public var lensWidth: Double = 150.0
    public var aberration: Double = 0.82
    public var swell: Double = 38.0

    public var blur: Double = 18.0
    public var blurAhead: Double = 90.0
    public var blurBehind: Double = 240.0

    public var lead: Double = 118.0
    public var tail: Double = 295.0
    public var strength: Double = 0.94

    public var rimWidth: Double = 13.5
    public var rimUnevenness: Double = 1.12
    public var rimStrength: Double = 0.84
    public var rimSoftness: Double = 340.0
    public var cornerRadius: Double = 55.0
    public var rimPulse: Double = 0.65
    public var hairlineWidth: Double = 1.5
    public var hairlineOpacity: Double = 0.92
    public var hairlineWhite: Double = 0.95
    public var hairlineLinger: Double = 0.48
    public var hairlineFade: Double = 2.50

    public var orientation: Double = 0.5
    public var defaultLean: Double = -0.14

    public var particleCount: Int = 68
    public var particleSize: Double = 2.25
    public var particleReach: Double = 150.0
    public var particleFlight: Double = 30.0
    public var particleGap: Double = 24.0
    public var particleLife: Double = 2.25
    public var particleSpread: Double = 1.0
    public var holdSource: Bool = true

    public var palette: FlareDistortionWavePalette = .colorful

    public var duration: Double {
        anticipation + max(
            travel * 0.6,
            linger + rimFade,
            linger + hairlineLinger + hairlineFade,
            particleLife
        )
    }

    public init(type: FlareDistortionWaveType = .vertical) {
        self.type = type
        if type == .verticalDown {
            anticipation = 0.24
            travel = 2.36
            linger = 0.92
            rimFade = 2.45
            inhale = 48.0
            amplitude = 38.0
            lensWidth = 162.0
            aberration = 0.84
            swell = 48.0
            blur = 26.0
            blurAhead = 105.0
            blurBehind = 340.0
            lead = 118.0
            tail = 305.0
            strength = 0.94
            rimWidth = 15.5
            rimUnevenness = 1.22
            rimStrength = 0.86
            rimSoftness = 420.0
            rimPulse = 0.72
            hairlineWidth = 1.4
            hairlineOpacity = 0.90
            hairlineWhite = 0.92
            hairlineLinger = 0.46
            hairlineFade = 2.55
            orientation = 0.68
            defaultLean = 0.36
            particleCount = 72
            particleSize = 2.2
            particleLife = 2.65
            return
        }
        if type == .horizontal {
            anticipation = 0.36
            travel = 2.32
            linger = 0.45
            rimFade = 2.55
            amplitude = 36.0
            lensWidth = 152.0
            aberration = 0.82
            swell = 42.0
            blur = 20.0
            blurAhead = 96.0
            blurBehind = 260.0
            lead = 116.0
            tail = 295.0
            strength = 0.94
            rimWidth = 14.5
            rimUnevenness = 1.18
            rimStrength = 0.85
            rimSoftness = 360.0
            rimPulse = 0.68
            hairlineWidth = 1.5
            hairlineOpacity = 0.92
            hairlineWhite = 0.95
            hairlineLinger = 0.48
            hairlineFade = 2.55
            particleCount = 70
            particleSize = 2.2
            particleLife = 2.40
            return
        }
        guard type == .center else { return }
        anticipation = 0.25
        travel = 3.43
        linger = -0.35
        rimFade = 2.51
        hairlineLinger = 0.96
        strength = 0.6
        rimStrength = 0.6
        aberration = 0
        gatherGlow = 0
        gatherDots = 0
        defaultLean = 0
        particleCount = 89
        particleSize = 1.8
        particleLife = 3.93
        particleSpread = 0.64
        holdSource = true
        palette = .green
        cornerRadius = 48
        pull = 14.4
        inhale = 33.6
        amplitude = 20.4
        lensWidth = 90
        swell = 26.0
        blur = 10.8
        blurAhead = 54
        blurBehind = 144
        lead = 78
        tail = 180
        rimSoftness = 205.8
        particleReach = 90
        particleFlight = 18
        particleGap = 11
    }

    public static let vertical = FlareDistortionWaveStyle(type: .vertical)
    public static let verticalDown = FlareDistortionWaveStyle(type: .verticalDown)
    public static let horizontal = FlareDistortionWaveStyle(type: .horizontal)
    public static let center = FlareDistortionWaveStyle(type: .center)

    /// Full-screen / card showcase center wave aligned 1:1 with Libraries.dev's colorful
    /// optical stack: organic multi-harmonic wave front, 5-tap spectral chromatic aberration,
    /// progressive Gaussian blur, OKLab luminous core, star particles, and lingering 7-lump
    /// irregular border glow + hairline residue.
    public static let centerShowcase: FlareDistortionWaveStyle = {
        var s = FlareDistortionWaveStyle(type: .center)
        s.anticipation = 0.28
        s.travel = 2.40
        s.linger = 0.55
        s.rimFade = 2.50
        s.pull = 22.0
        s.inhale = 48.0
        s.gatherGlow = 0.35
        s.gatherDots = 1.0
        s.amplitude = 36.0
        s.lensWidth = 152.0
        s.aberration = 0.82
        s.swell = 44.0
        s.blur = 22.0
        s.blurAhead = 96.0
        s.blurBehind = 275.0
        s.lead = 116.0
        s.tail = 295.0
        s.strength = 0.92
        s.rimWidth = 14.5
        s.rimUnevenness = 1.18
        s.rimStrength = 0.85
        s.rimSoftness = 370.0
        s.cornerRadius = 55.0
        s.rimPulse = 0.68
        s.hairlineWidth = 1.5
        s.hairlineOpacity = 0.92
        s.hairlineWhite = 0.95
        s.hairlineLinger = 0.48
        s.hairlineFade = 2.55
        s.defaultLean = 0.0
        s.particleCount = 72
        s.particleSize = 2.1
        s.particleReach = 150.0
        s.particleFlight = 30.0
        s.particleGap = 24.0
        s.particleLife = 2.50
        s.particleSpread = 0.95
        s.holdSource = false
        s.palette = .colorful
        return s
    }()

    public func light() -> FlareDistortionWaveStyle {
        var s = self
        s.strength *= 0.6
        s.rimStrength *= 0.6
        s.hairlineOpacity *= 0.6
        s.gatherGlow *= 0.6
        s.blur *= 0.35
        s.blurBehind *= 0.5
        if palette == .mono || palette == .lightMono {
            s.hairlineOpacity = 0
        }
        s.palette = palette.light()
        return s
    }

    public var bandPalette: [Float] {
        (palette.colors + [palette.ahead, palette.behind]).flatMap(\.oklab)
    }
}

nonisolated public func flareDistortionWaveVirtualScale(for size: CGSize) -> Double {
    let w = max(Double(size.width), 1.0)
    let h = max(Double(size.height), 1.0)
    let phoneArea = 393.0 * 852.0
    return min(max(sqrt((w * h) / phoneArea), 0.6), 2.2)
}

nonisolated public func flareDefaultDistortionWaveSource(
    type: FlareDistortionWaveType,
    in size: CGSize
) -> CGRect {
    let w = max(size.width, 1)
    let h = max(size.height, 1)
    switch type {
    case .center:
        return CGRect(x: w * 0.5 - 29, y: h * 0.5 - 29, width: 58, height: 58)
    case .horizontal:
        let len = max(min(h * 0.5, 240), 40)
        return CGRect(x: -20, y: (h - len) * 0.5, width: 40, height: len)
    case .verticalDown:
        let diameter: CGFloat = 44
        let centerY = min(114, max(h * 0.16, diameter * 0.5))
        return CGRect(
            x: w * 0.5 - diameter * 0.5,
            y: max(centerY - diameter * 0.5, 0),
            width: diameter,
            height: diameter
        )
    case .vertical:
        let len = min(max(w - 44, 58), 360)
        return CGRect(x: (w - len) * 0.5, y: max(h - 80, 0), width: len, height: 54)
    }
}

nonisolated public struct FlareDistortionWaveFront: Equatable, Sendable {
    public var origin: CGPoint
    public var tilt: Double
    public var spine: Double
    public var radius: Double
    public var moved: Double
    public var squash: Double
    public var time: Double
    public var energy: Double
    public var swell: Double
    public var size: CGSize
    public var gravity: Double
    public var glow: Double
    public var clearRadius: Double
    public var hairClearRadius: Double
    public var rim: Double
    public var fallen: Double
    public var sparkle: Double
    public var flying: Double
    public var launched: Bool
    public var hasCleared: Bool
    public var ring: Bool
    public var sideways: Bool
    public var downward: Bool
    public var hold: Double

    public static let coverZone = 60.0
    private static let baseArcSquash = 1.4
    private static let downwardDomeSquash = 1.14
    private static let showcaseCardAspect = 1.33
    private static let downwardPhoneAspect = 1.85
    private static let maxAspectSquash = 1.68
    private static let minDownwardAspectSquash = 0.96
    private static let maxDownwardAspectSquash = 1.08
    private static let release = 0.22
    private static let gatheredGlow = 0.5
    private static let overshoot = 100.0
    private static let maxTilt = 0.45
    private static let settleStart = 0.22
    private static let settleEnd = 0.58
    private static let downwardSettleStart = 0.30
    private static let downwardSettleEnd = 0.68

    public init(
        progress: Double,
        source: CGRect,
        size: CGSize,
        style: FlareDistortionWaveStyle,
        focus: CGPoint? = nil
    ) {
        let total = style.duration
        let t = min(max(progress, 0), 1) * total
        let sinceLaunch = t - style.anticipation
        let gathered = Self.smooth(0, max(style.anticipation, 0.001), t)
        let x = min(max(sinceLaunch / max(style.travel, 0.001), 0), 1)
        let moved = style.easing.evaluate(x)

        let ring = style.type == .center
        let sideways = style.type == .horizontal
        let downward = style.type == .verticalDown
        let w = max(Double(size.width), 1.0)
        let h = max(Double(size.height), 1.0)
        let aspectRatio = sideways ? (w / h) : (h / w)
        let fullSquash: Double = if ring {
            1.0
        } else if downward {
            Self.downwardDomeSquash * min(
                max(aspectRatio / Self.downwardPhoneAspect, Self.minDownwardAspectSquash),
                Self.maxDownwardAspectSquash
            )
        } else {
            Self.baseArcSquash * min(max(aspectRatio / Self.showcaseCardAspect, 1.0), Self.maxAspectSquash)
        }
        let startRadius = Double(min(source.width, source.height)) * 0.5
        let length = Double(sideways ? source.height : source.width)
        let startSpine = ring ? 0.0 : max(0, length * 0.5 - startRadius)
        let turned: Double = sideways ? Double.pi * 0.5 : (downward ? Double.pi : 0.0)
        let spineAxis = CGVector(dx: cos(turned), dy: sin(turned))

        let lean: Double
        if ring {
            lean = 0
        } else if let touch = focus {
            let rawOff = sideways ? Double(touch.y - source.midY) : Double(touch.x - source.midX)
            let off = downward ? -rawOff : rawOff
            lean = min(max(off / max(length * 0.5, 1), -1), 1)
        } else {
            lean = style.defaultLean
        }
        let pinOrigin = downward || length <= 64.0
        let fullShift = pinOrigin ? 0.0 : lean * length * 0.5 * style.orientation
        let fullLean = lean * style.orientation * Self.maxTilt
        let fullTilt = turned + fullLean
        let opening = Self.smooth(0, 0.24, moved)

        let cs = cos(fullTilt)
        let sn = sin(fullTilt)
        var reach = 0.0
        let corners = [
            CGPoint.zero,
            CGPoint(x: w, y: 0),
            CGPoint(x: 0, y: h),
            CGPoint(x: w, y: h),
        ]
        for corner in corners {
            let dx = Double(corner.x - source.midX) - fullShift * Double(spineAxis.dx)
            let dy = Double(corner.y - source.midY) - fullShift * Double(spineAxis.dy)
            reach = max(reach, hypot((cs * dx + sn * dy) * fullSquash, -sn * dx + cs * dy))
        }

        let maxDynamicSwell = style.swell + min(reach * 0.20, 118.0)
        let crossed = reach + (maxDynamicSwell + Self.coverZone) * fullSquash
        let settleFrom = downward ? Self.downwardSettleStart : Self.settleStart
        let settleTo = downward ? Self.downwardSettleEnd : Self.settleEnd
        let settling = 1.0 - Self.smooth(settleFrom, settleTo, x)
        let facing = Self.smooth(0, 0.1, moved)

        self.origin = CGPoint(
            x: Double(source.midX) + fullShift * facing * Double(spineAxis.dx),
            y: Double(source.midY) + fullShift * facing * Double(spineAxis.dy)
        )
        self.tilt = turned + fullLean * facing
        self.spine = startSpine * (1.0 - opening)
        let launchRadius = startRadius + max(style.launchGap, 0)
        self.radius = sinceLaunch < 0
            ? launchRadius + style.inhale * (1.0 - gathered)
            : launchRadius + (crossed + Self.overshoot - launchRadius) * moved
        self.moved = moved
        let squashEnd = downward ? 0.22 : 0.28
        self.squash = 1.0 + (fullSquash - 1.0) * Self.smooth(0, squashEnd, moved)
        self.time = t
        self.energy = Self.smooth(0, 0.05, x) * settling
        let swellRampEnd = downward ? 0.10 : 0.20
        self.swell = style.swell * Self.smooth(0, swellRampEnd, moved)
        self.size = CGSize(width: w, height: h)
        self.gravity = style.pull * gathered * (1.0 - Self.smooth(0, Self.release, sinceLaunch))
        let gatheredPeak = min(Self.gatheredGlow * max(style.gatherGlow, 0), 1)
        self.glow = sinceLaunch < 0
            ? gatheredPeak * gathered
            : (gatheredPeak + (1.0 - gatheredPeak) * Self.smooth(0, 0.07, x)) * settling

        let clearStart = startRadius - style.rimSoftness
        let clearEnd = reach + (style.rimSoftness + maxDynamicSwell) * fullSquash
        self.clearRadius = clearStart + (clearEnd - clearStart) *
            style.rimEasing.evaluate((sinceLaunch - style.linger) / max(style.rimFade, 0.01))
        self.hairClearRadius = clearStart + (clearEnd - clearStart) *
            style.rimEasing.evaluate((sinceLaunch - style.linger - style.hairlineLinger) / max(style.hairlineFade, 0.01))
        let rimEndFadeStart = downward ? 0.76 : 0.91
        self.rim = style.rimStrength * Self.smooth(0, 0.09, x) * (1.0 - Self.smooth(rimEndFadeStart, 1.0, t / max(total, 0.001)))

        let falling = min(t / max(style.anticipation, 0.001), 1)
        self.fallen = falling * falling
        self.sparkle = Self.smooth(0, max(style.anticipation, 0.001) * 0.35, t)
        self.flying = max(sinceLaunch, 0)
        self.launched = sinceLaunch > 0
        self.hasCleared = radius > crossed
        self.ring = ring
        self.sideways = sideways
        self.downward = downward
        self.hold = (ring && style.holdSource) ? startRadius : 0
    }

    public var packed: [Float] {
        [
            Float(origin.x), Float(origin.y), Float(spine), Float(radius), Float(squash),
            Float(time), Float(energy), Float(swell), Float(size.width), Float(size.height),
            Float(gravity), Float(glow), Float(clearRadius), Float(rim), Float(tilt),
            ring ? 1 : 0, Float(hold), launched ? 1 : 0, Float(hairClearRadius),
        ]
    }

    public func packed(virtualScale: Double) -> [Float] {
        packed + [Float(max(virtualScale, 0.001))]
    }

    public static func smooth(_ a: Double, _ b: Double, _ x: Double) -> Double {
        let denom = b - a
        if abs(denom) < 1e-9 { return x >= b ? 1 : 0 }
        let t = min(max((x - a) / denom, 0), 1)
        return t * t * (3.0 - 2.0 * t)
    }
}

nonisolated public enum FlareDistortionWaveRim: Sendable {
    public static let count = 7

    public static func lumps(
        time: Double,
        size: CGSize,
        cornerRadius: Double,
        pulse: Double = 0
    ) -> [Float] {
        let ex = max(Double(size.width) * 0.5 - cornerRadius, 0)
        let ey = max(Double(size.height) * 0.5 - cornerRadius, 0)
        let perimeter = 4.0 * (ex + ey + 0.5 * .pi * cornerRadius)
        let n = Double(count)
        var out: [Float] = []
        out.reserveCapacity(count * 3)
        for i in 0..<count {
            let fi = Double(i)
            let a = hash(fi, 12.9898, 1.3)
            let b = hash(fi, 78.233, 4.1)
            let c = hash(fi, 39.425, 2.7)
            let centre = perimeter * (fi + 0.35 * a) / n + time * (-22.0 + 44.0 * b) * (1.0 + 2.0 * pulse)
            let length = max(perimeter / n * (0.2 + 0.25 * c), 1.0)
            let breath = (0.25 + 0.3 * pulse) * sin(time * (1.1 + 1.2 * a) * (1.0 + pulse) + fi * 2.4)
            let depth = (0.2 + 2.6 * b) * (1.0 + breath)
            out.append(Float(centre))
            out.append(Float(length))
            out.append(Float(depth))
        }
        return out
    }

    private static func hash(_ i: Double, _ a: Double, _ b: Double) -> Double {
        let x = sin(i * a + b) * 43758.5453
        return x - x.rounded(.down)
    }
}

nonisolated public struct FlareDistortionWaveParticle: Sendable {
    public let index: Double
    public let column: Double
    public let heading: Double
    public let pace: Double
    public let drift: Double
    public let sway: Double
    public let swayRate: Double
    public let twinkleRate: Double
    public let phase: Double
    public let life: Double
    public let size: Double
    public let brightness: Double
    public let hop: Double
    public let hopOffset: Double

    private let reach: Double
    private let flight: Double
    private let gap: Double
    private let anticipation: Double
    private let gatherDots: Double
    private let spread: Double

    private static let fan = 0.22
    private static let bow = 0.3

    public init(index: Int, style: FlareDistortionWaveStyle) {
        let i = Double(index + 1)
        func scatter(_ step: Double) -> Double {
            (i * step).truncatingRemainder(dividingBy: 1)
        }
        self.index = i
        column = (scatter(0.7548776662) * 2.0 - 1.0) * 0.92
        heading = scatter(0.7548776662) * 2.0 * .pi
        pace = 0.35 + 0.72 * scatter(0.8191725134).squareRoot()
        drift = 15.0 + 50.0 * scatter(0.6710436067)
        sway = 3.0 + 11.0 * scatter(0.4142135624)
        swayRate = 2.5 + 3.5 * scatter(0.7320508076)
        twinkleRate = 8.0 + 12.0 * scatter(0.2360679775)
        phase = scatter(0.6180339887) * 2.0 * .pi
        life = style.particleLife * (0.4 + 0.6 * scatter(0.6457513111))
        let small = scatter(0.5497004779)
        size = style.particleSize * (0.55 + 0.45 * small * small)
        brightness = 0.34 + 0.66 * scatter(0.6055512755)
        hop = 0.16 + 0.14 * scatter(0.1231056256)
        hopOffset = scatter(0.4721359550)
        reach = style.particleReach
        flight = style.particleFlight
        gap = style.particleGap
        anticipation = style.anticipation
        gatherDots = style.gatherDots
        spread = min(max(style.particleSpread, 0), 1)
    }

    public func point(on front: FlareDistortionWaveFront, source: CGRect) -> CGPoint {
        if front.ring {
            return front.launched ? ringOutflow(front, source: source) : ringInflow(front, source: source)
        }
        if front.downward {
            return front.launched ? outflow(front, source: source) : ringInflow(front, source: source)
        }
        return front.launched ? outflow(front, source: source) : inflow(front, source: source)
    }

    public func opacity(on front: FlareDistortionWaveFront) -> Double {
        let twinkle = 0.5 + 0.5 * sin(front.time * twinkleRate + phase)
        let glint = brightness * (0.7 + 0.3 * twinkle)
        if !front.launched {
            let along = hopAt(front.time).along
            let hopping = FlareDistortionWaveFront.smooth(0, 0.25, along)
                * (1.0 - FlareDistortionWaveFront.smooth(0.55, 1.0, along))
            let ending = 1.0 - FlareDistortionWaveFront.smooth(anticipation * 0.75, anticipation, front.time)
            return min(max(front.sparkle * hopping * ending * glint * gatherDots, 0), 1)
        }
        let burning = 1.0 - FlareDistortionWaveFront.smooth(life * 0.55, life, front.flying)
        return min(max(burning * glint, 0), 1)
    }

    private func hopAt(_ time: Double) -> (count: Double, along: Double) {
        let hops = time / hop + hopOffset
        let count = hops.rounded(.down)
        return (count, hops - count)
    }

    private func onSource(_ source: CGRect, sideways: Bool, along: Double, out: Double) -> CGPoint {
        sideways
            ? CGPoint(x: Double(source.midX) + out, y: Double(source.midY) + along)
            : CGPoint(x: Double(source.midX) + along, y: Double(source.midY) - out)
    }

    private func inflow(_ front: FlareDistortionWaveFront, source: CGRect) -> CGPoint {
        let (count, along) = hopAt(front.time)
        let half = Double(front.sideways ? source.height : source.width) * 0.5
        let face = Double(front.sideways ? source.width : source.height) * 0.5
        let x = (Self.hash(index, count, 1) * 2.0 - 1.0) * (half + 24.0)
        let nearest = gap + flight
        let away = nearest + max(reach - nearest, 0) * Self.hash(index, count, 2)
        let start = onSource(source, sideways: front.sideways, along: x, out: face + away)
        let corner = Double(min(source.width, source.height)) * 0.5
        let target = onSource(
            source,
            sideways: front.sideways,
            along: min(max(x, -half + corner), half - corner),
            out: face
        )
        let dx = Double(target.x - start.x)
        let dy = Double(target.y - start.y)
        let length = max(hypot(dx, dy), 1)
        let travelled = flight * along * along
        return CGPoint(x: Double(start.x) + dx / length * travelled, y: Double(start.y) + dy / length * travelled)
    }

    private func outflow(_ front: FlareDistortionWaveFront, source: CGRect) -> CGPoint {
        let start = Double(min(source.width, source.height)) * 0.5
        let widening = 1.0 + Self.fan * front.moved * pace * spread
        let swaying = sway * sin(swayRate * front.flying + phase) * min(front.flying / 0.25, 1)
        let sourceHalf = Double(front.sideways ? source.height : source.width) * 0.5
        let screenHalf = max(Double(front.sideways ? front.size.height : front.size.width) * 0.46, sourceHalf)
        let radialExpand = min(max((front.radius - start) / max(screenHalf, 1.0), 0.0), 1.0)
        let baseHalf = sourceHalf + (screenHalf - sourceHalf) * radialExpand
        let x = column * baseHalf * widening + swaying
        let bow = Self.bow + 0.12 * min(max((front.squash - 1.4) / 0.9, 0.0), 1.0)
        let height = (start + (front.radius - start) * pace * spread) * (1.0 - bow * column * column)
            + drift * front.flying * spread
        let cs = cos(front.tilt)
        let sn = sin(front.tilt)
        return CGPoint(x: front.origin.x + cs * x + sn * height, y: front.origin.y + sn * x - cs * height)
    }

    private func ringInflow(_ front: FlareDistortionWaveFront, source: CGRect) -> CGPoint {
        let (count, along) = hopAt(front.time)
        let angle = Self.hash(index, count, 1) * 2.0 * .pi
        let nearest = Double(min(source.width, source.height)) * 0.5 + gap + flight
        let away = nearest + max(reach - nearest, 0) * Self.hash(index, count, 2)
        let distance = away - flight * along * along
        return CGPoint(x: Double(source.midX) + cos(angle) * distance, y: Double(source.midY) + sin(angle) * distance)
    }

    private func ringOutflow(_ front: FlareDistortionWaveFront, source: CGRect) -> CGPoint {
        let edge = Double(min(source.width, source.height)) * 0.5
        let distance = edge + ((front.radius - edge) * pace + drift * front.flying) * spread
        let swaying = sway * sin(swayRate * front.flying + phase) * min(front.flying / 0.25, 1)
        let dx = cos(heading)
        let dy = sin(heading)
        return CGPoint(x: front.origin.x + dx * distance - dy * swaying, y: front.origin.y + dy * distance + dx * swaying)
    }

    private static func hash(_ i: Double, _ n: Double, _ salt: Double) -> Double {
        let x = sin(i * 12.9898 + n * 78.233 + salt * 37.719) * 43758.5453
        return x - x.rounded(.down)
    }
}

@MainActor
enum FlareDistortionWaveShaders {
    static let nearBlur: Double = 6.0
    static let midBlur: Double = 14.0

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
        let required = Set([
            "flareDistortionWaveLens",
            "flareDistortionWaveBlurMask",
            "flareDistortionWaveBand",
        ])
        for bundle in bundles {
            if let metalLibrary = try? device.makeDefaultLibrary(bundle: bundle),
               required.isSubset(of: metalLibrary.functionNames) {
                return .bundle(bundle)
            }
        }
        return nil
    }()

    @ViewBuilder
    static func bandLayer(
        library: ShaderLibrary?,
        front: FlareDistortionWaveFront,
        field: [Float],
        lumps: [Float],
        style: FlareDistortionWaveStyle,
        virtualScale: Double = 1.0,
        light: Bool
    ) -> some View {
        if let library {
            Rectangle()
                .fill(Color.white)
                .colorEffect(
                    library.flareDistortionWaveBand(
                        .floatArray(field),
                        .floatArray(style.bandPalette),
                        .float(style.lead),
                        .float(style.tail),
                        .float(style.strength),
                        .float(style.rimWidth),
                        .float(style.rimSoftness),
                        .float(style.cornerRadius),
                        .float(style.rimUnevenness),
                        .float(style.rimPulse),
                        .float(style.hairlineWidth),
                        .float(style.hairlineOpacity),
                        .float(style.hairlineWhite),
                        .floatArray(lumps),
                        .float(light ? 1 : 0)
                    )
                )
        } else {
            Canvas { context, size in
                let colors = style.palette.colors.map {
                    Color(red: $0.r / 255.0, green: $0.g / 255.0, blue: $0.b / 255.0)
                }
                let scale = CGFloat(max(virtualScale, 0.001))
                if front.glow > 0.005 {
                    let alpha = min(max(front.glow * style.strength, 0), 1)
                    let coreColor = light ? colors[2 % colors.count] : Color.white
                    let gradient = Gradient(colors: [
                        .clear,
                        colors[1 % colors.count].opacity(alpha * 0.68),
                        coreColor.opacity(alpha * 0.72),
                        colors[3 % colors.count].opacity(alpha),
                        .clear,
                    ])
                    let originPt = CGPoint(x: front.origin.x * scale, y: front.origin.y * scale)
                    context.fill(
                        Path(CGRect(origin: .zero, size: size)),
                        with: .radialGradient(
                            gradient,
                            center: originPt,
                            startRadius: max(0, CGFloat(front.radius - style.tail) * scale),
                            endRadius: max(24, CGFloat(front.radius + style.lead) * scale)
                        )
                    )
                }
                if front.rim > 0.01 {
                    let rimAlpha = min(max(front.rim, 0), 1)
                    let halfW = Double(front.size.width) * 0.5
                    let halfH = Double(front.size.height) * 0.5
                    let r = min(style.cornerRadius, min(halfW, halfH))
                    let ex = max(halfW - r, 0)
                    let ey = max(halfH - r, 0)
                    let arc = 0.5 * Double.pi * r
                    let perimeter = max(4.0 * (ex + ey + arc), 1.0)
                    for idx in 0..<FlareDistortionWaveRim.count where idx * 3 + 2 < lumps.count {
                        let rawCentre = Double(lumps[idx * 3])
                        let lengthPt = max(Double(lumps[idx * 3 + 1]), 1.0)
                        let depth = max(Double(lumps[idx * 3 + 2]), 0.05)
                        let sMod = rawCentre - perimeter * floor(rawCentre / perimeter)
                        let pt = pointOnRoundedPerimeter(
                            s: sMod,
                            halfW: halfW,
                            halfH: halfH,
                            r: r,
                            ex: ex,
                            ey: ey,
                            arc: arc
                        )
                        let distFromOrigin = hypot(Double(pt.x) - Double(front.origin.x), Double(pt.y) - Double(front.origin.y))
                        let d = distFromOrigin - front.radius
                        let reached = 1.0 - FlareDistortionWaveFront.smooth(-style.lead * 0.75, style.lead * 0.55, d)
                        let kept = FlareDistortionWaveFront.smooth(-style.rimSoftness, style.rimSoftness, distFromOrigin - front.clearRadius)
                        let shimmer = 0.5 + 0.5 * sin(front.time * 3.1 - (sMod / perimeter) * 4.0 * Double.pi)
                        let lumpAlpha = min(max(rimAlpha * reached * kept * (0.45 + 0.55 * min(depth / 2.2, 1.0)) * (0.72 + 0.28 * shimmer), 0), 0.92)
                        guard lumpAlpha > 0.01 else { continue }
                        let lumpRadius = max(
                            CGFloat(style.rimWidth * (1.2 + depth * style.rimUnevenness)) * scale,
                            CGFloat(lengthPt * 0.65) * scale,
                            18
                        )
                        let centerPt = CGPoint(x: pt.x * scale, y: pt.y * scale)
                        let lumpColor = colors[idx % colors.count]
                        context.fill(
                            Path(ellipseIn: CGRect(
                                x: centerPt.x - lumpRadius,
                                y: centerPt.y - lumpRadius,
                                width: lumpRadius * 2,
                                height: lumpRadius * 2
                            )),
                            with: .radialGradient(
                                Gradient(stops: [
                                    .init(color: lumpColor.opacity(lumpAlpha), location: 0),
                                    .init(color: lumpColor.opacity(lumpAlpha * 0.42), location: 0.55),
                                    .init(color: .clear, location: 1),
                                ]),
                                center: centerPt,
                                startRadius: 0,
                                endRadius: lumpRadius
                            )
                        )
                    }
                    if style.hairlineWidth > 0, style.hairlineOpacity > 0 {
                        let hairReach = FlareDistortionWaveFront.smooth(
                            -style.rimSoftness,
                            style.rimSoftness,
                            Double(max(front.size.width, front.size.height)) - front.hairClearRadius
                        )
                        let hairAlpha = min(max(rimAlpha * style.hairlineOpacity * hairReach, 0), 1)
                        if hairAlpha > 0.01 {
                            let hairColor = light ? Color(.sRGB, white: 0.05, opacity: hairAlpha) : Color.white.opacity(hairAlpha)
                            let path = Path(
                                roundedRect: CGRect(origin: .zero, size: size),
                                cornerRadius: CGFloat(r) * scale,
                                style: .continuous
                            )
                            context.stroke(
                                path,
                                with: .color(hairColor),
                                lineWidth: max(CGFloat(style.hairlineWidth) * scale, 1.0)
                            )
                        }
                    }
                }
            }
        }
    }

    private static func pointOnRoundedPerimeter(
        s: Double,
        halfW: Double,
        halfH: Double,
        r: Double,
        ex: Double,
        ey: Double,
        arc: Double
    ) -> CGPoint {
        let seg0 = ex
        let seg1 = seg0 + arc
        let seg2 = seg1 + 2.0 * ey
        let seg3 = seg2 + arc
        let seg4 = seg3 + 2.0 * ex
        let seg5 = seg4 + arc
        let seg6 = seg5 + 2.0 * ey
        let seg7 = seg6 + arc
        let cx: Double
        let cy: Double
        if s < seg0 {
            cx = s
            cy = -halfH
        } else if s < seg1, r > 0 {
            let a = (s - seg0) / r
            cx = ex + r * sin(a)
            cy = -ey - r * cos(a)
        } else if s < seg2 {
            cx = halfW
            cy = -ey + (s - seg1)
        } else if s < seg3, r > 0 {
            let a = (s - seg2) / r
            cx = ex + r * cos(a)
            cy = ey + r * sin(a)
        } else if s < seg4 {
            cx = ex - (s - seg3)
            cy = halfH
        } else if s < seg5, r > 0 {
            let a = (s - seg4) / r
            cx = -ex - r * sin(a)
            cy = ey + r * cos(a)
        } else if s < seg6 {
            cx = -halfW
            cy = ey - (s - seg5)
        } else if s < seg7, r > 0 {
            let a = (s - seg6) / r
            cx = -ex - r * cos(a)
            cy = -ey - r * sin(a)
        } else {
            cx = -ex + (s - seg7)
            cy = -halfH
        }
        return CGPoint(x: halfW + cx, y: halfH + cy)
    }
}

@MainActor
struct FlareDistortionWaveParticlesView: View {
    let front: FlareDistortionWaveFront
    let source: CGRect
    let particles: [FlareDistortionWaveParticle]
    let virtualScale: Double
    let light: Bool

    private static let darkCore = Color.white
    private static let darkHalo = Color(.sRGB, red: 1.0, green: 0.96, blue: 1.0, opacity: 0.26)
    private static let lightCore = Color(.sRGB, white: 0.05, opacity: 1)
    private static let lightHalo = Color(.sRGB, white: 0.05, opacity: 0.22)

    var body: some View {
        Canvas { context, size in
            let core = light ? Self.lightCore : Self.darkCore
            let halo = light ? Self.lightHalo : Self.darkHalo
            let scale = CGFloat(max(virtualScale, 0.001))
            for particle in particles {
                let opacity = particle.opacity(on: front)
                guard opacity > 0.002 else { continue }
                let virtualCenter = particle.point(on: front, source: source)
                let center = CGPoint(x: virtualCenter.x * scale, y: virtualCenter.y * scale)
                guard center.x > -10, center.x < size.width + 10,
                      center.y > -10, center.y < size.height + 10 else { continue }
                let radius = max(CGFloat(particle.size) * scale * 0.5, 0.9)
                let haloRadius = radius * 1.85
                context.opacity = opacity
                context.fill(
                    Path(
                        ellipseIn: CGRect(
                            x: center.x - haloRadius,
                            y: center.y - haloRadius,
                            width: haloRadius * 2,
                            height: haloRadius * 2
                        )
                    ),
                    with: .color(halo)
                )
                context.fill(
                    Path(
                        ellipseIn: CGRect(
                            x: center.x - radius,
                            y: center.y - radius,
                            width: radius * 2,
                            height: radius * 2
                        )
                    ),
                    with: .color(core)
                )
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}

#if os(iOS)
public typealias FlareDistortionWaveSnapshot = UIImage
#else
public typealias FlareDistortionWaveSnapshot = Never
#endif

/// Global coordinator hosting the unobstructed full-window distortion wave above
/// navigation and tab bars (pull-to-refresh, cold start, theme switch, account switch)
/// so all four screen edges display the full rim lumps & hairline with real UIKit snapshot distortion.
@MainActor
@Observable
public final class FlareDistortionWaveCoordinator {
    public static let shared = FlareDistortionWaveCoordinator()

    public private(set) var trigger: Int = 0
    public private(set) var snapshot: FlareDistortionWaveSnapshot?
    public private(set) var style: FlareDistortionWaveStyle = .verticalDown
    public private(set) var appearance: FlareDistortionWaveAppearance = .dark
    public private(set) var sourceRectInWindow: CGRect?
    public private(set) var cornerRadiusOverride: Double?
    public fileprivate(set) var isAnimating: Bool = false

    private init() {}

    #if os(iOS)
    public func triggerWave(
        style: FlareDistortionWaveStyle = .verticalDown,
        from view: UIView? = nil,
        sourceRectInWindow: CGRect? = nil,
        appearance: FlareDistortionWaveAppearance = .dark,
        preCapturedSnapshot: UIImage? = nil
    ) {
        let window = view?.window ?? FlareDistortionWaveCapture.activeKeyWindow()
        self.style = style
        self.appearance = appearance
        self.sourceRectInWindow = sourceRectInWindow
        if !isAnimating {
            if let window {
                snapshot = FlareDistortionWaveCapture.snapshot(of: window)
                cornerRadiusOverride = FlareDistortionWaveCapture.displayCornerRadius(for: window)
            } else {
                snapshot = preCapturedSnapshot ?? FlareDistortionWaveCapture.snapshot(of: view)
                cornerRadiusOverride = nil
            }
        } else if snapshot == nil {
            snapshot = preCapturedSnapshot ?? FlareDistortionWaveCapture.snapshot(of: view)
        }
        trigger &+= 1
    }

    public func triggerRefreshWave(
        from view: UIView? = nil,
        sourceRectInWindow: CGRect? = nil,
        preCapturedSnapshot: UIImage? = nil
    ) {
        triggerWave(
            style: .verticalDown,
            from: view,
            sourceRectInWindow: sourceRectInWindow,
            appearance: .dark,
            preCapturedSnapshot: preCapturedSnapshot
        )
    }
    #else
    public func triggerWave(
        style: FlareDistortionWaveStyle = .verticalDown,
        sourceRectInWindow: CGRect? = nil,
        appearance: FlareDistortionWaveAppearance = .dark
    ) {
        self.style = style
        self.appearance = appearance
        self.sourceRectInWindow = sourceRectInWindow
        trigger &+= 1
    }

    public func triggerRefreshWave(sourceRectInWindow: CGRect? = nil) {
        triggerWave(style: .verticalDown, sourceRectInWindow: sourceRectInWindow, appearance: .dark)
    }
    #endif

    fileprivate func updateRunning(_ running: Bool) {
        isAnimating = running
        if !running {
            snapshot = nil
        }
    }
}

@MainActor
public struct FlareRootDistortionWaveHost: View {
    private let coordinator = FlareDistortionWaveCoordinator.shared

    public init() {}

    public var body: some View {
        var resolvedStyle = coordinator.style
        if let radius = coordinator.cornerRadiusOverride, radius >= 0 {
            resolvedStyle.cornerRadius = radius
        }
        return FlareLibrariesDistortionWaveOverlay(
            trigger: coordinator.trigger,
            snapshot: coordinator.snapshot,
            style: resolvedStyle,
            source: coordinator.sourceRectInWindow,
            appearance: coordinator.appearance,
            onRunningChanged: { running in
                coordinator.updateRunning(running)
            }
        )
        .ignoresSafeArea()
    }
}

/// Snapshot-backed overlay distortion wave driven by a wall-clock `TimelineView(.animation)`
/// loop (immune to SwiftUI `Animatable` endpoint culling).
@MainActor
public struct FlareLibrariesDistortionWaveOverlay: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.colorScheme) private var colorScheme

    private let trigger: Int
    private let snapshot: FlareDistortionWaveSnapshot?
    private let style: FlareDistortionWaveStyle
    private let source: CGRect?
    private let focus: CGPoint?
    private let appearance: FlareDistortionWaveAppearance
    private let isEnabled: Bool
    private let onRunningChanged: ((Bool) -> Void)?

    @State private var startDate: Date?
    @State private var isRunning = false
    @State private var heldLight = false

    public init(
        trigger: Int,
        snapshot: FlareDistortionWaveSnapshot? = nil,
        style: FlareDistortionWaveStyle = .verticalDown,
        source: CGRect? = nil,
        focus: CGPoint? = nil,
        appearance: FlareDistortionWaveAppearance = .dark,
        isEnabled: Bool = true,
        onRunningChanged: ((Bool) -> Void)? = nil
    ) {
        self.trigger = trigger
        self.snapshot = snapshot
        self.style = style
        self.source = source
        self.focus = focus
        self.appearance = appearance
        self.isEnabled = isEnabled
        self.onRunningChanged = onRunningChanged
    }

    public var body: some View {
        let light = isRunning ? heldLight : appearance.isLight(in: colorScheme)
        let shownStyle = light ? style.light() : style
        let active = isRunning && !reduceMotion && isEnabled

        SwiftUI.TimelineView(.animation(paused: !active)) { timeline in
            let progress = currentProgress(at: timeline.date, duration: shownStyle.duration)
            GeometryReader { geo in
                if active, progress > 0, progress < 1, geo.size.width > 1, geo.size.height > 1 {
                    let virtualScale = flareDistortionWaveVirtualScale(for: geo.size)
                    let virtualSize = CGSize(
                        width: geo.size.width / CGFloat(virtualScale),
                        height: geo.size.height / CGFloat(virtualScale)
                    )
                    let clampedCornerPt = min(shownStyle.cornerRadius, Double(min(geo.size.width, geo.size.height)) * 0.45)
                    let scaledStyle = Self.scaledStyle(shownStyle, cornerPt: clampedCornerPt, virtualScale: virtualScale)
                    let scaledParticles = (0..<scaledStyle.particleCount).map {
                        FlareDistortionWaveParticle(index: $0, style: scaledStyle)
                    }
                    let resolvedSource: CGRect = if let source {
                        CGRect(
                            x: source.origin.x / CGFloat(virtualScale),
                            y: source.origin.y / CGFloat(virtualScale),
                            width: source.size.width / CGFloat(virtualScale),
                            height: source.size.height / CGFloat(virtualScale)
                        )
                    } else {
                        flareDefaultDistortionWaveSource(type: scaledStyle.type, in: virtualSize)
                    }
                    let resolvedFocus = focus.map {
                        CGPoint(x: $0.x / CGFloat(virtualScale), y: $0.y / CGFloat(virtualScale))
                    }
                    let front = FlareDistortionWaveFront(
                        progress: progress,
                        source: resolvedSource,
                        size: virtualSize,
                        style: scaledStyle,
                        focus: resolvedFocus
                    )
                    let field = front.packed(virtualScale: virtualScale)
                    let lumps = FlareDistortionWaveRim.lumps(
                        time: front.time,
                        size: virtualSize,
                        cornerRadius: scaledStyle.cornerRadius,
                        pulse: scaledStyle.rimPulse
                    )
                    let lensActing = front.energy > 0.0005 || front.gravity > 0.01
                    ZStack {
                        #if os(iOS)
                        if let snapshot, lensActing, let library = FlareDistortionWaveShaders.library {
                            snapshotLensLayer(
                                snapshot: snapshot,
                                size: geo.size,
                                library: library,
                                field: field,
                                style: scaledStyle,
                                virtualScale: virtualScale,
                                blurred: front.energy > 0.0005
                            )
                        }
                        #endif
                        FlareDistortionWaveShaders.bandLayer(
                            library: FlareDistortionWaveShaders.library,
                            front: front,
                            field: field,
                            lumps: lumps,
                            style: scaledStyle,
                            virtualScale: virtualScale,
                            light: light
                        )
                        FlareDistortionWaveParticlesView(
                            front: front,
                            source: resolvedSource,
                            particles: scaledParticles,
                            virtualScale: virtualScale,
                            light: light
                        )
                    }
                }
            }
            .onChange(of: timeline.date) { _, now in
                if isRunning, currentProgress(at: now, duration: shownStyle.duration) >= 1.0 {
                    stopWave()
                }
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
        .onChange(of: trigger) { _, _ in
            startWave()
        }
    }

    private static func scaledStyle(
        _ style: FlareDistortionWaveStyle,
        cornerPt: Double,
        virtualScale: Double
    ) -> FlareDistortionWaveStyle {
        var copy = style
        let thin = sqrt(max(virtualScale, 0.001))
        copy.cornerRadius = cornerPt / max(virtualScale, 0.001)
        copy.hairlineWidth /= thin
        copy.particleSize /= thin
        return copy
    }

    private func currentProgress(at date: Date, duration: Double) -> Double {
        guard isRunning, let startDate else { return 0 }
        let elapsed = max(date.timeIntervalSince(startDate), 0.001)
        return elapsed / max(duration, 0.001)
    }

    private func startWave() {
        guard isEnabled, !reduceMotion else {
            stopWave()
            return
        }
        heldLight = appearance.isLight(in: colorScheme)
        startDate = Date()
        isRunning = true
        onRunningChanged?(true)
    }

    private func stopWave() {
        guard isRunning || startDate != nil else { return }
        isRunning = false
        startDate = nil
        onRunningChanged?(false)
    }

    #if os(iOS)
    @ViewBuilder
    private func snapshotLensLayer(
        snapshot: UIImage,
        size: CGSize,
        library: ShaderLibrary,
        field: [Float],
        style: FlareDistortionWaveStyle,
        virtualScale: Double,
        blurred: Bool
    ) -> some View {
        let nearR = min(FlareDistortionWaveShaders.nearBlur, max(style.blur * 0.4, 1.0))
        let midR = min(FlareDistortionWaveShaders.midBlur, max(style.blur * 0.72, nearR + 0.5))
        let farR = max(style.blur, midR + 0.5)
        let base = Image(uiImage: snapshot)
            .resizable()
            .frame(width: size.width, height: size.height)
        ZStack {
            base
            if blurred {
                base
                    .blur(radius: nearR * virtualScale, opaque: true)
                    .frame(width: size.width, height: size.height)
                    .clipped()
                    .colorEffect(
                        library.flareDistortionWaveBlurMask(
                            .floatArray(field),
                            .float(farR),
                            .float(style.blurAhead),
                            .float(style.blurBehind),
                            .float(0),
                            .float(nearR)
                        )
                    )
                base
                    .blur(radius: midR * virtualScale, opaque: true)
                    .frame(width: size.width, height: size.height)
                    .clipped()
                    .colorEffect(
                        library.flareDistortionWaveBlurMask(
                            .floatArray(field),
                            .float(farR),
                            .float(style.blurAhead),
                            .float(style.blurBehind),
                            .float(nearR),
                            .float(midR)
                        )
                    )
                base
                    .blur(radius: farR * virtualScale, opaque: true)
                    .frame(width: size.width, height: size.height)
                    .clipped()
                    .colorEffect(
                        library.flareDistortionWaveBlurMask(
                            .floatArray(field),
                            .float(farR),
                            .float(style.blurAhead),
                            .float(style.blurBehind),
                            .float(midR),
                            .float(farR)
                        )
                    )
            }
        }
        .compositingGroup()
        .layerEffect(
            library.flareDistortionWaveLens(
                .floatArray(field),
                .float(style.amplitude),
                .float(style.lensWidth),
                .float(style.aberration),
                .float(0),
                .float(farR),
                .float(style.blurAhead),
                .float(style.blurBehind)
            ),
            maxSampleOffset: CGSize(width: 128, height: 128)
        )
    }
    #endif
}

/// Live SwiftUI content wrapper applying the 1:1 `Libraries.dev` progressive Gaussian blur,
/// 5-sample spectral chromatic aberration, OKLab dome band, 4-sided irregular rim lumps,
/// glass hairline and twinkling star particles directly to `Content`.
@MainActor
public struct FlareLibrariesDistortionWaveView<Trigger: Equatable, Content: View>: View {
    @Environment(\.accessibilityReduceMotion) private var systemReduceMotion
    @Environment(\.colorScheme) private var colorScheme

    private let trigger: Trigger
    private let style: FlareDistortionWaveStyle
    private let source: CGRect?
    private let focus: CGPoint?
    private let appearance: FlareDistortionWaveAppearance
    private let playOnAppear: Bool
    private let reduceMotionOverride: Bool?
    private let progressOverride: Double?
    private let cornerRadiusOverride: Double?
    private let content: Content

    @State private var startDate: Date?
    @State private var isRunning = false
    @State private var hasAppeared = false
    @State private var heldLight = false
    @State private var boundsSize: CGSize = .zero

    public init(
        trigger: Trigger,
        style: FlareDistortionWaveStyle = .verticalDown,
        source: CGRect? = nil,
        focus: CGPoint? = nil,
        appearance: FlareDistortionWaveAppearance = .dark,
        playOnAppear: Bool = false,
        reduceMotionOverride: Bool? = nil,
        progressOverride: Double? = nil,
        cornerRadiusOverride: Double? = nil,
        @ViewBuilder content: () -> Content
    ) {
        self.trigger = trigger
        self.style = style
        self.source = source
        self.focus = focus
        self.appearance = appearance
        self.playOnAppear = playOnAppear
        self.reduceMotionOverride = reduceMotionOverride
        self.progressOverride = progressOverride
        self.cornerRadiusOverride = cornerRadiusOverride
        self.content = content()
    }

    private var reduceMotion: Bool {
        reduceMotionOverride ?? systemReduceMotion
    }

    public var body: some View {
        let light = (isRunning && progressOverride == nil) ? heldLight : appearance.isLight(in: colorScheme)
        let shownStyle = light ? style.light() : style
        let scrubActive = progressOverride.map { $0 > 0 && $0 < 1 } ?? false
        let animating = isRunning && progressOverride == nil && !reduceMotion
        let active = (animating || (scrubActive && !reduceMotion))

        SwiftUI.TimelineView(.animation(paused: !animating)) { timeline in
            let progress = currentProgress(at: timeline.date, duration: shownStyle.duration)
            let live = active && progress > 0 && progress < 1 && boundsSize.width > 1 && boundsSize.height > 1
            renderedContent(
                live: live,
                progress: progress,
                shownStyle: shownStyle,
                light: light
            )
            .onChange(of: timeline.date) { _, now in
                if animating, currentProgress(at: now, duration: shownStyle.duration) >= 1.0 {
                    isRunning = false
                    startDate = nil
                }
            }
        }
        .onGeometryChange(for: CGSize.self) { $0.size } action: { boundsSize = $0 }
        .onAppear {
            guard !hasAppeared else { return }
            hasAppeared = true
            if playOnAppear, progressOverride == nil {
                startWave()
            }
        }
        .onChange(of: trigger) { _, _ in
            if progressOverride == nil {
                startWave()
            }
        }
    }

    private func currentProgress(at date: Date, duration: Double) -> Double {
        if let progressOverride {
            return min(max(progressOverride, 0), 1)
        }
        guard isRunning, let startDate else { return 0 }
        let elapsed = max(date.timeIntervalSince(startDate), 0.001)
        return elapsed / max(duration, 0.001)
    }

    private func startWave() {
        guard !reduceMotion else {
            isRunning = false
            startDate = nil
            return
        }
        heldLight = appearance.isLight(in: colorScheme)
        startDate = Date()
        isRunning = true
    }

    @ViewBuilder
    private func renderedContent(
        live: Bool,
        progress: Double,
        shownStyle: FlareDistortionWaveStyle,
        light: Bool
    ) -> some View {
        if !live {
            content
        } else {
            let virtualScale = flareDistortionWaveVirtualScale(for: boundsSize)
            let virtualSize = CGSize(
                width: boundsSize.width / CGFloat(virtualScale),
                height: boundsSize.height / CGFloat(virtualScale)
            )
            let rawCorner = cornerRadiusOverride ?? shownStyle.cornerRadius
            let clampedCornerPt = min(rawCorner, Double(min(boundsSize.width, boundsSize.height)) * 0.45)
            let localStyle = Self.scaledStyle(shownStyle, cornerPt: clampedCornerPt, virtualScale: virtualScale)
            let particles = (0..<localStyle.particleCount).map {
                FlareDistortionWaveParticle(index: $0, style: localStyle)
            }
            let resolvedSource: CGRect = if let source {
                CGRect(
                    x: source.origin.x / CGFloat(virtualScale),
                    y: source.origin.y / CGFloat(virtualScale),
                    width: source.size.width / CGFloat(virtualScale),
                    height: source.size.height / CGFloat(virtualScale)
                )
            } else {
                flareDefaultDistortionWaveSource(type: localStyle.type, in: virtualSize)
            }
            let resolvedFocus = focus.map {
                CGPoint(x: $0.x / CGFloat(virtualScale), y: $0.y / CGFloat(virtualScale))
            }
            let front = FlareDistortionWaveFront(
                progress: progress,
                source: resolvedSource,
                size: virtualSize,
                style: localStyle,
                focus: resolvedFocus
            )
            let field = front.packed(virtualScale: virtualScale)
            let lumps = FlareDistortionWaveRim.lumps(
                time: front.time,
                size: virtualSize,
                cornerRadius: localStyle.cornerRadius,
                pulse: localStyle.rimPulse
            )
            let lensActing = front.energy > 0.0005 || front.gravity > 0.01

            lensedContent(
                library: FlareDistortionWaveShaders.library,
                field: field,
                style: localStyle,
                virtualScale: virtualScale,
                lensActing: lensActing,
                blurred: front.energy > 0.0005
            )
            .overlay {
                ZStack {
                    FlareDistortionWaveShaders.bandLayer(
                        library: FlareDistortionWaveShaders.library,
                        front: front,
                        field: field,
                        lumps: lumps,
                        style: localStyle,
                        virtualScale: virtualScale,
                        light: light
                    )
                    FlareDistortionWaveParticlesView(
                        front: front,
                        source: resolvedSource,
                        particles: particles,
                        virtualScale: virtualScale,
                        light: light
                    )
                }
                .allowsHitTesting(false)
                .accessibilityHidden(true)
            }
        }
    }

    private static func scaledStyle(
        _ style: FlareDistortionWaveStyle,
        cornerPt: Double,
        virtualScale: Double
    ) -> FlareDistortionWaveStyle {
        var copy = style
        let thin = sqrt(max(virtualScale, 0.001))
        copy.cornerRadius = cornerPt / max(virtualScale, 0.001)
        copy.hairlineWidth /= thin
        copy.particleSize /= thin
        return copy
    }

    @ViewBuilder
    private func lensedContent(
        library: ShaderLibrary?,
        field: [Float],
        style: FlareDistortionWaveStyle,
        virtualScale: Double,
        lensActing: Bool,
        blurred: Bool
    ) -> some View {
        if let library, lensActing {
            let nearR = min(FlareDistortionWaveShaders.nearBlur, max(style.blur * 0.4, 1.0))
            let midR = min(FlareDistortionWaveShaders.midBlur, max(style.blur * 0.72, nearR + 0.5))
            let farR = max(style.blur, midR + 0.5)
            ZStack {
                content
                if blurred {
                    content
                        .compositingGroup()
                        .blur(radius: nearR * virtualScale, opaque: true)
                        .clipped()
                        .colorEffect(
                            library.flareDistortionWaveBlurMask(
                                .floatArray(field),
                                .float(farR),
                                .float(style.blurAhead),
                                .float(style.blurBehind),
                                .float(0),
                                .float(nearR)
                            )
                        )
                    content
                        .compositingGroup()
                        .blur(radius: midR * virtualScale, opaque: true)
                        .clipped()
                        .colorEffect(
                            library.flareDistortionWaveBlurMask(
                                .floatArray(field),
                                .float(farR),
                                .float(style.blurAhead),
                                .float(style.blurBehind),
                                .float(nearR),
                                .float(midR)
                            )
                        )
                    content
                        .compositingGroup()
                        .blur(radius: farR * virtualScale, opaque: true)
                        .clipped()
                        .colorEffect(
                            library.flareDistortionWaveBlurMask(
                                .floatArray(field),
                                .float(farR),
                                .float(style.blurAhead),
                                .float(style.blurBehind),
                                .float(midR),
                                .float(farR)
                            )
                        )
                }
            }
            .compositingGroup()
            .layerEffect(
                library.flareDistortionWaveLens(
                    .floatArray(field),
                    .float(style.amplitude),
                    .float(style.lensWidth),
                    .float(style.aberration),
                    .float(2.0),
                    .float(farR),
                    .float(style.blurAhead),
                    .float(style.blurBehind)
                ),
                maxSampleOffset: CGSize(width: 128, height: 128)
            )
        } else {
            content
        }
    }
}

public extension View {
    func flareLibrariesDistortionWave(
        trigger: Int,
        snapshot: FlareDistortionWaveSnapshot? = nil,
        style: FlareDistortionWaveStyle = .verticalDown,
        source: CGRect? = nil,
        focus: CGPoint? = nil,
        appearance: FlareDistortionWaveAppearance = .dark,
        isEnabled: Bool = true
    ) -> some View {
        overlay {
            FlareLibrariesDistortionWaveOverlay(
                trigger: trigger,
                snapshot: snapshot,
                style: style,
                source: source,
                focus: focus,
                appearance: appearance,
                isEnabled: isEnabled
            )
            .ignoresSafeArea()
        }
    }
}

#if os(iOS)
@MainActor
public enum FlareDistortionWaveCapture {
    public static func activeKeyWindow() -> UIWindow? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let activeScene = scenes.first(where: { $0.activationState == .foregroundActive }) ?? scenes.first
        return activeScene?.windows.first(where: \.isKeyWindow)
            ?? activeScene?.windows.first(where: { !$0.isHidden && $0.windowLevel == .normal })
    }

    public static func displayCornerRadius(for window: UIWindow) -> Double {
        let top = window.safeAreaInsets.top
        let bottom = window.safeAreaInsets.bottom
        if top >= 54 {
            return 55.0
        }
        if top >= 44 {
            return 47.33
        }
        if bottom > 0 {
            return 22.0
        }
        return 0.0
    }

    public static func snapshot(of view: UIView?) -> UIImage? {
        guard let view, view.bounds.width > 1, view.bounds.height > 1 else {
            return nil
        }
        if view as? UIWindow == nil, view.window == nil {
            return nil
        }
        let format = UIGraphicsImageRendererFormat.default()
        format.opaque = view.isOpaque || view.backgroundColor != nil
        format.scale = min(max(view.traitCollection.displayScale, 1), 2)
        let renderer = UIGraphicsImageRenderer(bounds: view.bounds, format: format)
        return renderer.image { context in
            if !view.drawHierarchy(in: view.bounds, afterScreenUpdates: false) {
                view.layer.render(in: context.cgContext)
            }
        }
    }
}
#endif
