package com.marcusrosado.stamp.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.outlined.AddLocationAlt
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.marcusrosado.stamp.data.FoundStop
import com.marcusrosado.stamp.data.FoundTrip
import com.marcusrosado.stamp.data.PhotoEvidence
import com.marcusrosado.stamp.data.TripUpdate
import com.marcusrosado.stamp.data.Visit
import com.marcusrosado.stamp.scan.Found
import com.marcusrosado.stamp.scan.ScanSource
import com.marcusrosado.stamp.scan.ScanState
import kotlin.math.roundToInt

/** Runtime permissions the scan needs on this Android version. */
fun photoPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        Manifest.permission.ACCESS_MEDIA_LOCATION,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.ACCESS_MEDIA_LOCATION,
    )
    Build.VERSION.SDK_INT >= 29 -> arrayOf(
        Manifest.permission.READ_EXTERNAL_STORAGE,
        Manifest.permission.ACCESS_MEDIA_LOCATION,
    )
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

/** True when the user let Stamp see some or all photos. */
fun photosGranted(result: Map<String, Boolean>): Boolean =
    result[Manifest.permission.READ_MEDIA_IMAGES] == true ||
        result[Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED] == true ||
        result[Manifest.permission.READ_EXTERNAL_STORAGE] == true

/** Asks for photo access, then calls [onGranted] or [onDenied]. */
@Composable
fun rememberPhotoAccess(onGranted: () -> Unit, onDenied: () -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (photosGranted(it)) onGranted() else onDenied()
    }
    return { launcher.launch(photoPermissions()) }
}

/** Opens the system file picker for a Google Maps Timeline JSON file. */
@Composable
fun rememberTimelinePicker(onPicked: (Uri) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onPicked(uri)
    }
    return { launcher.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
}

private enum class Mode { Choose, Timeline, Denied }

/**
 * Finding countries in photos or a Google Maps Timeline export, as one full-screen flow: where
 * to look, the guide or progress, and the review where the user ticks which places to add.
 */
@Composable
fun ScanScreen(
    state: ScanState,
    visits: Map<String, Visit>,
    home: String?,
    onStartDevice: () -> Unit,
    onAdd: (found: Map<String, PhotoEvidence>, mark: Set<String>, trips: List<FoundTrip>, updates: List<TripUpdate>, keptCountries: Set<String>) -> Unit,
    onReset: () -> Unit,
    onClose: () -> Unit,
    /** Ticks changed in the review, by country id, trip key or stop key, kept with the finished scan. */
    onPick: (Map<String, Boolean>) -> Unit = {},
    /** Reads the Google Maps Timeline JSON file the user picked. */
    onImportTimeline: (Uri) -> Unit = {},
    /** Opens straight on the Google Maps Timeline steps, as Settings and the introduction do. */
    startInTimeline: Boolean = false,
) {
    var mode by rememberSaveable { mutableStateOf(if (startInTimeline) Mode.Timeline else Mode.Choose) }
    val ask = rememberPhotoAccess(onGranted = { mode = Mode.Choose; onStartDevice() }, onDenied = { mode = Mode.Denied })
    val pickTimeline = rememberTimelinePicker(onImportTimeline)
    // The steps opened from the choice go back to it; opened on their own, back leaves.
    BackHandler { if (mode == Mode.Timeline && state is ScanState.Idle && !startInTimeline) mode = Mode.Choose else onClose() }

    val isTimeline = when (state) {
        is ScanState.Running -> state.source == ScanSource.Timeline
        is ScanState.Done -> state.source == ScanSource.Timeline
        is ScanState.Failed -> state.source == ScanSource.Timeline
        ScanState.Idle -> mode == Mode.Timeline
    }
    val title = when {
        isTimeline -> "Google Maps Timeline"
        state is ScanState.Idle && mode == Mode.Choose -> "Fill in your map"
        else -> "Countries in your photos"
    }

    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close") }
            }
            when {
                state is ScanState.Running -> Running(state)
                state is ScanState.Done -> Review(
                    state, visits, home, onAdd, onPick,
                    onAgain = if (state.source == ScanSource.Timeline) pickTimeline else ask,
                )
                state is ScanState.Failed -> Message(
                    title = if (state.source == ScanSource.Timeline) "Could not read Timeline" else "That did not work",
                    body = if (state.source == ScanSource.Timeline) state.message else "Something went wrong while reading: ${state.message}",
                    action = if (state.source == ScanSource.Timeline) "Choose another file" else "Try again",
                    onAction = { onReset(); if (state.source == ScanSource.Timeline) pickTimeline() else ask() },
                )
                mode == Mode.Timeline -> TimelineGuide(onPick = pickTimeline)
                mode == Mode.Denied -> Denied(onRetry = ask)
                else -> Choose(onDevice = ask, onTimeline = { mode = Mode.Timeline }, onSkip = onClose)
            }
        }
    }
}

