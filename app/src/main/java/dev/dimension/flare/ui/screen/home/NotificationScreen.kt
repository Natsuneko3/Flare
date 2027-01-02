package dev.dimension.flare.ui.screen.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.Badge
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LeadingIconTab
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import compose.icons.FontAwesomeIcons
import compose.icons.fontawesomeicons.Solid
import compose.icons.fontawesomeicons.solid.CaretDown
import compose.icons.fontawesomeicons.solid.Check
import dev.dimension.flare.R
import dev.dimension.flare.common.isRefreshing
import dev.dimension.flare.data.datasource.microblog.NotificationFilter
import dev.dimension.flare.data.model.BottomBarBehavior
import dev.dimension.flare.data.model.TimelineDisplayMode
import dev.dimension.flare.model.MicroBlogKey
import dev.dimension.flare.ui.component.AvatarComponent
import dev.dimension.flare.ui.component.FAIcon
import dev.dimension.flare.ui.component.FlareDropdownMenu
import dev.dimension.flare.ui.component.FlareScaffold
import dev.dimension.flare.ui.component.FlareTopAppBar
import dev.dimension.flare.ui.component.LocalGlobalAppearance
import dev.dimension.flare.ui.component.LocalTimelineAppearance
import dev.dimension.flare.ui.component.RefreshContainer
import dev.dimension.flare.ui.component.SnapTimelineToTopOnRefreshEffect
import dev.dimension.flare.ui.component.firstTimelinePostKey
import dev.dimension.flare.ui.component.platform.isCompatScreen
import dev.dimension.flare.ui.component.rememberTimelineRefreshTopTracker
import dev.dimension.flare.ui.component.status.LazyStatusVerticalStaggeredGrid
import dev.dimension.flare.ui.component.status.status
import dev.dimension.flare.ui.model.onSuccess
import dev.dimension.flare.ui.presenter.home.AllNotificationPresenter
import dev.dimension.flare.ui.presenter.home.NotificationAccountItem
import dev.dimension.flare.ui.presenter.invoke
import dev.dimension.flare.ui.theme.isLightTheme
import dev.dimension.flare.ui.theme.screenHorizontalPadding
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.launch
import moe.tlaster.precompose.molecule.producePresenter

private const val MAX_INLINE_COMPACT_NOTIFICATION_ACCOUNTS = 3
private const val MAX_INLINE_WIDE_NOTIFICATION_ACCOUNTS = 6

internal fun shouldUseNotificationAccountDropdown(
    accountCount: Int,
    isCompactScreen: Boolean,
): Boolean {
    val maxInline =
        if (isCompactScreen) {
            MAX_INLINE_COMPACT_NOTIFICATION_ACCOUNTS
        } else {
            MAX_INLINE_WIDE_NOTIFICATION_ACCOUNTS
        }
    return accountCount > maxInline
}

