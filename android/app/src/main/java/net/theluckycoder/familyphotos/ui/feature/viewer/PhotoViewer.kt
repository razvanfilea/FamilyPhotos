package net.theluckycoder.familyphotos.ui.feature.viewer

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.compose.LazyPagingItems
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Size
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.model.LocalPhoto
import net.theluckycoder.familyphotos.core.data.model.NetworkPhoto
import net.theluckycoder.familyphotos.core.data.model.Photo
import net.theluckycoder.familyphotos.core.data.model.getPreviewUri
import net.theluckycoder.familyphotos.core.data.model.getUri
import net.theluckycoder.familyphotos.core.data.model.isNetwork
import net.theluckycoder.familyphotos.core.data.model.isVideo
import net.theluckycoder.familyphotos.core.data.model.thumbHash
import net.theluckycoder.familyphotos.core.ui.LocalImageLoader
import net.theluckycoder.familyphotos.core.ui.LocalOpeningPhotoId
import net.theluckycoder.familyphotos.core.ui.common.IconButtonText
import net.theluckycoder.familyphotos.core.ui.common.NavBackTopAppBar
import net.theluckycoder.familyphotos.core.ui.common.SharePhotoIconButton
import net.theluckycoder.familyphotos.core.ui.image.thumbHashPainter
import net.theluckycoder.familyphotos.core.ui.message.snackbarAnchor
import net.theluckycoder.familyphotos.core.ui.photos.CoilPhoto
import net.theluckycoder.familyphotos.core.ui.photos.DeletePhotosDialog
import net.theluckycoder.familyphotos.core.ui.photos.photoSharedBounds
import net.theluckycoder.familyphotos.core.ui.theme.FavoriteColor
import net.theluckycoder.familyphotos.ui.MainViewModel
import net.theluckycoder.familyphotos.ui.feature.viewer.player.VideoPlayer
import net.theluckycoder.familyphotos.ui.navigation.LocalNavBackStack
import net.theluckycoder.familyphotos.ui.navigation.MovePhotosNav
import net.theluckycoder.familyphotos.ui.navigation.UploadPhotosNav
import net.theluckycoder.familyphotos.utils.photoDateText

@Composable
fun <T : Photo> PhotosViewer(
    lazyPagingItems: LazyPagingItems<T>,
    initialPhotoIndex: Int,
    mainViewModel: MainViewModel,
    photoViewerViewModel: PhotoViewerViewModel = viewModel()
) {
    val showUi = remember { mutableStateOf(true) }

    val pagerState = rememberPagerState(
        initialPage = initialPhotoIndex,
        pageCount = { lazyPagingItems.itemCount }
    )

    val currentPhoto =
        if (lazyPagingItems.itemCount > 0 && pagerState.currentPage < lazyPagingItems.itemCount) {
            lazyPagingItems.peek(pagerState.currentPage)
        } else null

    val fullNetworkPhoto by remember(currentPhoto?.id) {
        val photoId = currentPhoto?.id
        if (photoId != null && currentPhoto.isNetwork) {
            photoViewerViewModel.getNetworkPhotoFlow(photoId)
        } else {
            flowOf(null)
        }
    }.collectAsState(initial = currentPhoto as? NetworkPhoto)

    val activePhoto = fullNetworkPhoto ?: currentPhoto

    val openingPhotoId = LocalOpeningPhotoId.current
    SideEffect(key1 = activePhoto?.id) {
        activePhoto?.let { openingPhotoId.value = it.id }
    }

    PhotoViewerScaffold(
        activePhoto,
        showUi.value,
        mainViewModel,
        photoViewerViewModel
    ) { paddingValues ->
        HorizontalPager(
            modifier = Modifier.testTag("photo_viewer_pager"),
            state = pagerState,
            key = { index ->
                if (index < lazyPagingItems.itemCount) {
                    lazyPagingItems.peek(index)?.id ?: index
                } else {
                    index
                }
            },
        ) { page ->
            val photo = if (page < lazyPagingItems.itemCount) {
                lazyPagingItems[page]
            } else null

            if (photo == null) {
                // Placeholder
                Box(Modifier.fillMaxSize())
                return@HorizontalPager
            }

            val localUri by rememberLocalUriLookup(photo, photoViewerViewModel)

            PagerContent(
                photo,
                localUri,
                isSettledPage = page == pagerState.settledPage,
                showUi,
                paddingValues,
                photoViewerViewModel
            )
        }
    }
}

