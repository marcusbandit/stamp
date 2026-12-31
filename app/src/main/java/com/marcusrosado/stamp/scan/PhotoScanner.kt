package com.marcusrosado.stamp.scan

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import com.marcusrosado.stamp.data.Atlas
import com.marcusrosado.stamp.data.AutoTrips
import com.marcusrosado.stamp.data.Country
import com.marcusrosado.stamp.data.FoundTrip
import com.marcusrosado.stamp.data.Homes
import com.marcusrosado.stamp.data.PartialDate
import com.marcusrosado.stamp.data.PhotoEvidence
import com.marcusrosado.stamp.data.PhotoPoints
import com.marcusrosado.stamp.data.PhotoTime
import com.marcusrosado.stamp.data.Places
import com.marcusrosado.stamp.data.SeenFrom
import com.marcusrosado.stamp.data.SeenPoint
import com.marcusrosado.stamp.data.TimedSpot
import com.marcusrosado.stamp.data.TownIndex
import com.marcusrosado.stamp.data.TravelState
import com.marcusrosado.stamp.data.Trip
import com.marcusrosado.stamp.data.TripUpdate
import com.marcusrosado.stamp.data.Visit
import com.marcusrosado.stamp.data.placeIdOf
import java.io.InputStream
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import kotlin.math.floor
import kotlin.math.roundToInt

/** Where a scan reads from: the photos on this phone, or a Google Maps Timeline export. */
enum class ScanSource { Device, Timeline }

/**
 * A country a scan or Timeline import found, with the first and last time it shows up.
 * For Timeline imports, [visits], [confidence] and [pathOnly] show what the match rests on.
 */
data class Found(
    val country: Country,
    val evidence: PhotoEvidence,
    /** Stationary Timeline visits in this country; null for photo scans. */
    val visits: Int? = null,
    /** Mean Google confidence (0..1) across Timeline visits that gave one, or null when absent. */
    val confidence: Double? = null,
    /** True when Timeline only had path or activity points here and zero visits. */
    val pathOnly: Boolean = false,
)

sealed interface ScanState {
    data object Idle : ScanState

    data class Running(
        val checked: Int,
        val total: Int,
        val found: List<Found>,
        val source: ScanSource = ScanSource.Device,
    ) : ScanState

    data class Done(
        val found: List<Found>,
        val total: Int,
        val located: Int,
        val source: ScanSource = ScanSource.Device,
        /**
         * The ticks the user changed in the review, by country id, trip key or stop key. Kept
         * here and not in the screen, so closing the review and opening it again keeps them.
         */
        val picks: Map<String, Boolean> = emptyMap(),
        /** Trips found that the user does not have yet, oldest first. */
        val trips: List<FoundTrip> = emptyList(),
        /** What the scan fills in on trips the user has already. */
        val updates: List<TripUpdate> = emptyList(),
    ) : ScanState

    data class Failed(val message: String, val source: ScanSource = ScanSource.Device) : ScanState
}

/** Result of streaming and analyzing a Google Maps Timeline export, before anything is saved. */
data class TimelineAnalysis(
    val found: List<Found>,
    val totalSegments: Int,
    val locatedVisits: Int,
    val trips: List<FoundTrip>,
    val updates: List<TripUpdate>,
    /** Heat-map points paired with their country id, committed only after the user confirms. */
    val seenPoints: List<Pair<String?, SeenPoint>>,
)

/**
 * Streams a Google Maps Timeline export and turns it into countries (with dates, visit counts and
 * Google's confidence), trips, trip updates and pending heat-map points. Saves nothing on its own.
 */
