package net.theluckycoder.familyphotos.ui.feature.utilities

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.theluckycoder.familyphotos.core.data.local.datastore.SettingsDataStore
import net.theluckycoder.familyphotos.core.data.model.FolderSortOrder
import net.theluckycoder.familyphotos.core.data.model.LocalFolder
import net.theluckycoder.familyphotos.core.data.model.LocalPhoto
import net.theluckycoder.familyphotos.core.data.model.utilities.FreeUpSpaceCandidate
import net.theluckycoder.familyphotos.core.data.model.utilities.FreeUpSpaceSettings
import net.theluckycoder.familyphotos.core.data.repository.FoldersRepository
import net.theluckycoder.familyphotos.core.data.repository.FreeUpSpaceRepository
import net.theluckycoder.familyphotos.core.data.sync.RefreshPhotosUseCase
import java.io.IOException
import javax.inject.Inject

@HiltViewModel
class FreeUpSpaceViewModel @Inject constructor(
    private val settingsDataStore: SettingsDataStore,
    private val freeUpSpaceRepository: FreeUpSpaceRepository,
    private val foldersRepository: FoldersRepository,
    private val refreshPhotosUseCase: RefreshPhotosUseCase,
) : ViewModel() {

    val settings: StateFlow<FreeUpSpaceSettings?> = settingsDataStore.freeUpSpaceSettings
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val folders: StateFlow<List<LocalFolder>> =
        foldersRepository.localFoldersFlow(FolderSortOrder.NAME_ASC)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _state = MutableStateFlow<FreeUpSpaceState>(FreeUpSpaceState.Idle)
    val state: StateFlow<FreeUpSpaceState> = _state.asStateFlow()

    private val _trashRequests = Channel<List<Uri>>()
    val trashRequests = _trashRequests.receiveAsFlow()

    private var pendingBatches = ArrayDeque<List<FreeUpSpaceCandidate>>()
    private var trashedIds = ArrayList<Long>()
    private var trashedBytes = 0L
    private var scannedBeforeTrash: FreeUpSpaceState.Scanned? = null

    init {
        viewModelScope.launch {
            val folders = foldersRepository.localFoldersFlow(FolderSortOrder.NAME_ASC)
                .first { it.isNotEmpty() }
            settingsDataStore.initFreeUpSpaceKeptFolders(folders.map { it.name })
        }
    }

    private val isBusy
        get() = _state.value is FreeUpSpaceState.Working || _state.value is FreeUpSpaceState.Trashing

    private fun updateSettings(update: suspend () -> Unit) {
        if (isBusy) return
        _state.value = FreeUpSpaceState.Idle
        viewModelScope.launch { update() }
    }

    fun setKeepFavorites(value: Boolean) =
        updateSettings { settingsDataStore.setFreeUpSpaceKeepFavorites(value) }

    fun setKeepMediaType(value: FreeUpSpaceSettings.KeepMediaType) =
        updateSettings { settingsDataStore.setFreeUpSpaceKeepMediaType(value) }

    fun setKeepFolder(folder: String, keep: Boolean) =
        updateSettings { settingsDataStore.setFreeUpSpaceKeepFolder(folder, keep) }

    fun setCutoff(cutoff: FreeUpSpaceSettings.Cutoff) =
        updateSettings { settingsDataStore.setFreeUpSpaceCutoff(cutoff) }

    fun scan() {
        if (isBusy) return
        viewModelScope.launch {
            val verified = findVerifiedCandidates(onlyIds = null) ?: return@launch
            _state.value = FreeUpSpaceState.Scanned(
                verified.map { it.photo },
                verified.sumOf { it.fileSize }
            )
        }
    }

    fun scanIfNeeded() {
        if (_state.value !is FreeUpSpaceState.Scanned) scan()
    }

    fun moveToTrash() {
        val scanned = _state.value as? FreeUpSpaceState.Scanned ?: return
        viewModelScope.launch {
            val verified =
                findVerifiedCandidates(onlyIds = scanned.photos.mapTo(HashSet()) { it.id })
                    ?: return@launch

            pendingBatches = ArrayDeque(verified.chunked(TRASH_BATCH_SIZE))
            trashedIds = ArrayList()
            trashedBytes = 0L
            scannedBeforeTrash = scanned
            sendNextBatch()
        }
    }

    fun onTrashResult(confirmed: Boolean) {
        val batch = pendingBatches.removeFirstOrNull() ?: return
        if (confirmed) {
            batch.mapTo(trashedIds) { it.photo.id }
            trashedBytes += batch.sumOf { it.fileSize }
        } else {
            pendingBatches.clear()
            if (trashedIds.isEmpty()) {
                _state.value = scannedBeforeTrash ?: FreeUpSpaceState.Idle
                scannedBeforeTrash = null
                return
            }
        }
        sendNextBatch()
    }

    private fun sendNextBatch() {
        val batch = pendingBatches.firstOrNull()
        if (batch == null) {
            scannedBeforeTrash = null
            viewModelScope.launch(Dispatchers.IO) {
                _state.value = FreeUpSpaceState.Working(FreeUpSpaceState.Step.Refreshing)
                foldersRepository.removeLocalPhotos(trashedIds)
                foldersRepository.updatePhoneAlbums()
                _state.value = FreeUpSpaceState.Done(trashedIds.size, trashedBytes)
            }
            return
        }
        _state.value = FreeUpSpaceState.Trashing(
            trashedIds.size,
            trashedIds.size + pendingBatches.sumOf { it.size }
        )
        viewModelScope.launch { _trashRequests.send(batch.map { it.photo.uri }) }
    }

    private suspend fun findVerifiedCandidates(onlyIds: Set<Long>?): List<FreeUpSpaceCandidate>? {
        val settings = settings.value ?: settingsDataStore.freeUpSpaceSettings.first()
        _state.value = FreeUpSpaceState.Working(FreeUpSpaceState.Step.Syncing)

        val synced = refreshPhotosUseCase() is RefreshPhotosUseCase.Result.Success &&
                refreshPhotosUseCase.isOnline.value
        if (!synced) {
            _state.value = FreeUpSpaceState.Failed
            return null
        }

        val candidates = freeUpSpaceRepository.findCandidates(settings)
            .filter { onlyIds == null || it.photo.id in onlyIds }

        val verified = try {
            freeUpSpaceRepository.verify(candidates) { checked, total ->
                _state.value =
                    FreeUpSpaceState.Working(FreeUpSpaceState.Step.Checking, checked, total)
            }
        } catch (e: IOException) {
            Log.e(TAG, "Failed to check the photos with the server", e)
            null
        }
        if (verified == null) _state.value = FreeUpSpaceState.Failed
        return verified
    }

    private companion object {
        const val TAG = "FreeUpSpaceViewModel"
        const val TRASH_BATCH_SIZE = 2000
    }
}

sealed interface FreeUpSpaceState {
    data object Idle : FreeUpSpaceState

    data class Working(val step: Step, val done: Int = 0, val total: Int = 0) : FreeUpSpaceState

    data class Scanned(val photos: List<LocalPhoto>, val totalBytes: Long) : FreeUpSpaceState

    data class Trashing(val trashed: Int, val total: Int) : FreeUpSpaceState

    data class Done(val count: Int, val bytes: Long) : FreeUpSpaceState

    data object Failed : FreeUpSpaceState

    enum class Step { Syncing, Checking, Refreshing }
}
