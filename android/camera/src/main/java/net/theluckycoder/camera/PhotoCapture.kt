package net.theluckycoder.camera

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.core.graphics.toColorInt
import androidx.core.os.bundleOf
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.async
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val TAG = "PhotoCapture"
private const val PHOTO_DIRECTORY = "DCIM/Camera/"
private const val JPEG_QUALITY = 85

private val STAMP_COLOR = "#43f1ed".toColorInt()
private val STAMP_FORMAT = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.US)
private val FILENAME_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmssSSS", Locale.US)
private val EXIF_DATE_FORMAT = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss", Locale.US)
private val EXIF_SUBSECOND_FORMAT = DateTimeFormatter.ofPattern("SSS", Locale.US)
private val EXIF_OFFSET_FORMAT = DateTimeFormatter.ofPattern("xxx", Locale.US)

private val COPIED_EXIF_TAGS = listOf(
    ExifInterface.TAG_MAKE,
    ExifInterface.TAG_MODEL,
    ExifInterface.TAG_LENS_MAKE,
    ExifInterface.TAG_LENS_MODEL,
    ExifInterface.TAG_F_NUMBER,
    ExifInterface.TAG_APERTURE_VALUE,
    ExifInterface.TAG_EXPOSURE_TIME,
    ExifInterface.TAG_EXPOSURE_BIAS_VALUE,
    ExifInterface.TAG_EXPOSURE_PROGRAM,
    ExifInterface.TAG_EXPOSURE_MODE,
    ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
    ExifInterface.TAG_FOCAL_LENGTH,
    ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
    ExifInterface.TAG_DIGITAL_ZOOM_RATIO,
    ExifInterface.TAG_FLASH,
    ExifInterface.TAG_METERING_MODE,
    ExifInterface.TAG_WHITE_BALANCE,
)

private val saveScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
private val saveMutex = Mutex()

internal class CapturedPhoto(
    val jpeg: ByteArray,
    val cropRect: Rect,
    val rotationDegrees: Int,
    val takenAt: ZonedDateTime,
)

internal suspend fun CameraController.capturePhoto(onShutter: () -> Unit): CapturedPhoto =
    suspendCancellableCoroutine { continuation ->
        val callback = object : ImageCapture.OnImageCapturedCallback() {
            @Volatile
            private var startedAt: ZonedDateTime? = null

            override fun onCaptureStarted() {
                startedAt = ZonedDateTime.now()
                onShutter()
            }

            override fun onCaptureSuccess(image: ImageProxy) {
                val result = runCatching {
                    image.use {
                        CapturedPhoto(
                            jpeg = it.toJpeg(),
                            cropRect = Rect(it.cropRect),
                            rotationDegrees = it.imageInfo.rotationDegrees,
                            takenAt = startedAt ?: ZonedDateTime.now(),
                        )
                    }
                }
                result.fold(continuation::resume, continuation::resumeWithException)
            }

            override fun onError(exception: ImageCaptureException) {
                continuation.resumeWithException(exception)
            }
        }

        takePicture(Dispatchers.IO.asExecutor(), callback)
    }

internal fun savePhotoAsync(
    context: Context,
    photo: CapturedPhoto,
    dateStamp: Boolean,
    mirror: Boolean,
): Deferred<Result<Uri>> {
    val resolver = context.applicationContext.contentResolver
    return saveScope.async {
        saveMutex.withLock {
            runCatching {
                val bitmap = photo.toUprightBitmap(mirror)
                try {
                    if (dateStamp) bitmap.drawDateStamp(photo.takenAt)
                    withContext(Dispatchers.IO) { resolver.insertPhoto(bitmap, photo) }
                } finally {
                    bitmap.recycle()
                }
            }.onFailure { Log.e(TAG, "Failed to save photo", it) }
        }
    }
}

internal suspend fun findLatestPhoto(context: Context): Uri? = withContext(Dispatchers.IO) {
    val arguments = bundleOf(
        ContentResolver.QUERY_ARG_SQL_SELECTION to "${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
        ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS to arrayOf(PHOTO_DIRECTORY),
        ContentResolver.QUERY_ARG_SQL_SORT_ORDER to "${MediaStore.MediaColumns._ID} DESC",
        ContentResolver.QUERY_ARG_LIMIT to 1,
    )
    runCatching {
        context.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            arrayOf(MediaStore.MediaColumns._ID),
            arguments,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                ContentUris.withAppendedId(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    cursor.getLong(0)
                )
            } else {
                null
            }
        }
    }.onFailure { Log.w(TAG, "Failed to find the latest photo", it) }.getOrNull()
}

