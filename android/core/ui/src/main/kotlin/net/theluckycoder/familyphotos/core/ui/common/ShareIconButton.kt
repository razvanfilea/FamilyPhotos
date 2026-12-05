package net.theluckycoder.familyphotos.core.ui.common

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.theluckycoder.familyphotos.core.ui.LocalSnackbarHostState
import net.theluckycoder.familyphotos.core.ui.R

@Composable
fun SharePhotoIconButton(
    subtitle: Boolean,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
    iconSize: Dp = 24.dp,
    getPhotosUris: suspend () -> List<Uri>,
) {
    val context = LocalContext.current
    val snackbarHostState = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()

    val sendTo = stringResource(R.string.send_to)
    val failedToDownloadImage = stringResource(R.string.failed_download_image)

    var isLoading by remember { mutableStateOf(false) }

    val onClick: () -> Unit = {
        isLoading = true

        scope.launch(Dispatchers.Default) {
            val uriList = getPhotosUris()

            withContext(Dispatchers.Main) {
                if (uriList.isEmpty()) {
                    snackbarHostState.showSnackbar(failedToDownloadImage)
                } else {
                    val shareIntent = Intent().apply {
                        action = Intent.ACTION_SEND_MULTIPLE
                        val arrayList = ArrayList<Uri>()
                        arrayList.addAll(uriList)
                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayList)
                        type = "*/*"
                        clipData = ClipData.newRawUri(null, uriList.first()).apply {
                            uriList.drop(1).forEach { addItem(ClipData.Item(it)) }
                        }
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    ensureActive()

                    context.startActivity(Intent.createChooser(shareIntent, sendTo))
                }

                isLoading = false
            }
        }
    }

    val icon = painterResource(
        if (isLoading)
            R.drawable.ic_downloading
        else
            R.drawable.ic_action_share
    )

    val resolvedTint = if (tint != Color.Unspecified) {
        tint
    } else if (subtitle) {
        LocalContentColor.current
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }

    val iconModifier = Modifier.size(iconSize)

    if (subtitle) {
        IconButtonText(
            onClick = onClick,
            text = stringResource(id = R.string.action_share),
            enabled = !isLoading,
            modifier = modifier
        ) {
            Icon(
                painter = icon,
                contentDescription = null,
                modifier = iconModifier,
                tint = resolvedTint
            )
        }
    } else {
        IconButton(onClick = onClick, enabled = !isLoading, modifier = modifier) {
            Icon(
                painter = icon,
                contentDescription = stringResource(id = R.string.action_share),
                modifier = iconModifier,
                tint = resolvedTint
            )
        }
    }
}
