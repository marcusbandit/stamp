package com.marcusrosado.stamp.data

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** When a photo was taken, so that its day is the day it was where it was taken. */
object PhotoTime {
    private val EXIF = DateTimeFormatter.ofPattern("uuuu:MM:dd HH:mm:ss")

    /**
     * Epoch ms for a photo whose own clock said [exif] ("2024:03:09 23:40:00"), or that the
     * gallery says was taken at [galleryMs]; 0 when neither knows. The clock is read in [zone],
     * the one every date is shown in, so a photo from a late evening far away keeps its day.
     * When the file was copied to the phone says nothing about when it was taken.
     */
    fun of(exif: String?, galleryMs: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val clock = exif?.let { runCatching { LocalDateTime.parse(it.trim(), EXIF) }.getOrNull() }
        return clock?.atZone(zone)?.toInstant()?.toEpochMilli() ?: galleryMs.coerceAtLeast(0)
    }
}
