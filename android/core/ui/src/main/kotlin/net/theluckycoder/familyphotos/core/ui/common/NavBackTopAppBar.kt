package net.theluckycoder.familyphotos.core.ui.common

import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import net.theluckycoder.familyphotos.core.ui.R

@Composable
fun NavBackTopAppBar(
    modifier: Modifier = Modifier,
    title: String? = null,
    subtitle: String? = null,
    navIconOnClick: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val navigationIcon = @Composable {
        IconButton(onClick = navIconOnClick) {
            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = null)
        }
    }
    val titleContent = @Composable { if (title != null) Text(text = title) }
    val colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
    if (subtitle != null) {
        TopAppBar(
            title = titleContent,
            subtitle = { Text(text = subtitle) },
            modifier = modifier,
            navigationIcon = navigationIcon,
            actions = actions,
            colors = colors,
        )
    } else {
        TopAppBar(
            title = titleContent,
            modifier = modifier,
            navigationIcon = navigationIcon,
            actions = actions,
            colors = colors,
        )
    }
}
