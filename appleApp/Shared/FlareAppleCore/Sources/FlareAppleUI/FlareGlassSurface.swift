import CoreGraphics
import Foundation
import Metal
import SwiftUI
#if canImport(FlareAppleCore)
import FlareAppleCore
#endif

public enum FlareGlassMaterial: Equatable, Sendable {
    case clear
    case tinted(Color)
}

nonisolated public enum FlareGlassSize: Sendable {
    case sm, md, lg, xl

    public var height: CGFloat {
        switch self {
        case .sm: 32
        case .md: 40
        case .lg: 48
        case .xl: 64
        }
    }
}

nonisolated public enum FlareGlassTempo: Equatable, Sendable {
    case `default`, quick
    var entrance: Double { self == .quick ? 0.25 : 0.40 }
}

struct FlareGlassBackdrop {
    let picture: AnyView
    let bounds: CGRect
    let surfaceColor: Color
}

private struct FlareGlassLensSample: Equatable {
    let lens: FlareGlassLens
    let light: CGFloat
}

private struct FlareGlassLensPreference: PreferenceKey {
    static let defaultValue: [UUID: FlareGlassLensSample] = [:]
    static func reduce(value: inout [UUID: FlareGlassLensSample], nextValue: () -> [UUID: FlareGlassLensSample]) {
        value.merge(nextValue(), uniquingKeysWith: { _, latest in latest })
    }
}

private extension EnvironmentValues {
    @Entry var flareGlassBackdrop: FlareGlassBackdrop? = nil
    @Entry var flareGlassLenses: [UUID: FlareGlassLensSample]? = nil
}

/// Draws a SwiftUI backdrop at its original coordinates inside the refracting lens.
/// The backdrop builder should describe a passive image or drawing.
public struct FlareGlassBackdropMirror<Backdrop: View, Content: View>: View {
    @State private var bounds = CGRect.zero
    @Environment(\.colorScheme) private var colorScheme
    private let surfaceColor: Color?
    private let backdrop: Backdrop
    private let content: Content

    public init(surfaceColor: Color? = nil, @ViewBuilder backdrop: () -> Backdrop, @ViewBuilder content: () -> Content) {
        self.surfaceColor = surfaceColor
        self.backdrop = backdrop()
        self.content = content()
    }

    public var body: some View {
        let base = surfaceColor ?? (colorScheme == .dark ? .black : .white)
        content
            .background { backdrop.background(base) }
            .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { bounds = $0 }
            .environment(\.flareGlassBackdrop, FlareGlassBackdrop(picture: AnyView(backdrop), bounds: bounds, surfaceColor: base))
    }
}

public struct FlareGlassCohesionScope<Content: View>: View {
    @State private var lenses: [UUID: FlareGlassLensSample] = [:]
    private let content: Content

    public init(@ViewBuilder content: () -> Content) { self.content = content() }

    public var body: some View {
        content
            .environment(\.flareGlassLenses, lenses)
            .onPreferenceChange(FlareGlassLensPreference.self) { lenses = $0 }
            .transformPreference(FlareGlassLensPreference.self) { $0 = [:] }
    }
}

public struct FlareGlassCohesionRow<Content: View>: View {
    private let spacing: CGFloat
    private let content: Content

    public init(spacing: CGFloat = 5, @ViewBuilder content: () -> Content) {
        self.spacing = spacing
        self.content = content()
    }

    public var body: some View {
        FlareGlassCohesionScope { HStack(spacing: spacing) { content } }
    }
}

@MainActor
enum FlareGlassShaders {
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
        let required = Set(["flareGlassMask", "flareGlassSurface", "flareGlassRefraction"])
        for bundle in bundles {
            if let library = try? device.makeDefaultLibrary(bundle: bundle),
               required.isSubset(of: library.functionNames) {
                return .bundle(bundle)
            }
        }
        return nil
    }()
}

private struct FlareGlassNeighbor {
    var lens: FlareGlassLens
    let softness: CGFloat
    let light: CGFloat
}

