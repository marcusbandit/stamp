package com.marcusrosado.stamp

import com.marcusrosado.stamp.data.PhotoTime
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class PhotoTimeTest {
    private val zones = listOf("Europe/Copenhagen", "America/Los_Angeles", "Asia/Tokyo", "UTC").map(ZoneId::of)
    private fun day(ms: Long, z: ZoneId) = Instant.ofEpochMilli(ms).atZone(z).toLocalDate()

    @Test fun aPhotoKeepsTheDayOnItsOwnClock() {
        for (z in zones) for (time in listOf("00:10:00", "12:00:00", "23:50:00")) {
            assertEquals("$z $time", LocalDate.of(2024, 3, 9), day(PhotoTime.of("2024:03:09 $time", 0, z), z))
        }
    }

    @Test fun itsOwnClockWinsOverTheGallery() {
        val z = ZoneId.of("Europe/Copenhagen")
        // Taken at 05:00 in Tokyo: still the evening before in Copenhagen.
        val gallery = Instant.parse("2024-03-08T20:00:00Z").toEpochMilli()
        assertEquals(LocalDate.of(2024, 3, 9), day(PhotoTime.of("2024:03:09 05:00:00", gallery, z), z))
    }

    @Test fun theGalleryFillsInForAPhotoWithNoClock() {
        assertEquals(1_700_000_000_000, PhotoTime.of(null, 1_700_000_000_000))
        assertEquals(1_700_000_000_000, PhotoTime.of("0000:00:00 00:00:00", 1_700_000_000_000))
    }

    @Test fun aPhotoWithNoTimeHasNone() {
        assertEquals(0, PhotoTime.of(null, 0))
        assertEquals(0, PhotoTime.of("", -1))
    }
}
