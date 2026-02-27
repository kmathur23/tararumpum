package com.tararumpum.mobile.planner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptivePlannerTunerTest {

    @Test
    fun switchesToFastModeWhenLatencyIsHigh() {
        val tuner = AdaptivePlannerTuner()
        repeat(4) {
            tuner.record(
                AdaptivePlannerTuner.StageMetrics(
                    totalMs = 13_500,
                    geocodeMs = 800,
                    routeMs = 1_500,
                    poiMs = 5_600,
                    ragMs = 120,
                    llmMs = 4_300,
                    weatherMs = 400,
                ),
            )
        }
        val profile = tuner.currentProfile()
        assertEquals("fast", profile.mode)
        assertTrue(profile.poiLimitScale < 0.8)
        assertTrue(profile.llmPrimaryTimeoutMs <= 4_000)
    }

    @Test
    fun switchesToQualityModeWhenLatencyIsLow() {
        val tuner = AdaptivePlannerTuner()
        repeat(5) {
            tuner.record(
                AdaptivePlannerTuner.StageMetrics(
                    totalMs = 5_200,
                    geocodeMs = 280,
                    routeMs = 620,
                    poiMs = 1_600,
                    ragMs = 40,
                    llmMs = 1_500,
                    weatherMs = 140,
                ),
            )
        }
        val profile = tuner.currentProfile()
        assertEquals("quality", profile.mode)
        assertTrue(profile.ragTopK >= 6)
        assertTrue(profile.llmNumPredict >= 112)
    }

    @Test
    fun scaledLimitClampsIntoRange() {
        assertEquals(8, AdaptivePlannerTuner.scaledLimit(base = 14, scale = 0.6, minLimit = 8))
        assertEquals(24, AdaptivePlannerTuner.scaledLimit(base = 40, scale = 1.0, minLimit = 3, maxLimit = 24))
        assertEquals(3, AdaptivePlannerTuner.scaledLimit(base = 2, scale = 0.4, minLimit = 3))
    }
}
