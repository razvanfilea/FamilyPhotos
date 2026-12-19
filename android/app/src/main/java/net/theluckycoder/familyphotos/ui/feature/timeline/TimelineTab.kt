package net.theluckycoder.familyphotos.ui.feature.timeline

import android.content.pm.PackageInstaller
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.paging.compose.LazyPagingItems
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.model.NetworkPhotoThumbnail
import net.theluckycoder.familyphotos.core.data.model.network.UserDto
import net.theluckycoder.familyphotos.core.ui.LocalSettingsDataStore
import net.theluckycoder.familyphotos.core.ui.common.PhotoTypeChips
import net.theluckycoder.familyphotos.core.ui.common.UserAvatar
import net.theluckycoder.familyphotos.core.ui.photos.CoilPhoto
import net.theluckycoder.familyphotos.core.ui.photos.PhotosList
import net.theluckycoder.familyphotos.core.ui.photos.PhotosSelectionBar
import net.theluckycoder.familyphotos.core.ui.photos.photoSharedBounds
import net.theluckycoder.familyphotos.core.data.repository.AppUpdateRepository
import net.theluckycoder.familyphotos.ui.MainViewModel
import net.theluckycoder.familyphotos.ui.feature.utilities.PhotoUtilitiesActions
import net.theluckycoder.familyphotos.ui.navigation.AccountNav
import net.theluckycoder.familyphotos.ui.navigation.LocalNavBackStack
import net.theluckycoder.familyphotos.ui.navigation.MemoryNav
import net.theluckycoder.familyphotos.ui.navigation.PhotoViewerFlowNav
import net.theluckycoder.familyphotos.utils.memoryDateText

@Composable
fun TimelineTab(
    photos: LazyPagingItems<NetworkPhotoThumbnail>,
    mainViewModel: MainViewModel,
    timelineViewModel: TimelineViewModel,
    contentPadding: PaddingValues,
    onSelectionModeChange: (Boolean) -> Unit = {},
) {
    val settingsDataStore = LocalSettingsDataStore.current
    val timelineLayout by timelineViewModel.timelineLayout.collectAsState()
    val selectedPhotoType by settingsDataStore.photoType.collectAsState()
    val backStack = LocalNavBackStack.current

    val isOnline by timelineViewModel.isOnline.collectAsState()
    val isRefreshing by timelineViewModel.isRefreshing.collectAsState()
    val isUpdateAvailable by timelineViewModel.isUpdateAvailable.collectAsState()
    val selectedPhotoIds = remember { mutableStateSetOf<Long>() }
    val hasNoSelection by remember { computedStateOf { selectedPhotoIds.isEmpty() } }

    val currentOnSelectionModeChange by rememberUpdatedState(onSelectionModeChange)
    LaunchedEffect(hasNoSelection) { currentOnSelectionModeChange(!hasNoSelection) }
    DisposableEffect(Unit) { onDispose { currentOnSelectionModeChange(false) } }

    Box(modifier = Modifier.fillMaxSize()) {
        PhotosList(
            gridState = timelineViewModel.timelineGridState,
            photos = photos,
            timelineLayout = timelineLayout,
            selectedPhotoIds = selectedPhotoIds,
            contentPadding = contentPadding,
            openPhoto = { index, _ ->
                backStack.add(PhotoViewerFlowNav(index, PhotoViewerFlowNav.Source.Timeline))
            },
            headerContent = {
                val user by timelineViewModel.currentUser.collectAsState()
                TimelineTopBar(
                    user = user,
                    visible = hasNoSelection,
                    onAvatarClick = {
                        if (backStack.lastOrNull() !is AccountNav) backStack.add(AccountNav)
                    },
                )

                PhotoTypeChips(
                    selectedPhotoType = selectedPhotoType,
                    onChangePhotoType = settingsDataStore::setSelectedPhotoType,
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .padding(bottom = 8.dp),
                )

                val memories by timelineViewModel.memories.collectAsState()
                MemoriesList(memories, timelineViewModel.memoriesListState)

                if (!isOnline && !isRefreshing) {
                    FailedConnectionCard(onClick = timelineViewModel::refreshPhotos)
                }

                if (isUpdateAvailable) {
                    val updateState by timelineViewModel.updateState.collectAsState()
                    UpdateAvailableCard(updateState, onClick = timelineViewModel::downloadUpdate)
                }
            },
        )

        PhotosSelectionBar(
            selectedPhotoIds = selectedPhotoIds,
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            PhotoUtilitiesActions(
                isLocalPhoto = false,
                selectedItems = selectedPhotoIds,
                mainViewModel = mainViewModel
            )
        }
    }
}

