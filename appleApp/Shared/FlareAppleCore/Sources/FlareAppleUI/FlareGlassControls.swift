import CoreGraphics
import Foundation
import SwiftUI

public extension ToolbarContent {
    /// Keeps the toolbar from drawing a second lens around custom glass controls.
    @ToolbarContentBuilder func flareGlassToolbarItem() -> some ToolbarContent {
        if #available(iOS 26, macOS 26, *) {
            sharedBackgroundVisibility(.hidden)
        } else {
            self
        }
    }
}

struct FlareGlassForeground: ViewModifier {
    @Environment(\.self) private var environment
    let material: FlareGlassMaterial

    func body(content: Content) -> some View {
        if case let .tinted(color) = material {
            let c = color.resolve(in: environment)
            let luma = c.linearRed * 0.2126 + c.linearGreen * 0.7152 + c.linearBlue * 0.0722
            content.foregroundStyle(luma > 0.18 ? .black : .white)
        } else {
            content
        }
    }
}

/// A glass lens, with the same Button semantics as the SwiftUI control it wraps.
public struct FlareGlassButton<Label: View>: View {
    let material: FlareGlassMaterial
    let size: FlareGlassSize
    let tint: CGFloat
    let pull: Bool
    let tempo: FlareGlassTempo
    let action: () -> Void
    let label: Label

    public init(material: FlareGlassMaterial = .clear, size: FlareGlassSize = .md, tint: CGFloat? = nil,
                pull: Bool = true, tempo: FlareGlassTempo = .default, action: @escaping () -> Void,
                @ViewBuilder label: () -> Label) {
        self.material = material
        self.size = size
        self.tint = tint ?? (material == .clear ? 0 : 1)
        self.pull = pull
        self.tempo = tempo
        self.action = action
        self.label = label()
    }

    public var body: some View {
        Button(action: action) { label }
            .buttonStyle(FlareGlassControlStyle(material: material, size: size, tint: tint, pull: pull, tempo: tempo))
    }
}

struct FlareGlassControlStyle: ButtonStyle {
    @Environment(\.isEnabled) private var enabled
    let material: FlareGlassMaterial
    let size: FlareGlassSize
    let tint: CGFloat
    let pull: Bool
    let tempo: FlareGlassTempo

    func makeBody(configuration: Configuration) -> some View {
        FlareGlassSurface(material: material, tint: tint, pull: pull, tempo: tempo, pressed: configuration.isPressed && enabled) { geometry in
            configuration.label
                .font(.body.weight(.semibold))
                .padding(.horizontal, size.height / 3)
                .frame(minWidth: size.height, minHeight: size.height)
                .scaleEffect(geometry.labelScale)
                .offset(x: geometry.translation.x, y: geometry.translation.y)
                .contentShape(Capsule())
        }
        .modifier(FlareGlassForeground(material: material))
        .opacity(enabled ? 1 : 0.48)
    }
}

public struct FlareGlassSwap: View {
    @Environment(\.accessibilityReduceMotion) private var reducedMotion
    @State private var current: String
    @State private var generation = 0
    @State private var visible = true
    let text: String
    let tempo: FlareGlassTempo

    public init(_ text: String, tempo: FlareGlassTempo = .default) {
        self.text = text
        self.tempo = tempo
        _current = State(initialValue: text)
    }

    public var body: some View {
        Text(verbatim: current)
            .hidden()
            .overlay {
                // Keeping the semantic text as the layout reference preserves its width and accessibility.
                if generation == 0 || reducedMotion {
                    Text(verbatim: current).fixedSize()
                } else {
                    HStack(spacing: 0) {
                        ForEach(Array(flareGlassCharacters(current).enumerated()), id: \.offset) { item in
                            Text(verbatim: item.element)
                                .fixedSize()
                                .opacity(visible ? 1 : 0)
                                .blur(radius: visible ? 0 : 10)
                                .brightness(visible ? 0 : -1)
                                .animation(entrance.delay(Double(item.offset) * 0.01), value: visible)
                        }
                    }
                    .fixedSize()
                    .padding(16)
                    .mask(edgeMask)
                    .padding(-16)
                    .id(generation)
                    .task(id: generation) {
                        await Task.yield()
                        if !Task.isCancelled { visible = true }
                    }
                }
            }
            .accessibilityRepresentation { Text(verbatim: current) }
            .onChange(of: text) { _, next in
                current = next
                generation &+= 1
                visible = false
            }
    }

