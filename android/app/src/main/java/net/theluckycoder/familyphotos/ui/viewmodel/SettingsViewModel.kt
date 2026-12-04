package net.theluckycoder.familyphotos.ui.viewmodel

import android.app.Application
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.WorkManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import net.theluckycoder.familyphotos.BuildConfig
import net.theluckycoder.familyphotos.core.data.local.datastore.SettingsDataStore
import net.theluckycoder.familyphotos.core.data.local.datastore.SharedActivityStore
import net.theluckycoder.familyphotos.core.data.local.datastore.UserDataStore
import net.theluckycoder.familyphotos.domain.RefreshPhotosUseCase
import net.theluckycoder.familyphotos.notifications.MemoriesNotifier
import net.theluckycoder.familyphotos.notifications.SharedFolderNotifier
import net.theluckycoder.familyphotos.workers.cancelMemoriesWorker
import net.theluckycoder.familyphotos.workers.cancelSharedActivityWorker
import net.theluckycoder.familyphotos.workers.enqueueMemoriesWorker
import net.theluckycoder.familyphotos.workers.enqueuePeriodBackupWorker
import net.theluckycoder.familyphotos.workers.enqueueSharedActivityWorker
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val application: Application,
    private val settingsDataStore: SettingsDataStore,
    userDataStore: UserDataStore,
    private val workManager: WorkManager,
    private val sharedActivityStore: SharedActivityStore,
    private val sharedFolderNotifier: SharedFolderNotifier,
    private val memoriesNotifier: MemoriesNotifier,
    private val refreshPhotosUseCase: RefreshPhotosUseCase,
) : ViewModel() {

    enum class ResyncState { Idle, Running, Done, Failed }

    val backupOverMobileData: StateFlow<Boolean> = settingsDataStore.backupOverMobileData
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val backupVideosOnWifiOnly: StateFlow<Boolean> = settingsDataStore.backupVideosOnWifiOnly
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val backupOnlyWhileCharging: StateFlow<Boolean> = settingsDataStore.backupOnlyWhileCharging
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val notifySharedFolders: StateFlow<Boolean> = settingsDataStore.notifySharedFolders
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val notifyMemories: StateFlow<Boolean> = settingsDataStore.notifyMemories
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

    val cacheSizeMb: StateFlow<Int> = settingsDataStore.cacheSizeMbFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5000),
            SettingsDataStore.DEFAULT_CACHE_SIZE
        )

    private val _cacheUsageBytes = MutableStateFlow(0L)
    val cacheUsageBytes: StateFlow<Long> = _cacheUsageBytes.asStateFlow()

    private val _resyncState = MutableStateFlow(ResyncState.Idle)
    val resyncState: StateFlow<ResyncState> = _resyncState.asStateFlow()

    val appVersion: String = BuildConfig.VERSION_NAME
    val serverAddress: StateFlow<String> = userDataStore.serverAddress
        .map { it ?: "" }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    init {
        refreshCacheUsage()
    }

    fun setBackupOverMobileData(value: Boolean) {
        viewModelScope.launch {
            settingsDataStore.setBackupOverMobileData(value)
            workManager.enqueuePeriodBackupWorker(
                settingsDataStore,
                ExistingPeriodicWorkPolicy.UPDATE
            )
        }
    }

    fun setBackupVideosOnWifiOnly(value: Boolean) {
        viewModelScope.launch { settingsDataStore.setBackupVideosOnWifiOnly(value) }
    }

    fun setBackupOnlyWhileCharging(value: Boolean) {
        viewModelScope.launch {
            settingsDataStore.setBackupOnlyWhileCharging(value)
            workManager.enqueuePeriodBackupWorker(
                settingsDataStore,
                ExistingPeriodicWorkPolicy.UPDATE
            )
        }
    }

    fun setNotifySharedFolders(value: Boolean) {
        viewModelScope.launch {
            settingsDataStore.setNotifySharedFolders(value)
            if (value) {
                workManager.enqueueSharedActivityWorker(ExistingPeriodicWorkPolicy.UPDATE)
            } else {
                workManager.cancelSharedActivityWorker()
                sharedFolderNotifier.cancelAll()
                sharedActivityStore.update { it.copy(folders = emptyList()) }
            }
        }
    }

    fun setNotifyMemories(value: Boolean) {
        viewModelScope.launch {
            settingsDataStore.setNotifyMemories(value)
            if (value) {
                workManager.enqueueMemoriesWorker()
            } else {
                workManager.cancelMemoriesWorker()
            }
        }
    }

    fun setCacheSize(value: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsDataStore.dataStore().edit { it[SettingsDataStore.CACHE_SIZE] = value }
        }
    }

    fun clearCache() {
        viewModelScope.launch(Dispatchers.IO) {
            application.cacheDir.resolve("image_cache").deleteRecursively()
            refreshCacheUsage()
        }
    }

    fun resync() {
        if (_resyncState.value == ResyncState.Running) return
        _resyncState.value = ResyncState.Running
        viewModelScope.launch {
            val result = refreshPhotosUseCase(refreshDeviceAlbums = false, fullResync = true)
            _resyncState.value =
                if (result is RefreshPhotosUseCase.Result.Success) ResyncState.Done else ResyncState.Failed
        }
    }

    private fun refreshCacheUsage() {
        viewModelScope.launch(Dispatchers.IO) {
            val cacheDir = application.cacheDir.resolve("image_cache")
            val size = if (cacheDir.exists()) {
                cacheDir.walkBottomUp().filter { it.isFile }.sumOf { it.length() }
            } else 0L
            _cacheUsageBytes.value = size
        }
    }
}