@Composable
private fun TimelineTopBar(
    user: UserDto?,
    visible: Boolean,
    onAvatarClick: () -> Unit,
) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, label = "topBarAlpha")
    val hidden = if (visible) Modifier else Modifier.clearAndSetSemantics {}
    TopAppBar(
        title = {
            Text(
                text = stringResource(R.string.app_name),
                modifier = Modifier
                    .graphicsLayer { this.alpha = alpha }
                    .then(hidden),
            )
        },
        actions = {
            if (user != null) {
                val description = stringResource(R.string.title_account)
                IconButton(
                    onClick = onAvatarClick,
                    enabled = visible,
                    modifier = Modifier
                        .graphicsLayer { this.alpha = alpha }
                        .semantics { contentDescription = description }
                        .then(hidden),
                ) {
                    UserAvatar(user)
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
    )
}

@Composable
private fun MemoriesList(
    timelineMemories: TimelineMemories?,
    listState: LazyListState,
) {
    val backStack = LocalNavBackStack.current

    LazyRow(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp)
    ) {
        if (timelineMemories == null) {
            item("placeholder") {
                Surface(
                    Modifier
                        .width(140.dp)
                        .aspectRatio(0.75f)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(20.dp)),
                    color = Color.DarkGray
                ) {}
            }

            return@LazyRow
        }

        items(timelineMemories.memories, key = { it.yearsAgo }) { memory ->
            Box(
                Modifier
                    .photoSharedBounds(memory.cover.id)
                    .width(140.dp)
                    .aspectRatio(0.75f)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .clickable {
                        backStack.add(
                            MemoryNav(
                                memory.yearsAgo,
                                timelineMemories.photoType
                            )
                        )
                    }
            ) {
                CoilPhoto(
                    photo = memory.cover,
                    modifier = Modifier.fillMaxSize(),
                    preview = true,
                    contentScale = ContentScale.Crop,
                )

                Column(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))
                            )
                        )
                        .padding(start = 10.dp, end = 10.dp, top = 24.dp, bottom = 10.dp),
                ) {
                    Text(
                        pluralStringResource(R.plurals.years_ago, memory.yearsAgo, memory.yearsAgo),
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        memoryDateText(memory.date),
                        color = Color.White.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateAvailableCard(
    state: AppUpdateRepository.UpdateState,
    onClick: () -> Unit,
) = Card(
    modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.tertiaryContainer),
    onClick = onClick,
) {
    Row(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            modifier = Modifier.size(32.dp),
            painter = painterResource(R.drawable.ic_cloud_download_outline),
            contentDescription = null,
        )

        Column(Modifier.weight(1f)) {
            Text(
                stringResource(R.string.update_available),
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
            )

            val progressModifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp)
            when (state) {
                is AppUpdateRepository.UpdateState.Downloading -> {
                    Text(
                        stringResource(R.string.update_downloading),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    val progress = state.progress
                    if (progress != null) {
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = progressModifier
                        )
                    } else {
                        LinearProgressIndicator(modifier = progressModifier)
                    }
                }

                AppUpdateRepository.UpdateState.Installing -> {
                    Text(
                        stringResource(R.string.update_installing),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    LinearProgressIndicator(modifier = progressModifier)
                }

                AppUpdateRepository.UpdateState.DownloadFailed ->
                    Text(
                        stringResource(R.string.update_download_failed),
                        style = MaterialTheme.typography.bodyMedium
                    )

                AppUpdateRepository.UpdateState.WrongSignature ->
                    Text(
                        stringResource(R.string.update_wrong_signature),
                        style = MaterialTheme.typography.bodyMedium
                    )

                is AppUpdateRepository.UpdateState.InstallFailed -> {
                    Text(
                        stringResource(installFailedMessage(state.status)),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    state.message?.let { message ->
                        Text(message, style = MaterialTheme.typography.bodySmall)
                    }
                }

                AppUpdateRepository.UpdateState.Idle ->
                    Text(
                        stringResource(R.string.update_tap_to_install),
                        style = MaterialTheme.typography.bodyMedium
                    )
            }
        }
    }
}

private fun installFailedMessage(status: Int): Int = when (status) {
    PackageInstaller.STATUS_FAILURE_STORAGE -> R.string.update_install_failed_storage
    PackageInstaller.STATUS_FAILURE_CONFLICT,
    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> R.string.update_install_failed_incompatible
    PackageInstaller.STATUS_FAILURE_BLOCKED -> R.string.update_install_failed_blocked
    else -> R.string.update_install_failed
}

@Composable
private fun FailedConnectionCard(onClick: () -> Unit) = Card(
    modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp)
        .height(64.dp),
    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.errorContainer),
    onClick = onClick,
) {
    Row(
        modifier = Modifier
            .align(Alignment.CenterHorizontally)
            .weight(1f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            modifier = Modifier.size(32.dp),
            painter = painterResource(R.drawable.ic_cloud_off_outline),
            contentDescription = null,
        )

        Text(
            stringResource(R.string.error_server_connection),
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}


