package net.theluckycoder.familyphotos.core.data.model.utilities

import androidx.room.Embedded
import net.theluckycoder.familyphotos.core.data.model.LocalPhoto

data class FreeUpSpaceCandidate(
    @Embedded
    val photo: LocalPhoto,
    val fileSize: Long,
)
