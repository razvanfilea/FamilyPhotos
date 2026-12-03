package net.theluckycoder.familyphotos.ui.screen.tabs

import android.content.Intent
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import net.theluckycoder.familyphotos.core.data.repository.ServerRepository.CachedStorageStatistics
import net.theluckycoder.familyphotos.ui.DuplicatesNav
import net.theluckycoder.familyphotos.ui.FolderNav
import net.theluckycoder.familyphotos.ui.LargeFilesNav
import net.theluckycoder.familyphotos.ui.LocalNavBackStack
import net.theluckycoder.familyphotos.ui.SettingsNav
import net.theluckycoder.familyphotos.ui.TrashNav
import net.theluckycoder.familyphotos.ui.viewmodel.UtilitiesViewModel
import java.text.NumberFormat

@Composable
fun UtilitiesTab(
    viewModel: UtilitiesViewModel = viewModel(),
) = Column(
    modifier = Modifier.windowInsetsPadding(TopAppBarDefaults.windowInsets)
) {
    val backStack = LocalNavBackStack.current
    val storageStatistics by viewModel.storageStatistics.collectAsState()
    val refreshFailed by viewModel.refreshFailed.collectAsState()

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (storageStatistics != null || !refreshFailed) {
            item(span = { GridItemSpan(maxCurrentLineSpan) }) {
                StorageCard(storageStatistics, refreshFailed)
            }
        }

        item {
            val ctx = LocalContext.current
            UtilityButton(
                iconId = R.drawable.ic_exif_camera,
                text = stringResource(R.string.camera_name),
                iconTint = Color(0xFF26A69A), // Teal
                onClick = {
                    val intent = Intent(ctx, CameraActivity::class.java)
                    ctx.startActivity(intent)
                },
            )
        }

        item {
            UtilityButton(
                iconId = R.drawable.ic_settings_outline,
                text = stringResource(R.string.title_settings),
                onClick = { backStack.add(SettingsNav) },
                iconTint = Color(0xFF78909C), // Blue Grey
            )
        }

        item {
            UtilityButton(
                iconId = R.drawable.ic_star_outline,
                text = stringResource(R.string.title_favorites),
                onClick = { backStack.add(FolderNav(FolderNav.Source.Favorites)) },
                iconTint = Color(0xFFFFB300), // Amber
            )
        }

        item {
            UtilityButton(
                iconId = R.drawable.ic_duplicates_outlined,
                text = stringResource(R.string.title_duplicates),
                onClick = { backStack.add(DuplicatesNav) },
                iconTint = Color(0xFFFF7043), // Deep Orange
            )
        }

        item {
            UtilityButton(
                iconId = R.drawable.ic_large_photos,
                text = stringResource(R.string.title_large_files),
                onClick = { backStack.add(LargeFilesNav) },
                iconTint = Color(0xFF42A5F5), // Blue
            )
        }

        item {
            UtilityButton(
                iconId = R.drawable.ic_action_delete,
                text = stringResource(R.string.title_trash),
                onClick = { backStack.add(TrashNav) },
                iconTint = Color(0xFFEF5350), // Red
            )
        }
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
private fun StorageCard(
    cached: CachedStorageStatistics?,
    refreshFailed: Boolean,
    modifier: Modifier = Modifier,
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

    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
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
                                    Modifier.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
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
private fun UtilityButton(
    @DrawableRes iconId: Int,
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color = LocalContentColor.current,
) {
    OutlinedButton(
        modifier = modifier.height(52.dp),
        onClick = onClick,
    ) {
        Icon(
            painterResource(iconId),
            contentDescription = null,
            tint = iconTint
        )

        Spacer(Modifier.width(12.dp))

        Text(text)

        Spacer(Modifier.weight(1f))
    }
}


