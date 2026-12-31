package com.marcusrosado.stamp

import com.marcusrosado.stamp.ui.CardStates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class CardStateTest {
    // A fold swaps the layout and builds the card again: it asks for its state anew.
    @Test fun aCardBuiltAgainFindsItsTripAndWhatWasOpenOnIt() {
        val cards = CardStates()
        cards.of("JPN").apply {
            timelineFor = "trip"
            timeline.adding = "tokyo"
            timeline.draft.text = "Snow on the temple roofs"
        }
        val again = cards.of("JPN")
        assertEquals("trip", again.timelineFor)
        assertEquals("tokyo", again.timeline.adding)
        assertEquals("Snow on the temple roofs", again.timeline.draft.text)
    }

    @Test fun anotherCountryOrAClosedCardStartsClosed() {
        val cards = CardStates()
        cards.of("JPN").timelineFor = "trip"
        assertNull(cards.of("NOR").timelineFor)
        assertNull(cards.of("JPN").timelineFor)
        cards.of("JPN").timelineFor = "trip"
        cards.clear()
        assertNull(cards.of("JPN").timelineFor)
    }

    @Test fun anotherTripOrStopStartsAfresh() {
        val card = CardStates().of("JPN")
        card.timelineFor = "one"
        val first = card.timeline
        card.timelineFor = "one"
        assertSame(first, card.timeline)
        first.adding = "a"
        first.draft.text = "x"
        first.adding = "b"
        assertEquals("", first.draft.text)
        card.timelineFor = "two"
        assertNotSame(first, card.timeline)
    }
}
