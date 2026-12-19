package net.theluckycoder.familyphotos.ui.feature.home

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import net.theluckycoder.familyphotos.R

enum class HomeSection(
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

