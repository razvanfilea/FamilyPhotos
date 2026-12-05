package net.theluckycoder.familyphotos.utils

import androidx.paging.PagingConfig
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toJavaMonth
import kotlinx.datetime.toLocalDateTime
import java.time.format.TextStyle
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Instant

internal fun buildDateString(epochSeconds: Long, textStyle: TextStyle = TextStyle.FULL): String {
    val timeZone = TimeZone.currentSystemDefault()
    val currentDate = Clock.System.now().toLocalDateTime(timeZone)
    val date = Instant.fromEpochSeconds(epochSeconds).toLocalDateTime(timeZone)
    return buildDateString(currentDate, date, textStyle)
}

internal fun buildDateString(
    currentDate: LocalDateTime,
    afterDate: LocalDateTime,
    textStyle: TextStyle = TextStyle.FULL
): String {
    val locale = Locale.getDefault()
    return buildString {
        append(
            afterDate.month.toJavaMonth().getDisplayName(textStyle, locale)
        )

        val year = afterDate.year
        if (year != currentDate.year)
            append(' ').append(year)
    }.replaceFirstChar { if (it.isLowerCase()) it.titlecase(locale) else it.toString() }
}

val PAGING_CONFIG = PagingConfig(
    pageSize = 299,
    initialLoadSize = 299,
    enablePlaceholders = true,
    jumpThreshold = 299
)
