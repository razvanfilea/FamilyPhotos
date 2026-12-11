package net.theluckycoder.familyphotos.ui.feature.utilities

import android.content.Intent
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import net.theluckycoder.camera.CameraActivity
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.model.network.StorageStatisticsDto
import net.theluckycoder.familyphotos.core.data.model.network.UserDto
import net.theluckycoder.familyphotos.core.data.model.utilities.CachedStorageStatistics
import net.theluckycoder.familyphotos.core.ui.common.UserAvatar
import net.theluckycoder.familyphotos.core.ui.theme.FavoriteColor
import net.theluckycoder.familyphotos.ui.navigation.AccountNav
import net.theluckycoder.familyphotos.ui.navigation.DuplicatesNav
import net.theluckycoder.familyphotos.ui.navigation.FolderNav
import net.theluckycoder.familyphotos.ui.navigation.FreeUpSpaceNav
import net.theluckycoder.familyphotos.ui.navigation.HomeNav
import net.theluckycoder.familyphotos.ui.navigation.LargeFilesNav
import net.theluckycoder.familyphotos.ui.navigation.LocalNavBackStack
import net.theluckycoder.familyphotos.ui.navigation.SettingsNav
import net.theluckycoder.familyphotos.ui.navigation.TrashNav
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    viewModel: UtilitiesViewModel = viewModel(),
) {
    val backStack = LocalNavBackStack.current
    val ctx = LocalContext.current
    val user by viewModel.currentUser.collectAsState()
    val storageStatistics by viewModel.storageStatistics.collectAsState()
    val refreshFailed by viewModel.refreshFailed.collectAsState()
    var showSignOutDialog by rememberSaveable { mutableStateOf(false) }

    Surface(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(bottom = 16.dp),
        ) {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                navigationIcon = {
                    IconButton(onClick = {
                        if (backStack.lastOrNull() is AccountNav) backStack.removeLastOrNull()
                    }) {
                        Icon(
                            painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.action_close),
                        )
                    }
                },
                windowInsets = WindowInsets(0),
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )

            user?.let {
                ProfileHeader(it)
                HorizontalDivider()
            }

            if (storageStatistics != null || !refreshFailed) {
                StorageSection(storageStatistics, refreshFailed)
                HorizontalDivider()
            }

            Spacer(Modifier.height(8.dp))
            AccountAction(
                iconId = R.drawable.ic_heart_outline,
                text = stringResource(R.string.title_favorites),
                iconTint = FavoriteColor,
                onClick = { backStack.add(FolderNav(FolderNav.Source.Favorites)) },
            )
            AccountAction(
                iconId = R.drawable.ic_exif_camera,
                text = stringResource(R.string.camera_name),
                iconTint = Color(0xFF26A69A), // Teal
                onClick = { ctx.startActivity(Intent(ctx, CameraActivity::class.java)) },
            )
            AccountAction(
                iconId = R.drawable.ic_duplicates_outlined,
                text = stringResource(R.string.title_duplicates),
                iconTint = Color(0xFFFF7043), // Deep Orange
                onClick = { backStack.add(DuplicatesNav) },
            )
            AccountAction(
                iconId = R.drawable.ic_large_photos,
                text = stringResource(R.string.title_large_files),
                iconTint = Color(0xFF42A5F5), // Blue
                onClick = { backStack.add(LargeFilesNav) },
            )
            AccountAction(
                iconId = R.drawable.ic_free_up_space,
                text = stringResource(R.string.title_free_up_space),
                iconTint = Color(0xFF66BB6A),
                onClick = { backStack.add(FreeUpSpaceNav) },
            )
            AccountAction(
                iconId = R.drawable.ic_action_delete,
                text = stringResource(R.string.title_trash),
                iconTint = Color(0xFFEF5350), // Red
                onClick = { backStack.add(TrashNav) },
            )

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            AccountAction(
                iconId = R.drawable.ic_settings_outline,
                text = stringResource(R.string.title_settings),
                iconTint = Color(0xFF78909C), // Blue Grey
                onClick = { backStack.add(SettingsNav) },
            )
            AccountAction(
                iconId = R.drawable.ic_logout,
                text = stringResource(R.string.settings_sign_out),
                iconTint = MaterialTheme.colorScheme.error,
                onClick = { showSignOutDialog = true },
            )
        }
    }

    if (showSignOutDialog) {
        SignOutConfirmationDialog(
            onConfirm = {
                showSignOutDialog = false
                viewModel.signOut()
                backStack.retainAll { it is HomeNav }
            },
            onDismiss = { showSignOutDialog = false },
        )
    }
}

@Composable
private fun SignOutConfirmationDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(stringResource(R.string.settings_sign_out)) },
    text = { Text(stringResource(R.string.settings_sign_out_confirm)) },
    confirmButton = {
        TextButton(onClick = onConfirm) {
            Text(
                text = stringResource(R.string.settings_sign_out),
                color = MaterialTheme.colorScheme.error,
            )
        }
    },
    dismissButton = {
        TextButton(onClick = onDismiss) {
            Text(stringResource(R.string.action_cancel))
        }
    },
)

