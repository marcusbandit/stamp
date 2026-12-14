package com.marcusrosado.stamp.scan

import java.io.BufferedReader
import java.io.FilterInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.time.Instant
import java.time.OffsetDateTime

/** What kind of segment a Timeline entry came from. */
enum class TimelineKind { Visit, Activity, Path }

/**
 * One located entry from an Android Google Maps Timeline export (`semanticSegments`).
 * [startMs] and [endMs] are epoch ms (0 when unknown); [probability] is Google's 0..1 confidence
 * when the file gives one.
 */
data class TimelineEntry(
    val lat: Double,
    val lon: Double,
    val startMs: Long,
    val endMs: Long,
    val kind: TimelineKind,
    val probability: Double? = null,
)

/** Thrown when a chosen file is damaged JSON or not an Android Timeline export. */
class TimelineFormatException(message: String) : IllegalArgumentException(message)

/**
 * Streams an Android on-device Google Maps Timeline export (`Timeline.json`), exported from
 * Settings, Location, Location services, Timeline, Export Timeline data.
 *
 * The file has a top-level `semanticSegments` array holding visits, activities and timeline paths,
 * plus `rawSignals` and `userLocationProfile` which are skipped without allocating them, so files
 * of tens or hundreds of megabytes stay within a small fixed memory budget.
 */
object Timeline {

    data class Summary(
        val segments: Int,
        val visits: Int,
        val activities: Int,
        val pathPoints: Int,
    )