@Composable
private fun Choose(onDevice: () -> Unit, onTimeline: () -> Unit, onSkip: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        PhotoPreview()
        Source(
            Icons.Filled.PhoneAndroid,
            "Photos on this phone",
            "Reads where your photos were taken. Nothing is uploaded.",
            "Scan this phone",
            primary = true,
            onClick = onDevice,
        )
        Source(
            Icons.Filled.Timeline,
            "Google Maps Timeline",
            "Reads a Timeline export file from Android Settings. No sign-in, no network.",
            "Import Timeline",
            primary = false,
            onClick = onTimeline,
        )
        TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) { Text("Not now") }
    }
}

@Composable
private fun Source(
    icon: ImageVector,
    title: String,
    body: String,
    action: String,
    primary: Boolean,
    onClick: () -> Unit,
) {
    Panel {
        Row(verticalAlignment = Alignment.Top) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Medium)
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(12.dp))
        if (primary) {
            Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(action) }
        } else {
            OutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(action) }
        }
    }
}

/** Short steps to export Timeline from Android Settings, then pick the JSON file. */
@Composable
fun TimelineGuide(onPick: () -> Unit) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            TimelinePreview()
            Step(1, "Export from Android Settings") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "Settings → Location → Location services → Timeline → Export Timeline data",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                }) { Text("Open Location settings") }
            }
            Step(2, "Choose the exported JSON file") {
                Text(
                    "Stamp reads the file on this phone with no Google sign-in and no network. " +
                        "Every country, town and trip shows its dates, visits and confidence so you can untick anything wrong before saving.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Button(
            onClick = onPick,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) { Text("Choose Timeline file") }
    }
}

/** Sample rows showing what Timeline review rows look like, including visits and confidence. */
@Composable
private fun TimelinePreview() {
    val rows = listOf(
        Triple("🇯🇵", "Japan", "2 Apr 2023 to 16 Apr 2023 · 14 visits · 92% confidence"),
        Triple("🇵🇹", "Portugal", "14 Aug 2021 to 3 Jun 2024 · 28 visits · 88% confidence"),
        Triple("🇲🇦", "Morocco", "20 Mar 2019 · 1 visit · 35% confidence"),
    )
    Panel {
        Text(
            "Example", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        rows.forEachIndexed { idx, (flag, name, line) ->
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(flag, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, fontWeight = FontWeight.Medium)
                    Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Checkbox(checked = idx < 2, onCheckedChange = null)
            }
        }
    }
}

@Composable
private fun Step(n: Int, title: String, body: @Composable () -> Unit) {
    Row {
        Box(
            Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text("$n", color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(6.dp))
            body()
        }
    }
}

