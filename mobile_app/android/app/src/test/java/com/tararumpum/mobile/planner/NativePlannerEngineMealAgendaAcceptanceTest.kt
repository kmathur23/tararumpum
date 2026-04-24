package com.tararumpum.mobile.planner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tararumpum.mobile.model.DayPlan
import com.tararumpum.mobile.model.PoiPoint
import com.tararumpum.mobile.model.TravelOption
import com.tararumpum.mobile.model.TravelSegment
import kotlinx.coroutines.test.runTest
import java.util.Locale
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NativePlannerEngineMealAgendaAcceptanceTest {

    @Test
    fun longTravelAnchorsMealsToSourceCorridorAndDestination() = runTest {
        val engine = testEngine()
        val agenda = engine.debugBuildMealAwareAgendaForTest(
            rows = fixtureRows(),
            touristSpots = fixtureTouristSpots(),
            restaurants = fixtureRestaurantsWithCorridor(),
            hotels = fixtureHotels(),
            travelSegments = listOf(longSegment()),
            sourceCity = "Bengaluru",
            destinationCity = "Mysuru",
            cityCoordinates = cityCoords(),
            journeyStartTime = "07:00",
            firstLegDurationHr = 5.0,
            requestScopeId = "acceptance-long",
        )

        val day1 = agenda.first()
        ItineraryValidator.assertChronological(day1)
        ItineraryValidator.assertMealProgressBand(day1, "breakfast", 0.12, 0.62)
        ItineraryValidator.assertMealProgressBand(day1, "lunch", 0.35, 0.80)
        ItineraryValidator.assertMealProgressBand(day1, "dinner", 0.88, 1.0)
        ItineraryValidator.assertNoMealInProgressBand(day1, "lunch", 0.35, 0.8, "Bengaluru")
        ItineraryValidator.assertNoMealInProgressBand(day1, "lunch", 0.35, 0.8, "Mysuru")

        val lunch = ItineraryValidator.mealEvents(day1, "lunch").first()
        val lunchText = buildString {
            append(lunch.poiName.lowercase(Locale.US))
            append(' ')
            append(lunch.detail.lowercase(Locale.US))
        }
        assertTrue(
            "Expected lunch-suitable in-between option, got ${lunch.poiName} [$lunchText]",
            listOf("lunch", "meal", "thali", "biryani", "meals").any { it in lunchText },
        )
        assertTrue(
            "Expected non-snack lunch in-between, got ${lunch.poiName} [$lunchText]",
            !("tea" in lunchText && "lunch" !in lunchText),
        )
    }

    @Test
    fun afterArrivalDestinationMealsDoNotLeakSource() = runTest {
        val engine = testEngine()
        val agenda = engine.debugBuildMealAwareAgendaForTest(
            rows = fixtureRows(),
            touristSpots = fixtureTouristSpots(),
            restaurants = fixtureRestaurantsDestinationHeavy(),
            hotels = fixtureHotels(),
            travelSegments = listOf(longSegment()),
            sourceCity = "Bengaluru",
            destinationCity = "Mysuru",
            cityCoordinates = cityCoords(),
            journeyStartTime = "07:00",
            firstLegDurationHr = 5.0,
            requestScopeId = "acceptance-arrival",
        )

        val day2 = agenda[1]
        ItineraryValidator.assertChronological(day2)
        ItineraryValidator.assertNoSourceLeak(day2, "Bengaluru")
        val mealNames = day2.agendaEvents.filter { it.type == "meal" }.map { it.poiName }
        assertTrue("Expected destination-local meals for day 2: $mealNames", mealNames.all { it.contains("Mysuru", ignoreCase = true) })
    }

    @Test
    fun weakCorridorCoverageStaysConservativeForMidRouteLunch() = runTest {
        val engine = testEngine()
        val agenda = engine.debugBuildMealAwareAgendaForTest(
            rows = fixtureRows(),
            touristSpots = fixtureTouristSpots(),
            restaurants = fixtureRestaurantsWithoutCorridor(),
            hotels = fixtureHotels(),
            travelSegments = listOf(longSegment()),
            sourceCity = "Bengaluru",
            destinationCity = "Mysuru",
            cityCoordinates = cityCoords(),
            journeyStartTime = "07:00",
            firstLegDurationHr = 5.0,
            requestScopeId = "acceptance-sparse",
        )

        val day1 = agenda.first()
        ItineraryValidator.assertChronological(day1)
        val midRouteLunch = ItineraryValidator.mealEvents(day1, "lunch")
            .filter { event ->
                val p = event.routeProgress ?: return@filter false
                p in 0.35..0.8
            }
        assertTrue("Sparse corridor should not force wrong mid-route lunch: $midRouteLunch", midRouteLunch.isEmpty())
        ItineraryValidator.assertNoMealInProgressBand(day1, "lunch", 0.35, 0.8, "Bengaluru")
        ItineraryValidator.assertNoMealInProgressBand(day1, "lunch", 0.35, 0.8, "Mysuru")
    }

    @Test
    fun localExplorationDayUsesCurrentLocalRestaurantsOnly() = runTest {
        val engine = testEngine()
        val localRows = listOf(
            DayPlan(
                day = 1,
                baseCity = "Mysuru",
                morning = listOf("Mysuru Palace"),
                afternoon = listOf("Local market"),
                evening = listOf("Cultural walk"),
                notes = emptyList(),
            ),
        )
        val agenda = engine.debugBuildMealAwareAgendaForTest(
            rows = localRows,
            touristSpots = fixtureTouristSpots(),
            restaurants = fixtureRestaurantsForLocalOnly(),
            hotels = fixtureHotels(),
            travelSegments = emptyList(),
            sourceCity = "Bengaluru",
            destinationCity = "Mysuru",
            cityCoordinates = cityCoords(),
            journeyStartTime = "08:00",
            firstLegDurationHr = 0.0,
            requestScopeId = "acceptance-local",
        )

        val day1 = agenda.first()
        ItineraryValidator.assertChronological(day1)
        ItineraryValidator.assertNoSourceLeak(day1, "Bengaluru")
        day1.agendaEvents.filter { it.type == "meal" }.forEach { meal ->
            assertTrue("Expected current-local meals only: ${meal.poiName}", meal.poiName.contains("Mysuru", ignoreCase = true))
            ItineraryValidator.assertNear(meal, 12.2958, 76.6394, 20.0)
        }
    }

    private fun fixtureRows(): List<DayPlan> = listOf(
        DayPlan(
            day = 1,
            baseCity = "Mysuru",
            morning = listOf("Journey start"),
            afternoon = listOf("Mysore Palace"),
            evening = listOf("Devaraja Market"),
            notes = emptyList(),
        ),
        DayPlan(
            day = 2,
            baseCity = "Mysuru",
            morning = listOf("Chamundi Hills"),
            afternoon = listOf("Art Gallery"),
            evening = listOf("Local market"),
            notes = emptyList(),
        ),
    )

    private fun longSegment(): TravelSegment = TravelSegment(
        fromCity = "Bengaluru",
        toCity = "Mysuru",
        distanceKm = 265.0,
        roadDurationText = "7h 0m",
        optimalMode = "Road",
        options = listOf(
            TravelOption("Road", "7h 0m", "Bengaluru", "Mysuru", "Road trip", true),
        ),
    )

    private fun fixtureTouristSpots(): List<PoiPoint> = listOf(
        poi("spot_1", "Mysore Palace", 12.3051, 76.6551, "tourist", "Mysuru", 0.92),
        poi("spot_2", "Chamundi Hills", 12.2720, 76.6707, "tourist", "Mysuru", 0.95),
    )

    private fun fixtureHotels(): List<PoiPoint> = listOf(
        poi(
            id = "hotel_1",
            name = "Mysuru Grand Stay",
            lat = 12.3042,
            lon = 76.6558,
            category = "hotel",
            city = "Mysuru",
            routeProgress = 0.95,
            tags = mapOf(
                "checkin" to "14:00",
                "checkout" to "11:00",
                "star_rating" to "4",
            ),
        ),
    )

    private fun fixtureRestaurantsWithCorridor(): List<PoiPoint> = listOf(
        poi("src_breakfast", "Bengaluru Early Breakfast House", 12.9718, 77.5932, "restaurant", "Bengaluru", 0.08, cuisine = "idli dosa breakfast"),
        poi("src_lunch", "Bengaluru Lunch Point", 12.9720, 77.5910, "restaurant", "Bengaluru", 0.11, cuisine = "lunch thali"),
        poi("mid_breakfast", "Ramanagara Highway Tiffin", 12.7230, 77.2800, "restaurant", "Ramanagara", 0.30, cuisine = "breakfast tiffin"),
        poi("mid_lunch", "Mandya Midway Lunch Hub", 12.5245, 76.8925, "restaurant", "Mandya", 0.56, cuisine = "lunch meals family"),
        poi("mid_lunch_2", "Srirangapatna Midday Meals", 12.4218, 76.6960, "restaurant", "Srirangapatna", 0.73, cuisine = "lunch meals thali"),
        poi("mid_snack", "Srirangapatna Tea Stop", 12.4228, 76.6930, "restaurant", "Srirangapatna", 0.71, cuisine = "snack tea"),
        poi("dst_lunch", "Mysuru Lunch Club", 12.3020, 76.6505, "restaurant", "Mysuru", 0.93, cuisine = "lunch"),
        poi("dst_dinner", "Mysuru Dinner Court", 12.3044, 76.6565, "restaurant", "Mysuru", 0.96, cuisine = "dinner multicuisine"),
    )

    private fun fixtureRestaurantsDestinationHeavy(): List<PoiPoint> = listOf(
        poi("src_breakfast", "Bengaluru Legacy Cafe", 12.9718, 77.5932, "restaurant", "Bengaluru", 0.1, cuisine = "breakfast"),
        poi("dst_breakfast", "Mysuru Morning Cafe", 12.3011, 76.6510, "restaurant", "Mysuru", 0.93, cuisine = "breakfast idli dosa"),
        poi("dst_lunch", "Mysuru Noon Meals", 12.3008, 76.6521, "restaurant", "Mysuru", 0.95, cuisine = "lunch meals"),
        poi("dst_dinner", "Mysuru Night Bistro", 12.3050, 76.6561, "restaurant", "Mysuru", 0.97, cuisine = "dinner grill"),
    )

    private fun fixtureRestaurantsWithoutCorridor(): List<PoiPoint> = listOf(
        poi("src_breakfast", "Bengaluru Tiffin Center", 12.9718, 77.5932, "restaurant", "Bengaluru", 0.08, cuisine = "breakfast"),
        poi("src_lunch", "Bengaluru Office Lunch", 12.9722, 77.5940, "restaurant", "Bengaluru", 0.12, cuisine = "lunch"),
        poi("dst_breakfast", "Mysuru Morning Meals", 12.3009, 76.6520, "restaurant", "Mysuru", 0.94, cuisine = "breakfast"),
        poi("dst_dinner", "Mysuru Dinner Table", 12.3052, 76.6568, "restaurant", "Mysuru", 0.97, cuisine = "dinner"),
    )

    private fun fixtureRestaurantsForLocalOnly(): List<PoiPoint> = listOf(
        poi("src_breakfast", "Bengaluru Source Cafe", 12.9718, 77.5932, "restaurant", "Bengaluru", 0.12, cuisine = "breakfast"),
        poi("dst_breakfast", "Mysuru Local Breakfast", 12.3007, 76.6512, "restaurant", "Mysuru", 0.94, cuisine = "breakfast tiffin"),
        poi("dst_lunch", "Mysuru Local Lunch", 12.3017, 76.6534, "restaurant", "Mysuru", 0.95, cuisine = "lunch meals"),
        poi("dst_dinner", "Mysuru Local Dinner", 12.3034, 76.6560, "restaurant", "Mysuru", 0.96, cuisine = "dinner"),
    )

    private fun cityCoords(): Map<String, Pair<Double, Double>> = mapOf(
        "bengaluru" to (12.9716 to 77.5946),
        "mysuru" to (12.2958 to 76.6394),
        "ramanagara" to (12.7200 to 77.2800),
        "mandya" to (12.5210 to 76.8970),
        "srirangapatna" to (12.4228 to 76.6930),
    )

    private fun poi(
        id: String,
        name: String,
        lat: Double,
        lon: Double,
        category: String,
        city: String,
        routeProgress: Double,
        cuisine: String = "",
        tags: Map<String, String> = emptyMap(),
    ): PoiPoint {
        val distanceFromRoute = when {
            routeProgress in 0.2..0.85 -> 1.1
            else -> 4.5
        }
        return PoiPoint(
            id = id,
            name = name,
            lat = lat,
            lon = lon,
            category = category,
            area = city,
            tags = tags + mapOf(
                "city" to city,
                "cuisine" to cuisine,
                "route_progress" to routeProgress.toString(),
                "distance_from_route_km" to distanceFromRoute.toString(),
                "source_quality" to "curated-offline",
                "data_source" to "curated-offline",
            ),
        )
    }

    private fun testEngine(): NativePlannerEngine {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return NativePlannerEngine(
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
    }
}
