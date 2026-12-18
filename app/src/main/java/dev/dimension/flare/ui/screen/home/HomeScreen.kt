package dev.dimension.flare.ui.screen.home

import android.os.Build
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.material3.Badge
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRailState
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.ExperimentalMaterial3AdaptiveNavigationSuiteApi
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import compose.icons.FontAwesomeIcons
import compose.icons.fontawesomeicons.Solid
import compose.icons.fontawesomeicons.solid.Bars
import compose.icons.fontawesomeicons.solid.Bell
import compose.icons.fontawesomeicons.solid.ClockRotateLeft
import compose.icons.fontawesomeicons.solid.Gear
import compose.icons.fontawesomeicons.solid.House
import compose.icons.fontawesomeicons.solid.MagnifyingGlass
import compose.icons.fontawesomeicons.solid.Pen
import compose.icons.fontawesomeicons.solid.PenToSquare
import compose.icons.fontawesomeicons.solid.Robot
import compose.icons.fontawesomeicons.solid.SquareRss
import dev.dimension.flare.R
import dev.dimension.flare.common.Locale
import dev.dimension.flare.di.koinGet
import dev.dimension.flare.feature.plugin.login.PluginOAuthCallbackCoordinatorV1
import dev.dimension.flare.model.AccountType
import dev.dimension.flare.ui.common.OnNewIntent
import dev.dimension.flare.ui.common.isLoginCallbackDeepLink
import dev.dimension.flare.ui.component.AvatarComponent
import dev.dimension.flare.ui.component.FAIcon
import dev.dimension.flare.ui.component.GlassFloatingActionButton
import dev.dimension.flare.ui.component.GlassIconButton
import dev.dimension.flare.ui.component.InAppNotificationComponent
import dev.dimension.flare.ui.component.NavigationSuiteScaffold2
import dev.dimension.flare.ui.component.RichText
import dev.dimension.flare.ui.component.TabIcon
import dev.dimension.flare.ui.component.TopLevelBackStack
import dev.dimension.flare.ui.component.status.LocalOpenRssMedia
import dev.dimension.flare.ui.model.asText
import dev.dimension.flare.ui.model.asType
import dev.dimension.flare.ui.model.map
import dev.dimension.flare.ui.model.onLoading
import dev.dimension.flare.ui.model.onSuccess
import dev.dimension.flare.ui.model.takeSuccess
import dev.dimension.flare.ui.presenter.HomeTabsPresenter
import dev.dimension.flare.ui.presenter.home.AllNotificationBadgePresenter
import dev.dimension.flare.ui.presenter.home.CanComposePresenter
import dev.dimension.flare.ui.presenter.home.DeepLinkPresenter
import dev.dimension.flare.ui.presenter.home.LoggedInPresenter
import dev.dimension.flare.ui.presenter.home.SecondaryTabsPresenter
import dev.dimension.flare.ui.presenter.home.UserPresenter
import dev.dimension.flare.ui.presenter.invoke
import dev.dimension.flare.ui.presenter.settings.AiAgentEnabledPresenter
import dev.dimension.flare.ui.route.Route
import dev.dimension.flare.ui.route.Router
import dev.dimension.flare.ui.route.hasVisibleMediaViewer
import dev.dimension.flare.ui.screen.serviceselect.LocalAndroidChallengeReloginHandler
import dev.dimension.flare.ui.screen.splash.SplashScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import moe.tlaster.precompose.molecule.producePresenter

