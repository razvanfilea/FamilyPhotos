package net.theluckycoder.familyphotos.core.data.utils

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

internal fun Context.fileProviderUri(file: File): Uri =
    FileProvider.getUriForFile(this, "$packageName.files", file)
