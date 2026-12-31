package com.marcusrosado.stamp.ui

import kotlin.math.roundToInt
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.Map
import androidx.compose.foundation.layout.BoxWithConstraints
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.SubdirectoryArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.ui.focus.focusRequester
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Hotel
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.marcusrosado.stamp.data.placeIdOf
import com.marcusrosado.stamp.data.Country
import com.marcusrosado.stamp.data.Memory
import com.marcusrosado.stamp.data.Note
import com.marcusrosado.stamp.data.PartialDate
import com.marcusrosado.stamp.data.PhotoStop
import com.marcusrosado.stamp.data.Places
import com.marcusrosado.stamp.data.Trip
import com.marcusrosado.stamp.data.Visit
import com.marcusrosado.stamp.scan.Memories
import com.marcusrosado.stamp.scan.Suggestion
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** What the timeline can change. Every call names the visit it is about. */
class TimelineActions(
    val onDates: (Trip) -> Unit,
    /** Names the trip; an empty name gives it back its number. */
    val onRename: (String) -> Unit,
    val onStopDates: (place: String, arrived: PartialDate?, left: PartialDate?) -> Unit,
    /** Puts the trip's stops in a new order. */
    val onStopOrder: (cities: List<String>) -> Unit,
    /**
     * Sets how the user went from one stop to the next, as its steps, each with its way and the
     * stop it ended at; steps with no way said and no stop named clear the leg.
     */
    val onLeg: (from: String, to: String, steps: List<com.marcusrosado.stamp.data.Step>, around: Boolean) -> Unit,
    /** Sets where the trip set out from, a city or pin id; null is home. */
    val onStart: (place: String?) -> Unit = {},
    /** Sets where the trip went back to; null is home. */
    val onEnd: (place: String?) -> Unit = {},
    /** Opens the search for a place the user went to while staying at a stop. */
    val onAddDayPlace: (stop: String) -> Unit = {},
    val onRemoveDayPlace: (stop: String, place: String) -> Unit = { _, _ -> },
    /** Says where the user slept at a stop: its own place or one of its day places. */
    val onSlept: (stop: String, place: String) -> Unit = { _, _ -> },
    val onAddStop: () -> Unit,
    /** Opens the search for a stop that goes in as stop number [at], counted from 0. */
    val onAddStopAt: (at: Int) -> Unit = {},
    /** Adds a town the photos showed as stop number [at], with the days they were taken. */
    val onAddPhotoStop: (at: Int, cityId: String, arrived: PartialDate?, left: PartialDate?) -> Unit = { _, _, _, _ -> },
    /** Says a town the photos showed was no stop. */
    val onNotAStop: (cityId: String) -> Unit = {},
    val onOpenPlace: (place: String) -> Unit,
    val onAddMemories: (List<Memory>) -> Unit,
    val onUpdateMemory: (Memory) -> Unit,
    val onRemoveMemory: (String) -> Unit,
    /** Picks the photo the trip's header shows, by memory id. */
    val onCover: (String) -> Unit = {},
    /** The user picked the photos of a trip made from them, or turned them down. */
    val onPhotosPicked: () -> Unit = {},
    /** Moves a memory to a stop of the trip, or to the trip as a whole when the stop is null. */
    val onMoveMemory: (memoryId: String, stop: String?) -> Unit = { _, _ -> },
    /** Copies the trip, route and all, with no dates; null when it cannot be. */
    val onDuplicate: (() -> Unit)? = null,
    /** Removes the trip; null when it is the only one its country keeps. */
    val onDelete: (() -> Unit)? = null,
)

/**
 * One visit as a journey: where it started, each stop in order with its dates and what the
 * user kept from it, and the way home. Opened from a visit's card.
 */
