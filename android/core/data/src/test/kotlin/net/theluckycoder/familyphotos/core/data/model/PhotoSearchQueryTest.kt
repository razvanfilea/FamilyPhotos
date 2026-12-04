package net.theluckycoder.familyphotos.core.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PhotoSearchQueryTest {

    @Test
    fun `year and month words are parsed out of the text`() {
        val query = PhotoSearchQuery.parse("Brasov octombrie 2024")
        assertEquals("Brasov", query.text)
        assertEquals(2024, query.year)
        assertEquals(10, query.month)
        assertEquals("octombrie", query.monthWord)
    }

    @Test
    fun `month names match in both languages, short and without diacritics`() {
        assertEquals(5, PhotoSearchQuery.parse("May").month)
        assertEquals(5, PhotoSearchQuery.parse("mai").month)
        assertEquals(9, PhotoSearchQuery.parse("sept.").month)
        assertEquals(1, PhotoSearchQuery.parse("Ianuarie").month)
        assertEquals("sept", PhotoSearchQuery.parse("sept.").monthWord)
    }

    @Test
    fun `only the first year and month are parsed`() {
        val query = PhotoSearchQuery.parse("2024 2025 mai iunie")
        assertEquals(2024, query.year)
        assertEquals(5, query.month)
        assertEquals("2025 iunie", query.text)
    }

    @Test
    fun `numbers that aren't years stay in the text`() {
        val query = PhotoSearchQuery.parse("IMG 12345 999")
        assertEquals(null, query.year)
        assertEquals("IMG 12345 999", query.text)
    }

    @Test
    fun `blank input is empty`() {
        assertTrue(PhotoSearchQuery.parse("   ").isEmpty)
    }
}
