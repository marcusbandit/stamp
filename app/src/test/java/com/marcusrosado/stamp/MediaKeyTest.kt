package com.marcusrosado.stamp

import com.marcusrosado.stamp.data.MediaKey
import com.marcusrosado.stamp.data.Memory
import com.marcusrosado.stamp.data.TravelState
import com.marcusrosado.stamp.data.VisitStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import java.io.File
import java.nio.file.Files

class MediaKeyTest {
    private val gallery = "content://media/external/images/media/42"
    private val picker = "content://media/picker/0/com.android.providers.media.photopicker/media/42"
    private val document = "content://com.android.providers.media.documents/document/image%3A42"
    private val cloud = "content://media/picker/0/com.example.cloud.photos/media/42"

    private val dir: File = Files.createTempDirectory("stamp").toFile().apply { deleteOnExit() }
    private fun store() = VisitStore(File(dir, "visits.json")).apply { set("JPN", TravelState.Visited) }

    @Test fun oneKeyHoweverThePhotoWasPicked() {
        assertEquals(MediaKey.of(gallery), MediaKey.of(picker))
        assertEquals(MediaKey.of(gallery), MediaKey.of(document))
        assertEquals(MediaKey.of(gallery), MediaKey.of("content://media/external_primary/images/media/42"))
    }

    @Test fun otherPhotosKeepTheirOwn() {
        assertNotEquals(MediaKey.of(gallery), MediaKey.of("content://media/external/images/media/421"))
        assertNotEquals(MediaKey.of(gallery), MediaKey.of(cloud))
        assertEquals("file:///a.jpg", MediaKey.of("file:///a.jpg"))
    }

    @Test fun aTripTakesAPhotoOnce() {
        val s = store()
        val trip = s.visits.value["JPN"]!!.trips[0].id
        s.addMemories(trip, listOf(Memory("", media = gallery)))
        s.addMemories(trip, listOf(Memory("", media = picker)))
        assertEquals(listOf(gallery), s.visits.value["JPN"]!!.trips[0].memories.map { it.media })
    }

    @Test fun twoOfTheSameInOneGoAreOne() {
        val s = store()
        val trip = s.visits.value["JPN"]!!.trips[0].id
        s.addMemories(trip, listOf(Memory("", media = gallery), Memory("", media = picker), Memory("", text = "a"), Memory("", text = "a")))
        assertEquals(1, s.visits.value["JPN"]!!.trips[0].memories.count { it.media != null })
        assertEquals("written moments are never the same", 2, s.visits.value["JPN"]!!.trips[0].memories.count { it.media == null })
    }

    @Test fun aPlaceTakesAPhotoOnce() {
        val s = store()
        s.addPlaceMemories("JPN", null, listOf(Memory("", media = gallery)))
        s.addPlaceMemories("JPN", null, listOf(Memory("", media = document)))
        assertEquals(1, s.visits.value["JPN"]!!.memories.size)
    }
}