@Composable
fun VisitTimeline(
    country: Country,
    visit: Visit,
    trip: Trip,
    number: Int,
    lived: Boolean,
    places: Places?,
    actions: TimelineActions,
    onDismiss: () -> Unit,
    /** A land mass's name, such as "Austria" or "Ryukyu Islands". */
    landName: (String) -> String = { it },
    /** Draws a map centred on a point; with it, the timeline can show the map beside it. */
    map: (@Composable (Modifier, Pair<Double, Double>?) -> Unit)? = null,
) {
    // On a phone the map leads, over the top two fifths; on the big screen it opens on request.
    val phone = androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp < 600
    var showMap by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(phone) }
    val list = androidx.compose.foundation.lazy.rememberLazyListState()
    // The stop the reader has reached: the last node above a line a third of the way down, or
    // the end once the list is scrolled as far as it goes with the end in view.
    val reached by remember(trip) {
        androidx.compose.runtime.derivedStateOf {
            val info = list.layoutInfo
            val line = info.viewportStartOffset + (info.viewportEndOffset - info.viewportStartOffset) / 3
            if (!list.canScrollForward && info.visibleItemsInfo.any { it.key == "end" }) "end"
            else info.visibleItemsInfo.filter { isNode(it.key) }.lastOrNull { it.offset <= line }?.key as? String
        }
    }
    // Homes read in the order they were moved into; a trip's stops in the order travelled.
    val stops = remember(trip, lived) { if (lived) trip.homesInOrder else trip.cities }
    val order = listOf("start") + stops.map { "stop-$it" } + "end"
    // Towns the photos show the user in during the trip that are not on it, by where they go.
    // They are shown only for the trip they were worked out for, so an Add never acts on a
    // place that the stop just added has moved.
    val context = androidx.compose.ui.platform.LocalContext.current
    val seen = LocalSeen.current
    val journeyNow = LocalJourney.current
    val photoSpots = remember { java.util.concurrent.ConcurrentHashMap<String, Pair<Double, Double>>() }
    val photoStopsFor by produceState<Pair<Trip, List<PhotoStop>>?>(null, trip, visit, seen, places, lived, journeyNow) {
        value = trip to if (lived || places == null) emptyList()
            else withContext(Dispatchers.IO) { photoStopsOf(context, trip, visit, places, seen, citiesCountry(country), journeyNow, photoSpots) }
    }
    val photoStopsAt = photoStopsFor?.takeIf { it.first == trip }?.second.orEmpty().groupBy { it.at }
    // Every item of the list in order, so a dot on the track scrolls to its stop by key.
    val itemKeys = buildList {
        add("hero"); add("start")
        val journeys = !lived && trip.cities.isNotEmpty()
        fun photos(at: Int) = photoStopsAt[at]?.forEach { add("photo-${it.city.id}") }
        if (stops.isNotEmpty()) photos(0)
        if (journeys) add("leg-start-${trip.cities.first()}")
        stops.forEachIndexed { i, p ->
            add("stop-$p")
            photos(i + 1)
            if (!lived) stops.getOrNull(i + 1)?.let { add("leg-$p-$it") }
        }
        if (stops.isEmpty()) photos(0)
        add("add-stop")
        if (journeys) add("leg-${trip.cities.last()}-end")
        add("end")
    }
    // The line lights from the start down to the node reached: an item's line in from above once
    // the journey has come this far, and its line on once it has passed it. Every item lights
    // by its own place in the list, the add-stop row and the legs included.
    val reachedItem = reached?.let { itemKeys.indexOf(it) } ?: -1
    fun cameTo(key: String) = reachedItem >= itemKeys.indexOf(key)
    fun passed(key: String) = reachedItem > itemKeys.indexOf(key)
    val reachedAt = reached?.let { order.indexOf(it) } ?: -1
    // The stop reached; past the last one the map stays on it rather than flying back to the first.
    val at = (reached?.takeIf { it.startsWith("stop-") }?.removePrefix("stop-")
        ?: stops.lastOrNull()?.takeIf { reached == "end" } ?: stops.firstOrNull())
        ?.let { placeOf(it, visit, places) }?.let { it.lat to it.lon }
    // A trip made from the photos asks for its best few the first time it is opened.
    if (trip.pickPhotos && !lived) {
        PickBest(trip, visit, places, onKeep = { actions.onAddMemories(it); actions.onPhotosPicked() }, onNone = actions.onPhotosPicked)
    }
    var editingDates by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    var stopDates by remember { mutableStateOf<String?>(null) }
    // The leg being told, as the stops it runs between.
    var leg by remember { mutableStateOf<Pair<String, String>?>(null) }
    // Where the trip set out from or went back to, being picked: true for the start.
    var pickingEnd by remember { mutableStateOf<Boolean?>(null) }
    // The stops being put in order.
    var ordering by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val journey = LocalJourney.current
    // A visit is a journey from somewhere and back; a stay is where the user lived.
    val journeyed = !lived
    val startPlace = remember(trip, journey) { if (journeyed) journey.startOf(trip) else null }
    val endPlace = remember(trip, journey) { if (journeyed) journey.endOf(trip) else null }
    fun nameOf(id: String) = when (id) {
        com.marcusrosado.stamp.data.Leg.START -> startPlace?.name ?: "home"
        com.marcusrosado.stamp.data.Leg.END -> endPlace?.name ?: "home"
        else -> placeOf(id, visit, places)?.name ?: journey.place(id)?.name ?: "the next stop"
    }
    @Composable
    fun legRow(from: String, to: String, key: String, insertAt: Int? = null) {
        val l = trip.legBetween(from, to)
        LegLine(
            leg = l,
            stops = l?.steps.orEmpty().dropLast(1).map { st -> st.to?.let { journey.stopLabel(it, visit) } },
            question = if (to == com.marcusrosado.stamp.data.Leg.END && trip.end == null) "How did you get home?"
                else "How did you get to ${nameOf(to)}?",
            where = if (to == com.marcusrosado.stamp.data.Leg.END && trip.end == null) "home" else "to ${nameOf(to)}",
            lit = passed(key),
            onClick = { leg = from to to },
            onInsert = insertAt?.let { at -> { actions.onAddStopAt(at) } },
            insertLabel = "Add a stop before ${nameOf(to)}",
        )
    }
    // The stop a memory is being added to; "" is the visit as a whole.
    var adding by remember { mutableStateOf<String?>(null) }
    // The memory open full size, by id, and the one whose new stop is being picked.
    var viewing by remember { mutableStateOf<String?>(null) }
    var moving by remember { mutableStateOf<String?>(null) }
    val hero = trip.coverPhoto
    val loose = trip.memories.filter { it.place == null || it.place !in trip.cities }
    // Every memory in the order the timeline shows them, so a swipe in the viewer goes to the
    // one beside it on screen: the trip's own first, then each stop's.
    val inOrder = loose + stops.flatMap { s -> trip.memories.filter { it.place == s } }
    val undoable = LocalUndo.current != null
    var removing by remember { mutableStateOf<Memory?>(null) }
    val memoryMenu = MemoryMenu(
        cover = hero?.id,
        canMove = { m -> moveTargets(m, stops).isNotEmpty() },
        moveLabel = if (lived) "Move to another home" else "Move to another stop",
        onCover = { actions.onCover(it.id) },
        onMove = { moving = it.id },
        // Removing offers Undo; without one to offer, it asks first.
        onRemove = { if (undoable) actions.onRemoveMemory(it.id) else removing = it },
    )
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // The timeline is a window of its own, over the app's snackbar: it shows the same one.
        val undo = LocalUndo.current
        Box(Modifier.fillMaxSize()) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
          BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 600.dp
            val hinge = LocalHinge.current
            // The map, when shown, sits beside the timeline on a big screen, at the seam when it
            // is bent, and above it on a phone. The timeline keeps its scroll either way.
            val timeline: @Composable (Modifier) -> Unit = { m ->
              Box(m) {
                LazyColumn(
                    Modifier.fillMaxSize(),
                    state = list,
                    contentPadding = PaddingValues(bottom = 48.dp),
                ) {
                item(key = "hero") {
                    Hero(
                        country = country,
                        // A trip across borders names every place it went: "Germany → Austria → Italy".
                        where = trip.lands.map(landName).distinct().takeIf { it.size > 1 }?.joinToString("  →  ") ?: country.name,
                        // Living somewhere is not a numbered stay: it is where the user lives or lived.
                        title = trip.title(if (lived) (if (trip.now) "Living here" else "Lived here") else "Visit $number"),
                        // "Living here" needs no "Living here now" under it.
                        // A named home still says the user lives there.
                        dates = if (lived && trip.now && trip.date == null) "Living here".takeIf { trip.name.isNotBlank() }
                            else rangeLabel(trip.date, trip.until, trip.now),
                        photo = hero,
                        onBack = onDismiss,
                        onDates = { editingDates = true },
                        onName = { naming = true },
                        // Bent, the map is always beside the timeline, so there is nothing to toggle.
                        mapShown = if (map != null && LocalHinge.current == null) showMap else null,
                        // With the map shown it is the picture: the header shrinks to a title row.
                        compact = map != null && (showMap || LocalHinge.current != null),
                        menu = { tint -> TripMenu(actions, onRename = { naming = true }, onDates = { editingDates = true }, tint = tint) },
                        onMap = { showMap = !showMap },
                    )
                }
                item(key = "start") {
                    Node(
                        icon = { Icon(if (lived) Icons.Outlined.Home else Icons.Outlined.Flight, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        first = true,
                        last = false,
                        lit = passed("start"),
                    ) {
                        if (journeyed) {
                            PlaceLine(
                                label = "From ${startPlace?.name ?: "home"}",
                                hint = if (trip.start == null) "Home" else null,
                                onClick = { pickingEnd = true },
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            DateLine(
                                label = if (lived) trip.date?.let { "Moved here · ${it.label}" } ?: "When did you move here?"
                                    else trip.date?.let { "Arrived in ${country.name} · ${it.label}" } ?: "When did you get there?",
                                muted = trip.date == null,
                                onClick = { editingDates = true },
                                // A long label wraps beside the memory button rather than pushing it out.
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (loose.isEmpty()) {
                                Spacer(Modifier.width(8.dp))
                                Bubble(Icons.Outlined.AddAPhoto, "Add a memory") { adding = "" }
                            }
                        }
                        MemoryRow(loose, onOpen = { viewing = it.id }, onAdd = { adding = "" }, menu = memoryMenu)
                    }
                }
                photoStopsAt[0]?.takeIf { stops.isNotEmpty() }?.forEach { s ->
                    item(key = "photo-${s.city.id}") { PhotoStopRow(s, actions) }
                }
                if (journeyed && trip.cities.isNotEmpty()) {
                    val first = trip.cities.first()
                    item(key = "leg-start-$first") { legRow(com.marcusrosado.stamp.data.Leg.START, first, "leg-start-$first", insertAt = 0) }
                }
                stops.forEachIndexed { i, place ->
                    item(key = "stop-$place") {
                        val info = placeOf(place, visit, places)
                        // A home's dates are the ones the user gave: guessing a move-out from another
                        // home makes no sense, since two can be lived in at once.
                        val (from, to) = if (lived) (trip.arrived[place] to false) to (trip.left[place] to false) else trip.stopDates(place)
                        Node(
                            icon = { Text("${i + 1}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold) },
                            first = false,
                            last = false,
                            accent = true,
                            lit = passed("stop-$place"),
                            reached = cameTo("stop-$place"),
                        ) {
                            val days = trip.dayPlaces[place].orEmpty()
                            val bed = trip.bedOf(place)
                            val own = placeIdOf(place)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                // Pressed and held, a trip's stop lifts into the list that puts them in order.
                                val canOrder = !lived && trip.cities.size > 1
                                Column(
                                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).combinedClickable(
                                        onClick = { actions.onOpenPlace(place) },
                                        onLongClick = if (canOrder) ({ haptics.performHapticFeedback(HapticFeedbackType.LongPress); ordering = true }) else null,
                                    ),
                                ) {
                                    Text(
                                        info?.name ?: "Unknown place",
                                        style = MaterialTheme.typography.titleLarge,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    // "Tokyo, Tokyo" says nothing twice.
                                    NoteLine(info?.region?.takeIf { it != info.name }, visit.cityNotes[own])
                                }
                                // Where the user slept, once the stop has other places to choose from.
                                if (days.isNotEmpty()) BedButton(slept = bed == own, onClick = { actions.onSlept(place, own) })
                                // Homes keep the order they were moved into; only a trip's stops move.
                                if (canOrder) {
                                    IconButton(onClick = { ordering = true }, modifier = Modifier.size(40.dp)) {
                                        Icon(Icons.Filled.SwapVert, contentDescription = "Reorder stops", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            days.forEach { d ->
                                DayPlaceRow(
                                    name = placeOf(d, visit, places)?.name ?: journey.place(d)?.name ?: "Unknown place",
                                    slept = bed == d,
                                    onSlept = { actions.onSlept(place, d) },
                                    onOpen = { actions.onOpenPlace(d) },
                                    onRemove = { actions.onRemoveDayPlace(place, d) },
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            val kept = trip.memories.filter { it.place == place }
                            // The dates, and beside them what the stop can still take, so a stop
                            // with nothing more said is three short lines. The buttons wrap below
                            // the dates when there is no room, 12 dp apart so their touch areas
                            // never overlap, and stay clear of the track down the right edge.
                            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                            androidx.compose.foundation.layout.FlowRow(
                                Modifier.padding(end = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                StopDatesPill(from, to, onClick = { stopDates = place })
                                if (kept.isEmpty()) Bubble(Icons.Outlined.AddAPhoto, "Add a memory") { adding = place }
                                if (!lived) Bubble(Icons.Filled.SubdirectoryArrowRight, "Add a day trip") { actions.onAddDayPlace(place) }
                            }
                            MemoryRow(kept, onOpen = { viewing = it.id }, onAdd = { adding = place }, menu = memoryMenu)
                        }
                    }
                    photoStopsAt[i + 1]?.forEach { s ->
                        item(key = "photo-${s.city.id}") { PhotoStopRow(s, actions) }
                    }
                    if (!lived) stops.getOrNull(i + 1)?.let { next ->
                        item(key = "leg-$place-$next") { legRow(place, next, "leg-$place-$next", insertAt = i + 1) }
                    }
                }
                if (stops.isEmpty()) photoStopsAt[0]?.forEach { s ->
                    item(key = "photo-${s.city.id}") { PhotoStopRow(s, actions) }
                }
                item(key = "add-stop") {
                    Node(
                        icon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        first = false,
                        last = false,
                        faint = true,
                        lit = passed("add-stop"),
                        reached = cameTo("add-stop"),
                    ) {
                        TextButton(onClick = actions.onAddStop) {
                            Text(
                                when {
                                    lived -> if (trip.cities.isEmpty()) "Add where you lived" else "Add another home"
                                    trip.cities.isEmpty() -> "Add the first city"
                                    else -> "Add a stop"
                                },
                            )
                        }
                    }
                }
                if (journeyed && trip.cities.isNotEmpty()) {
                    val last = trip.cities.last()
                    item(key = "leg-$last-end") { legRow(last, com.marcusrosado.stamp.data.Leg.END, "leg-$last-end") }
                }
                item(key = "end") {
                    Node(
                        icon = { Icon(Icons.Outlined.Home, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        first = false,
                        last = true,
                        reached = cameTo("end"),
                    ) {
                        if (journeyed) {
                            PlaceLine(
                                label = "Back to ${endPlace?.name ?: "home"}",
                                hint = if (trip.end == null) "Home" else null,
                                onClick = { pickingEnd = false },
                            )
                        }
                        DateLine(
                            label = when {
                                trip.now -> "Still here"
                                trip.until != null -> (if (lived) "Moved away · " else "Got back · ") + trip.until.label
                                else -> if (lived) "When did you move away?" else "When did you get home?"
                            },
                            muted = trip.until == null && !trip.now,
                            onClick = { editingDates = true },
                        )
                    }
                }
                }
                // Its own track down the edge, one dot per stop: the marker steps to a stop once it
                // crosses the upper third of the list, and a tap on a dot scrolls there.
                val scope = androidx.compose.runtime.rememberCoroutineScope()
                StopTrack(
                    count = order.size,
                    reached = reachedAt.coerceAtLeast(0),
                    onJump = { i ->
                        // Found by key: legs and rows come and go around the stops.
                        val item = itemKeys.indexOf(order[i]).coerceAtLeast(0)
                        scope.launch { list.animateScrollToItem(item) }
                    },
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).fillMaxHeight(0.72f).width(28.dp),
                )
              }
            }
            val m = map
            if (wide) {
                // One layout on a big screen: the map's pane slides open and shut beside the
                // timeline, and bent it always holds the map, so the list never crosses the fold
                // and never rebuilds.
                val mapOn = m != null && (showMap || hinge != null)
                Split(
                    hinge, flatFirst = if (mapOn) maxWidth * 0.5f else 0.dp,
                    first = { if (mapOn) m?.invoke(Modifier.fillMaxSize(), at) },
                    // Beside the map the compact header sits at the top of the screen: clear the status bar.
                    second = { timeline(Modifier.fillMaxSize().then(if (mapOn) Modifier.statusBarsPadding() else Modifier)) },
                )
            } else if (showMap && m != null) {
                Column(Modifier.fillMaxSize()) {
                    m(Modifier.fillMaxWidth().weight(2f), at)
                    timeline(Modifier.fillMaxWidth().weight(3f))
                }
            } else {
                timeline(Modifier.fillMaxSize())
            }
          }
        }
        undo?.let { UndoHost(it, aboveBar = 0.dp) }
        }
        if (naming) {
            NameDialog(
                trip.name,
                title = if (lived) "Name this stay" else "Name this trip",
                onDone = { actions.onRename(it); naming = false },
                onDismiss = { naming = false },
            )
        }
        if (editingDates) {
            val done: (Trip) -> Unit = { actions.onDates(it); editingDates = false }
            if (lived) {
                StayDialog(trip, onDone = done, onDismiss = { editingDates = false })
            } else {
                RangeDialog(
                    "When was it?", "Got there", "Got home", trip.date, trip.until,
                    onDone = { from, to -> done(trip.copy(date = from, until = to)) },
                    onDismiss = { editingDates = false },
                )
            }
        }
        stopDates?.let { place ->
            val (from, to) = if (lived) (trip.arrived[place] to false) to (trip.left[place] to false) else trip.stopDates(place)
            RangeDialog(
                placeOf(place, visit, places)?.name ?: "This stop", "Arrived", "Left",
                trip.arrived[place], trip.left[place],
                guessFrom = from.first.takeIf { from.second },
                guessTo = to.first.takeIf { to.second },
                onDone = { a, l -> actions.onStopDates(place, a, l); stopDates = null },
                onDismiss = { stopDates = null },
            )
        }
        leg?.let { (from, to) ->
            LegEditor(
                trip, visit, from, to,
                onDone = { steps, around -> actions.onLeg(from, to, steps, around); leg = null },
                onDismiss = { leg = null },
            )
        }
        if (ordering) {
            // The stops as they were when the dialog opened: the order it hands back indexes
            // into these, whatever a scan does to the trip meanwhile.
            val cities = remember { trip.cities }
            StopOrderDialog(
                names = cities.map { placeOf(it, visit, places)?.name ?: journey.place(it)?.name ?: "Unknown place" },
                onDone = { order -> actions.onStopOrder(order.map { cities[it] }); ordering = false },
                onDismiss = { ordering = false },
            )
        }
        pickingEnd?.let { start ->
            TripEndPicker(
                title = if (start) "Where did you set out from?" else "Where did you go back to?",
                current = if (start) trip.start else trip.end,
                home = (if (start) journey.homeFor(trip) else journey.homeAtEnd(trip))
                    ?.let { placeOf(it.place, it.visit, places)?.name },
                suggestions = remember(trip, journey, start) { tripEndSuggestions(trip, journey, start) },
                places = places,
                onPick = { id -> if (start) actions.onStart(id) else actions.onEnd(id); pickingEnd = null },
                onDismiss = { pickingEnd = null },
            )
        }
        adding?.let { place ->
            val stop = place.ifEmpty { null }
            val (from, to) = if (stop != null) trip.stopDates(stop) else (trip.date to false) to (trip.until to false)
            AddMemorySheet(
                where = stop?.let { placeOf(it, visit, places)?.name } ?: country.name,
                window = window(from.first ?: trip.date, to.first ?: trip.until ?: from.first ?: trip.date),
                near = stop?.let { placeOf(it, visit, places) }?.let { it.lat to it.lon },
                already = trip.memories.mapNotNull { it.media }.toSet(),
                onAdd = { list -> actions.onAddMemories(list.map { it.copy(place = stop) }) },
                onDismiss = { adding = null },
            )
        }
        viewing?.let { id ->
            // Gone meanwhile, by an undo or a scan: close rather than open on another memory.
            if (inOrder.none { it.id == id }) { viewing = null; return@let }
            MemoryViewer(
                memories = inOrder,
                startId = id,
                onSave = { actions.onUpdateMemory(it) },
                onRemove = { actions.onRemoveMemory(it.id) },
                onDismiss = { viewing = null },
            )
        }
        moving?.let { id ->
            val m = trip.memories.firstOrNull { it.id == id }
            if (m == null) { moving = null; return@let }
            MoveMemoryDialog(
                targets = moveTargets(m, stops),
                stopName = ::nameOf,
                stopNumber = { stops.indexOf(it) + 1 },
                whole = if (lived) "The whole stay" else "The whole trip",
                // The same icon as the timeline's start, where the whole trip's memories sit.
                wholeIcon = if (lived) Icons.Outlined.Home else Icons.Outlined.Flight,
                onPick = { stop -> actions.onMoveMemory(id, stop); moving = null },
                onDismiss = { moving = null },
            )
        }
        removing?.let { m ->
            LossDialog(
                memoryLoss(m),
                onConfirm = { removing = null; actions.onRemoveMemory(m.id) },
                onDismiss = { removing = null },
            )
        }
    }
}

@Composable
private fun Hero(
    country: Country,
    where: String,
    title: String,
    dates: String?,
    photo: Memory?,
    onBack: () -> Unit,
    onDates: () -> Unit,
    onName: () -> Unit,
    /** Whether the map shows beside the timeline; null when there is no map to show. */
    mapShown: Boolean? = null,
    onMap: () -> Unit = {},
    compact: Boolean = false,
    /** The trip's menu button, in the colour it should take over the header. */
    menu: @Composable (tint: Color) -> Unit = {},
) {
    val accent = MaterialTheme.colorScheme.primary
    if (compact) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
            HeroTitles(where, title, dates, onDates, onName, big = false, modifier = Modifier.weight(1f).padding(start = 4.dp))
            if (mapShown != null) MapButton(mapShown, onMap)
            menu(MaterialTheme.colorScheme.onSurface)
        }
        return
    }
    Box(Modifier.fillMaxWidth().height(260.dp)) {
        if (photo?.media != null) {
            MediaImage(Uri.parse(photo.media), video = false, px = 1080, modifier = Modifier.fillMaxSize())
        } else {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(accent.copy(alpha = 0.55f), MaterialTheme.colorScheme.surface)),
                ),
            ) {
                Text(
                    country.flag,
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = MaterialTheme.typography.displayLarge.fontSize * 2),
                    modifier = Modifier.align(Alignment.CenterEnd).padding(end = 24.dp),
                )
            }
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Transparent, MaterialTheme.colorScheme.surface)),
            ),
        )
        IconButton(onClick = onBack, modifier = Modifier.statusBarsPadding().padding(8.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
        Row(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (mapShown != null) MapButton(mapShown, onMap)
            menu(Color.White)
        }
        HeroTitles(where, title, dates, onDates, onName, big = true, modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 24.dp, vertical = 12.dp))
    }
}

