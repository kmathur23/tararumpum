package com.tararumpum.mobile.planner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tararumpum.mobile.data.EndpointSettings
import com.tararumpum.mobile.model.TripRequest
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NativePlannerEngineItineraryTest {

    @Test
    fun bengaluruToMysuruFiveDayPlanUsesRealRestaurantsAndOrderedTimes() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = NativePlannerEngine(
            context = context,
            defaultNominatimUrl = "http://127.0.0.1:9/search",
            defaultOsrmUrl = "http://127.0.0.1:9/route/v1/driving",
            defaultOverpassEndpointsCsv = "http://127.0.0.1:9/api/interpreter",
            defaultOllamaUrl = "http://127.0.0.1:9/api/generate",
            defaultLlamaModel = "llama3.2",
            defaultLoraModel = "tararumpum-grounded-lora:latest",
            defaultLlamaCppBinPath = "",
            defaultLlamaCppGpuLayers = 0,
            defaultLlamaCppThreads = 2,
            defaultOllamaNumCtx = 1024,
            defaultOllamaNumKeep = 192,
            defaultOnDeviceModelUrl = "",
            defaultOnDeviceModelFile = "",
            userAgent = "TaraRumPumTest/1.0",
        )
        val request = TripRequest(
            source = "Bengaluru",
            destination = "Mysuru",
            viaStops = emptyList(),
            startDate = LocalDate.parse("2026-03-05"),
            days = 5,
            travelers = 2,
            preferredHotelStars = 4,
            pace = "balanced",
            interests = listOf("heritage", "food"),
            optimizeWaypoints = true,
            avoidNightDriving = true,
        )

        val plan = engine.generate(
            request = request,
            endpointSettings = EndpointSettings(
                nominatimUrl = "http://127.0.0.1:9/search",
                osrmUrl = "http://127.0.0.1:9/route/v1/driving",
                overpassEndpointsCsv = "http://127.0.0.1:9/api/interpreter",
                ollamaUrl = "http://127.0.0.1:9/api/generate",
                llamaModel = "llama3.2",
            ),
        )

        assertTrue(
            "Planner should remain deterministic-first for decisioning. model=${plan.summary.plannerModel}",
            plan.summary.plannerModel.contains("deterministic", ignoreCase = true),
        )
        assertEquals(5, plan.userDayPlan.size)
        plan.userDayPlan.forEachIndexed { index, day ->
            assertEquals(request.startDate.plusDays(index.toLong()).toString(), day.dateIso)
            assertTrue("Day ${day.day} should expose structured agenda events", day.agendaEvents.isNotEmpty())
            ItineraryValidator.assertChronological(day)
            val agendaMinutes = day.agendaEvents.mapNotNull { extract24HourMinutes(it.startTime24) }
            assertTrue("Day ${day.day} structured agenda is not ordered: $agendaMinutes", agendaMinutes == agendaMinutes.sorted())
            val orderedMinutes = (day.morning + day.afternoon + day.evening)
                .mapNotNull(::extractLeadingTimeMinutes)
            assertTrue("Day ${day.day} is not time ordered: $orderedMinutes", orderedMinutes == orderedMinutes.sorted())
        }
        plan.userDayPlan.drop(1).forEach { day ->
            ItineraryValidator.assertNoSourceLeak(day, request.source)
        }

        val allLines = plan.userDayPlan.flatMap { it.morning + it.afternoon + it.evening }
        val knownMealPlaces = listOf(
            "MTR Highway",
            "Maddur Tiffany's",
            "Tiger Trail",
            "Mahesh Prasad Veg",
            "Cafe Aramane",
            "Depth N Green",
        )
        val breakfastLines = allLines.filter { it.contains("Breakfast", ignoreCase = true) }
        val lunchLines = allLines.filter { it.contains("Lunch", ignoreCase = true) }
        val dinnerLines = allLines.filter { it.contains("Dinner", ignoreCase = true) }
        val mealLines = breakfastLines + lunchLines + dinnerLines
        assertFalse(mealLines.any { it.contains("window", ignoreCase = true) })
        assertFalse(mealLines.any { it.contains("Local Breakfast place", ignoreCase = true) })
        assertFalse(mealLines.any { it.contains("Local Lunch place", ignoreCase = true) })
        assertFalse(mealLines.any { it.contains("Local Dinner place", ignoreCase = true) })
        assertTrue("Breakfast lines: $breakfastLines", breakfastLines.any { line -> knownMealPlaces.any { place -> line.contains(place) } })
        assertTrue("Lunch lines: $lunchLines", lunchLines.any { line -> knownMealPlaces.any { place -> line.contains(place) } })
        assertTrue("Dinner lines: $dinnerLines", dinnerLines.any { line -> knownMealPlaces.any { place -> line.contains(place) } })

        val dayOneMidRouteLunch = plan.userDayPlan.first().agendaEvents.filter { item ->
            item.type == "meal" &&
                item.title.contains("lunch", ignoreCase = true) &&
                (item.routeProgress ?: 1.0) in 0.25..0.85
        }
        assertFalse(dayOneMidRouteLunch.any { it.poiName.contains("Bengaluru", ignoreCase = true) })
        assertFalse(dayOneMidRouteLunch.any { it.poiName.contains("Mysuru", ignoreCase = true) })

        val knownAttractions = listOf(
            "Jaganmohan Palace Art Gallery",
            "Regional Museum of Natural History",
            "Devaraja Market",
            "Chamundi",
        )
        assertTrue(
            "Expected real Mysuru attractions in itinerary but got: ${allLines.joinToString(" || ")}",
            allLines.any { line -> knownAttractions.any { place -> line.contains(place, ignoreCase = true) } },
        )
        val sightseeingTitles = plan.userDayPlan
            .flatMap { day -> day.agendaEvents.filter { it.type == "sightseeing" }.map { it.title.trim().lowercase() } }
            .filter { it.isNotBlank() }
        val uniqueSightseeingTitles = sightseeingTitles.distinct()
        assertTrue(
            "Sightseeing should not repeat the same place every day. All=$sightseeingTitles Unique=$uniqueSightseeingTitles",
            uniqueSightseeingTitles.size >= 3,
        )

        val dayOneCheckIns = plan.userDayPlan.first().morning.count { it.contains("Hotel check-in", ignoreCase = true) } +
            plan.userDayPlan.first().afternoon.count { it.contains("Hotel check-in", ignoreCase = true) } +
            plan.userDayPlan.first().evening.count { it.contains("Hotel check-in", ignoreCase = true) }
        assertEquals(1, dayOneCheckIns)
    }

    private fun extractLeadingTimeMinutes(line: String): Int? {
        val match = Regex("""^(\d{2}):(\d{2})\s+(AM|PM)""").find(line.trim()) ?: return null
        val hourRaw = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        val amPm = match.groupValues[3]
        val hour24 = when {
            amPm == "AM" && hourRaw == 12 -> 0
            amPm == "PM" && hourRaw != 12 -> hourRaw + 12
            else -> hourRaw
        }
        return (hour24 * 60) + minute
    }

    private fun extract24HourMinutes(line: String): Int? {
        val match = Regex("""^(\d{2}):(\d{2})$""").find(line.trim()) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        return (hour * 60) + minute
    }
}
