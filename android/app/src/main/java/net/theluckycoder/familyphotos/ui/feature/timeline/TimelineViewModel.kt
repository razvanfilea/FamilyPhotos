package net.theluckycoder.familyphotos.ui.feature.timeline

import android.util.Log
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.cachedIn
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.theluckycoder.familyphotos.BuildConfig
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.local.datastore.SettingsDataStore
import net.theluckycoder.familyphotos.core.data.local.datastore.UserDataStore
import net.theluckycoder.familyphotos.core.data.model.Memory
import net.theluckycoder.familyphotos.core.data.model.PhotoType
import net.theluckycoder.familyphotos.core.data.repository.AppUpdateRepository
import net.theluckycoder.familyphotos.core.data.repository.LoginRepository
import net.theluckycoder.familyphotos.core.data.repository.PhotosRepository
import net.theluckycoder.familyphotos.core.data.sync.RefreshPhotosUseCase
import net.theluckycoder.familyphotos.core.ui.message.SnackbarManager
import net.theluckycoder.familyphotos.core.ui.message.UiMessageType
import net.theluckycoder.familyphotos.core.ui.photos.TimelineLayout
import net.theluckycoder.familyphotos.utils.PAGING_CONFIG
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TimelineViewModel @Inject constructor(
    private val photosRepository: PhotosRepository,
    settingsStore: SettingsDataStore,
    userDataStore: UserDataStore,
    private val refreshPhotosUseCase: RefreshPhotosUseCase,
    private val loginRepository: LoginRepository,
    private val snackbarManager: SnackbarManager,
    private val appUpdateRepository: AppUpdateRepository,
) : ViewModel() {

    val currentUser = userDataStore.user
    val isRefreshing = refreshPhotosUseCase.isRefreshing
    val isOnline = refreshPhotosUseCase.isOnline

    val isUpdateAvailable: StateFlow<Boolean> = appUpdateRepository.latestVersion
        .map { latest -> latest != null && latest > BuildConfig.VERSION_CODE }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val updateState = appUpdateRepository.updateState
    val installUpdate = appUpdateRepository.installRequests

    fun downloadUpdate() = appUpdateRepository.downloadUpdate()

    private var refreshJob: Job? = null

    init {
        viewModelScope.launch {
            userDataStore.user.collectLatest { newUser ->
                if (newUser != null) refreshPhotos()
            }
        }
    }

    fun refreshPhotos() {
        if (!BuildConfig.DEBUG && !BuildConfig.BENCHMARK) {
            viewModelScope.launch { appUpdateRepository.checkForUpdate() }
        }
        if (refreshJob?.isActive == true) return

        refreshJob = viewModelScope.launch(Dispatchers.IO) {
            when (val result = refreshPhotosUseCase()) {
                is RefreshPhotosUseCase.Result.Error -> {
                    Log.e("TimelineViewModel", "Failed to refresh data", result.throwable)
                    snackbarManager.showMessage(R.string.error_refresh_failed, UiMessageType.Error)
                }

                RefreshPhotosUseCase.Result.NotLoggedIn -> loginRepository.logout()

                RefreshPhotosUseCase.Result.Success -> {}
            }
        }
    }

    val timelinePager = settingsStore.photoType.flatMapLatest { photoType ->
        Pager(PAGING_CONFIG) {
            photosRepository.getAllPhotosPaged(photoType)
        }.flow
    }.cachedIn(viewModelScope)

    val memories: StateFlow<TimelineMemories?> = settingsStore.photoType
        .flatMapLatest { photoType ->
            photosRepository.getMemories(photoType).map { TimelineMemories(photoType, it) }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), null)

    val timelineLayout: StateFlow<TimelineLayout> = settingsStore.photoType
        .flatMapLatest { photoType -> photosRepository.getMonthSummaries(photoType) }
        .map { summaries -> TimelineLayout.build(summaries) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(), TimelineLayout.EMPTY)

    val memoriesListState = LazyListState()
    val timelineGridState = LazyGridState()
}

data class TimelineMemories(
    val photoType: PhotoType,
    val memories: List<Memory>,
)