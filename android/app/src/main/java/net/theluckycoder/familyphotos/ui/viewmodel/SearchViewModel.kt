package net.theluckycoder.familyphotos.ui.viewmodel

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.SavedStateHandleSaveableApi
import androidx.lifecycle.viewmodel.compose.saveable
import androidx.paging.Pager
import androidx.paging.cachedIn
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import net.theluckycoder.familyphotos.core.data.model.PhotoSearchQuery
import net.theluckycoder.familyphotos.core.data.model.PhotoType
import net.theluckycoder.familyphotos.core.data.model.TimelineLayout
import net.theluckycoder.familyphotos.core.data.repository.SearchRepository
import net.theluckycoder.familyphotos.ui.viewmodel.MainViewModel.Companion.PAGING_CONFIG
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchRepository: SearchRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

    @OptIn(SavedStateHandleSaveableApi::class)
    val textState: TextFieldState =
        savedStateHandle.saveable(KEY_TEXT, saver = TextFieldState.Saver) {
            TextFieldState()
        }
    val videosOnly: StateFlow<Boolean> = savedStateHandle.getStateFlow(KEY_VIDEOS_ONLY, false)
    val favoritesOnly: StateFlow<Boolean> = savedStateHandle.getStateFlow(KEY_FAVORITES_ONLY, false)
    val recentlyAdded: StateFlow<Boolean> = savedStateHandle.getStateFlow(KEY_RECENTLY_ADDED, false)
    val photoType: StateFlow<PhotoType> =
        savedStateHandle.getStateFlow(KEY_PHOTO_TYPE, PhotoType.All)

    val gridState = MutableStateFlow(LazyGridState())

    val query: StateFlow<PhotoSearchQuery> = combine(
        snapshotFlow { textState.text.toString() }
            .debounce { if (it.isEmpty()) 0 else TYPING_DEBOUNCE_MS },
        videosOnly,
        favoritesOnly,
        recentlyAdded,
        photoType,
        PhotoSearchQuery::parse,
    )
        .distinctUntilChanged()
        .onEach { gridState.value = LazyGridState() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, PhotoSearchQuery())

    val photosPager = query
        .flatMapLatest { query -> Pager(PAGING_CONFIG) { searchRepository.searchPhotosPaged(query) }.flow }
        .cachedIn(viewModelScope)

    val timelineLayout: StateFlow<TimelineLayout> = query
        .flatMapLatest { query ->
            if (query.recentlyAdded) {
                searchRepository.searchCount(query).map(TimelineLayout::flat)
            } else {
                searchRepository.searchMonthSummaries(query).map(TimelineLayout::build)
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TimelineLayout.EMPTY)

    val folders = query
        .flatMapLatest(searchRepository::searchFolders)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val years = searchRepository.getYears()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setVideosOnly(value: Boolean) {
        savedStateHandle[KEY_VIDEOS_ONLY] = value
    }

    fun setFavoritesOnly(value: Boolean) {
        savedStateHandle[KEY_FAVORITES_ONLY] = value
    }

    fun setRecentlyAdded(value: Boolean) {
        savedStateHandle[KEY_RECENTLY_ADDED] = value
    }

    fun setPhotoType(value: PhotoType) {
        savedStateHandle[KEY_PHOTO_TYPE] = value
    }

    private companion object {
        const val KEY_TEXT = "text"
        const val KEY_VIDEOS_ONLY = "videos_only"
        const val KEY_FAVORITES_ONLY = "favorites_only"
        const val KEY_RECENTLY_ADDED = "recently_added"
        const val KEY_PHOTO_TYPE = "photo_type"
        const val TYPING_DEBOUNCE_MS = 300L
    }
}
