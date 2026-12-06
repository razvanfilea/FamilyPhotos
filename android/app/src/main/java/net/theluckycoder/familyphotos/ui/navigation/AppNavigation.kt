package net.theluckycoder.familyphotos.ui.navigation

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.EaseOutQuart
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.paging.compose.collectAsLazyPagingItems
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.ui.message.SnackbarManager
import net.theluckycoder.familyphotos.core.ui.message.TypedSnackbar
import net.theluckycoder.familyphotos.core.ui.message.UiMessageType
import net.theluckycoder.familyphotos.ui.MainViewModel
import net.theluckycoder.familyphotos.ui.feature.folders.FolderScreen
import net.theluckycoder.familyphotos.ui.feature.folders.FoldersTabViewModel
import net.theluckycoder.familyphotos.ui.feature.home.HomeScreen
import net.theluckycoder.familyphotos.ui.feature.memories.MemoryStoryScreen
import net.theluckycoder.familyphotos.ui.feature.search.SearchScreen
import net.theluckycoder.familyphotos.ui.feature.settings.SettingsScreen
import net.theluckycoder.familyphotos.ui.feature.slideshow.SlideshowScreen
import net.theluckycoder.familyphotos.ui.feature.timeline.TimelineViewModel
import net.theluckycoder.familyphotos.ui.feature.trash.TrashScreen
import net.theluckycoder.familyphotos.ui.feature.upload.MovePhotosScreen
import net.theluckycoder.familyphotos.ui.feature.upload.UploadPhotosScreen
import net.theluckycoder.familyphotos.ui.feature.utilities.AccountScreen
import net.theluckycoder.familyphotos.ui.feature.utilities.DuplicatesScreen
import net.theluckycoder.familyphotos.ui.feature.utilities.FreeUpSpaceScreen
import net.theluckycoder.familyphotos.ui.feature.utilities.LargeFilesScreen
import net.theluckycoder.familyphotos.ui.feature.viewer.PhotosViewer

private val viewerEnterTransitionSpec =
    (fadeIn(animationSpec = tween(150, easing = FastOutSlowInEasing)) +
            scaleIn(initialScale = 0.96f, animationSpec = tween(150, easing = FastOutSlowInEasing)))
        .togetherWith(fadeOut(animationSpec = tween(150)))

private val viewerExitTransitionSpec =
    (fadeIn(animationSpec = tween(150)) +
            scaleIn(initialScale = 0.96f, animationSpec = tween(150, easing = FastOutSlowInEasing)))
        .togetherWith(
            fadeOut(animationSpec = tween(150, easing = FastOutSlowInEasing)) +
                    scaleOut(
                        targetScale = 0.96f,
                        animationSpec = tween(150, easing = FastOutSlowInEasing)
                    )
        )

private val forwardSlideTransitionSpec =
    (fadeIn(animationSpec = tween(450, easing = EaseOutQuart)) +
            slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = tween(450, easing = EaseOutQuart)
            ))
        .togetherWith(
            fadeOut(animationSpec = tween(400, easing = EaseOutCubic)) +
                    slideOutHorizontally(
                        targetOffsetX = { -it / 6 },
                        animationSpec = tween(400, easing = EaseOutCubic)
                    )
        )

private val backwardSlideTransitionSpec =
    (fadeIn(animationSpec = tween(400, easing = EaseOutQuart)) +
            slideInHorizontally(
                initialOffsetX = { -it / 6 },
                animationSpec = tween(400, easing = EaseOutQuart)
            ))
        .togetherWith(
            fadeOut(animationSpec = tween(450, easing = EaseOutCubic)) +
                    slideOutHorizontally(
                        targetOffsetX = { it },
                        animationSpec = tween(450, easing = EaseOutCubic)
                    )
        )

private fun NavKey?.isViewer(): Boolean =
    this is PhotoViewerFlowNav || this is PhotoViewerListNav || this is MemoryNav ||
            this is SlideshowNav

private fun <T : NavKey> navEntry(
    key: T,
    content: @Composable (T) -> Unit
): NavEntry<NavKey> = NavEntry(
    key = key,
    metadata = mapOf("key" to key),
    content = { @Suppress("UNCHECKED_CAST") content(it as T) }
)

