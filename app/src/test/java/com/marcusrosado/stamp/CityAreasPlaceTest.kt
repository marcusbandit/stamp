package com.marcusrosado.stamp

import com.marcusrosado.stamp.data.CityAreas
import com.marcusrosado.stamp.data.Ring
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.cos
import kotlin.math.hypot

/** The shipped outlines against the cities they belong to. */
class CityAreasPlaceTest {
    /** Km from the point to the ring's line, 0 inside it. */
    private fun away(r: Ring, lon: Double, lat: Double): Double {
        val k = cos(Math.toRadians(lat)) * 111.32
        var inside = false
        var best = Double.MAX_VALUE
        for (i in 0 until r.xs.size - 1) {
            val ax = (r.xs[i] - lon) * k; val ay = (r.ys[i] - lat) * 111.32
            val bx = (r.xs[i + 1] - lon) * k; val by = (r.ys[i + 1] - lat) * 111.32
            if ((ay > 0) != (by > 0) && 0 < (bx - ax) * -ay / (by - ay) + ax) inside = !inside
            val len = (bx - ax) * (bx - ax) + (by - ay) * (by - ay)
            val t = if (len == 0.0) 0.0 else ((-ax * (bx - ax) - ay * (by - ay)) / len).coerceIn(0.0, 1.0)
            best = minOf(best, hypot(ax + t * (bx - ax), ay + t * (by - ay)))
        }
        return if (inside) 0.0 else best
    }

    @Test fun everyOutlineIsAroundItsCity() {
        val areas = File("src/main/assets/cityareas.bin").inputStream().use { CityAreas.read(it) }
        var checked = 0
        val wrong = File("src/main/assets/cities.tsv").readLines().mapNotNull { line ->
            val p = line.split('\t')
            val shapes = areas.of(p[0]) ?: return@mapNotNull null
            checked++
            val km = shapes.minOf { away(it.outer, p[6].toDouble(), p[5].toDouble()) }
            if (km > 2.05) "${p[1]} ${"%.1f".format(km)} km" else null
        }
        assertTrue("$checked outlines", checked > 5000)
        assertEquals(emptyList<String>(), wrong)
    }
}
