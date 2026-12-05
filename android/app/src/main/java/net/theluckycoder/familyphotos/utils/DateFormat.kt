package net.theluckycoder.familyphotos.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toJavaLocalDateTime
import kotlinx.datetime.toLocalDateTime
import net.theluckycoder.familyphotos.core.data.model.Photo
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.time.Instant

private val PHOTO_DATE_FORMATTER = DateTimeFormatter.ofPattern("d MMM uuuu・HH:mm")

@Composable
fun Photo.photoDateText(): String = remember(this) {
    val instant = Instant.fromEpochSeconds(this.timeCreated)
    val date = instant.toLocalDateTime(TimeZone.currentSystemDefault())
    PHOTO_DATE_FORMATTER.format(date.toJavaLocalDateTime())
}

private val MEMORY_DATE_FORMATTER = DateTimeFormatter.ofPattern("d MMMM uuuu")

fun memoryDateText(date: LocalDate): String = MEMORY_DATE_FORMATTER.format(date)