@Composable
fun AppNavigationContent(
    backStack: NavBackStack<NavKey>,
    mainViewModel: MainViewModel,
    foldersTabViewModel: FoldersTabViewModel,
    timelineViewModel: TimelineViewModel,
    snackbarManager: SnackbarManager,
) = Box(Modifier.fillMaxSize()) {

    val timelinePagingItems = timelineViewModel.timelinePager.collectAsLazyPagingItems()
    val folderPagingItems = foldersTabViewModel.folderPhotosPager.collectAsLazyPagingItems()

    if (backStack.isEmpty()) {
        backStack.add(HomeNav)
    }

    val context = LocalContext.current
    // Once "Install unknown apps" is granted, go on to the installer (the cached APK is reused)
    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (context.packageManager.canRequestPackageInstalls()) timelineViewModel.downloadUpdate()
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        // Only while started: a background activity can't launch the installer, and the
        // conflated channel keeps the intent until the user returns
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            timelineViewModel.installUpdate.collect { intent ->
                if (!context.packageManager.canRequestPackageInstalls()) {
                    unknownSourcesLauncher.launch(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            "package:${context.packageName}".toUri()
                        )
                    )
                    return@collect
                }
                try {
                    context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                    snackbarManager.showMessage(R.string.update_no_installer, UiMessageType.Error)
                }
            }
        }
    }

    NavDisplay(
        backStack = backStack,
        transitionSpec = {
            val targetKey = targetState.entries.lastOrNull()?.metadata?.get("key") as? NavKey
            val initialKey = initialState.entries.lastOrNull()?.metadata?.get("key") as? NavKey
            if (targetKey.isViewer() || targetKey is AccountNav) {
                viewerEnterTransitionSpec
            } else if (initialKey.isViewer()) {
                viewerExitTransitionSpec
            } else {
                forwardSlideTransitionSpec
            }
        },
        popTransitionSpec = {
            val targetKey = targetState.entries.lastOrNull()?.metadata?.get("key") as? NavKey
            val initialKey = initialState.entries.lastOrNull()?.metadata?.get("key") as? NavKey
            if (targetKey.isViewer() || initialKey.isViewer() || initialKey is AccountNav) {
                viewerExitTransitionSpec
            } else {
                backwardSlideTransitionSpec
            }
        },
        predictivePopTransitionSpec = {
            val targetKey = targetState.entries.lastOrNull()?.metadata?.get("key") as? NavKey
            val initialKey = initialState.entries.lastOrNull()?.metadata?.get("key") as? NavKey
            if (targetKey.isViewer() || initialKey.isViewer() || initialKey is AccountNav) {
                viewerExitTransitionSpec
            } else {
                backwardSlideTransitionSpec
            }
        },
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator()
        ),
        entryProvider = { key ->
            when (key) {
                is HomeNav -> navEntry(key) {
                    HomeScreen(
                        timelinePagingItems,
                        mainViewModel,
                        timelineViewModel,
                        foldersTabViewModel,
                    )
                }

                is PhotoViewerFlowNav -> navEntry(key) {
                    val lazyPagingItems = when (key.source) {
                        PhotoViewerFlowNav.Source.Timeline -> timelinePagingItems
                        PhotoViewerFlowNav.Source.Network,
                        PhotoViewerFlowNav.Source.Local,
                        PhotoViewerFlowNav.Source.Favorites -> folderPagingItems
                    }

                    PhotosViewer(
                        lazyPagingItems = lazyPagingItems,
                        initialPhotoIndex = key.initialPhotoIndex,
                        mainViewModel = mainViewModel
                    )
                }

                is FolderNav -> navEntry(key) {
                    FolderScreen(key.source, foldersTabViewModel, mainViewModel = mainViewModel)
                }

                is PhotoViewerListNav -> navEntry(key) {
                    PhotosViewer(key.photos, key.initialPhotoIndex, mainViewModel = mainViewModel)
                }

                is MemoryNav -> navEntry(key) {
                    MemoryStoryScreen(key, mainViewModel)
                }

                is SlideshowNav -> navEntry(key) {
                    SlideshowScreen(key, mainViewModel)
                }

                is MovePhotosNav -> navEntry(key) {
                    MovePhotosScreen(key.photoIds)
                }

                is UploadPhotosNav -> navEntry(key) {
                    UploadPhotosScreen(key.photoIds)
                }

                is DuplicatesNav -> navEntry(key) {
                    DuplicatesScreen()
                }

                is LargeFilesNav -> navEntry(key) {
                    LargeFilesScreen()
                }

                is FreeUpSpaceNav -> navEntry(key) {
                    FreeUpSpaceScreen()
                }

                is AccountNav -> navEntry(key) {
                    AccountScreen()
                }

                is SettingsNav -> navEntry(key) {
                    SettingsScreen()
                }

                is TrashNav -> navEntry(key) {
                    TrashScreen()
                }

                is SearchNav -> navEntry(key) {
                    SearchScreen(mainViewModel)
                }

                else -> navEntry(key) {
                    Text("Invalid route: $key")
                }
            }
        }
    )

    TypedSnackbar(snackbarManager)
}