@OptIn(
    ExperimentalMaterial3Api::class,
)
@Composable
internal fun NotificationScreen() {
    val state by producePresenter(key = "notification") {
        presenter()
    }
    val lazyListState = rememberLazyStaggeredGridState()
    val refreshTopTracker = rememberTimelineRefreshTopTracker()
    val isCompatScreen = isCompatScreen()
    val topAppBarScrollBehavior =
        if (LocalGlobalAppearance.current.bottomBarBehavior == BottomBarBehavior.AlwaysShow) {
            TopAppBarDefaults.pinnedScrollBehavior()
        } else {
            TopAppBarDefaults.enterAlwaysScrollBehavior()
        }
    SnapTimelineToTopOnRefreshEffect(
        lazyListState = lazyListState,
        isRefreshing = state.timeline.isRefreshing,
        headItemKey = state.timeline.firstTimelinePostKey(),
        tracker = refreshTopTracker,
        topAppBarScrollBehavior = topAppBarScrollBehavior,
    )
    RegisterTabCallback(
        lazyListState = lazyListState,
        onRefresh = {
            refreshTopTracker.notifyRefreshRequested()
            state.refresh()
        },
    )
    FlareScaffold(
        topBar = {
            FlareTopAppBar(
                colors =
                    when (LocalTimelineAppearance.current.timelineDisplayMode) {
                        TimelineDisplayMode.Plain if isLightTheme() && isCompatScreen() -> {
                            TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                scrolledContainerColor = MaterialTheme.colorScheme.surface,
                                actionIconContentColor = MaterialTheme.colorScheme.primary,
                            )
                        }

                        else -> {
                            TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                                scrolledContainerColor = MaterialTheme.colorScheme.background,
                                actionIconContentColor = MaterialTheme.colorScheme.primary,
                            )
                        }
                    },
                title = {
                    if (state.canSwitchAccount && shouldUseNotificationAccountDropdown(state.notifications.size, isCompatScreen)) {
                        NotificationAccountDropdown(
                            accounts = state.notifications,
                            selectedAccountKey = state.selectedAccountKey,
                            onSelectAccount = { state.setAccount(it.profile) },
                        )
                    } else if (state.canSwitchAccount) {
                        SecondaryScrollableTabRow(
                            containerColor = Color.Transparent,
                            modifier =
                                Modifier
                                    .fillMaxWidth(),
                            selectedTabIndex = state.selectedAccountIndex.coerceAtLeast(0),
                            edgePadding = 0.dp,
                            divider = { },
                            indicator = {
                                if (state.selectedAccountIndex >= 0) {
                                    TabRowDefaults.SecondaryIndicator(
                                        Modifier.tabIndicatorOffset(
                                            state.selectedAccountIndex,
                                            matchContentSize = false,
                                        ),
                                    )
                                }
                            },
                            minTabWidth = 48.dp,
                        ) {
                            state.notifications.forEach { item ->
                                val account = item.profile
                                val badge = item.badge
                                LeadingIconTab(
                                    selectedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    unselectedContentColor = LocalContentColor.current,
                                    selected = state.selectedAccountKey == account.key,
                                    onClick = {
                                        state.setAccount(account)
                                    },
                                    text = {
                                        Text(
                                            text = account.handle.display,
                                            maxLines = 1,
                                        )
                                    },
                                    icon = {
                                        Box(
                                            contentAlignment = Alignment.BottomEnd,
                                        ) {
                                            AvatarComponent(
                                                account.avatar,
                                                size = 24.dp,
                                            )
                                            if (badge > 0) {
                                                Badge {
                                                    Text(
                                                        text = badge.toString(),
                                                        maxLines = 1,
                                                        style = MaterialTheme.typography.labelSmall,
                                                    )
                                                }
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    } else {
                        Text(text = stringResource(id = R.string.home_tab_notifications_title))
                    }
                },
                scrollBehavior = topAppBarScrollBehavior,
                actions = {
                    if (!isCompatScreen) {
                        state.supportedNotificationFilters.onSuccess { filters ->
                            if (filters.size > 1) {
                                NotificationFilterSelector(
                                    filters,
                                    state.selectedFilter,
                                    onFilterChanged = {
                                        state.setFilter(it)
                                    },
                                    modifier =
                                        Modifier
                                            .padding(horizontal = screenHorizontalPadding),
                                )
                            }
                        }
                    }
                },
            )
        },
        modifier = Modifier.nestedScroll(topAppBarScrollBehavior.nestedScrollConnection),
    ) { contentPadding ->
        RefreshContainer(
            indicatorPadding = contentPadding,
            onRefresh = {
                refreshTopTracker.notifyRefreshRequested()
                state.refresh()
            },
            isRefreshing = state.timeline.isRefreshing,
            content = {
                LazyStatusVerticalStaggeredGrid(
                    state = lazyListState,
                    contentPadding = contentPadding,
                ) {
                    if (isCompatScreen) {
                        state.supportedNotificationFilters.onSuccess {
                            if (it.size > 1) {
                                item(
                                    span = StaggeredGridItemSpan.FullLine,
                                ) {
                                    Box(
                                        modifier =
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = screenHorizontalPadding),
                                        contentAlignment = Alignment.CenterStart,
                                    ) {
                                        NotificationFilterSelector(
                                            it,
                                            state.selectedFilter,
                                            onFilterChanged = {
                                                state.setFilter(it)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    status(state.timeline)
                }
            },
        )
    }
}

@Composable
private fun NotificationAccountDropdown(
    accounts: ImmutableList<NotificationAccountItem>,
    selectedAccountKey: MicroBlogKey?,
    onSelectAccount: (NotificationAccountItem) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = accounts.firstOrNull { it.profile.key == selectedAccountKey } ?: accounts.firstOrNull() ?: return
    val totalUnread = accounts.sumOf { it.badge.coerceAtLeast(0) }
    val description = stringResource(R.string.notification_switch_account_description, selected.profile.handle.display)
    Box {
        TextButton(
            onClick = { expanded = true },
            modifier = Modifier.semantics { contentDescription = description },
        ) {
            AvatarComponent(selected.profile.avatar, size = 24.dp)
            Column(modifier = Modifier.weight(1f, fill = false).padding(horizontal = 8.dp)) {
                Text(text = selected.profile.handle.display, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (totalUnread > 0) {
                    Text(
                        text = stringResource(R.string.notification_unread_count, totalUnread),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            FAIcon(imageVector = FontAwesomeIcons.Solid.CaretDown, contentDescription = null)
        }
        FlareDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 220.dp, max = 320.dp),
        ) {
            accounts.forEach { item ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(text = item.profile.handle.display, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (item.badge > 0) {
                                Text(
                                    text = stringResource(R.string.notification_unread_count, item.badge),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    },
                    leadingIcon = { AvatarComponent(item.profile.avatar, size = 24.dp) },
                    trailingIcon = {
                        if (item.profile.key == selected.profile.key) {
                            FAIcon(imageVector = FontAwesomeIcons.Solid.Check, contentDescription = stringResource(R.string.selected))
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelectAccount(item)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NotificationFilterSelector(
    filters: ImmutableList<NotificationFilter>,
    selectedFilter: NotificationFilter?,
    onFilterChanged: (NotificationFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        filters.forEach { filter ->
            FilterChip(
                selected = filter == selectedFilter,
                onClick = {
                    onFilterChanged(filter)
                },
                label = {
                    Text(stringResource(id = filter.title))
                },
            )
        }
    }
}

private val NotificationFilter.title: Int
    get() =
        when (this) {
            NotificationFilter.All -> R.string.notification_tab_all_title
            NotificationFilter.Mention -> R.string.notification_tab_mentions_title
            NotificationFilter.Comment -> R.string.notification_tab_comments_title
            NotificationFilter.Like -> R.string.notification_tab_likes_title
        }

@Composable
private fun presenter() =
    run {
        val scope = rememberCoroutineScope()
        val state =
            remember {
                AllNotificationPresenter()
            }.invoke()
        object : AllNotificationPresenter.State by state {
            fun refresh() {
                scope.launch {
                    state.refreshSuspend()
                }
            }
        }
    }
