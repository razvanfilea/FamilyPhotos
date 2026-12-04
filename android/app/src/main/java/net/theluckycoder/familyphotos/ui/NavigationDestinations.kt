package net.theluckycoder.familyphotos.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.model.Photo
import net.theluckycoder.familyphotos.core.data.model.PhotoType

@Serializable
object TopLevelNav : NavKey

enum class TopLevelTab(
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val selectedIcon: Int,
    @param:StringRes val sectionName: Int
) {
    Timeline(R.drawable.tab_photos_outline, R.drawable.tab_photos_filled, R.string.section_photos),
    NetworkFolders(
        R.drawable.tab_network_folder_outlined,
        R.drawable.tab_network_folder_filled,
        R.string.section_folders
    ),
    Device(R.drawable.tab_device_outline, R.drawable.tab_device_filled, R.string.section_device),
}

@Serializable
data class FolderNav(
    val source: Source
) : NavKey {

    @Serializable
    sealed class Source {
        @Serializable
        data object Favorites : Source()

        @Serializable
        data class Network(val folderId: Long, val folderName: String, val photoCount: Int = 0) :
            Source()

        @Serializable
        data class Local(val name: String, val photoCount: Int = 0) : Source()
    }
}

@Serializable
data class PhotoViewerFlowNav(
    val initialPhotoIndex: Int,
    val source: Source,
) : NavKey {
    @Serializable
    enum class Source {
        Timeline,
        Network,
        Local,
        Favorites
    }
}

@Serializable
data class PhotoViewerListNav(
    val photos: List<Photo>,
    val initialPhotoIndex: Int = 0,
) : NavKey {
    companion object {
        // All the photos of a big list wouldn't fit in the saved state
        private const val RANGE = 100

        fun around(photos: List<Photo>, index: Int): PhotoViewerListNav {
            val from = (index - RANGE).coerceAtLeast(0)
            val to = (index + RANGE + 1).coerceAtMost(photos.size)
            return PhotoViewerListNav(photos.subList(from, to).toList(), index - from)
        }
    }
}

/**
 * The story of today's memory from [yearsAgo] years ago, among the memories of [photoType]: the
 * widgets and notifications don't follow the timeline's filter.
 */
@Serializable
data class MemoryNav(
    val yearsAgo: Int,
    val photoType: PhotoType,
) : NavKey

/** A slideshow of a whole folder, in its order, or of some photos, newest first. */
@Serializable
data class SlideshowNav(
    val source: Source,
) : NavKey {
    @Serializable
    sealed class Source {
        @Serializable
        data class Folder(val folder: FolderNav.Source) : Source()

        /**
         * Selected photos, kept in [net.theluckycoder.familyphotos.ui.viewmodel.SlideshowSelections]
         * under [selectionId]: thousands of ids wouldn't fit in the saved state.
         */
        @Serializable
        data class Selection(val selectionId: Long, val isLocal: Boolean) : Source()
    }
}

@Serializable
class MovePhotosNav(
    val photoIds: LongArray,
) : NavKey

@Serializable
class UploadPhotosNav(
    val photoIds: LongArray,
) : NavKey


@Serializable
object DuplicatesNav : NavKey

@Serializable
object LargeFilesNav : NavKey

@Serializable
object FreeUpSpaceNav : NavKey

@Serializable
object AccountNav : NavKey

@Serializable
object SettingsNav : NavKey

@Serializable
object TrashNav : NavKey

@Serializable
object SearchNav : NavKey
