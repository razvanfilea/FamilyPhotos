package net.theluckycoder.familyphotos.ui.screen.tabs

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import net.theluckycoder.familyphotos.ui.FolderNav
import net.theluckycoder.familyphotos.ui.LocalNavBackStack
import net.theluckycoder.familyphotos.ui.LocalSettingsDataStore
import net.theluckycoder.familyphotos.ui.composables.FoldersGridList
import net.theluckycoder.familyphotos.ui.composables.PhotoTypeChips
import net.theluckycoder.familyphotos.ui.viewmodel.FoldersTabViewModel

@Composable
fun NetworkFoldersTab(foldersTabViewModel: FoldersTabViewModel, contentPadding: PaddingValues) {
    val backStack = LocalNavBackStack.current
    val folders by foldersTabViewModel.networkFolders.collectAsState()
    val currentUser by foldersTabViewModel.currentUser.collectAsState(null)
    val settingsDataStore = LocalSettingsDataStore.current
    val sortOrder by settingsDataStore.networkFolderSortOrder.collectAsState()

    FoldersGridList(
        folders = folders,
        onFolderClick = { folder ->
            backStack.add(FolderNav(FolderNav.Source.Network(folder.id, folder.name, folder.count)))
        },
        sortOrder = sortOrder,
        contentPadding = TopAppBarDefaults.windowInsets
            .add(WindowInsets(bottom = contentPadding.calculateBottomPadding()))
            .asPaddingValues(),
        onSortOrderChange = settingsDataStore::setNetworkFolderSortOrder,
        currentUserId = currentUser?.userId,
        extraHeader = {
            val settingsDataStore = LocalSettingsDataStore.current
            val selectedPhotoType by settingsDataStore.photoType.collectAsState()

            PhotoTypeChips(
                selectedPhotoType = selectedPhotoType,
                onChangePhotoType = settingsDataStore::setSelectedPhotoType,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    )
}
