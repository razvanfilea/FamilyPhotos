package net.theluckycoder.familyphotos.ui.feature.search

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.model.NetworkFolder
import net.theluckycoder.familyphotos.core.data.model.PhotoType
import net.theluckycoder.familyphotos.core.data.model.getFolderType
import net.theluckycoder.familyphotos.core.ui.message.snackbarAnchor
import net.theluckycoder.familyphotos.core.ui.photos.PhotosList
import net.theluckycoder.familyphotos.core.ui.photos.PhotosSelectionBar
import net.theluckycoder.familyphotos.core.ui.photos.selectionBarPadding
import net.theluckycoder.familyphotos.ui.MainViewModel
import net.theluckycoder.familyphotos.ui.feature.folders.GridFolderPreviewItem
import net.theluckycoder.familyphotos.ui.feature.utilities.PhotoUtilitiesActions
import net.theluckycoder.familyphotos.ui.navigation.FolderNav
import net.theluckycoder.familyphotos.ui.navigation.LocalNavBackStack
import net.theluckycoder.familyphotos.ui.navigation.PhotoViewerListNav

@Composable
fun SearchScreen(
    mainViewModel: MainViewModel,
    viewModel: SearchViewModel = viewModel(),
) = Box(Modifier.fillMaxSize()) {
    val backStack = LocalNavBackStack.current
    val focusRequester = remember { FocusRequester() }
    val textState = viewModel.textState
    val query by viewModel.query.collectAsState()
    val videosOnly by viewModel.videosOnly.collectAsState()
    val favoritesOnly by viewModel.favoritesOnly.collectAsState()
    val photoType by viewModel.photoType.collectAsState()
    val selectedPhotoIds = remember { mutableStateSetOf<Long>() }

    var initialFocusRequested by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!initialFocusRequested) {
            initialFocusRequested = true
            focusRequester.requestFocus()
        }
    }

    LaunchedEffect(query) { selectedPhotoIds.clear() }

    Scaffold(
        topBar = {
            FiltersRow(
                photoType = photoType,
                videosOnly = videosOnly,
                favoritesOnly = favoritesOnly,
                onPhotoTypeChange = viewModel::setPhotoType,
                onVideosOnlyChange = viewModel::setVideosOnly,
                onFavoritesOnlyChange = viewModel::setFavoritesOnly,
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = selectedPhotoIds.isEmpty(),
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 16.dp)
                    .snackbarAnchor(),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
            ) {
                TextField(
                    state = textState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                        .focusRequester(focusRequester),
                    placeholder = {
                        Text(
                            stringResource(R.string.search_hint),
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        IconButton(onClick = backStack::removeLastOrNull) {
                            Icon(
                                painter = painterResource(R.drawable.ic_arrow_back),
                                contentDescription = null
                            )
                        }
                    },
                    trailingIcon = {
                        if (textState.text.isNotEmpty()) {
                            IconButton(onClick = { textState.setTextAndPlaceCursorAtEnd("") }) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_clear),
                                    contentDescription = null
                                )
                            }
                        }
                    },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    shape = CircleShape,
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
            }
        }
    ) { padding ->
        Box(
            Modifier.padding(top = padding.calculateTopPadding())
        ) {
            Column(
                Modifier
                    .fillMaxSize()
            ) {
                if (query.isEmpty) {
                    val years by viewModel.years.collectAsState()
                    Suggestions(
                        years = years,
                        onYearClick = { textState.setTextAndPlaceCursorAtEnd(it.toString()) },
                        modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
                    )
                } else {
                    val photos = viewModel.photosPager.collectAsLazyPagingItems()
                    val timelineLayout by viewModel.timelineLayout.collectAsState()
                    val folders by viewModel.folders.collectAsState()
                    val gridState by viewModel.gridState.collectAsState()
                    val currentUser by viewModel.currentUser.collectAsState()

                    PhotosList(
                        photos = photos,
                        gridState = gridState,
                        timelineLayout = timelineLayout,
                        selectedPhotoIds = selectedPhotoIds,
                        contentPadding = PaddingValues(
                            bottom = padding.calculateBottomPadding() +
                                    selectionBarPadding(selectedPhotoIds)
                        ),
                        headerContent = {
                            CapturedAnimatedVisibility(
                                visible = folders.isNotEmpty(),
                                enter = expandVertically(),
                                exit = shrinkVertically()
                            ) {
                                FoldersRow(folders, currentUser?.userId)
                            }
                            ResultsCount(
                                count = timelineLayout.totalPhotoCount,
                                loading = photos.loadState.refresh is LoadState.Loading,
                            )
                        },
                        openPhoto = { _, photoId ->
                            val loaded = photos.itemSnapshotList.filterNotNull()
                            backStack.add(
                                PhotoViewerListNav.around(
                                    loaded,
                                    loaded.indexOfFirst { it.id == photoId })
                            )
                        },
                    )
                }
            }

        }
    }

    PhotosSelectionBar(selectedPhotoIds) {
        PhotoUtilitiesActions(
            isLocalPhoto = false,
            isFavorites = favoritesOnly,
            selectedItems = selectedPhotoIds,
            mainViewModel = mainViewModel
        )
    }
}