private fun ImageProxy.toJpeg(): ByteArray {
    if (format == ImageFormat.JPEG || format == ImageFormat.JPEG_R) {
        val buffer = planes[0].buffer
        buffer.rewind()
        return ByteArray(buffer.remaining()).also(buffer::get)
    }
    val output = ByteArrayOutputStream()
    toBitmap().compress(Bitmap.CompressFormat.JPEG, 100, output)
    return output.toByteArray()
}

private fun CapturedPhoto.toUprightBitmap(mirror: Boolean): Bitmap {
    val options = BitmapFactory.Options().apply { inMutable = true }
    val source = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, options)
        ?: throw IOException("Failed to decode the captured photo")

    val crop = Rect(0, 0, source.width, source.height)
    val isFullFrame = !crop.intersect(cropRect) ||
            (crop.width() == source.width && crop.height() == source.height)
    if (rotationDegrees == 0 && isFullFrame && !mirror) return source

    val matrix = Matrix().apply {
        postRotate(rotationDegrees.toFloat())
        if (mirror) postScale(-1f, 1f)
    }
    val upright = Bitmap.createBitmap(
        source, crop.left, crop.top, crop.width(), crop.height(), matrix, true
    )
    if (upright !== source) source.recycle()
    if (upright.isMutable) return upright
    return upright.copy(Bitmap.Config.ARGB_8888, true).also { upright.recycle() }
}

private fun Bitmap.drawDateStamp(takenAt: ZonedDateTime) {
    val text = takenAt.format(STAMP_FORMAT)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 0.05f * width
        color = STAMP_COLOR
    }
    Canvas(this).drawText(
        text,
        width - paint.measureText(text) - 0.02f * width,
        height - 0.02f * height,
        paint
    )
}

private fun ContentResolver.insertPhoto(bitmap: Bitmap, photo: CapturedPhoto): Uri {
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "IMG_${photo.takenAt.format(FILENAME_FORMAT)}")
        put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
        put(MediaStore.MediaColumns.RELATIVE_PATH, PHOTO_DIRECTORY)
        put(MediaStore.MediaColumns.DATE_TAKEN, photo.takenAt.toInstant().toEpochMilli())
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: throw IOException("Failed to create new MediaStore record")

    try {
        val output = openOutputStream(uri) ?: throw IOException("Failed to open output stream")
        output.buffered().use {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)) {
                throw IOException("Failed to compress the photo")
            }
        }
        runCatching { writeExif(uri, photo) }
            .onFailure { Log.w(TAG, "Failed to write the photo metadata", it) }
        update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        return uri
    } catch (e: Exception) {
        delete(uri, null, null)
        throw e
    }
}

private fun ContentResolver.writeExif(uri: Uri, photo: CapturedPhoto) {
    val source = ExifInterface(ByteArrayInputStream(photo.jpeg))
    val date = photo.takenAt.format(EXIF_DATE_FORMAT)
    val subsecond = photo.takenAt.format(EXIF_SUBSECOND_FORMAT)
    val offset = photo.takenAt.format(EXIF_OFFSET_FORMAT)

    val descriptor = openFileDescriptor(uri, "rw") ?: throw IOException("Failed to open the photo")
    descriptor.use {
        ExifInterface(it.fileDescriptor).apply {
            setAttribute(ExifInterface.TAG_MAKE, Build.MANUFACTURER)
            setAttribute(ExifInterface.TAG_MODEL, Build.MODEL)
            COPIED_EXIF_TAGS.forEach { tag ->
                source.getAttribute(tag)?.let { value -> setAttribute(tag, value) }
            }
            setAttribute(ExifInterface.TAG_DATETIME, date)
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, date)
            setAttribute(ExifInterface.TAG_DATETIME_DIGITIZED, date)
            setAttribute(ExifInterface.TAG_SUBSEC_TIME_ORIGINAL, subsecond)
            setAttribute(ExifInterface.TAG_OFFSET_TIME, offset)
            setAttribute(ExifInterface.TAG_OFFSET_TIME_ORIGINAL, offset)
            setAttribute(ExifInterface.TAG_OFFSET_TIME_DIGITIZED, offset)
            setAttribute(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL.toString()
            )
            saveAttributes()
        }
    }
}
