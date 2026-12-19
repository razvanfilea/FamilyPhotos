package net.theluckycoder.familyphotos.core.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import net.theluckycoder.familyphotos.core.data.model.network.UserDto

@Composable
fun UserAvatar(
    user: UserDto,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
) = UserAvatar(
    name = user.displayName.ifBlank { user.userId },
    modifier = modifier,
    size = size,
)

@Composable
fun UserAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
) = Box(
    modifier = modifier
        .size(size)
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.primaryContainer)
        .clearAndSetSemantics {},
    contentAlignment = Alignment.Center,
) {
    Text(
        text = name.take(1).uppercase(),
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        fontSize = with(LocalDensity.current) { (size * 0.45f).toSp() },
        fontWeight = FontWeight.Medium,
    )
}
