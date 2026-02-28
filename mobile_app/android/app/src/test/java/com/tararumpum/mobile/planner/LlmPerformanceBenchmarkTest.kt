package com.tararumpum.mobile.planner

import com.tararumpum.mobile.model.RagInsight
import com.tararumpum.mobile.model.TripRequest
import com.tararumpum.mobile.model.ViaStop
import java.time.LocalDate
import java.util.Locale
import kotlin.system.measureNanoTime
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmPerformanceBenchmarkTest {

    private data class Scenario(
        val title: String,
        val request: TripRequest,
        val grounding: FileRagStore.GroundingBundle,
    )

    @Test
    fun promptBudgeterReducesPayloadForBenchmarkScenarios() {
        val profile = DeviceProfile(
            tier = DeviceTier.Mid,
            totalRamMb = 8192,
            cpuCores = 8,
            performanceCores = 4,
            quantPreset = GgufQuantPreset.Q4_K_M,
            maxContextTokens = 4096,
            promptBatch = 256,
            preferredThreads = 4,
            preferredOnDeviceBackends = listOf("GPU", "NNAPI", "CPU"),
            supportsGpuAcceleration = true,
            supportsNnapiAcceleration = true,
        )
        val preset = LlmRuntimeSupport.generationPreset(
            mode = GenerationMode.ItineraryJson,
            lowPowerMode = false,
            thermalState = ThermalState(temperatureC = 35.0f, throttled = false),
        )
        val scenarios = benchmarkScenarios()
        val lines = mutableListOf<String>()
        lines += "Scenario | Legacy chars | Optimized chars | Legacy tok | Optimized tok | Legacy build ms | Optimized build ms | Truncated"
        lines += "--- | ---:| ---:| ---:| ---:| ---:| ---:| ---"

        scenarios.forEach { scenario ->
            lateinit var legacyPrompt: String
            val legacyNs = measureNanoTime {
                legacyPrompt = LlmRuntimeSupport.buildLegacyPromptForBenchmark(
                    request = scenario.request,
                    ragGrounding = scenario.grounding,
                )
            }
            lateinit var optimizedPrompt: PromptPackage
            val optimizedNs = measureNanoTime {
                optimizedPrompt = LlmRuntimeSupport.buildPromptPackage(
                    request = scenario.request,
                    ragGrounding = scenario.grounding,
                    deviceProfile = profile,
                    preset = preset,
                )
            }

            val legacyTokens = LlmRuntimeSupport.estimateTokens(legacyPrompt)
            val optimizedTokens = optimizedPrompt.estimatedPromptTokens
            assertTrue("${scenario.title} prompt should shrink", optimizedPrompt.prompt.length < legacyPrompt.length)
            assertTrue("${scenario.title} token estimate should shrink", optimizedTokens < legacyTokens)
            assertTrue("${scenario.title} should stay within prompt budget", optimizedPrompt.prompt.length <= 8000)

            lines += listOf(
                scenario.title,
                legacyPrompt.length.toString(),
                optimizedPrompt.prompt.length.toString(),
                legacyTokens.toString(),
                optimizedTokens.toString(),
                formatMs(legacyNs),
                formatMs(optimizedNs),
                optimizedPrompt.truncatedSections.joinToString(","),
            ).joinToString(" | ")
        }

        println("Llm prompt benchmark results:\n${lines.joinToString("\n")}")
    }

    @Test
    fun jsonCompletionDetectorStopsEarlyForBalancedJson() {
        val partial = """{"day_plan":[{"day":1,"morning":["Start"]"""
        val complete = """{"day_plan":[{"day":1,"morning":["Start"],"afternoon":["Lunch"],"evening":["Walk"]}]}"""
        assertTrue(!LlmRuntimeSupport.jsonLooksComplete(partial))
        assertTrue(LlmRuntimeSupport.jsonLooksComplete(complete))
    }

    private fun benchmarkScenarios(): List<Scenario> {
        return listOf(
            scenario("3 days in Goa beaches + nightlife", "Goa", "Goa", interests = listOf("beach", "nightlife"), days = 3),
            scenario("2 days Jaipur heritage + food", "Delhi", "Jaipur", interests = listOf("heritage", "food"), days = 2),
            scenario("Mumbai to Pune road trip 2 scenic stops", "Mumbai", "Pune", interests = listOf("nature", "food"), days = 2, via = listOf(ViaStop("Lonavala", 1))),
            scenario("5 days Kerala family friendly", "Bengaluru", "Kochi", interests = listOf("nature", "kids", "food"), days = 5, via = listOf(ViaStop("Munnar", 2))),
            scenario("Delhi 1 day museums + street food (budget)", "Delhi", "Delhi", interests = listOf("heritage", "food"), days = 1),
        )
    }

    private fun scenario(
        title: String,
        source: String,
        destination: String,
        interests: List<String>,
        days: Int,
        via: List<ViaStop> = emptyList(),
    ): Scenario {
        val request = TripRequest(
            source = source,
            destination = destination,
            viaStops = via,
            startDate = LocalDate.parse("2026-03-14"),
            days = days,
            travelers = 2,
            preferredHotelStars = 4,
            pace = "balanced",
            interests = interests,
            optimizeWaypoints = true,
            avoidNightDriving = true,
        )
        val allowedActivities = (1..48).map { index ->
            "$destination activity $index with extra detail for prompt budgeting checks"
        }
        val routeFacts = (1..8).map { idx ->
            RagInsight(
                title = "$destination route fact $idx",
                content = "Grounded route fact $idx for $destination with reliable local timing, access guidance and seasonal detail.",
                source = "offline",
                factId = "R$idx",
                city = destination,
            )
        }
        val groupedPois = (1..12).map { group ->
            GroundedPoiGroup(
                label = "Day $group",
                day = group.coerceAtMost(days),
                area = destination,
                pois = (1..4).map { poiIdx ->
                    GroundedPoi(
                        name = "$destination POI $group.$poiIdx",
                        category = if (poiIdx % 2 == 0) "tourist" else "restaurant",
                        area = destination,
                        day = group.coerceAtMost(days),
                        etaMinutes = 30 * poiIdx,
                        distanceKm = 2.5 * poiIdx,
                        whySelected = "Matches ${interests.joinToString(", ")} and daily pacing",
                        source = "curated-offline",
                    )
                },
            )
        }
        val stopFactMeta = linkedMapOf<String, StopGroundFact>().apply {
            repeat(18) { idx ->
                put(
                    FileRagStore.stopKey((idx % days) + 1, "$destination stop $idx"),
                    StopGroundFact(
                        factId = "S${idx + 1}",
                        day = (idx % days) + 1,
                        activityKey = "$destination stop $idx",
                        city = destination,
                        whySelected = listOf("meal-window", "geo-fit"),
                        constraintsMatched = listOf("pace", "distance"),
                        source = "curated-offline",
                    ),
                )
            }
        }
        val factLookup = (1..64).associate { idx ->
            "R$idx" to RagInsight(
                title = "$destination fact $idx",
                content = "Detailed supporting fact $idx for $destination used to test prompt compression and retrieval grounding.",
                source = "offline",
                factId = "R$idx",
                city = destination,
            )
        }
        val grounding = FileRagStore.GroundingBundle(
            querySpec = QuerySpecExtractor.fromTripContext(
                source = source,
                destination = destination,
                viaCities = via.map { it.city },
                interests = interests,
                startDate = request.startDate,
                durationDays = days,
                pace = request.pace,
            ),
            routeFacts = routeFacts,
            stopFacts = stopFactMeta.mapValues { (_, fact) ->
                listOf(
                    RagInsight(
                        title = fact.activityKey,
                        content = "Grounded stop fact for ${fact.activityKey}",
                        source = fact.source,
                        factId = fact.factId,
                        city = fact.city,
                    ),
                )
            },
            groupedPois = groupedPois,
            routeFactMeta = routeFacts.mapIndexed { idx, fact ->
                RouteGroundFact(
                    factId = fact.factId,
                    title = fact.title,
                    city = fact.city,
                    segmentLabel = if (via.isEmpty()) "$source -> $destination" else "$source -> ${via.first().city}",
                    distanceKm = 50.0 + idx,
                    etaMinutes = 45 + (idx * 10),
                    whySelected = listOf("route-fit", "interest-match"),
                    constraintsMatched = listOf("pace", "travel-time"),
                    source = fact.source,
                )
            },
            stopFactMeta = stopFactMeta,
            unknowns = listOf("exact fee", "weekday closure", "seasonal crowd spike", "parking fee"),
            confidence = 0.81,
            generationContext = FileRagStore.GenerationContext(
                source = source,
                destination = destination,
                recommendedDays = days,
                pace = request.pace,
                interests = interests,
                allowedActivities = allowedActivities,
            ),
        ).withProviderGrounding(
            groups = groupedPois,
            routeMeta = routeFacts.mapIndexed { idx, fact ->
                RouteGroundFact(
                    factId = fact.factId,
                    title = fact.title,
                    city = fact.city,
                    segmentLabel = "$source -> $destination",
                    distanceKm = 40.0 + idx,
                    etaMinutes = 35 + (idx * 8),
                    whySelected = listOf("provider-verified"),
                    constraintsMatched = listOf("geo"),
                    source = "osrm+offline",
                )
            },
            stopMeta = stopFactMeta,
            source = "offline+provider",
            lastUpdated = "2026-03-14",
            unknowns = listOf("holiday-hour changes"),
            confidence = 0.81,
            requiresLiveLookup = false,
            clarifyingQuestion = "",
            generationContext = FileRagStore.GenerationContext(
                source = source,
                destination = destination,
                recommendedDays = days,
                pace = request.pace,
                interests = interests,
                allowedActivities = allowedActivities,
            ),
        )
        return Scenario(title = title, request = request, grounding = grounding.copy(routeFacts = factLookup.values.take(8).toList()))
    }

    private fun formatMs(ns: Long): String =
        String.format(Locale.US, "%.3f", ns / 1_000_000.0)
}
