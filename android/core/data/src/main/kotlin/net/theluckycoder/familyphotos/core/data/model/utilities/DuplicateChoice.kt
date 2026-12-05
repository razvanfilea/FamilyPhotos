package net.theluckycoder.familyphotos.core.data.model.utilities

import net.theluckycoder.familyphotos.core.data.model.NetworkPhoto

/**
 * A way to resolve a group of duplicates: keep [keep] and move the other copies, [trash], to the trash.
 * [trash] holds every other copy of the group, including ones that look the same as [keep].
 */
data class DuplicateChoice(
    val keep: NetworkPhoto,
    val trash: List<NetworkPhoto>,
) {
    val freedBytes: Long
        get() = trash.sumOf { it.fileSize }
}

/** Resolves the group of [copies] in one step, for a bulk action. */
data class DuplicateResolution(
    val copies: List<NetworkPhoto>,
    val choice: DuplicateChoice,
)

/**
 * The summary of a bulk action: how many photos go to the trash and how much space that frees.
 */
data class DuplicateBulkAction(
    val resolutions: List<DuplicateResolution>,
) {
    val groupCount: Int
        get() = resolutions.size

    val photoCount: Int
        get() = resolutions.sumOf { it.choice.trash.size }

    val freedBytes: Long
        get() = resolutions.sumOf { it.choice.freedBytes }

    val trashIds: List<Long>
        get() = resolutions.flatMap { r -> r.choice.trash.map { it.id } }
}
