package com.tararumpum.mobile.planner

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.tararumpum.mobile.model.TripRequest
import java.io.File
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

internal enum class DeviceTier {
    Low,
    Mid,
    High,
}

internal enum class GgufQuantPreset {
    Q4_K_M,
    Q5_K_M,
}

internal enum class GenerationMode {
    ItineraryJson,
    Chat,
}

internal data class DeviceProfile(
    val tier: DeviceTier,
    val totalRamMb: Int,
    val cpuCores: Int,
    val performanceCores: Int,
    val quantPreset: GgufQuantPreset,
    val maxContextTokens: Int,
    val promptBatch: Int,
    val preferredThreads: Int,
    val preferredOnDeviceBackends: List<String>,
    val supportsGpuAcceleration: Boolean,
    val supportsNnapiAcceleration: Boolean,
) {
    val label: String
        get() = "${tier.name.lowercase(Locale.US)}-${quantPreset.name.lowercase(Locale.US)}"

    fun allowsLlamaCppGpu(binaryPath: String): Boolean {
        if (!supportsGpuAcceleration || binaryPath.isBlank()) return false
        val hint = binaryPath.lowercase(Locale.US)
        return listOf("vulkan", "opencl", "clblast", "gpu").any { it in hint }
    }
}

internal data class PromptBudget(
    val maxChars: Int,
    val maxAllowedActivities: Int,
    val maxRouteFacts: Int,
    val maxStopFacts: Int,
    val maxFactLibrary: Int,
    val maxPoiGroups: Int,
    val maxPoisPerGroup: Int,
    val maxUnknowns: Int,
)

internal data class GenerationPreset(
    val mode: GenerationMode,
    val temperature: Double,
    val topP: Double,
    val topK: Int,
    val repeatPenalty: Double,
    val maxOutputTokens: Int,
    val stopOnJsonClose: Boolean,
)

internal data class ThermalState(
    val temperatureC: Float?,
    val throttled: Boolean,
    val reason: String = "",
)

internal data class RuntimeTuning(
    val quantPreset: GgufQuantPreset,
    val contextTokens: Int,
    val batchSize: Int,
    val threads: Int,
    val gpuLayers: Int,
    val thermalState: ThermalState,
)

internal data class PromptPackage(
    val prompt: String,
    val promptHash: String,
    val prefixHash: String,
    val estimatedPromptTokens: Int,
    val estimatedOutputTokens: Int,
    val truncatedSections: List<String>,
)

internal data class LlmExecutionMetrics(
    val backend: String,
    val promptChars: Int,
    val promptTokens: Int,
    val outputChars: Int,
    val outputTokens: Int,
    val ttftMs: Long?,
    val totalMs: Long,
    val avgTokensPerSec: Double,
    val tailTokensPerSec: Double,
    val heapKb: Long,
    val thermalC: Float?,
    val throttled: Boolean,
    val cacheHit: Boolean = false,
)

internal object LlmRuntimeSupport {
    const val DefaultLlama3Q4 = "Llama-3.2-3B-Instruct-Q4_K_M.gguf"
    const val DefaultLlama3Q5 = "Llama-3.2-3B-Instruct-Q5_K_M.gguf"

    private const val JsonStopToken = "\"day_plan\""
    private const val JsonTask = "Generate day-wise itinerary."
    private const val StableSystemPrompt =
        "You are an India travel planner. Return only valid JSON. " +
            "Narrate and format only from GroundingBundle facts. " +
            "Never invent POIs, timings, prices, schedules, closures, or fees. " +
            "If unknowns exist, ask exactly one clarifying question or request live lookup."