private struct FlareGlassShape {
    var body: FlareGlassLens
    var drop: CGPoint
    let dropRadius: CGFloat
    let bridge: CGFloat
    let neighbors: [FlareGlassNeighbor]

    private func melt(_ a: CGFloat, _ b: CGFloat, _ k: CGFloat) -> CGFloat {
        guard k > 0.0001 else { return min(a, b) }
        let h = min(1, max(0, 0.5 + 0.5 * (a - b) / k))
        return a + (b - a) * h - k * h * (1 - h)
    }

    private func distance(_ point: CGPoint) -> CGFloat {
        var d = body.distance(to: point)
        if dropRadius > 0 { d = melt(d, hypot(point.x - drop.x, point.y - drop.y) - dropRadius, bridge) }
        let own = d
        for neighbor in neighbors {
            let other = neighbor.lens.distance(to: point)
            if other < own { return max(-other + own, 0.01) }
            d = melt(d, other, neighbor.softness)
        }
        return d
    }

    func path() -> Path {
        let rect = CGRect(x: body.center.x - body.half.width, y: body.center.y - body.half.height,
                          width: body.half.width * 2, height: body.half.height * 2)
        let cut = CGRect(x: drop.x - dropRadius, y: drop.y - dropRadius, width: dropRadius * 2, height: dropRadius * 2)
        if neighbors.isEmpty && bridge <= 0.0001 {
            var path = Path(roundedRect: rect, cornerRadius: body.radius)
            if dropRadius > 0 { path.addEllipse(in: cut) }
            return path
        }

        // March horizontal scanlines through the same smooth unions as Metal.
        let own = dropRadius > 0 ? rect.union(cut) : rect
        let bounds = own.insetBy(dx: -max(2, bridge / 4), dy: -max(2, bridge / 4))
        let strideX: CGFloat = 1.25, strideY: CGFloat = 0.5
        var path = Path()
        var y = bounds.minY
        while y <= bounds.maxY {
            var x = bounds.minX
            var last = distance(CGPoint(x: x, y: y))
            var start: CGFloat?
            while x < bounds.maxX {
                let next = distance(CGPoint(x: x + strideX, y: y))
                if last >= 0, next < 0 { start = x + strideX * last / (last - next) }
                if last < 0, next >= 0, let start {
                    let end = x + strideX * last / (last - next)
                    path.addRect(CGRect(x: start, y: y - strideY / 2, width: end - start, height: strideY))
                }
                last = next
                x += strideX
            }
            y += strideY
        }
        return path
    }
}

struct FlareGlassSurface<Label: View>: View {
    @Environment(\.accessibilityReduceMotion) private var reducedMotion
    @Environment(\.isEnabled) private var enabled
    @Environment(\.layoutDirection) private var layoutDirection
    @Environment(\.flareGlassLenses) private var samples
    @State private var id = UUID()
    @State private var bounds = CGRect.zero
    @State private var engine: FlareGlassPhysics
    @GestureState private var touchAnchor: CGPoint?

    let material: FlareGlassMaterial
    let tint: CGFloat
    let clearTint: Color
    let pull: Bool
    let tempo: FlareGlassTempo
    let pressed: Bool
    let hasDrop: Bool
    let apart: Bool
    let pulse: Int
    let label: (FlareGlassPhysics.Geometry) -> Label

    init(material: FlareGlassMaterial, tint: CGFloat, pull: Bool, tempo: FlareGlassTempo,
         pressed: Bool, hasDrop: Bool = false, apart: Bool = false, pulse: Int = 0, clearTint: Color = .white,
         @ViewBuilder label: @escaping (FlareGlassPhysics.Geometry) -> Label) {
        self.material = material
        self.tint = tint
        self.clearTint = clearTint
        self.pull = pull
        self.tempo = tempo
        self.pressed = pressed
        self.hasDrop = hasDrop
        self.apart = apart
        self.pulse = pulse
        self.label = label
        _engine = State(initialValue: FlareGlassPhysics(apart: apart))
    }

