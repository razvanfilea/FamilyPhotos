package net.theluckycoder.familyphotos.core.data.model.utilities

import net.theluckycoder.familyphotos.core.data.model.network.StorageStatisticsDto

data class CachedStorageStatistics(
    val stats: StorageStatisticsDto,
    val fetchedAt: Long,
)
