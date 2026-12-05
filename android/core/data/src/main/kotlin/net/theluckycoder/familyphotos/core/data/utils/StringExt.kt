package net.theluckycoder.familyphotos.core.data.utils

import java.text.Normalizer
import java.util.Locale

private val diacritics = Regex("\\p{M}+")

fun String.removeDiacritics(): String =
    Normalizer.normalize(this, Normalizer.Form.NFD).replace(diacritics, "")

internal fun String.foldForSearch(): String = removeDiacritics().lowercase(Locale.ROOT)

private val accentedVariants: Map<Char, String> by lazy {
    val ranges = listOf('\u00C0'..'\u024F', '\u1E00'..'\u1EFF')
    buildMap<Char, StringBuilder> {
        for (c in ranges.flatten()) {
            val base = c.toString().foldForSearch()
            if (base.length == 1 && base[0] != c.lowercaseChar()) {
                getOrPut(base[0]) { StringBuilder() }.append(c)
            }
        }
    }.mapValues { it.value.toString() }
}

/**
 * A GLOB pattern matching the strings that contain [this], ignoring case and diacritics:
 * SQLite's LIKE only ignores the case of ASCII letters.
 */
internal fun String.toContainsGlob(): String? {
    val folded = foldForSearch()
    if (folded.isEmpty()) return null

    return buildString {
        append('*')
        for (c in folded) {
            val upper = c.uppercaseChar()
            val variants = accentedVariants[c].orEmpty()
            when {
                c == '*' || c == '?' || c == '[' -> append('[').append(c).append(']')
                upper == c && variants.isEmpty() -> append(c)
                else -> {
                    append('[').append(c)
                    if (upper != c) append(upper)
                    append(variants).append(']')
                }
            }
        }
        append('*')
    }
}