/** Where the trip went, its name and its dates; the name and the dates open their dialogs. */
@Composable
private fun HeroTitles(where: String, title: String, dates: String?, onDates: () -> Unit, onName: () -> Unit, big: Boolean, modifier: Modifier) {
    Column(modifier) {
        Text(where, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(
            Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "Rename", onClick = onName),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                title,
                style = if (big) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(if (big) 20.dp else 18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            dates ?: "Add dates",
            style = if (big) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium,
            color = if (dates == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onDates).padding(vertical = if (big) 4.dp else 0.dp),
        )
    }
}

/** What can be done with a whole trip, behind one button in its header. */
@Composable
private fun TripMenu(actions: TimelineActions, onRename: () -> Unit, onDates: () -> Unit, tint: Color) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "Trip options", tint = tint) }
        androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            androidx.compose.material3.DropdownMenuItem(text = { Text("Rename") }, onClick = { open = false; onRename() })
            androidx.compose.material3.DropdownMenuItem(text = { Text("Change dates") }, onClick = { open = false; onDates() })
            actions.onDuplicate?.let { dup ->
                androidx.compose.material3.DropdownMenuItem(text = { Text("Duplicate") }, onClick = { open = false; dup() })
            }
            actions.onDelete?.let { del ->
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                    onClick = { open = false; del() },
                )
            }
        }
    }
}

