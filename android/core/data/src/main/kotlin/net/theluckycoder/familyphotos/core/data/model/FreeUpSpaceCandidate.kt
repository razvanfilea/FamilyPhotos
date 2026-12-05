package net.theluckycoder.familyphotos.core.data.model

import androidx.room.Embedded

data class FreeUpSpaceCandidate(
    @Embedded
    val photo: LocalPhoto,
    val fileSize: Long,
)
