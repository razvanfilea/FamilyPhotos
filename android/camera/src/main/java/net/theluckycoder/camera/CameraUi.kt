package net.theluckycoder.camera

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private const val MAX_PENDING_SAVES = 4

@Composable
internal fun CameraUi(shutterRequests: Flow<Unit>) {
    val context = LocalContext.current
    val settings by produceState<CameraSettings?>(null) { value = CameraSettings.load(context) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        settings?.let { CameraScreen(it, shutterRequests) }
    }
}

@Composable
private fun CameraScreen(settings: CameraSettings, shutterRequests: Flow<Unit>) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val timerSounds = remember { TimerSounds(context) }
    DisposableEffect(timerSounds) {
        onDispose { timerSounds.release() }
    }

    var isFrontCamera by rememberSaveable { mutableStateOf(false) }
    val cameraController = remember {
        LifecycleCameraController(context).apply {
            cameraSelector = selectorFor(isFrontCamera)
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            previewResolutionSelector = settings.ratio.previewSelector
            imageCaptureResolutionSelector = settings.ratio.captureSelector
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
            bindToLifecycle(lifecycleOwner)
        }
    }

    var appliedRatio by remember { mutableStateOf(settings.ratio) }
    var lightExtensions by remember { mutableStateOf<LightExtensions?>(null) }
    LaunchedEffect(Unit) { lightExtensions = LightExtensions.load(context) }
    val lightModes = remember(lightExtensions, isFrontCamera) {
        lightExtensions?.supportedModes(selectorFor(isFrontCamera)).orEmpty()
    }
    val lightMode = settings.light.takeIf { it in lightModes } ?: LightMode.OFF
    var appliedCamera by remember { mutableStateOf(isFrontCamera to LightMode.OFF) }

    var isStreaming by remember { mutableStateOf(false) }
    val cameraInfo = remember(isStreaming, isFrontCamera) {
        cameraController.cameraInfo.takeIf { isStreaming }
    }
    val usesScreenFlash = isFrontCamera && cameraInfo != null
    val flashModes = when {
        usesScreenFlash -> listOf(FlashMode.OFF, FlashMode.ON)
        cameraInfo?.hasFlashUnit() == true -> FlashMode.entries
        else -> listOf(FlashMode.OFF)
    }
    var exposure by remember { mutableFloatStateOf(0f) }

    val zoomState by cameraController.zoomState.observeAsState()
    val zoomRatio = zoomState?.zoomRatio ?: 1f
    val minZoom = zoomState?.minZoomRatio ?: 1f
    val maxZoom = zoomState?.maxZoomRatio ?: 1f
    var zoomJob by remember { mutableStateOf<Job?>(null) }

    var timerMode by rememberSaveable { mutableStateOf(TimerMode.OFF) }
    var countdown by remember { mutableIntStateOf(0) }
    var countdownJob by remember { mutableStateOf<Job?>(null) }
    val isCountingDown = countdown > 0

    var isCapturing by remember { mutableStateOf(false) }
    var pendingSaves by remember { mutableIntStateOf(0) }
    var latestPhoto by rememberSaveable { mutableStateOf<Uri?>(null) }
    val shutterCover = remember { Animatable(0f) }

    var hint by remember { mutableStateOf("") }
    var hintId by remember { mutableIntStateOf(0) }
    var isHintVisible by remember { mutableStateOf(false) }

    fun exposureIndex(fraction: Float): Int {
        val range = cameraController.cameraInfo?.exposureState?.exposureCompensationRange ?: return 0
        return (fraction * if (fraction < 0) -range.lower else range.upper).roundToInt()
    }

    fun changeExposure(fraction: Float) {
        if (cameraController.cameraInfo?.exposureState?.isExposureCompensationSupported != true) return
        val previousIndex = exposureIndex(exposure)
        val index = exposureIndex(fraction)
        exposure = fraction
        if (index != previousIndex) {
            cameraController.cameraControl?.setExposureCompensationIndex(index)
        }
    }

    fun takePhoto(isTimerShot: Boolean) {
        if (isCapturing || !isStreaming || pendingSaves >= MAX_PENDING_SAVES) return
        isCapturing = true
        val mirror = isFrontCamera && settings.mirrorSelfies
        if (!isTimerShot) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            val photo = try {
                cameraController.capturePhoto(
                    onShutter = {
                        scope.launch {
                            if (isTimerShot) timerSounds.shutter()
                            shutterCover.snapTo(1f)
                            shutterCover.animateTo(0f, tween(250))
                        }
                    }
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e("CameraUi", "Capture failed", e)
                Toast.makeText(context, "Couldn't take the photo", Toast.LENGTH_SHORT).show()
                return@launch
            } finally {
                isCapturing = false
            }

            val save = savePhotoAsync(context, photo, settings.dateStamp, mirror)
            pendingSaves++
            save.await()
                .onSuccess { latestPhoto = it }
                .onFailure {
                    Toast.makeText(context, "Couldn't save the photo", Toast.LENGTH_SHORT).show()
                }
            pendingSaves--
        }
    }

    fun onShutter() {
        when {
            countdown > 0 -> {
                countdownJob?.cancel()
                countdown = 0
            }

            timerMode == TimerMode.OFF -> takePhoto(isTimerShot = false)

            isStreaming && !isCapturing -> countdownJob = scope.launch {
                for (second in timerMode.seconds downTo 1) {
                    countdown = second
                    val beeps = if (second <= 2) 2 else 1
                    repeat(beeps) {
                        timerSounds.beep()
                        delay(1000L / beeps)
                    }
                }
                countdown = 0
                takePhoto(isTimerShot = true)
            }
        }
    }

    val currentOnShutter by rememberUpdatedState { onShutter() }
    LaunchedEffect(shutterRequests) {
        shutterRequests.collect { currentOnShutter() }
    }

    LifecycleResumeEffect(Unit) {
        val job = scope.launch { latestPhoto = findLatestPhoto(context) }
        onPauseOrDispose {
            job.cancel()
            countdownJob?.cancel()
            countdown = 0
        }
    }

    LifecycleStartEffect(Unit) {
        onStopOrDispose { exposure = 0f }
    }

    LaunchedEffect(isFrontCamera, lightMode) {
        if (appliedCamera == isFrontCamera to lightMode) return@LaunchedEffect
        val wasFrontCamera = appliedCamera.first
        appliedCamera = isFrontCamera to lightMode
        exposure = 0f
        val selector = selectorFor(isFrontCamera)
        try {
            cameraController.cameraSelector =
                lightExtensions?.selectorFor(selector, lightMode) ?: selector
        } catch (e: RuntimeException) {
            Log.e("CameraUi", "Failed to enable $lightMode", e)
            val message = when (lightMode) {
                LightMode.OFF -> "Couldn't start the camera"
                LightMode.HDR -> "HDR isn't available"
                LightMode.NIGHT -> "Night mode isn't available"
            }
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            if (lightMode == LightMode.OFF) {
                isFrontCamera = wasFrontCamera
            } else {
                settings.light = LightMode.OFF
            }
            try {
                cameraController.bindToLifecycle(lifecycleOwner)
            } catch (e: RuntimeException) {
                Log.e("CameraUi", "Failed to restore the previous camera", e)
            }
        }
        cameraController.setZoomRatio(1f)
    }

    LaunchedEffect(settings.flash, flashModes, usesScreenFlash) {
        val flash = settings.flash.takeIf { it in flashModes } ?: FlashMode.OFF
        cameraController.imageCaptureFlashMode =
            if (usesScreenFlash && flash == FlashMode.ON) {
                ImageCapture.FLASH_MODE_SCREEN
            } else {
                flash.captureMode
            }
    }

    LaunchedEffect(settings.ratio) {
        if (appliedRatio != settings.ratio) {
            appliedRatio = settings.ratio
            exposure = 0f
            cameraController.previewResolutionSelector = settings.ratio.previewSelector
            cameraController.imageCaptureResolutionSelector = settings.ratio.captureSelector
        }
    }

    LaunchedEffect(hintId) {
        if (hintId > 0) {
            isHintVisible = true
            delay(1200)
            isHintVisible = false
        }
    }

    Box(Modifier.fillMaxSize()) {
        val isTall = settings.ratio == PhotoRatio.RATIO_16_9
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = if (isTall) 0.dp else TopBarHeight),
            contentAlignment = Alignment.TopCenter
        ) {
            Box(
                modifier = Modifier.aspectRatio(
                    minOf(settings.ratio.widthToHeight, PhotoRatio.RATIO_4_3.widthToHeight)
                ),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.aspectRatio(settings.ratio.widthToHeight)) {
                    CameraPreview(
                        cameraController = cameraController,
                        isStreaming = isStreaming,
                        onStreamingChange = { isStreaming = it },
                        gridMode = settings.grid,
                        exposure = exposure,
                        onExposureChange = { changeExposure(it) },
                        onZoomBy = { factor ->
                            zoomJob?.cancel()
                            val zoom = cameraController.zoomState.value
                            if (zoom != null) {
                                cameraController.setZoomRatio(
                                    (zoom.zoomRatio * factor)
                                        .coerceIn(zoom.minZoomRatio, zoom.maxZoomRatio)
                                )
                            }
                        },
                        shutterAlpha = { shutterCover.value },
                        modifier = Modifier.fillMaxSize(),
                    )

                    if (settings.level) LevelLine()

                    CountdownOverlay(countdown)

                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = if (isTall) TopBarHeight + 8.dp else 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val exposureIndex = exposureIndex(exposure)
                        if (exposureIndex != 0 && cameraInfo != null) {
                            val step = cameraInfo.exposureState.exposureCompensationStep.toFloat()
                            Text(
                                text = "%+.1f EV  ✕".format(Locale.US, exposureIndex * step),
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(ControlBackground)
                                    .clickable(onClickLabel = "Reset exposure") { changeExposure(0f) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                        AnimatedVisibility(isHintVisible, enter = fadeIn(), exit = fadeOut()) {
                            Text(
                                text = hint,
                                color = Color.White,
                                fontSize = 14.sp,
                                modifier = Modifier
                                    .padding(top = 8.dp)
                                    .background(ControlBackground, CircleShape)
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        if (isTall) TopScrim(Modifier.align(Alignment.TopCenter))

        TopControls(
            settings = settings,
            flashModes = flashModes,
            lightMode = lightMode,
            lightModes = lightModes,
            timerMode = timerMode,
            onTimerModeChange = { timerMode = it },
            enabled = !isCapturing && !isCountingDown,
            onHint = {
                hint = it
                hintId++
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val presets = remember(minZoom, maxZoom, isFrontCamera) {
                zoomPresets(minZoom, maxZoom, isFrontCamera)
            }
            if (presets.size > 1) {
                ZoomSelector(
                    presets = presets,
                    currentZoom = zoomRatio,
                    onZoomSelected = { target ->
                        zoomJob?.cancel()
                        zoomJob = scope.launch {
                            animate(zoomRatio, target, animationSpec = tween(250)) { value, _ ->
                                cameraController.setZoomRatio(value)
                            }
                        }
                    }
                )
            }
            BottomControls(
                isCapturing = isCapturing,
                isSaving = pendingSaves > 0,
                isCountingDown = isCountingDown,
                latestPhoto = latestPhoto,
                onSwitchCamera = {
                    val selector = selectorFor(!isFrontCamera)
                    val isPreviousSwitchApplied = appliedCamera.first == isFrontCamera
                    val hasCamera = try {
                        cameraController.hasCamera(selector)
                    } catch (_: IllegalStateException) {
                        false
                    }
                    val canSwitch = isPreviousSwitchApplied && hasCamera
                    if (canSwitch) {
                        zoomJob?.cancel()
                        isStreaming = false
                        cameraController.imageCaptureFlashMode = ImageCapture.FLASH_MODE_OFF
                        isFrontCamera = !isFrontCamera
                    }
                    canSwitch
                },
                onShutter = { onShutter() },
                onOpenPhoto = { uri ->
                    val intent = Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "image/*")
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        context.startActivity(intent)
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(context, "No app can open photos", Toast.LENGTH_SHORT).show()
                    }
                }
            )
        }

        if (isCapturing && usesScreenFlash && settings.flash == FlashMode.ON) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.White)
            )
        }
    }
}

private fun selectorFor(isFront: Boolean): CameraSelector =
    if (isFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA

@Composable
private fun TopScrim(modifier: Modifier = Modifier) {
    Spacer(
        modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color.Black.copy(alpha = 0.7f),
                    0.75f to Color.Black.copy(alpha = 0.6f),
                    1f to Color.Transparent
                )
            )
            .statusBarsPadding()
            .height(TopBarHeight + 16.dp)
    )
}

@Composable
private fun CountdownOverlay(countdown: Int) {
    if (countdown <= 0) return

    val scale = remember { Animatable(1f) }
    val rotation = rememberAnimatedRotation()
    LaunchedEffect(countdown) {
        scale.snapTo(1.3f)
        scale.animateTo(1f, tween(400))
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = countdown.toString(),
            fontSize = 120.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .size(200.dp)
                .background(ControlBackground, CircleShape)
                .wrapContentHeight()
                .rotate(rotation)
                .scale(scale.value)
        )
    }
}
