package net.theluckycoder.familyphotos.core.data.model.network

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class StorageStatisticsDto(
    val available: Long? = null,
    val family: CountSizeDto,
    val users: List<UserStorageDto>,
)

@Immutable
@Serializable
data class CountSizeDto(
    val count: Long,
    val size: Long,
)

@Immutable
@Serializable
data class UserStorageDto(
    @SerialName("user_id")
    val userId: String,
    @SerialName("display_name")
    val displayName: String,
    val count: Long,
    val size: Long,
)