@Composable
fun <T : Photo> PhotosViewer(
    items: List<T>,
    initialPhotoIndex: Int,
    mainViewModel: MainViewModel,
    photoViewerViewModel: PhotoViewerViewModel = viewModel()
) {
    // Filled right away: the pager would clamp its initial page while it has no pages
    val photosList = remember { mutableStateListOf<T>().apply { addAll(items) } }
    LaunchedEffect(items) {
        if (photosList.toList() != items) {
            photosList.clear()
            photosList.addAll(items)
        }
    }

    val pagerState = rememberPagerState(
        initialPage = initialPhotoIndex,
        pageCount = { photosList.size }
    )

    val showUi = remember { mutableStateOf(true) }
    val currentPhoto = photosList.getOrNull(pagerState.currentPage)

    val fullNetworkPhoto by remember(currentPhoto?.id) {
        val photoId = currentPhoto?.id
        if (photoId != null && currentPhoto.isNetwork) {
            photoViewerViewModel.getNetworkPhotoFlow(photoId)
        } else {
            flowOf(null)
        }
    }.collectAsState(initial = currentPhoto as? NetworkPhoto)

    val activePhoto = fullNetworkPhoto ?: currentPhoto

    val openingPhotoId = LocalOpeningPhotoId.current
    SideEffect(key1 = activePhoto?.id) {
        activePhoto?.let { openingPhotoId.value = it.id }
    }

    PhotoViewerScaffold(
        activePhoto,
        showUi.value,
        mainViewModel,
        photoViewerViewModel
    ) { paddingValues ->
        HorizontalPager(
            state = pagerState,
            key = { index -> photosList.getOrNull(index)?.id ?: index },
        ) { page ->
            val photo = photosList.getOrNull(page) ?: return@HorizontalPager

            val photoFlow = remember(photo) {
                if (photo.isNetwork)
                    photoViewerViewModel.getNetworkPhotoFlow(photo.id)
                else
                    photoViewerViewModel.getLocalPhotoFlow(photo.id)
            }
            val updatedPhoto by photoFlow.collectAsState(photo)
            LaunchedEffect(updatedPhoto == null) {
                if (updatedPhoto == null) {
                    photosList.remove(photo)
                }
            }

            val localUri by rememberLocalUriLookup(photo, photoViewerViewModel)

            PagerContent(
                updatedPhoto ?: photo,
                localUri,
                isSettledPage = page == pagerState.settledPage,
                showUi,
                paddingValues,
                photoViewerViewModel
            )
        }
    }
}

@Composable
private fun PhotoViewerScaffold(
    currentPhoto: Photo?,
    showUi: Boolean,
    mainViewModel: MainViewModel,
    photoViewerViewModel: PhotoViewerViewModel,
    content: @Composable (PaddingValues) -> Unit
) {
    val backStack = LocalNavBackStack.current

    Scaffold(
        containerColor = Color.Black,
        contentColor = Color.White,
        topBar = {
            if (currentPhoto != null) {
                TopBar(currentPhoto, showUi, { backStack.removeLastOrNull() }, photoViewerViewModel)
            }
        },
        bottomBar = {
            if (currentPhoto != null) {
                AnimatedVisibility(
                    visible = showUi,
                    modifier = Modifier.snackbarAnchor(),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    BottomBar(
                        photo = currentPhoto,
                        mainViewModel = mainViewModel,
                        photoViewerViewModel = photoViewerViewModel,
                    )
                }
            }
        }
    ) { paddingValues ->
        content(paddingValues)
    }
}


/** The local copy of a network photo, if any. A null value means the lookup is still running. */
private class LocalUriLookup(val uri: Uri?)

@Composable
private fun rememberLocalUriLookup(
    photo: Photo,
    photoViewerViewModel: PhotoViewerViewModel,
): State<LocalUriLookup?> = produceState(
    initialValue = if (photo.isNetwork) null else LocalUriLookup(null),
    photo.id,
    photo.isNetwork,
) {
    if (photo.isNetwork) value = LocalUriLookup(photoViewerViewModel.getEquivalentLocalUri(photo.id))
}

