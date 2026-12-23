package net.theluckycoder.camera

import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.util.Locale

internal val TopBarHeight = 56.dp
internal val ControlBackground = Color.Black.copy(alpha = 0.45f)

@Composable
internal fun rememberAnimatedRotation(): Float {
    val deviceRotation = LocalDeviceRotation.current
    val animatedRotation = remember { Animatable(0f) }

    LaunchedEffect(deviceRotation) {
        val current = animatedRotation.value
        var delta = (deviceRotation - current).mod(360f)
        if (delta > 180) delta -= 360
        animatedRotation.animateTo(current + delta, tween(300))
    }

    return animatedRotation.value
}

@Composable
internal fun TopControls(
    settings: CameraSettings,
    flashModes: List<FlashMode>,
    lightMode: LightMode,
    lightModes: List<LightMode>,
    timerMode: TimerMode,
    onTimerModeChange: (TimerMode) -> Unit,
    enabled: Boolean,
    onHint: (String) -> Unit,
    modifier: Modifier = Modifier,
) = Row(
    modifier = modifier
        .fillMaxWidth()
        .height(TopBarHeight)
        .padding(horizontal = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val flash = settings.flash.takeIf { it in flashModes } ?: FlashMode.OFF
    SettingButton(
        icon = flash.icon,
        description = flash.label,
        isActive = flash != FlashMode.OFF,
        enabled = enabled && flashModes.size > 1,
        onClick = {
            settings.flash = flashModes[(flashModes.indexOf(flash) + 1) % flashModes.size]
            onHint(settings.flash.label)
        }
    )
    SettingButton(
        icon = R.drawable.camera_timer.takeIf { timerMode == TimerMode.OFF },
        text = if (timerMode == TimerMode.OFF) null else "${timerMode.seconds}s",
        description = timerMode.label,
        isActive = timerMode != TimerMode.OFF,
        enabled = enabled,
        onClick = {
            val next = timerMode.next()
            onTimerModeChange(next)
            onHint(next.label)
        }
    )
    SettingButton(
        icon = null,
        text = settings.ratio.label,
        description = "Aspect ratio ${settings.ratio.label}",
        isActive = false,
        enabled = enabled,
        onClick = { settings.ratio = settings.ratio.next() }
    )
    if (lightModes.size > 1) {
        val showsNight = lightMode == LightMode.NIGHT || LightMode.HDR !in lightModes
        SettingButton(
            icon = R.drawable.night_mode.takeIf { showsNight },
            text = if (showsNight) null else "HDR",
            description = lightMode.label,
            isActive = lightMode != LightMode.OFF,
            enabled = enabled,
            onClick = {
                val next = lightModes[(lightModes.indexOf(lightMode) + 1) % lightModes.size]
                settings.light = next
                onHint(next.label)
            }
        )
    }
    Spacer(Modifier.weight(1f))
    OptionsMenu(settings, enabled)
}

@Composable
internal fun SettingButton(
    @DrawableRes icon: Int?,
    description: String,
    isActive: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    text: String? = null,
) {
    val rotation = rememberAnimatedRotation()
    val tint = when {
        !enabled -> Color.White.copy(alpha = 0.35f)
        isActive -> MaterialTheme.colorScheme.onPrimary
        else -> Color.White
    }
    val background by animateColorAsState(
        targetValue = when {
            !isActive -> Color.Transparent
            enabled -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
        },
        label = "background"
    )
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(48.dp)
            .padding(3.dp)
            .background(background, CircleShape)
            .semantics { contentDescription = description }
    ) {
        Box(Modifier.rotate(rotation), contentAlignment = Alignment.Center) {
            if (icon != null) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = null,
                    tint = tint,
                    modifier = Modifier.size(24.dp)
                )
            }
            if (text != null) {
                Text(
                    text = text,
                    color = tint,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    modifier = Modifier.clearAndSetSemantics {}
                )
            }
        }
    }
}