fun analyzeTimeline(
    input: InputStream,
    atlas: Atlas,
    places: Places?,
    visits: Map<String, Visit>,
    split: Boolean,
    zone: ZoneId = ZoneId.systemDefault(),
    townIndex: TownIndex? = null,
    onProgress: (bytesRead: Long, found: List<Found>) -> Unit = { _, _ -> },
): TimelineAnalysis {
    class CountryStats {
        var firstMs = Long.MAX_VALUE
        var lastMs = Long.MIN_VALUE
        var visits = 0
        var probSum = 0.0
        var probCount = 0
    }

    val byCountry = HashMap<String, CountryStats>()
    val locateCache = HashMap<Long, String?>()
    val seenKeys = HashSet<Long>()
    val seenPoints = ArrayList<Pair<String?, SeenPoint>>()
    val spotKeys = HashSet<Long>()
    val spots = ArrayList<TimedSpot>()
    var totalVisits = 0

    fun countryOf(lat: Double, lon: Double): String? {
        val k = (lat * 1000).roundToInt().toLong() * 1_000_000 + (lon * 1000).roundToInt()
        val raw = if (locateCache.containsKey(k)) locateCache[k] else atlas.locate(lat, lon)?.id.also { locateCache[k] = it }
        return raw?.let { if (split) it else atlas.countryOf(it) }
    }

    fun snapshot(): List<Found> = byCountry.mapNotNull { (id, s) ->
        val c = atlas.byId[id] ?: return@mapNotNull null
        val first = if (s.firstMs == Long.MAX_VALUE) 0L else s.firstMs
        val last = if (s.lastMs == Long.MIN_VALUE) 0L else s.lastMs
        Found(
            country = c,
            evidence = PhotoEvidence(first, last),
            visits = s.visits,
            confidence = if (s.probCount > 0) s.probSum / s.probCount else null,
            pathOnly = s.visits == 0,
        )
    }.sortedByDescending { it.evidence.lastMs }

    val summary = Timeline.read(
        input,
        onProgress = { bytes -> onProgress(bytes, snapshot()) },
    ) { e ->
        val id = countryOf(e.lat, e.lon)
        // Deduplicate heat-map points on the fly with Seen's daily ~100 m key so huge files stay light.
        val seenKey = ((floor(e.lat * 1000).toLong() + 100_000L) shl 40) or
            ((floor(e.lon * 1000).toLong() + 200_000L) shl 20) or
            ((e.startMs / DAY_MS).coerceAtLeast(0L) and 0xFFFFFL)
        if (seenKeys.add(seenKey)) {
            seenPoints += id to SeenPoint(e.startMs, e.lat, e.lon, SeenFrom.Timeline)
        }

        if (id != null) {
            val s = byCountry.getOrPut(id) { CountryStats() }
            if (e.startMs > 0) {
                val end = maxOf(e.startMs, e.endMs)
                s.firstMs = minOf(s.firstMs, e.startMs)
                s.lastMs = maxOf(s.lastMs, end)
            }
            if (e.kind == TimelineKind.Visit) {
                s.visits++
                totalVisits++
                if (e.probability != null) {
                    s.probSum += e.probability
                    s.probCount++
                }
            }
        } else if (e.kind == TimelineKind.Visit) {
            totalVisits++
        }

        if (e.startMs > 0) {
            if (e.kind == TimelineKind.Visit) {
                // A stationary visit counts as a full stop (2 spots) so a genuine single-visit
                // town is kept, while a lone stray path point still needs a second point.
                spots += TimedSpot(e.startMs, e.lat, e.lon, spots = 2, visits = 1, probability = e.probability)
                if (e.endMs > e.startMs) {
                    var t = e.startMs + DAY_MS
                    var extraDays = 0
                    while (t < e.endMs && extraDays < MAX_VISIT_SPAN_DAYS) {
                        spots += TimedSpot(t, e.lat, e.lon, spots = 1, visits = 0, probability = null)
                        t += DAY_MS
                        extraDays++
                    }
                    spots += TimedSpot(e.endMs, e.lat, e.lon, spots = 1, visits = 0, probability = null)
                }
            } else {
                // Coarsely deduplicate dense path/activity points (~1 km per hour) for trip finding.
                val k = ((floor(e.lat * 100).toLong() + 10_000L) shl 40) or
                    ((floor(e.lon * 100).toLong() + 20_000L) shl 20) or
                    ((e.startMs / HOUR_MS).coerceAtLeast(0L) and 0xFFFFFL)
                if (spotKeys.add(k)) {
                    spots += TimedSpot(e.startMs, e.lat, e.lon, spots = 1, visits = 0, probability = null)
                }
            }
        }
    }

    val found = snapshot()
    val (trips, updates) = if (places != null && spots.isNotEmpty()) {
        matchTrips(spots, atlas, places, visits, split, zone, townIndex)
    } else emptyList<FoundTrip>() to emptyList()

    return TimelineAnalysis(
        found = found,
        totalSegments = summary.segments,
        locatedVisits = totalVisits,
        trips = trips,
        updates = updates,
        seenPoints = seenPoints,
    )
}