    var body: some View {
        SwiftUI.TimelineView(.animation(paused: reducedMotion || !engine.isActive)) { frame in
            let geometry = engine.geometry(size: bounds.size, hasDrop: hasDrop, reduced: reducedMotion, reversed: layoutDirection == .rightToLeft)
            label(geometry)
                .background {
                    if bounds.width > 0, bounds.height > 0 {
                        FlareGlassOpticalSurface(material: material, tint: tint, clearTint: clearTint, bounds: bounds, geometry: geometry,
                                                engine: engine, neighbors: neighbors(for: geometry.lens))
                    }
                }
                .preference(key: FlareGlassLensPreference.self, value: sample(for: geometry.lens))
                .onChange(of: frame.date) { _, date in engine.advance(to: date.timeIntervalSinceReferenceDate, size: bounds.size) }
        }
        .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { bounds = $0 }
        .onChange(of: pressed) { _, pressed in
            guard !reducedMotion else { return }
            engine.updatePress(pressed: pressed, touchAnchor: touchAnchor, size: bounds.size)
        }
        .onChange(of: apart) { _, apart in
            if reducedMotion { engine = FlareGlassPhysics(apart: apart) }
            else { engine.separate(apart) }
        }
        .onChange(of: pulse) { _, _ in
            guard !reducedMotion else { return }
            engine.pulse(at: CGPoint(x: bounds.width / 2, y: bounds.height / 2), entrance: tempo.entrance)
        }
        .onChange(of: reducedMotion) { _, _ in engine = FlareGlassPhysics(apart: apart) }
        .onChange(of: touchAnchor) { _, anchor in
            guard !reducedMotion else { return }
            if anchor == nil { engine.release() }
            else { engine.updatePress(pressed: pressed, touchAnchor: anchor, size: bounds.size) }
        }
        .onContinuousHover { hover in
            guard enabled, !reducedMotion else { return }
            switch hover {
            case let .active(point): engine.hover(true, at: point)
            case .ended: engine.hover(false)
            }
        }
        .simultaneousGesture(
            // ButtonStyle handles stationary presses and taps. Start tracking only movement
            // so the surface does not recognize a drag on the same touch as a button tap.
            DragGesture(minimumDistance: 3)
                .updating($touchAnchor) { value, anchor, _ in anchor = value.startLocation }
                .onChanged { value in
                    guard enabled, !reducedMotion else { return }
                    engine.press(at: value.startLocation, replacingCenter: true)
                    engine.follow(value.location, size: bounds.size, pull: pull)
                }
                .onEnded { _ in engine.release() },
            including: enabled && !reducedMotion ? .all : .subviews
        )
    }

    private func sample(for lens: FlareGlassLens) -> [UUID: FlareGlassLensSample] {
        guard samples != nil, bounds.width > 0, bounds.height > 0 else { return [:] }
        let center = CGPoint(x: lens.center.x + bounds.minX, y: lens.center.y + bounds.minY)
        let energy = engine.light.value + engine.flashes.reduce(0) { $0 + max(0, $1.energy.value) }
        return [id: FlareGlassLensSample(lens: FlareGlassLens(center: center, half: lens.half), light: energy)]
    }

    private func neighbors(for lens: FlareGlassLens) -> [FlareGlassNeighbor] {
        guard let samples else { return [] }
        let global = CGPoint(x: lens.center.x + bounds.minX, y: lens.center.y + bounds.minY)
        return samples.compactMap { key, sample -> (CGFloat, FlareGlassNeighbor)? in
            guard key != id else { return nil }
            let other = sample.lens
            let x = abs(global.x - other.center.x), y = abs(global.y - other.center.y)
            // Treat a capsule as a line segment swept by a circle, so corners of the bounding boxes do not join early.
            let dx = max(0, x - (lens.half.width - lens.radius) - (other.half.width - other.radius))
            let dy = max(0, y - (lens.half.height - lens.radius) - (other.half.height - other.radius))
            let gap = hypot(dx, dy) - lens.radius - other.radius
            let height = 2 * min(lens.half.height, other.half.height)
            let soft = FlareGlassPhysics.cohesion(gap: gap, height: height)
            guard soft > 0, x + y > 0.01 else { return nil }
            let local = CGPoint(x: other.center.x - bounds.minX, y: other.center.y - bounds.minY)
            let light = sample.light * FlareGlassPhysics.transmittedLight(gap: gap, height: height)
            return (gap, FlareGlassNeighbor(lens: FlareGlassLens(center: local, half: other.half), softness: soft, light: light))
        }.sorted { $0.0 < $1.0 }.prefix(2).map(\.1)
    }
}

