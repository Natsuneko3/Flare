package dev.dimension.flare.data.model.tab

import dev.dimension.flare.data.model.IconType
import dev.dimension.flare.data.model.appearance.AppearanceBag
import dev.dimension.flare.ui.model.UiIcon
import dev.dimension.flare.ui.model.UiText
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.protobuf.ProtoBuf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalSerializationApi::class)
class TimelineFilterConfigSerializationTest {
    @Test
    fun timelinePresentationRoundTripsFilterConfig() {
        val slot =
            TimelineSlot(
                id = "test",
                content =
                    TimelineSlotContent.Source(
                        TimelineSourceRef(
                            id = "source",
                            specId = "spec",
                            title = UiText.Raw("Timeline"),
                            icon = IconType.Material(UiIcon.Rss),
                            data = "encoded",
                        ),
                    ),
                presentation =
                    TimelinePresentation(
                        titleOverride = "Filtered timeline",
                        iconOverride = IconType.Material(UiIcon.Retweet),
                        enabled = false,
                        filterConfig =
                            TimelineFilterConfig(
                                excludedKinds = listOf(TimelinePostKind.Reply, TimelinePostKind.Repost),
                                excludedContents = listOf(TimelinePostContent.Image, TimelinePostContent.Video),
                            ),
                    ),
            )

        val decoded =
            ProtoBuf.decodeFromByteArray(
                TimelineSlot.serializer(),
                ProtoBuf.encodeToByteArray(TimelineSlot.serializer(), slot),
            )

        assertEquals(slot.presentation.filterConfig, decoded.presentation.filterConfig)
        assertTrue(decoded.presentation.includeInMixedTimeline)
    }

    @Test
    fun timelinePresentationDecodesMissingFilterConfigAsDefault() {
        val bytes =
            ProtoBuf.encodeToByteArray(
                LegacyTimelinePresentation.serializer(),
                LegacyTimelinePresentation(
                    titleOverride = "Legacy timeline",
                    iconOverride = IconType.Material(UiIcon.Rss),
                    enabled = false,
                ),
            )

        val decoded = ProtoBuf.decodeFromByteArray(TimelinePresentation.serializer(), bytes)

        assertEquals(TimelineFilterConfig(), decoded.filterConfig)
        assertEquals("Legacy timeline", decoded.titleOverride)
        assertEquals(false, decoded.enabled)
        assertTrue(decoded.includeInMixedTimeline)
    }

    @Test
    fun timelinePresentationRoundTripsIncludeInMixedTimelineAcrossProtoBufAndJson() {
        val excludedSlot =
            TimelineSlot(
                id = "pinterest",
                content =
                    TimelineSlotContent.Source(
                        TimelineSourceRef(
                            id = "pinterest",
                            specId = "pinterest.home",
                            title = UiText.Raw("Pinterest"),
                            icon = IconType.Material(UiIcon.Rss),
                            data = "0a03666f6f",
                        ),
                    ),
                presentation =
                    TimelinePresentation(
                        titleOverride = "Pinterest",
                        enabled = true,
                        filterConfig = TimelineFilterConfig(excludedKinds = listOf(TimelinePostKind.Repost)),
                        includeInMixedTimeline = false,
                    ),
            )
        val includedSlot =
            excludedSlot.copy(
                id = "home",
                presentation = excludedSlot.presentation.copy(includeInMixedTimeline = true),
            )
        val settings = TabSettingsV2(homeSlots = listOf(excludedSlot, includedSlot))

        val protoDecoded =
            ProtoBuf.decodeFromByteArray(
                TabSettingsV2.serializer(),
                ProtoBuf.encodeToByteArray(TabSettingsV2.serializer(), settings),
            )
        assertFalse(protoDecoded.homeSlots[0].presentation.includeInMixedTimeline)
        assertTrue(protoDecoded.homeSlots[1].presentation.includeInMixedTimeline)
        assertEquals(excludedSlot.presentation.filterConfig, protoDecoded.homeSlots[0].presentation.filterConfig)

        val jsonDecoded =
            Json.decodeFromString(
                TabSettingsV2.serializer(),
                Json.encodeToString(TabSettingsV2.serializer(), settings),
            )
        assertFalse(jsonDecoded.homeSlots[0].presentation.includeInMixedTimeline)
        assertTrue(jsonDecoded.homeSlots[1].presentation.includeInMixedTimeline)
    }

