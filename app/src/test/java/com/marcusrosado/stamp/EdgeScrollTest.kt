package com.marcusrosado.stamp

import com.marcusrosado.stamp.ui.edgeScroll
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeScrollTest {
    private val row = 100f
    private fun at(top: Float, height: Float = 600f) = edgeScroll(top, top + row, height, row)

    @Test fun aRowAwayFromTheEdgesHoldsTheListStill() {
        assertEquals(0f, at(50f))
        assertEquals(0f, at(250f))
        assertEquals(0f, at(450f))
    }

    @Test fun nearAnEdgeItScrollsThatWayAndFasterTheCloser() {
        assertTrue(at(30f) < 0)
        assertTrue(at(-20f) < at(30f))
        assertTrue(at(470f) > 0)
        assertTrue(at(540f) > at(470f))
        assertEquals(-at(-500f), at(1000f))
    }

    @Test fun aViewTooShortToTellTheEdgesApartStaysPut() = assertEquals(0f, at(0f, height = 150f))

    private fun assertEquals(a: Float, b: Float) = assertEquals(a, b, 0.001f)
}
