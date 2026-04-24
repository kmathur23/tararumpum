package com.tararumpum.mobile.planner

import com.tararumpum.mobile.model.AgendaItem
import com.tararumpum.mobile.model.DayPlan
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.junit.Assert.assertTrue

object ItineraryValidator {

    fun assertChronological(day: DayPlan) {
        val starts = day.agendaEvents.mapNotNull { event -> minutes24(event.startTime24) }
        assertTrue("Day ${day.day} events not chronological: $starts", starts == starts.sorted())
    }

    fun mealEvents(day: DayPlan, meal: String): List<AgendaItem> =
        day.agendaEvents.filter { it.type == "meal" && it.title.contains(meal, ignoreCase = true) }

    fun assertNoSourceLeak(day: DayPlan, sourceCity: String) {
        val sourceKey = sourceCity.trim().lowercase()
        val leaking = day.agendaEvents.filter { event ->
            event.type == "meal" && (
                event.poiName.lowercase().contains(sourceKey) ||
                    event.detail.lowercase().contains(sourceKey)
                )
        }
        assertTrue("Found source leak in day ${day.day}: $leaking", leaking.isEmpty())
    }

    fun assertMealProgressBand(
        day: DayPlan,
        meal: String,
        minProgress: Double,
        maxProgress: Double,
    ) {
        val items = mealEvents(day, meal)
        assertTrue("No $meal event found on day ${day.day}", items.isNotEmpty())
        val inBand = items.any { item ->
            val p = item.routeProgress ?: return@any false
            p in minProgress..maxProgress
        }
        assertTrue("$meal event not in expected progress band [$minProgress,$maxProgress] for day ${day.day}: $items", inBand)
    }

    fun assertNoMealInProgressBand(
        day: DayPlan,
        meal: String,
        minProgress: Double,
        maxProgress: Double,
        bannedCity: String,
    ) {
        val target = bannedCity.trim().lowercase()
        val leaking = mealEvents(day, meal).filter { item ->
            val p = item.routeProgress ?: return@filter false
            p in minProgress..maxProgress && (
                item.poiName.lowercase().contains(target) ||
                    item.detail.lowercase().contains(target)
                )
        }
        assertTrue("Found banned $meal placement in progress band for day ${day.day}: $leaking", leaking.isEmpty())
    }

    fun assertNear(
        item: AgendaItem,
        lat: Double,
        lon: Double,
        maxDistanceKm: Double,
    ) {
        val itemLat = item.lat ?: error("Missing latitude for ${item.title}")
        val itemLon = item.lon ?: error("Missing longitude for ${item.title}")
        val d = haversineKm(itemLat, itemLon, lat, lon)
        assertTrue("${item.title} expected within ${maxDistanceKm}km but was ${"%.2f".format(d)}km", d <= maxDistanceKm)
    }

    fun assertFar(
        item: AgendaItem,
        lat: Double,
        lon: Double,
        minDistanceKm: Double,
    ) {
        val itemLat = item.lat ?: error("Missing latitude for ${item.title}")
        val itemLon = item.lon ?: error("Missing longitude for ${item.title}")
        val d = haversineKm(itemLat, itemLon, lat, lon)
        assertTrue("${item.title} expected farther than ${minDistanceKm}km but was ${"%.2f".format(d)}km", d >= minDistanceKm)
    }

    private fun minutes24(value: String): Int? {
        val parts = value.trim().split(':')
        if (parts.size != 2) return null
        val hh = parts[0].toIntOrNull() ?: return null
        val mm = parts[1].toIntOrNull() ?: return null
        return hh * 60 + mm
    }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }
}