    private var entrance: Animation {
        if tempo == .quick { return .timingCurve(0.23, 1, 0.32, 1, duration: tempo.entrance) }
        return .easeOut(duration: tempo.entrance)
    }

    private var edgeMask: some View {
        GeometryReader { proxy in
            let x = min(0.5, 8 / max(1, proxy.size.width))
            let y = min(0.5, 8 / max(1, proxy.size.height))
            LinearGradient(stops: [.init(color: .clear, location: 0), .init(color: .white, location: x),
                                   .init(color: .white, location: 1 - x), .init(color: .clear, location: 1)], startPoint: .leading, endPoint: .trailing)
                .mask {
                    LinearGradient(stops: [.init(color: .clear, location: 0), .init(color: .white, location: y),
                                           .init(color: .white, location: 1 - y), .init(color: .clear, location: 1)], startPoint: .top, endPoint: .bottom)
                }
        }
    }
}

private struct FlareGlassIconSwap<Icon: View>: View {
    @Environment(\.accessibilityReduceMotion) private var reducedMotion
    @State private var visible = false
    let animated: Bool
    let tempo: FlareGlassTempo
    let icon: Icon

    var body: some View {
        let shown = visible || reducedMotion || !animated
        icon.opacity(shown ? 1 : 0).blur(radius: shown ? 0 : 3).offset(y: shown ? 0 : 4)
            .task {
                guard animated else { return }
                await Task.yield()
                if !Task.isCancelled { withAnimation(.easeOut(duration: tempo.entrance)) { visible = true } }
            }
    }
}

public enum FlareGlassActionActivity: Equatable, Sendable {
    case idle, pending, succeeded, failed
}

/// Initiates work once and ignores completions invalidated by a reset or a newer run.
/// Supply `activity` for work owned by a presenter that reports its own lifecycle.
public struct FlareGlassActionButton: View {
    @Environment(\.isEnabled) private var enabled
    @State private var state = FlareGlassActionState()
    @State private var task: Task<Void, Never>?
    @State private var timedReset: Task<Void, Never>?
    @State private var pulse = 0
    @State private var hasRun = false

    let label: String
    let pendingLabel: String
    let successLabel: String
    let errorLabel: String?
    let symbol: String
    let size: FlareGlassSize
    let material: FlareGlassMaterial
    let tint: CGFloat
    let pull: Bool
    let tempo: FlareGlassTempo
    let resetAfter: Duration?
    let resetKey: AnyHashable?
    let activity: FlareGlassActionActivity?
    let fillsWidth: Bool
    let onSuccess: () -> Void
    let action: @MainActor () async throws -> Void

    public init(_ label: String, pendingLabel: String, successLabel: String, errorLabel: String? = nil,
                symbol: String = "arrow.right", size: FlareGlassSize = .md, material: FlareGlassMaterial = .clear,
                tint: CGFloat? = nil, pull: Bool = true, tempo: FlareGlassTempo = .default,
                resetAfter: Duration? = nil, resetKey: AnyHashable? = nil, activity: FlareGlassActionActivity? = nil,
                fillsWidth: Bool = false, onSuccess: @escaping () -> Void = {}, action: @escaping @MainActor () async throws -> Void) {
        self.label = label
        self.pendingLabel = pendingLabel
        self.successLabel = successLabel
        self.errorLabel = errorLabel
        self.symbol = symbol
        self.size = size
        self.material = material
        self.tint = tint ?? (material == .clear ? 0 : 1)
        self.pull = pull
        self.tempo = tempo
        self.resetAfter = resetAfter
        self.resetKey = resetKey
        self.activity = activity
        self.fillsWidth = fillsWidth
        self.onSuccess = onSuccess
        self.action = action
    }

    private var title: String {
        switch state.phase {
        case .idle: label
        case .pending: pendingLabel
        case .success: successLabel
        case .error: errorLabel ?? label
        }
    }

    public var body: some View {
        Button(action: run) {
            FlareGlassSwap(title, tempo: tempo)
        }
        .buttonStyle(FlareGlassActionStyle(material: material, tint: tint, pull: pull, tempo: tempo, size: size,
                                          phase: state.phase, pulse: pulse, symbol: symbol, hasRun: hasRun, fillsWidth: fillsWidth))
        .allowsHitTesting(state.isApart)
        .accessibilityLabel(Text(verbatim: label))
        .accessibilityValue(Text(verbatim: state.phase == .idle ? "" : title))
        .onChange(of: resetKey) { _, _ in reset() }
        .onChange(of: activity, initial: true) { _, next in
            guard let next else { return }
            switch next {
            case .pending:
                if state.isApart { _ = state.begin(); hasRun = true }
            case .succeeded, .failed:
                complete(state.generation, succeeded: next == .succeeded)
            case .idle:
                if state.phase == .pending { reset() }
            }
        }
        .onDisappear {
            task?.cancel()
            timedReset?.cancel()
            state.reset()
        }
    }

