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
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateSet
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.theluckycoder.familyphotos.core.ui.R
import net.theluckycoder.familyphotos.core.ui.message.snackbarAnchor

private val SelectionActionsHeight = 64.dp

/** The bottom space to leave in the photo grid, above the navigation bar, for [PhotosSelectionBar] */
fun selectionBarPadding(selectedPhotoIds: SnapshotStateSet<Long>): Dp =
    if (selectedPhotoIds.isNotEmpty()) {
        SelectionActionsHeight + FloatingToolbarDefaults.ScreenOffset * 2
    } else {
        0.dp
    }

@Composable
fun BoxScope.PhotosSelectionBar(
    selectedPhotoIds: SnapshotStateSet<Long>,
    actionsContent: @Composable RowScope.() -> Unit
) {
    SelectionTopBar(
        selectedPhotoIds = selectedPhotoIds,
        modifier = Modifier.align(Alignment.TopCenter),
    )

    CapturedAnimatedVisibility(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
            .padding(bottom = FloatingToolbarDefaults.ScreenOffset)
            .snackbarAnchor(),
        visible = selectedPhotoIds.isNotEmpty(),
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        val colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors()
        Surface(
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth(),
            shape = CircleShape,
            color = colors.toolbarContainerColor,
            contentColor = colors.toolbarContentColor,
            shadowElevation = 3.dp,
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = SelectionActionsHeight)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actionsContent,
            )
        }
    }
}

@Composable
private fun SelectionTopBar(
    selectedPhotoIds: SnapshotStateSet<Long>,
    modifier: Modifier = Modifier,
) = CapturedAnimatedVisibility(
    // Exit animates the last frame, so the count doesn't roll down to 0 while the bar slides out
    modifier = modifier,
    visible = selectedPhotoIds.isNotEmpty(),
    enter = slideInVertically { -it } + fadeIn(),
    exit = slideOutVertically { -it } + fadeOut(),
) {
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = { selectedPhotoIds.clear() }) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.action_cancel),
                )
            }
        },
        title = {
            VerticallyAnimatedInt(
                targetState = selectedPhotoIds.size,
                contentAlignment = Alignment.CenterStart
            ) { count ->
                Text(
                    text = pluralStringResource(R.plurals.items_selected, count, count),
                    maxLines = 1,
                )
            }
        },
    )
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
