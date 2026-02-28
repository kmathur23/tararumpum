package com.tararumpum.mobile.planner

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.tararumpum.mobile.data.EndpointSettings
import com.tararumpum.mobile.data.karnataka.KarnatakaAliasRegistry
import com.tararumpum.mobile.data.karnataka.KarnatakaBoundary
import com.tararumpum.mobile.data.karnataka.KarnatakaPackRepository
import com.tararumpum.mobile.data.karnataka.PoiEntity
import com.tararumpum.mobile.data.karnataka.SearchFilters
import com.tararumpum.mobile.model.DayPlan
import com.tararumpum.mobile.model.GeoPoint
import com.tararumpum.mobile.model.ItineraryPlan
import com.tararumpum.mobile.model.PlannerTelemetry
import com.tararumpum.mobile.model.PoiPoint
import com.tararumpum.mobile.model.RagInsight
import com.tararumpum.mobile.model.TravelOption
import com.tararumpum.mobile.model.TravelSegment
import com.tararumpum.mobile.model.TripRequest
import com.tararumpum.mobile.model.TripSummary
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class NativePlannerEngine(
    private val context: Context,
    private val defaultNominatimUrl: String,
    private val defaultOsrmUrl: String,
    private val defaultOverpassEndpointsCsv: String,
    private val defaultOllamaUrl: String,
    private val defaultLlamaModel: String,
    private val defaultLoraModel: String,
    private val defaultLlamaCppBinPath: String,
    private val defaultLlamaCppGpuLayers: Int,
    private val defaultLlamaCppThreads: Int,
    private val defaultOllamaNumCtx: Int,
    private val defaultOllamaNumKeep: Int,
    private val defaultOnDeviceModelUrl: String,
    private val defaultOnDeviceModelFile: String,
    private val userAgent: String,
) {
    companion object {
        private const val TAG = "TaraRumPumPlanner"
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .callTimeout(7, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val ragStore: FileRagStore by lazy { FileRagStore.fromSeededAsset(context = context) }
    private val offlinePoiIndex: OfflinePoiIndex by lazy { OfflinePoiIndex.fromSeededAsset(context = context) }
    private val karnatakaPackRepository: KarnatakaPackRepository by lazy { KarnatakaPackRepository(context) }
    private val karnatakaAliasRegistry: KarnatakaAliasRegistry by lazy { KarnatakaAliasRegistry.fromAsset(context) }
    private val karnatakaBoundary: KarnatakaBoundary by lazy { KarnatakaBoundary.fromAsset(context) }
    private val karnatakaPackInitMutex = Mutex()

    fun refreshOfflineBundles(): Int = offlinePoiIndex.refreshDownloadedBundles(context)
    private val onDeviceLock = Any()
    private val cacheLock = Any()
    private val adaptiveTuner = AdaptivePlannerTuner()
    private val geocodeCache = linkedMapLru<GeoPoint>(128)
    private val routeCache = linkedMapLru<RoutePayload>(64)
    private val overpassCache = linkedMapLru<List<PoiPoint>>(320)
    private val planCache = linkedMapLru<ItineraryPlan>(24)
    private val weatherCache = linkedMapLru<Map<String, WeatherProfile>>(128)
    private val llmPromptCache = linkedMapLru<PromptPackage>(32)
    private val llmResponseCache = linkedMapLru<CachedLlmResponse>(16)
    private val openMeteoUrl = "https://api.open-meteo.com/v1/forecast"
    private val knownCityCoords = mapOf(
        "bengaluru" to (12.9716 to 77.5946),
        "bangalore" to (12.9716 to 77.5946),
        "mysuru" to (12.2958 to 76.6394),
        "mysore" to (12.2958 to 76.6394),
        "mumbai" to (19.0760 to 72.8777),
        "pune" to (18.5204 to 73.8567),
        "delhi" to (28.6139 to 77.2090),
        "jaipur" to (26.9124 to 75.7873),
        "chennai" to (13.0827 to 80.2707),
        "hyderabad" to (17.3850 to 78.4867),
        "kolkata" to (22.5726 to 88.3639),
        "goa" to (15.2993 to 74.1240),
        "kochi" to (9.9312 to 76.2673),
        "agra" to (27.1767 to 78.0081),
        "varanasi" to (25.3176 to 82.9739),
        "leh" to (34.1526 to 77.5770),
        "salem" to (11.6643 to 78.1460),
        "manali" to (32.2432 to 77.1892),
        "munnar" to (10.0889 to 77.0595),
    )
    @Volatile private var onDeviceInference: LlmInference? = null
    @Volatile private var onDeviceModelPath: String? = null
    @Volatile private var ollamaReachabilityCache: Pair<String, Pair<Boolean, Long>>? = null
    @Volatile private var lastLlmMetrics: LlmExecutionMetrics? = null
    @Volatile private var usedOnlineFallbackInRequest: Boolean = false
    @Volatile private var karnatakaPackReady: Boolean = false
    private val geocodeCacheHits = AtomicInteger(0)
    private val routeCacheHits = AtomicInteger(0)
    private val overpassCacheHits = AtomicInteger(0)
    private val planCacheHits = AtomicInteger(0)

    init {
        ragStore.stats()
        offlinePoiIndex.stats()
    }

    suspend fun generate(
        request: TripRequest,
        endpointSettings: EndpointSettings,
        onProgress: ((PlannerProgressUpdate) -> Unit)? = null,
    ): ItineraryPlan =
        withContext(Dispatchers.IO) {
            val requestStartNs = System.nanoTime()
            usedOnlineFallbackInRequest = false
            val adaptiveProfile = adaptiveTuner.currentProfile()
            val deviceProfile = LlmRuntimeSupport.detectDeviceProfile(context)
            val thermalState = LlmRuntimeSupport.readThermalState(context, lastLlmMetrics)
            var geocodeMs = 0L
            var routeMs = 0L
            var poiMs = 0L
            var ragMs = 0L
            var llmMs = 0L
            var weatherMs = 0L

            fun emitStage(
                stage: PlannerStage,
                progress: Float = stage.defaultProgress,
                forceVisible: Boolean = false,
            ) {
                val elapsed = elapsedMs(requestStartNs)
                val showCurating = forceVisible || usedOnlineFallbackInRequest || elapsed >= 300L
                onProgress?.invoke(
                    PlannerProgressUpdate(
                        stage = stage,
                        progress = progress.coerceIn(0f, 1f),
                        showCuratingMessage = showCurating,
                        usedOnlineFallback = usedOnlineFallbackInRequest,
                        message = if (showCurating) "Sit back and relax — curating your itinerary…" else stage.label,
                    ),
                )
            }

            val nominatimUrl = ensureHttpUrl(endpointSettings.nominatimUrl, defaultNominatimUrl)
            val osrmUrl = ensureHttpUrl(endpointSettings.osrmUrl, defaultOsrmUrl)
            val overpassEndpoints = parseHttpUrlCsv(
                endpointSettings.overpassEndpointsCsv,
                defaultOverpassEndpointsCsv,
            )
            val ollamaUrl = ensureHttpUrl(endpointSettings.ollamaUrl, defaultOllamaUrl)
            val llamaModel = endpointSettings.llamaModel?.ifBlank { null }?.take(64) ?: defaultLlamaModel
            val loraModel = defaultLoraModel.trim().take(64)
            val llamaCppBinPath = defaultLlamaCppBinPath.trim()
            val requestedLlamaCppGpuLayers = defaultLlamaCppGpuLayers.coerceIn(0, 120)
            val requestedLlamaCppThreads = if (defaultLlamaCppThreads > 0) {
                defaultLlamaCppThreads.coerceIn(1, 16)
            } else {
                deviceProfile.preferredThreads
            }
            val ollamaNumCtx = endpointSettings.ollamaNumCtx?.toIntOrNull()?.coerceIn(512, 8192) ?: defaultOllamaNumCtx
            val requestedOllamaKeep = endpointSettings.ollamaNumKeep?.toIntOrNull()?.coerceIn(64, 1024) ?: defaultOllamaNumKeep
            val scaledOllamaNumCtx = (ollamaNumCtx * adaptiveProfile.ollamaCtxScale).toInt().coerceIn(512, 8192)
            val runtimeTuning = LlmRuntimeSupport.runtimeTuning(
                deviceProfile = deviceProfile,
                requestedThreads = requestedLlamaCppThreads,
                requestedGpuLayers = requestedLlamaCppGpuLayers,
                requestedContextTokens = scaledOllamaNumCtx,
                thermalState = thermalState,
                llamaCppBinaryPath = llamaCppBinPath,
            )
            val llamaCppGpuLayers = runtimeTuning.gpuLayers
            val llamaCppThreads = runtimeTuning.threads
            val tunedOllamaNumCtx = min(runtimeTuning.contextTokens, scaledOllamaNumCtx).coerceIn(512, 8192)
            val keepByRatio = (tunedOllamaNumCtx * adaptiveProfile.ollamaKeepRatio).toInt().coerceIn(64, 1024)
            val tunedOllamaNumKeep = when (adaptiveProfile.mode) {
                "quality" -> maxOf(requestedOllamaKeep, keepByRatio)
                else -> minOf(requestedOllamaKeep, keepByRatio)
            }.coerceIn(64, (tunedOllamaNumCtx - 64).coerceAtLeast(64))
            val onDeviceModelUrl = endpointSettings.onDeviceModelUrl?.ifBlank { null } ?: defaultOnDeviceModelUrl
            val requestedOnDeviceModelFile = endpointSettings.onDeviceModelFile?.ifBlank { null } ?: defaultOnDeviceModelFile
            val onDeviceModelFile = LlmRuntimeSupport.selectOnDeviceModelFile(
                context = context,
                requestedFile = requestedOnDeviceModelFile,
                deviceProfile = deviceProfile,
            )
            val sourceCity = request.source.trim().take(120)
            val destinationCity = request.destination.trim().take(120)
            if (sourceCity.isBlank() || destinationCity.isBlank()) {
                throw IllegalArgumentException("Source and destination are required.")
            }
            val planCacheKey = buildPlanCacheKey(
                request = request,
                sourceCity = sourceCity,
                destinationCity = destinationCity,
                nominatimUrl = nominatimUrl,
                osrmUrl = osrmUrl,
                overpassEndpoints = overpassEndpoints,
                ollamaUrl = ollamaUrl,
                llamaModel = llamaModel,
                loraModel = loraModel,
                llamaCppBinPath = llamaCppBinPath,
                llamaCppGpuLayers = llamaCppGpuLayers,
                llamaCppThreads = llamaCppThreads,
                ollamaNumCtx = tunedOllamaNumCtx,
                ollamaNumKeep = tunedOllamaNumKeep,
                onDeviceModelFile = onDeviceModelFile,
            )
            cacheGet(planCache, planCacheKey)?.let { cached ->
                planCacheHits.incrementAndGet()
                emitStage(PlannerStage.FinalizingItinerary, progress = 1f)
                val totalMs = elapsedMs(requestStartNs)
                return@withContext cached.copy(
                    telemetry = PlannerTelemetry(
                        totalMs = totalMs,
                        geocodeMs = 0L,
                        routeMs = 0L,
                        poiMs = 0L,
                        ragMs = 0L,
                        llmMs = 0L,
                        weatherMs = 0L,
                        modeUsed = adaptiveProfile.mode,
                        nextMode = adaptiveProfile.mode,
                        cacheHit = true,
                    ),
                )
            }

            emitStage(PlannerStage.FindingPlaces, progress = 0.16f)
            val geocodeStartNs = System.nanoTime()
            val geoBundle = coroutineScope {
                val sourceDeferred = async { geocodeCity(sourceCity, nominatimUrl) }
                val destinationDeferred = async { geocodeCity(destinationCity, nominatimUrl) }
                val viaDeferred = request.viaStops.map { stop ->
                    async {
                        val city = stop.city.trim().take(120)
                        if (city.isBlank()) {
                            null
                        } else {
                            runCatching { geocodeCity(city, nominatimUrl) }.getOrNull()
                        }
                    }
                }
                GeoBundle(
                    source = sourceDeferred.await(),
                    destination = destinationDeferred.await(),
                    viaPoints = viaDeferred.awaitAll().filterNotNull(),
                )
            }
            geocodeMs = elapsedMs(geocodeStartNs)
            val source = geoBundle.source
            val destination = geoBundle.destination
            val viaPoints = geoBundle.viaPoints
            offlinePoiIndex.preloadFor(source.lat, source.lon, radiusM = 16_000)
            offlinePoiIndex.preloadFor(destination.lat, destination.lon, radiusM = 16_000)
            viaPoints.forEach { point ->
                offlinePoiIndex.preloadFor(point.lat, point.lon, radiusM = 12_000)
            }

            val routePoints = listOf(source) + viaPoints + destination
            emitStage(PlannerStage.OptimizingRoute, progress = 0.34f)
            val routeStartNs = System.nanoTime()
            val route = routeWithWaypoints(routePoints, osrmUrl)
            routeMs = elapsedMs(routeStartNs)

            val pace = request.pace.lowercase(Locale.US)
            val selectedDays = request.days.coerceIn(1, 14)
            val recommendedDays = recommendTripDays(
                durationHr = route.durationHr,
                viaCityCount = viaPoints.size,
                pace = pace,
                requestedViaDays = request.viaStops.sumOf { maxOf(0, it.days) },
            ).coerceIn(1, 14)

            val dayFitMessage = when {
                selectedDays < recommendedDays -> "Selected $selectedDays day(s) may be tight. Recommended: $recommendedDays days."
                selectedDays > recommendedDays + 1 -> "This route can likely be completed in around $recommendedDays days."
                else -> "Selected duration is aligned with the suggested $recommendedDays-day plan."
            }

            val baseRouteSamples = when {
                route.distanceKm < 220 -> 3
                route.distanceKm < 520 -> 4
                else -> 5
            } + adaptiveProfile.routeSampleDelta
            val routeSamples = baseRouteSamples.coerceIn(3, 7)
            val destinationSpotsLimit = AdaptivePlannerTuner.scaledLimit(base = 14, scale = adaptiveProfile.poiLimitScale, minLimit = 8)
            val hotelsLimit = AdaptivePlannerTuner.scaledLimit(base = 8, scale = adaptiveProfile.poiLimitScale, minLimit = 5)
            val restaurantLimit = AdaptivePlannerTuner.scaledLimit(base = 10, scale = adaptiveProfile.poiLimitScale, minLimit = 6)
            val essentialsLimit = AdaptivePlannerTuner.scaledLimit(base = 8, scale = adaptiveProfile.poiLimitScale, minLimit = 5)
            val preferredHotelStars = request.preferredHotelStars.coerceIn(2, 5)
            val retrievalSpec = QuerySpecExtractor.fromTripContext(
                source = source.name,
                destination = destination.name,
                viaCities = viaPoints.map { it.name },
                interests = request.interests,
                startDate = request.startDate,
                durationDays = request.days,
                pace = request.pace,
            )

            emitStage(PlannerStage.FindingPlaces, progress = 0.52f, forceVisible = usedOnlineFallbackInRequest)
            val poiStartNs = System.nanoTime()
            val poiBundle = coroutineScope {
                val spotsDeferred = async {
                    queryCityPois(
                        lat = destination.lat,
                        lon = destination.lon,
                        selector = "\"tourism\"~\"attraction|museum|viewpoint|theme_park|zoo\"",
                        radiusM = 10000,
                        limit = destinationSpotsLimit,
                        overpassEndpoints = overpassEndpoints,
                        querySpec = retrievalSpec,
                        cityHint = destination.name,
                    )
                }
                val hotelsDeferred = async {
                    val cityQueries = routePoints.distinctBy { normalizeCityKey(it.name) }.map { city ->
                        async {
                            val base = queryCityPois(
                                lat = city.lat,
                                lon = city.lon,
                                selector = "\"tourism\"~\"hotel|guest_house|hostel|motel|resort\"",
                                radiusM = 11000,
                                limit = maxOf(4, hotelsLimit),
                                overpassEndpoints = overpassEndpoints,
                                querySpec = retrievalSpec,
                                cityHint = city.name,
                            )
                            base.map { poi ->
                                val area = if (poi.area == "-") city.name else poi.area
                                poi.copy(
                                    area = area,
                                    tags = poi.tags + ("city" to city.name),
                                )
                            }
                        }
                    }
                    val merged = cityQueries.awaitAll().flatten()
                    prepareHotelOptions(
                        hotels = merged,
                        preferredStars = preferredHotelStars,
                        cityPriority = routePoints.map { it.name },
                        limit = maxOf(10, hotelsLimit * 2),
                    )
                }
                val foodDeferred = async {
                    queryPoisAlongRoute(
                        polyline = route.polyline,
                        selector = "\"amenity\"~\"restaurant|cafe|fast_food|food_court\"",
                        radiusM = 2800,
                        routeSamples = routeSamples,
                        limit = restaurantLimit,
                        overpassEndpoints = overpassEndpoints,
                        querySpec = retrievalSpec,
                    )
                }
                val hospitalDeferred = async {
                    queryPoisAlongRoute(
                        polyline = route.polyline,
                        selector = "\"amenity\"~\"hospital|clinic|doctors\"",
                        radiusM = 5200,
                        routeSamples = routeSamples,
                        limit = essentialsLimit,
                        overpassEndpoints = overpassEndpoints,
                        querySpec = retrievalSpec,
                    )
                }
                val hospitalHealthcareDeferred = async {
                    queryPoisAlongRoute(
                        polyline = route.polyline,
                        selector = "\"healthcare\"~\"hospital|clinic\"",
                        radiusM = 5200,
                        routeSamples = routeSamples,
                        limit = essentialsLimit,
                        overpassEndpoints = overpassEndpoints,
                        querySpec = retrievalSpec,
                    )
                }
                val repairDeferred = async {
                    queryPoisAlongRoute(
                        polyline = route.polyline,
                        selector = "\"shop\"=\"car_repair\"",
                        radiusM = 4200,
                        routeSamples = routeSamples,
                        limit = essentialsLimit,
                        overpassEndpoints = overpassEndpoints,
                        querySpec = retrievalSpec,
                    )
                }
                val fuelDeferred = async {
                    queryPoisAlongRoute(
                        polyline = route.polyline,
                        selector = "\"amenity\"=\"fuel\"",
                        radiusM = 4200,
                        routeSamples = routeSamples,
                        limit = essentialsLimit,
                        overpassEndpoints = overpassEndpoints,
                        querySpec = retrievalSpec,
                    )
                }
                PoiBundle(
                    destinationSpots = spotsDeferred.await(),
                    hotels = hotelsDeferred.await(),
                    foodStopsRaw = foodDeferred.await(),
                    hospitalsRaw = (hospitalDeferred.await() + hospitalHealthcareDeferred.await()).distinctBy { it.id },
                    repairsRaw = repairDeferred.await(),
                    fuelRaw = fuelDeferred.await(),
                )
            }
            poiMs = elapsedMs(poiStartNs)
            val destinationSpots = poiBundle.destinationSpots
            val hotels = poiBundle.hotels
            val foodStopsRaw = poiBundle.foodStopsRaw
            val hospitalsRaw = poiBundle.hospitalsRaw
            val repairsRaw = poiBundle.repairsRaw
            val fuelRaw = poiBundle.fuelRaw

            val foodStops = annotateEnroutePoiEta(
                points = foodStopsRaw,
                routePolyline = route.polyline,
                source = source,
                destination = destination,
                totalDurationHr = route.durationHr,
            )
            val hospitalsEnriched = annotateEnroutePoiEta(
                points = hospitalsRaw,
                routePolyline = route.polyline,
                source = source,
                destination = destination,
                totalDurationHr = route.durationHr,
            )
            val repairsEnriched = annotateEnroutePoiEta(
                points = repairsRaw,
                routePolyline = route.polyline,
                source = source,
                destination = destination,
                totalDurationHr = route.durationHr,
            )
            val fuelEnriched = annotateEnroutePoiEta(
                points = fuelRaw,
                routePolyline = route.polyline,
                source = source,
                destination = destination,
                totalDurationHr = route.durationHr,
            )

            val restaurants = enrichFoodStops(filterEnroutePoints(foodStops, source, destination, route.distanceKm))
            val hospitals = filterEnroutePoints(hospitalsEnriched, source, destination, route.distanceKm)
            val repairs = filterEnroutePoints(repairsEnriched, source, destination, route.distanceKm)
            val fuel = filterEnroutePoints(fuelEnriched, source, destination, route.distanceKm)
            val driveGuidance = buildDriveGuidance(route.durationHr, request.avoidNightDriving)

            emitStage(PlannerStage.BuildingDayPlan, progress = 0.72f, forceVisible = usedOnlineFallbackInRequest)
            val deterministic = buildDeterministicDayPlan(
                source = source.name,
                destination = destination.name,
                viaStops = request.viaStops,
                days = recommendedDays,
                pace = pace,
                destinationSpots = destinationSpots,
            )
            val cityCoords = routePoints.associateBy({ normalizeCityKey(it.name) }, { it.lat to it.lon })
            val weatherPrefetchDeferred = coroutineScope {
                async {
                    fetchLiveWeatherLookup(
                        rows = deterministic,
                        startDate = request.startDate,
                        cityCoords = cityCoords,
                    )
                }
            }
            val allowedActivities = buildAllowedActivities(
                deterministicPlan = deterministic,
                destinationSpots = destinationSpots,
                enrouteRestaurants = restaurants,
                enrouteHospitals = hospitals,
            )
            val preliminaryTravelSegments = buildTravelSegments(routePoints, route.distanceKm, route.durationHr, pace)
            val ragStartNs = System.nanoTime()
            val ragGrounding = retrieveGroundedRagInsights(
                request = request,
                source = source.name,
                destination = destination.name,
                viaCities = viaPoints.map { it.name },
                interests = request.interests,
                startDate = request.startDate,
                dayPlanHints = deterministic,
                allowedActivities = allowedActivities,
                touristSpots = destinationSpots,
                restaurants = restaurants,
                hospitals = hospitals,
                hotels = hotels,
                routePoints = routePoints,
                travelSegments = preliminaryTravelSegments,
                routeDistanceKm = route.distanceKm,
                routeDurationHr = route.durationHr,
                recommendedDays = recommendedDays,
                routeTopK = adaptiveProfile.ragTopK,
                stopTopK = 2,
                maxStopFacts = 2,
            )
            val ragInsights = ragGrounding.routeFacts
            ragMs = elapsedMs(ragStartNs)

            val installedOnDeviceModelPath = OnDeviceModelStore.installedModelPath(context, onDeviceModelFile)
            val lowPowerMode = adaptiveProfile.mode == "fast"
            val generationPreset = LlmRuntimeSupport.generationPreset(
                mode = GenerationMode.ItineraryJson,
                lowPowerMode = lowPowerMode,
                thermalState = thermalState,
            )
            val promptPackageKey = buildString {
                append(sourceCity.lowercase(Locale.US))
                append('|')
                append(destinationCity.lowercase(Locale.US))
                append('|')
                append(request.days)
                append('|')
                append(request.startDate)
                append('|')
                append(request.interests.joinToString(",") { it.lowercase(Locale.US) })
                append('|')
                append(ragGrounding.confidence)
                append('|')
                append(deviceProfile.label)
                append('|')
                append(generationPreset.mode.name)
                append('|')
                append(generationPreset.maxOutputTokens)
            }
            val promptPackage = cacheGet(llmPromptCache, promptPackageKey) ?: LlmRuntimeSupport.buildPromptPackage(
                request = request,
                ragGrounding = ragGrounding,
                deviceProfile = deviceProfile,
                preset = generationPreset,
            ).also { cachePut(llmPromptCache, promptPackageKey, it) }
            val llmStartNs = System.nanoTime()
            emitStage(
                PlannerStage.FinalizingItinerary,
                progress = 0.9f,
                forceVisible = usedOnlineFallbackInRequest || ragGrounding.requiresLiveLookup,
            )
            val shouldSkipLlm = adaptiveProfile.mode == "fast" &&
                (destinationSpots.isNotEmpty() || restaurants.isNotEmpty() || hospitals.isNotEmpty())
            val ollamaReachable = if (shouldSkipLlm) {
                false
            } else {
                isOllamaReachable(ollamaUrl)
            }
            val llmDayPlan = if (shouldSkipLlm) {
                LlmResult(dayPlan = null, modelName = null)
            } else {
                withTimeoutOrNull(adaptiveProfile.llmPrimaryTimeoutMs) {
                    tryGenerateOnDeviceDayPlan(
                        request = request,
                        ragGrounding = ragGrounding,
                        modelPath = installedOnDeviceModelPath,
                        modelFileName = onDeviceModelFile,
                        llamaCppBinPath = llamaCppBinPath,
                        runtimeTuning = runtimeTuning,
                        promptPackage = promptPackage,
                        generationPreset = generationPreset,
                        lowPowerMode = lowPowerMode,
                    )
                }?.takeIf { it.dayPlan != null } ?: if (ollamaReachable) {
                    withTimeoutOrNull(adaptiveProfile.llmFallbackTimeoutMs) {
                        tryGenerateLlamaDayPlan(
                            request = request,
                            ragGrounding = ragGrounding,
                            ollamaUrl = ollamaUrl,
                            preferredModel = llamaModel,
                            ollamaNumCtx = tunedOllamaNumCtx,
                            ollamaNumKeep = tunedOllamaNumKeep,
                            promptPackage = promptPackage,
                            generationPreset = generationPreset,
                            lowPowerMode = lowPowerMode,
                            fallbackHint = if (installedOnDeviceModelPath == null && onDeviceModelUrl.isNotBlank()) {
                                "offline-model-not-installed"
                            } else {
                                null
                            },
                        )
                    }
                } else {
                    null
                } ?: LlmResult(dayPlan = null, modelName = null)
            }
            llmMs = elapsedMs(llmStartNs)

            val plannerModel = llmDayPlan.modelName ?: "deterministic"
            val llmBase = llmDayPlan.dayPlan ?: emptyList()
            val llmSanitized = sanitizeActivitiesAgainstAllowList(
                llmPlan = llmBase,
                deterministicPlan = deterministic,
                allowedActivities = allowedActivities,
            )
            val baseDayPlan = selectDiverseDayPlan(
                llmPlan = llmSanitized,
                deterministicPlan = deterministic,
                recommendedDays = recommendedDays,
            )
            val groundedBaseDayPlan = applyGroundedNotes(
                rows = baseDayPlan,
                fallbackRows = deterministic,
                ragGrounding = ragGrounding,
                selectedFactIdsByDay = llmDayPlan.dayFactIds,
            )
            val userBaseDayPlan = coerceDayPlan(groundedBaseDayPlan, selectedDays, destination.name, pace)
            val recommendedBaseDayPlan = coerceDayPlan(groundedBaseDayPlan, recommendedDays, destination.name, pace)
            val userMealReadyPlan = injectMealAndStayAgenda(
                rows = userBaseDayPlan,
                restaurants = restaurants,
                hotels = hotels,
                sourceCity = source.name,
                destinationCity = destination.name,
                journeyStartTime = driveGuidance.recommendedStartTime,
                firstLegDurationHr = route.durationHr,
            )
            val recommendedMealReadyPlan = injectMealAndStayAgenda(
                rows = recommendedBaseDayPlan,
                restaurants = restaurants,
                hotels = hotels,
                sourceCity = source.name,
                destinationCity = destination.name,
                journeyStartTime = driveGuidance.recommendedStartTime,
                firstLegDurationHr = route.durationHr,
            )
            val weatherStartNs = System.nanoTime()
            val warmWeatherLookup = runCatching { weatherPrefetchDeferred.await() }.getOrDefault(emptyMap())
            val liveWeatherLookup = warmWeatherLookup + fetchLiveWeatherLookup(
                rows = (userMealReadyPlan + recommendedMealReadyPlan),
                startDate = request.startDate,
                cityCoords = cityCoords,
            )
            val userDayPlan = annotateDayPlan(
                userMealReadyPlan,
                startDate = request.startDate,
                cityCoords = cityCoords,
                liveWeatherLookup = liveWeatherLookup,
            )
            weatherMs = elapsedMs(weatherStartNs)
            val recommendedDayPlan = annotateDayPlan(
                recommendedMealReadyPlan,
                startDate = request.startDate,
                cityCoords = cityCoords,
                liveWeatherLookup = liveWeatherLookup,
            )

            val travelSegments = buildTravelSegments(routePoints, route.distanceKm, route.durationHr, pace)

            val routeOverview = routePoints.joinToString(" -> ") { it.name }
            val summary = TripSummary(
                routeOverview = routeOverview,
                pace = pace,
                distanceKm = round1(route.distanceKm),
                roadTimeHr = round1(route.durationHr),
                bestTransportMode = suggestTransport(route.distanceKm, pace),
                selectedTripDays = selectedDays,
                recommendedTripDays = recommendedDays,
                dayFitMessage = dayFitMessage,
                recommendedStartTime = driveGuidance.recommendedStartTime,
                avoidNightDrivingAfter = driveGuidance.avoidNightAfter,
                viaCities = viaPoints.map { it.name },
                plannerModel = plannerModel,
            )

            val totalMs = elapsedMs(requestStartNs)
            val nextProfile = adaptiveTuner.record(
                AdaptivePlannerTuner.StageMetrics(
                    totalMs = totalMs,
                    geocodeMs = geocodeMs,
                    routeMs = routeMs,
                    poiMs = poiMs,
                    ragMs = ragMs,
                    llmMs = llmMs,
                    weatherMs = weatherMs,
                ),
            )
            Log.d(
                TAG,
                "generate total=${totalMs}ms geocode=${geocodeMs} route=${routeMs} poi=${poiMs} rag=${ragMs} llm=${llmMs} weather=${weatherMs} " +
                    "fallback=$usedOnlineFallbackInRequest cacheHits(g=${geocodeCacheHits.get()},r=${routeCacheHits.get()},o=${overpassCacheHits.get()},p=${planCacheHits.get()})",
            )
            emitStage(
                PlannerStage.FinalizingItinerary,
                progress = 1f,
                forceVisible = usedOnlineFallbackInRequest || totalMs >= 300L,
            )

            val generatedPlan = ItineraryPlan(
                summary = summary,
                source = source,
                destination = destination,
                viaPoints = viaPoints,
                routePolyline = route.polyline,
                userDayPlan = userDayPlan,
                recommendedDayPlan = recommendedDayPlan,
                travelSegments = travelSegments,
                restaurants = restaurants.take(24),
                hospitals = hospitals.take(5),
                repairShops = repairs.take(5),
                fuelStations = fuel.take(5),
                hotels = hotels.take(12),
                touristSpots = destinationSpots.take(8),
                ragInsights = ragInsights.take(5),
                telemetry = PlannerTelemetry(
                    totalMs = totalMs,
                    geocodeMs = geocodeMs,
                    routeMs = routeMs,
                    poiMs = poiMs,
                    ragMs = ragMs,
                    llmMs = llmMs,
                    weatherMs = weatherMs,
                    modeUsed = adaptiveProfile.mode,
                    nextMode = nextProfile.mode,
                    cacheHit = false,
                ),
            )
            cachePut(planCache, planCacheKey, generatedPlan)
            generatedPlan
        }

    private fun geocodeCity(city: String, nominatimUrl: String): GeoPoint {
        val cacheKey = "${nominatimUrl.lowercase(Locale.US)}|${city.lowercase(Locale.US)}"
        cacheGet(geocodeCache, cacheKey)?.let {
            geocodeCacheHits.incrementAndGet()
            return it
        }
        fastKnownGeoPoint(city)?.also {
            cachePut(geocodeCache, cacheKey, it)
            return it
        }
        return runCatching {
            val url = Uri.parse(nominatimUrl).buildUpon()
                .appendQueryParameter("q", city)
                .appendQueryParameter("format", "json")
                .appendQueryParameter("limit", "1")
                .build()
                .toString()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", userAgent)
                .build()
            http.newCall(req).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Failed to geocode $city")
                }
                val body = response.body?.string().orEmpty()
                val arr = JSONArray(body)
                if (arr.length() == 0) {
                    throw IOException("City not found: $city")
                }
                val item = arr.getJSONObject(0)
                val lat = item.optString("lat").toDoubleOrNull() ?: error("Invalid latitude for $city")
                val lon = item.optString("lon").toDoubleOrNull() ?: error("Invalid longitude for $city")
                val label = item.optString("display_name").ifBlank { city }.split(",").first().trim()
                GeoPoint(label, lat, lon)
            }
        }.getOrElse {
            fallbackGeoPoint(city)
        }.also { cachePut(geocodeCache, cacheKey, it) }
    }

    private fun fastKnownGeoPoint(city: String): GeoPoint? {
        val cityTrimmed = city.trim()
        if (cityTrimmed.isBlank()) {
            return null
        }
        val keys = listOf(
            cityTrimmed.lowercase(Locale.US),
            cityTrimmed.substringBefore(",").trim().lowercase(Locale.US),
        ).distinct()
        val coords = keys.firstNotNullOfOrNull { key -> knownCityCoords[key] } ?: return null
        return GeoPoint(
            name = cityTrimmed.substringBefore(",").ifBlank { cityTrimmed },
            lat = coords.first,
            lon = coords.second,
        )
    }

    private fun routeWithWaypoints(points: List<GeoPoint>, osrmUrl: String): RoutePayload {
        if (points.size < 2) {
            throw IllegalArgumentException("Route requires at least source and destination")
        }
        val routeCacheKey = buildString {
            append(osrmUrl.lowercase(Locale.US))
            append("|")
            points.forEachIndexed { index, point ->
                if (index > 0) append(";")
                append("${round4(point.lat)},${round4(point.lon)}")
            }
        }
        cacheGet(routeCache, routeCacheKey)?.let {
            routeCacheHits.incrementAndGet()
            return it
        }
        return runCatching {
            val coords = points.joinToString(";") { "${it.lon},${it.lat}" }
            val routeUrl = "$osrmUrl/$coords?overview=full&geometries=geojson&steps=false&alternatives=false"
            val req = Request.Builder().url(routeUrl).header("User-Agent", userAgent).build()
            http.newCall(req).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Routing failed: HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                val root = JSONObject(body)
                val routes = root.optJSONArray("routes") ?: throw IOException("No route found")
                if (routes.length() == 0) {
                    throw IOException("No route found")
                }
                val route = routes.getJSONObject(0)
                val distanceKm = route.optDouble("distance", 0.0) / 1000.0
                val durationHr = route.optDouble("duration", 0.0) / 3600.0
                val coordsArr = route.getJSONObject("geometry").getJSONArray("coordinates")
                val polyline = mutableListOf<Pair<Double, Double>>()
                for (i in 0 until coordsArr.length()) {
                    val pair = coordsArr.getJSONArray(i)
                    if (pair.length() < 2) {
                        continue
                    }
                    val lon = pair.optDouble(0, Double.NaN)
                    val lat = pair.optDouble(1, Double.NaN)
                    if (!lat.isNaN() && !lon.isNaN()) {
                        polyline.add(lat to lon)
                    }
                }
                RoutePayload(distanceKm = distanceKm, durationHr = durationHr, polyline = polyline)
            }
        }.getOrElse {
            val fallbackPolyline = points.map { point -> point.lat to point.lon }
            val straightLineKm = points.zipWithNext().sumOf { (a, b) ->
                haversineKm(a.lat, a.lon, b.lat, b.lon)
            }.coerceAtLeast(8.0)
            val estimatedRoadKm = straightLineKm * 1.2
            val estimatedDurationHr = maxOf(0.4, estimatedRoadKm / 52.0)
            RoutePayload(
                distanceKm = estimatedRoadKm,
                durationHr = estimatedDurationHr,
                polyline = fallbackPolyline,
            )
        }.also { cachePut(routeCache, routeCacheKey, it) }
    }

    private suspend fun queryCityPois(
        lat: Double,
        lon: Double,
        selector: String,
        radiusM: Int,
        limit: Int,
        overpassEndpoints: List<String>,
        querySpec: QuerySpec,
        cityHint: String,
    ): List<PoiPoint> {
        val categories = selectorToOfflineCategories(selector)
        val karnatakaCandidates = if (shouldUseKarnatakaPack(querySpec = querySpec, lat = lat, lon = lon, cityHint = cityHint)) {
            queryKarnatakaCityPois(
                lat = lat,
                lon = lon,
                selector = selector,
                radiusM = radiusM,
                limit = maxOf(limit, 8),
                querySpec = querySpec,
                cityHint = cityHint,
            )
        } else {
            emptyList()
        }
        val karnatakaRanked = rankCityPois(
            candidates = karnatakaCandidates,
            querySpec = querySpec,
            cityHint = cityHint,
            centerLat = lat,
            centerLon = lon,
            radiusM = radiusM,
            requestedCategories = categories,
        )
        val karnatakaConfidence = poiRetrievalConfidence(karnatakaRanked, expectedCount = limit)
        if (karnatakaRanked.size >= minOf(limit, 4) && karnatakaConfidence >= 0.56) {
            return selectDiversePois(karnatakaRanked, limit)
        }
        val offlineRaw = offlinePoiIndex.queryNear(
            lat = lat,
            lon = lon,
            categories = categories,
            radiusM = radiusM,
            limit = limit,
        ).map { markPoiSource(it, "curated-offline") }
        val cityFilteredOffline = filterPoiCandidatesForCity(
            candidates = if (karnatakaCandidates.isEmpty()) offlineRaw else mergePoiLists(karnatakaCandidates, offlineRaw, limit * 3),
            cityHint = cityHint,
            stateHints = querySpec.stateHints,
        )
        val offlineRanked = rankCityPois(
            candidates = if (cityFilteredOffline.isNotEmpty()) cityFilteredOffline else mergePoiLists(karnatakaCandidates, offlineRaw, limit * 3),
            querySpec = querySpec,
            cityHint = cityHint,
            centerLat = lat,
            centerLon = lon,
            radiusM = radiusM,
            requestedCategories = categories,
        )
        val offlineConfidence = poiRetrievalConfidence(offlineRanked, expectedCount = limit)
        val enoughOffline = offlineRanked.size >= minOf(limit, 4)
        if (enoughOffline && offlineConfidence >= 0.58) {
            return selectDiversePois(offlineRanked, limit)
        }
        usedOnlineFallbackInRequest = true
        val online = queryOverpass(lat, lon, selector, radiusM, limit, overpassEndpoints)
            .map { markPoiSource(it, "overpass-live") }
        return rerankCityPois(
            candidates = mergePoiLists(mergePoiLists(karnatakaCandidates, offlineRaw, limit * 3), online, limit * 3),
            querySpec = querySpec,
            cityHint = cityHint,
            centerLat = lat,
            centerLon = lon,
            radiusM = radiusM,
            requestedCategories = categories,
            limit = limit,
        )
    }

    private suspend fun queryPoisAlongRoute(
        polyline: List<Pair<Double, Double>>,
        selector: String,
        radiusM: Int,
        routeSamples: Int,
        limit: Int,
        overpassEndpoints: List<String>,
        querySpec: QuerySpec,
    ): List<PoiPoint> = coroutineScope {
        if (polyline.isEmpty()) {
            return@coroutineScope emptyList()
        }
        val effectiveRadiusM = radiusM.coerceIn(5000, 15000)
        val categories = selectorToOfflineCategories(selector)
        val karnatakaCandidates = if (polyline.any { (lat, lon) -> shouldUseKarnatakaPack(querySpec = querySpec, lat = lat, lon = lon, cityHint = "") }) {
            queryKarnatakaPoisAlongRoute(
                polyline = polyline,
                selector = selector,
                routeRadiusM = effectiveRadiusM,
                routeSamples = routeSamples,
                limit = maxOf(limit, 8),
                querySpec = querySpec,
            )
        } else {
            emptyList()
        }
        val karnatakaRanked = rankRoutePois(
            candidates = karnatakaCandidates,
            querySpec = querySpec,
            polyline = polyline,
            routeRadiusM = effectiveRadiusM,
            requestedCategories = categories,
        )
        val karnatakaConfidence = poiRetrievalConfidence(karnatakaRanked, expectedCount = limit)
        if (karnatakaRanked.size >= minOf(limit, 5) && karnatakaConfidence >= 0.54) {
            return@coroutineScope selectDiversePois(karnatakaRanked, limit)
        }
        val offline = offlinePoiIndex.queryAlongRoute(
            polyline = polyline,
            categories = categories,
            radiusM = effectiveRadiusM,
            samples = routeSamples,
            limit = limit,
        ).map { markPoiSource(it, "curated-offline") }
        val offlineRanked = rankRoutePois(
            candidates = mergePoiLists(karnatakaCandidates, offline, limit * 3),
            querySpec = querySpec,
            polyline = polyline,
            routeRadiusM = effectiveRadiusM,
            requestedCategories = categories,
        )
        val enoughOffline = offlineRanked.size >= minOf(limit, 5)
        val offlineConfidence = poiRetrievalConfidence(offlineRanked, expectedCount = limit)
        if (enoughOffline && offlineConfidence >= 0.56) {
            return@coroutineScope selectDiversePois(offlineRanked, limit)
        }
        usedOnlineFallbackInRequest = true
        val samples = samplePolyline(polyline, routeSamples)
        val perSampleLimit = maxOf(3, (limit / samples.size.coerceAtLeast(1)) + 2)
        val batches = samples.map { (lat, lon) ->
            async { queryOverpass(lat, lon, selector, effectiveRadiusM, perSampleLimit, overpassEndpoints) }
        }.awaitAll()

        val all = mutableListOf<PoiPoint>()
        val seen = linkedSetOf<String>()
        for (batch in batches) {
            for (poi in batch.map { markPoiSource(it, "overpass-live") }) {
                if (seen.add(poi.id)) {
                    all.add(poi)
                }
                if (all.size >= limit) {
                    return@coroutineScope rerankRoutePois(
                        candidates = mergePoiLists(mergePoiLists(karnatakaCandidates, offline, limit * 3), all, limit * 3),
                        querySpec = querySpec,
                        polyline = polyline,
                        routeRadiusM = effectiveRadiusM,
                        requestedCategories = categories,
                        limit = limit,
                    )
                }
            }
        }
        rerankRoutePois(
            candidates = mergePoiLists(mergePoiLists(karnatakaCandidates, offline, limit * 3), all, limit * 3),
            querySpec = querySpec,
            polyline = polyline,
            routeRadiusM = effectiveRadiusM,
            requestedCategories = categories,
            limit = limit,
        )
    }

    private suspend fun queryKarnatakaCityPois(
        lat: Double,
        lon: Double,
        selector: String,
        radiusM: Int,
        limit: Int,
        querySpec: QuerySpec,
        cityHint: String,
    ): List<PoiPoint> {
        if (!ensureKarnatakaPackReady()) return emptyList()
        val search = karnatakaPackRepository.search(
            SearchFilters(
                query = buildKarnatakaSearchQuery(selector, querySpec, cityHint),
                lat = lat,
                lon = lon,
                radiusKm = (radiusM / 1000.0).coerceIn(3.0, 18.0),
                type = selectorToKarnatakaType(selector),
                district = karnatakaAliasRegistry.districtFor(cityHint),
                limit = maxOf(limit * 2, 12),
            ),
        )
        return search.results.map { it.poi.toPlannerPoiPoint() }
    }

    private suspend fun queryKarnatakaPoisAlongRoute(
        polyline: List<Pair<Double, Double>>,
        selector: String,
        routeRadiusM: Int,
        routeSamples: Int,
        limit: Int,
        querySpec: QuerySpec,
    ): List<PoiPoint> = coroutineScope {
        if (!ensureKarnatakaPackReady()) return@coroutineScope emptyList()
        val type = selectorToKarnatakaType(selector)
        val query = buildKarnatakaSearchQuery(selector, querySpec)
        val samples = samplePolyline(polyline, routeSamples)
        val perSampleLimit = maxOf(4, (limit / samples.size.coerceAtLeast(1)) + 3)
        val byId = linkedMapOf<String, PoiPoint>()
        samples.map { (lat, lon) ->
            async(Dispatchers.IO) {
                karnatakaPackRepository.search(
                    SearchFilters(
                        query = query,
                        lat = lat,
                        lon = lon,
                        radiusKm = (routeRadiusM / 1000.0).coerceIn(5.0, 15.0),
                        type = type,
                        limit = perSampleLimit,
                    ),
                ).results
            }
        }.awaitAll().flatten().forEach { result ->
            val poi = result.poi.toPlannerPoiPoint()
            val routeDistanceKm = nearestPolylineDistanceKm(polyline, poi.lat, poi.lon)
            if (routeDistanceKm <= (routeRadiusM / 1000.0) * 1.15) {
                byId.putIfAbsent(
                    poi.id,
                    poi.copy(
                        tags = poi.tags + mapOf(
                            "distance_from_route_km" to "%.2f".format(Locale.US, routeDistanceKm),
                        ),
                    ),
                )
            }
        }
        byId.values.take(limit * 2)
    }

    private suspend fun ensureKarnatakaPackReady(): Boolean {
        if (karnatakaPackReady) return true
        return karnatakaPackInitMutex.withLock {
            if (karnatakaPackReady) {
                return@withLock true
            }
            val existing = runCatching { karnatakaPackRepository.metadata() }.getOrNull()
            if (existing != null && existing.poiCount > 0) {
                karnatakaPackReady = true
                return@withLock true
            }
            val installed = runCatching { karnatakaPackRepository.installBundledBaseline() }.getOrNull()
            karnatakaPackReady = installed != null
            karnatakaPackReady
        }
    }

    private fun shouldUseKarnatakaPack(
        querySpec: QuerySpec,
        lat: Double,
        lon: Double,
        cityHint: String,
    ): Boolean {
        if (querySpec.stateHints.any { normalizeCityKey(it) == "karnataka" }) {
            return true
        }
        if (cityHint.isNotBlank() && karnatakaAliasRegistry.districtFor(cityHint) != null) {
            return true
        }
        return runCatching { karnatakaBoundary.contains(lat, lon) }.getOrDefault(false)
    }

    private fun buildKarnatakaSearchQuery(
        selector: String,
        querySpec: QuerySpec,
        cityHint: String = "",
    ): String {
        val categories = selectorToOfflineCategories(selector).map {
            when (it) {
                "tourist" -> "attraction"
                "fuel" -> "fuel station"
                "repair" -> "repair shop"
                else -> it
            }
        }
        return buildList {
            if (cityHint.isNotBlank()) add(cityHint.substringBefore(","))
            addAll(categories)
            addAll(querySpec.categoryHints.take(3))
            addAll(querySpec.interests.take(3))
        }.map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" ")
    }

    private fun selectorToKarnatakaType(selector: String): String? = when {
        selectorToOfflineCategories(selector).contains("restaurant") -> "RESTAURANT"
        selectorToOfflineCategories(selector).contains("hotel") -> "HOTEL"
        selectorToOfflineCategories(selector).contains("tourist") -> "ATTRACTION"
        selectorToOfflineCategories(selector).isNotEmpty() -> "AMENITY"
        else -> null
    }

    private fun PoiEntity.toPlannerPoiPoint(): PoiPoint {
        val tags = parseCompactTags(tagsCompact).toMutableMap()
        tags["city"] = city
        district?.takeIf { it.isNotBlank() }?.let { tags["district"] = it }
        locality?.takeIf { it.isNotBlank() }?.let { tags["locality"] = it }
        openingHours?.takeIf { it.isNotBlank() }?.let { tags["opening_hours"] = it }
        phone?.takeIf { it.isNotBlank() }?.let { tags["phone"] = it }
        website?.takeIf { it.isNotBlank() }?.let { tags["website"] = it }
        cuisine?.takeIf { it.isNotBlank() }?.let { tags["cuisine"] = it }
        priceBand?.takeIf { it.isNotBlank() }?.let { tags["price_band"] = it }
        rating?.let { tags["rating"] = "%.1f".format(Locale.US, it) }
        tags["data_source"] = "curated-offline"
        tags["last_updated"] = Instant.ofEpochMilli(lastUpdated)
            .atZone(java.time.ZoneId.systemDefault())
            .toLocalDate()
            .toString()
        return PoiPoint(
            id = stableId,
            name = name,
            lat = lat,
            lon = lon,
            category = plannerCategoryLabel(),
            area = locality?.ifBlank { city } ?: city,
            tags = tags,
        )
    }

    private fun PoiEntity.plannerCategoryLabel(): String = when (type) {
        "RESTAURANT" -> "restaurant"
        "HOTEL" -> "hotel"
        "ATTRACTION" -> "tourist"
        else -> when {
            subtype.equals("hospital", ignoreCase = true) -> "hospital"
            subtype.orEmpty().contains("repair", ignoreCase = true) -> "repair"
            subtype.orEmpty().contains("fuel", ignoreCase = true) -> "fuel"
            else -> "amenity"
        }
    }

    private fun parseCompactTags(tagsCompact: String?): Map<String, String> {
        if (tagsCompact.isNullOrBlank()) return emptyMap()
        return tagsCompact.split("|")
            .mapNotNull { entry ->
                val idx = entry.indexOf('=')
                if (idx <= 0 || idx >= entry.lastIndex) return@mapNotNull null
                entry.substring(0, idx) to entry.substring(idx + 1)
            }
            .toMap()
    }

    private suspend fun queryOverpass(
        lat: Double,
        lon: Double,
        selector: String,
        radiusM: Int,
        limit: Int,
        endpoints: List<String>,
    ): List<PoiPoint> {
        val cacheKey = buildString {
            append(round4(lat))
            append("|")
            append(round4(lon))
            append("|")
            append(radiusM)
            append("|")
            append(limit)
            append("|")
            append(selector)
            append("|")
            append(endpoints.joinToString(","))
        }
        cacheGet(overpassCache, cacheKey)?.let {
            overpassCacheHits.incrementAndGet()
            return it.take(limit)
        }
        val query = """
            [out:json][timeout:8];
            (
              node[$selector](around:$radiusM,$lat,$lon);
              way[$selector](around:$radiusM,$lat,$lon);
              relation[$selector](around:$radiusM,$lat,$lon);
            );
            out center tags;
        """.trimIndent()
        if (endpoints.isEmpty()) {
            cachePut(overpassCache, cacheKey, emptyList())
            return emptyList()
        }
        val merged = mutableListOf<PoiPoint>()
        val seen = linkedSetOf<String>()
        for (endpoint in endpoints.distinct()) {
            val batch = withTimeoutOrNull(2_200) {
                runCatching {
                    queryOverpassEndpoint(endpoint = endpoint, query = query, limit = limit)
                }.getOrDefault(emptyList())
            } ?: emptyList()
            for (poi in batch) {
                if (seen.add(poi.id)) {
                    merged += poi
                }
                if (merged.size >= limit) {
                    cachePut(overpassCache, cacheKey, merged)
                    return merged
                }
            }
            if (merged.size >= minOf(4, limit)) {
                cachePut(overpassCache, cacheKey, merged)
                return merged
            }
        }
        if (merged.isEmpty()) {
            val fallbackEndpoint = endpoints.first()
            val fallbackBatch = withTimeoutOrNull(3_000) {
                runCatching {
                    queryOverpassEndpoint(endpoint = fallbackEndpoint, query = query, limit = limit)
                }.getOrDefault(emptyList())
            } ?: emptyList()
            fallbackBatch.forEach { poi ->
                if (seen.add(poi.id)) {
                    merged += poi
                }
            }
        }
        cachePut(overpassCache, cacheKey, merged)
        return merged
    }

    private fun selectorToOfflineCategories(selector: String): Set<String> {
        val s = selector.lowercase(Locale.US)
        val out = linkedSetOf<String>()
        if ("restaurant" in s || "cafe" in s || "food_court" in s || "fast_food" in s || "bakery" in s) {
            out += "restaurant"
        }
        if ("hospital" in s || "clinic" in s || "doctors" in s || "healthcare" in s) {
            out += "hospital"
        }
        if ("car_repair" in s || "motorcycle_repair" in s || "tyres" in s || "repair" in s) {
            out += "repair"
        }
        if ("fuel" in s) {
            out += "fuel"
        }
        if ("hotel" in s || "guest_house" in s || "hostel" in s || "motel" in s) {
            out += "hotel"
        }
        if ("attraction" in s || "museum" in s || "viewpoint" in s || "zoo" in s || "theme_park" in s) {
            out += "tourist"
        }
        return out
    }

    private fun mergePoiLists(primary: List<PoiPoint>, secondary: List<PoiPoint>, limit: Int): List<PoiPoint> {
        if (limit <= 0) return emptyList()
        val out = mutableListOf<PoiPoint>()
        val seen = linkedSetOf<String>()
        (primary + secondary).forEach { poi ->
            if (seen.add(poi.id)) {
                out += poi
            }
            if (out.size >= limit) {
                return out.take(limit)
            }
        }
        return out.take(limit)
    }

    private suspend fun rerankCityPois(
        candidates: List<PoiPoint>,
        querySpec: QuerySpec,
        cityHint: String,
        centerLat: Double,
        centerLon: Double,
        radiusM: Int,
        requestedCategories: Set<String>,
        limit: Int,
    ): List<PoiPoint> {
        return selectDiversePois(
            rows = rankCityPois(
                candidates = candidates,
                querySpec = querySpec,
                cityHint = cityHint,
                centerLat = centerLat,
                centerLon = centerLon,
                radiusM = radiusM,
                requestedCategories = requestedCategories,
            ),
            limit = limit,
        )
    }

    private suspend fun rankCityPois(
        candidates: List<PoiPoint>,
        querySpec: QuerySpec,
        cityHint: String,
        centerLat: Double,
        centerLon: Double,
        radiusM: Int,
        requestedCategories: Set<String>,
    ): List<PoiRank> {
        if (candidates.isEmpty()) return emptyList()
        val expandedTerms = querySpec.expandedTerms + QuerySpecExtractor.expandTerms(listOf(cityHint))
        val areaDensity = candidates.groupingBy { it.area.trim().lowercase(Locale.US) }.eachCount()
        return parallelPoiRanks(candidates) { poi ->
            val lexical = poiLexicalMatch(poi, expandedTerms)
            val category = poiCategoryMatch(poi, requestedCategories, querySpec)
            val distanceKm = haversineKm(centerLat, centerLon, poi.lat, poi.lon)
            val geo = (1.0 - (distanceKm / (radiusM / 1000.0).coerceAtLeast(1.0))).coerceIn(0.0, 1.0)
            val feasibility = if (distanceKm <= (radiusM / 1000.0) * 0.7) 0.9 else 0.5
            val sourcePriority = poiSourcePriority(poi)
            val freshness = poiFreshnessPriority(poi)
            val clusterCoherence = (areaDensity[poi.area.trim().lowercase(Locale.US)] ?: 1).coerceAtMost(4) / 4.0
            PoiRank(
                poi = poi,
                score = (0.29 * lexical) + (0.16 * category) + (0.23 * geo) + (0.18 * feasibility) + (0.08 * clusterCoherence) + (0.04 * sourcePriority) + (0.02 * freshness),
                lexical = lexical,
                category = category,
                geo = geo,
                feasibility = feasibility,
                sourcePriority = sourcePriority,
            )
        }.sortedByDescending { it.score }
    }

    private suspend fun rerankRoutePois(
        candidates: List<PoiPoint>,
        querySpec: QuerySpec,
        polyline: List<Pair<Double, Double>>,
        routeRadiusM: Int,
        requestedCategories: Set<String>,
        limit: Int,
    ): List<PoiPoint> {
        return selectDiversePois(
            rows = rankRoutePois(
                candidates = candidates,
                querySpec = querySpec,
                polyline = polyline,
                routeRadiusM = routeRadiusM,
                requestedCategories = requestedCategories,
            ),
            limit = limit,
        )
    }

    private suspend fun rankRoutePois(
        candidates: List<PoiPoint>,
        querySpec: QuerySpec,
        polyline: List<Pair<Double, Double>>,
        routeRadiusM: Int,
        requestedCategories: Set<String>,
    ): List<PoiRank> {
        if (candidates.isEmpty()) return emptyList()
        val expandedTerms = querySpec.expandedTerms
        val areaDensity = candidates.groupingBy { it.area.trim().lowercase(Locale.US) }.eachCount()
        return parallelPoiRanks(candidates) { poi ->
            val lexical = poiLexicalMatch(poi, expandedTerms)
            val category = poiCategoryMatch(poi, requestedCategories, querySpec)
            val routeDistanceKm = poi.tags["distance_from_route_km"]?.toDoubleOrNull()
                ?: nearestPolylineDistanceKm(polyline, poi.lat, poi.lon)
            val geo = (1.0 - (routeDistanceKm / (routeRadiusM / 1000.0).coerceAtLeast(1.0))).coerceIn(0.0, 1.0)
            val etaMin = poi.tags["eta_min"]?.toIntOrNull() ?: -1
            val feasibility = when {
                etaMin in 20..180 -> 1.0
                etaMin in 0..360 -> 0.7
                routeDistanceKm <= 3.0 -> 0.85
                else -> 0.45
            }
            val sourcePriority = poiSourcePriority(poi)
            val freshness = poiFreshnessPriority(poi)
            val clusterCoherence = (areaDensity[poi.area.trim().lowercase(Locale.US)] ?: 1).coerceAtMost(4) / 4.0
            PoiRank(
                poi = poi,
                score = (0.29 * lexical) + (0.16 * category) + (0.22 * geo) + (0.19 * feasibility) + (0.08 * clusterCoherence) + (0.04 * sourcePriority) + (0.02 * freshness),
                lexical = lexical,
                category = category,
                geo = geo,
                feasibility = feasibility,
                sourcePriority = sourcePriority,
            )
        }.sortedByDescending { it.score }
    }

    private fun poiLexicalMatch(poi: PoiPoint, terms: Set<String>): Double {
        if (terms.isEmpty()) return 0.0
        val haystack = buildSet {
            addAll(QuerySpecExtractor.expandTerms(listOf(poi.name, poi.area, poi.category)))
            poi.tags.flatMapTo(this) { (key, value) -> QuerySpecExtractor.expandTerms(listOf(key, value)) }
        }
        val overlap = terms.count { token -> haystack.contains(token) }
        return (overlap.toDouble() / terms.size.coerceAtLeast(1).toDouble()).coerceIn(0.0, 1.0)
    }

    private fun poiCategoryMatch(poi: PoiPoint, requestedCategories: Set<String>, querySpec: QuerySpec): Double {
        val allCategories = requestedCategories + querySpec.categoryHints
        if (allCategories.isEmpty()) return 0.5
        val categoryText = (poi.category + " " + poi.tags.keys.joinToString(" ") + " " + poi.tags.values.joinToString(" ")).lowercase(Locale.US)
        return when {
            allCategories.any { categoryText.contains(it) } -> 1.0
            else -> 0.35
        }
    }

    private fun poiSourcePriority(poi: PoiPoint): Double = when (poi.tags["data_source"].orEmpty()) {
        "curated-offline" -> 1.0
        "user-saved" -> 0.86
        "overpass-live" -> 0.64
        else -> 0.72
    }

    private fun poiFreshnessPriority(poi: PoiPoint): Double {
        val parsed = runCatching { LocalDate.parse(poi.tags["last_updated"].orEmpty()) }.getOrNull() ?: return 0.52
        val ageDays = kotlin.math.max(0L, java.time.temporal.ChronoUnit.DAYS.between(parsed, LocalDate.now())).toDouble()
        return when {
            ageDays <= 30.0 -> 1.0
            ageDays <= 180.0 -> 0.88
            ageDays <= 365.0 -> 0.72
            else -> 0.58
        }
    }

    private fun markPoiSource(poi: PoiPoint, source: String): PoiPoint =
        poi.copy(
            tags = poi.tags + mapOf(
                "data_source" to source,
                "last_updated" to poi.tags["last_updated"].orEmpty().ifBlank { LocalDate.now().toString() },
            ),
        )

    private fun filterPoiCandidatesForCity(
        candidates: List<PoiPoint>,
        cityHint: String,
        stateHints: List<String>,
    ): List<PoiPoint> {
        if (candidates.isEmpty()) return emptyList()
        val cityTokens = QuerySpecExtractor.expandTerms(listOf(cityHint))
        val stateTokens = stateHints.flatMapTo(linkedSetOf()) { QuerySpecExtractor.expandTerms(listOf(it)) }
        val filtered = candidates.filter { poi ->
            val haystack = buildSet {
                addAll(QuerySpecExtractor.expandTerms(listOf(poi.name, poi.area, poi.category)))
                poi.tags.values.flatMapTo(this) { QuerySpecExtractor.expandTerms(listOf(it)) }
            }
            haystack.any { it in cityTokens } || haystack.any { it in stateTokens }
        }
        return if (filtered.isNotEmpty()) filtered else candidates
    }

    private fun poiRetrievalConfidence(rows: List<PoiRank>, expectedCount: Int): Double {
        if (rows.isEmpty()) return 0.0
        val topScore = rows.first().score.coerceIn(0.0, 1.0)
        val avgTop = rows.take(4).map { it.score.coerceIn(0.0, 1.0) }.average()
        val coverage = (rows.size.toDouble() / expectedCount.coerceAtLeast(1).toDouble()).coerceIn(0.0, 1.0)
        val geo = rows.take(4).map { it.geo }.average().takeIf { it.isFinite() } ?: 0.0
        val source = rows.take(4).map { it.sourcePriority }.average().takeIf { it.isFinite() } ?: 0.0
        return ((0.28 * topScore) + (0.20 * avgTop) + (0.18 * coverage) + (0.18 * geo) + (0.16 * source)).coerceIn(0.0, 1.0)
    }

    private fun selectDiversePois(rows: List<PoiRank>, limit: Int): List<PoiPoint> {
        val selected = mutableListOf<PoiRank>()
        val remaining = rows.sortedByDescending { it.score }.toMutableList()
        val areaCounts = linkedMapOf<String, Int>()
        val categoryCounts = linkedMapOf<String, Int>()
        while (selected.size < limit && remaining.isNotEmpty()) {
            val next = remaining.maxByOrNull { row ->
                row.score -
                    (areaCounts.getOrDefault(row.poi.area.lowercase(Locale.US), 0) * 0.12) -
                    (categoryCounts.getOrDefault(row.poi.category.lowercase(Locale.US), 0) * 0.18)
            } ?: break
            selected += next
            areaCounts[next.poi.area.lowercase(Locale.US)] = areaCounts.getOrDefault(next.poi.area.lowercase(Locale.US), 0) + 1
            categoryCounts[next.poi.category.lowercase(Locale.US)] = categoryCounts.getOrDefault(next.poi.category.lowercase(Locale.US), 0) + 1
            remaining.remove(next)
        }
        return selected.map { it.poi }
    }

    private suspend fun parallelPoiRanks(
        candidates: List<PoiPoint>,
        scorer: (PoiPoint) -> PoiRank,
    ): List<PoiRank> = coroutineScope {
        if (candidates.size < 48) {
            return@coroutineScope candidates.map(scorer)
        }
        val workers = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
        val chunkSize = (candidates.size / workers).coerceAtLeast(16)
        candidates.chunked(chunkSize).map { chunk ->
            async(Dispatchers.Default) {
                chunk.map(scorer)
            }
        }.awaitAll().flatten()
    }

    private fun nearestPolylineDistanceKm(polyline: List<Pair<Double, Double>>, lat: Double, lon: Double): Double {
        return polyline.minOfOrNull { (pLat, pLon) -> haversineKm(lat, lon, pLat, pLon) } ?: 999.0
    }

    private data class PoiRank(
        val poi: PoiPoint,
        val score: Double,
        val lexical: Double,
        val category: Double,
        val geo: Double,
        val feasibility: Double,
        val sourcePriority: Double,
    )

    private fun queryOverpassEndpoint(endpoint: String, query: String, limit: Int): List<PoiPoint> {
        val body = query.toRequestBody("text/plain".toMediaType())
        val req = Request.Builder()
            .url(endpoint)
            .header("User-Agent", userAgent)
            .post(body)
            .build()
        http.newCall(req).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Overpass HTTP ${response.code}")
            }
            val payload = JSONObject(response.body?.string().orEmpty())
            val elements = payload.optJSONArray("elements") ?: JSONArray()
            val out = mutableListOf<PoiPoint>()
            for (i in 0 until elements.length()) {
                val row = elements.getJSONObject(i)
                val type = row.optString("type")
                val idVal = row.optLong("id")
                val tagsObj = row.optJSONObject("tags") ?: JSONObject()

                val latVal = when {
                    row.has("lat") -> row.optDouble("lat")
                    row.has("center") -> row.optJSONObject("center")?.optDouble("lat") ?: Double.NaN
                    else -> Double.NaN
                }
                val lonVal = when {
                    row.has("lon") -> row.optDouble("lon")
                    row.has("center") -> row.optJSONObject("center")?.optDouble("lon") ?: Double.NaN
                    else -> Double.NaN
                }
                if (latVal.isNaN() || lonVal.isNaN()) {
                    continue
                }
                val name = cleanName(tagsObj.optString("name"))
                val tags = mutableMapOf<String, String>()
                tagsObj.keys().forEach { key -> tags[key] = tagsObj.optString(key) }
                normalizePhoneInTags(tags)?.let { phone ->
                    tags["phone"] = phone
                }
                out += PoiPoint(
                    id = "$type:$idVal",
                    name = name,
                    lat = latVal,
                    lon = lonVal,
                    category = poiCategory(tags),
                    area = poiArea(tags),
                    tags = tags,
                )
                if (out.size >= limit) {
                    break
                }
            }
            return out
        }
    }

    private fun retrieveGroundedRagInsights(
        request: TripRequest,
        source: String,
        destination: String,
        viaCities: List<String>,
        interests: List<String>,
        startDate: LocalDate,
        dayPlanHints: List<DayPlan>,
        allowedActivities: List<String>,
        touristSpots: List<PoiPoint>,
        restaurants: List<PoiPoint>,
        hospitals: List<PoiPoint>,
        hotels: List<PoiPoint>,
        routePoints: List<GeoPoint>,
        travelSegments: List<TravelSegment>,
        routeDistanceKm: Double,
        routeDurationHr: Double,
        recommendedDays: Int,
        routeTopK: Int,
        stopTopK: Int,
        maxStopFacts: Int,
    ): FileRagStore.GroundingBundle {
        val stopHints = dayPlanHints.flatMap { day ->
            val activities = (day.morning + day.afternoon + day.evening)
                .mapNotNull { activity ->
                    val cleaned = activity.trim()
                    if (cleaned.isBlank()) null else cleaned
                }
                .distinct()
            activities.map { activity ->
                FileRagStore.DayStopHint(
                    day = day.day,
                    city = day.baseCity,
                    activity = activity,
                )
            }
        }
        val querySpec = QuerySpecExtractor.fromTripContext(
            source = source,
            destination = destination,
            viaCities = viaCities,
            interests = interests,
            startDate = startDate,
            durationDays = request.days,
            pace = request.pace,
            dayStopTexts = stopHints.map { it.activity },
        )
        val base = ragStore.retrieveGrounded(
            source = source,
            destination = destination,
            viaCities = viaCities,
            interests = interests,
            startDate = startDate,
            dayStops = stopHints,
            routeTopK = routeTopK.coerceIn(4, 12),
            stopTopK = stopTopK.coerceIn(1, 3),
            maxStopFacts = maxStopFacts.coerceIn(1, 3),
        )
        val dayGroups = buildGroundedPoiGroups(
            rows = dayPlanHints,
            touristSpots = touristSpots,
            restaurants = restaurants,
            hospitals = hospitals,
            hotels = hotels,
        )
        val routeFacts = buildRouteGroundFacts(
            source = source,
            destination = destination,
            routePoints = routePoints,
            travelSegments = travelSegments,
            routeDistanceKm = routeDistanceKm,
            routeDurationHr = routeDurationHr,
            retrievedFacts = base.routeFactMeta,
        )
        val providerUnknowns = linkedSetOf<String>().apply {
            dayGroups.flatMapTo(this) { group -> group.pois.flatMap { it.unknowns } }
        }.toList()
        val providerCoverage = if (dayPlanHints.isEmpty()) 0.0 else {
            dayGroups.count { it.pois.isNotEmpty() }.toDouble() / dayPlanHints.distinctBy { it.day }.size.toDouble()
        }
        val providerConfidence = (
            (base.confidence * 0.58) +
                (providerCoverage * 0.24) +
                (if (routeFacts.isNotEmpty()) 0.18 else 0.08)
            ).coerceIn(0.0, 1.0)
        return base.copy(querySpec = querySpec).withProviderGrounding(
            groups = dayGroups,
            routeMeta = routeFacts,
            stopMeta = base.stopFactMeta,
            source = "hybrid-grounding",
            lastUpdated = listOf(base.lastUpdated, LocalDate.now().toString()).filter { it.isNotBlank() }.maxOrNull().orEmpty(),
            unknowns = providerUnknowns,
            confidence = providerConfidence,
            requiresLiveLookup = base.requiresLiveLookup,
            clarifyingQuestion = base.clarifyingQuestion,
            generationContext = FileRagStore.GenerationContext(
                source = source,
                destination = destination,
                recommendedDays = recommendedDays,
                pace = request.pace,
                interests = interests,
                allowedActivities = allowedActivities.take(80),
            ),
        )
    }

    private fun buildGroundedPoiGroups(
        rows: List<DayPlan>,
        touristSpots: List<PoiPoint>,
        restaurants: List<PoiPoint>,
        hospitals: List<PoiPoint>,
        hotels: List<PoiPoint>,
    ): List<GroundedPoiGroup> {
        return rows.distinctBy { it.day }.map { day ->
            val city = day.baseCity
            val cityTourist = selectClusteredCityPoisForRetrieval(city, curatedPoisForRetrieval(touristSpots), 2)
            val cityFood = selectClusteredCityPoisForRetrieval(city, curatedPoisForRetrieval(restaurants), 2)
            val cityHospital = selectClusteredCityPoisForRetrieval(city, curatedPoisForRetrieval(hospitals), 1)
            val cityHotel = selectClusteredCityPoisForRetrieval(city, curatedPoisForRetrieval(hotels), 1)
            val pois = buildList {
                cityHotel.forEach { poi ->
                    add(
                        GroundedPoi(
                            name = poi.name,
                            category = "hotel",
                            area = poi.area,
                            day = day.day,
                            whySelected = "stay-base + city-match",
                            source = poi.tags["data_source"].orEmpty(),
                            lastUpdated = poi.tags["last_updated"].orEmpty(),
                            unknowns = poiUnknowns(poi),
                        ),
                    )
                }
                cityTourist.forEach { poi ->
                    add(
                        GroundedPoi(
                            name = poi.name,
                            category = poi.category.ifBlank { "tourist" },
                            area = poi.area,
                            day = day.day,
                            whySelected = "tourist-spot + city-match",
                            source = poi.tags["data_source"].orEmpty(),
                            lastUpdated = poi.tags["last_updated"].orEmpty(),
                            unknowns = poiUnknowns(poi),
                        ),
                    )
                }
                cityFood.forEach { poi ->
                    add(
                        GroundedPoi(
                            name = poi.name,
                            category = "restaurant",
                            area = poi.area,
                            day = day.day,
                            etaMinutes = poi.tags["eta_min"]?.toIntOrNull(),
                            whySelected = "meal-fit + city-match",
                            source = poi.tags["data_source"].orEmpty(),
                            lastUpdated = poi.tags["last_updated"].orEmpty(),
                            unknowns = poiUnknowns(poi),
                        ),
                    )
                }
                cityHospital.forEach { poi ->
                    add(
                        GroundedPoi(
                            name = poi.name,
                            category = "hospital",
                            area = poi.area,
                            day = day.day,
                            whySelected = "safety-cover + city-match",
                            source = poi.tags["data_source"].orEmpty(),
                            lastUpdated = poi.tags["last_updated"].orEmpty(),
                            unknowns = poiUnknowns(poi),
                        ),
                    )
                }
            }.take(6)
            GroundedPoiGroup(
                label = "Day ${day.day} • $city",
                day = day.day,
                area = city,
                pois = pois,
            )
        }
    }

    private fun buildRouteGroundFacts(
        source: String,
        destination: String,
        routePoints: List<GeoPoint>,
        travelSegments: List<TravelSegment>,
        routeDistanceKm: Double,
        routeDurationHr: Double,
        retrievedFacts: List<RouteGroundFact>,
    ): List<RouteGroundFact> {
        val out = mutableListOf<RouteGroundFact>()
        out += RouteGroundFact(
            factId = "route-overview",
            title = "$source -> $destination",
            segmentLabel = routePoints.joinToString(" -> ") { it.name },
            distanceKm = round1(routeDistanceKm),
            etaMinutes = (routeDurationHr * 60.0).toInt(),
            whySelected = listOf("deterministic-route"),
            constraintsMatched = listOf("route-distance", "route-eta"),
            source = "osrm + deterministic",
        )
        travelSegments.forEachIndexed { index, segment ->
            out += RouteGroundFact(
                factId = "segment-${index + 1}",
                title = "${segment.fromCity} -> ${segment.toCity}",
                city = segment.toCity,
                segmentLabel = segment.optimalMode,
                distanceKm = round1(segment.distanceKm),
                etaMinutes = parseDurationMinutes(segment.roadDurationText),
                whySelected = listOf("segment-feasible", "transport-ranked"),
                constraintsMatched = listOf("time-budget"),
                source = "deterministic-route",
            )
        }
        out += retrievedFacts.take(3)
        return out.take(8)
    }

    private fun poiUnknowns(poi: PoiPoint): List<String> =
        buildList {
            if (poi.tags["opening_hours"].isNullOrBlank()) add("hours unavailable")
            if (poi.tags["fee"].isNullOrBlank() && poi.tags["fees"].isNullOrBlank()) add("fees unavailable")
            if (poi.tags["phone"].isNullOrBlank() && poi.tags["contact:phone"].isNullOrBlank() && poi.category.contains("hospital", ignoreCase = true)) {
                add("phone unavailable")
            }
        }.distinct().take(3)

    private fun curatedPoisForRetrieval(items: List<PoiPoint>): List<PoiPoint> {
        return items
            .filter { poi -> poi.name.isNotBlank() && !poi.name.equals("Nearby option", ignoreCase = true) }
            .distinctBy { poi -> "${poi.name.lowercase(Locale.US)}|${poi.area.lowercase(Locale.US)}" }
    }

    private fun selectCityPoisForRetrieval(city: String, points: List<PoiPoint>): List<PoiPoint> {
        if (points.isEmpty()) return points
        val cityLower = city.trim().lowercase(Locale.US)
        if (cityLower.isBlank()) return points
        val cityMatch = points.filter { poi ->
            val poiCity = poi.tags["city"].orEmpty().lowercase(Locale.US)
            poiCity.contains(cityLower) ||
                poi.area.lowercase(Locale.US).contains(cityLower) ||
                poi.name.lowercase(Locale.US).contains(cityLower)
        }
        return if (cityMatch.isNotEmpty()) cityMatch else points
    }

    private fun selectClusteredCityPoisForRetrieval(city: String, points: List<PoiPoint>, limit: Int): List<PoiPoint> {
        if (points.isEmpty() || limit <= 0) return emptyList()
        val cityMatches = selectCityPoisForRetrieval(city, points)
        val clusters = cityMatches.groupBy { poi ->
            poi.area.trim().ifBlank { poi.tags["addr:suburb"].orEmpty() }.ifBlank { city }.lowercase(Locale.US)
        }
        val bestCluster = clusters.maxByOrNull { (_, pois) ->
            val sourceScore = pois.sumOf { poi ->
                when (poi.tags["data_source"].orEmpty()) {
                    "curated-offline" -> 1.0
                    "overpass-live" -> 0.92
                    else -> 0.65
                }
            }
            val completenessScore = pois.sumOf { poi ->
                var score = 0.0
                if (!poi.tags["opening_hours"].isNullOrBlank()) score += 0.35
                if (!poi.tags["fee"].isNullOrBlank() || !poi.tags["fees"].isNullOrBlank()) score += 0.15
                if (!poi.tags["phone"].isNullOrBlank() || !poi.tags["contact:phone"].isNullOrBlank()) score += 0.2
                if (!poi.tags["website"].isNullOrBlank() || !poi.tags["contact:website"].isNullOrBlank()) score += 0.1
                if (poi.tags["eta_min"]?.toIntOrNull() != null) score += 0.2
                score
            }
            (pois.size * 1.1) + sourceScore + completenessScore
        }?.value.orEmpty()

        val pool = if (bestCluster.isNotEmpty()) bestCluster else cityMatches
        return pool
            .sortedByDescending { poi ->
                var score = 0.0
                if (!poi.tags["opening_hours"].isNullOrBlank()) score += 0.35
                if (!poi.tags["phone"].isNullOrBlank() || !poi.tags["contact:phone"].isNullOrBlank()) score += 0.2
                if (!poi.tags["website"].isNullOrBlank() || !poi.tags["contact:website"].isNullOrBlank()) score += 0.1
                val eta = poi.tags["eta_min"]?.toIntOrNull()
                if (eta != null) score += (1.0 - (eta / 480.0)).coerceIn(0.0, 0.2)
                score
            }
            .take(limit)
    }

    private fun parseDurationMinutes(value: String): Int? {
        val normalized = value.lowercase(Locale.US)
        val hours = Regex("(\\d+(?:\\.\\d+)?)\\s*h").find(normalized)?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        val minutes = Regex("(\\d+)\\s*m").find(normalized)?.groupValues?.getOrNull(1)?.toIntOrNull()
        return when {
            hours != null && minutes != null -> ((hours * 60.0).toInt() + minutes).coerceAtLeast(1)
            hours != null -> (hours * 60.0).toInt().coerceAtLeast(1)
            minutes != null -> minutes.coerceAtLeast(1)
            else -> null
        }
    }

    private fun shouldEscalateReasoningModel(
        request: TripRequest,
        ragGrounding: FileRagStore.GroundingBundle,
    ): Boolean {
        val multiCity = request.viaStops.size >= 2
        val complexConstraints = ragGrounding.querySpec.complexityScore >= 3
        return multiCity || complexConstraints
    }

    private fun buildAllowedActivities(
        deterministicPlan: List<DayPlan>,
        destinationSpots: List<PoiPoint>,
        enrouteRestaurants: List<PoiPoint>,
        enrouteHospitals: List<PoiPoint>,
    ): List<String> {
        val out = linkedSetOf<String>()
        deterministicPlan.forEach { day ->
            (day.morning + day.afternoon + day.evening).forEach { item ->
                val clean = item.trim()
                if (clean.isNotBlank() && !clean.equals("unnamed", ignoreCase = true)) {
                    out += clean
                }
            }
        }
        destinationSpots.map { it.name.trim() }.filter { it.isNotBlank() }.forEach { out += it }
        enrouteRestaurants.map { it.name.trim() }.filter { it.isNotBlank() }.forEach { out += it }
        enrouteHospitals.map { it.name.trim() }.filter { it.isNotBlank() }.forEach { out += it }
        return out.take(80)
    }

    private fun buildLlmPromptJson(
        request: TripRequest,
        ragGrounding: FileRagStore.GroundingBundle,
    ): JSONObject {
        val context = ragGrounding.generationContext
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
                    JSONArray(
                        group.pois.map { poi ->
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
                        },
                    ),
                )
            }
        }

        return JSONObject().apply {
            put(
                "system",
                "You are an India travel planner. Return only valid JSON. " +
                    "Narrate and format only from GroundingBundle facts. " +
                    "Use only allowed_activities for morning/afternoon/evening. " +
                    "Use only fact IDs from grounding options. " +
                    "Never invent POIs, timings, prices, schedules, closures, or fees. " +
                    "If unknowns exist, ask exactly one clarifying question or request live lookup.",
            )
            put("task", "Generate day-wise itinerary.")
            put(
                "input",
                JSONObject().apply {
                    put("source", context.source.ifBlank { request.source })
                    put("destination", context.destination.ifBlank { request.destination })
                    put("days", if (context.recommendedDays > 0) context.recommendedDays else request.days)
                    put("pace", context.pace.ifBlank { request.pace })
                    put("interests", JSONArray(context.interests.ifEmpty { request.interests }))
                    put("allowed_activities", JSONArray(context.allowedActivities.take(80)))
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
            put(
                "output_schema",
                JSONObject().apply {
                    put("readable_summary", "Short grounded trip summary.")
                    put("clarifying_question", JSONObject.NULL)
                    put("requires_live_lookup", false)
                    put(
                        "day_plan",
                        JSONArray().put(
                            JSONObject().apply {
                                put("day", 1)
                                put("base_city", context.destination.ifBlank { request.destination })
                                put("morning", JSONArray().put("Activity 1"))
                                put("afternoon", JSONArray().put("Activity 2"))
                                put("evening", JSONArray().put("Activity 3"))
                                put("note_fact_ids", JSONArray().put("R01"))
                            },
                        ),
                    )
                },
            )
        }
    }

    private fun parseDayPlanFromLlmText(
        text: String,
        destination: String,
        recommendedDays: Int,
    ): ParsedLlmDayPlan? {
        val parsed = extractJsonObject(text) ?: return null
        val dayPlan = parsed.optJSONArray("day_plan") ?: return null
        val normalized = mutableListOf<DayPlan>()
        val dayFactIds = mutableMapOf<Int, List<String>>()
        for (i in 0 until recommendedDays) {
            val raw = if (i < dayPlan.length()) dayPlan.optJSONObject(i) else null
            val dayNo = i + 1
            normalized += normalizeDay(dayNo, destination, raw)
            dayFactIds[dayNo] = sanitizeFactIds(raw?.optJSONArray("note_fact_ids"))
        }
        return ParsedLlmDayPlan(dayPlan = normalized, dayFactIds = dayFactIds)
    }

    private fun sanitizeFactIds(values: JSONArray?): List<String> {
        if (values == null || values.length() == 0) {
            return emptyList()
        }
        val out = mutableListOf<String>()
        for (i in 0 until values.length()) {
            val item = values.optString(i).trim().uppercase(Locale.US)
            if (item.matches(Regex("[RS][0-9]{2,3}"))) {
                out += item
            }
        }
        return out.distinct().take(4)
    }

    private fun tryGenerateOnDeviceDayPlan(
        request: TripRequest,
        ragGrounding: FileRagStore.GroundingBundle,
        modelPath: String?,
        modelFileName: String,
        llamaCppBinPath: String,
        runtimeTuning: RuntimeTuning,
        promptPackage: PromptPackage,
        generationPreset: GenerationPreset,
        lowPowerMode: Boolean,
    ): LlmResult {
        if (modelPath.isNullOrBlank()) {
            return LlmResult(dayPlan = null, modelName = null)
        }
        return try {
            val preferHighCapacityModel = shouldEscalateReasoningModel(request, ragGrounding)
            val prompt = promptPackage.prompt
            val normalizedModelPath = modelPath.lowercase(Locale.US)
            val useLlamaCpp = normalizedModelPath.endsWith(".gguf") && llamaCppBinPath.isNotBlank()
            val isLlama32Path = normalizedModelPath.contains("llama-3.2") || normalizedModelPath.contains("llama3.2")
            if (!lowPowerMode && !useLlamaCpp && !isLlama32Path) {
                return LlmResult(dayPlan = null, modelName = null)
            }
            if (preferHighCapacityModel && !useLlamaCpp && !isLlama32Path) {
                return LlmResult(dayPlan = null, modelName = null)
            }
            if (useLlamaCpp) {
                cachedLlmResult(cacheKey = buildLlmResponseCacheKey("llama.cpp", promptPackage.promptHash, modelPath))?.let { cached ->
                    return cached
                }
                val rawLlamaCpp = llamaCppGenerateResponse(
                    binaryPath = llamaCppBinPath,
                    modelPath = modelPath,
                    promptPackage = promptPackage,
                    generationPreset = generationPreset,
                    runtimeTuning = runtimeTuning,
                )
                if (!rawLlamaCpp?.text.isNullOrBlank()) {
                    val llamaResponse = rawLlamaCpp ?: return LlmResult(dayPlan = null, modelName = null)
                    lastLlmMetrics = llamaResponse.metrics
                    val parsed = parseDayPlanFromLlmText(
                        llamaResponse.text,
                        ragGrounding.generationContext.destination.ifBlank { request.destination },
                        if (ragGrounding.generationContext.recommendedDays > 0) ragGrounding.generationContext.recommendedDays else request.days,
                    )
                    if (parsed != null) {
                        val label = "llama.cpp:${File(modelPath).name}"
                        val result = LlmResult(dayPlan = parsed.dayPlan, modelName = label, dayFactIds = parsed.dayFactIds)
                        cacheLlmResult(
                            cacheKey = buildLlmResponseCacheKey("llama.cpp", promptPackage.promptHash, modelPath),
                            result = result,
                            metrics = llamaResponse.metrics,
                        )
                        return result
                    }
                }
            }
            cachedLlmResult(cacheKey = buildLlmResponseCacheKey("ondevice", promptPackage.promptHash, modelFileName))?.let { cached ->
                return cached
            }
            val raw = onDeviceGenerateResponse(
                modelPath = modelPath,
                promptPackage = promptPackage,
                generationPreset = generationPreset,
                thermalState = runtimeTuning.thermalState,
            ) ?: return LlmResult(dayPlan = null, modelName = null)
            lastLlmMetrics = raw.metrics
            val parsed = parseDayPlanFromLlmText(
                raw.text,
                ragGrounding.generationContext.destination.ifBlank { request.destination },
                if (ragGrounding.generationContext.recommendedDays > 0) ragGrounding.generationContext.recommendedDays else request.days,
            )
                ?: return LlmResult(dayPlan = null, modelName = null)
            val modelLabel = "mediapipe:${File(modelFileName).name}"
            val result = LlmResult(dayPlan = parsed.dayPlan, modelName = modelLabel, dayFactIds = parsed.dayFactIds)
            cacheLlmResult(
                cacheKey = buildLlmResponseCacheKey("ondevice", promptPackage.promptHash, modelFileName),
                result = result,
                metrics = raw.metrics,
            )
            result
        } catch (_: Throwable) {
            LlmResult(dayPlan = null, modelName = null)
        }
    }

    private fun onDeviceGenerateResponse(
        modelPath: String,
        promptPackage: PromptPackage,
        generationPreset: GenerationPreset,
        thermalState: ThermalState,
    ): LlmRawResponse? {
        val inference = getOrCreateOnDeviceInference(modelPath) ?: return null
        return try {
            val startNs = System.nanoTime()
            val response = inference.generateResponse(promptPackage.prompt).takeIf { it.isNotBlank() } ?: return null
            val totalNs = System.nanoTime() - startNs
            LlmRawResponse(
                text = response,
                metrics = LlmRuntimeSupport.measureMetrics(
                    backend = "mediapipe",
                    promptPackage = promptPackage,
                    output = response,
                    ttftNs = null,
                    totalNs = totalNs,
                    thermalState = thermalState,
                    cacheHit = false,
                ),
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun llamaCppGenerateResponse(
        binaryPath: String,
        modelPath: String,
        promptPackage: PromptPackage,
        generationPreset: GenerationPreset,
        runtimeTuning: RuntimeTuning,
    ): LlmRawResponse? {
        return try {
            val bin = File(binaryPath)
            if (!bin.exists() || !bin.canExecute()) {
                return null
            }
            val promptCache = LlmRuntimeSupport.promptCacheFile(context, promptPackage.prefixHash)
            val args = mutableListOf<String>().apply {
                add(bin.absolutePath)
                add("-m")
                add(modelPath)
                add("-p")
                add(promptPackage.prompt)
                add("-n")
                add(generationPreset.maxOutputTokens.coerceIn(96, 512).toString())
                add("--ctx-size")
                add(runtimeTuning.contextTokens.coerceIn(1024, 8192).toString())
                add("-b")
                add(runtimeTuning.batchSize.coerceIn(64, 512).toString())
                add("--temp")
                add(generationPreset.temperature.toString())
                add("--top-k")
                add(generationPreset.topK.coerceIn(8, 128).toString())
                add("--top-p")
                add(generationPreset.topP.toString())
                add("--repeat-penalty")
                add(generationPreset.repeatPenalty.toString())
                add("--no-display-prompt")
                add("--prompt-cache")
                add(promptCache.absolutePath)
                add("--prompt-cache-all")
                add("-t")
                add(runtimeTuning.threads.coerceIn(1, 16).toString())
                if (runtimeTuning.gpuLayers > 0) {
                    add("-ngl")
                    add(runtimeTuning.gpuLayers.coerceIn(1, 120).toString())
                }
            }
            val process = ProcessBuilder(buildAffinityWrappedArgs(args, runtimeTuning))
                .redirectErrorStream(true)
                .start()
            val output = StringBuilder()
            val startNs = System.nanoTime()
            var ttftNs: Long? = null
            process.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(256)
                while (true) {
                    val read = reader.read(buffer)
                    if (read == -1) break
                    val chunk = String(buffer, 0, read)
                    if (ttftNs == null && chunk.any { !it.isWhitespace() }) {
                        ttftNs = System.nanoTime() - startNs
                    }
                    output.append(chunk)
                    if (generationPreset.stopOnJsonClose && LlmRuntimeSupport.jsonLooksComplete(output.toString())) {
                        process.destroy()
                        break
                    }
                    if ((System.nanoTime() - startNs) > TimeUnit.SECONDS.toNanos(20)) {
                        process.destroy()
                        break
                    }
                }
                process.waitFor(2, TimeUnit.SECONDS)
                if (process.isAlive) process.destroyForcibly()
            }
            val text = output.toString().trim()
            if (text.isBlank()) {
                null
            } else {
                LlmRawResponse(
                    text = text,
                    metrics = LlmRuntimeSupport.measureMetrics(
                        backend = "llama.cpp",
                        promptPackage = promptPackage,
                        output = text,
                        ttftNs = ttftNs,
                        totalNs = System.nanoTime() - startNs,
                        thermalState = runtimeTuning.thermalState,
                        cacheHit = false,
                    ),
                )
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun getOrCreateOnDeviceInference(modelPath: String): LlmInference? {
        synchronized(onDeviceLock) {
            val existing = onDeviceInference
            if (existing != null && onDeviceModelPath == modelPath) {
                return existing
            }
            existing?.close()
            onDeviceInference = null
            onDeviceModelPath = null
            val backendByName = LlmInference.Backend.values().associateBy { it.name }
            val backendOrder = LlmRuntimeSupport.detectDeviceProfile(context).preferredOnDeviceBackends
            for (backendName in backendOrder) {
                val backend = backendByName[backendName] ?: continue
                val created = runCatching {
                    val maxTokens = if (isQuantizedModel(modelPath)) 1024 else 768
                    val options = LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(modelPath)
                        .setMaxTokens(maxTokens)
                        .setPreferredBackend(backend)
                        .build()
                    LlmInference.createFromOptions(context, options)
                }.getOrNull() ?: continue
                onDeviceInference = created
                onDeviceModelPath = modelPath
                return created
            }
            return null
        }
    }

    private fun isQuantizedModel(modelPath: String): Boolean {
        val name = modelPath.lowercase(Locale.US)
        return name.endsWith(".gguf") || name.contains("int4") || name.contains("q4") || name.contains("q5")
    }

    private fun tryGenerateLlamaDayPlan(
        request: TripRequest,
        ragGrounding: FileRagStore.GroundingBundle,
        ollamaUrl: String,
        preferredModel: String,
        ollamaNumCtx: Int,
        ollamaNumKeep: Int,
        promptPackage: PromptPackage,
        generationPreset: GenerationPreset,
        lowPowerMode: Boolean,
        fallbackHint: String? = null,
    ): LlmResult {
        val needsEscalation = shouldEscalateReasoningModel(request, ragGrounding)
        val candidateModels = linkedSetOf<String>().apply {
            add(preferredModel.ifBlank { defaultLlamaModel })
            if (defaultLoraModel.isNotBlank()) {
                add(defaultLoraModel)
            }
            if (needsEscalation) {
                add("gemma3:12b")
            }
            if (fallbackHint == "offline-model-not-installed") {
                add("gemma3:12b")
            }
            if (lowPowerMode) {
                add("gemma3:1b")
                add("llama3.2:1b")
            }
        }.map { it.trim() }.filter { it.isNotBlank() }.take(5)

        for (model in candidateModels) {
            try {
                cachedLlmResult(cacheKey = buildLlmResponseCacheKey("ollama", promptPackage.promptHash, model))?.let { cached ->
                    return cached
                }
                val reqBody = JSONObject().apply {
                    put("model", model)
                    put("prompt", promptPackage.prompt)
                    put("stream", true)
                    put("keep_alive", "20m")
                    put("options", JSONObject().apply {
                        put("temperature", generationPreset.temperature)
                        put("num_predict", generationPreset.maxOutputTokens.coerceIn(96, 512))
                        put("num_ctx", ollamaNumCtx.coerceIn(512, 8192))
                        put("num_keep", ollamaNumKeep.coerceIn(64, 1024))
                        put("top_k", generationPreset.topK.coerceIn(8, 128))
                        put("top_p", generationPreset.topP.coerceIn(0.7, 0.98))
                        put("repeat_penalty", generationPreset.repeatPenalty)
                        put("num_thread", Runtime.getRuntime().availableProcessors().coerceIn(2, 6))
                    })
                }.toString().toRequestBody(jsonType)

                val req = Request.Builder()
                    .url(ollamaUrl)
                    .header("User-Agent", userAgent)
                    .post(reqBody)
                    .build()

                val response = http.newCall(req).execute()
                response.use { handled ->
                    if (!handled.isSuccessful) {
                        return@use
                    }
                    val body = handled.body ?: return@use
                    val startNs = System.nanoTime()
                    var ttftNs: Long? = null
                    val text = StringBuilder()
                    body.source().use { source ->
                        while (true) {
                            val line = source.readUtf8Line() ?: break
                            if (line.isBlank()) continue
                            val chunkJson = runCatching { JSONObject(line) }.getOrNull() ?: continue
                            val chunk = chunkJson.optString("response")
                            if (ttftNs == null && chunk.any { !it.isWhitespace() }) {
                                ttftNs = System.nanoTime() - startNs
                            }
                            text.append(chunk)
                            if (generationPreset.stopOnJsonClose && LlmRuntimeSupport.jsonLooksComplete(text.toString())) {
                                break
                            }
                            if (chunkJson.optBoolean("done")) {
                                break
                            }
                        }
                    }
                    val parsed = parseDayPlanFromLlmText(
                        text.toString(),
                        ragGrounding.generationContext.destination.ifBlank { request.destination },
                        if (ragGrounding.generationContext.recommendedDays > 0) ragGrounding.generationContext.recommendedDays else request.days,
                    ) ?: return@use
                    val metrics = LlmRuntimeSupport.measureMetrics(
                        backend = "ollama",
                        promptPackage = promptPackage,
                        output = text.toString(),
                        ttftNs = ttftNs,
                        totalNs = System.nanoTime() - startNs,
                        thermalState = LlmRuntimeSupport.readThermalState(context, lastLlmMetrics),
                        cacheHit = false,
                    )
                    lastLlmMetrics = metrics
                    val result = LlmResult(dayPlan = parsed.dayPlan, modelName = model, dayFactIds = parsed.dayFactIds)
                    cacheLlmResult(
                        cacheKey = buildLlmResponseCacheKey("ollama", promptPackage.promptHash, model),
                        result = result,
                        metrics = metrics,
                    )
                    return result
                }
            } catch (_: Throwable) {
                continue
            }
        }
        return LlmResult(dayPlan = null, modelName = null)
    }

    private fun buildDeterministicDayPlan(
        source: String,
        destination: String,
        viaStops: List<com.tararumpum.mobile.model.ViaStop>,
        days: Int,
        pace: String,
        destinationSpots: List<PoiPoint>,
    ): List<DayPlan> {
        val out = mutableListOf<DayPlan>()
        var dayNo = 1
        var prev = source

        for (stop in viaStops) {
            val stopDays = maxOf(1, stop.days)
            out += DayPlan(
                day = dayNo,
                baseCity = stop.city,
                morning = listOf("Drive from $prev to ${stop.city}"),
                afternoon = listOf("${stop.city} local sightseeing"),
                evening = listOf("Check-in and city food trail"),
                notes = paceNotes(pace),
            )
            dayNo += 1
            repeat(stopDays - 1) {
                out += DayPlan(
                    day = dayNo,
                    baseCity = stop.city,
                    morning = listOf("${stop.city} old city walk"),
                    afternoon = listOf("${stop.city} landmark tour"),
                    evening = listOf("${stop.city} market and dinner"),
                    notes = paceNotes(pace),
                )
                dayNo += 1
            }
            prev = stop.city
            if (dayNo > days) {
                return out.take(days)
            }
        }

        val destinationNamesRaw = destinationSpots.map { it.name }.filter { it.isNotBlank() }.distinct()
        val destinationNames = if (destinationNamesRaw.size >= 5) {
            destinationNamesRaw
        } else {
            (
                destinationNamesRaw +
                    listOf(
                        "$destination heritage walk",
                        "$destination food lane",
                        "$destination local market",
                        "$destination cultural stop",
                        "$destination sunset point",
                    )
                ).distinct()
        }
        if (destinationNames.isEmpty()) {
            return (1..days).map { idx ->
                DayPlan(
                    day = idx,
                    baseCity = destination,
                    morning = listOf("$destination heritage walk"),
                    afternoon = listOf("$destination local market"),
                    evening = listOf("$destination sunset and food trail"),
                    notes = paceNotes(pace),
                )
            }
        }

        while (out.size < days) {
            val index = out.size
            val first = destinationNames.getOrElse((index * 3) % destinationNames.size) { destination }
            val second = destinationNames.getOrElse((index * 3 + 1) % destinationNames.size) { destination }
            val third = destinationNames.getOrElse((index * 3 + 2) % destinationNames.size) { destination }
            out += DayPlan(
                day = index + 1,
                baseCity = destination,
                morning = listOf(first),
                afternoon = listOf(second),
                evening = listOf(third),
                notes = paceNotes(pace),
            )
        }
        return out.take(days)
    }

    private fun coerceDayPlan(base: List<DayPlan>, days: Int, destination: String, pace: String): List<DayPlan> {
        if (days <= 0) {
            return emptyList()
        }
        if (base.isEmpty()) {
            return buildDeterministicDayPlan(destination, destination, emptyList(), days, pace, emptyList())
        }
        val out = mutableListOf<DayPlan>()
        for (i in 0 until days) {
            val src = base[i % base.size]
            out += src.copy(day = i + 1)
        }
        return out
    }

    private fun selectDiverseDayPlan(
        llmPlan: List<DayPlan>,
        deterministicPlan: List<DayPlan>,
        recommendedDays: Int,
    ): List<DayPlan> {
        if (llmPlan.isEmpty()) {
            return deterministicPlan
        }
        val normalized = llmPlan.take(recommendedDays.coerceAtLeast(1))
        val signatures = normalized.map { day ->
            (day.morning + day.afternoon + day.evening)
                .map { it.trim().lowercase(Locale.US) }
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString("|")
        }
        val uniqueDays = signatures.toSet().size
        val shouldFallback = uniqueDays <= 1 && recommendedDays > 1
        return if (shouldFallback) deterministicPlan else llmPlan
    }

    private fun sanitizeActivitiesAgainstAllowList(
        llmPlan: List<DayPlan>,
        deterministicPlan: List<DayPlan>,
        allowedActivities: List<String>,
    ): List<DayPlan> {
        if (llmPlan.isEmpty()) {
            return llmPlan
        }
        val allowedLookup = linkedMapOf<String, String>()
        allowedActivities.forEach { activity ->
            val key = normalizeActivityKey(activity)
            if (key.isNotBlank() && !allowedLookup.containsKey(key)) {
                allowedLookup[key] = activity
            }
        }
        if (allowedLookup.isEmpty()) {
            return llmPlan
        }

        fun sanitizeSlot(values: List<String>, fallback: List<String>): List<String> {
            val chosen = values.mapNotNull { value ->
                allowedLookup[normalizeActivityKey(value)]
            }.distinct()
            if (chosen.isNotEmpty()) {
                return chosen.take(2)
            }
            val fallbackChosen = fallback.mapNotNull { value ->
                allowedLookup[normalizeActivityKey(value)]
            }.distinct()
            if (fallbackChosen.isNotEmpty()) {
                return fallbackChosen.take(2)
            }
            return fallback.take(1)
        }

        return llmPlan.mapIndexed { index, day ->
            val fallback = deterministicPlan.getOrElse(index) {
                DayPlan(
                    day = day.day,
                    baseCity = day.baseCity,
                    morning = listOf("Explore ${day.baseCity}"),
                    afternoon = listOf("${day.baseCity} local sightseeing"),
                    evening = listOf("${day.baseCity} evening walk"),
                    notes = day.notes,
                )
            }
            day.copy(
                morning = sanitizeSlot(day.morning, fallback.morning),
                afternoon = sanitizeSlot(day.afternoon, fallback.afternoon),
                evening = sanitizeSlot(day.evening, fallback.evening),
            )
        }
    }

    private fun applyGroundedNotes(
        rows: List<DayPlan>,
        fallbackRows: List<DayPlan>,
        ragGrounding: FileRagStore.GroundingBundle,
        selectedFactIdsByDay: Map<Int, List<String>>,
    ): List<DayPlan> {
        if (rows.isEmpty()) {
            return rows
        }
        val routeFactIds = ragGrounding.routeFacts.map { it.factId }.filter { it.isNotBlank() }
        val factLookup = ragGrounding.factLookup

        return rows.mapIndexed { index, day ->
            val dayNo = day.day.coerceAtLeast(index + 1)
            val fallback = fallbackRows.getOrElse(index) { day }
            val selected = selectedFactIdsByDay[dayNo].orEmpty()

            val stopFactIds = linkedSetOf<String>()
            val stopFacts = mutableListOf<RagInsight>()
            (day.morning + day.afternoon + day.evening).forEach { activity ->
                val key = FileRagStore.stopKey(dayNo, activity)
                val facts = ragGrounding.stopFacts[key].orEmpty()
                facts.forEach { fact ->
                    if (fact.factId.isNotBlank()) {
                        stopFactIds += fact.factId
                    }
                }
                if (facts.isNotEmpty()) {
                    stopFacts += facts.take(1)
                }
            }

            val allowedFactIds = linkedSetOf<String>().apply {
                addAll(routeFactIds)
                addAll(stopFactIds)
            }
            val chosenIds = selected.filter { allowedFactIds.contains(it) }.distinct().take(3)
            val noteLines = when {
                chosenIds.isNotEmpty() -> chosenIds.mapNotNull { factLookup[it] }.map { formatGroundingNote(it) }
                stopFacts.isNotEmpty() -> stopFacts.distinctBy { it.factId }.take(3).map { formatGroundingNote(it) }
                ragGrounding.routeFacts.isNotEmpty() -> ragGrounding.routeFacts.take(2).map { formatGroundingNote(it) }
                else -> fallback.notes
            }.filter { it.isNotBlank() }

            day.copy(notes = if (noteLines.isEmpty()) fallback.notes else noteLines.take(3))
        }
    }

    private fun formatGroundingNote(fact: RagInsight): String {
        val prefix = fact.title.trim().takeIf { it.isNotBlank() }?.let { "$it: " }.orEmpty()
        val city = fact.city.trim().takeIf { it.isNotBlank() }?.let { " [$it]" }.orEmpty()
        return (prefix + fact.content.trim() + city).trim().take(220)
    }

    private fun normalizeActivityKey(value: String): String =
        value.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")

    private fun injectMealAndStayAgenda(
        rows: List<DayPlan>,
        restaurants: List<PoiPoint>,
        hotels: List<PoiPoint>,
        sourceCity: String,
        destinationCity: String,
        journeyStartTime: String = "07:00",
        firstLegDurationHr: Double = 3.0,
    ): List<DayPlan> {
        if (rows.isEmpty()) return rows
        val startHour = runCatching {
            val parts = journeyStartTime.trim().split(":")
            val hour = parts.getOrNull(0)?.toIntOrNull() ?: 7
            val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
            hour + (minute / 60.0)
        }.getOrDefault(7.0).coerceIn(5.0, 11.0)

        fun hourLabel(hourValue: Double): String {
            val normalized = ((hourValue % 24) + 24) % 24
            var hour = normalized.toInt()
            var minute = ((normalized - hour) * 60).toInt()
            if (minute >= 60) {
                minute = 0
                hour = (hour + 1) % 24
            }
            return String.format(Locale.US, "%02d:%02d", hour, minute)
        }

        fun optionText(options: List<String>): String {
            val alt = options.drop(1).filter { it.isNotBlank() }
            return if (alt.isEmpty()) {
                ""
            } else {
                alt.take(2).joinToString(" | ")
            }
        }

        fun primaryWithOptions(primary: String, options: List<String>): String {
            val extras = optionText(options)
            return if (extras.isBlank()) primary else "$primary • Alt: $extras"
        }

        fun mealLine(
            timeLabel: String,
            action: String,
            options: List<String>,
            fallback: String,
        ): String = if (options.isNotEmpty()) {
            "$timeLabel $action ${primaryWithOptions(options.first(), options)}"
        } else {
            "$timeLabel $fallback"
        }

        val activityPool = rows.flatMap { row ->
            row.morning + row.afternoon + row.evening
        }.map { activity ->
            activity.substringAfter(": ", activity).trim()
        }.filter { text ->
            text.isNotBlank() &&
                !text.contains("breakfast", ignoreCase = true) &&
                !text.contains("lunch", ignoreCase = true) &&
                !text.contains("dinner", ignoreCase = true) &&
                !text.contains("stay", ignoreCase = true)
        }.distinct()

        fun pickActivity(dayIndex: Int, slotOffset: Int, fallback: String): String {
            if (activityPool.isEmpty()) return fallback
            val idx = ((dayIndex * 3) + slotOffset) % activityPool.size
            return activityPool.getOrElse(idx) { fallback }.ifBlank { fallback }
        }

        val totalDays = rows.size.coerceAtLeast(1)
        return rows.mapIndexed { index, day ->
            val isTransitDay = index == 0 && !sourceCity.equals(day.baseCity, ignoreCase = true)
            val progress = if (totalDays <= 1) {
                0.5
            } else {
                index.toDouble() / (totalDays - 1).toDouble()
            }
            val breakfastOptions = mealOptionNamesForDay(
                restaurants = restaurants,
                city = if (isTransitDay) sourceCity else day.baseCity,
                progress = if (isTransitDay) 0.22 else progress,
                meal = "breakfast",
                preferCityMatch = !isTransitDay,
            )
            val lunchOptions = mealOptionNamesForDay(
                restaurants = restaurants,
                city = day.baseCity,
                progress = if (isTransitDay) 0.65 else progress,
                meal = "lunch",
            )
            val dinnerOptions = mealOptionNamesForDay(
                restaurants = restaurants,
                city = day.baseCity,
                progress = if (isTransitDay) 0.88 else (progress + 0.08).coerceAtMost(0.95),
                meal = "dinner",
            )
            val cityHotels = selectHotelsForCity(day.baseCity, hotels)
            val hotelOptions = cityHotels.take(3).ifEmpty { hotels.take(3) }
            val primaryHotel = hotelOptions.firstOrNull()
            val checkIn = primaryHotel?.tags?.get("checkin") ?: "14:00"
            val checkOut = primaryHotel?.tags?.get("checkout") ?: "11:00"
            val hotelSummary = if (hotelOptions.isEmpty()) {
                "Local stay options in ${day.baseCity}"
            } else {
                hotelOptions.joinToString(" | ") { hotel ->
                    val stars = hotel.tags["star_rating"] ?: "-"
                    val fare = hotel.tags["nightly_fare_inr"] ?: "NA"
                    "${hotel.name} ($stars★, INR $fare/night)"
                }
            }

            val morningSeed = day.morning.firstOrNull()?.takeIf { it.isNotBlank() } ?: "${day.baseCity} highlights"
            val afternoonSeed = day.afternoon.firstOrNull()?.takeIf { it.isNotBlank() } ?: "${day.baseCity} old town"
            val eveningSeed = day.evening.firstOrNull()?.takeIf { it.isNotBlank() } ?: "${day.baseCity} evening walk"
            val morningPlace = pickActivity(index, 0, morningSeed)
            val afternoonPlace = pickActivity(index, 1, afternoonSeed)
            val eveningPlace = pickActivity(index, 2, eveningSeed)
            val morningHint = timeSensitivityHint(morningPlace, slot = "morning")
            val afternoonHint = timeSensitivityHint(afternoonPlace, slot = "afternoon")
            val eveningHint = timeSensitivityHint(eveningPlace, slot = "evening")

            val morningLines = mutableListOf<String>()
            val afternoonLines = mutableListOf<String>()
            val eveningLines = mutableListOf<String>()

            if (isTransitDay) {
                val driveHours = firstLegDurationHr.coerceIn(1.5, 11.0)
                val arrivalHour = startHour + driveHours
                val transitProgress = { targetHour: Double ->
                    ((targetHour - startHour) / driveHours).coerceIn(0.08, 0.92)
                }
                val breakfastHour = when {
                    startHour >= 8.0 && arrivalHour <= 10.25 -> arrivalHour.coerceAtLeast(8.0)
                    arrivalHour > 8.0 -> (startHour + (driveHours * 0.35).coerceAtLeast(1.1)).coerceIn(8.0, 10.0)
                    else -> null
                }
                val breakfastAtDestination = breakfastHour != null && breakfastHour >= arrivalHour - 0.25
                val transitBreakfastOptions = mealOptionNamesForDay(
                    restaurants = restaurants,
                    city = if (breakfastAtDestination) day.baseCity else sourceCity,
                    progress = breakfastHour?.let(transitProgress) ?: 0.22,
                    meal = "breakfast",
                    preferCityMatch = breakfastAtDestination,
                    routeWindow = breakfastHour?.let { (transitProgress(it) - 0.15).coerceAtLeast(0.08)..(transitProgress(it) + 0.15).coerceAtMost(0.92) },
                    excludedCities = if (breakfastAtDestination) setOf(sourceCity) else setOf(sourceCity, day.baseCity),
                    enrouteOnly = !breakfastAtDestination,
                )
                val checkInHour = (arrivalHour + 0.5).coerceAtLeast(13.0)
                val lunchHour = when {
                    arrivalHour < 12.0 -> 12.45
                    arrivalHour <= 14.0 -> (arrivalHour + 0.45).coerceAtMost(14.35)
                    else -> arrivalHour + 0.35
                }
                val snackHour = if (arrivalHour <= 15.8) 16.45 else null
                val snackOptions = snackHour?.let {
                    mealOptionNamesForDay(
                        restaurants = restaurants,
                        city = day.baseCity,
                        progress = (progress + 0.08).coerceAtMost(0.92),
                        meal = "snack",
                    )
                }.orEmpty()

                morningLines += "${hourLabel(startHour)} Journey start: $sourceCity -> ${day.baseCity}"
                breakfastHour?.let {
                    morningLines += mealLine(
                        timeLabel = hourLabel(it),
                        action = if (breakfastAtDestination) "Breakfast at " else "Breakfast stop: ",
                        options = transitBreakfastOptions,
                        fallback = if (breakfastAtDestination) "Breakfast window near ${day.baseCity}" else "Breakfast window on the route",
                    )
                }
                morningLines += "${hourLabel((arrivalHour - 0.2).coerceAtLeast(startHour + 1.4).coerceAtMost(11.8))} Quick stop: $morningPlace$morningHint"

                afternoonLines += "${hourLabel(arrivalHour)} Reach ${day.baseCity}"
                afternoonLines += "${hourLabel(checkInHour)} Hotel check-in • ${primaryHotel?.name ?: "Stay shortlist"}"
                afternoonLines += mealLine(
                    timeLabel = hourLabel(lunchHour),
                    action = "Lunch at ",
                    options = lunchOptions,
                    fallback = "Lunch window near ${day.baseCity}",
                )
                afternoonLines += if (driveHours > 4.5) {
                    "${hourLabel((lunchHour + 1.1).coerceAtMost(16.9))} Light visit: $afternoonPlace$afternoonHint"
                } else {
                    "${hourLabel((lunchHour + 1.0).coerceAtMost(16.9))} Explore: $afternoonPlace$afternoonHint"
                }
                if (snackHour != null) {
                    afternoonLines += mealLine(
                        timeLabel = hourLabel(snackHour),
                        action = "Snack stop: ",
                        options = snackOptions,
                        fallback = "Snack break near ${day.baseCity}",
                    )
                }

                eveningLines += "18:30 Explore: $eveningPlace$eveningHint"
                eveningLines += mealLine(
                    timeLabel = "20:00",
                    action = "Dinner at ",
                    options = dinnerOptions,
                    fallback = "Dinner window near ${day.baseCity}",
                )
                eveningLines += "21:30 Stay options: $hotelSummary • Check-out $checkOut"
            } else {
                val snackOptions = mealOptionNamesForDay(
                    restaurants = restaurants,
                    city = day.baseCity,
                    progress = (progress + 0.05).coerceAtMost(0.92),
                    meal = "snack",
                )
                morningLines += mealLine(
                    timeLabel = "08:30",
                    action = "Breakfast at ",
                    options = breakfastOptions,
                    fallback = "Breakfast window near ${day.baseCity}",
                )
                morningLines += "10:00 Excursion: $morningPlace$morningHint"

                afternoonLines += mealLine(
                    timeLabel = "13:00",
                    action = "Lunch at ",
                    options = lunchOptions,
                    fallback = "Lunch window near ${day.baseCity}",
                )
                afternoonLines += "15:00 Continue: $afternoonPlace$afternoonHint"
                afternoonLines += mealLine(
                    timeLabel = "16:30",
                    action = "Snack stop: ",
                    options = snackOptions,
                    fallback = "Snack break near ${day.baseCity}",
                )

                eveningLines += "18:30 Explore: $eveningPlace$eveningHint"
                eveningLines += mealLine(
                    timeLabel = "20:00",
                    action = "Dinner at ",
                    options = dinnerOptions,
                    fallback = "Dinner window near ${day.baseCity}",
                )
                eveningLines += "21:30 Stay options: $hotelSummary • Check-in $checkIn • Check-out $checkOut"
            }

            if (index == rows.lastIndex && !day.baseCity.equals(destinationCity, ignoreCase = true)) {
                eveningLines += "Drive onward to $destinationCity"
            }

            day.copy(
                morning = morningLines,
                afternoon = afternoonLines,
                evening = eveningLines,
            )
        }
    }

    private fun mealOptionNamesForDay(
        restaurants: List<PoiPoint>,
        city: String,
        progress: Double,
        meal: String,
        preferCityMatch: Boolean = true,
        routeWindow: ClosedFloatingPointRange<Double>? = null,
        excludedCities: Set<String> = emptySet(),
        enrouteOnly: Boolean = false,
    ): List<String> {
        val cityKey = normalizeCityKey(city)
        val excludedKeys = excludedCities.map(::normalizeCityKey).filter { it.isNotBlank() }.toSet()

        fun hasRealName(poi: PoiPoint): Boolean {
            val name = poi.name.trim()
            if (name.isBlank() || name.equals("Nearby option", ignoreCase = true)) return false
            val lowered = name.lowercase(Locale.US)
            return !lowered.startsWith("local ") &&
                !lowered.contains("traveler") &&
                !lowered.contains("kitchen")
        }

        fun cityMatch(poi: PoiPoint, target: String): Boolean {
            if (target.isBlank()) return false
            val poiCity = normalizeCityKey(poi.tags["city"].orEmpty())
            val areaMatch = normalizeCityKey(poi.area).contains(target)
            val nameMatch = normalizeCityKey(poi.name).contains(target)
            return poiCity == target || areaMatch || nameMatch
        }

        fun excluded(poi: PoiPoint): Boolean =
            excludedKeys.any { blocked -> cityMatch(poi, blocked) }

        fun mealSuitabilityScore(poi: PoiPoint): Double {
            val text = buildString {
                append(poi.name.lowercase(Locale.US))
                append(' ')
                append(poi.tags["cuisine"].orEmpty().lowercase(Locale.US))
                append(' ')
                append(poi.tags["menu_highlights"].orEmpty().lowercase(Locale.US))
                append(' ')
                append(poi.tags["recommended_dishes"].orEmpty().lowercase(Locale.US))
            }
            return when (meal.lowercase(Locale.US)) {
                "breakfast" -> if (listOf("breakfast", "idli", "dosa", "tiffin", "coffee", "bakery", "cafe").any { it in text }) 1.0 else 0.28
                "lunch" -> if (listOf("lunch", "meal", "thali", "biryani", "family", "meals").any { it in text }) 1.0 else 0.42
                "snack" -> if (listOf("snack", "tea", "coffee", "bakery", "chaat", "vada", "dessert").any { it in text }) 1.0 else 0.38
                else -> if (listOf("dinner", "grill", "multicuisine", "fine dine", "bistro", "bar").any { it in text }) 1.0 else 0.5
            }
        }

        fun metadataScore(poi: PoiPoint): Double {
            var score = 0.0
            if (poi.tags["cuisine"].isNullOrBlank().not()) score += 0.25
            if (poi.tags["recommended_dishes"].isNullOrBlank().not()) score += 0.25
            if (poi.tags["menu_highlights"].isNullOrBlank().not()) score += 0.2
            if (poi.tags["phone"].isNullOrBlank().not() || poi.tags["contact:phone"].isNullOrBlank().not()) score += 0.2
            if (poi.tags["website"].isNullOrBlank().not() || poi.tags["contact:website"].isNullOrBlank().not()) score += 0.1
            return score
        }

        fun sourceQualityScore(poi: PoiPoint): Double =
            when (poi.tags["source_quality"].orEmpty().lowercase(Locale.US)) {
                "overpass-live" -> 1.0
                "curated-offline" -> 0.9
                "user-saved" -> 0.86
                "seeded" -> 0.62
                else -> if (poi.tags["offline_source"] == "true") 0.82 else 0.55
            }

        fun routeScore(poi: PoiPoint): Double {
            val routeProgress = poi.tags["route_progress"]?.toDoubleOrNull() ?: return if (enrouteOnly) -0.4 else 0.1
            if (routeWindow != null && routeProgress !in routeWindow) {
                return -0.5
            }
            if (enrouteOnly && routeProgress !in 0.10..0.90) {
                return -0.4
            }
            return 1.0 - kotlin.math.abs(routeProgress - progress).coerceAtMost(1.0)
        }

        val candidatePool = restaurants
            .filter(::hasRealName)
            .filterNot(::excluded)
            .filter { poi -> !enrouteOnly || poi.tags["route_progress"]?.toDoubleOrNull()?.let { it in 0.10..0.90 } ?: false }
            .distinctBy { "${it.name.lowercase(Locale.US)}|${it.area.lowercase(Locale.US)}" }
        if (candidatePool.isEmpty()) return emptyList()

        val cityMatches = candidatePool.filter { cityMatch(it, cityKey) }
        val pool = if (!enrouteOnly && preferCityMatch && cityMatches.isNotEmpty()) cityMatches else candidatePool
        val ranked = pool.sortedByDescending { poi ->
            (mealSuitabilityScore(poi) * 0.38) +
                (metadataScore(poi) * 0.14) +
                (sourceQualityScore(poi) * 0.12) +
                (if (!enrouteOnly && cityMatch(poi, cityKey)) 0.24 else 0.0) +
                (routeScore(poi) * 0.12)
        }
        return ranked
            .map { poi -> poi.name.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(3)
    }

    private fun timeSensitivityHint(place: String, slot: String): String {
        val value = place.lowercase(Locale.US)
        val note = when {
            "temple" in value || "mandir" in value -> "Best in early hours to avoid long queues."
            "museum" in value || "palace" in value || "fort" in value -> "Check ticket window timings before arrival."
            "market" in value || "bazaar" in value -> if (slot == "evening") "Best after 17:30 when local market opens up." else "Gets crowded through midday."
            "sunset" in value || "viewpoint" in value || "hill" in value -> if (slot == "evening") "Ideal close to sunset." else "Prefer non-noon hours."
            else -> ""
        }
        return if (note.isBlank()) "" else " ($note)"
    }

    private fun selectHotelsForCity(city: String, hotels: List<PoiPoint>): List<PoiPoint> {
        val cityKey = normalizeCityKey(city)
        if (cityKey.isBlank()) return hotels
        val matches = hotels.filter { hotel ->
            val hotelCity = normalizeCityKey(hotel.tags["city"].orEmpty())
            val areaMatch = normalizeCityKey(hotel.area).contains(cityKey)
            val nameMatch = normalizeCityKey(hotel.name).contains(cityKey)
            hotelCity == cityKey || areaMatch || nameMatch
        }
        return if (matches.isNotEmpty()) matches else hotels
    }

    private fun annotateDayPlan(
        rows: List<DayPlan>,
        startDate: LocalDate,
        cityCoords: Map<String, Pair<Double, Double>>,
        liveWeatherLookup: Map<String, WeatherProfile>,
    ): List<DayPlan> {
        return rows.mapIndexed { index, day ->
            val date = startDate.plusDays(index.toLong())
            val cityKey = normalizeCityKey(day.baseCity)
            val weather = liveWeatherLookup[weatherKey(cityKey, date)] ?: run {
                val lat = cityCoords[cityKey]?.first ?: 20.0
                estimateWeatherProfile(lat = lat, month = date.monthValue)
            }
            day.copy(
                dateIso = date.toString(),
                weatherShort = weather.summary,
                temperatureC = weather.temperatureC,
                rainfallMm = weather.rainfallMm,
            )
        }
    }

    private suspend fun fetchLiveWeatherLookup(
        rows: List<DayPlan>,
        startDate: LocalDate,
        cityCoords: Map<String, Pair<Double, Double>>,
    ): Map<String, WeatherProfile> = coroutineScope {
        if (rows.isEmpty()) return@coroutineScope emptyMap()
        val maxOffset = ((rows.maxOfOrNull { it.day } ?: 1) - 1).coerceAtLeast(0)
        val endDate = startDate.plusDays(maxOffset.toLong())
        val cityKeys = rows.map { normalizeCityKey(it.baseCity) }.filter { it.isNotBlank() }.distinct()
        if (cityKeys.isEmpty()) return@coroutineScope emptyMap()

        val byCity = cityKeys.mapNotNull { cityKey ->
            val coord = cityCoords[cityKey] ?: return@mapNotNull null
            async {
                val series = fetchOpenMeteoSeries(
                    lat = coord.first,
                    lon = coord.second,
                    startDate = startDate,
                    endDate = endDate,
                )
                cityKey to series
            }
        }.awaitAll().toMap()

        val out = mutableMapOf<String, WeatherProfile>()
        rows.forEachIndexed { index, day ->
            val date = startDate.plusDays(index.toLong())
            val cityKey = normalizeCityKey(day.baseCity)
            val weather = byCity[cityKey]?.get(date.toString()) ?: return@forEachIndexed
            out[weatherKey(cityKey, date)] = weather
        }
        out
    }

    private fun fetchOpenMeteoSeries(
        lat: Double,
        lon: Double,
        startDate: LocalDate,
        endDate: LocalDate,
    ): Map<String, WeatherProfile> {
        val cacheKey = buildString {
            append(round4(lat))
            append("|")
            append(round4(lon))
            append("|")
            append(startDate)
            append("|")
            append(endDate)
        }
        cacheGet(weatherCache, cacheKey)?.let { return it }

        val url = Uri.parse(openMeteoUrl).buildUpon()
            .appendQueryParameter("latitude", round4(lat).toString())
            .appendQueryParameter("longitude", round4(lon).toString())
            .appendQueryParameter("daily", "weathercode,temperature_2m_max,temperature_2m_min,precipitation_sum")
            .appendQueryParameter("timezone", "auto")
            .appendQueryParameter("start_date", startDate.toString())
            .appendQueryParameter("end_date", endDate.toString())
            .build()
            .toString()
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", userAgent)
            .build()

        return try {
            http.newCall(req).execute().use { response ->
                if (!response.isSuccessful) {
                    cachePut(weatherCache, cacheKey, emptyMap())
                    return emptyMap()
                }
                val body = response.body?.string().orEmpty()
                val root = JSONObject(body)
                val daily = root.optJSONObject("daily") ?: JSONObject()
                val times = daily.optJSONArray("time") ?: JSONArray()
                val codes = daily.optJSONArray("weathercode") ?: JSONArray()
                val tMax = daily.optJSONArray("temperature_2m_max") ?: JSONArray()
                val tMin = daily.optJSONArray("temperature_2m_min") ?: JSONArray()
                val rain = daily.optJSONArray("precipitation_sum") ?: JSONArray()

                val out = mutableMapOf<String, WeatherProfile>()
                for (i in 0 until times.length()) {
                    val dateIso = times.optString(i).orEmpty()
                    if (dateIso.isBlank()) continue
                    val maxTemp = tMax.optDouble(i, Double.NaN)
                    val minTemp = tMin.optDouble(i, Double.NaN)
                    val rainMm = rain.optDouble(i, 0.0)
                    val code = codes.optInt(i, -1)
                    val avgTemp = if (maxTemp.isFinite() && minTemp.isFinite()) {
                        ((maxTemp + minTemp) / 2.0).roundToInt()
                    } else if (maxTemp.isFinite()) {
                        maxTemp.roundToInt()
                    } else if (minTemp.isFinite()) {
                        minTemp.roundToInt()
                    } else {
                        26
                    }
                    val rainInt = rainMm.roundToInt().coerceAtLeast(0)
                    val summary = weatherSummaryFromCode(code = code, tempC = avgTemp, rainfallMm = rainInt)
                    out[dateIso] = WeatherProfile(
                        summary = summary,
                        temperatureC = avgTemp.coerceIn(5, 46),
                        rainfallMm = rainInt,
                    )
                }
                cachePut(weatherCache, cacheKey, out)
                out
            }
        } catch (_: Throwable) {
            cachePut(weatherCache, cacheKey, emptyMap())
            emptyMap()
        }
    }

    private fun weatherSummaryFromCode(code: Int, tempC: Int, rainfallMm: Int): String {
        if (rainfallMm >= 100) return "Rainy"
        return when (code) {
            0 -> if (tempC >= 33) "Hot" else "Sunny"
            1, 2 -> if (tempC >= 32) "Warm" else "Partly cloudy"
            3, 45, 48 -> "Cloudy"
            51, 53, 55, 56, 57 -> "Drizzle"
            61, 63, 65, 80, 81, 82 -> "Rainy"
            66, 67 -> "Freezing rain"
            71, 73, 75, 77, 85, 86 -> "Snow"
            95, 96, 99 -> "Storm"
            else -> when {
                rainfallMm >= 60 -> "Rainy"
                tempC >= 33 -> "Hot"
                tempC <= 18 -> "Cool"
                else -> "Pleasant"
            }
        }
    }

    private fun weatherKey(cityKey: String, date: LocalDate): String = "$cityKey|$date"

    private fun estimateWeatherProfile(lat: Double, month: Int): WeatherProfile {
        val baseTemp = when (month) {
            12, 1 -> 22
            2 -> 24
            3 -> 28
            4 -> 32
            5 -> 34
            6 -> 31
            7, 8 -> 29
            9 -> 30
            10 -> 29
            11 -> 25
            else -> 27
        }
        val latAdjust = when {
            lat > 26.0 -> -6
            lat > 22.0 -> -4
            lat > 17.0 -> -2
            lat < 10.0 -> 2
            else -> 0
        }
        val temperature = (baseTemp + latAdjust).coerceIn(10, 42)
        val tropical = lat in -8.0..23.0
        val rainfall = when {
            month in 6..9 && tropical -> 170
            month in 6..9 -> 110
            month == 10 && tropical -> 95
            month == 10 -> 45
            month in 11..2 -> 12
            month in 3..5 -> 28
            else -> 20
        }
        val summary = when {
            rainfall >= 140 -> "Rainy"
            rainfall >= 70 -> "Cloudy"
            temperature <= 18 -> "Cool"
            temperature >= 33 -> "Hot"
            temperature >= 28 -> "Warm"
            else -> "Pleasant"
        }
        return WeatherProfile(summary = summary, temperatureC = temperature, rainfallMm = rainfall)
    }

    private fun normalizeCityKey(city: String): String =
        city.trim().lowercase(Locale.US).split(",").firstOrNull().orEmpty()

    private fun buildTravelSegments(
        routePoints: List<GeoPoint>,
        totalDistanceKm: Double,
        totalDurationHr: Double,
        pace: String,
    ): List<TravelSegment> {
        if (routePoints.size < 2) {
            return emptyList()
        }
        val legDistances = mutableListOf<Double>()
        var sum = 0.0
        for (i in 0 until routePoints.lastIndex) {
            val d = haversineKm(
                routePoints[i].lat,
                routePoints[i].lon,
                routePoints[i + 1].lat,
                routePoints[i + 1].lon,
            )
            legDistances += d
            sum += d
        }
        if (sum <= 0.0) {
            sum = legDistances.size.toDouble()
        }
        val segments = mutableListOf<TravelSegment>()
        for (i in 0 until routePoints.lastIndex) {
            val from = routePoints[i]
            val to = routePoints[i + 1]
            val ratio = legDistances[i] / sum
            val dist = maxOf(10.0, totalDistanceKm * ratio)
            val roadHr = maxOf(0.5, totalDurationHr * ratio)
            val optimal = segmentOptimalMode(dist, pace)
            val options = mutableListOf<TravelOption>()
            options += TravelOption(
                mode = "Road (Car)",
                durationText = durationText(roadHr),
                pickupPoint = "Start from ${from.name}",
                dropPoint = "Arrive at ${to.name}",
                notes = "Best for flexible stops and sightseeing.",
                isOptimal = optimal == "Road",
            )
            options += TravelOption(
                mode = "Train",
                durationText = durationText(roadHr * 0.9 + 0.7),
                pickupPoint = "${from.name} Junction",
                dropPoint = "${to.name} Junction",
                notes = "Comfortable for medium intercity legs.",
                isOptimal = optimal == "Train",
            )
            options += TravelOption(
                mode = "Bus",
                durationText = durationText(roadHr * 1.15),
                pickupPoint = "${from.name} Bus Stand",
                dropPoint = "${to.name} Bus Stand",
                notes = "Economical option.",
                isOptimal = optimal == "Bus",
            )
            if (dist >= 650) {
                options += TravelOption(
                    mode = "Flight",
                    durationText = durationText(maxOf(1.2, dist / 620.0 + 1.2)),
                    pickupPoint = "${from.name} Airport",
                    dropPoint = "${to.name} Airport",
                    notes = "Fastest for long segments, include transfer/check-in buffer.",
                    isOptimal = optimal == "Flight",
                )
            }
            segments += TravelSegment(
                fromCity = from.name,
                toCity = to.name,
                distanceKm = round1(dist),
                roadDurationText = durationText(roadHr),
                optimalMode = optimal,
                options = options,
            )
        }
        return segments
    }

    private fun annotateEnroutePoiEta(
        points: List<PoiPoint>,
        routePolyline: List<Pair<Double, Double>>,
        source: GeoPoint,
        destination: GeoPoint,
        totalDurationHr: Double,
    ): List<PoiPoint> {
        if (points.isEmpty()) {
            return points
        }
        val safeDurationMin = (totalDurationHr * 60.0).roundToInt().coerceAtLeast(30)
        val reducedPolyline = samplePolyline(routePolyline, samples = min(60, routePolyline.size.coerceAtLeast(2)))
        val indexedPolyline = reducedPolyline.mapIndexed { idx, point -> idx to point }
        val denom = (indexedPolyline.size - 1).coerceAtLeast(1).toDouble()
        return points.map { poi ->
            val dSrc = haversineKm(poi.lat, poi.lon, source.lat, source.lon)
            val dDst = haversineKm(poi.lat, poi.lon, destination.lat, destination.lon)
            val progress = if (indexedPolyline.size >= 2) {
                val nearestIdx = indexedPolyline.minByOrNull { (_, point) ->
                    haversineKm(poi.lat, poi.lon, point.first, point.second)
                }?.first ?: 0
                (nearestIdx.toDouble() / denom).coerceIn(0.0, 1.0)
            } else {
                val ratio = if (dSrc + dDst <= 0.1) 0.5 else dSrc / (dSrc + dDst)
                ratio.coerceIn(0.0, 1.0)
            }
            val etaMin = (safeDurationMin * progress).roundToInt().coerceIn(0, safeDurationMin)
            poi.copy(
                tags = poi.tags +
                    ("eta_min" to etaMin.toString()) +
                    ("route_progress" to String.format(Locale.US, "%.3f", progress)),
            )
        }
    }

    private fun filterEnroutePoints(
        points: List<PoiPoint>,
        source: GeoPoint,
        destination: GeoPoint,
        totalDistanceKm: Double,
    ): List<PoiPoint> {
        if (points.isEmpty()) {
            return points
        }
        val buffer = when {
            totalDistanceKm < 180 -> 10.0
            totalDistanceKm < 450 -> 18.0
            else -> 28.0
        }
        val minProgress = if (totalDistanceKm < 160) 0.05 else 0.08
        val maxProgress = if (totalDistanceKm < 160) 0.95 else 0.92
        val filtered = points.filter { poi ->
            val dSrc = haversineKm(poi.lat, poi.lon, source.lat, source.lon)
            val dDst = haversineKm(poi.lat, poi.lon, destination.lat, destination.lon)
            val progress = poi.tags["route_progress"]?.toDoubleOrNull()
            val isMidRoute = progress == null || progress in minProgress..maxProgress
            dSrc >= buffer && dDst >= buffer && isMidRoute
        }
        val fallback = points.filter { poi ->
            val dSrc = haversineKm(poi.lat, poi.lon, source.lat, source.lon)
            val dDst = haversineKm(poi.lat, poi.lon, destination.lat, destination.lon)
            val progress = poi.tags["route_progress"]?.toDoubleOrNull()
            val eta = poi.tags["eta_min"]?.toIntOrNull() ?: -1
            val etaSignal = eta > 10
            val progressSignal = progress == null || progress in 0.12..0.88
            dSrc >= 6.0 && dDst >= 6.0 && (etaSignal || progressSignal)
        }
        val base = when {
            filtered.isNotEmpty() -> filtered
            fallback.isNotEmpty() -> fallback
            else -> points.filter { poi ->
                val dSrc = haversineKm(poi.lat, poi.lon, source.lat, source.lon)
                val dDst = haversineKm(poi.lat, poi.lon, destination.lat, destination.lon)
                dSrc >= 4.0 && dDst >= 4.0
            }
        }
        return base
            .sortedBy { it.tags["eta_min"]?.toIntOrNull() ?: Int.MAX_VALUE }
            .distinctBy { "${it.name.lowercase(Locale.US)}|${it.area.lowercase(Locale.US)}" }
    }

    private fun enrichFoodStops(points: List<PoiPoint>): List<PoiPoint> {
        return points.map { poi ->
            val cuisine = poi.tags["cuisine"].orEmpty()
            val dishes = suggestDishes(cuisine)
            val menu = suggestMenu(cuisine)
            poi.copy(
                tags = poi.tags +
                    ("recommended_dishes" to dishes.joinToString(", ")) +
                    ("menu_highlights" to menu.joinToString(", ")),
            )
        }
    }

    private fun prepareHotelOptions(
        hotels: List<PoiPoint>,
        preferredStars: Int,
        cityPriority: List<String>,
        limit: Int,
    ): List<PoiPoint> {
        if (hotels.isEmpty()) return emptyList()
        val cityOrder = cityPriority.mapIndexed { idx, city -> normalizeCityKey(city) to idx }.toMap()
        val preferred = preferredStars.coerceIn(2, 5)
        return hotels.map { hotel ->
            val tags = hotel.tags.toMutableMap()
            val parsedStars = parseHotelStars(tags)
            val stars = (parsedStars ?: preferred).coerceIn(2, 5)
            tags["star_rating"] = stars.toString()
            tags["review_rating"] = tags["review_rating"]?.takeIf { it.isNotBlank() }
                ?: estimateHotelRating(hotel.name, stars)
            tags["nightly_fare_inr"] = (
                parseFareInr(tags)
                    ?: estimateHotelFareInr(hotel.name, stars)
                ).toString()
            tags["facilities"] = tags["facilities"]?.takeIf { it.isNotBlank() }
                ?: deriveHotelFacilities(tags, stars).joinToString(", ")
            tags["checkin"] = tags["checkin"]?.ifBlank { null }
                ?: tags["check_in"]?.ifBlank { null }
                ?: "14:00"
            tags["checkout"] = tags["checkout"]?.ifBlank { null }
                ?: tags["check_out"]?.ifBlank { null }
                ?: "11:00"
            normalizePhoneInTags(tags)?.let { phone -> tags["phone"] = phone }
            val city = tags["city"].orEmpty().ifBlank {
                if (hotel.area != "-") hotel.area else cityPriority.lastOrNull().orEmpty()
            }
            if (city.isNotBlank()) {
                tags["city"] = city
            }
            val website = tags["website"]?.takeIf { it.isNotBlank() }
                ?: tags["contact:website"]?.takeIf { it.isNotBlank() }
                ?: tags["url"]?.takeIf { it.isNotBlank() }
                ?: run {
                    val q = Uri.encode("${hotel.name} hotel ${city.ifBlank { hotel.area }}")
                    "https://www.google.com/search?q=$q"
                }
            tags["website"] = website
            tags["booking_url"] = "https://www.booking.com/searchresults.html?ss=${Uri.encode(hotel.name)}"
            hotel.copy(tags = tags)
        }.distinctBy { poi ->
            "${poi.name.trim().lowercase(Locale.US)}|${poi.area.trim().lowercase(Locale.US)}"
        }.sortedWith(
            compareByDescending<PoiPoint> { poi ->
                poiPhoneFromTags(poi.tags) != null
            }.then(
            compareBy<PoiPoint> { poi ->
                val city = poi.tags["city"].orEmpty()
                val rank = cityOrder[normalizeCityKey(city)] ?: Int.MAX_VALUE / 2
                rank
            }.thenBy { poi ->
                val stars = poi.tags["star_rating"]?.toIntOrNull() ?: preferred
                kotlin.math.abs(stars - preferred)
            }.thenBy { poi ->
                poi.tags["eta_min"]?.toIntOrNull() ?: Int.MAX_VALUE
            }),
        ).take(limit.coerceAtLeast(3))
    }

    private fun parseFareInr(tags: Map<String, String>): Int? {
        val candidates = listOf(
            tags["nightly_fare_inr"],
            tags["price"],
            tags["price:room"],
            tags["room_rate"],
            tags["tariff"],
            tags["price_range"],
        )
        candidates.forEach { raw ->
            val text = raw?.trim().orEmpty()
            if (text.isBlank()) return@forEach
            val numeric = Regex("\\d{3,6}").find(text)?.value?.toIntOrNull()
            if (numeric != null) {
                return numeric.coerceIn(1200, 35000)
            }
        }
        return null
    }

    private fun estimateHotelFareInr(name: String, stars: Int): Int {
        val base = when (stars.coerceIn(2, 5)) {
            2 -> 1800
            3 -> 2800
            4 -> 4800
            else -> 8200
        }
        val variance = abs(name.lowercase(Locale.US).hashCode() % 900)
        return (base + variance).coerceIn(1200, 35000)
    }

    private fun estimateHotelRating(name: String, stars: Int): String {
        val baseline = when (stars.coerceIn(2, 5)) {
            2 -> 3.8
            3 -> 4.1
            4 -> 4.3
            else -> 4.5
        }
        val offset = abs(name.lowercase(Locale.US).hashCode() % 5) / 10.0
        val rating = (baseline + offset).coerceAtMost(4.9)
        return String.format(Locale.US, "%.1f", rating)
    }

    private fun deriveHotelFacilities(tags: Map<String, String>, stars: Int): List<String> {
        val amenities = linkedSetOf<String>()
        val amenityBlob = (tags["amenity"].orEmpty() + "," + tags["facilities"].orEmpty())
            .lowercase(Locale.US)
        if ("wifi" in amenityBlob || "internet" in amenityBlob) amenities += "Wi-Fi"
        if ("parking" in amenityBlob) amenities += "Parking"
        if ("pool" in amenityBlob || "swim" in amenityBlob) amenities += "Pool"
        if ("gym" in amenityBlob || "fitness" in amenityBlob) amenities += "Gym"
        if ("spa" in amenityBlob) amenities += "Spa"
        if ("breakfast" in amenityBlob) amenities += "Breakfast"
        if ("ac" in amenityBlob || "air" in amenityBlob) amenities += "AC"
        if (amenities.isEmpty()) {
            amenities += "Wi-Fi"
            amenities += "AC"
            amenities += "Parking"
            amenities += "Breakfast"
            if (stars >= 4) amenities += "Gym"
            if (stars >= 5) amenities += "Pool"
        }
        return amenities.take(6)
    }

    private fun parseHotelStars(tags: Map<String, String>): Int? {
        val direct = tags["stars"]?.trim()?.toIntOrNull()
            ?: tags["hotel:stars"]?.trim()?.toIntOrNull()
            ?: tags["star_rating"]?.trim()?.toIntOrNull()
        if (direct != null) {
            return direct.coerceIn(1, 5)
        }
        val text = tags["name"].orEmpty().lowercase(Locale.US)
        return when {
            "five star" in text || "5 star" in text -> 5
            "four star" in text || "4 star" in text -> 4
            "three star" in text || "3 star" in text -> 3
            "two star" in text || "2 star" in text -> 2
            else -> null
        }
    }

    private fun suggestMenu(cuisine: String): List<String> {
        val c = cuisine.lowercase(Locale.US)
        return when {
            "south" in c -> listOf("Breakfast platter", "Dosa combo", "Filter coffee set")
            "north" in c -> listOf("Punjabi thali", "Tandoor platter", "Kulfi dessert")
            "biryani" in c -> listOf("Biryani pot", "Kebab sides", "Raita + salan")
            "seafood" in c -> listOf("Catch of the day", "Prawn special", "Coastal thali")
            else -> listOf("Local thali", "Chef special", "Seasonal dessert")
        }
    }

    private fun suggestDishes(cuisine: String): List<String> {
        val c = cuisine.lowercase(Locale.US)
        return when {
            "south" in c -> listOf("Masala dosa", "Bisi bele bath", "Filter coffee")
            "north" in c -> listOf("Paneer tikka", "Dal makhani", "Tandoori roti")
            "biryani" in c -> listOf("Chicken biryani", "Veg biryani", "Raita")
            "seafood" in c -> listOf("Fish fry", "Prawn curry", "Neer dosa")
            else -> listOf("Regional thali", "House special curry", "Local specialty")
        }
    }

    private fun recommendTripDays(durationHr: Double, viaCityCount: Int, pace: String, requestedViaDays: Int): Int {
        val baseRoadDays = when {
            durationHr < 3.5 -> 2
            durationHr < 6.5 -> 3
            durationHr < 9 -> 4
            else -> 5
        }
        val paceBoost = when (pace) {
            "relaxed" -> 1
            "cover_all" -> 2
            else -> 0
        }
        return (baseRoadDays + viaCityCount + paceBoost + maxOf(0, requestedViaDays)).coerceIn(2, 14)
    }

    private fun segmentOptimalMode(distanceKm: Double, pace: String): String {
        return when {
            distanceKm >= 700 -> "Flight"
            distanceKm in 240.0..700.0 && pace != "cover_all" -> "Train"
            distanceKm < 180 -> "Road"
            else -> "Road"
        }
    }

    private fun suggestTransport(distanceKm: Double, pace: String): String {
        return when {
            distanceKm < 250 -> "Car or train (comfortable and flexible)"
            distanceKm < 700 -> "Train for comfort, or car for flexible stops"
            pace == "cover_all" -> "Flight + local cab to maximize sightseeing time"
            else -> "Train or flight + local transport"
        }
    }

    private fun paceNotes(pace: String): List<String> {
        return when (pace) {
            "relaxed" -> listOf("Keep buffer time for rest and long meals.", "Prefer early return to hotel.")
            "cover_all" -> listOf("Start early to avoid crowds.", "Use pre-booked tickets where possible.")
            else -> listOf("Mix major attractions with light evening activities.")
        }
    }

    private fun samplePolyline(polyline: List<Pair<Double, Double>>, samples: Int): List<Pair<Double, Double>> {
        if (polyline.size <= 2) {
            return polyline
        }
        val safeSamples = samples.coerceAtLeast(2)
        val out = mutableListOf<Pair<Double, Double>>()
        out += polyline.first()
        val step = (polyline.size - 1).toDouble() / (safeSamples - 1).toDouble()
        for (i in 1 until safeSamples - 1) {
            val idx = min(polyline.lastIndex, (i * step).roundToInt())
            out += polyline[idx]
        }
        out += polyline.last()
        return out.distinct()
    }

    private fun durationText(hours: Double): String {
        val mins = (hours * 60).roundToInt().coerceAtLeast(1)
        val h = mins / 60
        val m = mins % 60
        return if (h <= 0) "${m}m" else "${h}h ${m}m"
    }

    private fun round1(value: Double): Double = kotlin.math.round(value * 10.0) / 10.0

    private fun cleanName(name: String?): String {
        val text = name?.trim().orEmpty()
        if (text.isEmpty()) {
            return "Nearby option"
        }
        if (text.lowercase(Locale.US).startsWith("unnamed")) {
            return "Nearby option"
        }
        return text
    }

    private fun poiCategory(tags: Map<String, String>): String {
        listOf("amenity", "shop", "tourism", "healthcare").forEach { key ->
            val value = tags[key]
            if (!value.isNullOrBlank()) {
                return value.replace("_", " ").replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
            }
        }
        return "Point of interest"
    }

    private fun poiArea(tags: Map<String, String>): String {
        val keys = listOf("addr:suburb", "addr:city", "addr:district", "addr:state", "addr:street")
        for (k in keys) {
            val value = tags[k]
            if (!value.isNullOrBlank()) {
                return value
            }
        }
        return "-"
    }

    private fun normalizePhoneInTags(tags: Map<String, String>): String? {
        val raw = listOf(
            tags["phone"],
            tags["contact:phone"],
            tags["mobile"],
            tags["contact:mobile"],
            tags["contact:telephone"],
        ).firstOrNull { !it.isNullOrBlank() } ?: return null
        val cleaned = raw.replace(Regex("[^0-9+\\-\\s]"), " ").replace(Regex("\\s+"), " ").trim()
        if (cleaned.isBlank()) {
            return null
        }
        val digitCount = cleaned.count { it.isDigit() }
        return if (digitCount >= 8) cleaned else null
    }

    private fun poiPhoneFromTags(tags: Map<String, String>): String? =
        normalizePhoneInTags(tags)

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
    }

    private fun fallbackGeoPoint(city: String): GeoPoint {
        val normalized = city.trim().lowercase(Locale.US)
        val known = knownCityCoords[normalized]
        if (known != null) {
            return GeoPoint(city.trim().ifBlank { "City" }, known.first, known.second)
        }
        val hash = abs(normalized.hashCode())
        val lat = (8.0 + (hash % 2500) / 100.0).coerceIn(6.0, 35.0)
        val lon = (68.0 + ((hash / 2500) % 2900) / 100.0).coerceIn(68.0, 97.0)
        return GeoPoint(city.trim().ifBlank { "City" }, lat, lon)
    }

    private fun buildDriveGuidance(durationHr: Double, avoidNightDriving: Boolean): DriveGuidance {
        val start = when {
            durationHr <= 3.5 -> "07:00"
            durationHr <= 6.5 -> "06:30"
            else -> "05:45"
        }
        return DriveGuidance(
            recommendedStartTime = start,
            avoidNightAfter = if (avoidNightDriving) "20:00" else "22:00",
        )
    }

    private fun extractJsonObject(raw: String): JSONObject? {
        val start = raw.indexOf('{')
        val end = raw.lastIndexOf('}')
        if (start < 0 || end <= start) {
            return null
        }
        return try {
            JSONObject(raw.substring(start, end + 1))
        } catch (_: Exception) {
            null
        }
    }

    private fun normalizeDay(day: Int, destination: String, raw: JSONObject?): DayPlan {
        return DayPlan(
            day = day,
            baseCity = raw?.optString("base_city")?.ifBlank { destination } ?: destination,
            morning = sanitizeList(raw?.optJSONArray("morning"), "Explore $destination highlights"),
            afternoon = sanitizeList(raw?.optJSONArray("afternoon"), "$destination local cuisine trail"),
            evening = sanitizeList(raw?.optJSONArray("evening"), "$destination evening leisure"),
            notes = sanitizeList(raw?.optJSONArray("notes"), "Keep traffic and rest buffer."),
        )
    }

    private fun sanitizeList(values: JSONArray?, fallback: String): List<String> {
        if (values == null || values.length() == 0) {
            return listOf(fallback)
        }
        val out = mutableListOf<String>()
        for (i in 0 until values.length()) {
            val item = values.optString(i).trim()
            if (item.isNotBlank() && !item.equals("unnamed", ignoreCase = true) && !item.startsWith("-", ignoreCase = true)) {
                out += item
            }
        }
        return if (out.isEmpty()) listOf(fallback) else out
    }

    private fun elapsedMs(startNs: Long): Long =
        ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)

    private fun ensureHttpUrl(candidate: String?, fallback: String): String {
        val clean = candidate?.trim().orEmpty()
        if (clean.startsWith("https://") || clean.startsWith("http://")) {
            return clean
        }
        return fallback
    }

    private fun isOllamaReachable(ollamaUrl: String): Boolean {
        val now = System.currentTimeMillis()
        val cached = ollamaReachabilityCache
        if (cached != null && cached.first == ollamaUrl && (now - cached.second.second) <= 45_000L) {
            return cached.second.first
        }
        val tagsUrl = runCatching {
            val parsed = Uri.parse(ollamaUrl)
            val basePath = parsed.path?.substringBefore("/api/generate") ?: ""
            parsed.buildUpon()
                .encodedPath((if (basePath.isBlank()) "" else basePath) + "/api/tags")
                .query(null)
                .build()
                .toString()
        }.getOrElse { ollamaUrl.replace("/api/generate", "/api/tags") }
        val reachable = runCatching {
            val req = Request.Builder()
                .url(tagsUrl)
                .header("User-Agent", userAgent)
                .get()
                .build()
            val probeClient = http.newBuilder()
                .callTimeout(650, TimeUnit.MILLISECONDS)
                .build()
            probeClient.newCall(req).execute().use { resp -> resp.isSuccessful }
        }.getOrDefault(false)
        ollamaReachabilityCache = ollamaUrl to (reachable to now)
        return reachable
    }

    private fun buildAffinityWrappedArgs(
        args: List<String>,
        runtimeTuning: RuntimeTuning,
    ): List<String> {
        val taskset = listOf("/system/bin/taskset", "/system/xbin/taskset").firstOrNull { File(it).exists() }
            ?: return args
        val rankedCpuIds = File("/sys/devices/system/cpu").listFiles()
            .orEmpty()
            .filter { it.name.matches(Regex("cpu[0-9]+")) }
            .mapNotNull { core ->
                val cpuId = core.name.removePrefix("cpu").toIntOrNull() ?: return@mapNotNull null
                val maxFreq = File(core, "cpufreq/cpuinfo_max_freq")
                    .takeIf { it.exists() }
                    ?.readText()
                    ?.trim()
                    ?.toLongOrNull()
                    ?: return@mapNotNull null
                cpuId to maxFreq
            }
            .sortedByDescending { it.second }
            .take(runtimeTuning.threads.coerceAtLeast(1))
            .map { it.first }
        if (rankedCpuIds.isEmpty()) return args
        val mask = rankedCpuIds.fold(0L) { acc, id -> acc or (1L shl id) }
        return if (mask == 0L) args else listOf(taskset, mask.toString(16)) + args
    }

    private fun buildLlmResponseCacheKey(
        backend: String,
        promptHash: String,
        modelRef: String,
    ): String = "$backend|$modelRef|$promptHash"

    private fun cachedLlmResult(cacheKey: String): LlmResult? {
        val cached = cacheGet(llmResponseCache, cacheKey) ?: return null
        val ttlMs = 10 * 60 * 1000L
        if ((System.currentTimeMillis() - cached.createdAtMs) > ttlMs) {
            synchronized(cacheLock) { llmResponseCache.remove(cacheKey) }
            return null
        }
        lastLlmMetrics = cached.metrics.copy(cacheHit = true)
        return cached.result
    }

    private fun cacheLlmResult(
        cacheKey: String,
        result: LlmResult,
        metrics: LlmExecutionMetrics,
    ) {
        cachePut(
            llmResponseCache,
            cacheKey,
            CachedLlmResponse(
                result = result,
                metrics = metrics,
                createdAtMs = System.currentTimeMillis(),
            ),
        )
    }

    private fun parseHttpUrlCsv(candidateCsv: String?, fallbackCsv: String): List<String> {
        val candidate = candidateCsv?.trim().orEmpty().ifBlank { fallbackCsv }
        val urls = candidate.split(",")
            .map { it.trim() }
            .filter { it.startsWith("https://") || it.startsWith("http://") }
            .distinct()
        return if (urls.isEmpty()) {
            fallbackCsv.split(",")
                .map { it.trim() }
                .filter { it.startsWith("https://") || it.startsWith("http://") }
                .distinct()
        } else {
            urls
        }
    }

    private fun buildPlanCacheKey(
        request: TripRequest,
        sourceCity: String,
        destinationCity: String,
        nominatimUrl: String,
        osrmUrl: String,
        overpassEndpoints: List<String>,
        ollamaUrl: String,
        llamaModel: String,
        loraModel: String,
        llamaCppBinPath: String,
        llamaCppGpuLayers: Int,
        llamaCppThreads: Int,
        ollamaNumCtx: Int,
        ollamaNumKeep: Int,
        onDeviceModelFile: String,
    ): String {
        val via = request.viaStops.joinToString("|") { "${it.city.trim().lowercase(Locale.US)}:${it.days}" }
        val interests = request.interests.map { it.trim().lowercase(Locale.US) }.filter { it.isNotBlank() }.sorted().joinToString(",")
        return buildString {
            append("v10|")
            append(sourceCity.lowercase(Locale.US))
            append("|")
            append(destinationCity.lowercase(Locale.US))
            append("|")
            append(via)
            append("|")
            append(request.startDate)
            append("|")
            append(request.days)
            append("|trav=")
            append(request.travelers)
            append("|hotel=")
            append(request.preferredHotelStars)
            append("|")
            append(request.pace.lowercase(Locale.US))
            append("|")
            append(interests)
            append("|opt=")
            append(request.optimizeWaypoints)
            append("|night=")
            append(request.avoidNightDriving)
            append("|geo=")
            append(nominatimUrl.lowercase(Locale.US))
            append("|osrm=")
            append(osrmUrl.lowercase(Locale.US))
            append("|op=")
            append(overpassEndpoints.joinToString(",") { it.lowercase(Locale.US) })
            append("|ollama=")
            append(ollamaUrl.lowercase(Locale.US))
            append("|model=")
            append(llamaModel.lowercase(Locale.US))
            append("|lora=")
            append(loraModel.lowercase(Locale.US))
            append("|llcpp=")
            append(llamaCppBinPath.lowercase(Locale.US))
            append("|ngl=")
            append(llamaCppGpuLayers)
            append("|th=")
            append(llamaCppThreads)
            append("|ctx=")
            append(ollamaNumCtx)
            append("|keep=")
            append(ollamaNumKeep)
            append("|od=")
            append(onDeviceModelFile.lowercase(Locale.US))
        }
    }

    private fun round4(value: Double): Double = kotlin.math.round(value * 10_000.0) / 10_000.0

    private fun <T> linkedMapLru(maxEntries: Int): LinkedHashMap<String, T> =
        object : LinkedHashMap<String, T>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, T>?): Boolean {
                return size > maxEntries
            }
        }

    private fun <T> cacheGet(cache: LinkedHashMap<String, T>, key: String): T? =
        synchronized(cacheLock) { cache[key] }

    private fun <T> cachePut(cache: LinkedHashMap<String, T>, key: String, value: T) {
        synchronized(cacheLock) {
            cache[key] = value
        }
    }

    private data class GeoBundle(
        val source: GeoPoint,
        val destination: GeoPoint,
        val viaPoints: List<GeoPoint>,
    )

    private data class PoiBundle(
        val destinationSpots: List<PoiPoint>,
        val hotels: List<PoiPoint>,
        val foodStopsRaw: List<PoiPoint>,
        val hospitalsRaw: List<PoiPoint>,
        val repairsRaw: List<PoiPoint>,
        val fuelRaw: List<PoiPoint>,
    )

    private data class RoutePayload(
        val distanceKm: Double,
        val durationHr: Double,
        val polyline: List<Pair<Double, Double>>,
    )

    private data class DriveGuidance(
        val recommendedStartTime: String,
        val avoidNightAfter: String,
    )

    private data class WeatherProfile(
        val summary: String,
        val temperatureC: Int,
        val rainfallMm: Int,
    )

    private data class ParsedLlmDayPlan(
        val dayPlan: List<DayPlan>,
        val dayFactIds: Map<Int, List<String>>,
    )

    private data class LlmResult(
        val dayPlan: List<DayPlan>?,
        val modelName: String?,
        val dayFactIds: Map<Int, List<String>> = emptyMap(),
    )

    private data class LlmRawResponse(
        val text: String,
        val metrics: LlmExecutionMetrics,
    )

    private data class CachedLlmResponse(
        val result: LlmResult,
        val metrics: LlmExecutionMetrics,
        val createdAtMs: Long,
    )
}
