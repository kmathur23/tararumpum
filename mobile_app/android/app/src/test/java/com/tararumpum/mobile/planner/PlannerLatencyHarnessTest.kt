package com.tararumpum.mobile.planner

import java.time.LocalDate
import kotlin.system.measureNanoTime
import org.junit.Assert.assertTrue
import org.junit.Test

class PlannerLatencyHarnessTest {

    @Test
    fun printsColdAndWarmRetrievalBenchmarks() {
        val store = FileRagStore.fromJsonText(sampleDocsJson(), maxQueryCache = 64)
        val cases = listOf(
            BenchCase("1 day Jaipur heritage + food", "Jaipur", "Jaipur", emptyList(), listOf("heritage", "food"), 1),
            BenchCase("1 day Goa beaches + sunset", "Goa", "Goa", emptyList(), listOf("beach", "sunset"), 1),
            BenchCase("Mumbai to Pune 2 scenic stops", "Mumbai", "Pune", listOf("Lonavala", "Khandala"), listOf("scenic", "food"), 1),
            BenchCase("2 days Bengaluru family", "Bengaluru", "Bengaluru", emptyList(), listOf("family", "kids", "nature"), 2),
            BenchCase("3 days Delhi museums + street food", "Delhi", "Delhi", emptyList(), listOf("museum", "street food", "heritage"), 3),
        )

        cases.forEach { case ->
            val beforeMem = usedMemoryBytes()
            var coldCount = 0
            val coldNs = measureNanoTime {
                repeat(3) {
                    val results = store.retrieveGrounded(
                        source = case.source,
                        destination = case.destination,
                        viaCities = case.viaCities,
                        interests = case.interests,
                        startDate = LocalDate.parse("2026-03-10"),
                        dayStops = listOf(
                            FileRagStore.DayStopHint(day = 1, city = case.destination, activity = case.interests.first()),
                        ),
                        routeTopK = 6,
                        stopTopK = 2,
                        maxStopFacts = 2,
                    )
                    coldCount += results.routeFacts.size + results.stopFacts.size
                }
            }
            val warmNs = measureNanoTime {
                repeat(30) {
                    store.retrieveGrounded(
                        source = case.source,
                        destination = case.destination,
                        viaCities = case.viaCities,
                        interests = case.interests,
                        startDate = LocalDate.parse("2026-03-10"),
                        dayStops = listOf(
                            FileRagStore.DayStopHint(day = 1, city = case.destination, activity = case.interests.first()),
                        ),
                        routeTopK = 6,
                        stopTopK = 2,
                        maxStopFacts = 2,
                    )
                }
            }
            val afterMem = usedMemoryBytes()
            val stats = store.stats()
            println(
                "planner-bench case='${case.label}' coldAvgMs=${(coldNs / 1_000_000.0) / 3.0} " +
                    "warmAvgMs=${(warmNs / 1_000_000.0) / 30.0} querySpecHits=${stats.querySpecCacheHits} " +
                    "queryHits=${stats.queryCacheHits} groundingHits=${stats.groundingCacheHits} " +
                    "heapDeltaKb=${(afterMem - beforeMem) / 1024.0} results=$coldCount",
            )
        }

        val stats = store.stats()
        assertTrue(stats.querySpecCacheHits > 0)
        assertTrue(stats.groundingCacheHits > 0)
    }

    private fun usedMemoryBytes(): Long {
        val runtime = Runtime.getRuntime()
        return runtime.totalMemory() - runtime.freeMemory()
    }

    private fun sampleDocsJson(): String = """
        [
          {"id":"d1","city":"Jaipur","region":"Rajasthan","title":"Jaipur fort opening windows","content":"Amber and Nahargarh visits work best in the morning before heat builds.","tags":["jaipur","heritage","fort","morning"],"source":"curated guide","source_type":"curated-offline","last_updated":"2026-01-08"},
          {"id":"d2","city":"Jaipur","region":"Rajasthan","title":"Jaipur old city food lane","content":"Street food and thali spots cluster around the old city for lunch and evening snacks.","tags":["jaipur","food","street food","lunch"],"source":"curated guide","source_type":"curated-offline","last_updated":"2026-01-05"},
          {"id":"d3","city":"Goa","region":"Goa","title":"Goa sunset beaches","content":"West-facing beaches are strongest for sunset, with lighter crowds earlier in the afternoon.","tags":["goa","beach","sunset"],"source":"curated guide","source_type":"curated-offline","last_updated":"2026-01-04"},
          {"id":"d4","city":"Goa","region":"Goa","title":"Goa family beach pacing","content":"Short travel arcs between beach clusters work best for one-day family plans.","tags":["goa","beach","family"],"source":"curated guide","source_type":"curated-offline","last_updated":"2026-01-03"},
          {"id":"d5","city":"Mumbai","region":"Maharashtra","title":"Mumbai Pune scenic corridor","content":"Lonavala and Khandala are the tightest scenic stops on the Mumbai to Pune run.","tags":["mumbai","pune","scenic","route"],"source":"curated guide","source_type":"curated-offline","last_updated":"2026-01-07"},
          {"id":"d6","city":"Pune","region":"Maharashtra","title":"Pune heritage and cafe cluster","content":"Central Pune works best for heritage walk plus food pairing.","tags":["pune","heritage","food"],"source":"curated guide","source_type":"curated-offline","last_updated":"2026-01-06"},
          {"id":"d7","city":"Bengaluru","region":"Karnataka","title":"Bengaluru family green pockets","content":"Parks, museums, and short food hops suit family-friendly two-day pacing.","tags":["bengaluru","family","kids","nature"],"source":"curated guide","source_type":"curated-offline","last_updated":"2026-01-05"},
          {"id":"d8","city":"Bengaluru","region":"Karnataka","title":"Bangalore museum alias note","content":"Museum clusters and food courts work well for children.","tags":["bangalore","museum","kids"],"source":"overpass sync","source_type":"overpass-live","last_updated":"2025-12-20"},
          {"id":"d9","city":"Delhi","region":"Delhi","title":"Delhi museum belt timing","content":"Museum visits fit best in the first half, with food lanes reserved for evening.","tags":["delhi","museum","heritage","morning"],"source":"curated guide","source_type":"curated-offline","last_updated":"2026-01-10"},
          {"id":"d10","city":"Delhi","region":"Delhi","title":"Delhi street food pockets","content":"Old Delhi and central markets are strongest for late lunch and evening street food.","tags":["delhi","street food","food"],"source":"curated guide","source_type":"curated-offline","last_updated":"2026-01-09"},
          {"id":"d11","city":"Lonavala","region":"Maharashtra","title":"Lonavala viewpoint cluster","content":"Viewpoints and snack halts group into a compact hill cluster.","tags":["lonavala","viewpoint","scenic"],"source":"curated guide","source_type":"curated-offline","last_updated":"2026-01-04"},
          {"id":"d12","city":"Khandala","region":"Maharashtra","title":"Khandala short halt strategy","content":"Keep halt durations short to preserve route feasibility on Mumbai Pune day plans.","tags":["khandala","route","scenic"],"source":"curated guide","source_type":"curated-offline","last_updated":"2026-01-04"}
        ]
    """.trimIndent()

    private data class BenchCase(
        val label: String,
        val source: String,
        val destination: String,
        val viaCities: List<String>,
        val interests: List<String>,
        val days: Int,
    )
}
