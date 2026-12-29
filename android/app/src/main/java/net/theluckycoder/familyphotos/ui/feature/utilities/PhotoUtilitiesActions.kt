package net.theluckycoder.familyphotos.ui.feature.utilities

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import kotlinx.coroutines.launch
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.model.Photo
import net.theluckycoder.familyphotos.core.ui.common.IconButtonText
import net.theluckycoder.familyphotos.core.ui.common.SharePhotoIconButton
import net.theluckycoder.familyphotos.core.ui.photos.DeletePhotosDialog
import net.theluckycoder.familyphotos.ui.MainViewModel
import net.theluckycoder.familyphotos.ui.feature.viewer.ChangeDateDialog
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
) {
    val backStack = LocalNavBackStack.current
    val scope = rememberCoroutineScope()
    var showDeleteDialogForPhotos by remember { mutableStateOf<List<Photo>?>(null) }
    var showChangeDateDialogForPhotos by remember { mutableStateOf<List<Photo>?>(null) }

    val startSlideshow = {
        // Copied: the selection can change while the slideshow plays
        val selectionId = mainViewModel.addSlideshowSelection(selectedItems.toList())
        backStack.add(SlideshowNav(SlideshowNav.Source.Selection(selectionId, isLocalPhoto)))
        Unit
    }

    if (selectedItems.isNotEmpty()) {
        SharePhotoIconButton(
            subtitle = true,
            modifier = Modifier.weight(1f),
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
            SelectionAction(
                text = stringResource(R.string.action_upload),
                icon = R.drawable.ic_cloud_upload_outline,
                onClick = { backStack.add(UploadPhotosNav(selectedItems.toLongArray())) },
            )
        } else {
            SelectionAction(
                text = stringResource(
                    if (isFavorites) R.string.action_unfavorite else R.string.action_favorite
                ),
                icon = if (isFavorites) R.drawable.ic_heart_minus else R.drawable.ic_heart_outline,
                contentDescription = if (isFavorites) {
                    stringResource(R.string.action_remove_from_favorites)
                } else {
                    null
                },
                onClick = {
                    mainViewModel.updateFavorites(selectedItems.toLongArray(), add = !isFavorites)
                    selectedItems.clear()
                },
            )
            SelectionAction(
                text = stringResource(R.string.action_move),
                icon = R.drawable.ic_move_folder,
                onClick = { backStack.add(MovePhotosNav(selectedItems.toLongArray())) },
            )
        }

        SelectionAction(
            text = stringResource(R.string.action_trash),
            icon = R.drawable.ic_action_delete,
            onClick = {
                if (isLocalPhoto) {
                    mainViewModel.deleteLocalPhotos(selectedItems.toLongArray())
                    selectedItems.clear()
                } else {
                    scope.launch {
                        showDeleteDialogForPhotos =
                            mainViewModel.getNetworkPhotos(selectedItems.toLongArray())
                    }
                }
            },
        )

        if (isLocalPhoto) {
            SelectionAction(
                text = stringResource(R.string.action_slideshow),
                icon = R.drawable.ic_slideshow,
                onClick = startSlideshow,
            )
        } else {
            MoreActions(
                onDownload = {
                    mainViewModel.downloadNetworkPhotos(selectedItems.toLongArray())
                    selectedItems.clear()
                },
                onSlideshow = startSlideshow,
                onChangeDate = {
                    scope.launch {
                        showChangeDateDialogForPhotos =
                            mainViewModel.getNetworkPhotos(selectedItems.toLongArray())
                                .takeIf { it.isNotEmpty() }
                    }
                },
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

    showChangeDateDialogForPhotos?.let { photos ->
        ChangeDateDialog(
            initialEpochSeconds = photos.minOf { it.timeCreated },
            photoCount = photos.size,
            onDismissRequest = { showChangeDateDialogForPhotos = null },
            onConfirm = { epochSeconds ->
                showChangeDateDialogForPhotos = null
                mainViewModel.updatePhotosDate(
                    photos.map { it.id }.toLongArray(),
                    epochSeconds
                )
                selectedItems.clear()
            },
        )
    }
}

@Composable
private fun RowScope.SelectionAction(
    text: String,
    icon: Int,
    onClick: () -> Unit,
    contentDescription: String? = null,
) = IconButtonText(
    onClick = onClick,
    text = text,
    modifier = Modifier.weight(1f),
    contentDescription = contentDescription,
) {
    Icon(painterResource(icon), contentDescription = null)
}

@Composable
private fun RowScope.MoreActions(
    onDownload: () -> Unit,
    onSlideshow: () -> Unit,
    onChangeDate: () -> Unit,
) = Box(Modifier.weight(1f)) {
    var expanded by remember { mutableStateOf(false) }

    IconButtonText(
        onClick = { expanded = true },
        text = stringResource(R.string.action_more),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(painterResource(R.drawable.ic_more_options_vertical), contentDescription = null)
    }

    DropdownMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false }
    ) {
        listOf(
            Triple(R.string.action_download, R.drawable.ic_cloud_download_outline, onDownload),
            Triple(R.string.action_slideshow, R.drawable.ic_slideshow, onSlideshow),
            Triple(R.string.action_change_date, R.drawable.ic_calendar, onChangeDate),
        ).forEach { [label, icon, onClick] ->
            DropdownMenuItem(
                text = { Text(stringResource(label)) },
                leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
                onClick = {
                    expanded = false
                    onClick()
                }
            )
        }
    }
}