@OptIn(
    ExperimentalMaterial3AdaptiveNavigationSuiteApi::class,
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalSharedTransitionApi::class,
)
@Composable
internal fun HomeScreen(afterInit: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val state by producePresenter { presenter(uriHandler = uriHandler) }
    // The presenter is retained by a ViewModel, so keep its UI-owned handler current.
    SideEffect {
        state.updateUriHandler(uriHandler)
    }
    val hapticFeedback = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val pluginOAuthCallbacks = remember { koinGet<PluginOAuthCallbackCoordinatorV1>() }
    val challengeReloginHandler = LocalAndroidChallengeReloginHandler.current
    DisposableEffect(challengeReloginHandler, state) {
        challengeReloginHandler?.value = { target ->
            state.navigate(Route.ServiceSelect.Relogin(target))
        }
        onDispose {
            challengeReloginHandler?.value = null
        }
    }
    state.tabs
        .onSuccess { tabs ->
            val currentRoute =
                remember(
                    tabs,
                    state.topLevelBackStack.takeSuccess()?.topLevelKey,
                ) {
                    state.topLevelBackStack.takeSuccess()?.topLevelKey ?: tabs.first().route
                }
            OnNewIntent(
                withOnCreateIntent = true,
            ) {
                it.dataString?.let { url ->
                    when {
                        pluginOAuthCallbacks.canHandle(url) -> {
                            coroutineScope.launch {
                                runCatching { pluginOAuthCallbacks.handle(url, Locale.language) }
                            }
                        }

                        !url.isLoginCallbackDeepLink() -> {
                            state.deeplinkPresenter.handle(url)
                        }
                    }
                }
            }
            LaunchedEffect(Unit) {
                afterInit.invoke()
            }
            val layoutType =
                if (Build.MODEL.startsWith("SM-F966")) {
                    // Keep Fold7 navigation at the bottom on both cover and unfolded displays.
                    NavigationSuiteType.NavigationBar
                } else {
                    NavigationSuiteScaffoldDefaults.calculateFromAdaptiveInfo(
                        currentWindowAdaptiveInfoV2(),
                    )
                }
            val isHomeRouteCurrent = state.topLevelBackStack.takeSuccess()?.currentKey is Route.Home
            LaunchedEffect(isHomeRouteCurrent) {
                if (!isHomeRouteCurrent) {
                    state.homeRefreshRegistry.cancelPending()
                }
            }
            Box {
                NavigationSuiteScaffold2(
                    wideNavigationRailState = state.wideNavigationRailState,
                    modifier = Modifier.fillMaxSize(),
                    layoutType = layoutType,
                    navigationVisible =
                        state.topLevelBackStack
                            .takeSuccess()
                            ?.backStack
                            ?.hasVisibleMediaViewer() != true,
                    showFab =
                        isHomeRouteCurrent &&
                            state.homeRefreshRegistry.hasTarget,
                    isFabRefreshing = state.homeRefreshRegistry.isRefreshing,
                    onFabClicked = {
                        state.homeRefreshRegistry.refresh()
                    },
                    navigationSuiteColors =
                        NavigationSuiteDefaults.colors(
                            navigationBarContainerColor = MaterialTheme.colorScheme.surface,
                        ),
                    railHeader = {
                        if (layoutType == NavigationSuiteType.NavigationRail) {
                            GlassIconButton(
                                onClick = {
                                    state.openDrawer()
                                },
                                modifier =
                                    Modifier
                                        .padding(
                                            horizontal = 24.dp,
                                        ).padding(top = 12.dp, bottom = 4.dp),
                            ) {
                                FAIcon(
                                    imageVector = FontAwesomeIcons.Solid.Bars,
                                    contentDescription = stringResource(R.string.open_navigation_menu),
                                )
                            }

                            if (layoutType == NavigationSuiteType.NavigationRail &&
                                state.canComposeState.takeSuccess() == true
                            ) {
                                SharedTransitionLayout {
                                    AnimatedContent(
                                        state.wideNavigationRailState.currentValue,
                                        modifier = Modifier.padding(horizontal = 20.dp),
                                    ) { railState ->
                                        when (railState) {
                                            WideNavigationRailValue.Collapsed -> {
                                                GlassFloatingActionButton(
                                                    onClick = {
                                                        state.navigate(Route.Compose.New)
                                                    },
                                                    elevation = 0.dp,
                                                    modifier =
                                                        Modifier
                                                            .sharedElement(
                                                                rememberSharedContentState(key = "compose"),
                                                                animatedVisibilityScope = this@AnimatedContent,
                                                            ),
                                                ) {
                                                    FAIcon(
                                                        imageVector = FontAwesomeIcons.Solid.Pen,
                                                        contentDescription = stringResource(id = R.string.compose_title),
                                                    )
                                                }
                                            }

                                            WideNavigationRailValue.Expanded -> {
                                                GlassFloatingActionButton(
                                                    onClick = {
                                                        state.navigate(Route.Compose.New)
                                                    },
                                                    icon = {
                                                        FAIcon(
                                                            imageVector = FontAwesomeIcons.Solid.Pen,
                                                            contentDescription =
                                                                stringResource(
                                                                    id = R.string.compose_title,
                                                                ),
                                                        )
                                                    },
                                                    text = {
                                                        Text(text = stringResource(id = R.string.compose_title))
                                                    },
                                                    elevation = 0.dp,
                                                    modifier =
                                                        Modifier
                                                            .fillMaxWidth()
                                                            .sharedElement(
                                                                rememberSharedContentState(key = "compose"),
                                                                animatedVisibilityScope = this@AnimatedContent,
                                                            ),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                    navigationSuiteItems = {
                        tabs.forEach { tab ->
                            item(
                                selected = currentRoute == tab.route,
                                onClick = {
                                    if (currentRoute == tab.route) {
                                        state.scrollToTopRegistry.scrollToTop()
                                    } else {
                                        state.navigate(tab.route)
                                    }
                                },
                                icon = {
                                    FAIcon(
                                        imageVector = tab.icon,
                                        contentDescription = stringResource(id = tab.title),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(id = tab.title),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                badge =
                                    if (tab == HomeTabsPresenter.State.HomeTabs.Notifications) {
                                        {
                                            if (state.notificationState.count > 0) {
                                                Badge {
                                                    Text(text = state.notificationState.count.toString())
                                                }
                                            }
                                        }
                                    } else {
                                        null
                                    },
                                onLongClick =
                                    if (tab == HomeTabsPresenter.State.HomeTabs.Home) {
                                        {
                                            hapticFeedback.performHapticFeedback(
                                                HapticFeedbackType.LongPress,
                                            )
                                            state.navigate(Route.AccountSelection)
                                        }
                                    } else {
                                        null
                                    },
                            )
                        }
                        if (layoutType == NavigationSuiteType.NavigationBar &&
                            state.canComposeState.takeSuccess() == true
                        ) {
                            item(
                                selected = false,
                                onClick = {
                                    state.navigate(Route.Compose.New)
                                },
                                icon = {
                                    FAIcon(
                                        imageVector = FontAwesomeIcons.Solid.Pen,
                                        contentDescription = stringResource(id = R.string.compose_title),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(id = R.string.compose_title),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    },
                    secondaryItems = {
                        if (layoutType != NavigationSuiteType.NavigationBar) {
                            item(
                                selected = currentRoute is Route.DraftBox,
                                onClick = {
                                    state.navigate(Route.DraftBox)
                                },
                                icon = {
                                    FAIcon(
                                        imageVector = FontAwesomeIcons.Solid.PenToSquare,
                                        contentDescription = stringResource(id = R.string.draft_box_title),
                                    )
                                },
                                label = {
                                    Text(text = stringResource(id = R.string.draft_box_title))
                                },
                            )
                            item(
                                selected = currentRoute is Route.Rss.Sources,
                                onClick = {
                                    state.navigate(Route.Rss.Sources)
                                },
                                icon = {
                                    FAIcon(
                                        imageVector = FontAwesomeIcons.Solid.SquareRss,
                                        contentDescription = stringResource(id = R.string.settings_rss_management_title),
                                    )
                                },
                                label = {
                                    Text(text = stringResource(id = R.string.settings_rss_management_title))
                                },
                            )
                            item(
                                selected = currentRoute is Route.Settings.LocalHistory,
                                onClick = {
                                    state.navigate(Route.Settings.LocalHistory)
                                },
                                icon = {
                                    FAIcon(
                                        imageVector = FontAwesomeIcons.Solid.ClockRotateLeft,
                                        contentDescription = stringResource(id = R.string.settings_local_history_title),
                                    )
                                },
                                label = {
                                    Text(text = stringResource(id = R.string.settings_local_history_title))
                                },
                            )
                            if (state.aiAgentEnabled) {
                                item(
                                    selected = currentRoute is Route.Settings.AgentHistory,
                                    onClick = {
                                        state.navigate(Route.Settings.AgentHistory)
                                    },
                                    icon = {
                                        FAIcon(
                                            imageVector = FontAwesomeIcons.Solid.Robot,
                                            contentDescription = stringResource(id = R.string.agent_history_title),
                                        )
                                    },
                                    label = {
                                        Text(text = stringResource(id = R.string.agent_history_title))
                                    },
                                )
                            }
                        }
                        state.secondaryTabsState.onSuccess { secondaryTabs ->
                            secondaryTabs.forEach { item ->
                                expandableItem(
                                    icon = {
                                        item.user.onSuccess {
                                            AvatarComponent(it.avatar)
                                        }
                                    },
                                    label = {
                                        Column {
                                            item.user.onSuccess {
                                                RichText(it.name)
                                                Text(
                                                    it.handle.display,
                                                    style = MaterialTheme.typography.bodySmall,
                                                )
                                            }
                                        }
                                    },
                                    children = {
                                        item.tabs.forEach {
                                            val direction = getDirection(it)
                                            if (direction != null) {
                                                item(
                                                    selected = currentRoute == direction,
                                                    onClick = {
                                                        if (currentRoute == direction) {
                                                            state.scrollToTopRegistry.scrollToTop()
                                                        } else {
                                                            state.navigate(direction)
                                                        }
                                                    },
                                                    icon = {
                                                        TabIcon(
                                                            icon = it.icon.asType(),
                                                            title = it.title.asText(),
                                                            iconOnly = true,
                                                        )
                                                    },
                                                    label = {
                                                        dev.dimension.flare.ui.component.Text(
                                                            text = it.title.asText(),
                                                        )
                                                    },
//                                                badge =
//                                                    if (it is AllNotificationTabItem) {
//                                                        {
//                                                            if (state.notificationState.count > 0) {
//                                                                Badge {
//                                                                    Text(text = state.notificationState.count.toString())
//                                                                }
//                                                            }
//                                                        }
//                                                    } else {
//                                                        null
//                                                    },
                                                )
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    },
                    footerItems = {
                        if (layoutType == NavigationSuiteType.NavigationBar) {
                            item(
                                selected = currentRoute is Route.DraftBox,
                                onClick = {
                                    state.navigate(Route.DraftBox)
                                },
                                icon = {
                                    FAIcon(
                                        imageVector = FontAwesomeIcons.Solid.PenToSquare,
                                        contentDescription = stringResource(id = R.string.draft_box_title),
                                    )
                                },
                                label = {
                                    Text(text = stringResource(id = R.string.draft_box_title))
                                },
                            )
                            item(
                                selected = currentRoute is Route.Rss.Sources,
                                onClick = {
                                    state.navigate(Route.Rss.Sources)
                                },
                                icon = {
                                    FAIcon(
                                        imageVector = FontAwesomeIcons.Solid.SquareRss,
                                        contentDescription = stringResource(id = R.string.settings_rss_management_title),
                                    )
                                },
                                label = {
                                    Text(text = stringResource(id = R.string.settings_rss_management_title))
                                },
                            )
                            item(
                                selected = currentRoute is Route.Settings.LocalHistory,
                                onClick = {
                                    state.navigate(Route.Settings.LocalHistory)
                                },
                                icon = {
                                    FAIcon(
                                        imageVector = FontAwesomeIcons.Solid.ClockRotateLeft,
                                        contentDescription = stringResource(id = R.string.settings_local_history_title),
                                    )
                                },
                                label = {
                                    Text(text = stringResource(id = R.string.settings_local_history_title))
                                },
                            )
                            if (state.aiAgentEnabled) {
                                item(
                                    selected = currentRoute is Route.Settings.AgentHistory,
                                    onClick = {
                                        state.navigate(Route.Settings.AgentHistory)
                                    },
                                    icon = {
                                        FAIcon(
                                            imageVector = FontAwesomeIcons.Solid.Robot,
                                            contentDescription = stringResource(id = R.string.agent_history_title),
                                        )
                                    },
                                    label = {
                                        Text(text = stringResource(id = R.string.agent_history_title))
                                    },
                                )
                            }
                        }
                        item(
                            selected = currentRoute is Route.Settings.Main,
                            onClick = {
                                state.navigate(Route.Settings.Main)
                            },
                            icon = {
                                FAIcon(
                                    imageVector = FontAwesomeIcons.Solid.Gear,
                                    contentDescription = stringResource(id = R.string.settings_title),
                                )
                            },
                            label = {
                                Text(text = stringResource(id = R.string.settings_title))
                            },
                        )
                    },
                ) {
                    CompositionLocalProvider(
                        LocalUriHandler provides
                            remember {
                                object : UriHandler {
                                    override fun openUri(uri: String) {
                                        state.deeplinkPresenter.handle(uri)
                                    }
                                }
                            },
                        LocalOpenRssMedia provides { items, index ->
                            state.navigate(Route.Media.RawMedia(medias = items, index = index, preview = items[index].preview?.url))
                        },
                        LocalScrollToTopRegistry provides state.scrollToTopRegistry,
                        LocalHomeRefreshRegistry provides state.homeRefreshRegistry,
                    ) {
                        Router(
                            backStack =
                                state.topLevelBackStack.takeSuccess()?.backStack
                                    ?: remember {
                                        mutableStateListOf(
                                            currentRoute,
                                        )
                                    },
                            openDrawer = {
                                state.openDrawer()
                            },
                            navigate = state::navigate,
                            onBack = state::goBack,
                        )
                    }
                }
                InAppNotificationComponent(
                    modifier = Modifier.align(Alignment.TopCenter),
                    onRelogin = {
                        state.navigate(Route.ServiceSelect.Relogin(it))
                    },
                )
            }
        }.onLoading {
            SplashScreen()
        }
}

private fun getDirection(data: SecondaryTabsPresenter.Tab): Route? =
    when (val target = data.destination) {
        is SecondaryTabsPresenter.Destination.Route -> {
            Route.from(target.route)
        }

        is SecondaryTabsPresenter.Destination.Timeline -> {
            Route.Timeline(target.tabItem)
        }
    }

private val HomeTabsPresenter.State.HomeTabs.route: Route
    get() =
        when (this) {
            HomeTabsPresenter.State.HomeTabs.Home -> Route.Home
            HomeTabsPresenter.State.HomeTabs.Notifications -> Route.Notification
            HomeTabsPresenter.State.HomeTabs.Discover -> Route.Discover
        }
private val HomeTabsPresenter.State.HomeTabs.title: Int
    get() =
        when (this) {
            HomeTabsPresenter.State.HomeTabs.Home -> R.string.home_tab_home_title
            HomeTabsPresenter.State.HomeTabs.Notifications -> R.string.home_tab_notifications_title
            HomeTabsPresenter.State.HomeTabs.Discover -> R.string.home_tab_discover_title
        }

private val HomeTabsPresenter.State.HomeTabs.icon: ImageVector
    get() =
        when (this) {
            HomeTabsPresenter.State.HomeTabs.Home -> FontAwesomeIcons.Solid.House
            HomeTabsPresenter.State.HomeTabs.Notifications -> FontAwesomeIcons.Solid.Bell
            HomeTabsPresenter.State.HomeTabs.Discover -> FontAwesomeIcons.Solid.MagnifyingGlass
        }

@Composable
private fun presenter(uriHandler: UriHandler) =
    run {
        val currentUriHandler = remember { mutableStateOf(uriHandler) }
        val secondaryTabsPresenter = remember { SecondaryTabsPresenter() }.invoke()
        val loggedInState = remember { LoggedInPresenter() }.invoke()
        val canComposeState = remember { CanComposePresenter() }.invoke()
        val wideNavigationRailState = rememberWideNavigationRailState()
        val tabs =
            remember {
                HomeTabsPresenter()
            }.invoke()
        val scrollToTopRegistry =
            remember {
                ScrollToTopRegistry()
            }
        val homeRefreshRegistry =
            remember {
                HomeRefreshRegistry()
            }
        val notificationState =
            remember {
                AllNotificationBadgePresenter()
            }.invoke()
        val aiAgentEnabledState =
            remember {
                AiAgentEnabledPresenter()
            }.invoke()
        val firstDirection =
            remember(tabs.tabs) {
                tabs.tabs.map {
                    it.first().route
                }
            }
        val topLevelBackStack =
            remember(firstDirection) {
                firstDirection.map {
                    TopLevelBackStack(it)
                }
            }
        val topLevelRoutes =
            remember(tabs.tabs, aiAgentEnabledState.enabled) {
                tabs.tabs.map { state ->
                    state.map { it.route }.toSet() +
                        buildSet {
                            addAll(
                                setOf(
                                    Route.Settings.Main,
                                    Route.DraftBox,
                                    Route.Rss.Sources,
                                    Route.Settings.LocalHistory,
                                ),
                            )
                            if (aiAgentEnabledState.enabled) {
                                add(Route.Settings.AgentHistory)
                            }
                        }
                }
            }
        val scope = rememberCoroutineScope()
        val deeplinkPresenter =
            remember(topLevelBackStack, topLevelRoutes) {
                DeepLinkPresenter(
                    onRoute = {
                        val route = Route.from(it)
                        if (route != null) {
                            navigate(
                                route = route,
                                topLevelBackStack = topLevelBackStack.takeSuccess(),
                                topLevelRoutes = topLevelRoutes.takeSuccess(),
                                wideNavigationRailState = wideNavigationRailState,
                                scope = scope,
                            )
                        }
                    },
                    onLink = {
                        currentUriHandler.value.openUri(it)
                    },
                )
            }.invoke()
        object {
            val secondaryTabsState = secondaryTabsPresenter.items
            val notificationState = notificationState
            val tabs = tabs.tabs
            val scrollToTopRegistry = scrollToTopRegistry
            val homeRefreshRegistry = homeRefreshRegistry
            val deeplinkPresenter = deeplinkPresenter
            val topLevelBackStack = topLevelBackStack
            val wideNavigationRailState = wideNavigationRailState
            val loggedInState = loggedInState.isLoggedIn
            val canComposeState = canComposeState.canCompose
            val aiAgentEnabled = aiAgentEnabledState.enabled

            fun updateUriHandler(uriHandler: UriHandler) {
                currentUriHandler.value = uriHandler
            }

            fun navigate(route: Route) {
                navigate(
                    route = route,
                    topLevelBackStack = topLevelBackStack.takeSuccess(),
                    topLevelRoutes = topLevelRoutes.takeSuccess(),
                    wideNavigationRailState = wideNavigationRailState,
                    scope = scope,
                )
            }

            fun goBack() {
                topLevelBackStack.takeSuccess()?.removeLast()
            }

            fun openDrawer() {
                scope.launch {
                    wideNavigationRailState.toggle()
                }
            }
        }
    }

private fun navigate(
    route: Route,
    topLevelBackStack: TopLevelBackStack<Route>?,
    topLevelRoutes: Set<Route>?,
    wideNavigationRailState: WideNavigationRailState,
    scope: CoroutineScope,
) {
    if (topLevelBackStack == null) return
    if (topLevelRoutes?.contains(route) == true) {
        topLevelBackStack.addTopLevel(route)
    } else {
        topLevelBackStack.add(route)
    }
    scope.launch {
        wideNavigationRailState.collapse()
    }
}

@Composable
private fun userPresenter(accountType: AccountType) =
    run {
        remember(accountType) { UserPresenter(accountType, null) }.invoke().user
    }

private class ScrollToTopRegistry {
    private val callbacks = mutableSetOf<() -> Unit>()

    fun registerCallback(callback: () -> Unit) {
        callbacks.add(callback)
    }

    fun unregisterCallback(callback: () -> Unit) {
        callbacks.remove(callback)
    }

    fun scrollToTop() {
        callbacks.forEach { it.invoke() }
    }
}

private val LocalScrollToTopRegistry =
    androidx.compose.runtime.staticCompositionLocalOf<ScrollToTopRegistry?> {
        null
    }

@Composable
internal fun RegisterTabCallback(
    lazyListState: LazyStaggeredGridState,
    onRefresh: () -> Unit,
    onScrollToTop: (() -> Unit)? = null,
    canRefreshAtTop: Boolean = true,
) {
    val onRefreshState by rememberUpdatedState(onRefresh)
    val onScrollToTopState by rememberUpdatedState(onScrollToTop)
    val canRefreshAtTopState by rememberUpdatedState(canRefreshAtTop)
    val tabState = LocalScrollToTopRegistry.current
    if (tabState != null) {
        val scope = rememberCoroutineScope()
        val callback: () -> Unit =
            remember(lazyListState, scope) {
                {
                    if (canRefreshAtTopState && lazyListState.firstVisibleItemIndex == 0 &&
                        lazyListState.firstVisibleItemScrollOffset == 0
                    ) {
                        onRefreshState.invoke()
                    } else if (onScrollToTopState != null) {
                        onScrollToTopState?.invoke()
                    } else {
                        scope.launch {
                            if (lazyListState.firstVisibleItemIndex > 20) {
                                lazyListState.scrollToItem(0)
                            } else {
                                lazyListState.animateScrollToItem(0)
                            }
                        }
                    }
                }
            }
        DisposableEffect(tabState, callback, lazyListState) {
            tabState.registerCallback(callback)
            onDispose {
                tabState.unregisterCallback(callback)
            }
        }
    }
}

internal enum class HomeButtonRefreshResult {
    Completed,
    Failed,
    Cancelled,
}

internal class HomeButtonRefreshCoordinator<K>(
    private val scope: CoroutineScope,
) {
    private var activeJob: Job? = null
    private var activeGeneration: Int = 0
    private var suppressUntilRefreshEnds by mutableStateOf(false)
    private var isSettlingPostRefreshHead by mutableStateOf(false)

    var isStarting by mutableStateOf(false)
        private set

    var isProgrammaticWaveArming by mutableStateOf(false)
        private set

    var hasPendingScrollToTop by mutableStateOf(false)
        private set

    var isAnimatingScrollToTop by mutableStateOf(false)
        private set

    val isRefreshing: Boolean
        get() = isStarting || isProgrammaticWaveArming

    val suppressInstantSnap: Boolean
        get() =
            isStarting ||
                isProgrammaticWaveArming ||
                hasPendingScrollToTop ||
                isAnimatingScrollToTop ||
                isSettlingPostRefreshHead ||
                suppressUntilRefreshEnds

    fun isBusy(isTimelineRefreshing: Boolean): Boolean =
        isTimelineRefreshing || isStarting || isProgrammaticWaveArming || isAnimatingScrollToTop

    fun onTimelineRefreshingChanged(isTimelineRefreshing: Boolean) {
        if (isTimelineRefreshing) {
            isProgrammaticWaveArming = false
        } else {
            suppressUntilRefreshEnds = false
        }
    }

    fun onExternalRefreshStarted() {
        cancelPending(isTimelineCurrentlyRefreshing = false)
        suppressUntilRefreshEnds = false
    }

    fun cancelPending(isTimelineCurrentlyRefreshing: Boolean = false) {
        val hadActiveOrPending =
            isStarting ||
                isProgrammaticWaveArming ||
                hasPendingScrollToTop ||
                isAnimatingScrollToTop ||
                isSettlingPostRefreshHead
        activeGeneration += 1
        hasPendingScrollToTop = false
        isStarting = false
        isProgrammaticWaveArming = false
        isAnimatingScrollToTop = false
        isSettlingPostRefreshHead = false
        if (hadActiveOrPending && isTimelineCurrentlyRefreshing) {
            suppressUntilRefreshEnds = true
        } else if (!isTimelineCurrentlyRefreshing) {
            suppressUntilRefreshEnds = false
        }
        activeJob?.cancel()
        activeJob = null
    }

    fun trigger(
        sourceKey: K,
        currentSourceKey: () -> K,
        isVisible: () -> Boolean,
        isTimelineRefreshing: () -> Boolean,
        onDismissChangeLog: () -> Unit = {},
        armProgrammaticWave: suspend () -> Unit = {},
        executeRefresh: suspend () -> HomeButtonRefreshResult,
        prepareForScrollToTop: suspend () -> Unit = {},
        animateScrollToTop: suspend () -> Unit,
        settlePostRefreshHead: (suspend () -> Unit)? = null,
    ): Boolean {
        if (!isVisible() || isBusy(isTimelineRefreshing())) {
            return false
        }
        activeJob?.cancel()
        activeJob = null
        isSettlingPostRefreshHead = false
        suppressUntilRefreshEnds = false

        val token = ++activeGeneration
        isStarting = true
        hasPendingScrollToTop = true
        onDismissChangeLog()

        val job =
            scope.launch {
                try {
                    if (activeGeneration != token || !hasPendingScrollToTop || !isVisible() || currentSourceKey() != sourceKey) {
                        return@launch
                    }
                    if (!isTimelineRefreshing()) {
                        isProgrammaticWaveArming = true
                        armProgrammaticWave()
                    }
                    if (activeGeneration != token || !hasPendingScrollToTop || !isVisible() || currentSourceKey() != sourceKey) {
                        return@launch
                    }
                    val outcome =
                        try {
                            executeRefresh()
                        } finally {
                            if (activeGeneration == token) {
                                isProgrammaticWaveArming = false
                                isStarting = false
                            }
                        }

                    if (activeGeneration != token || !hasPendingScrollToTop || !isVisible() || currentSourceKey() != sourceKey) {
                        if (activeGeneration == token) {
                            hasPendingScrollToTop = false
                        }
                        return@launch
                    }

                    when (outcome) {
                        HomeButtonRefreshResult.Completed -> {
                            hasPendingScrollToTop = false
                            isAnimatingScrollToTop = true
                            try {
                                prepareForScrollToTop()
                                if (activeGeneration != token || !isVisible() || currentSourceKey() != sourceKey) {
                                    return@launch
                                }
                                animateScrollToTop()
                            } finally {
                                if (activeGeneration == token) {
                                    isAnimatingScrollToTop = false
                                }
                            }
                            if (settlePostRefreshHead != null &&
                                activeGeneration == token &&
                                isVisible() &&
                                currentSourceKey() == sourceKey
                            ) {
                                isSettlingPostRefreshHead = true
                                try {
                                    settlePostRefreshHead()
                                } finally {
                                    if (activeGeneration == token) {
                                        isSettlingPostRefreshHead = false
                                    }
                                }
                            }
                        }

                        HomeButtonRefreshResult.Failed,
                        HomeButtonRefreshResult.Cancelled,
                        -> {
                            hasPendingScrollToTop = false
                            if (isTimelineRefreshing()) {
                                suppressUntilRefreshEnds = true
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    if (activeGeneration == token && isTimelineRefreshing()) {
                        suppressUntilRefreshEnds = true
                    }
                    throw e
                } catch (_: Throwable) {
                    if (activeGeneration == token) {
                        hasPendingScrollToTop = false
                        if (isTimelineRefreshing()) {
                            suppressUntilRefreshEnds = true
                        }
                    }
                } finally {
                    if (activeGeneration == token) {
                        isProgrammaticWaveArming = false
                        isStarting = false
                        hasPendingScrollToTop = false
                        isAnimatingScrollToTop = false
                        isSettlingPostRefreshHead = false
                        activeJob = null
                    }
                }
            }
        if (job.isActive) {
            activeJob = job
        }
        return true
    }
}

internal class HomeRefreshTarget(
    onRefresh: () -> Unit,
    isRefreshing: Boolean = false,
    onCancelPending: () -> Unit = {},
) {
    var onRefresh: () -> Unit = onRefresh
        internal set
    var onCancelPending: () -> Unit = onCancelPending
        internal set
    var isRefreshing by mutableStateOf(isRefreshing)
        internal set
}

internal class HomeRefreshRegistry {
    private val targets = mutableStateListOf<HomeRefreshTarget>()

    val hasTarget: Boolean
        get() = targets.isNotEmpty()

    val isRefreshing: Boolean
        get() = targets.any { it.isRefreshing }

    fun register(target: HomeRefreshTarget) {
        if (!targets.contains(target)) {
            targets.add(target)
        }
    }

    fun unregister(target: HomeRefreshTarget) {
        if (targets.remove(target)) {
            target.onCancelPending.invoke()
        }
    }

    fun cancelPending() {
        targets.toList().forEach { target ->
            target.onCancelPending.invoke()
        }
    }

    fun refresh() {
        if (targets.isEmpty() || isRefreshing) return
        targets.toList().forEach { target ->
            if (!target.isRefreshing) {
                target.onRefresh.invoke()
            }
        }
    }
}

private val LocalHomeRefreshRegistry =
    androidx.compose.runtime.staticCompositionLocalOf<HomeRefreshRegistry?> {
        null
    }

@Composable
internal fun RegisterHomeRefreshCallback(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onCancelPending: () -> Unit = {},
) {
    val registry = LocalHomeRefreshRegistry.current ?: return
    val latestOnRefresh by rememberUpdatedState(onRefresh)
    val latestOnCancelPending by rememberUpdatedState(onCancelPending)
    val target =
        remember {
            HomeRefreshTarget(
                onRefresh = { latestOnRefresh.invoke() },
                isRefreshing = isRefreshing,
                onCancelPending = { latestOnCancelPending.invoke() },
            )
        }
    SideEffect {
        target.onRefresh = { latestOnRefresh.invoke() }
        target.onCancelPending = { latestOnCancelPending.invoke() }
        target.isRefreshing = isRefreshing
    }
    DisposableEffect(registry, target) {
        registry.register(target)
        onDispose {
            registry.unregister(target)
        }
    }
}
