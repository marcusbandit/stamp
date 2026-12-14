package com.marcusrosado.stamp

import com.marcusrosado.stamp.data.Atlas
import com.marcusrosado.stamp.data.PhotoEvidence
import com.marcusrosado.stamp.data.Places
import com.marcusrosado.stamp.data.Seen
import com.marcusrosado.stamp.data.SeenFrom
import com.marcusrosado.stamp.data.SeenPoint
import com.marcusrosado.stamp.data.TravelState
import com.marcusrosado.stamp.data.VisitStore
import com.marcusrosado.stamp.data.mergeBackup
import com.marcusrosado.stamp.scan.Timeline
import com.marcusrosado.stamp.scan.TimelineEntry
import com.marcusrosado.stamp.scan.TimelineFormatException
import com.marcusrosado.stamp.scan.TimelineKind
import com.marcusrosado.stamp.scan.analyzeTimeline
import com.marcusrosado.stamp.ui.timelineEvidenceLine
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class TimelineTest {
    private val utc = ZoneOffset.UTC

    /** Tiny invented atlas with three rectangular countries far apart. */
    private fun inventedAtlas(): Atlas {
        fun poly(id: String, a2: String, name: String, lat0: Double, lon0: Double, lat1: Double, lon1: Double) =
            """{"type":"Feature","properties":{"id":"$id","a2":"$a2","name":"$name","continent":"Test","un":true,"lx":${(lon0 + lon1) / 2},"ly":${(lat0 + lat1) / 2}},"geometry":{"type":"Polygon","coordinates":[[[$lon0,$lat0],[$lon1,$lat0],[$lon1,$lat1],[$lon0,$lat1],[$lon0,$lat0]]]}}"""
        val geoJson = """{"type":"FeatureCollection","features":[
            ${poly("AAA", "AA", "Homeland", 9.0, 9.0, 11.0, 11.0)},
            ${poly("BBB", "BB", "Bayland", 11.5, 13.5, 13.0, 15.0)},
            ${poly("CCC", "CC", "Farland", -21.0, 99.0, -19.0, 101.0)}
        ]}"""
        return Atlas.parse(geoJson)
    }

    private fun inventedPlaces(): Places {
        val tsv = listOf(
            "1\tHometown\tHometown\tAA\t01\t10.0\t10.0\t50000",
            "2\tBaytown\tBaytown\tBB\t01\t12.0\t14.0\t200000",
            "3\tHillville\tHillville\tBB\t02\t12.3\t14.4\t15000",
            "4\tFarport\tFarport\tCC\t01\t-20.0\t100.0\t90000",
        ).joinToString("\n")
        return Places.read(java.io.StringReader(tsv).buffered(), java.io.StringReader("").buffered())
    }

    private fun iso(day: LocalDate, hour: Int): String =
        day.atTime(hour, 0).atOffset(utc).toString()

    private fun visitJson(start: String, end: String, lat: Double, lon: Double, prob: Double? = null, hierarchy: Int = 0): String {
        val probPart = if (prob != null) """"probability": $prob,""" else ""
        return """{
            "startTime": "$start",
            "endTime": "$end",
            "visit": {
                "hierarchyLevel": $hierarchy,
                $probPart
                "topCandidate": {
                    "placeId": "invented-place",
                    "semanticType": "UNKNOWN",
                    "placeLocation": { "latLng": "$lat°, $lon°" }
                }
            }
        }"""
    }

    private fun inventedTimelineJson(): String {
        val base = LocalDate.of(2024, 3, 1)
        val segments = ArrayList<String>()
        // 25 days at Hometown so home is detected cleanly.
        for (i in 0 until 25) {
            val d = base.plusDays(i.toLong())
            segments += visitJson(iso(d, 9), iso(d, 18), 10.0, 10.0, prob = 0.96)
        }
        // A 4-day trip to Bayland: 3 visits in Baytown (0.90, 0.95, 0.85) + 1 visit in Hillville (0.40).
        // Use 7-decimal rounding-boundary coords to also test seen.tsv reload deduplication.
        val tripStart = base.plusDays(26)
        segments += visitJson(iso(tripStart, 10), iso(tripStart, 15), 12.0009901, 14.0009901, prob = 0.90)
        // A nested sub-visit (hierarchyLevel = 1) must be skipped so it does not double-count.
        segments += visitJson(iso(tripStart, 11), iso(tripStart, 12), 12.0, 14.0, prob = 0.50, hierarchy = 1)
        segments += visitJson(iso(tripStart.plusDays(1), 9), iso(tripStart.plusDays(1), 17), 12.01, 14.01, prob = 0.95)
        segments += visitJson(iso(tripStart.plusDays(2), 10), iso(tripStart.plusDays(2), 14), 12.0, 14.0, prob = 0.85)
        segments += visitJson(iso(tripStart.plusDays(3), 10), iso(tripStart.plusDays(3), 16), 12.3, 14.4, prob = 0.40)
        // A stray timelinePath point in Farland with zero visits (e.g., noisy GPS/flyover).
        val strayDay = base.plusDays(40)
        segments += """{
            "timelinePath": [
                { "point": "-20.0\u00b0, 100.0\u00b0", "durationMinutesOffsetFromStartTime": "15" }
            ],
            "startTime": "${iso(strayDay, 12)}",
            "endTime": "${iso(strayDay, 13)}"
        }"""
        // Back home.
        segments += visitJson(iso(base.plusDays(42), 9), iso(base.plusDays(42), 18), 10.0, 10.0, prob = 0.94)

        return """{
            "semanticSegments": [${segments.joinToString(",")}],
            "rawSignals": [{"position": {"LatLng": "10.0°, 10.0°"}, "nested": [1, true, null, {"a": "b"}]}],
            "userLocationProfile": {"frequentPlaces": [{"placeId": "home"}]}
        }"""
    }

    @Test fun parsesCoordinateFormatsAndRejectsInvalidOnes() {
        assertEquals(52.3728 to 4.8936, Timeline.parseLatLng("52.3728°, 4.8936°"))
        assertEquals(-33.8688 to 151.2093, Timeline.parseLatLng("-33.8688°, 151.2093°"))
        assertEquals(12.0 to 14.0, Timeline.parseLatLng("geo:12.0,14.0"))
        assertEquals(12.0 to 14.0, Timeline.parseLatLng("12.0, 14.0"))
        assertNull(Timeline.parseLatLng("0.0°, 0.0°"))
        assertNull(Timeline.parseLatLng("95.0°, 10.0°"))
        assertNull(Timeline.parseLatLng("10.0°, 185.0°"))
        assertNull(Timeline.parseLatLng("not a coordinate"))
    }

    @Test fun streamsVisitsActivitiesAndPathsIncludingBomAndStringProbability() {
        val json = "\uFEFF" + """{
            "semanticSegments": [
                {
                    "startTime": "2024-05-01T08:00:00.000+02:00",
                    "endTime": "2024-05-01T10:00:00.000+02:00",
                    "visit": {
                        "hierarchyLevel": "0",
                        "probability": "0.85",
                        "topCandidate": {
                            "placeLocation": { "latLng": "12.0°, 14.0°" }
                        }
                    }
                },
                {
                    "startTime": "2024-05-01T10:00:00Z",
                    "endTime": "2024-05-01T11:00:00Z",
                    "activity": {
                        "start": { "latLng": "12.0°, 14.0°" },
                        "end": { "latLng": "12.3°, 14.4°" },
                        "probability": 0.77
                    },
                    "timelinePath": [
                        { "point": "12.1°, 14.1°", "time": "2024-05-01T10:20:00Z" },
                        { "point": "12.2°, 14.2°", "durationMinutesOffsetFromStartTime": "40" }
                    ]
                },
                {
                    "startTime": "2024-05-02T09:00:00Z",
                    "endTime": "2024-05-02T12:00:00Z",
                    "visit": {
                        "topCandidate": {
                            "placeLocation": { "latLng": "12.3°, 14.4°" }
                        }
                    }
                }
            ]
        }"""
        val entries = ArrayList<TimelineEntry>()
        val summary = Timeline.read(ByteArrayInputStream(json.toByteArray())) { entries += it }
        assertEquals(3, summary.segments)
        assertEquals(2, summary.visits)
        assertEquals(2, summary.activities)
        assertEquals(2, summary.pathPoints)

        val firstVisit = entries.first { it.kind == TimelineKind.Visit }
        assertEquals(12.0, firstVisit.lat, 1e-6)
        assertEquals(14.0, firstVisit.lon, 1e-6)
        assertEquals(0.85, firstVisit.probability!!, 1e-6)

        val noProbVisit = entries.last { it.kind == TimelineKind.Visit }
        assertNull(noProbVisit.probability)

        val paths = entries.filter { it.kind == TimelineKind.Path }
        assertEquals(Instant.parse("2024-05-01T10:20:00Z").toEpochMilli(), paths[0].startMs)
        assertEquals(Instant.parse("2024-05-01T10:40:00Z").toEpochMilli(), paths[1].startMs)
    }

    @Test fun brokenFilesFailWithClearMessage() {
        val broken = listOf(
            "",
            "not json at all",
            """{"semanticSegments": [{"startTime": "2024-01-01T00:00:00Z"""",
            """{"semanticSegments": []} trailing""",
        )
        for (raw in broken) {
            try {
                Timeline.read(ByteArrayInputStream(raw.toByteArray())) {}
                fail("Expected TimelineFormatException for: $raw")
            } catch (e: TimelineFormatException) {
                assertEquals(Timeline.BROKEN_JSON, e.message)
            }
        }
    }

    @Test fun unknownAndLegacyFormatsFailWithClearMessages() {
        val legacyTakeout = listOf(
            """{"locations": [{"latitudeE7": 120000000, "longitudeE7": 140000000}]}""",
            """{"timelineObjects": [{"placeVisit": {}}]}""",
        )
        for (raw in legacyTakeout) {
            try {
                Timeline.read(ByteArrayInputStream(raw.toByteArray())) {}
                fail("Expected TimelineFormatException for legacy format")
            } catch (e: TimelineFormatException) {
                assertEquals(Timeline.LEGACY_TAKEOUT, e.message)
            }
        }

        val unknown = listOf(
            """[{"startTime": "2024-05-01T10:00:00Z"}]""",
            """{"version": 1, "countries": {}}""",
            """{"semanticSegments": "not an array"}""",
        )
        for (raw in unknown) {
            try {
                Timeline.read(ByteArrayInputStream(raw.toByteArray())) {}
                fail("Expected TimelineFormatException for unknown format: $raw")
            } catch (e: TimelineFormatException) {
                assertEquals(Timeline.NOT_ANDROID_TIMELINE, e.message)
            }
        }
    }

    @Test fun emptyAndroidExportIsRecognisedWithZeroEntries() {
        val entries = ArrayList<TimelineEntry>()
        val summary = Timeline.read(ByteArrayInputStream("""{"semanticSegments":[]}""".toByteArray())) { entries += it }
        assertEquals(0, summary.segments)
        assertTrue(entries.isEmpty())
    }

    @Test fun analyzesCountriesVisitsConfidenceTownsAndTrips() {
        val atlas = inventedAtlas()
        val places = inventedPlaces()
        val json = inventedTimelineJson()

        val result = analyzeTimeline(
            ByteArrayInputStream(json.toByteArray()),
            atlas, places, emptyMap(), split = true, zone = utc,
        )

        val byId = result.found.associateBy { it.country.id }
        assertEquals(setOf("AAA", "BBB", "CCC"), byId.keys)

        // Bayland: 4 top-level visits (hierarchyLevel=1 skipped), mean confidence (0.90+0.95+0.85+0.40)/4 = 0.775.
        val bbb = byId.getValue("BBB")
        assertEquals(4, bbb.visits)
        assertEquals(0.775, bbb.confidence!!, 1e-6)
        assertFalse(bbb.pathOnly)

        // Farland: path-only (0 visits, no confidence).
        val ccc = byId.getValue("CCC")
        assertEquals(0, ccc.visits)
        assertNull(ccc.confidence)
        assertTrue(ccc.pathOnly)

        // One trip found in Bayland with Baytown (3 visits, 90%) and Hillville (1 visit, 40%).
        assertEquals(1, result.trips.size)
        val trip = result.trips.single()
        assertEquals("BBB", trip.land)
        assertEquals(4, trip.visits)
        assertEquals(0.775, trip.confidence!!, 1e-6)
        assertEquals(listOf("Baytown", "Hillville"), trip.stops.map { it.city.name })
        assertEquals(listOf("BBB", "BBB"), trip.stops.map { it.land })
        assertEquals(3, trip.stops[0].visits)
        assertEquals(0.90, trip.stops[0].confidence!!, 1e-6)
        assertEquals(1, trip.stops[1].visits)
        assertEquals(0.40, trip.stops[1].confidence!!, 1e-6)

        // Check evidence line formatting (normalising non-breaking spaces used to avoid orphan wraps).
        val bbbLine = timelineEvidenceLine(bbb.evidence, bbb.visits, bbb.confidence, bbb.pathOnly).replace('\u00A0', ' ')
        assertTrue(bbbLine.contains("4 visits"))
        assertTrue(bbbLine.contains("78% confidence"))
        val cccLine = timelineEvidenceLine(ccc.evidence, ccc.visits, ccc.confidence, ccc.pathOnly).replace('\u00A0', ' ')
        assertTrue(cccLine.contains("path only"))
        assertFalse(cccLine.contains("confidence"))
    }

    @Test fun importingTheSameFileTwiceDuplicatesNothing() {
        val dir = Files.createTempDirectory("stamp-timeline-dup").toFile().apply { deleteOnExit() }
        val store = VisitStore(File(dir, "visits.json"))
        val seen = Seen(File(dir, "seen.tsv"))
        val atlas = inventedAtlas()
        val places = inventedPlaces()
        val bytes = inventedTimelineJson().toByteArray()

        // First import: user unticks CCC (path-only stray), keeps AAA and BBB + the Bayland trip.
        val first = analyzeTimeline(ByteArrayInputStream(bytes), atlas, places, store.visits.value, split = true, zone = utc)
        val kept = setOf("AAA", "BBB")
        store.addFromPhotos(first.found.filter { it.country.id in kept }.associate { it.country.id to it.evidence }, kept)
        store.addFoundTrips(first.trips)
        val addedPoints1 = seen.add(first.seenPoints.mapNotNull { (id, pt) -> if (id in kept) pt else null })
        assertTrue(addedPoints1 > 0)
        assertNull("Unticked country must not be saved", store.visits.value["CCC"])
        assertEquals(1, store.visits.value.getValue("BBB").trips.size)
        assertEquals(listOf("2", "3"), store.visits.value.getValue("BBB").trips.single().cities)

        // Second import of the exact same file, reloading VisitStore and Seen from disk as after restart.
        store.flush()
        val reopenedStore = VisitStore(File(dir, "visits.json"))
        val reopenedSeen = Seen(File(dir, "seen.tsv")).apply { load() }
        val visitsBefore = reopenedStore.visits.value
        val seenBefore = reopenedSeen.points.value
        val second = analyzeTimeline(ByteArrayInputStream(bytes), atlas, places, reopenedStore.visits.value, split = true, zone = utc)
        assertTrue("Re-importing the same file must find no duplicate trips", second.trips.isEmpty())
        assertTrue("Re-importing the same file must find no duplicate trip updates", second.updates.isEmpty())
        reopenedStore.addFromPhotos(second.found.filter { it.country.id in kept }.associate { it.country.id to it.evidence }, emptySet())
        val addedPoints2 = reopenedSeen.add(second.seenPoints.mapNotNull { (id, pt) -> if (id in kept) pt else null })
        assertEquals(0, addedPoints2)
        assertEquals(visitsBefore, reopenedStore.visits.value)
        assertEquals(seenBefore, reopenedSeen.points.value)
    }

    @Test fun clockSkewedEndBeforeStartNeverInvertsEvidence() {
        val json = """{"semanticSegments":[{
            "startTime": "2024-05-02T12:00:00Z",
            "endTime": "2024-05-01T08:00:00Z",
            "visit": { "topCandidate": { "placeLocation": { "latLng": "12.0°, 14.0°" } } }
        }]}"""
        val entries = ArrayList<TimelineEntry>()
        Timeline.read(ByteArrayInputStream(json.toByteArray())) { entries += it }
        val e = entries.single()
        assertEquals(e.startMs, e.endMs)
        val analysis = analyzeTimeline(ByteArrayInputStream(json.toByteArray()), inventedAtlas(), inventedPlaces(), emptyMap(), split = true, zone = utc)
        val ev = analysis.found.single().evidence
        assertTrue(ev.lastMs >= ev.firstMs)
    }

    @Test fun dataFromEarlierTakeoutImportSurvivesUpdateAndBackupRestore() {
        val dir = Files.createTempDirectory("stamp-takeout-legacy").toFile().apply { deleteOnExit() }
        val visitsFile = File(dir, "visits.json")
        val seenFile = File(dir, "seen.tsv")

        // Simulate data saved by an older version with a Google Photos Takeout import:
        // visits.json has marked countries, photo evidence and a trip; seen.tsv has "\tg" points.
        val oldStore = VisitStore(visitsFile)
        val takeoutEvidence = PhotoEvidence(1_680_000_000_000L, 1_681_000_000_000L)
        oldStore.addFromPhotos(mapOf("CCC" to takeoutEvidence), mark = setOf("CCC"))
        oldStore.addCity("CCC", oldStore.visits.value.getValue("CCC").trips.single().id, "4")
        oldStore.flush()

        seenFile.writeText(
            "1680000000000\t-20.0000\t100.0000\tg\n" +
                "1680100000000\t10.0000\t10.0000\tp\n",
        )

        // Reopen store and seen as after the app update: everything from Takeout survives.
        val reopenedStore = VisitStore(visitsFile)
        val reopenedSeen = Seen(seenFile).apply { load() }
        assertEquals(TravelState.Visited, reopenedStore.visits.value["CCC"]?.state)
        assertEquals(takeoutEvidence, reopenedStore.visits.value["CCC"]?.evidence)
        assertEquals(listOf("4"), reopenedStore.visits.value["CCC"]?.cities)
        assertEquals(2, reopenedSeen.points.value.size)
        assertTrue(reopenedSeen.points.value.any { it.from == SeenFrom.GooglePhotos })

        // An old backup containing "\tg" heat-map lines still restores and merges cleanly.
        val oldBackup = JSONObject(reopenedStore.backup())
            .put("seen", JSONArray(listOf("1680000000000\t-20.0000\t100.0000\tg", "1680100000000\t10.0000\t10.0000\tp")))
            .toString()
        val restoredStore = VisitStore(File(dir, "restored-visits.json"))
        val restoredSeen = Seen(File(dir, "restored-seen.tsv"))
        assertTrue(restoredStore.restore(oldBackup))
        restoredSeen.restore(JSONObject(oldBackup).getJSONArray("seen"))
        assertEquals(TravelState.Visited, restoredStore.visits.value["CCC"]?.state)
        assertEquals(listOf("4"), restoredStore.visits.value["CCC"]?.cities)
        assertTrue(restoredSeen.points.value.any { it.from == SeenFrom.GooglePhotos })

        val mergedStore = VisitStore(File(dir, "merged-visits.json"))
        val mergedSeen = Seen(File(dir, "merged-seen.tsv"))
        assertTrue((mergeBackup(mergedStore, mergedSeen, oldBackup) ?: 0) > 0)
        assertEquals(TravelState.Visited, mergedStore.visits.value["CCC"]?.state)
        assertTrue(mergedSeen.points.value.any { it.from == SeenFrom.GooglePhotos })
    }

    @Test fun streamsLargeFileWithProgressCallbacks() {
        val sb = StringBuilder(2_000_000)
        sb.append("""{"semanticSegments":[""")
        val base = LocalDate.of(2020, 1, 1)
        val count = 10_000
        for (i in 0 until count) {
            if (i > 0) sb.append(',')
            val d = base.plusDays((i % 1000).toLong())
            sb.append(visitJson(iso(d, 10), iso(d, 11), 12.0, 14.0, prob = 0.9))
        }
        sb.append("""],"rawSignals":[""")
        for (i in 0 until 2000) {
            if (i > 0) sb.append(',')
            sb.append("""{"position":{"latLng":"12.0°, 14.0°"}}""")
        }
        sb.append("]}")

        var progressCalls = 0
        var lastBytes = 0L
        var entries = 0
        val summary = Timeline.read(
            ByteArrayInputStream(sb.toString().toByteArray()),
            onProgress = { b -> progressCalls++; assertTrue(b >= lastBytes); lastBytes = b },
        ) { entries++ }

        assertEquals(count, summary.segments)
        assertEquals(count, summary.visits)
        assertEquals(count, entries)
        assertTrue(progressCalls > 10)
    }

    @Test fun photoEvidenceMergeWidensSpan() {
        val a = PhotoEvidence(firstMs = 200, lastMs = 500)
        assertEquals(PhotoEvidence(100, 500), a.merge(PhotoEvidence(100, 300)))
        assertEquals(PhotoEvidence(200, 900), a.merge(PhotoEvidence(0, 900)))
    }
}