@Composable
private fun FiltersRow(
    photoType: PhotoType,
    videosOnly: Boolean,
    favoritesOnly: Boolean,
    onPhotoTypeChange: (PhotoType) -> Unit,
    onVideosOnlyChange: (Boolean) -> Unit,
    onFavoritesOnlyChange: (Boolean) -> Unit,
) = Row(
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier
        .fillMaxWidth()
        .windowInsetsPadding(TopAppBarDefaults.windowInsets)
        .height(IntrinsicSize.Min)
        .horizontalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 8.dp),
) {
    FilterChip(
        selected = videosOnly,
        onClick = { onVideosOnlyChange(!videosOnly) },
        label = { Text(stringResource(R.string.search_filter_videos)) },
        leadingIcon = {
            Icon(
                painterResource(if (videosOnly) R.drawable.ic_video_play_filled else R.drawable.ic_video_play),
                contentDescription = null,
                modifier = Modifier.size(FilterChipDefaults.IconSize),
            )
        },
        shape = RoundedCornerShape(16.dp),
    )
    FilterChip(
        selected = favoritesOnly,
        onClick = { onFavoritesOnlyChange(!favoritesOnly) },
        label = { Text(stringResource(R.string.title_favorites)) },
        leadingIcon = {
            Icon(
                painterResource(if (favoritesOnly) R.drawable.ic_heart_filled else R.drawable.ic_heart_outline),
                contentDescription = null,
                modifier = Modifier.size(FilterChipDefaults.IconSize),
            )
        },
        shape = RoundedCornerShape(16.dp),
    )

    VerticalDivider(Modifier.padding(vertical = 8.dp))

    PhotoType.entries.filter { it != PhotoType.All }.forEach { type ->
        val [label, icon] = when (type) {
            PhotoType.Personal -> R.string.photo_type_personal to R.drawable.ic_person_filled
            PhotoType.Family -> R.string.photo_type_family to R.drawable.ic_family_filled
            else -> R.string.photo_type_shared to R.drawable.ic_action_share
        }
        val selected = photoType == type
        FilterChip(
            selected = selected,
            onClick = { onPhotoTypeChange(if (selected) PhotoType.All else type) },
            label = { Text(stringResource(label)) },
            leadingIcon = {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    modifier = Modifier.size(FilterChipDefaults.IconSize),
                )
            },
            shape = RoundedCornerShape(16.dp),
        )
    }
}

@Composable
private fun Suggestions(
    years: List<Int>,
    onYearClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) = Column(
    modifier
        .fillMaxSize()
        .verticalScroll(rememberScrollState())
        .padding(vertical = 8.dp),
) {
    if (years.isEmpty()) return@Column

    SectionTitle(
        stringResource(R.string.search_years),
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(years) { year ->
            SuggestionChip(
                onClick = { onYearClick(year) },
                label = { Text(year.toString()) },
            )
        }
    }
}

@Composable
private fun FoldersRow(folders: List<NetworkFolder>, currentUserId: String?) = Column {
    val backStack = LocalNavBackStack.current
    SectionTitle(
        stringResource(R.string.section_folders),
        modifier = Modifier.padding(horizontal = 16.dp),
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(bottom = 8.dp),
    ) {
        items(folders, key = { it.id }) { folder ->
            GridFolderPreviewItem(
                photo = folder.getCoverPhoto(),
                folderName = folder.name,
                detailsText = pluralStringResource(
                    R.plurals.items_photos,
                    folder.count,
                    folder.count
                ),
                onClick = {
                    backStack.add(
                        FolderNav(
                            FolderNav.Source.Network(
                                folder.id,
                                folder.name,
                                folder.count
                            )
                        )
                    )
                },
                folderType = folder.getFolderType(currentUserId),
                modifier = Modifier.width(120.dp),
            )
        }
    }
}

@Composable
private fun ResultsCount(count: Int, loading: Boolean) {
    if (count == 0 && loading) return

    Text(
        if (count > 0) {
            pluralStringResource(R.plurals.items_photos, count, count)
        } else {
            stringResource(R.string.search_no_results)
        },
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) = Text(
    text,
    style = MaterialTheme.typography.titleMedium,
    fontWeight = FontWeight.SemiBold,
    modifier = modifier.padding(vertical = 8.dp),
)
