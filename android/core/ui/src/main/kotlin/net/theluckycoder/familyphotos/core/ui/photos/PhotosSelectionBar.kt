package net.theluckycoder.familyphotos.core.ui.photos

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateSet
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import net.theluckycoder.familyphotos.core.ui.R

@Composable
fun PhotosSelectionBar(
    selectedPhotoIds: SnapshotStateSet<Long>,
    modifier: Modifier = Modifier,
    actionsContent: @Composable RowScope.() -> Unit
) = CapturedAnimatedVisibility(
    // Exit animates the last frame, so the count doesn't roll down to 0 while the bar slides out
    modifier = modifier
        .navigationBarsPadding()
        .padding(bottom = FloatingToolbarDefaults.ScreenOffset),
    visible = selectedPhotoIds.isNotEmpty(),
    enter = slideInVertically { it } + fadeIn(),
    exit = slideOutVertically { it } + fadeOut(),
) {
    val colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()
    HorizontalFloatingToolbar(
        expanded = true,
        colors = colors,
    ) {
        TextButton(
            colors = ButtonDefaults.textButtonColors(contentColor = colors.toolbarContentColor),
            contentPadding = PaddingValues(horizontal = 12.dp),
            onClick = { selectedPhotoIds.clear() }
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = stringResource(R.string.action_cancel),
                modifier = Modifier.size(24.dp)
            )

            Spacer(Modifier.width(8.dp))

            VerticallyAnimatedInt(
                targetState = selectedPhotoIds.size,
                contentAlignment = Alignment.Center
            ) { count ->
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }

        actionsContent()
    }
}

@Composable
private fun VerticallyAnimatedInt(
    targetState: Int,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable AnimatedVisibilityScope.(targetState: Int) -> Unit
) = AnimatedContent(
    targetState = targetState,
    transitionSpec = {
        if (targetState > initialState) {
            slideInVertically { height -> height } + fadeIn() togetherWith
                    slideOutVertically { height -> -height } + fadeOut()
        } else {
            slideInVertically { height -> -height } + fadeIn() togetherWith
                    slideOutVertically { height -> height } + fadeOut()
        }.using(
            SizeTransform(clip = false)
        )
    },
    contentAlignment = contentAlignment,
    content = content,
    label = "int_animation"
)
