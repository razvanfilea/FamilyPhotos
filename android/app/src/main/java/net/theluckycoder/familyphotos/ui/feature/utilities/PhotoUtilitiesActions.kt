package net.theluckycoder.familyphotos.ui.feature.utilities

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateSet
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.model.Photo
import net.theluckycoder.familyphotos.core.ui.common.SharePhotoIconButton
import net.theluckycoder.familyphotos.core.ui.photos.DeletePhotosDialog
import net.theluckycoder.familyphotos.ui.MainViewModel
import net.theluckycoder.familyphotos.ui.navigation.LocalNavBackStack
import net.theluckycoder.familyphotos.ui.navigation.MovePhotosNav
import net.theluckycoder.familyphotos.ui.navigation.SlideshowNav
import net.theluckycoder.familyphotos.ui.navigation.UploadPhotosNav

@Composable
fun RowScope.PhotoUtilitiesActions(
    isLocalPhoto: Boolean,
    isFavorites: Boolean = false,
    selectedItems: SnapshotStateSet<Long>,
    mainViewModel: MainViewModel,
    modifier: Modifier = Modifier,
    iconSize: Dp = 24.dp,
) {
    val backStack = LocalNavBackStack.current
    val scope = rememberCoroutineScope()
    var showDeleteDialogForPhotos by remember { mutableStateOf<List<Photo>?>(null) }

    if (selectedItems.isNotEmpty()) {
        if (isFavorites) {
            IconButton(
                onClick = {
                    mainViewModel.removeFavorites(selectedItems.toLongArray())
                    selectedItems.clear()
                }
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_heart_filled),
                    contentDescription = stringResource(R.string.action_remove_from_favorites),
                    modifier = Modifier.size(iconSize),
                )
            }
        }

        SharePhotoIconButton(
            subtitle = false,
            iconSize = iconSize,
            getPhotosUris = {
                val photoIds = selectedItems.toLongArray()
                if (isLocalPhoto) {
                    mainViewModel.getLocalPhotosUriAsync(photoIds).await()
                } else {
                    mainViewModel.getNetworkPhotosUriAsync(photoIds).await()
                }
            }
        )

        if (isLocalPhoto) {
            IconButton(
                onClick = { backStack.add(UploadPhotosNav(selectedItems.toLongArray())) }
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_cloud_upload_outline),
                    contentDescription = stringResource(R.string.action_upload),
                    modifier = Modifier.size(iconSize),
                )
            }
        } else {
            IconButton(
                onClick = {
                    mainViewModel.downloadNetworkPhotos(selectedItems.toLongArray())
                    selectedItems.clear()
                }
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_cloud_download_outline),
                    contentDescription = stringResource(R.string.action_download),
                    modifier = Modifier.size(iconSize),
                )
            }

            IconButton(
                onClick = { backStack.add(MovePhotosNav(selectedItems.toLongArray())) }
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_move_folder),
                    contentDescription = stringResource(R.string.action_move),
                    modifier = Modifier.size(iconSize),
                )
            }
        }

        IconButton(
            onClick = {
                // Copied: the selection can change while the slideshow plays
                val selectionId = mainViewModel.addSlideshowSelection(selectedItems.toList())
                backStack.add(
                    SlideshowNav(
                        SlideshowNav.Source.Selection(
                            selectionId,
                            isLocalPhoto
                        )
                    )
                )
            }
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_slideshow),
                contentDescription = stringResource(R.string.action_slideshow),
                modifier = Modifier.size(iconSize),
            )
        }

        IconButton(
            onClick = {
                scope.launch {
                    @Suppress("UNCHECKED_CAST")
                    if (isLocalPhoto) {
                        mainViewModel.deleteLocalPhotos(selectedItems.toLongArray())
                        selectedItems.clear()
                    } else {
                        val photos = mainViewModel.getNetworkPhotos(selectedItems.toLongArray())
                        showDeleteDialogForPhotos = photos
                    }
                }
            },
            modifier = modifier
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_action_delete),
                contentDescription = stringResource(R.string.action_delete),
                modifier = Modifier.size(iconSize),
            )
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
            onPhotosDeleted = { selectedItems.clear() }
        )
    }
}

