package net.theluckycoder.familyphotos.core.ui.image

import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import net.theluckycoder.familyphotos.core.data.model.ThumbHashBytes


@Composable
fun thumbHashPainter(thumbHash: ThumbHashBytes?): ScaledBitmapPainter {
    val bitmapState = produceState(
        initialValue = ThumbHashCache.get(thumbHash),
        key1 = thumbHash
    ) {
        if (thumbHash != null && value == null) {
            value = ThumbHashCache.getOrCompute(thumbHash)
        } else if (thumbHash == null) {
            value = null
        }
    }

    return remember(bitmapState) {
        ScaledBitmapPainter(bitmapState)
    }
}
