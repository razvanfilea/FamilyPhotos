package net.theluckycoder.familyphotos.core.data.local.db

import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import net.theluckycoder.familyphotos.core.data.model.LocalPhoto
import net.theluckycoder.familyphotos.core.data.model.NetworkPhoto
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FreeUpSpaceQueryTest {

    private lateinit var db: PhotosDatabase
    private lateinit var dao: LocalPhotosDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            PhotosDatabase::class.java
        ).build()
        dao = db.localPhotosDao()
    }

    @After
    fun tearDown() = db.close()

    private fun local(
        id: Long,
        networkPhotoId: Long,
        timeCreated: Long = OLD,
        folder: String = "Camera",
        mimeType: String? = "image/jpeg",
    ) = LocalPhoto(
        id = id,
        networkPhotoId = networkPhotoId,
        name = "$id.jpg",
        timeCreated = timeCreated,
        folder = folder,
        uri = Uri.parse("content://media/external/images/media/$id"),
        mimeType = mimeType,
    )

    private fun network(id: Long, userId: String? = "user", trashedOn: Long? = null) =
        NetworkPhoto(id, userId, "$id.jpg", OLD, fileSize = id * 1000, trashedOn = trashedOn)

    private fun query(
        keptFolders: Set<String> = emptySet(),
        keepPhotos: Boolean = false,
        keepVideos: Boolean = false,
        keepFavorites: Boolean = true,
    ) = runBlocking {
        dao.getFreeUpSpaceCandidates(CUTOFF, keptFolders, keepPhotos, keepVideos, keepFavorites)
    }

    private fun insert(network: List<NetworkPhoto>, local: List<LocalPhoto>) = runBlocking {
        db.networkPhotosDao().insert(network)
        dao.insert(local)
    }

    @Test
    fun onlyPhotosBackedUpToAnUntrashedServerPhoto() {
        insert(
            listOf(network(10), network(11, userId = null), network(12, trashedOn = OLD)),
            listOf(
                local(1, networkPhotoId = 10),
                local(2, networkPhotoId = 11), // Family copy
                local(3, networkPhotoId = 12), // Trashed on the server
                local(4, networkPhotoId = 13), // Not synced, or deleted on the server
                local(5, networkPhotoId = 0), // Not backed up
            )
        )

        val candidates = query()
        assertEquals(listOf(2L, 1L), candidates.map { it.photo.id })
        assertEquals(listOf(11_000L, 10_000L), candidates.map { it.fileSize })
        assertEquals(local(2, networkPhotoId = 11), candidates.first().photo)
    }

    @Test
    fun onlyPhotosTakenBeforeTheCutoff() {
        insert(
            listOf(network(10), network(11), network(12)),
            listOf(
                local(1, networkPhotoId = 10, timeCreated = CUTOFF - 1),
                local(2, networkPhotoId = 11, timeCreated = CUTOFF),
                local(3, networkPhotoId = 12, timeCreated = CUTOFF + 1),
            )
        )

        assertEquals(listOf(2L, 1L), query().map { it.photo.id })
    }

    @Test
    fun keptFoldersAreSkipped() {
        insert(
            listOf(network(10), network(11), network(12)),
            listOf(
                local(1, networkPhotoId = 10, folder = "Camera"),
                local(2, networkPhotoId = 11, folder = "WhatsApp Images"),
                local(3, networkPhotoId = 12, folder = "Telegram"),
            )
        )

        assertEquals(listOf(3L, 2L, 1L), query().map { it.photo.id }.sortedDescending())
        assertEquals(
            listOf(1L),
            query(keptFolders = setOf("WhatsApp Images", "Telegram")).map { it.photo.id })
    }

    @Test
    fun keepingAMediaTypeSkipsItAndUnknownTypes() {
        insert(
            listOf(network(10), network(11), network(12)),
            listOf(
                local(1, networkPhotoId = 10, mimeType = "image/jpeg"),
                local(2, networkPhotoId = 11, mimeType = "video/mp4"),
                local(3, networkPhotoId = 12, mimeType = null),
            )
        )

        assertEquals(listOf(1L, 2L, 3L), query().map { it.photo.id }.sorted())
        assertEquals(listOf(2L), query(keepPhotos = true).map { it.photo.id })
        assertEquals(listOf(1L), query(keepVideos = true).map { it.photo.id })
    }

    @Test
    fun serverFavoritesAreKeptIfAsked() {
        insert(
            listOf(network(10), network(11)),
            listOf(local(1, networkPhotoId = 10), local(2, networkPhotoId = 11))
        )
        runBlocking { db.favoritePhotosDao().insertExisting(listOf(10)) }

        assertEquals(listOf(2L), query(keepFavorites = true).map { it.photo.id })
        assertEquals(
            listOf(1L, 2L),
            query(keepFavorites = false).map { it.photo.id }.sorted()
        )
    }

    private companion object {
        const val CUTOFF = 1_700_000_000L
        const val OLD = CUTOFF - 86_400L
    }
}
