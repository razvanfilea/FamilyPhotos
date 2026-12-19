package net.theluckycoder.familyphotos.core.data.repository

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.IntentSender
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.util.Log
import androidx.annotation.FloatRange
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.theluckycoder.familyphotos.core.data.di.IOCoroutineScope
import net.theluckycoder.familyphotos.core.data.di.NetworkModule
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppUpdateRepository @Inject internal constructor(
    @param:ApplicationContext
    private val context: Context,
    private val okHttpClient: OkHttpClient,
    private val scope: IOCoroutineScope,
) {

    sealed interface UpdateState {
        data object Idle : UpdateState

        data class Downloading(@FloatRange(0.0, 1.0) val progress: Float?) : UpdateState
        data object DownloadFailed : UpdateState

        /** The downloaded APK isn't signed with this app's key, so Android would refuse it */
        data object WrongSignature : UpdateState
        data object Installing : UpdateState

        /** [status] is a `PackageInstaller.STATUS_FAILURE*`, [message] the system's reason */
        data class InstallFailed(val status: Int, val message: String?) : UpdateState
    }

    private val _latestVersion = MutableStateFlow<Int?>(null)

    /**
     * Newest app version code announced by the server in its sync responses, null until a sync
     * announces one. Kept in memory only: each app start relies on the next sync.
     */
    val latestVersion: StateFlow<Int?> = _latestVersion.asStateFlow()

    fun setLatestVersion(versionCode: Int) {
        _latestVersion.value = versionCode
    }

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    /** The system's install confirmation screens, to be started by a visible activity */
    private val _installRequests = Channel<Intent>(Channel.CONFLATED)
    val installRequests: Flow<Intent> = _installRequests.receiveAsFlow()

    private val packageInstaller: PackageInstaller
        get() = context.packageManager.packageInstaller

    @Volatile
    private var sessionId = NO_SESSION

    init {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = onInstallStatus(intent)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(ACTION_INSTALL_STATUS),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    fun downloadUpdate() {
        val current = _updateState.value
        if (current is UpdateState.Downloading) return
        if (!_updateState.compareAndSet(current, UpdateState.Downloading(null))) return

        scope.launch {
            val versionCode = latestVersion.value
            val result = if (versionCode == null) {
                DownloadResult.Failed
            } else {
                downloadApk(versionCode) { progress ->
                    _updateState.value = UpdateState.Downloading(progress)
                }
            }
            when (result) {
                is DownloadResult.Ready -> install(result.apk)
                DownloadResult.Failed -> _updateState.value = UpdateState.DownloadFailed
                DownloadResult.WrongSignature -> _updateState.value = UpdateState.WrongSignature
            }
        }
    }

    private val directory: File
        get() = File(context.cacheDir, DIRECTORY_NAME)

    private val apkFile: File
        get() = File(directory, APK_NAME)

    private sealed interface DownloadResult {
        class Ready(val apk: File) : DownloadResult
        data object Failed : DownloadResult
        data object WrongSignature : DownloadResult
    }

    private suspend fun downloadApk(versionCode: Int, onProgress: (Float?) -> Unit): DownloadResult =
        withContext(Dispatchers.IO) {
            if (rejectionReason(apkFile, versionCode) == null) {
                return@withContext DownloadResult.Ready(apkFile)
            }

            directory.mkdirs()
            val partFile = File(directory, "$APK_NAME.part")
            try {
                val request = Request.Builder()
                    .url("${NetworkModule.PLACEHOLDER_BASE_URL}api/app/download")
                    .header("Accept-Encoding", "identity")
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.e(TAG, "APK download failed: HTTP ${response.code}")
                        return@withContext DownloadResult.Failed
                    }

                    val body = response.body
                    val total = body.contentLength().takeIf { it > 0 }
                    var downloaded = 0L
                    var lastPercent = -1
                    onProgress(if (total != null) 0f else null)

                    body.byteStream().use { input ->
                        partFile.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                ensureActive()
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                if (total != null) {
                                    val percent = (downloaded * 100 / total).toInt()
                                    if (percent != lastPercent) {
                                        lastPercent = percent
                                        onProgress(percent / 100f)
                                    }
                                }
                            }
                        }
                    }
                }

                val rejection = rejectionReason(partFile, versionCode)
                if (rejection != null) {
                    Log.e(TAG, "The downloaded APK isn't an update of this app: ${rejection.reason}")
                    return@withContext if (rejection.wrongSignature) {
                        DownloadResult.WrongSignature
                    } else {
                        DownloadResult.Failed
                    }
                }
                if (!partFile.renameTo(apkFile)) {
                    Log.e(TAG, "Couldn't move the downloaded APK into place")
                    return@withContext DownloadResult.Failed
                }
                DownloadResult.Ready(apkFile)
            } catch (e: IOException) {
                Log.e(TAG, "APK download failed", e)
                DownloadResult.Failed
            } finally {
                partFile.delete()
            }
        }

    private suspend fun install(apk: File) = withContext(Dispatchers.IO) {
        _updateState.value = UpdateState.Installing
        abandonSessions()

        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(apk.length())

        var id = NO_SESSION
        try {
            id = packageInstaller.createSession(params)
            sessionId = id
            packageInstaller.openSession(id).use { session ->
                session.openWrite(APK_NAME, 0, apk.length()).use { output ->
                    apk.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                session.commit(statusReceiver(id))
            }
        } catch (e: IOException) {
            onInstallStartFailed(id, e)
        } catch (e: SecurityException) {
            onInstallStartFailed(id, e)
        }
    }

    private fun onInstallStartFailed(sessionId: Int, e: Exception) {
        Log.e(TAG, "Couldn't start installing the update", e)
        if (sessionId != NO_SESSION) packageInstaller.abandonSession(sessionId)
        _updateState.value = UpdateState.InstallFailed(PackageInstaller.STATUS_FAILURE, e.message)
    }

    private fun statusReceiver(sessionId: Int): IntentSender {
        val intent = Intent(ACTION_INSTALL_STATUS).setPackage(context.packageName)
        // Mutable: the system adds the status extras
        return PendingIntent.getBroadcast(
            context,
            sessionId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        ).intentSender
    }

    private fun onInstallStatus(intent: Intent) {
        // A retry abandons the previous session, which can still report back
        if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, NO_SESSION) != sessionId) return

        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmation =
                    IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
                if (confirmation != null) {
                    _installRequests.trySend(confirmation)
                } else {
                    _updateState.value = UpdateState.InstallFailed(status, message)
                }
            }

            PackageInstaller.STATUS_SUCCESS,
            PackageInstaller.STATUS_FAILURE_ABORTED -> _updateState.value = UpdateState.Idle

            else -> {
                Log.e(TAG, "Installing the update failed with status $status: $message")
                _updateState.value = UpdateState.InstallFailed(status, message)
            }
        }
    }

    private fun abandonSessions() {
        packageInstaller.mySessions.forEach { session ->
            try {
                packageInstaller.abandonSession(session.sessionId)
            } catch (e: SecurityException) {
                Log.w(TAG, "Couldn't abandon install session ${session.sessionId}", e)
            }
        }
    }

    suspend fun deleteDownloadedApk() = withContext(Dispatchers.IO) {
        abandonSessions()
        directory.deleteRecursively()
    }

    private class Rejection(val reason: String, val wrongSignature: Boolean = false)

    private fun rejectionReason(file: File, versionCode: Int): Rejection? {
        if (!file.isFile) return Rejection("no file")
        val packageManager = context.packageManager
        val info = packageManager.getPackageArchiveInfo(
            file.path,
            PackageManager.GET_SIGNING_CERTIFICATES
        ) ?: return Rejection("not a valid APK (${file.length()} bytes)")

        val installed = packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_SIGNING_CERTIFICATES
        ).signingInfo
        val updateSigners = info.signingInfo?.let(::trustedSigners).orEmpty()
        val installedSigners = installed?.apkContentsSigners.orEmpty().toSet()

        return when {
            info.packageName != context.packageName ->
                Rejection("package ${info.packageName}, expected ${context.packageName}")

            info.longVersionCode < versionCode ->
                Rejection("versionCode ${info.longVersionCode}, but the server announced $versionCode")

            updateSigners.isEmpty() -> Rejection("the APK isn't signed", wrongSignature = true)

            !updateSigners.containsAll(installedSigners) -> Rejection(
                "signed by ${updateSigners.fingerprints()}, " +
                        "but this app is signed by ${installedSigners.fingerprints()}",
                wrongSignature = true
            )

            else -> null
        }
    }

    /** Android also accepts an update whose key rotated away from the installed app's key */
    private fun trustedSigners(info: SigningInfo): Set<Signature> =
        if (info.hasMultipleSigners()) {
            info.apkContentsSigners.toSet()
        } else {
            info.signingCertificateHistory.toSet()
        }

    private fun Set<Signature>.fingerprints(): String = joinToString { signature ->
        MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
            .joinToString(":") { "%02X".format(it) }
    }

    private companion object {
        const val TAG = "AppUpdateRepository"
        const val DIRECTORY_NAME = "updates"
        const val APK_NAME = "FamilyPhotos.apk"
        const val NO_SESSION = -1
        const val ACTION_INSTALL_STATUS =
            "net.theluckycoder.familyphotos.action.UPDATE_INSTALL_STATUS"
    }
}
