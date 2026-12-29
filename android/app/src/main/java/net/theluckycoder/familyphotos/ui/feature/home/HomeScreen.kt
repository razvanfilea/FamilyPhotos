package net.theluckycoder.familyphotos.ui.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.FloatingToolbarExitDirection
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberFloatingToolbarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.window.core.layout.WindowSizeClass
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.model.NetworkPhotoThumbnail
import net.theluckycoder.familyphotos.core.ui.message.snackbarAnchor
import net.theluckycoder.familyphotos.ui.MainViewModel
import net.theluckycoder.familyphotos.ui.feature.folders.DeviceTab
import net.theluckycoder.familyphotos.ui.feature.folders.FoldersTabViewModel
import net.theluckycoder.familyphotos.ui.feature.folders.NetworkFoldersTab
import net.theluckycoder.familyphotos.ui.feature.timeline.TimelineTab
import net.theluckycoder.familyphotos.ui.feature.timeline.TimelineViewModel
import net.theluckycoder.familyphotos.ui.navigation.LocalNavBackStack
import net.theluckycoder.familyphotos.ui.navigation.SearchNav

@Composable
fun HomeScreen(
    timelinePagingItems: LazyPagingItems<NetworkPhotoThumbnail>,
    mainViewModel: MainViewModel,
    timelineViewModel: TimelineViewModel,
    foldersTabViewModel: FoldersTabViewModel,
) {
    val modifier = Modifier.fillMaxSize()
    val backStack = LocalNavBackStack.current
    val selectedSectionState = mainViewModel.selectedSectionState
    val openSearch = { if (backStack.lastOrNull() !is SearchNav) backStack.add(SearchNav) }

    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val windowSizeClass = adaptiveInfo.windowSizeClass
    val useFloatingToolbar =
        !windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    val navSuiteType =
        if (useFloatingToolbar) NavigationSuiteType.None else NavigationSuiteType.NavigationRail

    val toolbarState = rememberFloatingToolbarState()
    val toolbarScrollBehavior = FloatingToolbarDefaults.exitAlwaysScrollBehavior(
        exitDirection = FloatingToolbarExitDirection.Bottom,
        state = toolbarState,
    )

    LaunchedEffect(selectedSectionState.value, useFloatingToolbar) {
        toolbarState.offset = 0f
    }

    NavigationSuiteScaffold(
        modifier = modifier,
        navigationSuiteType = navSuiteType,
        navigationItems = {
            HomeSection.entries.forEach { tab ->
                val selected = selectedSectionState.value == tab
                NavigationSuiteItem(
                    modifier = Modifier.testTag("tab_${tab.name}"),
                    navigationSuiteType = navSuiteType,
                    icon = { TabIcon(tab, selected) },
                    label = { Text(stringResource(tab.sectionName)) },
                    selected = selected,
                    onClick = { selectedSectionState.value = tab }
                )
            }
        },
        primaryActionContent = {
            FloatingActionButton(
                onClick = openSearch,
                modifier = Modifier.padding(vertical = 8.dp),
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                SearchIcon()
            }
        },
    ) {
        val isRefreshing by timelineViewModel.isRefreshing.collectAsState()
        var isSelecting by remember { mutableStateOf(false) }
        val toolbarPadding = if (useFloatingToolbar || isSelecting) {
            FloatingToolbarDefaults.ContainerSize + FloatingToolbarDefaults.ScreenOffset * 2
        } else {
            0.dp
        }
        val contentPadding = PaddingValues(
            bottom = WindowInsets.navigationBars.asPaddingValues()
                .calculateBottomPadding() + toolbarPadding
        )

        Box(
            modifier = if (useFloatingToolbar) {
                modifier.nestedScroll(toolbarScrollBehavior)
            } else {
                modifier
            }
        ) {
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = timelineViewModel::refreshPhotos,
                modifier = modifier
            ) {
                when (selectedSectionState.value) {
                    HomeSection.Timeline -> TimelineTab(
                        timelinePagingItems,
                        mainViewModel,
                        timelineViewModel,
                        contentPadding = contentPadding,
                        onSelectionModeChange = { isSelecting = it },
                    )

                    HomeSection.NetworkFolders -> NetworkFoldersTab(
                        foldersTabViewModel,
                        contentPadding
                    )

                    HomeSection.Device -> DeviceTab(foldersTabViewModel, contentPadding)
                }
            }

            AnimatedVisibility(
                visible = useFloatingToolbar && !isSelecting,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .snackbarAnchor(),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                HorizontalFloatingToolbar(
                    expanded = true,
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(bottom = FloatingToolbarDefaults.ScreenOffset)
                        .testTag("floating_toolbar"),
                    scrollBehavior = toolbarScrollBehavior,
                    colors = FloatingToolbarDefaults.standardFloatingToolbarColors(),
                    floatingActionButton = {
                        FloatingToolbarDefaults.StandardFloatingActionButton(
                            onClick = openSearch,
                            shape = CircleShape,
                        ) {
                            SearchIcon()
                        }
                    },
                ) {
                    HomeSection.entries.forEach { tab ->
                        FloatingToolbarTab(
                            tab = tab,
                            selected = selectedSectionState.value == tab,
                            onClick = { selectedSectionState.value = tab },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingToolbarTab(
    tab: HomeSection,
    selected: Boolean,
    onClick: () -> Unit,
) {
    ShortNavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = { if (selected) TabIcon(tab, selected = true) },
        label = { Text(stringResource(tab.sectionName)) },
        iconPosition = NavigationItemIconPosition.Start,
        modifier = Modifier.testTag("tab_${tab.name}"),
    )
}

@Composable
private fun TabIcon(tab: HomeSection, selected: Boolean) {
    Icon(
        painter = painterResource(if (selected) tab.selectedIcon else tab.icon),
        contentDescription = null,
    )
}

@Composable
private fun SearchIcon() {
    Icon(
        painter = painterResource(R.drawable.ic_search),
        contentDescription = stringResource(R.string.title_search),
    )
}
