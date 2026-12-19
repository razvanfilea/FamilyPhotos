package net.theluckycoder.familyphotos.core.ui.photos

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import net.theluckycoder.familyphotos.core.ui.R

private val SELECTION_SCRIM_COLOR = Color.Black.copy(alpha = 0.4f)

private fun Modifier.selectableClickable(
    inSelectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onSelect: () -> Unit,
    onDeselect: () -> Unit,
) = if (inSelectionMode) {
    this.toggleable(
        value = selected,
        interactionSource = null,
        indication = null, // do not show a ripple
        role = Role.Checkbox,
        onValueChange = {
            if (it) {
                onSelect()
            } else {
                onDeselect()
            }
        }
    )
} else {
    this.clickable(onClick = onClick, role = Role.Checkbox)
}

@Composable
internal fun SelectablePhoto(
    modifier: Modifier = Modifier,
    inSelectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit = {},
    onSelect: () -> Unit,
    onDeselect: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) = Box(
    modifier = modifier.selectableClickable(
        inSelectionMode = inSelectionMode,
        selected = selected,
        onClick = onClick,
        onSelect = onSelect,
        onDeselect = onDeselect
    )
) {
    Box(
        modifier = Modifier.drawWithContent {
            drawContent()
            if (selected) drawRect(SELECTION_SCRIM_COLOR)
        }
    ) {
        content()
    }

    if (inSelectionMode) {
        val iconAlpha = remember { Animatable(0f) }
        LaunchedEffect(iconAlpha) { iconAlpha.animateTo(1f) }
        val iconScale by animateFloatAsState(
            targetValue = if (selected) 1f else 0.85f,
            label = "selectionIconScale"
        )

        Icon(
            painter = painterResource(
                if (selected) R.drawable.radio_button_checked
                else R.drawable.radio_button_unchecked
            ),
            tint =
                if (selected) MaterialTheme.colorScheme.primary
                else Color.White.copy(alpha = 0.85f),
            contentDescription = null,
            modifier = Modifier
                .padding(4.dp)
                .graphicsLayer {
                    alpha = iconAlpha.value
                    scaleX = iconScale
                    scaleY = iconScale
                }
                .then(
                    if (selected) Modifier.background(
                        MaterialTheme.colorScheme.surface,
                        CircleShape
                    ) else Modifier
                )
        )
    }
}
