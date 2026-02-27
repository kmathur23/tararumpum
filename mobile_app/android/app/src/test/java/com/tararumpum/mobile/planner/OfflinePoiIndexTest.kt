package com.tararumpum.mobile.planner

import kotlin.system.measureNanoTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflinePoiIndexTest {

    @Test
    fun nearQueryFiltersByCategory() {
        val index = OfflinePoiIndex.fromJson(sampleJson())
        val rows = index.queryNear(
            lat = 12.97,
            lon = 77.59,
            categories = setOf("restaurant"),
            radiusM = 6000,
            limit = 10,
        )

        assertTrue(rows.isNotEmpty())
        assertTrue(rows.all { it.category.contains("restaurant", ignoreCase = true) })
    }

    @Test
    fun alongRouteQueryReturnsClosestCandidates() {
        val index = OfflinePoiIndex.fromJson(sampleJson())
        val route = listOf(
            12.97 to 77.59,
            12.65 to 77.20,
            12.30 to 76.64,
        )
        val rows = index.queryAlongRoute(
            polyline = route,
            categories = setOf("hospital", "restaurant"),
            radiusM = 12000,
            samples = 4,
            limit = 6,
        )

        assertTrue(rows.isNotEmpty())
        assertTrue(rows.first().tags["distance_from_route_km"] != null)
    }

    @Test
    fun repeatedRouteQueriesMeetLatencyBudget() {
        val docs = buildLargeJson(1800)
        val index = OfflinePoiIndex.fromJson(docs)
        val route = listOf(
            12.97 to 77.59,
            12.80 to 77.40,
            12.52 to 76.89,
            12.30 to 76.64,
        )
        repeat(8) {
            index.queryAlongRoute(
                polyline = route,
                categories = setOf("restaurant", "hospital"),
                radiusM = 9000,
                samples = 6,
                limit = 10,
            )
        }
        val loops = 150
        val totalNs = measureNanoTime {
            repeat(loops) {
                index.queryAlongRoute(
                    polyline = route,
                    categories = setOf("restaurant", "hospital"),
                    radiusM = 9000,
                    samples = 6,
                    limit = 10,
                )
            }
        }
        val avgMs = (totalNs / 1_000_000.0) / loops.toDouble()
        println("OfflinePoiIndex avg route query latency: $avgMs ms")
        assertTrue("Offline route query is too slow: $avgMs ms", avgMs < 18.0)
    }

    @Test
    fun statsExposeIndexedPoints() {
        val index = OfflinePoiIndex.fromJson(sampleJson())
        val stats = index.stats()
        assertEquals(6, stats.points)
        assertTrue(stats.indexedCells > 0)
    }

    private fun sampleJson(): String = """
        [
          {"id":"a1","name":"Cafe One","lat":12.9718,"lon":77.5944,"category":"restaurant","area":"Bengaluru","tags":{"cuisine":"south_indian"}},
          {"id":"a2","name":"City Hospital","lat":12.9688,"lon":77.6022,"category":"hospital","area":"Bengaluru","tags":{"phone":"080-1111"}},
          {"id":"a3","name":"Repair Hub","lat":12.8421,"lon":77.4091,"category":"repair","area":"Bidadi","tags":{"phone":"080-2222"}},
          {"id":"a4","name":"Mandya Meals","lat":12.5234,"lon":76.8933,"category":"restaurant","area":"Mandya","tags":{}},
          {"id":"a5","name":"Route Clinic","lat":12.4680,"lon":76.8200,"category":"hospital","area":"Near Mandya","tags":{}},
          {"id":"a6","name":"Mysuru Palace","lat":12.3051,"lon":76.6551,"category":"tourist","area":"Mysuru","tags":{}}
        ]
    """.trimIndent()

    private fun buildLargeJson(size: Int): String {
        val sb = StringBuilder()
        sb.append("[")
        repeat(size) { idx ->
            if (idx > 0) sb.append(",")
            val lat = 10.0 + (idx % 300) * 0.01
            val lon = 72.0 + (idx % 400) * 0.01
            val cat = if (idx % 2 == 0) "restaurant" else "hospital"
            sb.append(
                """{"id":"x$idx","name":"POI $idx","lat":$lat,"lon":$lon,"category":"$cat","area":"City$idx","tags":{}}""",
            )
        }
        sb.append("]")
        return sb.toString()
    }
}
