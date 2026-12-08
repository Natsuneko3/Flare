import SwiftUI
import KotlinSharedUI
import FlareAppleCore

#if os(macOS)
import AppKit
#endif

struct FeedView: View {
    @Environment(\.openURL) private var openURL
    #if os(macOS)
    @ScaledMetric(relativeTo: .footnote) private var metaIconSize = NSFont.preferredFont(forTextStyle: .footnote).pointSize
    #else
    @ScaledMetric(relativeTo: .footnote) private var metaIconSize: CGFloat = 13
    #endif
    let data: UiTimelineV2.Feed
//    @State private var showDetail = false
    private var descriptionText: String? {
        guard let description = data.description_, !description.isEmpty else {
            return nil
        }
        return description
    }
    var body: some View {
        let desc = descriptionText
        VStack(
            alignment: .leading,
            spacing: 8
        ) {
            HStack(spacing: 8) {
                if let sourceIcon = data.source.media {
                    NetworkImage(data: sourceIcon, contentMode: .fill)
                        .frame(width: 20, height: 20)
                        .clipShape(RoundedRectangle(cornerRadius: 4, style: .continuous))
                }
                Text(data.source.name)
                    .flarePrimaryText()
                    .font(.footnote.weight(.medium))
                    .fixedSize(horizontal: false, vertical: true)
                Spacer()
                if data.translationDisplayState != .hidden {
                    TranslateStatusComponent(data: data.translationDisplayState, iconSize: metaIconSize)
                        .flareSecondaryText()
                }
                if let date = data.actualCreatedAt {
                    DateTimeText(data: date)
                        .font(.footnote)
                        .flareSecondaryText()
                }
            }
            if let title = data.title, !title.isEmpty {
                Text(title)
                    .font(.headline.weight(.semibold))
                    .flarePrimaryText()
                    .fixedSize(horizontal: false, vertical: true)
            }
            if desc != nil || data.media != nil {
                HStack(alignment: .top, spacing: 10) {
                    if let desc {
                        Text(desc)
                            .font(.subheadline)
                            .lineSpacing(2)
                            .flareSecondaryText()
                            .lineLimit(5)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                    if let image = data.media {
                        if desc != nil {
                            Color.clear
                                .frame(width: 80, height: 80)
                                .overlay {
                                    NetworkImage(data: image, contentMode: .fill)
                                        .scaledToFill()
                                        .allowsHitTesting(false)
                                }
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                .overlay {
                                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                                        .stroke(Color.flareSeparator.opacity(0.45), lineWidth: 0.5)
                                }
                                .accessibilityLabel(Text(verbatim: image.accessibleDescription))
                        } else {
                            Color.clear
                                .aspectRatio(16.0 / 9.0, contentMode: .fit)
                                .frame(maxWidth: .infinity)
                                .overlay {
                                    NetworkImage(data: image, contentMode: .fill)
                                        .scaledToFill()
                                        .allowsHitTesting(false)
                                }
                                .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                                .overlay {
                                    RoundedRectangle(cornerRadius: 16, style: .continuous)
                                        .stroke(Color.flareSeparator.opacity(0.45), lineWidth: 0.5)
                                }
                                .accessibilityLabel(Text(verbatim: image.accessibleDescription))
                        }
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .contentShape(Rectangle())
        .onTapGesture {
            data.onClicked(ClickContext(launcher: AppleUriLauncher(openUrl: openURL)))
        }
    }
}
