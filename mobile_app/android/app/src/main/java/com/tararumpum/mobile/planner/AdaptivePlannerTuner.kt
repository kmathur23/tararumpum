package com.tararumpum.mobile.planner

import kotlin.math.max
import kotlin.math.min

/**
 * In-memory adaptive tuning loop driven by stage latency telemetry.
 * It adjusts planner knobs for subsequent requests (no persisted state).
 */
class AdaptivePlannerTuner {
    private val lock = Any()
    private var state = State()

    fun currentProfile(): AdaptiveProfile =
        synchronized(lock) { state.toProfile() }

    fun record(metrics: StageMetrics): AdaptiveProfile =
        synchronized(lock) {
            state = state.next(metrics)
            state.toProfile()
        }

    data class StageMetrics(
        val totalMs: Long,
        val geocodeMs: Long,
        val routeMs: Long,
        val poiMs: Long,
        val ragMs: Long,
        val llmMs: Long,
        val weatherMs: Long,
    )

    data class AdaptiveProfile(
        val mode: String,
        val routeSampleDelta: Int,
        val poiLimitScale: Double,
        val ragTopK: Int,
        val llmPrimaryTimeoutMs: Long,
        val llmFallbackTimeoutMs: Long,
        val llmNumPredict: Int,
        val ollamaCtxScale: Double = 1.0,
        val ollamaKeepRatio: Double = 0.2,
        val samplingTopK: Int = 36,
        val samplingTopP: Double = 0.9,
    )

    private data class State(
        val mode: String = "fast",
        val samples: Int = 0,
        val ewmaTotalMs: Double = 0.0,
        val ewmaPoiMs: Double = 0.0,
        val ewmaLlmMs: Double = 0.0,
    ) {
        fun next(m: StageMetrics): State {
            val alpha = 0.28
            val nextSamples = samples + 1
            val total = ewma(ewmaTotalMs, m.totalMs.toDouble(), alpha, nextSamples)
            val poi = ewma(ewmaPoiMs, m.poiMs.toDouble(), alpha, nextSamples)
            val llm = ewma(ewmaLlmMs, m.llmMs.toDouble(), alpha, nextSamples)
            val nextMode = when {
                total > 8_500.0 || poi > 3_400.0 || llm > 3_100.0 -> "fast"
                total < 5_400.0 && poi < 1_900.0 && llm < 1_900.0 -> "quality"
                else -> "balanced"
            }
            return copy(
                mode = nextMode,
                samples = nextSamples,
                ewmaTotalMs = total,
                ewmaPoiMs = poi,
                ewmaLlmMs = llm,
            )
        }

        fun toProfile(): AdaptiveProfile {
            return when (mode) {
                "fast" -> AdaptiveProfile(
                    mode = mode,
                    routeSampleDelta = -2,
                    poiLimitScale = 0.62,
                    ragTopK = 4,
                    llmPrimaryTimeoutMs = 2_200,
                    llmFallbackTimeoutMs = 1_800,
                    llmNumPredict = 56,
                    ollamaCtxScale = 0.66,
                    ollamaKeepRatio = 0.12,
                    samplingTopK = 20,
                    samplingTopP = 0.86,
                )
                "quality" -> AdaptiveProfile(
                    mode = mode,
                    routeSampleDelta = 0,
                    poiLimitScale = 1.0,
                    ragTopK = 6,
                    llmPrimaryTimeoutMs = 4_500,
                    llmFallbackTimeoutMs = 3_800,
                    llmNumPredict = 112,
                    ollamaCtxScale = 1.25,
                    ollamaKeepRatio = 0.24,
                    samplingTopK = 52,
                    samplingTopP = 0.93,
                )
                else -> AdaptiveProfile(
                    mode = "balanced",
                    routeSampleDelta = 0,
                    poiLimitScale = 0.78,
                    ragTopK = 5,
                    llmPrimaryTimeoutMs = 3_200,
                    llmFallbackTimeoutMs = 2_500,
                    llmNumPredict = 80,
                    ollamaCtxScale = 0.84,
                    ollamaKeepRatio = 0.16,
                    samplingTopK = 30,
                    samplingTopP = 0.89,
                )
            }
        }

        private fun ewma(prev: Double, current: Double, alpha: Double, samples: Int): Double {
            if (samples <= 1) return current
            return prev * (1.0 - alpha) + current * alpha
        }
    }

    companion object {
        fun scaledLimit(base: Int, scale: Double, minLimit: Int = 3, maxLimit: Int = 24): Int {
            val scaled = (base * scale).toInt()
            return max(minLimit, min(maxLimit, scaled))
        }
    }
}
