package net.theluckycoder.familyphotos.utils.media

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect

enum class MediaAccess {
    Full,
    Partial,
    None,
}

private val FULL_ACCESS_PERMISSIONS: Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

val MEDIA_PERMISSIONS: Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        FULL_ACCESS_PERMISSIONS + Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
    } else {
        FULL_ACCESS_PERMISSIONS
    }

fun Context.mediaAccess(): MediaAccess = when {
    FULL_ACCESS_PERMISSIONS.all { isGranted(it) } -> MediaAccess.Full
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
            isGranted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> MediaAccess.Partial

    else -> MediaAccess.None
}

private fun Context.isGranted(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

class MediaAccessState internal constructor(
    accessState: State<MediaAccess>,
    private val onRequestFullAccess: () -> Unit,
) {
    val access: MediaAccess by accessState

    fun requestFullAccess() = onRequestFullAccess()
}

@Composable
fun rememberMediaAccessState(onFullAccessGranted: () -> Unit = {}): MediaAccessState {
    val activity = LocalActivity.current
    val access = remember { mutableStateOf(activity?.mediaAccess() ?: MediaAccess.None) }

    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            access.value = activity?.mediaAccess() ?: MediaAccess.None
            if (access.value == MediaAccess.Full) onFullAccessGranted()
        }

    LifecycleResumeEffect(activity) {
        access.value = activity?.mediaAccess() ?: MediaAccess.None
        onPauseOrDispose { }
    }

    return remember(activity, launcher) {
        MediaAccessState(access) {
            when {
                activity == null -> Unit
                activity.canShowMediaPermissionDialog() -> launcher.launch(MEDIA_PERMISSIONS)
                else -> activity.openAppSettings()
            }
        }
    }
}

private fun Activity.canShowMediaPermissionDialog(): Boolean =
    mediaAccess() == MediaAccess.Partial ||
            FULL_ACCESS_PERMISSIONS.any {
                ActivityCompat.shouldShowRequestPermissionRationale(
                    this,
                    it
                )
            }

private fun Activity.openAppSettings() {
    startActivity(
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            "package:$packageName".toUri()
        )
    )
}