@Composable
internal fun ZoomSelector(
    presets: List<Float>,
    currentZoom: Float,
    onZoomSelected: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rotation = rememberAnimatedRotation()
    val selected = presets.lastOrNull { it <= currentZoom + 0.05f } ?: presets.first()

    Row(
        modifier = modifier
            .background(ControlBackground, CircleShape)
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        presets.forEach { preset ->
            val isSelected = preset == selected
            val size by animateFloatAsState(if (isSelected) 40f else 32f, label = "size")
            val zoomText = formatZoom(if (isSelected) currentZoom else preset)
            Box(
                modifier = Modifier
                    .size(size.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (isSelected) 0.2f else 0f))
                    .selectable(isSelected, role = Role.RadioButton) { onZoomSelected(preset) }
                    .semantics { contentDescription = "Zoom $zoomText×" },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isSelected) "$zoomText×" else zoomText,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.White,
                    fontSize = 12.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier
                        .rotate(rotation)
                        .clearAndSetSemantics {}
                )
            }
        }
    }
}

private fun formatZoom(zoom: Float): String {
    val rounded = "%.1f".format(Locale.US, zoom)
    return rounded.removeSuffix(".0")
}

internal fun zoomPresets(
    minZoom: Float,
    maxZoom: Float,
    isFrontCamera: Boolean,
): List<Float> = buildList {
    if (minZoom < 0.95f) add(minZoom)
    add(1f)
    val zoomedIn = if (isFrontCamera) listOf(2f) else listOf(2f, 5f, 10f)
    zoomedIn.filterTo(this) { it <= maxZoom }
}

@Composable
internal fun BottomControls(
    isCapturing: Boolean,
    isSaving: Boolean,
    isCountingDown: Boolean,
    latestPhoto: Uri?,
    onSwitchCamera: () -> Boolean,
    onShutter: () -> Unit,
    onOpenPhoto: (Uri) -> Unit,
    modifier: Modifier = Modifier,
) = Row(
    modifier = modifier
        .fillMaxWidth()
        .padding(horizontal = 24.dp, vertical = 16.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
) {
    val rotation = rememberAnimatedRotation()
    var switchCount by remember { mutableIntStateOf(0) }
    val switchRotation by animateFloatAsState(switchCount * -180f, tween(500), label = "switch")

    PhotoThumbnail(
        uri = latestPhoto,
        isSaving = isSaving,
        rotation = rotation,
        onClick = onOpenPhoto
    )

    ShutterButton(
        isCapturing = isCapturing,
        isCountingDown = isCountingDown,
        onClick = onShutter
    )

    val canSwitch = !isCapturing && !isCountingDown
    IconButton(
        onClick = {
            if (onSwitchCamera()) switchCount++
        },
        enabled = canSwitch,
        modifier = Modifier
            .size(56.dp)
            .background(ControlBackground, CircleShape)
            .background(Color.White.copy(alpha = 0.15f), CircleShape)
    ) {
        Icon(
            painter = painterResource(R.drawable.change_camera),
            contentDescription = "Switch camera",
            tint = Color.White.copy(alpha = if (canSwitch) 1f else 0.35f),
            modifier = Modifier
                .size(28.dp)
                .rotate(rotation + switchRotation)
        )
    }
}

@Composable
private fun PhotoThumbnail(
    uri: Uri?,
    isSaving: Boolean,
    rotation: Float,
    onClick: (Uri) -> Unit,
) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .background(ControlBackground)
            .background(Color.White.copy(alpha = 0.15f))
            .border(1.5.dp, Color.White.copy(alpha = if (uri != null) 0.9f else 0f), CircleShape)
            .clickable(enabled = uri != null, role = Role.Button) { uri?.let(onClick) },
        contentAlignment = Alignment.Center
    ) {
        if (uri != null) {
            AsyncImage(
                model = uri,
                contentDescription = "Open last photo",
                imageLoader = LocalImageLoader.current,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(1.5.dp)
                    .clip(CircleShape)
                    .rotate(rotation)
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.gallery),
                contentDescription = "No photos yet",
                tint = Color.White.copy(alpha = 0.5f),
                modifier = Modifier
                    .size(24.dp)
                    .rotate(rotation)
            )
        }
        if (isSaving) {
            CircularProgressIndicator(
                modifier = Modifier.size(56.dp),
                color = Color.White,
                trackColor = Color.Transparent,
                strokeWidth = 3.dp
            )
        }
    }
}