@Composable
private fun PagerContent(
    photo: Photo,
    localUri: LocalUriLookup?,
    isSettledPage: Boolean,
    showUi: MutableState<Boolean>,
    paddingValues: PaddingValues,
    photoViewerViewModel: PhotoViewerViewModel,
) {
    val isVideo = remember(photo) { photo.isVideo }
    val sharedBoundsModifier = Modifier.photoSharedBounds(photo.id)

    if (!isVideo) {
        ZoomableImage(
            modifier = sharedBoundsModifier.fillMaxSize(),
            localUri = localUri?.uri,
            photo = photo
        ) { showUi.value = it }
    } else if (!isSettledPage || localUri == null) {
        CoilPhoto(
            photo = photo,
            modifier = sharedBoundsModifier.fillMaxSize(),
            preview = true,
        )
    } else {
        VideoPlayer(
            sourceUri = localUri.uri ?: photo.getUri(),
            dataSourceFactory = photoViewerViewModel.dataSourceFactory,
            showControls = showUi,
            modifier = sharedBoundsModifier,
            controlsPadding = paddingValues,
        )
    }
}

@Composable
private fun TopBar(
    photo: Photo,
    showUi: Boolean,
    onClose: () -> Unit,
    photoViewerViewModel: PhotoViewerViewModel,
) = AnimatedVisibility(
    visible = showUi,
    enter = fadeIn(),
    exit = fadeOut()
) {
    val title = photo.photoDateText()
    val isFavoriteFlow =
        remember(photo.id) { photoViewerViewModel.isNetworkPhotoFavorite(photo.id) }
    val isFavorite by isFavoriteFlow.collectAsState(false)

    NavBackTopAppBar(
        modifier = Modifier.fillMaxWidth(),
        title = title,
        navIconOnClick = onClose,
        actions = {
            if (photo.isNetwork) {
                IconButton(onClick = {
                    photoViewerViewModel.updateFavorite(
                        photo.id,
                        !isFavorite
                    )
                }) {
                    val icon =
                        if (isFavorite) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline

                    Icon(
                        painterResource(icon),
                        null,
                        tint = if (isFavorite) FavoriteColor else LocalContentColor.current
                    )
                }

                Spacer(Modifier.width(12.dp))
            }
        }
    )
}

@Composable
private fun DownloadButton(
    photoId: Long,
    mainViewModel: MainViewModel,
    photoViewerViewModel: PhotoViewerViewModel,
) {
    val hasLocalCopy by remember(photoId) { photoViewerViewModel.hasLocalCopy(photoId) }
        .collectAsState(false)
    val downloadingPhotoIds by mainViewModel.downloadingPhotoIds.collectAsState()
    val isDownloading = photoId in downloadingPhotoIds

    IconButtonText(
        onClick = { mainViewModel.downloadNetworkPhotos(longArrayOf(photoId)) },
        text = stringResource(
            if (hasLocalCopy) R.string.status_downloaded else R.string.action_download
        ),
        enabled = !hasLocalCopy && !isDownloading,
    ) {
        Icon(
            painter = painterResource(
                when {
                    hasLocalCopy -> R.drawable.ic_download_done
                    isDownloading -> R.drawable.ic_downloading
                    else -> R.drawable.ic_cloud_download_outline
                }
            ),
            contentDescription = null
        )
    }
}

