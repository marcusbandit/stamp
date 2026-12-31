package com.marcusrosado.stamp.ui

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.marcusrosado.stamp.data.Memory
import com.marcusrosado.stamp.data.TravelState
import com.marcusrosado.stamp.scan.Suggestion

/**
 * What a country's card has open. It lives above the layouts, which are swapped when the phone
 * folds, unfolds or turns: the card is built anew then, and carries on where it was.
 */
class CardState {
    /** A change of mark that would throw something away, waiting for the user to say yes. */
    internal var asking by mutableStateOf<Pair<TravelState?, Loss>?>(null)

    /** The visit a city is being picked for, and where on it the stop goes: null is last. */
    var pickingFor by mutableStateOf<String?>(null)
    var pickingAt by mutableStateOf<Int?>(null)

    /** The city open in its dialog, and the visit it was opened from, if any. */
    var openCity by mutableStateOf<Pair<String, String?>?>(null)
    var pickingRegion by mutableStateOf(false)
    var openRegion by mutableStateOf<String?>(null)

    /** A pin being placed: the visit it goes on and the name typed in the search. */
    var pinning by mutableStateOf<Pair<String, String>?>(null)

    /** The stop a day place is being picked for, with its trip; and a day place being pinned. */
    var dayFor by mutableStateOf<Pair<String, String>?>(null)
    var dayPinning by mutableStateOf<Triple<String, String, String>?>(null)

    /** A copy just made, opened once it shows on the card. */
    var copyFor by mutableStateOf<String?>(null)

    /** The visit open as a timeline, with what is open on it. */
    var timelineFor: String?
        get() = open
        set(id) {
            if (id != open) timeline = TimelineState()
            open = id
        }
    private var open by mutableStateOf<String?>(null)
    var timeline by mutableStateOf(TimelineState())
        private set
}

/** What an open timeline has open over it, and how far it is scrolled. */
class TimelineState {
    val list = LazyListState()
    var editingDates by mutableStateOf(false)
    var naming by mutableStateOf(false)
    var stopDates by mutableStateOf<String?>(null)

    /** The leg being told, as the stops it runs between. */
    var leg by mutableStateOf<Pair<String, String>?>(null)

    /** Where the trip set out from or went back to, being picked: true for the start. */
    var pickingEnd by mutableStateOf<Boolean?>(null)

    /** The stops being put in order. */
    var ordering by mutableStateOf(false)

    /** The stop a memory is being added to; "" is the visit as a whole. */
    var adding: String?
        get() = addingTo
        set(stop) {
            if (stop != addingTo) draft = MemoryDraft()
            addingTo = stop
        }
    private var addingTo by mutableStateOf<String?>(null)
    var draft by mutableStateOf(MemoryDraft())
        private set

    /** The memory open full size, by id, the one being moved, and the one about to go. */
    var viewing by mutableStateOf<String?>(null)
    var moving by mutableStateOf<String?>(null)
    var removing by mutableStateOf<Memory?>(null)
}

/** A memory not added yet: the photos ticked, or the moment being written. */
class MemoryDraft {
    var writing by mutableStateOf(false)
    var text by mutableStateOf("")
    val chosen = mutableStateListOf<Suggestion>()
}

/** The state of the card shown now, by its country; another country's card starts closed. */
class CardStates {
    private var id: String? = null
    private var state = CardState()

    fun of(countryId: String): CardState {
        if (countryId != id) {
            id = countryId
            state = CardState()
        }
        return state
    }

    /** The card closed: opened again, even on the same country, it starts closed. */
    fun clear() { id = null }
}
