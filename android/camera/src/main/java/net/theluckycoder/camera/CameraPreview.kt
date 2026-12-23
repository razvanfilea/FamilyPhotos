package net.theluckycoder.camera

import androidx.activity.compose.LocalActivity
import androidx.camera.core.FocusMeteringAction
import androidx.camera.view.CameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import java.util.concurrent.TimeUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val FocusColor = Color(0xFFFFD54F)
private const val EXPOSURE_DRAG_FRACTION = 0.6f

@Composable
internal fun CameraPreview(
    cameraController: CameraController,
    isStreaming: Boolean,
    onStreamingChange: (Boolean) -> Unit,
    gridMode: GridMode,
    exposure: Float,
    onExposureChange: (Float) -> Unit,
    onZoomBy: (Float) -> Unit,
    shutterAlpha: () -> Float,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentExposure by rememberUpdatedState(exposure)
    val currentOnExposureChange by rememberUpdatedState(onExposureChange)
    val currentOnZoomBy by rememberUpdatedState(onZoomBy)
    val currentOnStreamingChange by rememberUpdatedState(onStreamingChange)

    var focusPoint by remember { mutableStateOf<Offset?>(null) }
    var isFocusVisible by remember { mutableStateOf(false) }
    val coverAlpha by animateFloatAsState(
        targetValue = if (isStreaming) 0f else 1f,
        animationSpec = if (isStreaming) tween(300) else snap(),
        label = "cover"
    )

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            setScreenFlashWindow(activity?.window)
        }
    }

    DisposableEffect(previewView, cameraController, lifecycleOwner) {
        cameraController.isPinchToZoomEnabled = false
        cameraController.isTapToFocusEnabled = false
        previewView.controller = cameraController
        val observer = Observer<PreviewView.StreamState> {
            currentOnStreamingChange(it == PreviewView.StreamState.STREAMING)
        }
        previewView.previewStreamState.observe(lifecycleOwner, observer)
        onDispose {
            previewView.previewStreamState.removeObserver(observer)
            previewView.controller = null
        }
    }

    LaunchedEffect(isStreaming) {
        if (!isStreaming) isFocusVisible = false
    }

    LaunchedEffect(focusPoint, exposure, isFocusVisible) {
        if (isFocusVisible) {
            delay(2500)
            isFocusVisible = false
        }
    }

    Box(modifier) {
        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

        GridOverlay(gridMode)

        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color.Black, alpha = maxOf(coverAlpha, shutterAlpha()))
            drawFrameMask()
        }

        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(previewView, cameraController) {
                    detectTapGestures { offset ->
                        focusPoint = offset
                        isFocusVisible = true
                        currentOnExposureChange(0f)
                        val point = previewView.meteringPointFactory.createPoint(offset.x, offset.y)
                        cameraController.cameraControl?.startFocusAndMetering(
                            FocusMeteringAction.Builder(point)
                                .setAutoCancelDuration(5, TimeUnit.SECONDS)
                                .build()
                        )
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        if (zoom != 1f) {
                            currentOnZoomBy(zoom)
                        } else if (isFocusVisible) {
                            val change = -2f * pan.y / (size.height * EXPOSURE_DRAG_FRACTION)
                            currentOnExposureChange((currentExposure + change).coerceIn(-1f, 1f))
                        }
                    }
                }
        )

        AnimatedVisibility(
            visible = isFocusVisible,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(300))
        ) {
            focusPoint?.let { FocusIndicator(position = it, exposure = exposure) }
        }
    }
}

@Composable
private fun GridOverlay(gridMode: GridMode) {
    val fraction = when (gridMode) {
        GridMode.OFF -> return
        GridMode.RULE_OF_THIRDS -> 1f / 3f
        GridMode.GOLDEN_RATIO -> 1f - 1f / 1.618f
    }

    Canvas(Modifier.fillMaxSize()) {
        val color = Color.White.copy(alpha = 0.4f)
        val strokeWidth = 1.dp.toPx()
        listOf(fraction, 1f - fraction).forEach {
            val x = size.width * it
            val y = size.height * it
            drawLine(color, Offset(x, 0f), Offset(x, size.height), strokeWidth)
            drawLine(color, Offset(0f, y), Offset(size.width, y), strokeWidth)
        }
    }
}

@Composable
private fun FocusIndicator(position: Offset, exposure: Float) {
    var ringScale by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(position) {
        Animatable(1.4f).animateTo(1f, tween(300)) { ringScale = value }
    }

    Canvas(Modifier.fillMaxSize()) {
        val radius = 34.dp.toPx()
        drawCircle(
            color = FocusColor,
            radius = radius * ringScale,
            center = position,
            style = Stroke(1.5.dp.toPx())
        )

        val halfTrack = 56.dp.toPx()
        val sunRadius = 5.dp.toPx()
        val gap = sunRadius * 2.6f
        val sideOffset = radius + 24.dp.toPx()
        val x = if (position.x + sideOffset + gap < size.width) {
            position.x + sideOffset
        } else {
            position.x - sideOffset
        }
        val margin = halfTrack + gap
        val centerY = position.y.coerceIn(margin, maxOf(margin, size.height - margin))
        val sun = Offset(x, centerY - exposure * halfTrack)
        val trackWidth = 1.5.dp.toPx()

        if (sun.y - gap > centerY - halfTrack) {
            drawLine(FocusColor, Offset(x, centerY - halfTrack), Offset(x, sun.y - gap), trackWidth)
        }
        if (sun.y + gap < centerY + halfTrack) {
            drawLine(FocusColor, Offset(x, sun.y + gap), Offset(x, centerY + halfTrack), trackWidth)
        }
        drawSun(sun, sunRadius)
    }
}

private fun DrawScope.drawSun(center: Offset, radius: Float) {
    drawCircle(FocusColor, radius, center)
    repeat(8) {
        val angle = it * PI.toFloat() / 4f
        val direction = Offset(cos(angle), sin(angle))
        drawLine(
            color = FocusColor,
            start = center + direction * (radius * 1.5f),
            end = center + direction * (radius * 2.1f),
            strokeWidth = 1.5.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}

private fun DrawScope.drawFrameMask() {
    val mask = Path().apply {
        fillType = PathFillType.EvenOdd
        addRect(Rect(0f, -size.height, size.width, size.height * 2f))
        addRoundRect(
            RoundRect(0f, 0f, size.width, size.height, CornerRadius(20.dp.toPx()))
        )
    }
    drawPath(mask, Color.Black)
}