    private func run() {
        guard enabled, let generation = state.begin() else { return }
        hasRun = true
        task = Task {
            do {
                try await action()
                if activity == nil { complete(generation, succeeded: true) }
            } catch {
                complete(generation, succeeded: false)
            }
        }
    }

    private func complete(_ generation: Int, succeeded: Bool) {
        guard !Task.isCancelled, state.finish(generation, succeeded: succeeded) else { return }
        if succeeded {
            pulse &+= 1
            onSuccess()
            if let resetAfter {
                timedReset = Task {
                    try? await Task.sleep(for: resetAfter)
                    if !Task.isCancelled, state.generation == generation { reset() }
                }
            }
        }
    }

    private func reset() {
        timedReset?.cancel()
        state.reset()
    }
}

private struct FlareGlassActionStyle: ButtonStyle {
    @Environment(\.isEnabled) private var enabled
    @Environment(\.layoutDirection) private var direction
    let material: FlareGlassMaterial
    let tint: CGFloat
    let pull: Bool
    let tempo: FlareGlassTempo
    let size: FlareGlassSize
    let phase: FlareGlassActionState.Phase
    let pulse: Int
    let symbol: String
    let hasRun: Bool
    let fillsWidth: Bool

    func makeBody(configuration: Configuration) -> some View {
        let height = size.height
        let apart = phase == .idle || phase == .error
        FlareGlassSurface(material: material, tint: tint, pull: pull, tempo: tempo, pressed: configuration.isPressed && enabled,
                          hasDrop: true, apart: apart, pulse: pulse) { geometry in
            configuration.label
                .font(.body.weight(.semibold))
                .lineLimit(1)
                .padding(.leading, height * 0.40)
                .padding(.trailing, height * (0.90 + 0.725 * geometry.separation))
                .frame(minWidth: height * 2.35, maxWidth: fillsWidth ? .infinity : nil, minHeight: height)
                .scaleEffect(geometry.labelScale, anchor: direction == .leftToRight ? .leading : .trailing)
                .offset(x: geometry.translation.x, y: geometry.translation.y)
                .overlay {
                    FlareGlassIconSwap(animated: hasRun, tempo: tempo, icon: icon)
                        .id(phase)
                        .frame(width: height, height: height)
                        .position(geometry.dropCenter)
                        .accessibilityHidden(true)
                }
                .contentShape(Rectangle())
        }
        .modifier(FlareGlassForeground(material: material))
        .opacity(enabled || !apart ? 1 : 0.48)
    }

    @ViewBuilder private var icon: some View {
        switch phase {
        case .pending: FlareGlassSpinner()
        case .success: FlareGlassCheck()
        case .idle, .error:
            Image(systemName: symbol).font(.system(size: size.height * 0.36, weight: .semibold))
        }
    }
}

private struct FlareGlassSpinner: View {
    @Environment(\.accessibilityReduceMotion) private var reducedMotion
    @State private var started = Date.now

    var body: some View {
        SwiftUI.TimelineView(.animation(paused: reducedMotion)) { frame in
            let angle = reducedMotion ? 0 : frame.date.timeIntervalSince(started) * 360 / 0.78
            Circle().trim(from: 0, to: 0.72)
                .stroke(style: StrokeStyle(lineWidth: 1.8, lineCap: .round))
                .frame(width: 15, height: 15)
                .rotationEffect(.degrees(angle))
        }
    }
}

private struct FlareGlassCheck: View {
    @Environment(\.accessibilityReduceMotion) private var reducedMotion
    @State private var progress = 0.0