/** The trips in [spots] the user does not have yet, and what the rest add to trips they have. */
internal fun matchTrips(
    spots: List<TimedSpot>,
    atlas: Atlas,
    places: Places,
    visits: Map<String, Visit>,
    split: Boolean,
    zone: ZoneId = ZoneId.systemDefault(),
    townIndex: TownIndex? = null,
): Pair<List<FoundTrip>, List<TripUpdate>> {
    val index = townIndex ?: TownIndex(places.byId.values)
    val homes = Homes.all(visits)
    fun spot(place: String, visit: Visit): Pair<Double, Double>? =
        visit.pins[place]?.let { it.lat to it.lon } ?: places.byId[placeIdOf(place)]?.let { it.lat to it.lon }
    // A home the user gave counts on the days it holds; one with no dates only where the
    // data shows no home of its own.
    val dated = homes.filter { it.from != null || it.to != null }
    val homeAt = { d: java.time.LocalDate ->
        val day = PartialDate(d.year, d.monthValue, d.dayOfMonth)
        dated.firstOrNull { h -> (h.from == null || !day.endsBefore(h.from)) && (h.to == null || !h.to.endsBefore(day)) }
            ?.let { spot(it.place, it.visit) }
    }
    val now = homes.firstOrNull { it.now }?.let { spot(it.place, it.visit) }
    val existing = visits.values.flatMap { it.trips }.distinctBy { it.id }
    fun land(lat: Double, lon: Double) = atlas.locate(lat, lon)?.id?.let { if (split) it else atlas.countryOf(it) }
    val found = AutoTrips.findSpots(spots, index, zone = zone, homeAt = homeAt, fallback = now).mapNotNull { t ->
        val stopsWithLand = t.stops.map { s -> s.copy(land = land(s.city.lat, s.city.lon).orEmpty()) }
        val lands = stopsWithLand.mapNotNull { it.land.ifEmpty { null } }.distinct()
        when {
            lands.isEmpty() -> null
            // Every trip of a place the user lived in is a stay there, its towns homes: a
            // trip found inside it would turn into one.
            visits[lands.first()]?.state == TravelState.Lived -> null
            else -> t.copy(stops = stopsWithLand, land = lands.first(), lands = lands)
        }
    }
    val fresh = ArrayList<FoundTrip>()
    val filled = LinkedHashMap<String, TripUpdate>()
    // A stay in a place the user lived is never filled in: its towns are homes.
    val stays = visits.values.filter { it.state == TravelState.Lived }.flatMapTo(HashSet()) { it.trips.map { t -> t.id } }
    val existingVisits = existing.filter { it.id !in stays }
    for (t in found) {
        val matchLands = if (split) t.lands.toSet()
        else t.lands.flatMapTo(HashSet()) { id -> listOf(id) + atlas.partsOf(id).map { it.id } }
        val mine = AutoTrips.overlapping(t, matchLands, existingVisits, zone)
        if (mine == null) {
            if (!AutoTrips.known(t, matchLands, existing, zone)) fresh += t
            continue
        }
        val before = filled[mine.id]
        val base = before?.let { appliedTrip(mine, it) } ?: mine
        // A town the user put on another trip of those days stays on it.
        val elsewhere = existingVisits.filter { it.id != mine.id && AutoTrips.known(t, matchLands, listOf(it), zone) }
            .flatMapTo(HashSet()) { o -> o.places.map(::placeIdOf) }
        val u = AutoTrips.update(base, t, zone = zone, elsewhere = elsewhere)
            ?.let { u -> u.copy(lands = u.stops.mapNotNull { land(it.city.lat, it.city.lon) }.distinct()) }
            ?: continue
        filled[mine.id] = if (before == null) u else before.copy(
            stops = before.stops + u.stops,
            arrived = before.arrived + u.arrived,
            left = before.left + u.left,
            date = before.date ?: u.date,
            lands = (before.lands + u.lands).distinct(),
        )
    }
    return fresh to filled.values.toList()
}

