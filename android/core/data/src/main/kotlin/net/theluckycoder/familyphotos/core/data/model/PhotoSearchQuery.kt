package net.theluckycoder.familyphotos.core.data.model

import androidx.compose.runtime.Immutable
import net.theluckycoder.familyphotos.core.data.utils.foldForSearch
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

@Immutable
data class PhotoSearchQuery(
    val text: String = "",
    val year: Int? = null,
    val month: Int? = null,
    val monthWord: String? = null,
    val videosOnly: Boolean = false,
    val favoritesOnly: Boolean = false,
    val recentlyAdded: Boolean = false,
    val photoType: PhotoType = PhotoType.All,
) {
    val isEmpty: Boolean
        get() = this == EMPTY

    companion object {
        private val EMPTY = PhotoSearchQuery()
        private val YEARS = 1900..2100
        private val whitespace = Regex("\\s+")

        private val monthNames: Map<String, Int> = buildMap {
            for (locale in listOf(Locale.ENGLISH, Locale.forLanguageTag("ro"))) {
                for (month in Month.entries) {
                    put(month.getDisplayName(TextStyle.FULL, locale).foldForSearch(), month.value)
                    put(
                        month.getDisplayName(TextStyle.SHORT, locale).foldForSearch().trimEnd('.'),
                        month.value
                    )
                }
            }
        }

        /**
         * "Brasov octombrie 2024" searches for "Brasov" in October 2024. The year and the month
         * also match as text, so "2024" finds a folder named "2024 Vacation" from any year.
         */
        fun parse(
            input: String,
            videosOnly: Boolean = false,
            favoritesOnly: Boolean = false,
            recentlyAdded: Boolean = false,
            photoType: PhotoType = PhotoType.All,
        ): PhotoSearchQuery {
            var year: Int? = null
            var month: Int? = null
            var monthWord: String? = null
            val text = mutableListOf<String>()

            for (word in input.split(whitespace).filter { it.isNotEmpty() }) {
                val asYear = word.toIntOrNull()?.takeIf { word.length == 4 && it in YEARS }
                val cleanWord = word.trimEnd('.', ',')
                val asMonth = monthNames[cleanWord.foldForSearch()]

                if (year == null && asYear != null) {
                    year = asYear
                } else if (month == null && asMonth != null) {
                    month = asMonth
                    monthWord = cleanWord
                } else {
                    text += word
                }
            }

            return PhotoSearchQuery(
                text.joinToString(" "),
                year,
                month,
                monthWord,
                videosOnly,
                favoritesOnly,
                recentlyAdded,
                photoType
            )
        }
    }
}
