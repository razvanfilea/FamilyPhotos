package net.theluckycoder.familyphotos.core.data.model.utilities

import androidx.compose.runtime.Immutable

@Immutable
data class FreeUpSpaceSettings(
    val keepFavorites: Boolean = true,
    val keepMediaType: KeepMediaType = KeepMediaType.None,
    val keptFolders: Set<String> = emptySet(),
    val cutoff: Cutoff? = null,
) {
    sealed interface Cutoff {
        data class OlderThanDays(val days: Int) : Cutoff
        data class TakenBefore(val epochDay: Long) : Cutoff
    }

    enum class KeepMediaType(val id: Int) {
        None(0),
        Photos(1),
        Videos(2);

        companion object {
            fun fromId(id: Int?) = entries.firstOrNull { it.id == id } ?: None
        }
    }

    companion object {
        private val MESSAGING_APPS =
            listOf("whatsapp", "telegram", "signal", "messenger", "viber", "wechat", "line")

        fun defaultKeptFolders(folders: Collection<String>): Set<String> =
            folders.filterTo(mutableSetOf()) { folder ->
                val name = folder.lowercase()
                MESSAGING_APPS.any { it in name }
            }
    }
}
