package net.theluckycoder.familyphotos.ui.common.photos

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.bitmapConfig
import coil3.request.crossfade
import coil3.size.Size
import net.theluckycoder.familyphotos.core.data.model.Photo
import net.theluckycoder.familyphotos.core.data.model.getPreviewUri
import net.theluckycoder.familyphotos.core.data.model.getUri
import net.theluckycoder.familyphotos.core.data.model.thumbHash
import net.theluckycoder.familyphotos.ui.image.thumbHashPainter
import net.theluckycoder.familyphotos.ui.navigation.LocalImageLoader

/**
 * :param it's recommended for this modifier to contain a size definition of some sort, otherwise the thumbhash might not render properly
 */
@Composable
fun CoilPhoto(
    photo: Photo,
    modifier: Modifier = Modifier,
    preview: Boolean = false,
    contentScale: ContentScale = ContentScale.Fit,
    requestedPhotoSize: Size? = null,
) {
    val thumbHashPainter = thumbHashPainter(photo.thumbHash)

    val context = LocalContext.current
    val model = remember(preview, photo.id, requestedPhotoSize) {
        ImageRequest.Builder(context)
            .data(if (!preview) photo.getUri() else photo.getPreviewUri())
            .crossfade(false)
            .apply { requestedPhotoSize?.let { size(it) } }
            .apply {
                if (preview) {
                    bitmapConfig(android.graphics.Bitmap.Config.RGB_565)
                }
            }
            .build()
    }

    AsyncImage(
        model = model,
        imageLoader = LocalImageLoader.current.get(),
        contentDescription = null,
        contentScale = contentScale,
        modifier = modifier,
        placeholder = thumbHashPainter,
        fallback = thumbHashPainter,
        error = thumbHashPainter,
        filterQuality = if (preview) FilterQuality.None else FilterQuality.Low,
    )
}