@Composable
private fun BottomBar(
    photo: Photo,
    mainViewModel: MainViewModel,
    photoViewerViewModel: PhotoViewerViewModel = viewModel()
) {
    val scope = rememberCoroutineScope()
    var showDeleteDialogForPhotos by remember { mutableStateOf<List<Photo>?>(null) }
    var showInfoDialogForPhoto by remember { mutableStateOf<NetworkPhoto?>(null) }
    val backStack = LocalNavBackStack.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp)
            .windowInsetsPadding(BottomAppBarDefaults.windowInsets),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {

        IconButtonText(
            onClick = {
                if (photo is LocalPhoto) {
                    mainViewModel.deleteLocalPhotos(longArrayOf(photo.id))
                } else {
                    showDeleteDialogForPhotos = listOf(photo)
                }
            },
            text = stringResource(id = R.string.action_trash),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_action_delete),
                contentDescription = null
            )
        }

        SharePhotoIconButton(
            true,
            getPhotosUris = {
                val photoIds = longArrayOf(photo.id)
                if (photo is LocalPhoto) {
                    mainViewModel.getLocalPhotosUriAsync(photoIds).await()
                } else {
                    mainViewModel.getNetworkPhotosUriAsync(photoIds).await()
                }
            }
        )

        // Local only
        if (photo is LocalPhoto) {
            if (!photo.isSavedToCloud) {
                IconButtonText(
                    onClick = { backStack.add(UploadPhotosNav(longArrayOf(photo.id))) },
                    text = stringResource(id = R.string.action_upload),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_cloud_upload_outline),
                        contentDescription = null
                    )
                }
            } else {
                // Find the network equivalent of this photo
                val networkPhotoState =
                    remember(photo.networkPhotoId) {
                        photoViewerViewModel.getNetworkPhotoFlow(photo.networkPhotoId)
                    }.collectAsState(null)

                IconButtonText(
                    onClick = {
                        networkPhotoState.value?.let { networkPhoto ->
                            showInfoDialogForPhoto = networkPhoto
                        }
                    },
                    text = stringResource(id = R.string.status_saved),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_cloud_done_filled),
                        contentDescription = null
                    )
                }
            }
        } else if (photo.isNetwork) { // Network or NetworkPhotoThumbnail
            DownloadButton(photo.id, mainViewModel, photoViewerViewModel)

            IconButtonText(
                onClick = { backStack.add(MovePhotosNav(longArrayOf(photo.id))) },
                text = stringResource(R.string.action_move),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_move_folder),
                    contentDescription = null
                )
            }

            IconButtonText(
                onClick = {
                    if (photo is NetworkPhoto) {
                        showInfoDialogForPhoto = photo
                    } else {
                        scope.launch {
                            showInfoDialogForPhoto = photoViewerViewModel.getNetworkPhoto(photo.id)
                        }
                    }
                },
                text = stringResource(R.string.action_info),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_outline_info),
                    contentDescription = null
                )
            }
        }
    }

    showDeleteDialogForPhotos?.let { photos ->
        DeletePhotosDialog(
            photos = photos,
            isPermanent = false,
            onDismissRequest = { showDeleteDialogForPhotos = null },
            onConfirmDelete = { list ->
                mainViewModel.trashNetworkPhotos(list.map { it.id }.toLongArray())
            },
            onPhotosDeleted = {}
        )
    }

    showInfoDialogForPhoto?.let { networkPhoto ->
        NetworkPhotoInfoDialog(
            photo = networkPhoto,
            onDismissRequest = { showInfoDialogForPhoto = null }
        )
    }
}

@Composable
fun ZoomableImage(
    modifier: Modifier = Modifier,
    photo: Photo,
    localUri: Uri? = null,
    showUI: (Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    val isImageLoaded = remember { mutableStateOf(false) }

    val zoomableState = rememberZoomableState()
    val uiVisible by remember(zoomableState) {
        computedStateOf { (zoomableState.zoomFraction ?: 0.0f) < 0.1f }
    }
    SideEffect(key1 = uiVisible) {
        showUI(uiVisible)
    }

    val thumbHashPainter = thumbHashPainter(photo.thumbHash)

    val uri = localUri ?: photo.getUri()
    val model = remember(photo.id, uri) {
        val cacheKey = photo.getPreviewUri().toString()
        ImageRequest.Builder(ctx)
            .data(uri)
            .crossfade(true)
            .placeholderMemoryCacheKey(cacheKey)
            .listener(onSuccess = { _, _ -> isImageLoaded.value = true })
            .size(Size.ORIGINAL)
            .build()
    }

    Box(modifier, contentAlignment = Alignment.Center) {
        if (!isImageLoaded.value) {
            Image(
                thumbHashPainter,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(thumbHashPainter.aspectRatio),
                contentDescription = null
            )
        }

        ZoomableAsyncImage(
            modifier = Modifier.fillMaxSize(),
            model = model,
            imageLoader = LocalImageLoader.current.get(),
            state = rememberZoomableImageState(zoomableState),
            contentDescription = photo.name,
            onDoubleClick = DoubleClickToZoomListener.cycle(0.8f)
        )
    }
}
