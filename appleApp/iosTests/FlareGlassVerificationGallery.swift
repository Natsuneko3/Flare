import SwiftUI

struct FlareGlassVerificationGallery: View {
    @State private var pending = FlareGlassActionActivity.idle
    @State private var published = FlareGlassActionActivity.idle

    var body: some View {
        VStack(alignment: .leading, spacing: 18) {
            Text("Liquid Glass").font(.largeTitle.bold())
            Text("Clear refraction").font(.headline)
            panel(aurora: false, height: 238) {
                VStack(spacing: 28) {
                    FlareGlassButton(size: .xl, action: {}) {
                        Label("Clear", systemImage: "sparkle")
                    }
                    FlareGlassCohesionRow(spacing: 1.5) {
                        FlareGlassButton(size: .lg, action: {}) { Image(systemName: "heart") }
                        FlareGlassButton(size: .lg, action: {}) { Image(systemName: "star") }
                    }
                }
            }
            Text("Action and group controls").font(.headline)
            panel(aurora: true, height: 288) {
                VStack(spacing: 16) {
                    actionButton(activity: .idle)
                    actionButton(activity: pending)
                    actionButton(activity: published)
                    FlareGlassButtonGroup(material: .clear) {
                        Button("Archive", action: {})
                        FlareGlassButtonGroupSeparator()
                        Button("Share", action: {})
                        FlareGlassButtonGroupSeparator()
                        Button("Report", action: {})
                    }
                }
            }
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .foregroundStyle(.white)
        .background(Color(red: 0.047, green: 0.054, blue: 0.095).ignoresSafeArea())
        .preferredColorScheme(.dark)
        .task {
            pending = .pending
            published = .pending
            try? await Task.sleep(for: .milliseconds(500))
            if !Task.isCancelled { published = .succeeded }
        }
    }

    private func actionButton(activity: FlareGlassActionActivity) -> some View {
        FlareGlassActionButton("Publish draft", pendingLabel: "Publishing…", successLabel: "Published",
                               symbol: "paperplane.fill", size: .lg, activity: activity) {}
    }

    private func panel<Content: View>(aurora: Bool, height: CGFloat, @ViewBuilder content: () -> Content) -> some View {
        FlareGlassBackdropMirror(surfaceColor: Color(red: 0.09, green: 0.12, blue: 0.19)) {
            Canvas { context, size in
                let w = size.width, h = size.height
                if aurora {
                    for (center, radius, color) in [
                        (CGPoint(x: w * 0.17, y: h * 0.16), w * 0.57, Color.indigo),
                        (CGPoint(x: w * 0.84, y: h * 0.48), w * 0.57, Color.teal),
                        (CGPoint(x: w * 0.25, y: h * 0.89), w * 0.51, Color.pink.opacity(0.85)),
                    ] {
                        let rect = Path(CGRect(origin: .zero, size: size))
                        context.fill(rect, with: .radialGradient(.init(colors: [color, color.opacity(0)]),
                                                                 center: center, startRadius: 0, endRadius: radius))
                    }
                } else {
                    context.fill(Path(ellipseIn: CGRect(x: w * 0.12, y: 14, width: 148, height: 148)),
                                 with: .color(Color(red: 0.97, green: 0.36, blue: 0.06)))
                    context.fill(Path(ellipseIn: CGRect(x: w * 0.52, y: 72, width: 154, height: 154)),
                                 with: .color(Color(red: 0.04, green: 0.64, blue: 0.72)))
                }
                let grid = Path { path in
                    for x in stride(from: CGFloat(0), through: w, by: 10) {
                        path.move(to: CGPoint(x: x, y: 0))
                        path.addLine(to: CGPoint(x: x, y: h))
                    }
                    for y in stride(from: CGFloat(0), through: h, by: 10) {
                        path.move(to: CGPoint(x: 0, y: y))
                        path.addLine(to: CGPoint(x: w, y: y))
                    }
                }
                context.stroke(grid, with: .color(.white.opacity(aurora ? 0.12 : 0.28)), lineWidth: 0.5)
            }
        } content: {
            content().frame(maxWidth: .infinity).frame(height: height)
        }
        .clipShape(RoundedRectangle(cornerRadius: 20))
    }
}