    @Test
    fun legacyTabSettingsV2WithoutIncludeInMixedTimelineDefaultsToTrue() {
        val legacySettings =
            LegacyTabSettingsV2WithoutIncludeInMixed(
                homeSlots =
                    listOf(
                        LegacyTimelineSlotWithoutIncludeInMixed(
                            id = "legacy-tab",
                            content =
                                TimelineSlotContent.Source(
                                    TimelineSourceRef(
                                        id = "legacy-tab",
                                        specId = "common.home",
                                        title = UiText.Raw("Home"),
                                        icon = IconType.Material(UiIcon.Home),
                                        data = "encoded",
                                    ),
                                ),
                            presentation =
                                LegacyTimelinePresentationWithFilter(
                                    titleOverride = "Home",
                                    enabled = true,
                                    filterConfig = TimelineFilterConfig(excludedKinds = listOf(TimelinePostKind.Reply)),
                                ),
                        ),
                    ),
            )

        val protoDecodedSlot =
            ProtoBuf
                .decodeFromByteArray(
                    TabSettingsV2.serializer(),
                    ProtoBuf.encodeToByteArray(LegacyTabSettingsV2WithoutIncludeInMixed.serializer(), legacySettings),
                ).homeSlots
                .single()
        assertTrue(protoDecodedSlot.presentation.includeInMixedTimeline)
        assertEquals(
            TimelineFilterConfig(excludedKinds = listOf(TimelinePostKind.Reply)),
            protoDecodedSlot.presentation.filterConfig,
        )

        val jsonDecodedSlot =
            Json
                .decodeFromString(
                    TabSettingsV2.serializer(),
                    Json.encodeToString(LegacyTabSettingsV2WithoutIncludeInMixed.serializer(), legacySettings),
                ).homeSlots
                .single()
        assertTrue(jsonDecodedSlot.presentation.includeInMixedTimeline)
    }

    @Test
    fun uiTabItemPreservesIncludeInMixedTimelineAndUpdatesSystemMixedContentSourceKey() {
        val first =
            UiSourceTimelineTabItem(
                id = "tab-1",
                source =
                    TimelineSourceRef(
                        id = "tab-1",
                        specId = "common.home",
                        title = UiText.Raw("First"),
                        icon = IconType.Material(UiIcon.Home),
                        data = "01",
                    ),
                presentation = TimelinePresentation(),
                title = UiText.Raw("First"),
                icon = IconType.Material(UiIcon.Home),
                appearancePatch = null,
                enabled = true,
            )
        val second =
            UiSourceTimelineTabItem(
                id = "tab-2",
                source =
                    TimelineSourceRef(
                        id = "tab-2",
                        specId = "common.home",
                        title = UiText.Raw("Second"),
                        icon = IconType.Material(UiIcon.Home),
                        data = "02",
                    ),
                presentation = TimelinePresentation(),
                title = UiText.Raw("Second"),
                icon = IconType.Material(UiIcon.Home),
                appearancePatch = null,
                enabled = true,
            )

        val initialTabs = listOf(first, second).withSystemHomeMixedTimelineEnabled(enabled = true)
        val initialSystemMixed = initialTabs.first { it.isSystemHomeMixedTimeline }

        val excludedSecond = second.withIncludeInMixedTimeline(false)
        assertFalse(excludedSecond.includeInMixedTimeline)
        assertTrue(excludedSecond.enabled)
        assertEquals(second.contentSourceKey, excludedSecond.contentSourceKey)

        val renamedExcludedSecond =
            excludedSecond.withPresentationOverrides(
                title = "Renamed Second",
                icon = IconType.Material(UiIcon.List),
            )
        assertFalse(renamedExcludedSecond.includeInMixedTimeline)

        val updatedTabs = listOf(first, excludedSecond).withSystemHomeMixedTimelineEnabled(enabled = true)
        val updatedSystemMixed = updatedTabs.first { it.isSystemHomeMixedTimeline }
        assertNotEquals(initialSystemMixed.contentSourceKey, updatedSystemMixed.contentSourceKey)
    }
}

@Serializable
private data class LegacyTimelinePresentation(
    val titleOverride: String? = null,
    val iconOverride: IconType? = null,
    val appearanceOverride: AppearanceBag? = null,
    val enabled: Boolean = true,
)

@Serializable
private data class LegacyTimelinePresentationWithFilter(
    val titleOverride: String? = null,
    val iconOverride: IconType? = null,
    val appearanceOverride: AppearanceBag? = null,
    val enabled: Boolean = true,
    val filterConfig: TimelineFilterConfig = TimelineFilterConfig(),
)

@Serializable
private data class LegacyTimelineSlotWithoutIncludeInMixed(
    val id: String,
    val content: TimelineSlotContent,
    val presentation: LegacyTimelinePresentationWithFilter = LegacyTimelinePresentationWithFilter(),
)

@Serializable
private data class LegacyTabSettingsV2WithoutIncludeInMixed(
    val homeSlots: List<LegacyTimelineSlotWithoutIncludeInMixed> = emptyList(),
)