private fun appliedTrip(trip: Trip, u: TripUpdate): Trip {
    var cities = trip.cities
    for (s in u.stops) cities = cities.take(s.at) + s.city.id + cities.drop(s.at)
    return trip.copy(
        cities = cities,
        arrived = trip.arrived + u.arrived + u.stops.associate { it.city.id to it.arrived },
        left = trip.left + u.left + u.stops.associate { it.city.id to it.left },
        date = trip.date ?: u.date,
    )
}

private const val HOUR_MS = 3_600_000L
private const val DAY_MS = 24 * HOUR_MS
private const val MAX_VISIT_SPAN_DAYS = 120

/**
 * Finds the countries in the user's photos (from EXIF GPS) or in a Google Maps Timeline export.
 * Runs in the app's scope, so folding the phone or leaving the screen does not stop it halfway.
 * Photo positions go to [onPoints] for the heat map; Timeline positions wait until the user
 * confirms the review via [commitSeen].
 */
class PhotoScanner(
    private val context: Context,
    private val scope: CoroutineScope,
    private val atlas: suspend () -> Atlas,
    /** Whether separate land masses count on their own; if not, a place counts for its country. */
    private val split: () -> Boolean,
    private val onPoints: (List<SeenPoint>) -> Unit = {},
    /** The bundled cities, for the towns trips stop at; null leaves trips out. */
    private val places: suspend () -> Places? = { null },
    /** The user's marks: where they live, and the trips they have already. */
    private val visits: suspend () -> Map<String, Visit> = { emptyMap() },
) {
    private var towns: TownIndex? = null

    /** Pending Timeline heat-map points, saved only once the user confirms the review. */
    @Volatile private var pendingSeen: List<Pair<String?, SeenPoint>> = emptyList()

    private val _state = MutableStateFlow<ScanState>(ScanState.Idle)
    val state: StateFlow<ScanState> = _state.asStateFlow()
    private var job: Job? = null

    /** Scans the photos on this phone. */
    fun start() = launch(ScanSource.Device) { scanDevice(it) }

    /**
     * Streams a Google Maps Timeline JSON file chosen by the user. Nothing is saved to visits
     * or the heat map until the user confirms the review.
     */
    fun importTimeline(uri: Uri) {
        if (job?.isActive == true) return
        val gen = ++generation
        pendingSeen = emptyList()
        _state.value = ScanState.Running(0, 0, emptyList(), ScanSource.Timeline)
        job = scope.launch(Dispatchers.IO) {
            val result = try {
                val a = atlas()
                val p = places()
                val v = visits()
                val index = p?.let { towns ?: TownIndex(it.byId.values).also { idx -> towns = idx } }
                val totalBytes = fileSize(uri)
                val totalKb = if (totalBytes > 0) ((totalBytes + 1023) / 1024).coerceAtMost(Int.MAX_VALUE.toLong()).toInt() else 0
                val jobRef = coroutineContext[Job]
                val analysis = context.contentResolver.openInputStream(uri)?.use { stream ->
                    analyzeTimeline(
                        input = stream,
                        atlas = a,
                        places = p,
                        visits = v,
                        split = split(),
                        townIndex = index,
                    ) { bytesRead, found ->
                        if (jobRef?.isActive == false) throw CancellationException("stopped")
                        val checkedKb = ((bytesRead + 1023) / 1024).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                        publish(gen, ScanState.Running(checkedKb, maxOf(totalKb, checkedKb), found, ScanSource.Timeline))
                    }
                } ?: throw IllegalStateException("Could not open that file.")
                coroutineContext.ensureActive()
                if (gen == generation) pendingSeen = analysis.seenPoints
                ScanState.Done(
                    found = analysis.found,
                    total = analysis.totalSegments,
                    located = analysis.locatedVisits,
                    source = ScanSource.Timeline,
                    trips = analysis.trips,
                    updates = analysis.updates,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ScanState.Failed(e.message ?: e.javaClass.simpleName, ScanSource.Timeline)
            }
            publish(gen, result)
        }
    }

    /**
     * Saves the reviewed Timeline heat-map points belonging to [keptCountries] (ticked or already
     * marked). Points from unticked countries are dropped.
     */
    fun commitSeen(keptCountries: Set<String>) {
        val pending = pendingSeen
        pendingSeen = emptyList()
        if (pending.isEmpty() || keptCountries.isEmpty()) return
        val accepted = pending.mapNotNull { (countryId, pt) -> if (countryId in keptCountries) pt else null }
        if (accepted.isEmpty()) return
        scope.launch(Dispatchers.IO) { runCatching { onPoints(accepted) } }
    }

    /** Stops a running scan, or clears a finished or failed one, back to Idle. */
    fun cancel() {
        generation++
        job?.cancel()
        pendingSeen = emptyList()
        _state.value = ScanState.Idle
    }

    /** Records ticks changed in the review of a finished scan; does nothing once it is gone. */
    fun pick(changes: Map<String, Boolean>) {
        _state.update { s -> if (s is ScanState.Done) s.copy(picks = s.picks + changes) else s }
    }

    /** Bumped on every start and cancel, so a stopped scan can never write state again. */
    @Volatile private var generation = 0

    private fun launch(source: ScanSource, body: suspend (Collector) -> ScanState) {
        if (job?.isActive == true) return
        val gen = ++generation
        pendingSeen = emptyList()
        _state.value = ScanState.Running(0, 0, emptyList(), source)
        job = scope.launch(Dispatchers.IO) {
            val result = try {
                val a = atlas()
                val c = Collector(a, gen, source)
                when (val r = body(c)) {
                    is ScanState.Done -> if (c.all.size == 0) r else {
                        val (trips, updates) = runCatching { findTrips(c.all, a) }.getOrElse { e ->
                            if (e is CancellationException) throw e
                            android.util.Log.w("Stamp", "Could not find trips", e)
                            emptyList<FoundTrip>() to emptyList()
                        }
                        r.copy(trips = trips, updates = updates)
                    }
                    else -> r
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ScanState.Failed(e.message ?: e.javaClass.simpleName, source)
            }
            publish(gen, result)
        }
    }

    private suspend fun findTrips(points: PhotoPoints, atlas: Atlas): Pair<List<FoundTrip>, List<TripUpdate>> {
        val p = places() ?: return emptyList<FoundTrip>() to emptyList()
        val index = towns ?: TownIndex(p.byId.values).also { towns = it }
        return matchTrips(points.toList(), atlas, p, visits(), split(), townIndex = index)
    }

    private fun publish(gen: Int, s: ScanState) {
        if (gen == generation) _state.value = s
    }

    /** Turns photo points into countries and keeps the first and last date per country. */
    private inner class Collector(private val atlas: Atlas, private val gen: Int, private val source: ScanSource) {
        private val spans = HashMap<String, LongArray>()
        private val points = ArrayList<SeenPoint>()
        val all = PhotoPoints()

        /** Hands the positions found so far to be kept. */
        fun keep() {
            if (points.isEmpty()) return
            val batch = ArrayList(points)
            points.clear()
            runCatching { onPoints(batch) }
        }

        // Photos cluster: hundreds from one city. Cache lookups on a ~100 m grid, fine enough
        // that a cell straddling a border is rare, and remember misses too.
        private val cache = HashMap<Long, String?>()
        var located = 0
            private set

        fun add(lat: Double, lon: Double, ms: Long) {
            located++
            points += SeenPoint(ms, lat, lon, SeenFrom.Photo)
            if (ms > 0) all.add(ms, lat, lon)
            val key = (lat * 1000).roundToInt().toLong() * 1_000_000 + (lon * 1000).roundToInt()
            val id = if (cache.containsKey(key)) cache[key] else atlas.locate(lat, lon)?.id.also { cache[key] = it }
            id ?: return
            val span = spans.getOrPut(if (split()) id else atlas.countryOf(id)) { longArrayOf(Long.MAX_VALUE, Long.MIN_VALUE) }
            if (ms > 0) {
                span[0] = minOf(span[0], ms)
                span[1] = maxOf(span[1], ms)
            }
        }

        fun found(): List<Found> = spans.mapNotNull { (id, s) ->
            val c = atlas.byId[id] ?: return@mapNotNull null
            val first = if (s[0] == Long.MAX_VALUE) 0 else s[0]
            val last = if (s[1] == Long.MIN_VALUE) 0 else s[1]
            Found(c, PhotoEvidence(first, last))
        }.sortedByDescending { it.evidence.lastMs }

        fun progress(checked: Int, total: Int) {
            // Handed over in large batches: each one redraws the heat map.
            if (points.size >= 20_000) keep()
            publish(gen, ScanState.Running(checked, total, found(), source))
        }

        fun done(total: Int): ScanState.Done {
            keep()
            return ScanState.Done(found(), total, located, source)
        }
    }

    private suspend fun scanDevice(c: Collector): ScanState {
        // Without this Android hands out photos with their location removed, and every
        // photo would look like it has none.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            context.checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) {
            return ScanState.Failed("Android is not letting Stamp see where photos were taken. Allow photo access again and pick Allow all.")
        }
        return scanPhotos(listPhotos(), c)
    }

    /** Reads photos in parallel batches, publishing progress after each batch. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun scanPhotos(photos: List<Photo>, c: Collector): ScanState {
        val pool = Dispatchers.IO.limitedParallelism(PARALLEL)
        photos.chunked(BATCH).forEachIndexed { b, batch ->
            coroutineContext.ensureActive()
            val points = coroutineScope {
                batch.map { p ->
                    async(pool) {
                        val exif = readExif(p.uri)
                        val ll = exif?.latLong ?: return@async null
                        Triple(ll[0], ll[1], PhotoTime.of(exif.clock, p.galleryMs))
                    }
                }.awaitAll()
            }
            points.forEach { it?.let { (lat, lon, ms) -> c.add(lat, lon, ms) } }
            c.progress(minOf((b + 1) * BATCH, photos.size), photos.size)
        }
        return c.done(photos.size)
    }

    private fun fileSize(uri: Uri): Long = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize } ?: -1L
    }.getOrDefault(-1L)

    /** [galleryMs] is when the gallery says it was taken, 0 when it does not know. */
    private class Photo(val uri: Uri, val galleryMs: Long)

    private fun listPhotos(): List<Photo> {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_TAKEN,
        )
        val out = ArrayList<Photo>()
        context.contentResolver.query(collection, projection, null, null, null)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            while (c.moveToNext()) {
                out += Photo(ContentUris.withAppendedId(collection, c.getLong(idCol)), c.getLong(takenCol))
            }
        }
        return out
    }

    /** [clock] is the time on the camera's own clock, as EXIF writes it. */
    private class Exif(val latLong: DoubleArray?, val clock: String?)

    /** Position and capture time from EXIF. Null when the file cannot be read. */
    private fun readExif(uri: Uri): Exif? {
        // Android strips location from photos unless the original is asked for, which needs
        // ACCESS_MEDIA_LOCATION.
        val original = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.setRequireOriginal(uri) else uri
        return read(original)
    }

    private fun read(uri: Uri): Exif? = runCatching {
        context.contentResolver.openInputStream(uri)?.use {
            val e = ExifInterface(it)
            Exif(
                latLong = e.latLong?.takeUnless { ll -> ll[0] == 0.0 && ll[1] == 0.0 },
                clock = e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: e.getAttribute(ExifInterface.TAG_DATETIME),
            )
        }
    }.getOrNull()

    private companion object {
        const val BATCH = 64
        const val PARALLEL = 6
    }
}