/** Example rows showing what a finished scan looks like, before the user grants anything. */
@Composable
fun PhotoPreview() {
    val rows = listOf(
        Triple("🇯🇵", "Japan", "2 Apr 2023 to 16 Apr 2023"),
        Triple("🇵🇹", "Portugal", "14 Aug 2021 to 3 Jun 2024"),
        Triple("🇲🇦", "Morocco", "20 Mar 2019 to 27 Mar 2019"),
    )
    Panel {
        Text(
            "Example", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        rows.forEach { (flag, name, line) ->
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(flag, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(name, fontWeight = FontWeight.Medium)
                    Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Checkbox(checked = true, onCheckedChange = null)
            }
        }
    }
}

@Composable
private fun Running(state: ScanState.Running) {
    val timeline = state.source == ScanSource.Timeline
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            when {
                timeline && state.found.isNotEmpty() -> "Reading Timeline · ${countries(state.found.size)} so far"
                timeline -> "Reading Timeline"
                state.total == 0 -> "Getting started"
                else -> "Checked %,d of %,d photos".format(state.checked, state.total)
            },
            fontWeight = FontWeight.Medium,
        )
        if (state.total == 0 && timeline) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                gapSize = 0.dp,
            )
        } else {
            LinearProgressIndicator(
                progress = { if (state.total == 0) 0f else (state.checked.toFloat() / state.total).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
        }
        Text(
            "You can leave this screen. It keeps going and the result waits in Passport.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            items(state.found, key = { it.country.id }) { f ->
                FoundRow(f, timeline = timeline, checked = null, note = null, onToggle = {})
            }
        }
    }
}

