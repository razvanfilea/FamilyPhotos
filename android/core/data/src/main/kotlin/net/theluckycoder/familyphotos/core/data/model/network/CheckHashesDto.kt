package net.theluckycoder.familyphotos.core.data.model.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class CheckHashesRequest(
    @SerialName("hashes")
    val hashes: List<String>,
)

@Serializable
internal data class CheckHashesResponse(
    @SerialName("photo_ids")
    val photoIds: Map<String, Long> = emptyMap(),
)
