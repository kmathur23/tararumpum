package com.tararumpum.mobile.planner

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.tararumpum.mobile.model.PoiPoint
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NativePlannerEngineMealSelectionTest {

    @Test
    fun breakfastAfterArrivalPrefersDestinationAndAvoidsDinnerHeavySource() = runTest {
        val engine = testEngine()
        val options = engine.debugSelectMealOptionsForTest(
            restaurants = listOf(
                restaurant(
                    id = "src_dinner",
                    name = "Bengaluru Grill House",
                    city = "Bengaluru",
                    routeProgress = 0.18,
                    cuisine = "bar grill",
                    tags = mapOf("menu_highlights" to "dinner grill platter"),
                ),
                restaurant(
                    id = "dst_breakfast",
                    name = "Mysuru Idli Corner",
                    city = "Mysuru",
                    routeProgress = 0.95,
                    cuisine = "south indian breakfast",
                    tags = mapOf("menu_highlights" to "idli dosa tiffin"),
                ),
            ),
            city = "Mysuru",
            meal = "breakfast",
            tripPhase = TripPhase.ARRIVED_DESTINATION,
            sourceCity = "Bengaluru",
            destinationCity = "Mysuru",
            currentCity = "Mysuru",
            routeProgressNow = 0.92,
            requestScopeId = "trip-a",
        )

        assertTrue(options.isNotEmpty())
        assertTrue(options.first().name.contains("Mysuru", ignoreCase = true))
        assertFalse(options.any { it.name.contains("Bengaluru Grill", ignoreCase = true) })
    }

    @Test
    fun arrivedDestinationSuppressesSourceRestaurants() = runTest {
        val engine = testEngine()
        val options = engine.debugSelectMealOptionsForTest(
            restaurants = listOf(
                restaurant(id = "src_1", name = "Bengaluru Tiffin", city = "Bengaluru", routeProgress = 0.12, cuisine = "breakfast"),
                restaurant(id = "dst_1", name = "Mysuru Cafe", city = "Mysuru", routeProgress = 0.96, cuisine = "breakfast"),
                restaurant(id = "dst_2", name = "Mysuru Meals Point", city = "Mysuru", routeProgress = 0.97, cuisine = "lunch"),
            ),
            city = "Mysuru",
            meal = "lunch",
            tripPhase = TripPhase.ARRIVED_DESTINATION,
            sourceCity = "Bengaluru",
            destinationCity = "Mysuru",
            currentCity = "Mysuru",
            routeProgressNow = 0.96,
            requestScopeId = "trip-b",
        )
        assertTrue(options.isNotEmpty())
        assertFalse(options.any { it.tags["city"]?.contains("Bengaluru", ignoreCase = true) == true })
    }

    @Test
    fun enRouteModePrefersForwardCorridorOverBehindRoute() = runTest {
        val engine = testEngine()
        val options = engine.debugSelectMealOptionsForTest(
            restaurants = listOf(
                restaurant(id = "behind_1", name = "Old Highway Cafe", city = "Bengaluru", routeProgress = 0.22, cuisine = "coffee breakfast"),
                restaurant(id = "ahead_1", name = "Mandya Breakfast Stop", city = "Mandya", routeProgress = 0.58, cuisine = "idli dosa"),
                restaurant(id = "ahead_2", name = "Roadside Dosa Point", city = "Mandya", routeProgress = 0.64, cuisine = "breakfast"),
                restaurant(id = "ahead_3", name = "Expressway Tiffin", city = "Mandya", routeProgress = 0.71, cuisine = "tiffin"),
            ),
            city = "Mysuru",
            meal = "breakfast",
            tripPhase = TripPhase.EN_ROUTE,
            sourceCity = "Bengaluru",
            destinationCity = "Mysuru",
            currentCity = "Mandya",
            routeProgressNow = 0.45,
            requestScopeId = "trip-c",
        )

        assertTrue(options.isNotEmpty())
        assertFalse(options.any { it.name.contains("Old Highway Cafe", ignoreCase = true) })
        assertTrue(options.all { it.tags["selection_direction"] != "behind" })
    }

    @Test
    fun localExplorationUsesCurrentLocalRestaurants() = runTest {
        val engine = testEngine()
        val options = engine.debugSelectMealOptionsForTest(
            restaurants = listOf(
                restaurant(id = "src_1", name = "Bengaluru Family Meals", city = "Bengaluru", routeProgress = 0.15, cuisine = "lunch meals"),
                restaurant(id = "cur_1", name = "Mysuru Lunch Club", city = "Mysuru", routeProgress = 0.99, cuisine = "lunch thali"),
                restaurant(id = "cur_2", name = "Mysuru Dinner Hub", city = "Mysuru", routeProgress = 0.98, cuisine = "multicuisine"),
            ),
            city = "Mysuru",
            meal = "lunch",
            tripPhase = TripPhase.LOCAL_EXPLORATION,
            sourceCity = "Bengaluru",
            destinationCity = "Mysuru",
            currentCity = "Mysuru",
            routeProgressNow = 0.98,
            requestScopeId = "trip-d",
        )

        assertTrue(options.isNotEmpty())
        assertFalse(options.any { it.tags["city"]?.contains("Bengaluru", ignoreCase = true) == true })
    }

    @Test
    fun mealCacheSeparatesByTripPhaseAndMealType() = runTest {
        val engine = testEngine()
        val pool = listOf(
            restaurant(id = "b_1", name = "Mysuru Morning Tiffin", city = "Mysuru", routeProgress = 0.97, cuisine = "breakfast"),
            restaurant(id = "d_1", name = "Mysuru Night Bistro", city = "Mysuru", routeProgress = 0.98, cuisine = "dinner bar"),
            restaurant(id = "r_1", name = "Mandya Highway Stop", city = "Mandya", routeProgress = 0.6, cuisine = "snack tea"),
        )
        val breakfast = engine.debugSelectMealOptionsForTest(
            restaurants = pool,
            city = "Mysuru",
            meal = "breakfast",
            tripPhase = TripPhase.ARRIVED_DESTINATION,
            sourceCity = "Bengaluru",
            destinationCity = "Mysuru",
            currentCity = "Mysuru",
            routeProgressNow = 0.95,
            requestScopeId = "trip-e",
            dayNumber = 1,
        )
        val dinner = engine.debugSelectMealOptionsForTest(
            restaurants = pool,
            city = "Mysuru",
            meal = "dinner",
            tripPhase = TripPhase.ARRIVED_DESTINATION,
            sourceCity = "Bengaluru",
            destinationCity = "Mysuru",
            currentCity = "Mysuru",
            routeProgressNow = 0.95,
            requestScopeId = "trip-e",
            dayNumber = 1,
        )
        val enRouteBreakfast = engine.debugSelectMealOptionsForTest(
            restaurants = pool,
            city = "Mysuru",
            meal = "breakfast",
            tripPhase = TripPhase.EN_ROUTE,
            sourceCity = "Bengaluru",
            destinationCity = "Mysuru",
            currentCity = "Mandya",
            routeProgressNow = 0.50,
            requestScopeId = "trip-e",
            dayNumber = 1,
        )

        assertTrue(breakfast.isNotEmpty())
        assertTrue(dinner.isNotEmpty())
        assertNotEquals(breakfast.first().name, dinner.first().name)
        assertTrue(enRouteBreakfast.all { it.tags["selection_phase"] == "en_route" })
    }

    @Test
    fun sparseMetadataReturnsFewerResultsInsteadOfIrrelevantSource() = runTest {
        val engine = testEngine()
        val options = engine.debugSelectMealOptionsForTest(
            restaurants = listOf(
                restaurant(id = "src_sparse", name = "Bengaluru Eatery", city = "Bengaluru", routeProgress = 0.10),
                restaurant(id = "dst_sparse", name = "Mysuru Corner", city = "Mysuru", routeProgress = 0.96),
            ),
            city = "Mysuru",
            meal = "dinner",
            tripPhase = TripPhase.ARRIVED_DESTINATION,
            sourceCity = "Bengaluru",
            destinationCity = "Mysuru",
            currentCity = "Mysuru",
            routeProgressNow = 0.95,
            requestScopeId = "trip-f",
        )

        assertTrue(options.size <= 1)
        assertFalse(options.any { it.tags["city"]?.contains("Bengaluru", ignoreCase = true) == true })
    }

    @Test
    fun cacheSeparatesByRouteProgressAnchorContext() = runTest {
        val engine = testEngine()
        val pool = listOf(
            restaurant(id = "early_1", name = "Ramanagara Early Stop", city = "Ramanagara", routeProgress = 0.28, cuisine = "breakfast tiffin"),
            restaurant(id = "mid_1", name = "Mandya Midway Meals", city = "Mandya", routeProgress = 0.62, cuisine = "lunch meals"),
            restaurant(id = "late_1", name = "Srirangapatna Late Lunch", city = "Srirangapatna", routeProgress = 0.82, cuisine = "lunch meals"),
        )
        val early = engine.debugSelectMealOptionsForTest(
            restaurants = pool,
            city = "Mysuru",
            meal = "lunch",
            tripPhase = TripPhase.EN_ROUTE,
            sourceCity = "Bengaluru",
            destinationCity = "Mysuru",
            currentCity = "Ramanagara",
            routeProgressNow = 0.30,
            requestScopeId = "trip-progress-cache",
            dayNumber = 1,
        )
        val late = engine.debugSelectMealOptionsForTest(
            restaurants = pool,
            city = "Mysuru",
            meal = "lunch",
            tripPhase = TripPhase.EN_ROUTE,
            sourceCity = "Bengaluru",
            destinationCity = "Mysuru",
            currentCity = "Srirangapatna",
            routeProgressNow = 0.80,
            requestScopeId = "trip-progress-cache",
            dayNumber = 1,
        )

        assertTrue(early.isNotEmpty())
        assertTrue(late.isNotEmpty())
        assertTrue("Early anchor should select non-late candidate: ${early.first().name}", early.first().name.contains("Ramanagara", ignoreCase = true) || early.first().name.contains("Mandya", ignoreCase = true))
        assertTrue("Late anchor should select late corridor candidate: ${late.first().name}", late.first().name.contains("Srirangapatna", ignoreCase = true))
        assertNotEquals("Cache must not leak early anchor result into late anchor request", early.first().name, late.first().name)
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

    private fun restaurant(
        id: String,
        name: String,
        city: String,
        routeProgress: Double,
        cuisine: String = "",
        tags: Map<String, String> = emptyMap(),
    ): PoiPoint = PoiPoint(
        id = id,
        name = name,
        lat = 12.95 + (routeProgress / 10.0),
        lon = 77.55 + (routeProgress / 10.0),
        category = "restaurant",
        area = city,
        tags = tags + mapOf(
            "city" to city,
            "cuisine" to cuisine,
            "route_progress" to routeProgress.toString(),
            "distance_from_route_km" to if (routeProgress in 0.05..0.95) "1.2" else "7.8",
            "source_quality" to "curated-offline",
            "data_source" to "curated-offline",
        ),
    )
}