@Composable
private fun Review(
    state: ScanState.Done,
    visits: Map<String, Visit>,
    home: String?,
    onAdd: (found: Map<String, PhotoEvidence>, mark: Set<String>, trips: List<FoundTrip>, updates: List<TripUpdate>, keptCountries: Set<String>) -> Unit,
    onPick: (Map<String, Boolean>) -> Unit,
    onAgain: () -> Unit,
) {
    val timeline = state.source == ScanSource.Timeline
    if (state.found.isEmpty()) {
        val body = when {
            timeline ->
                "This Timeline file has no places with a location. Make sure Timeline is turned on in Android Settings and has saved visits."
            state.total == 0 ->
                "Stamp could not see any photos. If you gave access to selected photos only, pick more and scan again."
            else ->
                "None of your %,d photos has a location saved. Turn on location in your camera app and new photos will have one."
                    .format(state.total)
        }
        Message(
            "No countries found",
            body,
            if (timeline) "Choose another file" else "Try again",
            onAgain,
        )
        return
    }
    // Unmarked countries and Want to go ones can be ticked.
    fun tickable(id: String) = visits[id]?.state?.counts != true
    // A country the user has not touched starts ticked. The ticks live in the scan's state,
    // so leaving the review and coming back keeps them.
    fun ticked(id: String) = tickable(id) && (state.picks[id] ?: true)
    val open = state.found.map { it.country.id }.filter(::tickable)
    val newCount = open.count(::ticked)

    fun stopKey(trip: FoundTrip, stop: FoundStop) = "${trip.key}:${stop.city.id}"
    fun stopTicked(trip: FoundTrip, stop: FoundStop) = state.picks[stopKey(trip, stop)] ?: true
    fun keptStops(trip: FoundTrip) = if (!timeline) trip.stops else trip.stops.filter { stopTicked(trip, it) }
    fun activeLands(trip: FoundTrip): List<String> {
        val stops = keptStops(trip)
        return stops.mapNotNull { it.land.ifEmpty { null } }.distinct().ifEmpty { trip.lands }
    }

    // Found trips start ticked too, under their own key in the same picks. A trip goes only
    // with the countries of its kept stops: one through a country the user unticked is unticked
    // with it, since adding it would mark that country after all.
    fun tripTicked(t: FoundTrip) =
        (state.picks[t.key] ?: true) &&
            keptStops(t).isNotEmpty() &&
            activeLands(t).all { !tickable(it) || ticked(it) }
    val tripCount = state.trips.count(::tripTicked)
    // Trips the user has that the scan fills in go in too, unless unticked here.
    fun updateTicked(u: TripUpdate) = (state.picks[u.key] ?: true) && u.lands.all { !tickable(it) || ticked(it) }
    val updateCount = state.updates.count(::updateTicked)

    val expandedTrips = remember { mutableStateMapOf<String, Boolean>() }

    Column(Modifier.fillMaxSize()) {
        Row(
            // The end padding lines the box up with the row boxes under it.
            Modifier.fillMaxWidth().padding(start = 16.dp, end = if (open.isEmpty()) 16.dp else 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                when {
                    timeline && state.located > 0 ->
                        "Found ${countries(state.found.size)} in %,d Timeline visits.".format(state.located)
                    timeline ->
                        "Found ${countries(state.found.size)} from Timeline paths."
                    else ->
                        "Found ${countries(state.found.size)} in %,d photos with a location.".format(state.located)
                },
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (open.isNotEmpty()) {
                TriStateCheckbox(
                    state = when (newCount) {
                        0 -> ToggleableState.Off
                        open.size -> ToggleableState.On
                        else -> ToggleableState.Indeterminate
                    },
                    // All ticked clears them all; anything less ticks them all.
                    onClick = { onPick(open.associateWith { newCount < open.size }) },
                    modifier = Modifier.semantics { contentDescription = "All countries" },
                )
            }
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (state.trips.isNotEmpty()) {
                item(key = "trips") { SectionLabel(if (state.trips.size == 1) "1 trip" else "${state.trips.size} trips") }
                items(state.trips, key = { it.key }) { t ->
                    val expanded = timeline && (expandedTrips[t.key] == true)
                    val activeStops = keptStops(t)
                    TripRow(
                        t = t,
                        timeline = timeline,
                        shownStops = activeStops,
                        checked = tripTicked(t),
                        expanded = expanded,
                        onExpand = if (timeline && t.stops.size > 1) {
                            { expandedTrips[t.key] = !expanded }
                        } else null,
                        onToggle = {
                            if (tripTicked(t)) {
                                onPick(mapOf(t.key to false))
                            } else {
                                // Ticking a trip ticks its active stops' countries and restores all towns if none were ticked.
                                val restoreStops = if (activeStops.isEmpty()) t.stops.associate { stopKey(t, it) to true } else emptyMap()
                                val landsToTick = if (activeStops.isEmpty()) t.lands else activeLands(t)
                                onPick(mapOf(t.key to true) + landsToTick.associateWith { true } + restoreStops)
                            }
                        },
                    )
                    if (expanded) {
                        Column(Modifier.padding(start = 48.dp, bottom = 4.dp)) {
                            t.stops.forEach { stop ->
                                val parentTicked = tripTicked(t)
                                val sChecked = parentTicked && stopTicked(t, stop)
                                StopRow(stop, checked = sChecked) {
                                    val next = !sChecked
                                    val changes = mutableMapOf<String, Boolean>()
                                    if (next && !parentTicked) {
                                        // Re-enabling a stop on an unticked trip enables the trip with only this stop ticked.
                                        changes[t.key] = true
                                        t.stops.forEach { s -> changes[stopKey(t, s)] = (s.city.id == stop.city.id) }
                                        val stopLand = stop.land.ifEmpty { t.land }
                                        if (stopLand.isNotEmpty()) changes[stopLand] = true
                                    } else {
                                        changes[stopKey(t, stop)] = next
                                        if (next) {
                                            changes[t.key] = true
                                            val stopLand = stop.land.ifEmpty { t.land }
                                            if (stopLand.isNotEmpty()) changes[stopLand] = true
                                        }
                                    }
                                    onPick(changes)
                                }
                            }
                        }
                    }
                }
            }
            if (state.updates.isNotEmpty()) {
                item(key = "updates") { SectionLabel("Your trips") }
                items(state.updates, key = { it.key }) { u ->
                    UpdateRow(u, timeline = timeline, checked = updateTicked(u)) {
                        onPick(if (updateTicked(u)) mapOf(u.key to false) else mapOf(u.key to true) + u.lands.associateWith { true })
                    }
                }
            }
            if (state.trips.isNotEmpty() || state.updates.isNotEmpty()) {
                item(key = "countries") { SectionLabel(countries(state.found.size).replaceFirstChar { it.uppercase() }) }
            }
            items(state.found, key = { it.country.id }) { f ->
                val existing = visits[f.country.id]
                val evText = if (timeline) foundEvidenceLine(f) else evidenceLine(f.evidence)
                val note = when {
                    f.country.id == home -> "Home · $evText"
                    existing != null && existing.state.counts ->
                        "Already marked ${existing.state.label.lowercase()} · $evText"
                    existing != null -> "Was want to go · $evText"
                    else -> null
                }
                FoundRow(
                    f,
                    timeline = timeline,
                    checked = if (tickable(f.country.id)) ticked(f.country.id) else null,
                    note = note,
                    onToggle = { onPick(mapOf(f.country.id to !ticked(f.country.id))) },
                )
            }
        }
        Button(
            onClick = {
                val mark = open.filter(::ticked).toSet()
                // Only countries already marked (Visited/Lived) or ticked here receive dates and heat-map points.
                val keptCountries = state.found.map { it.country.id }
                    .filter { it in mark || visits[it]?.state?.counts == true }
                    .toSet()
                val keptFound = state.found.filter { it.country.id in keptCountries }
                    .associate { it.country.id to it.evidence }
                val keptTrips = state.trips.filter(::tripTicked).mapNotNull { t ->
                    val stops = keptStops(t)
                    if (stops.isEmpty()) null else {
                        val lands = stops.mapNotNull { it.land.ifEmpty { null } }.distinct().ifEmpty { t.lands }
                        t.copy(
                            stops = stops,
                            startMs = stops.minOf { it.firstMs },
                            endMs = stops.maxOf { it.lastMs },
                            land = lands.first(),
                            lands = lands,
                        )
                    }
                }
                onAdd(keptFound, mark, keptTrips, state.updates.filter(::updateTicked), keptCountries)
            },
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) {
            Text(addLabel(newCount, tripCount, updateCount))
        }
    }
}

/**
 * Formats what a Timeline match rests on: date span, number of visits, and Google's confidence
 * when the file gave one.
 */
internal fun timelineEvidenceLine(
    evidence: PhotoEvidence,
    visits: Int?,
    confidence: Double?,
    pathOnly: Boolean = false,
): String {
    val parts = ArrayList<String>(3)
    parts += evidenceLine(evidence)
    when {
        pathOnly || visits == 0 -> parts += "path\u00A0only"
        visits != null && visits > 0 -> parts += if (visits == 1) "1\u00A0visit" else "%,d\u00A0visits".format(visits)
    }
    if (confidence != null) {
        parts += "${(confidence * 100).roundToInt()}%\u00A0confidence"
    }
    return parts.joinToString(" · ")
}

private fun foundEvidenceLine(f: Found): String =
    timelineEvidenceLine(f.evidence, f.visits, f.confidence, f.pathOnly)

/**
 * "Add 3 countries and 2 trips", "Update 1 trip" when only trips the user has are filled in,
 * or "Done" when nothing is ticked.
 */
internal fun addLabel(countries: Int, trips: Int, updates: Int = 0): String {
    val parts = listOfNotNull(
        countries.takeIf { it > 0 }?.let { if (it == 1) "1 country" else "$it countries" },
        trips.takeIf { it > 0 }?.let { if (it == 1) "1 trip" else "$it trips" },
    )
    val update = if (updates == 1) "update 1 trip" else "update $updates trips"
    return when {
        parts.isNotEmpty() && updates > 0 -> "Add " + parts.joinToString(" and ") + ", " + update
        parts.isNotEmpty() -> "Add " + parts.joinToString(" and ")
        updates > 0 -> update.replaceFirstChar { it.uppercase() }
        else -> "Done"
    }
}

/** A trip the user has that the scan fills in: the towns it gains, and which trip. */
@Composable
private fun UpdateRow(u: TripUpdate, timeline: Boolean, checked: Boolean, onToggle: () -> Unit) {
    val stopVisits = u.stops.sumOf { it.visits }
    val confList = u.stops.mapNotNull { it.confidence }
    val meanConf = if (confList.isNotEmpty()) confList.average() else null
    val subtitle = listOfNotNull(
        u.trip.name.ifBlank { null },
        (u.trip.date ?: u.date)?.label,
        if (timeline && stopVisits > 0) (if (stopVisits == 1) "1\u00A0visit" else "%,d\u00A0visits".format(stopVisits)) else null,
        if (timeline && meanConf != null) "${(meanConf * 100).roundToInt()}%\u00A0confidence" else null,
    ).joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.AddLocationAlt, contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(36.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                if (u.stops.isEmpty()) "Dates" else townsLine(u.stops.map { it.city.name }),
                fontWeight = FontWeight.Medium,
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp),
    )
}

