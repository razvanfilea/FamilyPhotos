package net.theluckycoder.familyphotos.core.data.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StringExtTest {

    private fun glob(pattern: String): Regex {
        val regex = buildString {
            var i = 0
            while (i < pattern.length) {
                when (val c = pattern[i]) {
                    '*' -> append(".*")
                    '?' -> append('.')
                    '[' -> {
                        val end = pattern.indexOf(']', i + 2)
                        append('[').append(
                            Regex.escape(pattern.substring(i + 1, end))
                                .removeSurrounding("\\Q", "\\E")
                        ).append(']')
                        i = end
                    }

                    else -> append(Regex.escape(c.toString()))
                }
                i++
            }
        }
        return Regex(regex)
    }

    private fun matches(query: String, name: String) = glob(query.toContainsGlob()!!).matches(name)

    @Test
    fun `matching ignores case and diacritics on both sides`() {
        assertTrue(matches("brasov", "Excursie Brașov 2024"))
        assertTrue(matches("Brașov", "BRASOV"))
        assertTrue(matches("brasov", "Braşov"))
        assertTrue(matches("razvan", "2025 Skoda Răzvan"))
        assertTrue(matches("skoda", "Škoda"))
        assertFalse(matches("brasov", "Bucuresti"))
    }

    @Test
    fun `glob characters typed by the user are literal`() {
        assertEquals("*[*][?][[]*", "*?[".toContainsGlob())
        assertTrue(matches("a*b", "xa*by"))
        assertFalse(matches("a*b", "axxb"))
    }

    @Test
    fun `digits and spaces stay as they are`() {
        assertEquals("*2024 1*", "2024 1".toContainsGlob())
    }

    @Test
    fun `empty text has no pattern`() {
        assertNull("".toContainsGlob())
    }
}
