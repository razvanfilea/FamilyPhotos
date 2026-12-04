package net.theluckycoder.familyphotos.core.data.repository

import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import net.theluckycoder.familyphotos.core.data.local.datastore.UserDataStore
import net.theluckycoder.familyphotos.core.data.local.db.NetworkPhotosDao
import net.theluckycoder.familyphotos.core.data.model.FolderSortOrder
import net.theluckycoder.familyphotos.core.data.model.NetworkFolder
import net.theluckycoder.familyphotos.core.data.model.NetworkPhotoThumbnail
import net.theluckycoder.familyphotos.core.data.model.PhotoSearchQuery
import net.theluckycoder.familyphotos.core.data.model.VIDEO_EXTENSIONS
import net.theluckycoder.familyphotos.core.data.model.db.MonthSummary
import net.theluckycoder.familyphotos.core.data.utils.toContainsGlob
import javax.inject.Inject

class SearchRepository @Inject internal constructor(
    private val networkPhotosDao: NetworkPhotosDao,
    private val foldersRepository: FoldersRepository,
    private val userDataStore: UserDataStore,
) {

    private val currentUserId: String get() = userDataStore.user.value?.userId ?: ""

    fun searchPhotosPaged(query: PhotoSearchQuery): PagingSource<Int, NetworkPhotoThumbnail> =
        with(query) {
            networkPhotosDao.searchPhotosPaged(
                text.toContainsGlob(),
                year,
                year?.toString()?.toContainsGlob(),
                month,
                monthWord?.toContainsGlob(),
                videosOnly,
                favoritesOnly,
                photoType,
                currentUserId,
                VIDEO_EXTENSIONS,
                recentlyAdded,
                limit(),
            )
        }

    /** Recently added photos are sorted by upload, so they aren't grouped by month. */
    fun searchCount(query: PhotoSearchQuery): Flow<Int> = with(query) {
        networkPhotosDao.searchCount(
            text.toContainsGlob(),
            year,
            year?.toString()?.toContainsGlob(),
            month,
            monthWord?.toContainsGlob(),
            videosOnly,
            favoritesOnly,
            photoType,
            currentUserId,
            VIDEO_EXTENSIONS,
            recentlyAdded,
            limit(),
        )
    }

    fun searchMonthSummaries(query: PhotoSearchQuery): Flow<List<MonthSummary>> = with(query) {
        networkPhotosDao.searchMonthSummaries(
            text.toContainsGlob(),
            year,
            year?.toString()?.toContainsGlob(),
            month,
            monthWord?.toContainsGlob(),
            videosOnly,
            favoritesOnly,
            photoType,
            currentUserId,
            VIDEO_EXTENSIONS,
        )
    }

    fun searchFolders(query: PhotoSearchQuery): Flow<List<NetworkFolder>> = with(query) {
        if (text.isEmpty() && year == null && month == null) return flowOf(emptyList())

        val folderIds = networkPhotosDao.searchFolderIds(
            text.toContainsGlob(),
            year,
            year?.toString()?.toContainsGlob(),
            month,
            monthWord?.toContainsGlob(),
            videosOnly,
            favoritesOnly,
            photoType,
            currentUserId,
            VIDEO_EXTENSIONS,
            recentlyAdded,
            limit(),
        )
        return combine(
            foldersRepository.networkFoldersFlow(photoType, FolderSortOrder.DATE_DESC),
            folderIds,
        ) { folders, ids ->
            val idSet = ids.toHashSet()
            folders.filter { it.id in idSet }
        }
    }

    fun getYears(): Flow<List<Int>> = networkPhotosDao.getYears()

    private fun PhotoSearchQuery.limit() = if (recentlyAdded) RECENTLY_ADDED_LIMIT else -1

    private companion object {
        const val RECENTLY_ADDED_LIMIT = 500
    }
}