    fun detectDeviceProfile(context: Context): DeviceProfile {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)
        val totalRamMb = ((memoryInfo.totalMem / (1024L * 1024L)).toInt()).coerceAtLeast(2048)
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val performanceCores = detectPerformanceCores(cpuCores)
        val packageManager = context.packageManager
        val backendNames = runCatching { LlmInference.Backend.values().map { it.name } }.getOrDefault(emptyList())
        val hasOpenGlEs3 = runCatching {
            (activityManager?.deviceConfigurationInfo?.reqGlEsVersion ?: 0) >= 0x30000
        }.getOrDefault(false)
        val hasVulkan = runCatching {
            packageManager?.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_LEVEL) == true ||
                packageManager?.hasSystemFeature("android.hardware.vulkan.level") == true
        }.getOrDefault(false)
        val tier = when {
            totalRamMb >= 10_240 && performanceCores >= 4 -> DeviceTier.High
            totalRamMb >= 6_144 && performanceCores >= 3 -> DeviceTier.Mid
            else -> DeviceTier.Low
        }
        val supportsGpu = "GPU" in backendNames && (hasVulkan || hasOpenGlEs3) && totalRamMb >= 4_096
        val supportsNnapi = "NNAPI" in backendNames && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && totalRamMb >= 4_096
        val quantPreset = if (tier == DeviceTier.High && Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()) {
            GgufQuantPreset.Q5_K_M
        } else {
            GgufQuantPreset.Q4_K_M
        }
        val maxContext = when (tier) {
            DeviceTier.High -> 8_192
            DeviceTier.Mid -> 4_096
            DeviceTier.Low -> 2_048
        }
        val batch = when (tier) {
            DeviceTier.High -> 512
            DeviceTier.Mid -> 256
            DeviceTier.Low -> 128
        }
        val threads = when (tier) {
            DeviceTier.High -> performanceCores.coerceIn(3, 6)
            DeviceTier.Mid -> performanceCores.coerceIn(2, 4)
            DeviceTier.Low -> performanceCores.coerceIn(2, 3)
        }
        val preferredBackends = buildList {
            if (supportsGpu) add("GPU")
            if (supportsNnapi) add("NNAPI")
            add("CPU")
        }.distinct()
        return DeviceProfile(
            tier = tier,
            totalRamMb = totalRamMb,
            cpuCores = cpuCores,
            performanceCores = performanceCores,
            quantPreset = quantPreset,
            maxContextTokens = maxContext,
            promptBatch = batch,
            preferredThreads = threads,
            preferredOnDeviceBackends = preferredBackends,
            supportsGpuAcceleration = supportsGpu,
            supportsNnapiAcceleration = supportsNnapi,
        )
    }

    fun selectOnDeviceModelFile(
        context: Context,
        requestedFile: String,
        deviceProfile: DeviceProfile,
    ): String {
        val cleaned = requestedFile.trim()
        val tierDefault = when (deviceProfile.quantPreset) {
            GgufQuantPreset.Q5_K_M -> DefaultLlama3Q5
            GgufQuantPreset.Q4_K_M -> DefaultLlama3Q4
        }
        val baseline = when {
            cleaned.isBlank() -> tierDefault
            cleaned.endsWith(".task", ignoreCase = true) -> tierDefault
            cleaned.contains("gemma", ignoreCase = true) -> tierDefault
            else -> cleaned
        }
        val q4Variant = baseline.replace("Q5_K_M", "Q4_K_M", ignoreCase = true)
        val q5Variant = baseline.replace("Q4_K_M", "Q5_K_M", ignoreCase = true)
        val candidates = when (deviceProfile.quantPreset) {
            GgufQuantPreset.Q5_K_M -> listOf(q5Variant, baseline, q4Variant, DefaultLlama3Q5, DefaultLlama3Q4)
            GgufQuantPreset.Q4_K_M -> listOf(q4Variant, baseline, q5Variant, DefaultLlama3Q4, DefaultLlama3Q5)
        }.distinct()
        return candidates.firstOrNull { OnDeviceModelStore.installedModelPath(context, it) != null } ?: baseline
    }

    fun readThermalState(
        context: Context,
        recentMetrics: LlmExecutionMetrics?,
    ): ThermalState {
        val batteryStatus = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val tempDeci = batteryStatus?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val temperatureC = if (tempDeci > 0) tempDeci / 10f else null
        val sustainedSlowdown = recentMetrics?.let {
            it.totalMs >= 6_000L || (it.avgTokensPerSec in 0.01..7.0)
        } ?: false
        val throttled = (temperatureC ?: 0f) >= 39.5f || sustainedSlowdown
        val reason = when {
            (temperatureC ?: 0f) >= 42f -> "hot-device"
            throttled && sustainedSlowdown -> "sustained-slowdown"
            throttled -> "thermal-guard"
            else -> ""
        }
        return ThermalState(
            temperatureC = temperatureC,
            throttled = throttled,
            reason = reason,
        )
    }

    fun generationPreset(
        mode: GenerationMode,
        lowPowerMode: Boolean,
        thermalState: ThermalState,
    ): GenerationPreset {
        val thermalTightening = if (thermalState.throttled) 0.92 else 1.0
        return when (mode) {
            GenerationMode.ItineraryJson -> {
                val baseMaxTokens = when {
                    lowPowerMode -> 256
                    thermalState.throttled -> 288
                    else -> 384
                }
                GenerationPreset(
                    mode = mode,
                    temperature = 0.12,
                    topP = 0.82 * thermalTightening,
                    topK = if (lowPowerMode) 24 else 32,
                    repeatPenalty = 1.06,
                    maxOutputTokens = baseMaxTokens,
                    stopOnJsonClose = true,
                )
            }
            GenerationMode.Chat -> GenerationPreset(
                mode = mode,
                temperature = if (lowPowerMode) 0.35 else 0.45,
                topP = 0.9 * thermalTightening,
                topK = if (lowPowerMode) 28 else 40,
                repeatPenalty = 1.03,
                maxOutputTokens = if (lowPowerMode) 256 else 512,
                stopOnJsonClose = false,
            )
        }
    }

    fun runtimeTuning(
        deviceProfile: DeviceProfile,
        requestedThreads: Int,
        requestedGpuLayers: Int,
        requestedContextTokens: Int,
        thermalState: ThermalState,
        llamaCppBinaryPath: String = "",
    ): RuntimeTuning {
        val thermalThreadCap = if (thermalState.throttled) 1 else 0
        val threads = if (requestedThreads > 0) {
            requestedThreads
        } else {
            deviceProfile.preferredThreads
        }.coerceIn(1, deviceProfile.preferredThreads)
            .minus(thermalThreadCap)
            .coerceAtLeast(1)

        val ctx = minOf(
            requestedContextTokens.coerceAtLeast(1024),
            deviceProfile.maxContextTokens,
        ).let { value ->
            if (thermalState.throttled) (value * 0.75).roundToInt().coerceAtLeast(1024) else value
        }

        val batch = when (deviceProfile.tier) {
            DeviceTier.High -> 512
            DeviceTier.Mid -> 256
            DeviceTier.Low -> 128
        }.let { value ->
            if (thermalState.throttled) (value * 0.75).roundToInt().coerceAtLeast(96) else value
        }

        val gpuLayers = if (deviceProfile.allowsLlamaCppGpu(llamaCppBinaryPath)) {
            requestedGpuLayers.coerceAtLeast(0).let { value ->
                val bounded = when (deviceProfile.tier) {
                    DeviceTier.High -> value.coerceAtMost(32)
                    DeviceTier.Mid -> value.coerceAtMost(20)
                    DeviceTier.Low -> 0
                }
                if (thermalState.throttled) minOf(bounded, 12) else bounded
            }
        } else {
            0
        }

        return RuntimeTuning(
            quantPreset = deviceProfile.quantPreset,
            contextTokens = ctx,
            batchSize = batch,
            threads = threads,
            gpuLayers = gpuLayers,
            thermalState = thermalState,
        )
    }

    fun buildPromptPackage(
        request: TripRequest,
        ragGrounding: FileRagStore.GroundingBundle,
        deviceProfile: DeviceProfile,
        preset: GenerationPreset,
    ): PromptPackage {
        val budget = promptBudget(deviceProfile, preset.mode)
        val truncated = mutableListOf<String>()
        val outputSchema = outputSchemaJson(ragGrounding, request)

        var allowedActivities = ragGrounding.generationContext.allowedActivities
            .map { it.trim().take(96) }
            .filter { it.isNotBlank() }
            .take(budget.maxAllowedActivities)
        var routeFacts = ragGrounding.routeFactMeta
            .take(budget.maxRouteFacts)
            .map { fact ->
                JSONObject().apply {
                    put("fact_id", fact.factId)
                    put("city", fact.city)
                    put("segment", fact.segmentLabel)
                    put("distance_km", fact.distanceKm ?: JSONObject.NULL)
                    put("eta_min", fact.etaMinutes ?: JSONObject.NULL)
                    put("why", fact.whySelected.take(2).joinToString("; ").take(120))
                    put("source", fact.source)
                }
            }
        var stopFacts = ragGrounding.stopFactMeta.values
            .take(budget.maxStopFacts)
            .map { fact ->
                JSONObject().apply {
                    put("day", fact.day)
                    put("activity_key", fact.activityKey.take(72))
                    put("city", fact.city)
                    put("why", fact.whySelected.take(2).joinToString("; ").take(120))
                    put("source", fact.source)
                }
            }
        var groupedPois = ragGrounding.groupedPois
            .take(budget.maxPoiGroups)
            .map { group ->
                JSONObject().apply {
                    put("label", group.label.take(48))
                    put("day", group.day ?: JSONObject.NULL)
                    put("area", group.area.take(48))
                    put(
                        "pois",
                        JSONArray(
                            group.pois.take(budget.maxPoisPerGroup).map { poi ->
                                JSONObject().apply {
                                    put("name", poi.name.take(64))
                                    put("category", poi.category.take(24))
                                    put("area", poi.area.take(48))
                                    put("eta_min", poi.etaMinutes ?: JSONObject.NULL)
                                    put("distance_km", poi.distanceKm ?: JSONObject.NULL)
                                    put("why", poi.whySelected.take(120))
                                    put("source", poi.source)
                                }
                            },
                        ),
                    )
                }
            }
        var factLibrary = ragGrounding.factLookup.values
            .take(budget.maxFactLibrary)
            .map { fact ->
                JSONObject().apply {
                    put("fact_id", fact.factId)
                    put("text", fact.content.take(140))
                }
            }
        var unknowns = ragGrounding.unknowns.take(budget.maxUnknowns)

        fun buildPrompt(): String {
            val input = JSONObject().apply {
                put("source", ragGrounding.generationContext.source.ifBlank { request.source })
                put("destination", ragGrounding.generationContext.destination.ifBlank { request.destination })
                put("days", if (ragGrounding.generationContext.recommendedDays > 0) ragGrounding.generationContext.recommendedDays else request.days)
                put("pace", ragGrounding.generationContext.pace.ifBlank { request.pace })
                put("interests", JSONArray(ragGrounding.generationContext.interests.ifEmpty { request.interests }.take(8)))
                put("allowed_activities", JSONArray(allowedActivities))
                put(
                    "query_spec",
                    JSONObject().apply {
                        put("intent", ragGrounding.querySpec.intent.name)
                        put("city_hints", JSONArray(ragGrounding.querySpec.cityHints.take(6)))
                        put("interests", JSONArray(ragGrounding.querySpec.interests.take(8)))
                        put("category_hints", JSONArray(ragGrounding.querySpec.categoryHints.take(8)))
                        put("transport", ragGrounding.querySpec.transportPreference ?: JSONObject.NULL)
                        put("duration_days", ragGrounding.querySpec.durationDays)
                    },
                )
                put("route_facts", JSONArray(routeFacts))
                put("stop_fact_options", JSONArray(stopFacts))
                put("grouped_pois", JSONArray(groupedPois))
                put("fact_library", JSONArray(factLibrary))
                put("confidence", ragGrounding.confidence)
                put("unknowns", JSONArray(unknowns))
                put("requires_live_lookup", ragGrounding.requiresLiveLookup)
                put("clarifying_question_hint", ragGrounding.clarifyingQuestion.ifBlank { JSONObject.NULL })
            }
            return buildString {
                append("Return only JSON. No markdown or explanation.\n")
                append("System: ")
                append(StableSystemPrompt)
                append('\n')
                append("Task: ")
                append(JsonTask)
                append('\n')
                append("Output schema: ")
                append(outputSchema.toString())
                append('\n')
                append("Input: ")
                append(input.toString())
            }
        }

        var prompt = buildPrompt()
        while (prompt.length > budget.maxChars) {
            when {
                factLibrary.isNotEmpty() -> {
                    factLibrary = factLibrary.dropLast(1)
                    truncated += "fact_library"
                }
                groupedPois.isNotEmpty() && ((groupedPois.last().optJSONArray("pois")?.length() ?: 0) > 1) -> {
                    val lastGroup = groupedPois.last()
                    val trimmedGroup = JSONObject(lastGroup.toString()).apply {
                        val pois = optJSONArray("pois") ?: JSONArray()
                        if (pois.length() > 1) {
                            val smaller = JSONArray()
                            for (i in 0 until (pois.length() - 1)) smaller.put(pois.get(i))
                            put("pois", smaller)
                        }
                    }
                    groupedPois = groupedPois.dropLast(1) + trimmedGroup
                    truncated += "grouped_pois"
                }
                groupedPois.isNotEmpty() -> {
                    groupedPois = groupedPois.dropLast(1)
                    truncated += "grouped_pois"
                }
                allowedActivities.size > 12 -> {
                    allowedActivities = allowedActivities.dropLast(4)
                    truncated += "allowed_activities"
                }
                stopFacts.isNotEmpty() -> {
                    stopFacts = stopFacts.dropLast(1)
                    truncated += "stop_fact_options"
                }
                routeFacts.size > 4 -> {
                    routeFacts = routeFacts.dropLast(1)
                    truncated += "route_facts"
                }
                unknowns.isNotEmpty() -> {
                    unknowns = unknowns.dropLast(1)
                    truncated += "unknowns"
                }
                else -> break
            }
            prompt = buildPrompt()
        }
        val stablePrefix = buildString {
            append(StableSystemPrompt)
            append('|')
            append(JsonTask)
            append('|')
            append(outputSchema.toString())
        }
        return PromptPackage(
            prompt = prompt,
            promptHash = sha256(prompt),
            prefixHash = sha256(stablePrefix),
            estimatedPromptTokens = estimateTokens(prompt),
            estimatedOutputTokens = preset.maxOutputTokens,
            truncatedSections = truncated.distinct(),
        )
    }

    fun buildLegacyPromptForBenchmark(
        request: TripRequest,
        ragGrounding: FileRagStore.GroundingBundle,
    ): String {
        val routeFacts = ragGrounding.routeFactMeta.take(8).map { fact ->
            JSONObject().apply {
                put("fact_id", fact.factId)
                put("city", fact.city)
                put("source", fact.source)
                put("text", fact.title)
                put("distance_km", fact.distanceKm ?: JSONObject.NULL)
                put("eta_min", fact.etaMinutes ?: JSONObject.NULL)
                put("segment", fact.segmentLabel)
                put("why_selected", JSONArray(fact.whySelected))
                put("constraints_matched", JSONArray(fact.constraintsMatched))
                put("unknowns", JSONArray(fact.unknowns))
            }
        }
        val stopFactOptions = ragGrounding.stopFactMeta.entries.take(50).map { (key, fact) ->
            JSONObject().apply {
                put("day", fact.day)
                put("activity", key.substringAfter(":", ""))
                put("fact_id", fact.factId)
                put("city", fact.city)
                put("why_selected", JSONArray(fact.whySelected))
                put("constraints_matched", JSONArray(fact.constraintsMatched))
                put("source", fact.source)
                put("unknowns", JSONArray(fact.unknowns))
            }
        }
        val factLibrary = ragGrounding.factLookup.values.take(64).map { fact ->
            JSONObject().apply {
                put("fact_id", fact.factId)
                put("text", fact.content)
            }
        }
        val groupedPois = ragGrounding.groupedPois.take(16).map { group ->
            JSONObject().apply {
                put("label", group.label)
                put("day", group.day ?: JSONObject.NULL)
                put("area", group.area)
                put(
                    "pois",
                    JSONArray(group.pois.map { poi ->
                        JSONObject().apply {
                            put("name", poi.name)
                            put("category", poi.category)
                            put("area", poi.area)
                            put("eta_min", poi.etaMinutes ?: JSONObject.NULL)
                            put("distance_km", poi.distanceKm ?: JSONObject.NULL)
                            put("why_selected", poi.whySelected)
                            put("source", poi.source)
                            put("unknowns", JSONArray(poi.unknowns))
                        }
                    }),
                )
            }
        }
        val legacy = JSONObject().apply {
            put("system", StableSystemPrompt)
            put("task", JsonTask)
            put(
                "input",
                JSONObject().apply {
                    put("source", ragGrounding.generationContext.source.ifBlank { request.source })
                    put("destination", ragGrounding.generationContext.destination.ifBlank { request.destination })
                    put("days", if (ragGrounding.generationContext.recommendedDays > 0) ragGrounding.generationContext.recommendedDays else request.days)
                    put("pace", ragGrounding.generationContext.pace.ifBlank { request.pace })
                    put("interests", JSONArray(ragGrounding.generationContext.interests.ifEmpty { request.interests }))
                    put("allowed_activities", JSONArray(ragGrounding.generationContext.allowedActivities.take(80)))
                    put("query_spec", JSONObject().apply {
                        put("intent", ragGrounding.querySpec.intent.name)
                        put("city_hints", JSONArray(ragGrounding.querySpec.cityHints))
                        put("interests", JSONArray(ragGrounding.querySpec.interests.toList()))
                        put("category_hints", JSONArray(ragGrounding.querySpec.categoryHints.toList()))
                        put("transport", ragGrounding.querySpec.transportPreference ?: JSONObject.NULL)
                        put("duration_days", ragGrounding.querySpec.durationDays)
                    })
                    put("grouped_pois", JSONArray(groupedPois))
                    put("route_facts", JSONArray(routeFacts))
                    put("stop_fact_options", JSONArray(stopFactOptions))
                    put("fact_library", JSONArray(factLibrary))
                    put("confidence", ragGrounding.confidence)
                    put("unknowns", JSONArray(ragGrounding.unknowns))
                    put("requires_live_lookup", ragGrounding.requiresLiveLookup)
                    put("clarifying_question_hint", if (ragGrounding.clarifyingQuestion.isBlank()) JSONObject.NULL else ragGrounding.clarifyingQuestion)
                },
            )
            put("output_schema", outputSchemaJson(ragGrounding, request))
        }
        return buildString {
            append("Return only JSON. No markdown or explanation.\n")
            append("Schema root key must be day_plan.\n")
            append(legacy.toString())
        }
    }

    fun promptCacheFile(context: Context, prefixHash: String): File =
        File(context.cacheDir, "llm_prompt_cache").apply { mkdirs() }
            .resolve("$prefixHash.bin")

    fun jsonLooksComplete(text: String): Boolean {
        var braceDepth = 0
        var inString = false
        var escaping = false
        var sawJsonStart = false
        text.forEach { ch ->
            when {
                escaping -> escaping = false
                ch == '\\' && inString -> escaping = true
                ch == '"' -> inString = !inString
                !inString && ch == '{' -> {
                    braceDepth += 1
                    sawJsonStart = true
                }
                !inString && ch == '}' -> braceDepth = (braceDepth - 1).coerceAtLeast(0)
            }
        }
        return sawJsonStart && braceDepth == 0 && text.contains(JsonStopToken)
    }

    fun estimateTokens(text: String): Int =
        ((text.trim().length / 4.0).roundToInt()).coerceAtLeast(1)

    fun measureMetrics(
        backend: String,
        promptPackage: PromptPackage,
        output: String,
        ttftNs: Long?,
        totalNs: Long,
        thermalState: ThermalState,
        cacheHit: Boolean,
    ): LlmExecutionMetrics {
        val outputTokens = estimateTokens(output)
        val totalMs = (totalNs / 1_000_000L).coerceAtLeast(1L)
        val ttftMs = ttftNs?.let { (it / 1_000_000L).coerceAtLeast(1L) }
        val avgTokensPerSec = (outputTokens * 1000.0) / totalMs.toDouble()
        val tailTokens = (outputTokens / 2).coerceAtLeast(1)
        val tailMs = (totalMs - (ttftMs ?: 0L)).coerceAtLeast(1L)
        val tailTokensPerSec = (tailTokens * 1000.0) / tailMs.toDouble()
        val runtime = Runtime.getRuntime()
        val heapKb = ((runtime.totalMemory() - runtime.freeMemory()) / 1024L).coerceAtLeast(0L)
        return LlmExecutionMetrics(
            backend = backend,
            promptChars = promptPackage.prompt.length,
            promptTokens = promptPackage.estimatedPromptTokens,
            outputChars = output.length,
            outputTokens = outputTokens,
            ttftMs = ttftMs,
            totalMs = totalMs,
            avgTokensPerSec = avgTokensPerSec,
            tailTokensPerSec = tailTokensPerSec,
            heapKb = heapKb,
            thermalC = thermalState.temperatureC,
            throttled = thermalState.throttled,
            cacheHit = cacheHit,
        )
    }

    private fun promptBudget(
        deviceProfile: DeviceProfile,
        mode: GenerationMode,
    ): PromptBudget {
        val scale = when (deviceProfile.tier) {
            DeviceTier.High -> 1.0
            DeviceTier.Mid -> 0.82
            DeviceTier.Low -> 0.62
        }
        val baseChars = when (mode) {
            GenerationMode.ItineraryJson -> 8_000
            GenerationMode.Chat -> 10_000
        }
        return PromptBudget(
            maxChars = (baseChars * scale).roundToInt().coerceAtLeast(3_500),
            maxAllowedActivities = (56 * scale).roundToInt().coerceAtLeast(16),
            maxRouteFacts = (8 * scale).roundToInt().coerceAtLeast(4),
            maxStopFacts = (18 * scale).roundToInt().coerceAtLeast(6),
            maxFactLibrary = (32 * scale).roundToInt().coerceAtLeast(8),
            maxPoiGroups = (10 * scale).roundToInt().coerceAtLeast(4),
            maxPoisPerGroup = (4 * scale).roundToInt().coerceAtLeast(2),
            maxUnknowns = (8 * scale).roundToInt().coerceAtLeast(3),
        )
    }

    private fun outputSchemaJson(
        ragGrounding: FileRagStore.GroundingBundle,
        request: TripRequest,
    ): JSONObject {
        val destination = ragGrounding.generationContext.destination.ifBlank { request.destination }
        return JSONObject().apply {
            put("readable_summary", "Short grounded trip summary.")
            put("clarifying_question", JSONObject.NULL)
            put("requires_live_lookup", false)
            put(
                "day_plan",
                JSONArray().put(
                    JSONObject().apply {
                        put("day", 1)
                        put("base_city", destination)
                        put("morning", JSONArray().put("Activity 1"))
                        put("afternoon", JSONArray().put("Activity 2"))
                        put("evening", JSONArray().put("Activity 3"))
                        put("note_fact_ids", JSONArray().put("R01"))
                    },
                ),
            )
        }
    }

    private fun detectPerformanceCores(cpuCores: Int): Int {
        return runCatching {
            val cpuDir = File("/sys/devices/system/cpu")
            val freqs = cpuDir.listFiles()
                .orEmpty()
                .filter { it.name.matches(Regex("cpu[0-9]+")) }
                .mapNotNull { core ->
                    File(core, "cpufreq/cpuinfo_max_freq")
                        .takeIf { it.exists() }
                        ?.readText()
                        ?.trim()
                        ?.toLongOrNull()
                }
            if (freqs.isEmpty()) {
                fallbackPerformanceCores(cpuCores)
            } else {
                val maxFreq = freqs.maxOrNull() ?: return@runCatching fallbackPerformanceCores(cpuCores)
                freqs.count { it >= (maxFreq * 0.85).toLong() }.coerceAtLeast(1)
            }
        }.getOrDefault(fallbackPerformanceCores(cpuCores))
    }

    private fun fallbackPerformanceCores(cpuCores: Int): Int =
        when {
            cpuCores >= 8 -> 4
            cpuCores >= 6 -> 3
            else -> 2
        }

    private fun sha256(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }
}