/** A trip the scan found: its towns in order, and when (plus visits & confidence for Timeline). */
@Composable
private fun TripRow(
    t: FoundTrip,
    timeline: Boolean,
    shownStops: List<FoundStop>,
    checked: Boolean,
    expanded: Boolean,
    onExpand: (() -> Unit)?,
    onToggle: () -> Unit,
) {
    val stopsForName = shownStops.ifEmpty { t.stops }
    val subtitle = if (timeline) {
        timelineEvidenceLine(PhotoEvidence(t.startMs, t.endMs), t.visits.takeIf { it > 0 }, t.confidence, pathOnly = t.visits == 0)
    } else {
        evidenceLine(PhotoEvidence(t.startMs, t.endMs))
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onExpand ?: onToggle)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.Luggage, contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.width(36.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(townsLine(stopsForName.map { it.city.name }), fontWeight = FontWeight.Medium)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (onExpand != null) {
            IconButton(onClick = onExpand) {
                Icon(
                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Hide towns" else "Show towns",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
    }
}

/** One town inside a Timeline trip, showing its dates, visits and confidence, tickable on its own. */
@Composable
private fun StopRow(stop: FoundStop, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            Icons.Outlined.LocationOn,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(stop.city.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(
                timelineEvidenceLine(
                    PhotoEvidence(stop.firstMs, stop.lastMs),
                    stop.visits.takeIf { it > 0 },
                    stop.confidence,
                    pathOnly = stop.visits == 0,
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
    }
}

/** "Baytown, Hillville and 3 more": the first towns, then how many others. */
internal fun townsLine(names: List<String>): String = when {
    names.size <= 3 -> names.joinToString(", ")
    else -> names.take(2).joinToString(", ") + " and ${names.size - 2} more"
}

@Composable
private fun FoundRow(f: Found, timeline: Boolean, checked: Boolean?, note: String?, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = checked != null, onClick = onToggle)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlagMark(f.country)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(f.country.name, fontWeight = FontWeight.Medium)
            Text(
                note ?: if (timeline) foundEvidenceLine(f) else evidenceLine(f.evidence),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (checked != null) Checkbox(checked = checked, onCheckedChange = { onToggle() })
    }
}

@Composable
private fun Denied(onRetry: () -> Unit) {
    val context = LocalContext.current
    Message(
        "Stamp needs to see your photos",
        "Without photo access the scan has nothing to read. You can still mark every country by hand. " +
            "To scan later, allow Photos for Stamp in Settings.",
        "Open Settings",
        {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName)),
            )
        },
        secondary = "Ask again" to onRetry,
    )
}

@Composable
private fun Message(
    title: String,
    body: String,
    action: String,
    onAction: () -> Unit,
    secondary: Pair<String, () -> Unit>? = null,
) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(body, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.weight(1f))
        Button(onClick = onAction, modifier = Modifier.fillMaxWidth()) { Text(action) }
        secondary?.let { (label, go) -> TextButton(onClick = go, modifier = Modifier.fillMaxWidth()) { Text(label) } }
    }
}

/** "1 country", "4 countries". */
fun countries(n: Int) = if (n == 1) "1 country" else "$n countries"
