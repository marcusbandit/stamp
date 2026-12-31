package com.marcusrosado.stamp

import com.marcusrosado.stamp.data.PosterLink
import com.marcusrosado.stamp.data.TravelState
import com.marcusrosado.stamp.data.Visit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PosterLinkTest {
    private val visited = Visit(TravelState.Visited)
    private val lived = Visit(TravelState.Lived)
    private val want = Visit(TravelState.Want)

    @Test fun carriesVisitedAndLivedShapeIdsAsTheyAre() {
        assertEquals(
            "https://stamp.marcusrosado.com/#p=DNK.ESP-ESC.FRA-REU&g=da",
            PosterLink.of(mapOf("FRA-REU" to visited, "DNK" to lived, "ESP-ESC" to visited), "da"),
        )
    }

    @Test fun leavesOutPlacesOnlyWanted() {
        assertEquals(
            "https://stamp.marcusrosado.com/#p=NOR&g=en",
            PosterLink.of(mapOf("NOR" to visited, "PER" to want), "en"),
        )
    }

    @Test fun isNoLinkWithNothingBeenTo() {
        assertNull(PosterLink.of(emptyMap(), "en"))
        assertNull(PosterLink.of(mapOf("PER" to want), "en"))
    }

    @Test fun languageIsAlwaysTwoLetters() {
        fun g(l: String) = PosterLink.of(mapOf("NOR" to visited), l)!!.substringAfter("&g=")
        assertEquals("he", g("iw"))
        assertEquals("id", g("in"))
        assertEquals("en", g("fil"))
        assertEquals("en", g(""))
    }
}
