package net.theluckycoder.familyphotos.ui.common.photos

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import net.theluckycoder.familyphotos.ui.navigation.LocalSharedTransitionScope

@Composable
fun Modifier.photoSharedBounds(photoId: Long): Modifier {
    with(LocalSharedTransitionScope.current) {
        return this@photoSharedBounds
            .graphicsLayer {
                clip = false
            }
            .sharedBounds(
                sharedContentState = rememberSharedContentState(key = "photo-$photoId"),
                animatedVisibilityScope = LocalNavAnimatedContentScope.current,
            )
    }
}
