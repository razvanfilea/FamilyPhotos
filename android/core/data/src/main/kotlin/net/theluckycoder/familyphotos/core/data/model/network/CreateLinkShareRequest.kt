package net.theluckycoder.familyphotos.core.data.model.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class CreateLinkShareRequest(
    @SerialName("folder_id") val folderId: Long,
    @SerialName("can_upload") val canUpload: Boolean = false,
    @SerialName("expires_at") val expiresAt: Long?,
)
