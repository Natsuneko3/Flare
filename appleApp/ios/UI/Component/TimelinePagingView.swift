import SwiftUI
import UIKit
import KotlinSharedUI
import FlareAppleUI

struct UITimelinePagingView: View {
    @Environment(\.timelineAppearance.timelineDisplayMode) private var timelineDisplayMode
    @Environment(\.refresh) private var refreshAction: RefreshAction?
    let data: PagingState<UiTimelineV2>
    let detailStatusKey: MicroBlogKey?
    let key: String
    @Environment(\.timelineAccountID) private var accountID
    let topContentInset: CGFloat
    let allowGalleryMode: Bool
    let accessoryItems: [UITimelineCollectionViewAccessoryItem]
    let suppressInitialRefreshIndicator: Bool
    let columnPolicy: TimelineColumnPolicy
    let onIsAtTopChanged: (Bool) -> Void
    let refreshWaveTrigger: Int

    @State private var waveTrigger = 0
    @State private var waveSnapshot: UIImage?

    init(
        data: PagingState<UiTimelineV2>,
        detailStatusKey: MicroBlogKey?,
        key: String,
        topContentInset: CGFloat = 0,
        allowGalleryMode: Bool = false,
        accessoryItems: [UITimelineCollectionViewAccessoryItem] = [],
        suppressInitialRefreshIndicator: Bool = false,
        columnPolicy: TimelineColumnPolicy = .adaptive,
        onIsAtTopChanged: @escaping (Bool) -> Void = { _ in },
        refreshWaveTrigger: Int = 0
    ) {
        self.data = data
        self.detailStatusKey = detailStatusKey
        self.key = key
        self.topContentInset = topContentInset
        self.allowGalleryMode = allowGalleryMode
        self.accessoryItems = accessoryItems
        self.suppressInitialRefreshIndicator = suppressInitialRefreshIndicator
        self.columnPolicy = columnPolicy
        self.onIsAtTopChanged = onIsAtTopChanged
        self.refreshWaveTrigger = refreshWaveTrigger
    }

    var body: some View {
        Group {
            if allowGalleryMode && timelineDisplayMode == .gallery {
                UIGalleryTimelinePagingView(
                    data: data,
                    suppressInitialRefreshIndicator: suppressInitialRefreshIndicator,
                    onIsAtTopChanged: onIsAtTopChanged,
                    externalRefreshWaveTick: refreshWaveTrigger,
                    onUserRefresh: triggerRefreshWave
                )
                .id("\(accountID):\(key)")
                .ignoresSafeArea(edges: .vertical)
            } else {
                GeometryReader { proxy in
                    UITimelineCollectionView(
                        data: data,
                        detailStatusKey: detailStatusKey,
                        topContentInset: topContentInset,
                        columnCount: columnPolicy.columnCount(for: proxy.size.width),
                        accessoryItems: accessoryItems,
                        suppressInitialRefreshIndicator: suppressInitialRefreshIndicator,
                        onIsAtTopChanged: onIsAtTopChanged,
                        externalRefreshWaveTick: refreshWaveTrigger,
                        onUserRefresh: triggerRefreshWave
                    )
                    .id("\(accountID):\(key)")
                    .ignoresSafeArea(edges: .vertical)
                }
                .modifier(TimelineListBackground(columnPolicy: columnPolicy))
            }
        }
        .flareLibrariesDistortionWave(
            trigger: waveTrigger,
            snapshot: waveSnapshot,
            style: .vertical,
            isEnabled: refreshAction != nil || refreshWaveTrigger > 0
        )
    }

    private func triggerRefreshWave(_ snapshot: UIImage?) {
        waveSnapshot = snapshot
        waveTrigger += 1
    }
}