private struct FlareGlassOpticalSurface: View {
    @Environment(\.self) private var environment
    @Environment(\.flareGlassBackdrop) private var mirror
    @Environment(\.accessibilityReduceTransparency) private var reducedTransparency

    let material: FlareGlassMaterial
    let tint: CGFloat
    let clearTint: Color
    let bounds: CGRect
    let geometry: FlareGlassPhysics.Geometry
    let engine: FlareGlassPhysics
    let neighbors: [FlareGlassNeighbor]

    private var margin: CGFloat { 22 + max(bounds.width, bounds.height) * 0.12 }
    private var dark: Bool { environment.colorScheme == .dark }
    private var surfaceColor: Color {
        if case .tinted(let color) = material { return color }
        return dark ? .black : .white
    }

    var body: some View {
        let picture = CGSize(width: bounds.width + 2 * margin, height: bounds.height + 2 * margin)
        let lens = FlareGlassLens(center: shifted(geometry.lens.center), half: geometry.lens.half)
        let near = neighbors.map { neighbor in
            var neighbor = neighbor
            neighbor.lens.center = shifted(neighbor.lens.center)
            return neighbor
        }
        let shape = FlareGlassShape(body: lens, drop: shifted(geometry.dropCenter), dropRadius: geometry.dropRadius,
                                   bridge: geometry.dropBridge, neighbors: near)
        ZStack {
            if reducedTransparency {
                surfaceColor.mask { canvasMask(shape) }
            } else if let library = FlareGlassShaders.library {
                metal(library, shape: shape, size: picture)
            } else {
                fallback(shape)
            }
        }
        .frame(width: picture.width, height: picture.height)
        .position(x: bounds.width / 2, y: bounds.height / 2)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    private func shifted(_ point: CGPoint) -> CGPoint { CGPoint(x: point.x + margin, y: point.y + margin) }

    private func lensArgument(_ lens: FlareGlassLens?, inset: CGFloat) -> Shader.Argument {
        guard let lens else { return .float4(0, 0, 0, 0) }
        return .float4(lens.center.x + inset, lens.center.y + inset, lens.half.width, lens.half.height)
    }

    @ViewBuilder private func metal(_ library: ShaderLibrary, shape: FlareGlassShape, size: CGSize) -> some View {
        let n0 = shape.neighbors.first
        let n1 = shape.neighbors.dropFirst().first
        let mirrorBleed: CGFloat = material == .clear && mirror?.bounds.isEmpty == false ? 64 : 0
        let g: [Shader.Argument] = [lensArgument(shape.body, inset: mirrorBleed),
                                    .float4(shape.drop.x + mirrorBleed, shape.drop.y + mirrorBleed, shape.dropRadius, shape.bridge),
                                    lensArgument(n0?.lens, inset: mirrorBleed), lensArgument(n1?.lens, inset: mirrorBleed),
                                    .float4(n0?.softness ?? 0, n1?.softness ?? 0, n0?.light ?? 0, n1?.light ?? 0)]
        let clear = material == .clear
        let color = (clear ? clearTint : surfaceColor).resolve(in: environment)
        let pointer = shifted(engine.pointer)
        let anchor = shifted(engine.anchor)
        let longer = max(bounds.width, bounds.height)
        let lightRadius = min(180, max(36, 0.9 * longer))
        let light = max(0, engine.light.value) * (dark ? 0.16 : 0.30)
        let restingHeight = bounds.height / 120
        let press = min(1, max(0, engine.pressSpring.value))
        let amount = min(1, max(0, tint))
        let flashes = engine.flashes.map { flash -> Shader.Argument in
            let point = shifted(flash.point)
            let radius = min(lightRadius, bounds.height * (1.65 + max(0, flash.spread.value) * 3))
            return .float4(point.x + mirrorBleed, point.y + mirrorBleed, max(0, flash.energy.value), radius)
        }
        let optical = g + [
            .float4(restingHeight, press, clear ? 0 : 1, dark ? 1 : 0),
            .float4(color.red, color.green, color.blue, color.opacity * Float(amount)),
            .float4(pointer.x + mirrorBleed, pointer.y + mirrorBleed, engine.held || engine.hovering ? 1 : 0, 0),
            .float4(anchor.x + mirrorBleed, anchor.y + mirrorBleed, light, lightRadius),
        ] + flashes + Array(repeating: .float4(0, 0, 0, 1), count: 3 - flashes.count)

        if clear, let mirror, !mirror.bounds.isEmpty {
            let base = mirror.surfaceColor.resolve(in: environment)
            let surface: Shader.Argument = .float4(base.red, base.green, base.blue, 1)
            mirror.picture
                .frame(width: mirror.bounds.width, height: mirror.bounds.height)
                .position(x: mirror.bounds.midX - bounds.minX + margin + mirrorBleed,
                          y: mirror.bounds.midY - bounds.minY + margin + mirrorBleed)
                .frame(width: size.width + 2 * mirrorBleed, height: size.height + 2 * mirrorBleed)
                .drawingGroup()
                .layerEffect(Shader(function: library.flareGlassRefraction, arguments: optical + [surface]),
                             maxSampleOffset: CGSize(width: mirrorBleed, height: mirrorBleed))
                .frame(width: size.width, height: size.height)
        } else {
            if clear {
                Rectangle().fill(.ultraThinMaterial).mask {
                    Color.white.colorEffect(Shader(function: library.flareGlassMask, arguments: g))
                }
            }
            Color.white.colorEffect(Shader(function: library.flareGlassSurface, arguments: optical))
        }
    }

    private func canvasMask(_ shape: FlareGlassShape) -> some View {
        Canvas { context, _ in context.fill(shape.path(), with: .color(.white)) }
    }

    private func fallback(_ shape: FlareGlassShape) -> some View {
        ZStack {
            if material == .clear {
                Rectangle().fill(.ultraThinMaterial)
                clearTint.opacity(min(1, max(0, tint)))
            }
            else { surfaceColor.opacity(0.9 * min(1, max(0, tint))) }
            Canvas { context, size in
                let path = shape.path()
                let top = CGPoint(x: size.width / 2, y: shape.body.center.y - shape.body.half.height)
                let bottom = CGPoint(x: size.width / 2, y: shape.body.center.y + shape.body.half.height)
                context.fill(path, with: .linearGradient(Gradient(colors: [.black.opacity(0.08), .clear, .white.opacity(0.14)]), startPoint: top, endPoint: bottom))
                if shape.neighbors.isEmpty, shape.bridge == 0 {
                    context.stroke(path, with: .linearGradient(Gradient(colors: [.white.opacity(0.68), .white.opacity(0.08), .white.opacity(0.5)]), startPoint: top, endPoint: bottom), lineWidth: 1.1)
                }
                for flash in engine.flashes where flash.energy.value > 0 {
                    let glow = min(0.32, flash.energy.value * 0.09)
                    context.fill(path, with: .radialGradient(Gradient(colors: [.white.opacity(glow), .clear]), center: shifted(flash.point), startRadius: 0, endRadius: 20 + 32 * flash.spread.value))
                }
            }
        }
        .mask { canvasMask(shape) }
    }
}
