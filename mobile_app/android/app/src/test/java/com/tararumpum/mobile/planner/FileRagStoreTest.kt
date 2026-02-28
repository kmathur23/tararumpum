package com.tararumpum.mobile.planner

import java.time.LocalDate
import kotlin.system.measureNanoTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileRagStoreTest {

    @Test
    fun retrievesRelevantInsightsForRoute() {
        val json = """
            [
              {
                "title": "Bengaluru to Mysuru corridor note",
                "content": "Weekend outbound traffic from Bengaluru peaks in late morning.",
                "tags": ["bengaluru", "mysuru", "traffic"],
                "source": "corridor"
              },
              {
                "title": "Food trail strategy",
                "content": "Plan breakfast stops early for shorter queues.",
                "tags": ["food", "timing"],
                "source": "playbook"
              },
              {
                "title": "Mountain route caution",
                "content": "Avoid late evening ascents in hilly terrain.",
                "tags": ["mountain", "safety"],
                "source": "safety"
              }
            ]
        """.trimIndent()
        val store = FileRagStore.fromJsonText(json)
        val insights = store.retrieve(
            source = "Bengaluru",
            destination = "Mysuru",
            viaCities = listOf("Ramanagara"),
            interests = listOf("food"),
            startDate = LocalDate.parse("2026-02-17"),
            topK = 3,
        )

        assertTrue(insights.isNotEmpty())
        val titles = insights.map { it.title.lowercase() }
        assertTrue(titles.any { "bengaluru to mysuru" in it })
    }

    @Test
    fun queryCacheRespectsConfiguredLimit() {
        val docsJson = buildDocsJson(size = 40)
        val store = FileRagStore.fromJsonText(docsJson, maxQueryCache = 3)
        repeat(10) { idx ->
            store.retrieve(
                source = "City$idx",
                destination = "City${idx + 1}",
                viaCities = emptyList(),
                interests = listOf("culture"),
                startDate = LocalDate.parse("2026-05-01"),
                topK = 2,
            )
        }
        assertTrue(store.stats().queryCacheEntries <= 3)
    }

    @Test
    fun repeatedQueriesMeetLatencyBudget() {
        val docsJson = buildDocsJson(size = 600)
        val store = FileRagStore.fromJsonText(docsJson)
        val queryDate = LocalDate.parse("2026-07-10")

        // Warm up JIT + cache
        repeat(10) {
            store.retrieve(
                source = "Bengaluru",
                destination = "Mysuru",
                viaCities = listOf("Mandya"),
                interests = listOf("food", "safety"),
                startDate = queryDate,
                topK = 5,
            )
        }

        val loops = 300
        val totalNs = measureNanoTime {
            repeat(loops) {
                store.retrieve(
                    source = "Bengaluru",
                    destination = "Mysuru",
                    viaCities = listOf("Mandya"),
                    interests = listOf("food", "safety"),
                    startDate = queryDate,
                    topK = 5,
                )
            }
        }
        val avgMs = (totalNs / 1_000_000.0) / loops.toDouble()
        println("FileRagStore avg repeated-query latency: $avgMs ms")

        assertTrue("Average retrieval latency too high: $avgMs ms", avgMs < 15.0)
        assertTrue(store.stats().queryCacheEntries >= 1)
    }

    @Test
    fun monthSpecificDocsAreBoosted() {
        val json = """
            [
              {
                "title": "Monsoon caution for ghat roads",
                "content": "Reduce speed in heavy rain.",
                "tags": ["safety", "monsoon"],
                "months": ["06", "07", "08", "09"],
                "source": "seasonal"
              },
              {
                "title": "General summer caution",
                "content": "Hydrate during open monument visits.",
                "tags": ["safety", "summer"],
                "source": "seasonal"
              }
            ]
        """.trimIndent()
        val store = FileRagStore.fromJsonText(json)
        val july = store.retrieve(
            source = "Kochi",
            destination = "Munnar",
            viaCities = emptyList(),
            interests = listOf("safety"),
            startDate = LocalDate.parse("2026-07-10"),
            topK = 1,
        )
        assertEquals("Monsoon caution for ghat roads", july.firstOrNull()?.title)
    }

    @Test
    fun groundedRetrievalProvidesRouteAndStopFactIds() {
        val json = """
            [
              {
                "id": "mys-1",
                "city": "Mysuru",
                "title": "Mysuru heritage pacing",
                "content": "Split palace and market visits across time windows.",
                "tags": ["mysuru", "culture", "pace"],
                "source": "guide"
              },
              {
                "id": "route-1",
                "city": "Mandya",
                "title": "Corridor break strategy",
                "content": "Plan a short stop for meal and fuel before city entry.",
                "tags": ["food", "fuel", "route"],
                "source": "guide"
              }
            ]
        """.trimIndent()
        val store = FileRagStore.fromJsonText(json)
        val grounded = store.retrieveGrounded(
            source = "Bengaluru",
            destination = "Mysuru",
            viaCities = listOf("Mandya"),
            interests = listOf("food", "culture"),
            startDate = LocalDate.parse("2026-02-17"),
            dayStops = listOf(
                FileRagStore.DayStopHint(day = 1, city = "Mysuru", activity = "Mysuru Palace"),
                FileRagStore.DayStopHint(day = 1, city = "Mysuru", activity = "City Market"),
            ),
            routeTopK = 4,
            stopTopK = 2,
            maxStopFacts = 2,
        )

        assertTrue(grounded.routeFacts.isNotEmpty())
        assertTrue(grounded.routeFacts.first().factId.startsWith("R"))
        assertTrue(grounded.stopFacts.isNotEmpty())
        assertTrue(grounded.stopFacts.values.first().isNotEmpty())
        assertTrue(grounded.stopFacts.values.first().first().factId.startsWith("S") || grounded.stopFacts.values.first().first().factId.startsWith("R"))
        assertTrue(grounded.routeFactMeta.isNotEmpty())
        assertTrue(grounded.confidence > 0.0)
        assertEquals(QueryIntent.DayPlan, grounded.querySpec.intent)
    }

    @Test
    fun aliasAndSourcePriorityImproveRanking() {
        val json = """
            [
              {
                "id": "c1",
                "city": "Bengaluru",
                "title": "Bengaluru breakfast corridor",
                "content": "Start early from Bengaluru for a quicker Mysuru run.",
                "tags": ["bengaluru", "mysuru", "food"],
                "source": "curated guide",
                "source_type": "curated-offline"
              },
              {
                "id": "c2",
                "city": "Bangalore",
                "title": "Bangalore food update",
                "content": "Late live update from a food stop.",
                "tags": ["bangalore", "food"],
                "source": "overpass sync",
                "source_type": "overpass-live"
              }
            ]
        """.trimIndent()
        val store = FileRagStore.fromJsonText(json)
        val insights = store.retrieve(
            source = "Bangaluru",
            destination = "Mysore",
            viaCities = emptyList(),
            interests = listOf("food"),
            startDate = LocalDate.parse("2026-02-17"),
            topK = 2,
        )

        assertEquals("Bengaluru breakfast corridor", insights.firstOrNull()?.title)
    }

    @Test
    fun fuzzyAliasesHandleIndianCityVariants() {
        val json = """
            [
              {
                "id": "v1",
                "city": "Varanasi",
                "title": "Varanasi ghat timing",
                "content": "Arrive before late morning crowds at the ghats.",
                "tags": ["varanasi", "heritage", "ghat"],
                "source": "curated guide"
              }
            ]
        """.trimIndent()
        val store = FileRagStore.fromJsonText(json)
        val insights = store.retrieve(
            source = "Banaras",
            destination = "Banaras",
            viaCities = emptyList(),
            interests = listOf("heritage"),
            startDate = LocalDate.parse("2026-11-10"),
            topK = 1,
        )

        assertEquals("Varanasi ghat timing", insights.firstOrNull()?.title)
    }

    private fun buildDocsJson(size: Int): String {
        val rows = StringBuilder()
        rows.append("[")
        repeat(size) { idx ->
            if (idx > 0) rows.append(",")
            val month = ((idx % 12) + 1).toString().padStart(2, '0')
            rows.append(
                """
                {
                  "title":"Doc $idx",
                  "content":"Route safety food culture heritage city$idx",
                  "tags":["safety","food","city$idx"],
                  "months":["$month"],
                  "source":"generated"
                }
                """.trimIndent(),
            )
        }
        rows.append("]")
        return rows.toString()
    }
}
