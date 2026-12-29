package net.theluckycoder.familyphotos.ui.feature.viewer

import android.content.Intent
import android.text.format.Formatter
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.text.selection.rememberSelectionState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.filterNotNull
import net.theluckycoder.familyphotos.R
import net.theluckycoder.familyphotos.core.data.model.GpsLocation
import net.theluckycoder.familyphotos.core.data.model.NetworkPhoto
import net.theluckycoder.familyphotos.core.data.model.PhotoMetadata
import net.theluckycoder.familyphotos.core.data.model.canChangeDate
import net.theluckycoder.familyphotos.core.data.model.isPublic
import net.theluckycoder.familyphotos.core.data.model.isVideo
import net.theluckycoder.familyphotos.core.ui.message.SheetSnackbar
import net.theluckycoder.familyphotos.utils.photoDateText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NetworkPhotoInfoDialog(
    photo: NetworkPhoto,
    onDismissRequest: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Box {
            NetworkPhotoInfoDialogContent(photo)
            SheetSnackbar()
        }
    }
}

@Composable
private fun DetailItem(title: String, summary: String?, @DrawableRes icon: Int) =
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        supportingContent = if (summary != null) {
            {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else null,
        leadingContent = {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge
        )
    }

@Composable
private fun NetworkPhotoInfoDialogContent(
    initialPhoto: NetworkPhoto
) = SelectionContainer(state = rememberSelectionState()) {
    val viewModel: PhotoViewerViewModel = viewModel()
    val photo by remember(initialPhoto.id) {
        viewModel.getNetworkPhotoFlow(initialPhoto.id).filterNotNull()
    }.collectAsState(initialPhoto)
    val currentUser by viewModel.currentUser.collectAsState()
    var metadata by remember { mutableStateOf(PhotoMetadata()) }
    var folderName by remember { mutableStateOf<String?>(null) }
    var showChangeDateDialog by remember { mutableStateOf(false) }

    LaunchedEffect(photo.id) {
        metadata = viewModel.getPhotoMetadata(photo) ?: PhotoMetadata()
        folderName = photo.folderId?.let { viewModel.getFolderName(it) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = 16.dp, end = 16.dp, bottom = 24.dp)
    ) {
        Text(
            text = photo.name,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.height(4.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = photo.photoDateText(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )

            if (photo.canChangeDate(currentUser?.userId)) {
                TextButton(onClick = { showChangeDateDialog = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_calendar),
                        contentDescription = null,
                        modifier = Modifier.size(ButtonDefaults.IconSize)
                    )
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(R.string.action_change_date))
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Spacer(Modifier.height(8.dp))

        metadata.gps?.let { LocationInfoCard(it) }

        Text(
            text = stringResource(R.string.photo_detail_title_details),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(vertical = 8.dp)
        )

        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
            ),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                // 1. Format / Extension & Resolution
                val (typeText, typeIcon) = getMediaTypeDetails(photo)
                val resolutionText = getResolutionText(metadata)

                DetailItem(
                    title = typeText,
                    summary = resolutionText,
                    icon = typeIcon
                )

                // 2. Camera EXIF Settings (if available)
                val cameraDetails = getCameraDetails(metadata)
                if (cameraDetails != null) {
                    DetailItem(
                        title = cameraDetails.first,
                        summary = cameraDetails.second.ifEmpty { null },
                        icon = R.drawable.ic_exif_camera
                    )
                }

                // 3. Folder & File Size
                val context = LocalContext.current
                val sizeText =
                    if (photo.fileSize != 0L) Formatter.formatShortFileSize(
                        context,
                        photo.fileSize
                    ) else null
                DetailItem(
                    title = folderName ?: stringResource(R.string.photo_detail_no_folder),
                    summary = sizeText,
                    icon = R.drawable.ic_folder_outlined
                )

                // 4. Visibility Status (Public/Private)
                val visibilityTitle = stringResource(R.string.photo_detail_visibility)
                val (visibilitySummary, visibilityIcon) = if (photo.isPublic) {
                    Pair(
                        stringResource(R.string.photo_detail_visibility_public),
                        R.drawable.ic_visibility
                    )
                } else {
                    Pair(
                        stringResource(R.string.photo_detail_visibility_private),
                        R.drawable.ic_lock_outline
                    )
                }

                DetailItem(
                    title = visibilityTitle,
                    summary = visibilitySummary,
                    icon = visibilityIcon
                )
            }
        }
    }

    if (showChangeDateDialog) {
        ChangeDateDialog(
            initialEpochSeconds = photo.timeCreated,
            onDismissRequest = { showChangeDateDialog = false },
            onConfirm = { epochSeconds ->
                showChangeDateDialog = false
                viewModel.updatePhotoDate(photo.id, epochSeconds)
            }
        )
    }
}

@Composable
private fun LocationInfoCard(location: GpsLocation) {
    val (latitude, longitude) = location
    val ctx = LocalContext.current

    Text(
        text = stringResource(R.string.photo_detail_title_location),
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        modifier = Modifier.padding(bottom = 8.dp)
    )

    Card(
        onClick = {
            val gmmIntentUri = "geo:$latitude,$longitude".toUri()
            val mapIntent = Intent(Intent.ACTION_VIEW, gmmIntentUri)
            ctx.startActivity(mapIntent)
        },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp)
    ) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            supportingContent = {
                Text(
                    text = stringResource(R.string.photo_detail_open_maps),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                )
            },
            leadingContent = {
                Icon(
                    painter = painterResource(R.drawable.ic_visibility),
                    contentDescription = null
                )
            }
        ) {
            Text(
                text = "%.4f, %.4f".format(latitude, longitude),
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

private fun getMediaTypeDetails(photo: NetworkPhoto): Pair<String, Int> {
    val extension = photo.name.substringAfterLast('.', "").uppercase()
    val typeText = if (photo.isVideo) {
        if (extension.isNotEmpty()) "Video ($extension)" else "Video"
    } else {
        if (extension.isNotEmpty()) "Image ($extension)" else "Image"
    }
    val typeIcon = if (photo.isVideo) R.drawable.ic_play_circle_filled else R.drawable.ic_exif_image
    return Pair(typeText, typeIcon)
}

private fun getResolutionText(metadata: PhotoMetadata): String? {
    val width = metadata.width ?: return null
    val height = metadata.height ?: return null
    val megapixels = metadata.megapixels ?: return "$width x $height"
    return "$width x $height (%.1f MP)".format(megapixels)
}

private fun getCameraDetails(metadata: PhotoMetadata): Pair<String, String>? {
    val headline = metadata.cameraModel?.let { camera ->
        metadata.lensModel?.let { "$camera ($it)" } ?: camera
    } ?: metadata.lensModel

    val settings = listOfNotNull(
        metadata.fNumber?.let { "f/$it" },
        metadata.exposure,
        metadata.focalLengthMm?.let { "${it.toInt()}mm" },
        metadata.iso?.let { "ISO $it" },
    ).joinToString(" ・ ")

    if (headline == null && settings.isEmpty()) return null

    return Pair(headline ?: "Camera", settings)
}