@Composable
private fun MapButton(shown: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FilledTonalButton(onClick = onClick, modifier = modifier) {
        Icon(Icons.Outlined.Map, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (shown) "Hide map" else "Map")
    }
}

/** One step of the journey: a node on a vertical line, with its content beside it. */
@Composable
private fun Node(
    icon: @Composable () -> Unit,
    first: Boolean,
    last: Boolean,
    accent: Boolean = false,
    faint: Boolean = false,
    /** The journey has passed this node: the line on to the next one takes the accent. */
    lit: Boolean = false,
    /** The journey has come this far: the line in from above takes the accent down to the node. */
    reached: Boolean = lit,
    content: @Composable () -> Unit,
) {
    val line = MaterialTheme.colorScheme.outlineVariant
    // The accent draws on downward as the journey reaches the node and passes it, in step
    // with the legs between, so it reads as one line from the start to where the user is.
    val spec = TRACK_DRAW
    val inDrawn by androidx.compose.animation.core.animateFloatAsState(if (reached) 1f else 0f, spec, label = "in")
    val outDrawn by androidx.compose.animation.core.animateFloatAsState(if (lit) 1f else 0f, spec, label = "out")
    val primary = MaterialTheme.colorScheme.primary
    val dot = if (accent) 32.dp else 28.dp
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(start = 20.dp, end = 16.dp)) {
        Box(
            Modifier.width(40.dp).fillMaxHeight().drawBehind {
                val x = size.width / 2
                val center = 8.dp.toPx() + dot.toPx() / 2
                val top = if (first) center else 0f
                val bottom = if (last) center else size.height
                drawLine(line, Offset(x, top), Offset(x, bottom), strokeWidth = 2.dp.toPx())
                if (!first && inDrawn > 0f) drawLine(primary, Offset(x, 0f), Offset(x, center * inDrawn), strokeWidth = 3.dp.toPx())
                if (!last && outDrawn > 0f) drawLine(primary, Offset(x, center), Offset(x, center + (size.height - center) * outDrawn), strokeWidth = 3.dp.toPx())
            },
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                Modifier
                    .padding(top = 8.dp)
                    .size(dot)
                    .clip(CircleShape)
                    .background(if (accent) primary else MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(2.dp, if (faint) line else MaterialTheme.colorScheme.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides
                        if (accent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                ) { icon() }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(top = 8.dp, bottom = 14.dp)) { content() }
    }
}

@Composable
private fun DateLine(label: String, muted: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        label,
        style = MaterialTheme.typography.titleMedium,
        color = if (muted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
    )
}

/** A place gone to from a stop on its dates, with a bed to say the user slept there instead. */
@Composable
private fun DayPlaceRow(name: String, slept: Boolean, onSlept: () -> Unit, onOpen: () -> Unit, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(onClick = onOpen).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Filled.SubdirectoryArrowRight, contentDescription = null,
                tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(8.dp))
            Text(
                if (slept) "Slept here" else "Day trip",
                style = MaterialTheme.typography.labelSmall,
                color = if (slept) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        BedButton(slept = slept, onClick = onSlept)
        IconButton(onClick = onRemove, modifier = Modifier.size(36.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Remove $name", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Says this is where the user slept: filled when it is, a quiet outline to move the bed here. */
@Composable
private fun BedButton(slept: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(36.dp)) {
        Icon(
            if (slept) Icons.Filled.Hotel else Icons.Outlined.Hotel,
            contentDescription = if (slept) "Slept here" else "Slept here instead",
            tint = if (slept) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** A round icon button beside a stop's dates, for something the stop can still take. */
@Composable
private fun Bubble(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.size(40.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Where a trip set out from or went back to, with a quiet note when it is the home guessed. */
@Composable
private fun PlaceLine(label: String, hint: String?, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        if (hint != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                hint,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

/** The quiet line under a stop's name: its region, and the heart and stars when given. */
@Composable
private fun NoteLine(region: String?, note: Note?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (region != null) {
            Text(region, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (note?.loved == true) {
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Filled.Favorite, contentDescription = "Loved", tint = LoveRed, modifier = Modifier.size(14.dp))
        }
        if ((note?.rating ?: 0) > 0) {
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Filled.Star, contentDescription = null, tint = StarGold, modifier = Modifier.size(14.dp))
            Text("${note!!.rating}", style = MaterialTheme.typography.labelMedium, color = StarGold)
        }
    }
}

/** "3 Jan → 9 Jan", guessed parts in italics, or a nudge to add dates. */
@Composable
private fun StopDatesPill(from: Pair<PartialDate?, Boolean>, to: Pair<PartialDate?, Boolean>, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (from.first == null && to.first == null) {
                Text("Add dates", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            } else {
                DatePart(from.first, from.second)
                Text("  →  ", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                DatePart(to.first, to.second)
            }
        }
    }
}

@Composable
private fun DatePart(d: PartialDate?, guessed: Boolean) {
    Text(
        d?.label ?: "?",
        style = MaterialTheme.typography.labelLarge,
        fontStyle = if (guessed) FontStyle.Italic else FontStyle.Normal,
        color = if (guessed || d == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
    )
}

/** A memory as a place shows it, with the trip it was kept on, or null when kept for the place itself. */
class ShownMemory(val memory: Memory, val tripId: String?)

/**
 * The memories of a place, from every trip there and kept for the place itself: a row of tiles
 * with one to add more, or a button to add the first. New ones are kept for the place.
 */
@Composable
fun PlaceMemories(
    where: String,
    memories: List<ShownMemory>,
    /** The trips that went there, whose dates find photos to suggest. */
    trips: List<Trip>,
    /** Where the place is; null for a whole country, which offers the gallery and writing only. */
    near: Pair<Double, Double>?,
    onAdd: (List<Memory>) -> Unit,
    onUpdate: (ShownMemory, Memory) -> Unit,
    onRemove: (ShownMemory) -> Unit,
) {
    var adding by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<String?>(null) }
    if (memories.isEmpty()) {
        TextButton(onClick = { adding = true }, contentPadding = PaddingValues(horizontal = 4.dp)) {
            Icon(Icons.Outlined.AddAPhoto, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Add a memory")
        }
    } else {
        Column {
            Text("Memories", fontWeight = FontWeight.Medium)
            MemoryRow(memories.map { it.memory }, onOpen = { viewing = it.id }, onAdd = { adding = true })
        }
    }
    if (adding) {
        val dated = trips.filter { it.date != null || it.until != null }
        // A whole country has no point to keep suggestions near, so it offers the gallery only.
        val win = if (near == null) null else window(
            dated.mapNotNull { it.date ?: it.until }.minOrNull(),
            dated.mapNotNull { it.until ?: it.date }.maxOrNull(),
        )
        AddMemorySheet(
            where = where,
            window = win,
            near = near,
            already = memories.mapNotNull { it.memory.media }.toSet(),
            onAdd = onAdd,
            onDismiss = { adding = false },
        )
    }
    viewing?.let { id ->
        if (memories.none { it.memory.id == id }) { viewing = null; return@let }
        fun shown(m: Memory) = memories.firstOrNull { it.memory.id == m.id }
        MemoryViewer(
            memories = memories.map { it.memory },
            startId = id,
            onSave = { m -> shown(m)?.let { onUpdate(it, m) } },
            onRemove = { m -> shown(m)?.let(onRemove) },
            onDismiss = { viewing = null },
        )
    }
}

/** What a long press on one of a trip's memories offers. */
private class MemoryMenu(
    /** The memory the trip's header shows now. */
    val cover: String?,
    val canMove: (Memory) -> Boolean,
    val moveLabel: String,
    val onCover: (Memory) -> Unit,
    val onMove: (Memory) -> Unit,
    val onRemove: (Memory) -> Unit,
)

/**
 * Where a memory can move: the trip as a whole (null) unless it is there already, then every
 * stop but its own.
 */
private fun moveTargets(m: Memory, stops: List<String>): List<String?> {
    val here = m.place?.takeIf { it in stops }
    return (if (here != null) listOf<String?>(null) else emptyList()) + stops.filter { it != here }
}

/** What removing a memory takes, asked only where no Undo can be offered. */
private fun memoryLoss(m: Memory) = Loss(
    "Remove this memory?",
    when {
        m.media == null -> "What you wrote goes with it."
        else -> "The ${if (m.video) "video" else "photo"} stays in your gallery" +
            if (m.text.isNotBlank()) "; its note goes." else "."
    },
    "Remove",
)

/** Picks the stop a memory moves to, or the trip as a whole. A tap moves it. */
@Composable
private fun MoveMemoryDialog(
    targets: List<String?>,
    stopName: (String) -> String,
    stopNumber: (String) -> Int,
    whole: String,
    wholeIcon: androidx.compose.ui.graphics.vector.ImageVector,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    SeamAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to") },
        text = {
            Column {
                for (t in targets) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onPick(t) }.padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                            if (t == null) {
                                Icon(wholeIcon, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                            } else {
                                Text("${stopNumber(t)}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        Text(if (t == null) whole else stopName(t), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** A stop's photos, videos and moments in a row, ending with a tile that adds another. */
@Composable
private fun MemoryRow(memories: List<Memory>, onOpen: (Memory) -> Unit, onAdd: () -> Unit, menu: MemoryMenu? = null) {
    // With nothing kept yet, the memory button beside the dates asks instead of an empty tile.
    if (memories.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    // A plain scrolling row, not a lazy one: the timeline row around it measures its height.
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (m in memories) androidx.compose.runtime.key(m.id) { MemoryTile(m, onClick = { onOpen(m) }, menu = menu) }
        run {
            Box(
                Modifier
                    .size(TILE)
                    .clip(RoundedCornerShape(16.dp))
                    .border(1.5.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                    .clickable(onClick = onAdd),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Outlined.AddAPhoto, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(4.dp))
                    Text("Memory", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

private val TILE: Dp = 96.dp

@Composable
private fun MemoryTile(m: Memory, onClick: () -> Unit, menu: MemoryMenu? = null) {
    val shape = RoundedCornerShape(16.dp)
    val haptics = LocalHapticFeedback.current
    var open by remember { mutableStateOf(false) }
    // Pressed and held, a trip's memory opens what can be done with it, beside the tile.
    val press = Modifier.combinedClickable(
        onClick = onClick,
        onLongClickLabel = if (menu != null) "Memory options" else null,
        onLongClick = if (menu != null) ({ haptics.performHapticFeedback(HapticFeedbackType.LongPress); open = true }) else null,
    )
    // One box holds the tile and its menu, so the menu opens over the tile and the row's spacing
    // stays the same.
    Box {
        MemoryFace(m, shape, press)
        if (menu != null) {
            androidx.compose.material3.DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                if (m.isPhoto && menu.cover != m.id) {
                    androidx.compose.material3.DropdownMenuItem(text = { Text("Set as cover") }, onClick = { open = false; menu.onCover(m) })
                }
                if (menu.canMove(m)) {
                    androidx.compose.material3.DropdownMenuItem(text = { Text(menu.moveLabel) }, onClick = { open = false; menu.onMove(m) })
                }
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("Remove", color = MaterialTheme.colorScheme.error) },
                    onClick = { open = false; menu.onRemove(m) },
                )
            }
        }
    }
}

@Composable
private fun MemoryFace(m: Memory, shape: RoundedCornerShape, press: Modifier) {
    if (m.media == null) {
        Box(
            Modifier
                .widthIn(min = TILE, max = 200.dp)
                .height(TILE)
                .clip(shape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .then(press)
                .padding(12.dp),
        ) {
            Text(
                "“${m.text}”",
                style = MaterialTheme.typography.bodyMedium,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        return
    }
    Box(Modifier.size(TILE).clip(shape).then(press)) {
        MediaImage(Uri.parse(m.media), m.video, px = 288, modifier = Modifier.fillMaxSize())
        if (m.video) {
            Box(
                Modifier.align(Alignment.Center).size(32.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.PlayArrow, contentDescription = "Video", tint = Color.White) }
        }
        if (m.text.isNotEmpty()) {
            Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).size(20.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.EditNote, contentDescription = "Has a note", tint = Color.White, modifier = Modifier.size(14.dp))
            }
        }
    }
}

/** A photo or a video's first frame, cropped to fill. Grey while it loads or once it is gone. */
@Composable
fun MediaImage(uri: Uri, video: Boolean, px: Int, modifier: Modifier = Modifier, crop: Boolean = true) {
    val context = LocalContext.current
    val key = Thumbs.key(uri.toString(), video, px, crop)
    // A picture decoded before shows on this very frame, so scrolling back never flashes grey.
    // A new picture starts grey rather than showing the last one until it decodes.
    var bmp by remember(key) { mutableStateOf(Thumbs[key]) }
    androidx.compose.runtime.LaunchedEffect(key) {
        if (bmp != null) return@LaunchedEffect
        val decoded = if (crop) Memories.thumbnail(context, uri, video, px) else Memories.picture(context, uri, px)
        bmp = decoded?.asImageBitmap()?.also { Thumbs.put(key, it) }
    }
    Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
        bmp?.let {
            Image(
                it,
                contentDescription = null,
                contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Add photos and videos from this trip or the gallery, or write a moment. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddMemorySheet(
    where: String,
    window: Pair<Long, Long>?,
    near: Pair<Double, Double>?,
    already: Set<String>,
    onAdd: (List<Memory>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var writing by rememberSaveable { mutableStateOf(false) }
    var text by rememberSaveable { mutableStateOf("") }
    val chosen = remember { mutableStateListOf<Suggestion>() }
    // The scan's photo access, which also asks for media location (without it Android strips
    // GPS and far-off photos pass as nearby), plus videos. Any photo access is enough to start:
    // limited access on Android 14 or the scan's grant from onboarding both count.
    val perms = remember {
        if (Build.VERSION.SDK_INT >= 33) photoPermissions() + Manifest.permission.READ_MEDIA_VIDEO else photoPermissions()
    }
    fun granted() = photosGranted(perms.associateWith { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED })
    var allowed by remember { mutableStateOf(granted()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { allowed = granted() }
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris: List<Uri> ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        // Up to 30 items, three provider calls each: off the main thread.
        scope.launch {
            val picked = withContext(Dispatchers.IO) {
                uris.map { u ->
                    Memories.keep(context, u)
                    Memory("", media = u.toString(), video = Memories.isVideo(context, u), takenMs = Memories.takenMs(context, u))
                }
            }
            onAdd(picked)
            onDismiss()
        }
    }
    val suggestions by produceState<List<Suggestion>?>(null, allowed, window) {
        value = if (allowed && window != null) {
            Memories.suggest(context, window.first, window.second, near).filter { it.uri.toString() !in already }
        } else emptyList()
    }
    // A sheet from the bottom on a phone; on the big screen, flat or bent, a dialog kept off the
    // fold, decided by the screen so a bend never swaps one for the other.
    val big = androidx.compose.ui.platform.LocalConfiguration.current.smallestScreenWidthDp >= 600
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("A memory from $where", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            if (writing) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp),
                    placeholder = { Text("What happened here?") },
                )
                Spacer(Modifier.height(12.dp))
                Row {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { writing = false }) { Text("Back") }
                    FilledTonalButton(
                        onClick = {
                            onAdd(listOf(Memory("", text = text.trim(), takenMs = System.currentTimeMillis())))
                            onDismiss()
                        },
                        enabled = text.isNotBlank(),
                    ) { Text("Keep it") }
                }
                return@Column
            }
            when {
                window == null -> Unit
                !allowed -> OutlinedButton(onClick = { ask.launch(perms) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Show my photos from these days")
                }
                suggestions == null -> Text("Looking through your photos", color = MaterialTheme.colorScheme.onSurfaceVariant)
                suggestions!!.isEmpty() -> Text("No photos on this phone from these days", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> {
                    Text("From these days", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(suggestions!!, key = { it.uri.toString() }) { s ->
                            val on = s in chosen
                            Box(
                                Modifier
                                    .size(TILE)
                                    .clip(RoundedCornerShape(14.dp))
                                    .border(if (on) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                                    .clickable { if (on) chosen.remove(s) else chosen.add(s) },
                            ) {
                                MediaImage(s.uri, s.video, px = 288, modifier = Modifier.fillMaxSize())
                                if (s.video) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "Video", tint = Color.White, modifier = Modifier.align(Alignment.Center))
                                }
                            }
                        }
                    }
                    if (chosen.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        FilledTonalButton(
                            onClick = {
                                onAdd(chosen.map { Memory("", media = it.uri.toString(), video = it.video, takenMs = it.takenMs) })
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(if (chosen.size == 1) "Add 1 photo" else "Add ${chosen.size}") }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                BigChoice(Icons.Outlined.PhotoLibrary, "Gallery", Modifier.weight(1f)) {
                    pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                }
                BigChoice(Icons.Outlined.EditNote, "Write a moment", Modifier.weight(1f)) { writing = true }
            }
        }
    }
    // Writing a moment is a step of its own: back returns to the choices, not out of the sheet.
    if (big) {
        SeamDialog(onDismissRequest = { if (writing) writing = false else onDismiss() }) {
            Surface(
                Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column(Modifier.padding(top = 24.dp).verticalScroll(rememberScrollState())) { body() }
            }
        }
    } else {
        // The sheet has slid away by the time it asks to be dismissed, so a step back must never
        // reach it: it would stay open unseen and swallow the next tap. Back is taken here first,
        // and the sheet does not slide away from words not kept yet.
        val keepsWords by rememberUpdatedState(writing && text.isNotBlank())
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = androidx.compose.material3.rememberModalBottomSheetState(
                confirmValueChange = { it != androidx.compose.material3.SheetValue.Hidden || !keepsWords },
            ),
            properties = androidx.compose.material3.ModalBottomSheetProperties(shouldDismissOnBackPress = !writing),
        ) {
            androidx.activity.compose.BackHandler(enabled = writing) { writing = false }
            body()
        }
    }
}

@Composable
private fun BigChoice(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest, modifier = modifier) {
        Column(Modifier.padding(vertical = 20.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
            Spacer(Modifier.height(8.dp))
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/**
 * Memories full size, one at a time, swiped through in the order the timeline shows them: a
 * photo pinches to zoom, a video's frame has a play button that opens the phone's own player,
 * and each has its note. Notes are kept as they are typed and saved when the viewer closes.
 */
@Composable
private fun MemoryViewer(
    memories: List<Memory>,
    startId: String,
    onSave: (Memory) -> Unit,
    onRemove: (Memory) -> Unit,
    onDismiss: () -> Unit,
) {
    if (memories.isEmpty()) {
        androidx.compose.runtime.LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val undoable = LocalUndo.current != null
    val context = LocalContext.current
    val pager = androidx.compose.foundation.pager.rememberPagerState(
        initialPage = memories.indexOfFirst { it.id == startId }.coerceAtLeast(0),
    ) { memories.size }
    // What has been typed into each note, by memory id; untouched notes are not in here.
    val notes = remember { androidx.compose.runtime.mutableStateMapOf<String, String>() }
    var removing by remember { mutableStateOf<Memory?>(null) }
    val current = memories[pager.currentPage.coerceIn(0, memories.lastIndex)]
    // Saves every note that changed, then takes [gone] away, if any, and closes. A written
    // moment emptied of its words is gone too, not an empty tile.
    fun finish(gone: Memory? = null) {
        for ((id, typed) in notes) {
            val m = memories.firstOrNull { it.id == id } ?: continue
            if (m.id == gone?.id) continue
            when {
                m.media == null && typed.isBlank() -> onRemove(m)
                typed.trim() != m.text -> onSave(m.copy(text = typed.trim()))
            }
        }
        gone?.let(onRemove)
        onDismiss()
    }
    removing?.let { m ->
        LossDialog(memoryLoss(m), onConfirm = { removing = null; finish(gone = m) }, onDismiss = { removing = null })
    }
    SeamDialog(onDismissRequest = { finish() }) {
        Surface(Modifier.fillMaxWidth(0.94f).widthIn(max = 640.dp), shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column {
                androidx.compose.foundation.pager.HorizontalPager(
                    state = pager,
                    key = { memories[it].id },
                    verticalAlignment = Alignment.Top,
                ) { page ->
                    val m = memories[page]
                    val text = notes[m.id] ?: m.text
                    Column {
                        // Every page is the same height, a square and the lines under it, so the
                        // dialog keeps its size while it is swiped.
                        Box(Modifier.fillMaxWidth().aspectRatio(1f)) {
                            when {
                                m.media == null -> WrittenMoment(text, onText = { notes[m.id] = it })
                                m.video -> Box(Modifier.fillMaxSize().clickable { Memories.play(context, Uri.parse(m.media)) }) {
                                    MediaImage(Uri.parse(m.media), video = true, px = VIEWER_PX, modifier = Modifier.fillMaxSize())
                                    Box(
                                        Modifier.align(Alignment.Center).size(64.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                                        contentAlignment = Alignment.Center,
                                    ) { Icon(Icons.Filled.PlayArrow, contentDescription = "Play", tint = Color.White, modifier = Modifier.size(36.dp)) }
                                }
                                else -> ZoomablePhoto(Uri.parse(m.media), shown = pager.settledPage == page)
                            }
                        }
                        Column(Modifier.fillMaxWidth().heightIn(min = 104.dp).padding(start = 20.dp, end = 20.dp, top = 20.dp)) {
                            if (m.takenMs > 0) {
                                Text(date(m.takenMs), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.height(8.dp))
                            }
                            // A written moment is edited in its square; a photo or video's note here.
                            if (m.media != null) {
                                OutlinedTextField(
                                    value = text,
                                    onValueChange = { notes[m.id] = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    placeholder = { Text("Add a note") },
                                )
                            }
                        }
                    }
                }
                Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { if (undoable) finish(gone = current) else removing = current }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Remove memory")
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (memories.size in 2..MAX_DOTS) PageDots(memories.size, pager.currentPage)
                    }
                    TextButton(onClick = { finish() }) { Text("Done") }
                }
            }
        }
    }
}

/**
 * How large a photo is decoded for the viewer, on its longer side, as before it could zoom: a
 * larger one would decode many photos at full size, tens of megabytes for each page swiped past.
 */
private const val VIEWER_PX = 1600

/** Past this many memories a row of dots says nothing; the swipe still works. */
private const val MAX_DOTS = 12

/** As close as a photo zooms in. */
private const val MAX_ZOOM = 5f

/** Which page of the viewer shows, as a row of dots. */
@Composable
private fun PageDots(count: Int, at: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            Box(
                Modifier.size(if (i == at) 8.dp else 6.dp).clip(CircleShape)
                    .background(if (i == at) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
            )
        }
    }
}

/** A written moment, large in its square, edited where it is read. */
@Composable
private fun WrittenMoment(text: String, onText: (String) -> Unit) {
    val style = MaterialTheme.typography.headlineSmall.copy(fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.onSecondaryContainer)
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.secondaryContainer).padding(24.dp)) {
        androidx.compose.foundation.text.BasicTextField(
            value = text,
            onValueChange = onText,
            textStyle = style,
            cursorBrush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxSize(),
            decorationBox = { inner ->
                if (text.isEmpty()) Text("What happened here?", style = style.copy(color = style.color.copy(alpha = 0.5f)))
                inner()
            },
        )
    }
}

/**
 * A photo that pinches to zoom and, zoomed in, pans with one finger. At its normal size a
 * one-finger swipe is left to the pager, so the next memory is a swipe away; once zoomed, the
 * photo keeps the finger until it is pinched back out. Off screen it goes back to its normal size.
 */
@Composable
private fun ZoomablePhoto(uri: Uri, shown: Boolean) {
    var scale by remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    androidx.compose.runtime.LaunchedEffect(shown) { if (!shown) { scale = 1f; offset = Offset.Zero } }
    Box(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(Unit) {
                // The photo may not be pulled past its edges: at most half of what zoom added.
                fun bounded(o: Offset, s: Float): Offset {
                    val x = size.width * (s - 1) / 2
                    val y = size.height * (s - 1) / 2
                    return Offset(o.x.coerceIn(-x, x), o.y.coerceIn(-y, y))
                }
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed }
                        if (fingers > 1 || scale > 1f) {
                            // Read on every move: a fold or an unfold resizes the viewer mid-use.
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val centroid = event.calculateCentroid(useCurrent = true)
                            val next = (scale * zoom).coerceIn(1f, MAX_ZOOM)
                            val z = next / scale
                            // The point between the fingers stays under them as the photo grows.
                            val at = if (centroid == Offset.Unspecified) center else centroid
                            offset = bounded((at - center) * (1 - z) + offset * z + pan, next)
                            scale = next
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    // Pinched almost all the way out is all the way out.
                    if (scale < 1.05f) { scale = 1f; offset = Offset.Zero }
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = offset.x
                translationY = offset.y
            },
    ) {
        MediaImage(uri, video = false, px = VIEWER_PX, modifier = Modifier.fillMaxSize(), crop = false)
    }
}

/**
 * A start and an end, each picked as loosely as remembered or cleared, with guesses shown in
 * italics. The end may not come before the start.
 */
@Composable
private fun RangeDialog(
    title: String,
    fromLabel: String,
    toLabel: String,
    from: PartialDate?,
    to: PartialDate?,
    guessFrom: PartialDate? = null,
    guessTo: PartialDate? = null,
    onDone: (PartialDate?, PartialDate?) -> Unit,
    onDismiss: () -> Unit,
) {
    var a by remember { mutableStateOf(from) }
    var b by remember { mutableStateOf(to) }
    var editing by remember { mutableStateOf<Int?>(null) }
    SeamAlertDialog(
        onDismissRequest = onDismiss,
        outsideCloses = a == from && b == to,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                DateRow(fromLabel, a, guessFrom, onEdit = { editing = 0 }, onClear = { a = null })
                DateRow(toLabel, b, guessTo, onEdit = { editing = 1 }, onClear = { b = null })
            }
        },
        confirmButton = {
            val start = a
            val end = b
            val backwards = start != null && end != null && end.endsBefore(start)
            TextButton(onClick = { onDone(a, b) }, enabled = !backwards) {
                Text(if (backwards) "$toLabel is before $fromLabel" else "Done")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    editing?.let { which ->
        DateDialog(
            initial = if (which == 0) a ?: guessFrom else b ?: guessTo ?: a ?: guessFrom,
            onDone = { if (which == 0) a = it else b = it; editing = null },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun DateRow(label: String, value: PartialDate?, guess: PartialDate?, onEdit: () -> Unit, onClear: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onEdit).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, modifier = Modifier.width(80.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value?.label ?: guess?.let { "${it.label}, guessed" } ?: "Add",
            modifier = Modifier.weight(1f),
            fontStyle = if (value == null && guess != null) FontStyle.Italic else FontStyle.Normal,
            color = if (value == null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
        if (value != null) {
            TextButton(onClick = onClear) { Text("Clear") }
        }
    }
}

/** Names a trip; an empty name gives it back its number. */
@Composable
private fun NameDialog(name: String, title: String, onDone: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(name, androidx.compose.ui.text.TextRange(name.length))) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    // The field lives in the dialog's own window, which may not be attached on the first frame.
    androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    SeamAlertDialog(
        onDismissRequest = onDismiss,
        outsideCloses = text.text == name,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
                    imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                ),
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone(text.text) }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = { onDone(text.text) }) { Text("Done") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** "3 Jan 2025 to 20 Jan 2025", "From 3 Jan 2025", or null. */
fun rangeLabel(from: PartialDate?, to: PartialDate?, now: Boolean = false): String? = when {
    now -> from?.let { "Since ${it.label}" } ?: "Living here now"
    from != null && to != null -> "${from.label} to ${to.label}"
    from != null -> from.label
    to != null -> "Until ${to.label}"
    else -> null
}

/**
 * The towns the user's photos and imported places show during [trip] that it does not stop at:
 * the places seen in the trip's dates from the photo scan or a Timeline import, and where its
 * own photos were taken. Only towns in the trip's countries count, and nothing near home. A
 * trip with no dates, or dates as loose as a whole year, has too wide a window to tell.
 */
private fun photoStopsOf(
    context: android.content.Context,
    trip: Trip,
    visit: Visit,
    places: Places,
    seen: List<com.marcusrosado.stamp.data.SeenPoint>,
    alpha2: String,
    journey: Journey,
    /** Where each of the trip's own photos was taken, by its uri, kept between runs. */
    spots: MutableMap<String, Pair<Double, Double>>,
): List<PhotoStop> {
    val span = photoWindow(trip) ?: return emptyList()
    val points = seen.filter { it.from != com.marcusrosado.stamp.data.SeenFrom.Hourly && it.ms in span.first..span.second }.toMutableList()
    // The trip's own photos say where they were taken too, read from the phone once each.
    for (m in trip.memories) {
        val uri = m.media ?: continue
        if (!m.isPhoto || m.takenMs <= 0) continue
        val at = spots[uri] ?: runCatching { com.marcusrosado.stamp.scan.Memories.location(context, android.net.Uri.parse(uri)) }.getOrNull()
            ?.also { spots[uri] = it } ?: continue
        points += com.marcusrosado.stamp.data.SeenPoint(m.takenMs, at.first, at.second, com.marcusrosado.stamp.data.SeenFrom.Photo)
    }
    if (points.isEmpty()) return emptyList()
    // A photo the scan saw and the trip keeps is one place, as the heat map counts it: the same
    // 100 m square on the same day.
    val distinct = points.distinctBy { Triple(kotlin.math.floor(it.lat * 1000).toInt(), kotlin.math.floor(it.lon * 1000).toInt(), it.ms / DAY_MS) }
    val countries = (trip.places.mapNotNull { places.byId[placeIdOf(it)]?.country } + alpha2).filter { it.isNotEmpty() }.distinct()
    val towns = countries.flatMap { places.citiesIn(it) }
    val on = trip.places.map(::placeIdOf).toSet()
    val stops = trip.cities.map { s ->
        com.marcusrosado.stamp.data.PhotoStops.Stop(
            trip.placesAt(s).mapNotNull { placeOf(it, visit, places) }.map { it.lat to it.lon },
            // Midday of the day the user got there: a town passed on the way that morning still
            // goes before it.
            trip.arrived[s]?.let { window(it, it)?.first?.plus(26 * 3_600_000L) },
        )
    }
    return com.marcusrosado.stamp.data.PhotoStops.find(
        distinct, stops,
        cityAt = { lat, lon -> com.marcusrosado.stamp.data.PhotoStops.townOf(lat, lon, towns) },
        skip = { it.id in on || it.id in trip.notStops },
        avoid = listOfNotNull(journey.startOf(trip), journey.endOf(trip)).map { it.lat to it.lon },
    )
}

private const val DAY_MS = 86_400_000L

/**
 * When to look for a trip's photos: its dates, widened by the dates its stops and memories
 * give. A trip with only one end said looks up to two weeks past it, since its other end is
 * not known. Null with nothing to go by, or when the dates are too loose to tell one trip's
 * photos from another's.
 */
private fun photoWindow(trip: Trip): Pair<Long, Long>? {
    val stopDays = (trip.arrived.values + trip.left.values).mapNotNull { window(it, it) }
    val taken = trip.memories.map { it.takenMs }.filter { it > 0 }
    val known = listOfNotNull(window(trip.date, trip.until)) + stopDays + taken.map { it to it }
    if (known.isEmpty()) return null
    var from = known.minOf { it.first }
    var to = known.maxOf { it.second }
    if (trip.until == null && trip.date != null) to = maxOf(to, from + OPEN_END_MS)
    if (trip.date == null && trip.until != null) from = minOf(from, to - OPEN_END_MS)
    if (taken.isNotEmpty() && trip.date == null && trip.until == null) { from -= DAY_MS; to += DAY_MS }
    return (from to to).takeIf { it.second - it.first <= PHOTO_STOP_SPAN_MS }
}

private const val OPEN_END_MS = 14 * DAY_MS

/** A trip longer than this, or dated only by its year, could hold photos from anywhere. */
private const val PHOTO_STOP_SPAN_MS = 62 * DAY_MS

/**
 * The day [ms] fell on where a photo at longitude [lon] was taken. The town's own time zone is
 * not known, so its hour is worked out from the sun, 15 degrees an hour: close enough to put a
 * photo on the right day where this phone's zone, set somewhere else now, would not.
 */
private fun dayOf(ms: Long, lon: Double): PartialDate {
    val offset = java.time.ZoneOffset.ofHours(Math.round(lon / 15).toInt().coerceIn(-12, 14))
    val d = java.time.Instant.ofEpochMilli(ms).atOffset(offset).toLocalDate()
    return PartialDate(d.year, d.monthValue, d.dayOfMonth)
}

/**
 * A town the photos show between two stops, on the line where it would go: its name, the days
 * the photos were taken, and the buttons that add it or turn it down.
 */
@Composable
private fun PhotoStopRow(stop: PhotoStop, actions: TimelineActions) {
    val line = MaterialTheme.colorScheme.outlineVariant
    val first = dayOf(stop.firstMs, stop.city.lon)
    val last = dayOf(stop.lastMs, stop.city.lon).takeIf { it != first }
    // One tap acts; the row goes once the trip has changed.
    var done by remember(stop) { mutableStateOf(false) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp).drawBehind {
            val x = 20.dp.toPx()
            drawLine(line, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
        },
    ) {
        Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.size(28.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .border(2.dp, line, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            Modifier.weight(1f).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stop.city.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    rangeLabel(first, last).orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        TextButton(enabled = !done, onClick = { done = true; actions.onAddPhotoStop(stop.at, stop.city.id, first, last) }) { Text("Add") }
        IconButton(enabled = !done, onClick = { done = true; actions.onNotAStop(stop.city.id) }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.Close, contentDescription = "Not a stop", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The span of time a loose date range covers, in epoch ms, for finding photos from it. */
private fun window(from: PartialDate?, to: PartialDate?): Pair<Long, Long>? {
    // Either end is enough: a visit known only by when it ended still finds its photos.
    @Suppress("NAME_SHADOWING") val from = from ?: to ?: return null
    val zone = ZoneId.systemDefault()
    fun start(d: PartialDate) = LocalDate.of(d.year, d.month ?: 1, d.day ?: 1).atStartOfDay(zone).toInstant().toEpochMilli()
    fun end(d: PartialDate): Long {
        val last = when {
            d.month == null -> LocalDate.of(d.year, 12, 31)
            d.day == null -> YearMonth.of(d.year, d.month).atEndOfMonth()
            else -> LocalDate.of(d.year, d.month, d.day)
        }
        return last.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
    }
    val endDate = to ?: from
    // The trip's own time zone is unknown, so the window reaches 14 hours either way: a day in
    // Japan seen from a phone set to Copenhagen still holds every photo from that day.
    val slack = 14 * 3_600_000L
    return start(from) - slack to end(endDate).coerceAtLeast(start(from)) + slack
}

/** How the accent draws down the timeline's line, the same for its nodes and its legs. */
internal val TRACK_DRAW = androidx.compose.animation.core.tween<Float>(420, easing = androidx.compose.animation.core.FastOutSlowInEasing)

/** The timeline's nodes, by their list keys: the start, each stop and the way home. */
private fun isNode(key: Any): Boolean = key is String && (key == "start" || key == "end" || key.startsWith("stop-"))

/**
 * The journey at a glance: a short track with a dot per stop, evenly spaced, and a marker
 * that steps to the stop reached and eases between them. It follows stops, never the scroll.
 */
@Composable
private fun StopTrack(count: Int, reached: Int, onJump: (Int) -> Unit, modifier: Modifier) {
    val at by androidx.compose.animation.core.animateFloatAsState(
        reached.toFloat(),
        androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 300f),
        label = "marker",
    )
    val accent = MaterialTheme.colorScheme.primary
    val line = MaterialTheme.colorScheme.outlineVariant
    val ring = MaterialTheme.colorScheme.surface
    androidx.compose.foundation.Canvas(
        modifier.pointerInput(count) {
            detectTapGestures { p ->
                val step = size.height.toFloat() / (count - 1)
                onJump((p.y / step).roundToInt().coerceIn(0, count - 1))
            }
        },
    ) {
        val x = size.width / 2
        val step = size.height / (count - 1)
        drawLine(line, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, size.height), strokeWidth = 2.dp.toPx())
        drawLine(accent, androidx.compose.ui.geometry.Offset(x, 0f), androidx.compose.ui.geometry.Offset(x, at * step), strokeWidth = 3.dp.toPx())
        for (i in 0 until count) {
            val c = androidx.compose.ui.geometry.Offset(x, i * step)
            drawCircle(if (i <= reached) accent else line, radius = 4.dp.toPx(), center = c)
        }
        val m = androidx.compose.ui.geometry.Offset(x, at * step)
        drawCircle(accent.copy(alpha = 0.2f), radius = 12.dp.toPx(), center = m)
        drawCircle(accent, radius = 7.dp.toPx(), center = m)
        drawCircle(ring, radius = 3.dp.toPx(), center = m)
    }
}
