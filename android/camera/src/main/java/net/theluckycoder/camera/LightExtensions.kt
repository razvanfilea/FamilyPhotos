package net.theluckycoder.camera

import android.content.Context
import android.util.Log
import androidx.camera.core.CameraSelector
import androidx.camera.extensions.ExtensionsManager
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal class LightExtensions private constructor(private val manager: ExtensionsManager) {

    fun supportedModes(selector: CameraSelector): List<LightMode> = LightMode.entries.filter {
        it.extensionMode == null || manager.isExtensionAvailable(selector, it.extensionMode)
    }

    fun selectorFor(selector: CameraSelector, mode: LightMode): CameraSelector =
        if (mode.extensionMode == null) {
            selector
        } else {
            manager.getExtensionEnabledCameraSelector(selector, mode.extensionMode)
        }

    companion object {
        suspend fun load(context: Context): LightExtensions? = try {
            val provider = ProcessCameraProvider.awaitInstance(context)
            val future = ExtensionsManager.getInstanceAsync(context, provider)
            val manager = suspendCancellableCoroutine { continuation ->
                future.addListener(
                    {
                        runCatching { future.get() }
                            .fold(continuation::resume, continuation::resumeWithException)
                    },
                    ContextCompat.getMainExecutor(context)
                )
            }
            LightExtensions(manager)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("LightExtensions", "Camera extensions are unavailable", e)
            null
        }
    }
}