    var body: some View {
        Path { path in
            path.move(to: CGPoint(x: 2, y: 9))
            path.addLine(to: CGPoint(x: 7, y: 14))
            path.addLine(to: CGPoint(x: 16, y: 4))
        }
        .trim(from: 0, to: reducedMotion ? 1 : progress)
        .stroke(style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
        .frame(width: 18, height: 18)
        .task {
            await Task.yield()
            if !Task.isCancelled {
                withAnimation(.timingCurve(0.22, 1, 0.36, 1, duration: 0.42).delay(0.12)) { progress = 1 }
            }
        }
    }
}

private struct FlareGlassGroupPress: PreferenceKey {
    static let defaultValue = false
    static func reduce(value: inout Bool, nextValue: () -> Bool) { value = value || nextValue() }
}

private extension EnvironmentValues {
    @Entry var flareGlassGroupAxis: Axis = .horizontal
    @Entry var flareGlassGroupHeight: CGFloat = 40
}

public struct FlareGlassButtonGroup<Content: View>: View {
    @State private var pressed = false
    let axis: Axis
    let material: FlareGlassMaterial
    let size: FlareGlassSize
    let content: Content

    public init(axis: Axis = .horizontal, material: FlareGlassMaterial = .tinted(.white), size: FlareGlassSize = .md,
                @ViewBuilder content: () -> Content) {
        self.axis = axis
        self.material = material
        self.size = size
        self.content = content()
    }

    public var body: some View {
        FlareGlassSurface(material: material, tint: material == .clear ? 0 : 1, pull: true, tempo: .default, pressed: pressed) { geometry in
            let layout = axis == .horizontal ? AnyLayout(HStackLayout(spacing: 0)) : AnyLayout(VStackLayout(spacing: 0))
            layout { content }
                .buttonStyle(FlareGlassGroupItemStyle())
                .scaleEffect(geometry.labelScale)
                .offset(x: geometry.translation.x, y: geometry.translation.y)
                .onPreferenceChange(FlareGlassGroupPress.self) { pressed = $0 }
        }
        .modifier(FlareGlassForeground(material: material))
        .environment(\.flareGlassGroupAxis, axis)
        .environment(\.flareGlassGroupHeight, size.height)
    }
}

private struct FlareGlassGroupItemStyle: ButtonStyle {
    @Environment(\.flareGlassGroupHeight) private var height
    @Environment(\.isEnabled) private var enabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .padding(.horizontal, height * 0.26)
            .frame(minWidth: height, minHeight: height)
            .contentShape(Rectangle())
            .opacity(enabled ? (configuration.isPressed ? 0.70 : 1) : 0.45)
            .preference(key: FlareGlassGroupPress.self, value: configuration.isPressed && enabled)
    }
}

public struct FlareGlassButtonGroupSeparator: View {
    @Environment(\.flareGlassGroupAxis) private var axis
    @Environment(\.flareGlassGroupHeight) private var height
    public init() {}

    public var body: some View {
        Rectangle().fill(.primary.opacity(0.16))
            .frame(width: axis == .horizontal ? 1 : height * 0.6, height: axis == .vertical ? 1 : height * 0.6)
            .accessibilityHidden(true)
    }
}

public struct FlareGlassReveal<Icon: View>: View {
    @Environment(\.accessibilityReduceMotion) private var reducedMotion
    @State private var hovering = false
    @State private var pressing = false
    @State private var held = false
    @State private var hide: Task<Void, Never>?
    let title: String
    let action: () -> Void
    let icon: Icon

    public init(_ title: String, action: @escaping () -> Void, @ViewBuilder icon: () -> Icon) {
        self.title = title
        self.action = action
        self.icon = icon()
    }

    public var body: some View {
        let expanded = hovering || pressing || held
        Button {
            retainReveal()
            action()
        } label: {
            HStack(spacing: expanded ? 6 : 0) {
                icon.accessibilityHidden(true)
                Text(verbatim: title)
                    .fixedSize()
                    .frame(width: expanded ? nil : 0, alignment: .leading)
                    .clipped()
                    .opacity(expanded ? 1 : 0)
            }
            .animation(reducedMotion ? nil : .timingCurve(0.4, 0, 0.6, 1, duration: 0.32), value: expanded)
        }
        .accessibilityLabel(Text(verbatim: title))
        .onPreferenceChange(FlareGlassGroupPress.self) { pressed in
            if pressing && !pressed { retainReveal() }
            pressing = pressed
        }
        .onHover { over in
            if !over && hovering { retainReveal() }
            hovering = over
        }
        .onDisappear { hide?.cancel() }
    }

    private func retainReveal() {
        hide?.cancel()
        held = true
        hide = Task {
            try? await Task.sleep(for: .seconds(1.2))
            if !Task.isCancelled { held = false }
        }
    }
}
