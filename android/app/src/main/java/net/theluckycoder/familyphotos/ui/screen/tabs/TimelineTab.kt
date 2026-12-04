package net.theluckycoder.familyphotos.ui.screen.tabs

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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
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
import net.theluckycoder.familyphotos.ui.AccountNav
import net.theluckycoder.familyphotos.ui.LocalNavBackStack
import net.theluckycoder.familyphotos.ui.LocalSettingsDataStore
import net.theluckycoder.familyphotos.ui.MemoryNav
import net.theluckycoder.familyphotos.ui.PhotoViewerFlowNav
import net.theluckycoder.familyphotos.ui.composables.CoilPhoto
import net.theluckycoder.familyphotos.ui.composables.PhotoTypeChips
import net.theluckycoder.familyphotos.ui.composables.PhotoUtilitiesActions
import net.theluckycoder.familyphotos.ui.composables.PhotosList
import net.theluckycoder.familyphotos.ui.composables.PhotosSelectionBar
import net.theluckycoder.familyphotos.ui.composables.UserAvatar
import net.theluckycoder.familyphotos.ui.composables.memoryDateText
import net.theluckycoder.familyphotos.ui.composables.photoSharedBounds
import net.theluckycoder.familyphotos.ui.viewmodel.MainViewModel
import net.theluckycoder.familyphotos.ui.viewmodel.TimelineMemories
import net.theluckycoder.familyphotos.ui.viewmodel.TimelineViewModel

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

    val isOnline by mainViewModel.isOnline.collectAsState()
    val isRefreshing by mainViewModel.isRefreshing.collectAsState()
    val isUpdateAvailable by mainViewModel.isUpdateAvailable.collectAsState()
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
                val user by mainViewModel.currentUser.collectAsState()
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
                    FailedConnectionCard(mainViewModel)
                }

                if (isUpdateAvailable) {
                    val updateDownload by mainViewModel.updateDownload.collectAsState()
                    UpdateAvailableCard(updateDownload, onClick = mainViewModel::downloadUpdate)
                }
            },
        )

        PhotosSelectionBar(
            selectedPhotoIds = selectedPhotoIds,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(TopAppBarDefaults.windowInsets)
                .padding(top = 8.dp)
        ) {
            PhotoUtilitiesActions(
                isLocalPhoto = false,
                selectedItems = selectedPhotoIds,
                mainViewModel = mainViewModel
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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
    download: MainViewModel.UpdateDownload,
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

            when (download) {
                is MainViewModel.UpdateDownload.Downloading -> {
                    Text(
                        stringResource(R.string.update_downloading),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    val progressModifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                    if (download.progress != null) {
                        LinearProgressIndicator(
                            progress = { download.progress },
                            modifier = progressModifier
                        )
                    } else {
                        LinearProgressIndicator(modifier = progressModifier)
                    }
                }

                MainViewModel.UpdateDownload.Failed ->
                    Text(
                        stringResource(R.string.update_download_failed),
                        style = MaterialTheme.typography.bodyMedium
                    )

                MainViewModel.UpdateDownload.Idle ->
                    Text(
                        stringResource(R.string.update_tap_to_install),
                        style = MaterialTheme.typography.bodyMedium
                    )
            }
        }
    }
}

@Composable
private fun FailedConnectionCard(mainViewModel: MainViewModel) = Card(
    modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp)
        .height(64.dp),
    colors = CardDefaults.cardColors(MaterialTheme.colorScheme.errorContainer),
    onClick = { mainViewModel.refreshPhotos() }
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


