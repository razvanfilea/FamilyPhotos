package net.theluckycoder.camera

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
internal fun ShutterButton(
    isCapturing: Boolean,
    isCountingDown: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed || isCapturing) 0.86f else 1f, label = "scale")
    val innerSize by animateDpAsState(if (isCountingDown) 30.dp else 64.dp, label = "size")
    val innerCorner by animateDpAsState(if (isCountingDown) 6.dp else 32.dp, label = "corner")

    Box(
        modifier = modifier
            .size(80.dp)
            .border(4.dp, Color.White.copy(alpha = if (isCapturing) 0.3f else 1f), CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = !isCapturing,
                role = Role.Button,
                onClick = onClick
            )
            .semantics {
                contentDescription = if (isCountingDown) "Cancel timer" else "Take photo"
            },
        contentAlignment = Alignment.Center
    ) {
        if (isCapturing) {
            CircularProgressIndicator(
                modifier = Modifier.size(80.dp),
                color = Color.White,
                trackColor = Color.Transparent,
                strokeWidth = 4.dp
            )
        }
        Box(
            Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .size(innerSize)
                .background(Color.White, RoundedCornerShape(innerCorner))
        )
    }
}

@Preview
@Composable
private fun PreviewShutterButton() {
    ShutterButton(isCapturing = false, isCountingDown = false, onClick = {})
}