    /**
     * Streams [input], calling [onEntry] for each located visit, activity endpoint or path point
     * in `semanticSegments`. [onProgress] receives bytes read so far every few segments.
     * Throws [TimelineFormatException] with a clear message on broken JSON or unrecognised formats.
     */
    fun read(
        input: InputStream,
        onProgress: (bytesRead: Long) -> Unit = {},
        onEntry: (TimelineEntry) -> Unit,
    ): Summary {
        val counting = CountingInputStream(input)
        val reader = JsonStream(BufferedReader(InputStreamReader(counting, Charsets.UTF_8), 64 * 1024)) {
            onProgress(counting.bytesRead)
        }
        val first = try {
            reader.peek()
        } catch (e: JsonSyntaxException) {
            throw TimelineFormatException(BROKEN_JSON)
        }
        when (first) {
            Token.BEGIN_ARRAY -> throw TimelineFormatException(NOT_ANDROID_TIMELINE)
            Token.BEGIN_OBJECT -> Unit
            else -> throw TimelineFormatException(BROKEN_JSON)
        }

        var sawSemanticSegments = false
        var sawLegacyTakeout = false
        var segments = 0
        var visits = 0
        var activities = 0
        var pathPoints = 0

        try {
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "semanticSegments" -> {
                        if (reader.peek() != Token.BEGIN_ARRAY) throw TimelineFormatException(NOT_ANDROID_TIMELINE)
                        sawSemanticSegments = true
                        reader.beginArray()
                        while (reader.hasNext()) {
                            if (reader.peek() != Token.BEGIN_OBJECT) {
                                reader.skipValue()
                                continue
                            }
                            segments++
                            val counts = readSegment(reader, onEntry)
                            visits += counts.visits
                            activities += counts.activities
                            pathPoints += counts.pathPoints
                            if (segments % PROGRESS_EVERY == 0) onProgress(counting.bytesRead)
                        }
                        reader.endArray()
                        onProgress(counting.bytesRead)
                    }
                    "locations", "timelineObjects" -> {
                        sawLegacyTakeout = true
                        reader.skipValue()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            if (reader.peek() != Token.EOF) throw TimelineFormatException(BROKEN_JSON)
        } catch (e: TimelineFormatException) {
            throw e
        } catch (e: JsonSyntaxException) {
            throw TimelineFormatException(BROKEN_JSON)
        }

        if (!sawSemanticSegments) {
            throw TimelineFormatException(if (sawLegacyTakeout) LEGACY_TAKEOUT else NOT_ANDROID_TIMELINE)
        }
        return Summary(segments, visits, activities, pathPoints)
    }

    private class SegmentCounts(val visits: Int, val activities: Int, val pathPoints: Int)

    private class VisitData(
        val hierarchyLevel: Int,
        val lat: Double,
        val lon: Double,
        val probability: Double?,
    )

    private class ActivityData(
        val start: Pair<Double, Double>?,
        val end: Pair<Double, Double>?,
        val probability: Double?,
    )

    private class PathPointData(
        val lat: Double,
        val lon: Double,
        val timeMs: Long,
        val offsetMinutes: Long?,
    )

    private fun readSegment(reader: JsonStream, onEntry: (TimelineEntry) -> Unit): SegmentCounts {
        var startMs = 0L
        var endMs = 0L
        var visit: VisitData? = null
        var activity: ActivityData? = null
        var path: MutableList<PathPointData>? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "startTime" -> startMs = parseTimeMs(reader.nextStringOrNull())
                "endTime" -> endMs = parseTimeMs(reader.nextStringOrNull())
                "visit" -> visit = if (reader.peek() == Token.BEGIN_OBJECT) readVisit(reader) else { reader.skipValue(); null }
                "activity" -> activity = if (reader.peek() == Token.BEGIN_OBJECT) readActivity(reader) else { reader.skipValue(); null }
                "timelinePath" -> if (reader.peek() == Token.BEGIN_ARRAY) {
                    path = readTimelinePath(reader)
                } else reader.skipValue()
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        var vCount = 0
        var aCount = 0
        var pCount = 0

        // Only top-level visits (hierarchyLevel 0): sub-visits sit inside a parent visit and would
        // double-count the same stay.
        if (visit != null && visit.hierarchyLevel == 0) {
            val end = if (endMs > startMs) endMs else startMs
            onEntry(TimelineEntry(visit.lat, visit.lon, startMs, end, TimelineKind.Visit, visit.probability))
            vCount++
        }

        if (activity != null) {
            val startPt = activity.start
            val endPt = activity.end
            if (startPt != null) {
                onEntry(TimelineEntry(startPt.first, startPt.second, startMs, startMs, TimelineKind.Activity, activity.probability))
                aCount++
            }
            if (endPt != null) {
                val end = if (endMs > startMs) endMs else startMs
                onEntry(TimelineEntry(endPt.first, endPt.second, end, end, TimelineKind.Activity, activity.probability))
                aCount++
            }
        }

        if (path != null) {
            for (pt in path) {
                val t = when {
                    pt.timeMs > 0 -> pt.timeMs
                    startMs > 0 && pt.offsetMinutes != null -> startMs + pt.offsetMinutes * 60_000L
                    else -> startMs
                }
                onEntry(TimelineEntry(pt.lat, pt.lon, t, t, TimelineKind.Path, null))
                pCount++
            }
        }

        return SegmentCounts(vCount, aCount, pCount)
    }

    private fun readVisit(reader: JsonStream): VisitData? {
        var hierarchy = 0
        var prob: Double? = null
        var topProb: Double? = null
        var coords: Pair<Double, Double>? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "hierarchyLevel" -> hierarchy = reader.nextIntOrDefault(0)
                "probability" -> prob = validProb(reader.nextDoubleOrNull())
                "topCandidate" -> if (reader.peek() == Token.BEGIN_OBJECT) {
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "probability" -> topProb = validProb(reader.nextDoubleOrNull())
                            "placeLocation" -> coords = readLocation(reader)
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                } else reader.skipValue()
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        val c = coords ?: return null
        return VisitData(hierarchy, c.first, c.second, prob ?: topProb)
    }

    private fun readActivity(reader: JsonStream): ActivityData? {
        var start: Pair<Double, Double>? = null
        var end: Pair<Double, Double>? = null
        var prob: Double? = null
        var topProb: Double? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "start" -> start = readLocation(reader)
                "end" -> end = readLocation(reader)
                "probability" -> prob = validProb(reader.nextDoubleOrNull())
                "topCandidate" -> if (reader.peek() == Token.BEGIN_OBJECT) {
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "probability" -> topProb = validProb(reader.nextDoubleOrNull())
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                } else reader.skipValue()
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        if (start == null && end == null) return null
        return ActivityData(start, end, prob ?: topProb)
    }

    private fun readTimelinePath(reader: JsonStream): MutableList<PathPointData> {
        val out = ArrayList<PathPointData>()
        reader.beginArray()
        while (reader.hasNext()) {
            if (reader.peek() != Token.BEGIN_OBJECT) {
                reader.skipValue()
                continue
            }
            var coords: Pair<Double, Double>? = null
            var timeMs = 0L
            var offsetMin: Long? = null
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "point" -> coords = reader.nextStringOrNull()?.let(::parseLatLng)
                    "time" -> timeMs = parseTimeMs(reader.nextStringOrNull())
                    "durationMinutesOffsetFromStartTime" -> offsetMin = reader.nextLongOrNull()
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            if (coords != null) out += PathPointData(coords.first, coords.second, timeMs, offsetMin)
        }
        reader.endArray()
        return out
    }

    /** Reads a `{ "latLng": "52.37°, 4.89°" }` object (or a bare coordinate string). */
    private fun readLocation(reader: JsonStream): Pair<Double, Double>? = when (reader.peek()) {
        Token.STRING -> reader.nextStringOrNull()?.let(::parseLatLng)
        Token.BEGIN_OBJECT -> {
            var coords: Pair<Double, Double>? = null
            var lat: Double? = null
            var lon: Double? = null
            var latE7: Long? = null
            var lonE7: Long? = null
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "latLng" -> coords = reader.nextStringOrNull()?.let(::parseLatLng)
                    "latitude" -> lat = reader.nextDoubleOrNull()
                    "longitude" -> lon = reader.nextDoubleOrNull()
                    "latitudeE7" -> latE7 = reader.nextLongOrNull()
                    "longitudeE7" -> lonE7 = reader.nextLongOrNull()
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            coords
                ?: (if (lat != null && lon != null) validCoords(lat, lon) else null)
                ?: (if (latE7 != null && lonE7 != null) validCoords(latE7 / 1e7, lonE7 / 1e7) else null)
        }
        else -> {
            reader.skipValue()
            null
        }
    }

    /**
     * Parses a coordinate string as Android writes it (`"52.3728°, 4.8936°"`), or `"geo:52.37,4.89"`
     * / `"52.37, 4.89"`. Null when out of range, malformed or `0.0, 0.0`.
     */
    fun parseLatLng(raw: String): Pair<Double, Double>? {
        val cleaned = raw.trim().removePrefix("geo:").removePrefix("GEO:")
        val comma = cleaned.indexOf(',')
        if (comma <= 0) return null
        val a = cleaned.substring(0, comma).trim().removeSuffix("°").trim().toDoubleOrNull() ?: return null
        val b = cleaned.substring(comma + 1).trim().removeSuffix("°").trim().toDoubleOrNull() ?: return null
        return validCoords(a, b)
    }

    /** Parses an ISO-8601 timestamp with offset (or UTC `Z`) to epoch ms, or 0 when unreadable. */
    fun parseTimeMs(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        return runCatching { OffsetDateTime.parse(raw).toInstant().toEpochMilli() }
            .recoverCatching { Instant.parse(raw).toEpochMilli() }
            .getOrDefault(0L)
    }

    private fun validCoords(lat: Double, lon: Double): Pair<Double, Double>? {
        if (!lat.isFinite() || !lon.isFinite()) return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        if (lat == 0.0 && lon == 0.0) return null
        return lat to lon
    }

    private fun validProb(p: Double?): Double? = p?.takeIf { it.isFinite() && it in 0.0..1.0 }

    private const val PROGRESS_EVERY = 64

    const val LEGACY_TAKEOUT =
        "This looks like an older Google Takeout file. Export Timeline from your phone's Settings instead."
    const val NOT_ANDROID_TIMELINE =
        "This file is not an Android Timeline export. Export Timeline data from Settings, Location, Location services, Timeline."
    const val BROKEN_JSON =
        "This file could not be read as JSON. Export Timeline data again and pick the JSON file."

    private class CountingInputStream(input: InputStream) : FilterInputStream(input) {
        @Volatile var bytesRead = 0L
            private set

        override fun read(): Int = super.read().also { if (it >= 0) bytesRead++ }

        override fun read(b: ByteArray, off: Int, len: Int): Int =
            super.read(b, off, len).also { if (it > 0) bytesRead += it }
    }

    private enum class Token {
        BEGIN_OBJECT, END_OBJECT, BEGIN_ARRAY, END_ARRAY,
        NAME, STRING, NUMBER, BOOLEAN, NULL, EOF,
    }

    private class JsonSyntaxException(message: String) : RuntimeException(message)

    /**
     * Minimal, strict, constant-memory streaming JSON pull parser on a [Reader].
     * Works identically on Android and JVM unit tests with no external libraries.
     */
    private class JsonStream(
        private val reader: Reader,
        private val onTick: () -> Unit = {},
    ) {
        private var pushback = -2 // -2 means empty, -1 means EOF
        private var sp = 0
        private var peeked: Token? = null
        private var peekedString: String? = null

        // Scope states on the stack.
        private val EMPTY_DOC = 0
        private val NONEMPTY_DOC = 1
        private val EMPTY_OBJECT = 2
        private val DANGLING_NAME = 3
        private val NONEMPTY_OBJECT = 4
        private val EMPTY_ARRAY = 5
        private val NONEMPTY_ARRAY = 6

        private var scopes = IntArray(64).apply { this[0] = EMPTY_DOC }

        init {
            // Strip an optional UTF-8 BOM at the start of the file.
            val c = nextChar()
            if (c != 0xFEFF) pushback = c
        }

        private fun pushScope(s: Int) {
            if (sp + 1 >= scopes.size) scopes = scopes.copyOf(scopes.size * 2)
            scopes[++sp] = s
        }

        private fun nextChar(): Int {
            if (pushback != -2) {
                val c = pushback
                pushback = -2
                return c
            }
            return reader.read()
        }

        private fun nextNonWhitespace(): Int {
            while (true) {
                val c = nextChar()
                if (c != ' '.code && c != '\n'.code && c != '\r'.code && c != '\t'.code) return c
            }
        }

        fun peek(): Token {
            peeked?.let { return it }
            val t = doPeek()
            peeked = t
            return t
        }

        private fun doPeek(): Token {
            val scope = scopes[sp]
            when (scope) {
                EMPTY_ARRAY -> {
                    scopes[sp] = NONEMPTY_ARRAY
                    val c = nextNonWhitespace()
                    if (c == ']'.code) return Token.END_ARRAY
                    pushback = c
                }
                NONEMPTY_ARRAY -> {
                    val c = nextNonWhitespace()
                    when (c) {
                        ']'.code -> return Token.END_ARRAY
                        ','.code -> Unit
                        else -> throw JsonSyntaxException("Expected ',' or ']'")
                    }
                }
                EMPTY_OBJECT, NONEMPTY_OBJECT -> {
                    val c = nextNonWhitespace()
                    if (scope == EMPTY_OBJECT) {
                        if (c == '}'.code) return Token.END_OBJECT
                        pushback = c
                    } else {
                        when (c) {
                            '}'.code -> return Token.END_OBJECT
                            ','.code -> Unit
                            else -> throw JsonSyntaxException("Expected ',' or '}'")
                        }
                    }
                    val q = nextNonWhitespace()
                    if (q != '"'.code) throw JsonSyntaxException("Expected property name")
                    peekedString = readQuotedString()
                    val colon = nextNonWhitespace()
                    if (colon != ':'.code) throw JsonSyntaxException("Expected ':'")
                    scopes[sp] = DANGLING_NAME
                    return Token.NAME
                }
                DANGLING_NAME -> scopes[sp] = NONEMPTY_OBJECT
                EMPTY_DOC -> scopes[sp] = NONEMPTY_DOC
                NONEMPTY_DOC -> {
                    val c = nextNonWhitespace()
                    if (c == -1) return Token.EOF
                    throw JsonSyntaxException("Trailing data after JSON root")
                }
            }

            val c = nextNonWhitespace()
            return when (c) {
                -1 -> if (scope == NONEMPTY_DOC) Token.EOF else throw JsonSyntaxException("Unexpected end of input")
                '{'.code -> Token.BEGIN_OBJECT
                '['.code -> Token.BEGIN_ARRAY
                '"'.code -> {
                    peekedString = readQuotedString()
                    Token.STRING
                }
                't'.code -> { expectLiteral("rue"); peekedString = "true"; Token.BOOLEAN }
                'f'.code -> { expectLiteral("alse"); peekedString = "false"; Token.BOOLEAN }
                'n'.code -> { expectLiteral("ull"); peekedString = null; Token.NULL }
                '-'.code, in '0'.code..'9'.code -> {
                    peekedString = readNumberString(c)
                    Token.NUMBER
                }
                else -> throw JsonSyntaxException("Unexpected char: ${c.toChar()}")
            }
        }

        fun hasNext(): Boolean {
            val t = peek()
            return t != Token.END_OBJECT && t != Token.END_ARRAY && t != Token.EOF
        }

        fun beginObject() {
            if (peek() != Token.BEGIN_OBJECT) throw JsonSyntaxException("Expected '{'")
            peeked = null
            pushScope(EMPTY_OBJECT)
        }

        fun endObject() {
            if (peek() != Token.END_OBJECT) throw JsonSyntaxException("Expected '}'")
            peeked = null
            sp--
        }

        fun beginArray() {
            if (peek() != Token.BEGIN_ARRAY) throw JsonSyntaxException("Expected '['")
            peeked = null
            pushScope(EMPTY_ARRAY)
        }

        fun endArray() {
            if (peek() != Token.END_ARRAY) throw JsonSyntaxException("Expected ']'")
            peeked = null
            sp--
        }

        fun nextName(): String {
            if (peek() != Token.NAME) throw JsonSyntaxException("Expected name")
            peeked = null
            return peekedString!!
        }

        fun nextStringOrNull(): String? = when (peek()) {
            Token.STRING, Token.NUMBER, Token.BOOLEAN -> {
                peeked = null
                peekedString
            }
            Token.NULL -> {
                peeked = null
                null
            }
            else -> {
                skipValue()
                null
            }
        }

        fun nextDoubleOrNull(): Double? = nextStringOrNull()?.toDoubleOrNull()

        fun nextLongOrNull(): Long? = nextStringOrNull()?.let { s ->
            s.toLongOrNull() ?: s.toDoubleOrNull()?.toLong()
        }

        fun nextIntOrDefault(default: Int): Int = nextLongOrNull()?.toInt() ?: default

        /** Skips any JSON value iteratively without keeping its contents in memory. */
        fun skipValue() {
            var depth = 0
            var steps = 0
            do {
                when (peek()) {
                    Token.BEGIN_OBJECT -> { beginObject(); depth++ }
                    Token.END_OBJECT -> { endObject(); depth-- }
                    Token.BEGIN_ARRAY -> { beginArray(); depth++ }
                    Token.END_ARRAY -> { endArray(); depth-- }
                    Token.NAME -> {
                        peeked = null
                        peekedString = null
                        // Consume the value paired with this name next.
                    }
                    Token.STRING, Token.NUMBER, Token.BOOLEAN, Token.NULL -> {
                        peeked = null
                        peekedString = null
                    }
                    Token.EOF -> throw JsonSyntaxException("Unexpected EOF while skipping")
                }
                if (++steps and 0xFFF == 0) onTick()
            } while (depth > 0)
        }

        private fun expectLiteral(rest: String) {
            for (ch in rest) {
                if (nextChar() != ch.code) throw JsonSyntaxException("Malformed literal")
            }
        }

        private fun readQuotedString(): String {
            val sb = StringBuilder(32)
            while (true) {
                val c = nextChar()
                when {
                    c == -1 -> throw JsonSyntaxException("Unterminated string")
                    c == '"'.code -> return sb.toString()
                    c == '\\'.code -> sb.append(readEscape())
                    c < 0x20 -> throw JsonSyntaxException("Unescaped control character in string")
                    else -> sb.append(c.toChar())
                }
            }
        }

        private fun readEscape(): Char {
            return when (val c = nextChar()) {
                '"'.code -> '"'
                '\\'.code -> '\\'
                '/'.code -> '/'
                'b'.code -> '\b'
                'f'.code -> '\u000C'
                'n'.code -> '\n'
                'r'.code -> '\r'
                't'.code -> '\t'
                'u'.code -> {
                    var value = 0
                    repeat(4) {
                        val h = nextChar()
                        val d = when (h) {
                            in '0'.code..'9'.code -> h - '0'.code
                            in 'a'.code..'f'.code -> h - 'a'.code + 10
                            in 'A'.code..'F'.code -> h - 'A'.code + 10
                            else -> throw JsonSyntaxException("Bad unicode escape")
                        }
                        value = (value shl 4) or d
                    }
                    value.toChar()
                }
                else -> throw JsonSyntaxException("Bad escape")
            }
        }

        private fun readNumberString(first: Int): String {
            val sb = StringBuilder(16)
            sb.append(first.toChar())
            while (true) {
                val c = nextChar()
                if (c in '0'.code..'9'.code || c == '.'.code || c == 'e'.code || c == 'E'.code || c == '+'.code || c == '-'.code) {
                    sb.append(c.toChar())
                } else {
                    pushback = c
                    break
                }
            }
            val s = sb.toString()
            if (s.toDoubleOrNull() == null) throw JsonSyntaxException("Bad number: $s")
            return s
        }
    }
}
