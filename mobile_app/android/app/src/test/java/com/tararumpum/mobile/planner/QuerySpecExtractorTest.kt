package com.tararumpum.mobile.planner

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuerySpecExtractorTest {

    @Test
    fun extractsRouteStopIntentAndExpandedCityAliases() {
        val spec = QuerySpecExtractor.fromTripContext(
            source = "Bangalore",
            destination = "Mysore",
            viaCities = listOf("Mandya", "Ramanagara"),
            interests = listOf("food", "heritage"),
            startDate = LocalDate.parse("2026-02-17"),
            durationDays = 4,
            pace = "balanced",
            dayStopTexts = listOf("Breakfast stop", "Mysore Palace"),
        )

        assertEquals(QueryIntent.DayPlan, spec.intent)
        assertTrue(spec.expandedTerms.contains("bengaluru"))
        assertTrue(spec.expandedTerms.contains("mysuru"))
        assertTrue(spec.categoryHints.contains("restaurant"))
        assertTrue(spec.categoryHints.contains("tourist"))
        assertTrue(spec.complexityScore >= 2)
    }

    @Test
    fun extractsInterestDrivenPlaceDiscovery() {
        val spec = QuerySpecExtractor.fromTripContext(
            source = "Trivandrum",
            destination = "Kochi",
            viaCities = emptyList(),
            interests = listOf("beaches", "nature", "kids"),
            startDate = LocalDate.parse("2026-05-10"),
            durationDays = 2,
            pace = "relaxed",
        )

        assertEquals(QueryIntent.FindPlaces, spec.intent)
        assertTrue(spec.expandedTerms.contains("thiruvananthapuram"))
        assertTrue(spec.interests.contains("beach"))
        assertTrue(spec.interests.contains("nature"))
        assertTrue(spec.interests.contains("kids"))
    }
}
