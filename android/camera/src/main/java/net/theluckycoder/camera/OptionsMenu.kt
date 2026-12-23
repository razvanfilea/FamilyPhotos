package net.theluckycoder.camera

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp

@Composable
internal fun OptionsMenu(
    settings: CameraSettings,
    enabled: Boolean,
) = Box {
    var isExpanded by remember { mutableStateOf(false) }

    SettingButton(
        icon = R.drawable.camera_options,
        description = "Camera options",
        isActive = isExpanded,
        enabled = enabled,
        onClick = { isExpanded = true }
    )
    DropdownMenu(
        expanded = isExpanded,
        onDismissRequest = { isExpanded = false },
        offset = DpOffset(0.dp, 8.dp),
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f),
        shadowElevation = 0.dp
    ) {
        Column(
            Modifier
                .width(296.dp)
                .padding(horizontal = 16.dp)
        ) {
            ChoiceRow(
                title = "Grid",
                choices = GridMode.entries,
                selected = settings.grid,
                label = { it.label },
                onSelect = { settings.grid = it }
            )
            SwitchRow("Level line", settings.level) { settings.level = it }
            SwitchRow("Date stamp", settings.dateStamp) { settings.dateStamp = it }
            SwitchRow("Mirror selfies", settings.mirrorSelfies) { settings.mirrorSelfies = it }
        }
    }
}

@Composable
private fun <T> ChoiceRow(
    title: String,
    choices: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
) = Row(
    modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
) {
    Text(title, color = Color.White, style = MaterialTheme.typography.bodyLarge)
    Row(
        Modifier
            .selectableGroup()
            .background(Color.White.copy(alpha = 0.1f), CircleShape)
    ) {
        choices.forEach { choice ->
            val isSelected = choice == selected
            Text(
                text = label(choice),
                style = MaterialTheme.typography.labelLarge,
                color = if (isSelected) MaterialTheme.colorScheme.onPrimary else Color.White,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
                    )
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(choice) }
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )
        }
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) = Row(
    modifier = Modifier
        .fillMaxWidth()
        .heightIn(min = 52.dp)
        .toggleable(checked, role = Role.Switch, onValueChange = onCheckedChange),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
) {
    Text(title, color = Color.White, style = MaterialTheme.typography.bodyLarge)
    Switch(checked = checked, onCheckedChange = null)
}