@Composable
private fun ProfileHeader(user: UserDto) = Row(
    modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 24.dp, vertical = 20.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    UserAvatar(user, size = 64.dp)
    Spacer(Modifier.width(20.dp))
    Column {
        Text(
            text = user.displayName,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "@${user.userId}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val UserColors = listOf(
    Color(0xFF26A69A),
    Color(0xFFFFB300),
    Color(0xFFFF7043),
    Color(0xFFAB47BC),
    Color(0xFF42A5F5),
    Color(0xFFEC407A),
    Color(0xFF9CCC65),
    Color(0xFF8D6E63),
)

@Composable
private fun StorageSection(
    cached: CachedStorageStatistics?,
    refreshFailed: Boolean,
) {
    val stats = cached?.stats
    val familyColor = MaterialTheme.colorScheme.primary
    val freeColor = MaterialTheme.colorScheme.outlineVariant
    val familyLabel = stringResource(R.string.photo_type_family)
    val freeLabel = stringResource(R.string.statistics_free)

    val segments = remember(stats, familyColor, freeColor, familyLabel, freeLabel) {
        if (stats == null) return@remember emptyList()
        val colorIndex = stats.users.map { it.userId }.sorted().withIndex()
            .associate { (index, userId) -> userId to index }
        buildList {
            add(StorageSegment(familyLabel, stats.family.size, familyColor))
            stats.users.forEach { user ->
                val color = UserColors[colorIndex.getValue(user.userId) % UserColors.size]
                add(StorageSegment(user.displayName, user.size, color))
            }
            stats.available?.let { add(StorageSegment(freeLabel, it, freeColor, outlined = true)) }
        }.filter { it.size > 0 }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column {
            Text(
                text = stringResource(R.string.statistics_server_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (stats != null) {
                StorageHeader(stats)
            }
            if (cached != null && refreshFailed) {
                val updated = remember(cached.fetchedAt) {
                    DateUtils.getRelativeTimeSpanString(cached.fetchedAt).toString()
                }
                Text(
                    text = stringResource(R.string.statistics_updated, updated),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        StorageBreakdown(segments)
    }
}

@Composable
private fun StorageHeader(stats: StorageStatisticsDto) {
    val context = LocalContext.current
    val photosSize = stats.family.size + stats.users.sumOf { it.size }
    val photosCount = stats.family.count + stats.users.sumOf { it.count }
    val available = stats.available

    when {
        photosCount == 0L -> Text(
            text = stringResource(R.string.statistics_empty),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )

        available != null -> Text(
            text = stringResource(
                R.string.statistics_photos_free,
                Formatter.formatShortFileSize(context, photosSize),
                Formatter.formatShortFileSize(context, available),
            ),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )

        else -> Row(verticalAlignment = Alignment.Bottom) {
            val numberFormat = remember { NumberFormat.getIntegerInstance() }
            Text(
                text = Formatter.formatShortFileSize(context, photosSize),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.alignByBaseline(),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = pluralStringResource(
                    R.plurals.statistics_items,
                    photosCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                    numberFormat.format(photosCount)
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.alignByBaseline(),
            )
        }
    }
}

@Immutable
private data class StorageSegment(
    val label: String,
    val size: Long,
    val color: Color,
    val outlined: Boolean = false,
)

/** A bar split by the size of each segment, with a legend underneath. */
@Composable
private fun StorageBreakdown(
    segments: List<StorageSegment>,
) = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    val context = LocalContext.current
    val totalSize = segments.sumOf { it.size }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(12.dp)
            .clip(CircleShape)
            .then(
                if (totalSize > 0) Modifier
                else Modifier.background(MaterialTheme.colorScheme.outlineVariant)
            ),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (totalSize > 0) {
            segments.forEach { segment ->
                // Keep tiny segments visible
                val fraction = (segment.size.toDouble() / totalSize).toFloat().coerceAtLeast(0.01f)
                Box(
                    Modifier
                        .weight(fraction)
                        .fillMaxHeight()
                        .background(segment.color)
                )
            }
        }
    }

    if (segments.isNotEmpty()) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            segments.forEach { segment ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .then(
                                if (segment.outlined) {
                                    Modifier.border(
                                        1.dp,
                                        MaterialTheme.colorScheme.outline,
                                        CircleShape
                                    )
                                } else {
                                    Modifier.background(segment.color)
                                }
                            )
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = segment.label,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = Formatter.formatShortFileSize(context, segment.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun AccountAction(
    @DrawableRes iconId: Int,
    text: String,
    iconTint: Color,
    onClick: () -> Unit,
) = Row(
    modifier = Modifier
        .fillMaxWidth()
        .clickable(onClick = onClick)
        .heightIn(min = 56.dp)
        .padding(horizontal = 24.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(painterResource(iconId), contentDescription = null, tint = iconTint)
    Spacer(Modifier.width(20.dp))
    Text(text, style = MaterialTheme.typography.bodyLarge)
}
