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
import com.tararumpum.mobile.model.AgendaItem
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
    private val enableLoraStylePass: Boolean = false,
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
    private val mealSelectionCache = linkedMapLru<List<PoiPoint>>(256)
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
            offlinePoiIndex.preloadForHints(
                cityHints = (listOf(source.name, destination.name) + viaPoints.map { it.name }),
                stateHints = retrievalStateHintsFromCities(listOf(source.name, destination.name) + viaPoints.map { it.name }),
                tagHints = request.interests,
                maxPacks = 14,
            )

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
                val attractionSelectors = attractionResearchSelectors(request.interests)
                val hotelSelectors = hotelResearchSelectors()
                val foodSelectors = restaurantResearchSelectors()
                val spotsDeferred = async {
                    val cityQueries = routePoints.distinctBy { normalizeCityKey(it.name) }.map { city ->
                        async {
                            val cityLimit = if (normalizeCityKey(city.name) == normalizeCityKey(destination.name)) {
                                destinationSpotsLimit
                            } else {
                                maxOf(5, destinationSpotsLimit / 2)
                            }
                            queryCityPoisDeep(
                                lat = city.lat,
                                lon = city.lon,
                                selectors = attractionSelectors,
                                radiusM = 11000,
                                limit = cityLimit,
                                overpassEndpoints = overpassEndpoints,
                                querySpec = retrievalSpec,
                                cityHint = city.name,
                            ).map { poi ->
                                val area = if (poi.area == "-") city.name else poi.area
                                poi.copy(
                                    area = area,
                                    tags = poi.tags + ("city" to city.name),
                                )
                            }
                        }
                    }
                    mergeSemanticPoiLists(cityQueries.awaitAll().flatten(), destinationSpotsLimit * 3)
                }
                val hotelsDeferred = async {
                    val cityQueries = routePoints.distinctBy { normalizeCityKey(it.name) }.map { city ->
                        async {
                            val base = queryCityPoisDeep(
                                lat = city.lat,
                                lon = city.lon,
                                selectors = hotelSelectors,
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
                    val routeFood = queryPoisAlongRouteDeep(
                        polyline = route.polyline,
                        selectors = foodSelectors,
                        radiusM = 2800,
                        routeSamples = routeSamples,
                        limit = restaurantLimit,
                        overpassEndpoints = overpassEndpoints,
                        querySpec = retrievalSpec,
                    )
                    val cityFoodQueries = routePoints.distinctBy { normalizeCityKey(it.name) }.map { city ->
                        async {
                            queryCityPoisDeep(
                                lat = city.lat,
                                lon = city.lon,
                                selectors = foodSelectors,
                                radiusM = 8500,
                                limit = maxOf(4, restaurantLimit / 2),
                                overpassEndpoints = overpassEndpoints,
                                querySpec = retrievalSpec,
                                cityHint = city.name,
                            ).map { poi ->
                                val area = if (poi.area == "-") city.name else poi.area
                                poi.copy(
                                    area = area,
                                    tags = poi.tags + ("city" to city.name),
                                )
                            }
                        }
                    }
                    mergeSemanticPoiLists(routeFood + cityFoodQueries.awaitAll().flatten(), restaurantLimit * 2)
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

            val tripCityKeys = routePoints.map { normalizeCityKey(it.name) }.filter { it.isNotBlank() }.toSet()
            fun belongsToTripCity(poi: PoiPoint): Boolean {
                val poiCity = normalizeCityKey(poi.tags["city"].orEmpty())
                val areaKey = normalizeCityKey(poi.area)
                val nameKey = normalizeCityKey(poi.name)
                return tripCityKeys.any { cityKey ->
                    poiCity == cityKey || areaKey.contains(cityKey) || nameKey.contains(cityKey)
                }
            }
            val enrichedRestaurants = enrichFoodStops(foodStops)
            val restaurants = mergePoiLists(
                primary = enrichedRestaurants.filter(::belongsToTripCity),
                secondary = filterEnroutePoints(enrichedRestaurants, source, destination, route.distanceKm),
                limit = 48,
            )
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
            val llmStartNs = System.nanoTime()
            emitStage(
                PlannerStage.FinalizingItinerary,
                progress = 0.9f,
                forceVisible = usedOnlineFallbackInRequest || ragGrounding.requiresLiveLookup,
            )
            val groundedDeterministicPlan = applyGroundedNotes(
                rows = deterministic,
                fallbackRows = deterministic,
                ragGrounding = ragGrounding,
                selectedFactIdsByDay = emptyMap(),
            )
            val styleResult = if (enableLoraStylePass) {
                val ollamaReachable = isOllamaReachable(ollamaUrl)
                if (ollamaReachable) {
                    withTimeoutOrNull(adaptiveProfile.llmFallbackTimeoutMs) {
                        rewriteNotesWithLoraStyle(
                            rows = groundedDeterministicPlan,
                            ollamaUrl = ollamaUrl,
                            loraModel = loraModel,
                            ollamaNumCtx = tunedOllamaNumCtx,
                            ollamaNumKeep = tunedOllamaNumKeep,
                            lowPowerMode = lowPowerMode,
                            fallbackHint = if (installedOnDeviceModelPath == null && onDeviceModelUrl.isNotBlank()) {
                                "offline-model-not-installed"
                            } else {
                                null
                            },
                        )
                    } ?: (groundedDeterministicPlan to false)
                } else {
                    groundedDeterministicPlan to false
                }
            } else {
                groundedDeterministicPlan to false
            }
            llmMs = elapsedMs(llmStartNs)

            val plannerModel = if (styleResult.second) {
                "${loraModel.ifBlank { "lora-style" }} (style-only)"
            } else {
                "deterministic"
            }
            val groundedBaseDayPlan = applyGroundedNotes(
                rows = styleResult.first,
                fallbackRows = deterministic,
                ragGrounding = ragGrounding,
                selectedFactIdsByDay = emptyMap(),
            )
            val userBaseDayPlan = coerceDayPlan(groundedBaseDayPlan, selectedDays, destination.name, pace)
            val recommendedBaseDayPlan = coerceDayPlan(groundedBaseDayPlan, recommendedDays, destination.name, pace)
            val userMealReadyPlan = injectMealAndStayAgenda(
                rows = userBaseDayPlan,
                touristSpots = destinationSpots,
                restaurants = restaurants,
                hotels = hotels,
                travelSegments = preliminaryTravelSegments,
                sourceCity = source.name,
                destinationCity = destination.name,
                cityCoordinates = cityCoords,
                journeyStartTime = driveGuidance.recommendedStartTime,
                firstLegDurationHr = route.durationHr,
                requestScopeId = mealScopeId(request, source.name, destination.name),
            )
            val recommendedMealReadyPlan = injectMealAndStayAgenda(
                rows = recommendedBaseDayPlan,
                touristSpots = destinationSpots,
                restaurants = restaurants,
                hotels = hotels,
                travelSegments = preliminaryTravelSegments,
                sourceCity = source.name,
                destinationCity = destination.name,
                cityCoordinates = cityCoords,
                journeyStartTime = driveGuidance.recommendedStartTime,
                firstLegDurationHr = route.durationHr,
                requestScopeId = "${mealScopeId(request, source.name, destination.name)}|recommended",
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

            val selectedRouteStops = extractValidatedRouteStops(
                rows = userDayPlan,
                restaurants = restaurants,
                hospitals = hospitals,
                repairs = repairs,
                fuel = fuel,
                hotels = hotels,
                touristSpots = destinationSpots,
            )
            val displayRoute = if (route.geometryReliable && selectedRouteStops.isNotEmpty()) {
                val rerouted = rerouteThroughSelectedStops(
                    baseRoute = route,
                    source = source,
                    viaPoints = viaPoints,
                    destination = destination,
                    selectedStops = selectedRouteStops,
                    osrmUrl = osrmUrl,
                )
                if (rerouted.geometryReliable) rerouted else route
            } else {
                route
            }

            val travelSegments = preliminaryTravelSegments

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
                routePolyline = displayRoute.polyline,
                routeGeometryReliable = displayRoute.geometryReliable,
                userDayPlan = userDayPlan,
                recommendedDayPlan = recommendedDayPlan,
                travelSegments = travelSegments,
                restaurants = restaurants.take(24),
                hospitals = hospitals.take(5),
                repairShops = repairs.take(5),
                fuelStations = fuel.take(5),
                hotels = hotels.take(12),
                touristSpots = destinationSpots.take(8),
                selectedRouteStops = selectedRouteStops.take(8),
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
                RoutePayload(
                    distanceKm = distanceKm,
                    durationHr = durationHr,
                    polyline = polyline,
                    geometryReliable = polyline.size >= 2,
                )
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
                geometryReliable = false,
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

    private suspend fun queryCityPoisDeep(
        lat: Double,
        lon: Double,
        selectors: List<String>,
        radiusM: Int,
        limit: Int,
        overpassEndpoints: List<String>,
        querySpec: QuerySpec,
        cityHint: String,
    ): List<PoiPoint> = coroutineScope {
        if (selectors.isEmpty()) return@coroutineScope emptyList()
        val perSelectorLimit = maxOf(4, (limit / selectors.size.coerceAtLeast(1)) + 3)
        val batches = selectors.distinct().map { selector ->
            async {
                queryCityPois(
                    lat = lat,
                    lon = lon,
                    selector = selector,
                    radiusM = radiusM,
                    limit = perSelectorLimit,
                    overpassEndpoints = overpassEndpoints,
                    querySpec = querySpec,
                    cityHint = cityHint,
                )
            }
        }.awaitAll().flatten()
        mergeSemanticPoiLists(batches, limit)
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

    private suspend fun queryPoisAlongRouteDeep(
        polyline: List<Pair<Double, Double>>,
        selectors: List<String>,
        radiusM: Int,
        routeSamples: Int,
        limit: Int,
        overpassEndpoints: List<String>,
        querySpec: QuerySpec,
    ): List<PoiPoint> = coroutineScope {
        if (selectors.isEmpty()) return@coroutineScope emptyList()
        val perSelectorLimit = maxOf(4, (limit / selectors.size.coerceAtLeast(1)) + 3)
        val batches = selectors.distinct().map { selector ->
            async {
                queryPoisAlongRoute(
                    polyline = polyline,
                    selector = selector,
                    radiusM = radiusM,
                    routeSamples = routeSamples,
                    limit = perSelectorLimit,
                    overpassEndpoints = overpassEndpoints,
                    querySpec = querySpec,
                )
            }
        }.awaitAll().flatten()
        mergeSemanticPoiLists(batches, limit)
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
                mealType = querySpec.mealIntent.name.lowercase(Locale.US).takeIf { it != "any" },
                tripPhase = querySpec.tripPhase.name.lowercase(Locale.US),
                destinationKey = querySpec.destinationCity.takeIf { it.isNotBlank() },
                requestScopeId = "${querySpec.intent.name.lowercase(Locale.US)}|${normalizeCityKey(cityHint)}",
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
                        mealType = querySpec.mealIntent.name.lowercase(Locale.US).takeIf { it != "any" },
                        tripPhase = TripPhase.EN_ROUTE.name.lowercase(Locale.US),
                        destinationKey = querySpec.destinationCity.takeIf { it.isNotBlank() },
                        requestScopeId = "${querySpec.intent.name.lowercase(Locale.US)}|route",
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
            querySpec.interests.take(3).forEach { interest ->
                addAll(interestResearchTerms(interest))
            }
        }.map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" ")
    }

    private fun interestResearchTerms(interest: String): List<String> {
        return when (interest.trim().lowercase(Locale.US)) {
            "heritage" -> listOf("fort", "palace", "museum", "monument", "market")
            "nature" -> listOf("waterfall", "hill", "viewpoint", "park", "garden", "wildlife")
            "food" -> listOf("restaurant", "cafe", "bakery", "breakfast", "lunch", "dinner")
            "pilgrimage", "temples" -> listOf("temple", "shrine", "pilgrimage", "darshan")
            "family" -> listOf("park", "museum", "zoo", "garden")
            "beaches" -> listOf("beach", "shore", "sunset")
            "mountain", "snow" -> listOf("hill", "peak", "viewpoint")
            "explore" -> listOf("market", "trail", "craft", "viewpoint", "offbeat")
            else -> emptyList()
        }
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

    private fun attractionResearchSelectors(interests: List<String>): List<String> {
        val normalized = interests.map { it.trim().lowercase(Locale.US) }
        return buildList {
            add("\"tourism\"~\"attraction|museum|viewpoint|theme_park|zoo|gallery\"")
            add("\"historic\"~\".*\"")
            add("\"leisure\"~\"park|garden\"")
            if (normalized.any { it.contains("temple") || it.contains("pilgrim") || it.contains("spiritual") || it.contains("heritage") }) {
                add("\"amenity\"=\"place_of_worship\"")
            }
            if (normalized.any { it.contains("nature") || it.contains("water") || it.contains("hill") || it.contains("beach") || it.contains("wildlife") }) {
                add("\"natural\"~\"waterfall|peak|beach|cliff\"")
            }
            if (normalized.any { it.contains("food") || it.contains("shopping") || it.contains("market") || it.contains("explore") }) {
                add("\"amenity\"=\"marketplace\"")
            }
        }.distinct()
    }

    private fun hotelResearchSelectors(): List<String> = listOf(
        "\"tourism\"~\"hotel|guest_house|hostel|motel|resort|apartment\"",
        "\"tourism\"~\"camp_site|chalet\"",
    )

    private fun restaurantResearchSelectors(): List<String> = listOf(
        "\"amenity\"~\"restaurant|cafe|fast_food|food_court\"",
        "\"shop\"=\"bakery\"",
    )

    private fun mergeSemanticPoiLists(items: List<PoiPoint>, limit: Int): List<PoiPoint> {
        if (items.isEmpty() || limit <= 0) return emptyList()
        val out = mutableListOf<PoiPoint>()
        items.forEach { poi ->
            val normalizedName = normalizeCityKey(poi.name)
            val normalizedArea = normalizeCityKey(poi.area)
            val existingIndex = out.indexOfFirst { existing ->
                existing.category.equals(poi.category, ignoreCase = true) &&
                    normalizeCityKey(existing.name) == normalizedName &&
                    (
                        normalizeCityKey(existing.area) == normalizedArea ||
                            haversineKm(existing.lat, existing.lon, poi.lat, poi.lon) <= 0.25
                        )
            }
            if (existingIndex == -1) {
                out += poi
            } else {
                val existing = out[existingIndex]
                val chosen = if (poi.tags.size > existing.tags.size) poi else existing
                out[existingIndex] = chosen.copy(
                    tags = existing.tags + poi.tags,
                )
            }
        }
        return out.take(limit)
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
        touristSpots: List<PoiPoint>,
        restaurants: List<PoiPoint>,
        hotels: List<PoiPoint>,
        travelSegments: List<TravelSegment>,
        sourceCity: String,
        destinationCity: String,
        cityCoordinates: Map<String, Pair<Double, Double>> = emptyMap(),
        journeyStartTime: String = "07:00",
        firstLegDurationHr: Double = 3.0,
        requestScopeId: String = "",
    ): List<DayPlan> {
        if (rows.isEmpty()) return rows
        val defaultDepartureMin = parseClockMinutes(journeyStartTime, 7 * 60).coerceIn(5 * 60, 11 * 60)
        val totalDays = rows.size.coerceAtLeast(1)
        val stopCityKeysGlobal = rows.map { normalizeCityKey(it.baseCity) }
            .filter { key ->
                key.isNotBlank() &&
                    key != normalizeCityKey(sourceCity) &&
                    key != normalizeCityKey(destinationCity)
            }
            .toSet()
        val usedSightseeingByCity = mutableMapOf<String, LinkedHashSet<String>>()
        return rows.mapIndexed { index, day ->
            val progress = if (totalDays <= 1) 0.5 else index.toDouble() / (totalDays - 1).toDouble()
            val previousCity = if (index == 0) sourceCity else rows[index - 1].baseCity
            val cityChanged = !previousCity.equals(day.baseCity, ignoreCase = true)
            val cityKey = normalizeCityKey(day.baseCity)
            val sourceKey = normalizeCityKey(sourceCity)
            val previousCityKey = normalizeCityKey(previousCity)
            val destinationKey = normalizeCityKey(destinationCity)
            val stopCityKeys = stopCityKeysGlobal + cityKey
            val previousCityCoord = lookupCityCoord(previousCity, cityCoordinates)
            val currentCityCoord = lookupCityCoord(day.baseCity, cityCoordinates)
            val usedSightseeing = usedSightseeingByCity.getOrPut(cityKey.ifBlank { normalizeCityKey(destinationCity) }) { linkedSetOf() }
            val dayStartMin = if (cityChanged) {
                if (index == 0) defaultDepartureMin else 7 * 60 + 30
            } else {
                8 * 60
            }
            val segment = if (cityChanged) {
                findTravelSegment(
                    travelSegments = travelSegments,
                    fromCity = previousCity,
                    toCity = day.baseCity,
                    fallbackMinutes = if (index == 0) (firstLegDurationHr * 60.0).roundToInt() else null,
                )
            } else {
                null
            }
            val travelMinutes = segment?.travelMinutes ?: 0
            val cityHotels = selectHotelsForCity(day.baseCity, hotels)
            val hotelOptions = cityHotels.take(3).ifEmpty { hotels.take(3) }
            val primaryHotel = hotelOptions.firstOrNull()
            val checkInMin = parseClockMinutes(primaryHotel?.tags?.get("checkin"), 14 * 60)
            val checkOutMin = parseClockMinutes(primaryHotel?.tags?.get("checkout"), 11 * 60)
            val hotelSummary = hotelOptions.takeIf { it.isNotEmpty() }?.joinToString(" | ") { hotel ->
                val stars = hotel.tags["star_rating"]?.let { "$it★" } ?: ""
                val fare = hotel.tags["nightly_fare_inr"]?.takeIf { it.isNotBlank() }?.let { "INR $it" } ?: "rate on request"
                listOf(hotel.name, stars, fare).filter { it.isNotBlank() }.joinToString(" • ")
            } ?: "Use the hotel shortlist in stays"
            val citySightseeingPois = selectClusteredCityPoisForRetrieval(
                city = day.baseCity,
                points = curatedPoisForRetrieval(touristSpots),
                limit = 12,
            )
            val citySightseeingSeeds = citySightseeingPois.map { it.name.trim() }.filter { it.isNotBlank() }
            val sightseeingSeeds = (citySightseeingSeeds + buildSightseeingSeeds(day, destinationCity)).distinct()
            val activeSightseeingSeeds = run {
                val normalizedDistinct = sightseeingSeeds.distinctBy { normalizeActivityKey(cleanAgendaActivity(it, day.baseCity)) }
                val fresh = normalizedDistinct.filter { seed ->
                    val key = normalizeActivityKey(cleanAgendaActivity(seed, day.baseCity))
                    key.isNotBlank() && !usedSightseeing.contains(key)
                }
                if (fresh.isNotEmpty()) {
                    fresh
                } else {
                    if (normalizedDistinct.isNotEmpty()) {
                        usedSightseeing.clear()
                    }
                    normalizedDistinct
                }
            }
            val suggestions = mutableListOf<String>()
            val events = mutableListOf<AgendaEvent>()
            var cursorMin = dayStartMin

            fun addEvent(
                kind: AgendaEventKind,
                startMin: Int,
                durationMin: Int,
                title: String,
                detail: String,
                slotHint: DaySlot? = null,
                sortOrder: Int = events.size,
                poi: PoiPoint? = null,
                routeStop: Boolean = false,
                geoValidated: Boolean = poi != null,
            ) {
                val safeStart = maxOf(cursorMin, startMin)
                val safeDuration = durationMin.coerceAtLeast(15)
                events += AgendaEvent(
                    kind = kind,
                    startMin = safeStart,
                    endMin = safeStart + safeDuration,
                    title = title,
                    detail = detail,
                    slotHint = slotHint,
                    sortOrder = sortOrder,
                    poi = poi,
                    routeStop = routeStop,
                    geoValidated = geoValidated,
                )
                cursorMin = safeStart + safeDuration
            }

            fun addMeal(
                meal: String,
                startMin: Int,
                durationMin: Int,
                options: List<PoiPoint>,
                fallbackContext: String,
                slotHint: DaySlot,
            ): Boolean {
                val label = meal.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
                val validOptions = options.filter { it.name.isNotBlank() }
                if (validOptions.isEmpty()) {
                    suggestions += "Adjustment suggested: no verified $meal stop fit the timing near $fallbackContext."
                    return false
                }
                val primary = validOptions.first()
                val optionNames = validOptions.take(2).map { it.name.trim() }.filter { it.isNotBlank() }
                addEvent(
                    kind = AgendaEventKind.Meal,
                    startMin = startMin,
                    durationMin = durationMin,
                    title = label,
                    detail = optionNames.joinToString(" • "),
                    slotHint = slotHint,
                    poi = primary,
                    routeStop = primary.tags["route_progress"]?.toDoubleOrNull()?.let { it in 0.08..0.92 } ?: false,
                )
                return true
            }

            fun cityMatches(poi: PoiPoint, key: String): Boolean {
                if (key.isBlank()) return false
                val poiCity = normalizeCityKey(poi.tags["city"].orEmpty())
                val areaKey = normalizeCityKey(poi.area)
                val nameKey = normalizeCityKey(poi.name)
                return poiCity == key || areaKey.contains(key) || nameKey.contains(key)
            }

            fun mealSlotCandidates(
                meal: String,
                tripPhase: TripPhase,
                anchorCity: String,
                anchorLat: Double? = null,
                anchorLon: Double? = null,
                anchorProgress: Double? = null,
                routeWindow: ClosedFloatingPointRange<Double>? = null,
                excludedCities: Set<String> = emptySet(),
                enrouteOnly: Boolean = false,
            ): List<PoiPoint> {
                val anchorCityKey = normalizeCityKey(anchorCity)
                val excludedKeys = excludedCities.map(::normalizeCityKey).filter { it.isNotBlank() }.toSet()
                val base = restaurants
                    .filter { poi ->
                        val clean = poi.name.trim()
                        clean.isNotBlank() &&
                            !clean.equals("Nearby option", ignoreCase = true) &&
                            !clean.lowercase(Locale.US).startsWith("local ")
                    }
                    .filterNot { poi -> excludedKeys.any { blocked -> cityMatches(poi, blocked) } }

                val scoped = when (tripPhase) {
                    TripPhase.PRE_DEPARTURE -> {
                        base.filter { poi ->
                            cityMatches(poi, previousCityKey) ||
                                cityMatches(poi, cityKey) ||
                                cityMatches(poi, normalizeCityKey(anchorCity))
                        }
                    }
                    TripPhase.EN_ROUTE -> {
                        val byProgress = base.filter { poi ->
                            val routeProgress = poi.tags["route_progress"]?.toDoubleOrNull()
                            val routeDistance = poi.tags["distance_from_route_km"]?.toDoubleOrNull()
                            val inCorridor = routeProgress != null || (routeDistance != null && routeDistance <= 5.5)
                            val inWindow = when {
                                routeProgress == null -> true
                                routeWindow != null -> routeProgress in routeWindow
                                anchorProgress != null -> routeProgress in (anchorProgress - 0.2).coerceAtLeast(0.05)..(anchorProgress + 0.2).coerceAtMost(0.95)
                                else -> routeProgress in 0.08..0.92
                            }
                            val aheadEnough = when {
                                routeProgress == null || anchorProgress == null -> true
                                else -> routeProgress >= (anchorProgress - 0.18)
                            }
                            val sourceLeak = cityMatches(poi, previousCityKey) || cityMatches(poi, sourceKey)
                            val destinationTooEarly = anchorProgress != null &&
                                anchorProgress < 0.82 &&
                                cityMatches(poi, normalizeCityKey(anchorCity)) &&
                                cityMatches(poi, destinationKey)
                            inCorridor && inWindow && aheadEnough && !sourceLeak && !destinationTooEarly
                        }
                        if (byProgress.isNotEmpty()) {
                            byProgress
                        } else if (enrouteOnly) {
                            emptyList()
                        } else {
                            base.filterNot { poi ->
                                cityMatches(poi, previousCityKey) || cityMatches(poi, sourceKey)
                            }
                        }
                    }
                    TripPhase.ARRIVED_DESTINATION, TripPhase.LOCAL_EXPLORATION -> {
                        val local = base.filter { poi ->
                            cityMatches(poi, cityKey) ||
                                cityMatches(poi, destinationKey) ||
                                cityMatches(poi, anchorCityKey) ||
                                stopCityKeys.any { stopKey -> cityMatches(poi, stopKey) && !cityMatches(poi, previousCityKey) }
                        }
                        if (local.isNotEmpty()) local else emptyList()
                    }
                }

                val sorted = scoped
                    .map { poi ->
                        val dist = if (anchorLat != null && anchorLon != null) {
                            haversineKm(anchorLat, anchorLon, poi.lat, poi.lon)
                        } else {
                            poi.tags["distance_from_route_km"]?.toDoubleOrNull() ?: 999.0
                        }
                        val progressPenalty = if (anchorProgress != null) {
                            val routeProgress = poi.tags["route_progress"]?.toDoubleOrNull()
                            if (routeProgress == null) 0.3 else kotlin.math.abs(routeProgress - anchorProgress).coerceAtMost(1.0)
                        } else {
                            0.2
                        }
                        Triple(poi, dist, progressPenalty)
                    }
                    .sortedWith(
                        compareBy<Triple<PoiPoint, Double, Double>> { it.second }
                            .thenBy { it.third }
                            .thenByDescending { it.first.tags["source_quality"].orEmpty() == "overpass-live" },
                    )
                    .map { it.first }
                    .distinctBy { "${it.name.lowercase(Locale.US)}|${normalizeCityKey(it.area)}" }

                val minCandidates = when (meal.lowercase(Locale.US)) {
                    "breakfast", "lunch", "dinner" -> 3
                    else -> 2
                }
                return if (sorted.isEmpty()) {
                    emptyList()
                } else {
                    sorted.take(maxOf(minCandidates, 10))
                }
            }

            fun scheduleSightseeing(
                targetStartMin: Int,
                latestEndMin: Int,
                durationMin: Int,
                seed: String,
                slot: String,
                slotHint: DaySlot,
            ): Boolean {
                val cleaned = cleanAgendaActivity(seed, day.baseCity)
                val dedupeKey = normalizeActivityKey(cleaned)
                val plannedStart = maxOf(cursorMin, targetStartMin)
                if (cleaned.isBlank()) return false
                if (dedupeKey.isBlank()) return false
                if (!usedSightseeing.add(dedupeKey)) return false
                if (plannedStart + durationMin > latestEndMin) {
                    suggestions += "Adjustment suggested: move $cleaned to the next day."
                    usedSightseeing.remove(dedupeKey)
                    return false
                }
                val hint = timeSensitivityHint(cleaned, slot = slot)
                val matchedPoi = matchSightseeingPoi(
                    city = day.baseCity,
                    activity = cleaned,
                    priorityCandidates = citySightseeingPois,
                    touristSpots = touristSpots,
                )
                addEvent(
                    kind = AgendaEventKind.Sightseeing,
                    startMin = plannedStart,
                    durationMin = durationMin,
                    title = cleaned,
                    detail = hint.removePrefix(" ").removeSurrounding("(", ")").ifBlank { "Planned visit" },
                    slotHint = slotHint,
                    poi = matchedPoi,
                )
                return true
            }

            if (cityChanged) {
                if (travelMinutes > 0) {
                    data class EnrouteMealSlot(
                        val meal: String,
                        val progress: Double,
                        val targetStartMin: Int,
                        val durationMin: Int,
                        val slotHint: DaySlot,
                    )
                    val enrouteSlots = mutableListOf<EnrouteMealSlot>()
                    if (shouldScheduleEnrouteBreakfast(dayStartMin, travelMinutes)) {
                        val breakfastProgress = ((8 * 60 - dayStartMin).toDouble() / travelMinutes.toDouble())
                            .coerceIn(0.18, 0.52)
                        enrouteSlots += EnrouteMealSlot(
                            meal = "breakfast",
                            progress = breakfastProgress,
                            targetStartMin = 8 * 60,
                            durationMin = 45,
                            slotHint = DaySlot.Morning,
                        )
                    }
                    if (shouldScheduleEnrouteLunch(dayStartMin, travelMinutes)) {
                        val minAfterPrevious = (enrouteSlots.maxOfOrNull { it.progress } ?: 0.0) + 0.14
                        val estimatedLunchProgress = ((13 * 60 - dayStartMin).toDouble() / travelMinutes.toDouble())
                            .coerceIn(0.35, 0.82)
                        val lunchProgress = estimatedLunchProgress.coerceAtLeast(minAfterPrevious).coerceAtMost(0.85)
                        if (lunchProgress in 0.36..0.86) {
                            enrouteSlots += EnrouteMealSlot(
                                meal = "lunch",
                                progress = lunchProgress,
                                targetStartMin = 12 * 60 + 10,
                                durationMin = 60,
                                slotHint = DaySlot.Afternoon,
                            )
                        }
                    }

                    var consumedProgress = 0.0
                    enrouteSlots.sortedBy { it.progress }.forEach { slot ->
                        val legProgress = (slot.progress - consumedProgress).coerceAtLeast(0.0)
                        val legMinutes = (travelMinutes * legProgress).roundToInt().coerceAtLeast(0)
                        if (legMinutes > 0) {
                            addEvent(
                                kind = AgendaEventKind.Travel,
                                startMin = cursorMin,
                                durationMin = legMinutes,
                                title = "Travel",
                                detail = if (consumedProgress == 0.0) {
                                    "$previousCity -> ${day.baseCity} (${segment?.modeLabel ?: "Road"})"
                                } else {
                                    "Continue to ${day.baseCity}"
                                },
                                slotHint = if (cursorMin < 12 * 60) DaySlot.Morning else DaySlot.Afternoon,
                            )
                        }
                        val anchor = interpolateCoords(previousCityCoord, currentCityCoord, slot.progress)
                        val slotPool = mealSlotCandidates(
                            meal = slot.meal,
                            tripPhase = TripPhase.EN_ROUTE,
                            anchorCity = day.baseCity,
                            anchorLat = anchor?.first,
                            anchorLon = anchor?.second,
                            anchorProgress = slot.progress,
                            routeWindow = (slot.progress - 0.16).coerceAtLeast(0.08)..(slot.progress + 0.16).coerceAtMost(0.92),
                            excludedCities = setOf(previousCity, day.baseCity),
                            enrouteOnly = true,
                        )
                        val slotWindow = (slot.progress - 0.16).coerceAtLeast(0.08)..(slot.progress + 0.16).coerceAtMost(0.92)
                        var options = mealOptionsForDay(
                            restaurants = slotPool,
                            city = day.baseCity,
                            progress = slot.progress,
                            meal = slot.meal,
                            tripPhase = TripPhase.EN_ROUTE,
                            sourceCity = previousCity,
                            destinationCity = day.baseCity,
                            currentCity = previousCity,
                            currentLat = anchor?.first,
                            currentLon = anchor?.second,
                            routeProgressNow = slot.progress,
                            preferCityMatch = false,
                            routeWindow = slotWindow,
                            excludedCities = setOf(previousCity, day.baseCity),
                            enrouteOnly = true,
                            dayNumber = day.day,
                            requestScopeId = requestScopeId,
                            targetStartMin = maxOf(cursorMin, slot.targetStartMin),
                            stopCities = stopCityKeys,
                            anchorScope = MealScope.CORRIDOR,
                            anchorLat = anchor?.first,
                            anchorLon = anchor?.second,
                            anchorProgress = slot.progress,
                            mealSlotId = "day${day.day}-${slot.meal}",
                        )
                        if (options.isEmpty() && slot.meal.equals("lunch", ignoreCase = true)) {
                            fun lunchHeuristic(poi: PoiPoint): Double {
                                val text = buildString {
                                    append(poi.name.lowercase(Locale.US))
                                    append(' ')
                                    append(poi.tags["cuisine"].orEmpty().lowercase(Locale.US))
                                    append(' ')
                                    append(poi.tags["menu_highlights"].orEmpty().lowercase(Locale.US))
                                    append(' ')
                                    append(poi.tags["recommended_dishes"].orEmpty().lowercase(Locale.US))
                                }
                                val hasLunch = listOf("lunch", "meal", "meals", "thali", "biryani", "family").any { it in text }
                                val snackOnly = listOf("tea", "chai", "snack", "coffee").any { it in text } &&
                                    !hasLunch
                                val meta = if (poi.tags["cuisine"].isNullOrBlank()) 0.0 else 0.1
                                return when {
                                    hasLunch -> 1.0 + meta
                                    snackOnly -> 0.05 + meta
                                    else -> 0.25 + meta
                                }
                            }
                            val fallbackCorridor = slotPool
                                .filter { poi ->
                                    val routeProgress = poi.tags["route_progress"]?.toDoubleOrNull() ?: return@filter false
                                    routeProgress in slotWindow &&
                                        !cityMatches(poi, previousCityKey) &&
                                        !cityMatches(poi, destinationKey)
                                }
                                .sortedWith(
                                    compareByDescending<PoiPoint> { lunchHeuristic(it) }
                                        .thenBy { poi ->
                                    val rp = poi.tags["route_progress"]?.toDoubleOrNull() ?: 0.0
                                    kotlin.math.abs(rp - slot.progress)
                                        },
                                )
                                .take(2)
                                .map { poi ->
                                    poi.copy(
                                        tags = poi.tags + mapOf(
                                            "selection_scope" to "corridor",
                                            "selection_phase" to "en_route",
                                            "selection_meal_slot" to "day${day.day}-${slot.meal}",
                                            "selection_reason" to "direct-corridor-fallback",
                                        ),
                                    )
                                }
                            if (fallbackCorridor.isNotEmpty()) {
                                options = fallbackCorridor
                            }
                        }
                        addMeal(
                            meal = slot.meal,
                            startMin = maxOf(cursorMin, slot.targetStartMin),
                            durationMin = slot.durationMin,
                            options = options,
                            fallbackContext = "${day.baseCity} route corridor",
                            slotHint = slot.slotHint,
                        )
                        consumedProgress = slot.progress
                    }

                    val remainingProgress = (1.0 - consumedProgress).coerceAtLeast(0.0)
                    val remainingDrive = (travelMinutes * remainingProgress).roundToInt().coerceAtLeast(20)
                    addEvent(
                        kind = AgendaEventKind.Travel,
                        startMin = cursorMin,
                        durationMin = remainingDrive,
                        title = "Travel",
                        detail = "Reach ${day.baseCity}",
                        slotHint = if (cursorMin < 12 * 60) DaySlot.Morning else DaySlot.Afternoon,
                    )

                    if (events.none { it.kind == AgendaEventKind.Meal && it.title.equals("Breakfast", ignoreCase = true) } &&
                        cursorMin in 8 * 60..10 * 60 + 30
                    ) {
                        val arrivalSlotPool = mealSlotCandidates(
                            meal = "breakfast",
                            tripPhase = TripPhase.ARRIVED_DESTINATION,
                            anchorCity = day.baseCity,
                            anchorLat = currentCityCoord?.first,
                            anchorLon = currentCityCoord?.second,
                            anchorProgress = 0.94,
                        )
                        val arrivalBreakfastOptions = mealOptionsForDay(
                            restaurants = arrivalSlotPool,
                            city = day.baseCity,
                            progress = 0.9,
                            meal = "breakfast",
                            tripPhase = TripPhase.ARRIVED_DESTINATION,
                            sourceCity = previousCity,
                            destinationCity = day.baseCity,
                            currentCity = day.baseCity,
                            currentLat = currentCityCoord?.first,
                            currentLon = currentCityCoord?.second,
                            routeProgressNow = 0.94,
                            dayNumber = day.day,
                            requestScopeId = requestScopeId,
                            targetStartMin = cursorMin + 10,
                            stopCities = stopCityKeys,
                            anchorScope = MealScope.DESTINATION_LOCAL,
                            anchorLat = currentCityCoord?.first,
                            anchorLon = currentCityCoord?.second,
                            anchorProgress = 0.94,
                            mealSlotId = "day${day.day}-arrival-breakfast",
                        )
                        addMeal(
                            meal = "breakfast",
                            startMin = cursorMin + 10,
                            durationMin = 45,
                            options = arrivalBreakfastOptions,
                            fallbackContext = day.baseCity,
                            slotHint = DaySlot.Morning,
                        )
                    }
                }

                if (travelMinutes >= 360) {
                    suggestions += "Adjustment suggested: keep sightseeing light on arrival day after a long travel leg."
                }

                if (primaryHotel != null) {
                    if (cursorMin < checkInMin) {
                        val canFitLunchBeforeCheckIn = cursorMin <= (12 * 60 + 45)
                        if (canFitLunchBeforeCheckIn) {
                            val preCheckInPool = mealSlotCandidates(
                                meal = "lunch",
                                tripPhase = TripPhase.ARRIVED_DESTINATION,
                                anchorCity = day.baseCity,
                                anchorLat = currentCityCoord?.first,
                                anchorLon = currentCityCoord?.second,
                                anchorProgress = 0.95,
                            )
                            val preCheckInLunchOptions = mealOptionsForDay(
                                restaurants = preCheckInPool,
                                city = day.baseCity,
                                progress = 0.9,
                                meal = "lunch",
                                tripPhase = TripPhase.ARRIVED_DESTINATION,
                                sourceCity = previousCity,
                                destinationCity = day.baseCity,
                                currentCity = day.baseCity,
                                currentLat = currentCityCoord?.first,
                                currentLon = currentCityCoord?.second,
                                routeProgressNow = 0.95,
                                dayNumber = day.day,
                                requestScopeId = requestScopeId,
                                targetStartMin = maxOf(cursorMin, 12 * 60),
                                stopCities = stopCityKeys,
                                anchorScope = MealScope.DESTINATION_LOCAL,
                                anchorLat = currentCityCoord?.first,
                                anchorLon = currentCityCoord?.second,
                                anchorProgress = 0.95,
                                mealSlotId = "day${day.day}-arrival-lunch",
                            )
                            addMeal(
                                meal = "lunch",
                                startMin = maxOf(cursorMin, 12 * 60),
                                durationMin = 60,
                                options = preCheckInLunchOptions,
                                fallbackContext = day.baseCity,
                                slotHint = DaySlot.Afternoon,
                            )
                        } else if (cursorMin + 75 <= checkInMin) {
                            scheduleSightseeing(
                                targetStartMin = cursorMin,
                                latestEndMin = checkInMin,
                                durationMin = 75,
                                seed = activeSightseeingSeeds.firstOrNull() ?: "${day.baseCity} highlights",
                                slot = "afternoon",
                                slotHint = DaySlot.Afternoon,
                            )
                        }
                    }
                    addEvent(
                        kind = AgendaEventKind.HotelCheckIn,
                        startMin = maxOf(cursorMin, checkInMin),
                        durationMin = 30,
                        title = "Hotel check-in",
                        detail = primaryHotel.name,
                        slotHint = if (maxOf(cursorMin, checkInMin) < 18 * 60) DaySlot.Afternoon else DaySlot.Evening,
                        poi = primaryHotel,
                    )
                }

                val lunchScheduled = events.any {
                    it.kind == AgendaEventKind.Meal &&
                        it.title.lowercase(Locale.US).contains("lunch")
                }
                if (!lunchScheduled && cursorMin <= 15 * 60) {
                    val lunchPool = mealSlotCandidates(
                        meal = "lunch",
                        tripPhase = TripPhase.ARRIVED_DESTINATION,
                        anchorCity = day.baseCity,
                        anchorLat = currentCityCoord?.first,
                        anchorLon = currentCityCoord?.second,
                        anchorProgress = 0.96,
                    )
                    val lunchOptions = mealOptionsForDay(
                        restaurants = lunchPool,
                        city = day.baseCity,
                        progress = (progress + 0.08).coerceAtMost(0.92),
                        meal = "lunch",
                        tripPhase = TripPhase.ARRIVED_DESTINATION,
                        sourceCity = previousCity,
                        destinationCity = day.baseCity,
                        currentCity = day.baseCity,
                        currentLat = currentCityCoord?.first,
                        currentLon = currentCityCoord?.second,
                        routeProgressNow = 0.96,
                        dayNumber = day.day,
                        requestScopeId = requestScopeId,
                        targetStartMin = maxOf(cursorMin, 12 * 60),
                        stopCities = stopCityKeys,
                        anchorScope = MealScope.DESTINATION_LOCAL,
                        anchorLat = currentCityCoord?.first,
                        anchorLon = currentCityCoord?.second,
                        anchorProgress = 0.96,
                        mealSlotId = "day${day.day}-fallback-lunch",
                    )
                    addMeal(
                        meal = if (cursorMin > 14 * 60 + 30) "late lunch" else "lunch",
                        startMin = maxOf(cursorMin, 12 * 60),
                        durationMin = 60,
                        options = lunchOptions,
                        fallbackContext = day.baseCity,
                        slotHint = DaySlot.Afternoon,
                    )
                }

                val remainingSeeds = activeSightseeingSeeds.filter { cleanAgendaActivity(it, day.baseCity).isNotBlank() }
                remainingSeeds.take(2).forEachIndexed { activityIndex, seed ->
                    val earliest = when (activityIndex) {
                        0 -> maxOf(cursorMin + 15, 15 * 60)
                        else -> maxOf(cursorMin + 15, 17 * 60 + 15)
                    }
                    val latestEnd = when (activityIndex) {
                        0 -> 18 * 60
                        else -> 19 * 60 + 15
                    }
                    val slotHint = if (activityIndex == 0) DaySlot.Afternoon else DaySlot.Evening
                    val slot = if (activityIndex == 0) "afternoon" else "evening"
                    scheduleSightseeing(
                        targetStartMin = earliest,
                        latestEndMin = latestEnd,
                        durationMin = if (activityIndex == 0) 75 else 60,
                        seed = seed,
                        slot = slot,
                        slotHint = slotHint,
                    )
                }
            } else {
                val localBreakfastPool = mealSlotCandidates(
                    meal = "breakfast",
                    tripPhase = TripPhase.LOCAL_EXPLORATION,
                    anchorCity = day.baseCity,
                    anchorLat = currentCityCoord?.first,
                    anchorLon = currentCityCoord?.second,
                    anchorProgress = 0.98,
                )
                val breakfastOptions = mealOptionsForDay(
                    restaurants = localBreakfastPool,
                    city = day.baseCity,
                    progress = progress,
                    meal = "breakfast",
                    tripPhase = TripPhase.LOCAL_EXPLORATION,
                    sourceCity = sourceCity,
                    destinationCity = destinationCity,
                    currentCity = day.baseCity,
                    currentLat = currentCityCoord?.first,
                    currentLon = currentCityCoord?.second,
                    routeProgressNow = 0.98,
                    dayNumber = day.day,
                    requestScopeId = requestScopeId,
                    targetStartMin = maxOf(cursorMin, 8 * 60),
                    stopCities = stopCityKeys,
                    anchorScope = MealScope.CURRENT_LOCAL,
                    anchorLat = currentCityCoord?.first,
                    anchorLon = currentCityCoord?.second,
                    anchorProgress = 0.98,
                    mealSlotId = "day${day.day}-local-breakfast",
                )
                addMeal(
                    meal = "breakfast",
                    startMin = maxOf(cursorMin, 8 * 60),
                    durationMin = 45,
                    options = breakfastOptions,
                    fallbackContext = day.baseCity,
                    slotHint = DaySlot.Morning,
                )
                scheduleSightseeing(
                    targetStartMin = 10 * 60,
                    latestEndMin = 12 * 60 + 15,
                    durationMin = 90,
                    seed = activeSightseeingSeeds.getOrElse(0) { "${day.baseCity} highlights" },
                    slot = "morning",
                    slotHint = DaySlot.Morning,
                )

                val localLunchPool = mealSlotCandidates(
                    meal = "lunch",
                    tripPhase = TripPhase.LOCAL_EXPLORATION,
                    anchorCity = day.baseCity,
                    anchorLat = currentCityCoord?.first,
                    anchorLon = currentCityCoord?.second,
                    anchorProgress = 0.98,
                )
                val lunchOptions = mealOptionsForDay(
                    restaurants = localLunchPool,
                    city = day.baseCity,
                    progress = (progress + 0.04).coerceAtMost(0.9),
                    meal = "lunch",
                    tripPhase = TripPhase.LOCAL_EXPLORATION,
                    sourceCity = sourceCity,
                    destinationCity = destinationCity,
                    currentCity = day.baseCity,
                    currentLat = currentCityCoord?.first,
                    currentLon = currentCityCoord?.second,
                    routeProgressNow = 0.98,
                    dayNumber = day.day,
                    requestScopeId = requestScopeId,
                    targetStartMin = maxOf(cursorMin, 12 * 60 + 15),
                    stopCities = stopCityKeys,
                    anchorScope = MealScope.CURRENT_LOCAL,
                    anchorLat = currentCityCoord?.first,
                    anchorLon = currentCityCoord?.second,
                    anchorProgress = 0.98,
                    mealSlotId = "day${day.day}-local-lunch",
                )
                addMeal(
                    meal = "lunch",
                    startMin = maxOf(cursorMin, 12 * 60 + 15),
                    durationMin = 60,
                    options = lunchOptions,
                    fallbackContext = day.baseCity,
                    slotHint = DaySlot.Afternoon,
                )
                scheduleSightseeing(
                    targetStartMin = 14 * 60 + 15,
                    latestEndMin = 16 * 60 + 30,
                    durationMin = 90,
                    seed = activeSightseeingSeeds.getOrElse(1) { activeSightseeingSeeds.firstOrNull() ?: "${day.baseCity} local walk" },
                    slot = "afternoon",
                    slotHint = DaySlot.Afternoon,
                )

                val localSnackPool = mealSlotCandidates(
                    meal = "snack",
                    tripPhase = TripPhase.LOCAL_EXPLORATION,
                    anchorCity = day.baseCity,
                    anchorLat = currentCityCoord?.first,
                    anchorLon = currentCityCoord?.second,
                    anchorProgress = 0.98,
                )
                val snackOptions = mealOptionsForDay(
                    restaurants = localSnackPool,
                    city = day.baseCity,
                    progress = (progress + 0.08).coerceAtMost(0.95),
                    meal = "snack",
                    tripPhase = TripPhase.LOCAL_EXPLORATION,
                    sourceCity = sourceCity,
                    destinationCity = destinationCity,
                    currentCity = day.baseCity,
                    currentLat = currentCityCoord?.first,
                    currentLon = currentCityCoord?.second,
                    routeProgressNow = 0.98,
                    dayNumber = day.day,
                    requestScopeId = requestScopeId,
                    targetStartMin = maxOf(cursorMin, 16 * 60),
                    stopCities = stopCityKeys,
                    anchorScope = MealScope.CURRENT_LOCAL,
                    anchorLat = currentCityCoord?.first,
                    anchorLon = currentCityCoord?.second,
                    anchorProgress = 0.98,
                    mealSlotId = "day${day.day}-local-snack",
                )
                addMeal(
                    meal = "snack",
                    startMin = maxOf(cursorMin, 16 * 60),
                    durationMin = 30,
                    options = snackOptions,
                    fallbackContext = day.baseCity,
                    slotHint = DaySlot.Afternoon,
                )
                scheduleSightseeing(
                    targetStartMin = 17 * 60 + 15,
                    latestEndMin = 19 * 60,
                    durationMin = 75,
                    seed = activeSightseeingSeeds.getOrElse(2) { activeSightseeingSeeds.lastOrNull() ?: "${day.baseCity} evening walk" },
                    slot = "evening",
                    slotHint = DaySlot.Evening,
                )
            }

            val dinnerPool = mealSlotCandidates(
                meal = "dinner",
                tripPhase = if (cityChanged) TripPhase.ARRIVED_DESTINATION else TripPhase.LOCAL_EXPLORATION,
                anchorCity = day.baseCity,
                anchorLat = currentCityCoord?.first,
                anchorLon = currentCityCoord?.second,
                anchorProgress = if (cityChanged) 0.98 else 0.99,
            )
            val dinnerOptions = mealOptionsForDay(
                restaurants = dinnerPool,
                city = day.baseCity,
                progress = (progress + 0.1).coerceAtMost(0.97),
                meal = "dinner",
                tripPhase = if (cityChanged) TripPhase.ARRIVED_DESTINATION else TripPhase.LOCAL_EXPLORATION,
                sourceCity = if (cityChanged) previousCity else sourceCity,
                destinationCity = day.baseCity,
                currentCity = day.baseCity,
                currentLat = currentCityCoord?.first,
                currentLon = currentCityCoord?.second,
                routeProgressNow = if (cityChanged) 0.98 else 0.99,
                dayNumber = day.day,
                requestScopeId = requestScopeId,
                targetStartMin = maxOf(cursorMin, 19 * 60),
                stopCities = stopCityKeys,
                anchorScope = if (cityChanged) MealScope.DESTINATION_LOCAL else MealScope.CURRENT_LOCAL,
                anchorLat = currentCityCoord?.first,
                anchorLon = currentCityCoord?.second,
                anchorProgress = if (cityChanged) 0.98 else 0.99,
                mealSlotId = "day${day.day}-dinner",
            )
            addMeal(
                meal = "dinner",
                startMin = maxOf(cursorMin, 19 * 60),
                durationMin = 75,
                options = dinnerOptions,
                fallbackContext = day.baseCity,
                slotHint = DaySlot.Evening,
            )

            if (primaryHotel != null && events.none { it.kind == AgendaEventKind.HotelStay }) {
                addEvent(
                    kind = AgendaEventKind.HotelStay,
                    startMin = maxOf(cursorMin + 10, 21 * 60),
                    durationMin = 20,
                    title = "Overnight stay",
                    detail = "${primaryHotel.name} • Check-out ${formatClockMinutes(checkOutMin)}",
                    slotHint = DaySlot.Evening,
                    poi = primaryHotel,
                )
            } else if (hotelSummary.isNotBlank()) {
                suggestions += "Stay shortlist: $hotelSummary"
            }

            if (cityChanged && cursorMin > 21 * 60 + 30) {
                suggestions += "Adjustment suggested: start earlier or add one more night to avoid a late arrival in ${day.baseCity}."
            }
            if (index == rows.lastIndex && !day.baseCity.equals(destinationCity, ignoreCase = true)) {
                suggestions += "Adjustment suggested: add a final transfer day to reach $destinationCity."
            }

            val ordered = events
                .sortedWith(compareBy<AgendaEvent> { it.startMin }.thenBy { it.sortOrder })
                .map { it.copy(startMin = it.startMin.coerceAtLeast(0), endMin = it.endMin.coerceAtMost(24 * 60)) }
            val agendaEvents = ordered.map { agendaItemForDay(day, it) }
            val morningLines = ordered.filter { it.slotHint == DaySlot.Morning || (it.slotHint == null && it.startMin < 12 * 60) }
                .map(::formatAgendaEvent)
                .ifEmpty { listOf("09:00 AM Light morning at ${day.baseCity}") }
            val afternoonLines = ordered.filter { it.slotHint == DaySlot.Afternoon || (it.slotHint == null && it.startMin in 12 * 60 until 18 * 60) }
                .map(::formatAgendaEvent)
                .ifEmpty { listOf("01:00 PM Flexible time in ${day.baseCity}") }
            val eveningLines = ordered.filter { it.slotHint == DaySlot.Evening || (it.slotHint == null && it.startMin >= 18 * 60) }
                .map(::formatAgendaEvent)
                .ifEmpty { listOf("07:30 PM Evening at leisure in ${day.baseCity}") }
            val mergedNotes = (day.notes + suggestions).filter { it.isNotBlank() }.distinct().take(5)

            day.copy(
                morning = morningLines,
                afternoon = afternoonLines,
                evening = eveningLines,
                notes = mergedNotes,
                agendaEvents = agendaEvents,
            )
        }
    }

    private fun buildSightseeingSeeds(day: DayPlan, destinationCity: String): List<String> {
        val raw = day.morning + day.afternoon + day.evening
        return raw.mapNotNull { activity ->
            val cleaned = cleanAgendaActivity(activity, day.baseCity.ifBlank { destinationCity })
            cleaned.takeIf { it.isNotBlank() }
        }.distinct()
    }

    private fun matchSightseeingPoi(
        city: String,
        activity: String,
        priorityCandidates: List<PoiPoint>,
        touristSpots: List<PoiPoint>,
    ): PoiPoint? {
        val cityKey = normalizeCityKey(city)
        val activityKey = normalizeActivityKey(activity)
        fun matches(poi: PoiPoint): Boolean {
            val poiKey = normalizeActivityKey(poi.name)
            return poiKey == activityKey || poiKey.contains(activityKey) || activityKey.contains(poiKey)
        }
        val cityCandidates = (priorityCandidates + touristSpots).filter { poi ->
            val poiCity = normalizeCityKey(poi.tags["city"].orEmpty())
            poiCity == cityKey || normalizeCityKey(poi.area).contains(cityKey)
        }
        return cityCandidates.firstOrNull(::matches) ?: (priorityCandidates + touristSpots).firstOrNull(::matches)
    }

    private fun cleanAgendaActivity(value: String, fallbackCity: String): String {
        val raw = value.substringAfter(": ", value).trim()
        if (raw.isBlank()) return ""
        val lowered = raw.lowercase(Locale.US)
        if (
            listOf("breakfast", "lunch", "dinner", "snack", "hotel", "check-in", "check in", "check-out", "check out", "stay options").any {
                lowered.contains(it)
            }
        ) {
            return ""
        }
        return when {
            lowered.startsWith("drive from ") || lowered.startsWith("travel from ") -> ""
            lowered.startsWith("journey start") -> ""
            lowered.contains("local sightseeing") -> "$fallbackCity highlights"
            lowered.contains("evening walk") -> "$fallbackCity evening walk"
            else -> raw
        }
    }

    private fun shouldScheduleEnrouteBreakfast(departureMin: Int, travelMinutes: Int): Boolean {
        if (travelMinutes < 120) return false
        val estimatedArrival = departureMin + travelMinutes
        if (departureMin >= 8 * 60) return false
        return estimatedArrival > 8 * 60 + 30
    }

    private fun shouldScheduleEnrouteLunch(departureMin: Int, travelMinutes: Int): Boolean {
        if (travelMinutes < 210) return false
        val estimatedArrival = departureMin + travelMinutes
        if (estimatedArrival <= 12 * 60 + 20) return false
        if (departureMin >= 14 * 60) return false
        return true
    }

    private fun parseClockMinutes(value: String?, fallback: Int): Int {
        val clean = value?.trim().orEmpty()
        if (clean.isBlank()) return fallback
        val parts = clean.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: return fallback
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
        return (hour.coerceIn(0, 23) * 60) + minute.coerceIn(0, 59)
    }

    private fun formatClockMinutes(totalMinutes: Int): String {
        val normalized = ((totalMinutes % (24 * 60)) + (24 * 60)) % (24 * 60)
        val hour24 = normalized / 60
        val minute = normalized % 60
        val amPm = if (hour24 >= 12) "PM" else "AM"
        val hour12 = when (val value = hour24 % 12) {
            0 -> 12
            else -> value
        }
        return String.format(Locale.US, "%02d:%02d %s", hour12, minute, amPm)
    }

    private fun formatAgendaEvent(event: AgendaEvent): String =
        buildString {
            append(formatClockMinutes(event.startMin))
            append(' ')
            append(event.title)
            if (event.detail.isNotBlank()) {
                append(" • ")
                append(event.detail)
            }
        }

    private fun agendaItemForDay(day: DayPlan, event: AgendaEvent): AgendaItem =
        AgendaItem(
            type = event.kind.name.lowercase(Locale.US),
            title = event.title,
            detail = event.detail,
            startTime24 = formatTime24(event.startMin),
            endTime24 = formatTime24(event.endMin),
            dateIso = day.dateIso,
            poiId = event.poi?.id.orEmpty(),
            poiName = event.poi?.name.orEmpty(),
            lat = event.poi?.lat,
            lon = event.poi?.lon,
            city = day.baseCity,
            slot = when (event.slotHint) {
                DaySlot.Morning -> "morning"
                DaySlot.Afternoon -> "afternoon"
                DaySlot.Evening -> "evening"
                null -> ""
            },
            routeStop = event.routeStop,
            geoValidated = event.geoValidated,
            timingValidated = event.timingValidated,
            routeProgress = event.poi?.tags?.get("route_progress")?.toDoubleOrNull(),
            etaMin = event.poi?.tags?.get("eta_min")?.toIntOrNull(),
        )

    private fun formatTime24(totalMinutes: Int): String {
        val normalized = ((totalMinutes % (24 * 60)) + (24 * 60)) % (24 * 60)
        val hour = normalized / 60
        val minute = normalized % 60
        return String.format(Locale.US, "%02d:%02d", hour, minute)
    }

    private fun parseDurationMinutes(text: String?, fallback: Int): Int {
        val value = text?.trim().orEmpty()
        if (value.isBlank()) return fallback
        val hourMatch = Regex("(\\d+)h").find(value)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val minMatch = Regex("(\\d+)m").find(value)?.groupValues?.get(1)?.toIntOrNull() ?: 0
        val total = (hourMatch * 60) + minMatch
        return if (total > 0) total else fallback
    }

    private fun findTravelSegment(
        travelSegments: List<TravelSegment>,
        fromCity: String,
        toCity: String,
        fallbackMinutes: Int? = null,
    ): AgendaTravelSegment? {
        val fromKey = normalizeCityKey(fromCity)
        val toKey = normalizeCityKey(toCity)
        val match = travelSegments.firstOrNull { segment ->
            normalizeCityKey(segment.fromCity) == fromKey && normalizeCityKey(segment.toCity) == toKey
        } ?: travelSegments.firstOrNull { segment ->
            normalizeCityKey(segment.fromCity) == toKey && normalizeCityKey(segment.toCity) == fromKey
        }
        return match?.let {
            AgendaTravelSegment(
                fromCity = it.fromCity,
                toCity = it.toCity,
                travelMinutes = parseDurationMinutes(it.roadDurationText, fallbackMinutes ?: 180),
                modeLabel = it.optimalMode,
            )
        } ?: fallbackMinutes?.let {
            AgendaTravelSegment(
                fromCity = fromCity,
                toCity = toCity,
                travelMinutes = it.coerceAtLeast(30),
                modeLabel = "Road",
            )
        }
    }

    private fun lookupCityCoord(
        city: String,
        cityCoordinates: Map<String, Pair<Double, Double>>,
    ): Pair<Double, Double>? {
        val key = normalizeCityKey(city)
        if (key.isBlank()) return null
        return cityCoordinates[key] ?: knownCityCoords[key]
    }

    private fun interpolateCoords(
        start: Pair<Double, Double>?,
        end: Pair<Double, Double>?,
        progress: Double,
    ): Pair<Double, Double>? {
        if (start == null || end == null) return null
        val safeProgress = progress.coerceIn(0.0, 1.0)
        val lat = start.first + ((end.first - start.first) * safeProgress)
        val lon = start.second + ((end.second - start.second) * safeProgress)
        return lat to lon
    }

    private fun mealScopeId(
        request: TripRequest,
        sourceCity: String,
        destinationCity: String,
    ): String = buildString {
        append(normalizeCityKey(sourceCity))
        append("->")
        append(normalizeCityKey(destinationCity))
        append("|")
        append(request.startDate.toString())
        append("|d=")
        append(request.days)
        append("|p=")
        append(normalizeCityKey(request.pace))
        append("|i=")
        append(request.interests.map { normalizeCityKey(it) }.sorted().joinToString(","))
        append("|via=")
        append(request.viaStops.joinToString(";") { "${normalizeCityKey(it.city)}:${it.days}" })
    }

    internal fun debugSelectMealOptionsForTest(
        restaurants: List<PoiPoint>,
        city: String,
        meal: String,
        tripPhase: TripPhase,
        sourceCity: String,
        destinationCity: String,
        currentCity: String,
        routeProgressNow: Double,
        dayNumber: Int = 1,
        requestScopeId: String = "test",
    ): List<PoiPoint> = mealOptionsForDay(
        restaurants = restaurants,
        city = city,
        progress = routeProgressNow.coerceIn(0.0, 1.0),
        meal = meal,
        tripPhase = tripPhase,
        sourceCity = sourceCity,
        destinationCity = destinationCity,
        currentCity = currentCity,
        routeProgressNow = routeProgressNow,
        dayNumber = dayNumber,
        requestScopeId = requestScopeId,
        targetStartMin = when (meal.lowercase(Locale.US)) {
            "breakfast" -> 9 * 60
            "lunch", "late lunch" -> 13 * 60
            "snack" -> 16 * 60 + 30
            else -> 20 * 60
        },
    )

    internal fun debugBuildMealAwareAgendaForTest(
        rows: List<DayPlan>,
        touristSpots: List<PoiPoint>,
        restaurants: List<PoiPoint>,
        hotels: List<PoiPoint>,
        travelSegments: List<TravelSegment>,
        sourceCity: String,
        destinationCity: String,
        cityCoordinates: Map<String, Pair<Double, Double>> = emptyMap(),
        journeyStartTime: String = "07:00",
        firstLegDurationHr: Double = 3.0,
        requestScopeId: String = "test",
    ): List<DayPlan> = injectMealAndStayAgenda(
        rows = rows,
        touristSpots = touristSpots,
        restaurants = restaurants,
        hotels = hotels,
        travelSegments = travelSegments,
        sourceCity = sourceCity,
        destinationCity = destinationCity,
        cityCoordinates = cityCoordinates,
        journeyStartTime = journeyStartTime,
        firstLegDurationHr = firstLegDurationHr,
        requestScopeId = requestScopeId,
    )

    private fun mealOptionsForDay(
        restaurants: List<PoiPoint>,
        city: String,
        progress: Double,
        meal: String,
        tripPhase: TripPhase = TripPhase.LOCAL_EXPLORATION,
        sourceCity: String = "",
        destinationCity: String = city,
        currentCity: String = city,
        currentLat: Double? = null,
        currentLon: Double? = null,
        routeProgressNow: Double? = null,
        preferCityMatch: Boolean = true,
        routeWindow: ClosedFloatingPointRange<Double>? = null,
        excludedCities: Set<String> = emptySet(),
        enrouteOnly: Boolean = false,
        dayNumber: Int = 0,
        requestScopeId: String = "",
        targetStartMin: Int? = null,
        stopCities: Set<String> = emptySet(),
        anchorScope: MealScope? = null,
        anchorLat: Double? = null,
        anchorLon: Double? = null,
        anchorProgress: Double? = null,
        mealSlotId: String = "",
    ): List<PoiPoint> {
        val cityKey = normalizeCityKey(city)
        val excludedKeys = excludedCities.map(::normalizeCityKey).filter { it.isNotBlank() }.toSet()
        val stopCityKeys = stopCities.map(::normalizeCityKey).filter { it.isNotBlank() }.toSet()
        val sourceKey = normalizeCityKey(sourceCity)
        val destinationKey = normalizeCityKey(destinationCity)
        val currentKey = normalizeCityKey(currentCity)
        val slotProgress = (anchorProgress ?: routeProgressNow ?: progress).coerceIn(0.0, 1.0)
        val slotLat = anchorLat ?: currentLat
        val slotLon = anchorLon ?: currentLon
        val coordinateBucket = if (slotLat != null && slotLon != null) {
            "${String.format(Locale.US, "%.2f", slotLat)}:${String.format(Locale.US, "%.2f", slotLon)}"
        } else {
            "na"
        }
        val candidateHash = restaurants.take(40).joinToString("|") { poi ->
            "${poi.id}:${poi.tags["route_progress"].orEmpty().take(4)}:${normalizeCityKey(poi.tags["city"].orEmpty())}"
        }.hashCode()
        val mealCacheKey = listOf(
            requestScopeId.ifBlank { "trip" },
            "d${dayNumber.coerceAtLeast(0)}",
            meal.lowercase(Locale.US),
            tripPhase.name,
            cityKey,
            sourceKey,
            destinationKey,
            currentKey,
            "p${(slotProgress * 100).roundToInt()}",
            "coord=$coordinateBucket",
            "stop=${stopCityKeys.sorted().joinToString(",")}",
            "anchor=${anchorScope?.name ?: "AUTO"}",
            "slot=$mealSlotId",
            "window=${routeWindow?.start?.times(100)?.roundToInt() ?: -1}-${routeWindow?.endInclusive?.times(100)?.roundToInt() ?: -1}",
            "ex=${excludedKeys.sorted().joinToString(",")}",
            "en=${enrouteOnly}",
            "h=$candidateHash",
        ).joinToString("|")
        cacheGet(mealSelectionCache, mealCacheKey)?.let { cached ->
            return cached
        }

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

        fun mealSuitabilityScore(poi: PoiPoint): Pair<Double, String> {
            val text = buildString {
                append(poi.name.lowercase(Locale.US))
                append(' ')
                append(poi.tags["cuisine"].orEmpty().lowercase(Locale.US))
                append(' ')
                append(poi.tags["menu_highlights"].orEmpty().lowercase(Locale.US))
                append(' ')
                append(poi.tags["recommended_dishes"].orEmpty().lowercase(Locale.US))
            }
            val breakfastTokens = listOf("breakfast", "idli", "dosa", "tiffin", "coffee", "bakery", "cafe", "upma", "poha")
            val lunchTokens = listOf("lunch", "meal", "thali", "biryani", "family", "meals", "south indian meal", "north indian meal")
            val dinnerTokens = listOf("dinner", "grill", "multicuisine", "fine dine", "bistro", "bar", "night")
            val snackTokens = listOf("snack", "tea", "chai", "coffee", "bakery", "chaat", "vada", "dessert")

            val hasBreakfast = breakfastTokens.any { it in text }
            val hasLunch = lunchTokens.any { it in text }
            val hasDinner = dinnerTokens.any { it in text }
            val hasSnack = snackTokens.any { it in text }

            return when (meal.lowercase(Locale.US)) {
                "breakfast" -> when {
                    hasBreakfast -> 1.0 to "breakfast-tags"
                    hasDinner && !hasBreakfast -> 0.08 to "dinner-mismatch-breakfast"
                    hasLunch && !hasBreakfast -> 0.18 to "lunch-mismatch-breakfast"
                    else -> 0.24 to "weak-breakfast-signal"
                }
                "lunch", "late lunch" -> when {
                    hasLunch -> 1.0 to "lunch-tags"
                    hasSnack && !hasLunch -> 0.09 to "snack-mismatch-lunch"
                    hasBreakfast && !hasLunch -> 0.14 to "breakfast-mismatch-lunch"
                    hasDinner && !hasLunch -> 0.22 to "dinner-leaning-for-lunch"
                    else -> 0.34 to "weak-lunch-signal"
                }
                "snack" -> when {
                    hasSnack -> 1.0 to "snack-tags"
                    hasDinner && !hasSnack -> 0.22 to "dinner-mismatch-snack"
                    else -> 0.28 to "weak-snack-signal"
                }
                else -> when {
                    hasDinner -> 1.0 to "dinner-tags"
                    hasBreakfast && !hasDinner -> 0.08 to "breakfast-mismatch-dinner"
                    hasSnack && !hasDinner -> 0.16 to "snack-mismatch-dinner"
                    else -> 0.36 to "weak-dinner-signal"
                }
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

        fun openNowScore(poi: PoiPoint): Double {
            val openingHours = poi.tags["opening_hours"].orEmpty().lowercase(Locale.US)
            if (openingHours.isBlank()) return 0.45
            if (openingHours.contains("24/7") || openingHours.contains("24x7") || openingHours.contains("24h")) return 1.0
            if (openingHours.contains("closed")) return 0.1
            val startMin = targetStartMin ?: when (meal.lowercase(Locale.US)) {
                "breakfast" -> 9 * 60
                "lunch", "late lunch" -> 13 * 60
                "snack" -> 16 * 60 + 30
                else -> 20 * 60
            }
            val hour = (startMin / 60).coerceIn(0, 23)
            val coarseToken = "$hour:"
            return if (openingHours.contains(coarseToken)) 0.9 else 0.55
        }

        fun scopeOf(poi: PoiPoint): MealScope {
            val sourceLocal = sourceKey.isNotBlank() && cityMatch(poi, sourceKey)
            val destinationLocal = destinationKey.isNotBlank() && cityMatch(poi, destinationKey)
            val currentLocal = currentKey.isNotBlank() && cityMatch(poi, currentKey)
            val stopLocal = stopCityKeys.any { key -> cityMatch(poi, key) } &&
                !sourceLocal &&
                !destinationLocal &&
                !currentLocal
            val progressTag = poi.tags["route_progress"]?.toDoubleOrNull()
            val corridor = (progressTag != null && progressTag in 0.05..0.95) ||
                (poi.tags["distance_from_route_km"]?.toDoubleOrNull()?.let { it <= 6.0 } ?: false)
            return when {
                currentLocal -> MealScope.CURRENT_LOCAL
                destinationLocal -> MealScope.DESTINATION_LOCAL
                stopLocal -> MealScope.STOP_LOCAL
                sourceLocal -> MealScope.SOURCE_LOCAL
                corridor -> MealScope.CORRIDOR
                else -> MealScope.UNKNOWN
            }
        }

        fun directionScore(poi: PoiPoint): Pair<Double, String> {
            if (tripPhase != TripPhase.EN_ROUTE) return 0.72 to "phase-non-route"
            val routeProgress = poi.tags["route_progress"]?.toDoubleOrNull() ?: return 0.42 to "missing-route-progress"
            return when {
                routeProgress >= slotProgress - 0.03 -> 1.0 to "ahead"
                routeProgress >= slotProgress - 0.20 -> 0.62 to "nearby-behind"
                else -> 0.12 to "behind-route"
            }
        }

        fun localityScopeScore(poi: PoiPoint, scope: MealScope): Pair<Double, String> {
            val progressTag = poi.tags["route_progress"]?.toDoubleOrNull()
            return when (tripPhase) {
                TripPhase.PRE_DEPARTURE -> when (scope) {
                    MealScope.SOURCE_LOCAL, MealScope.CURRENT_LOCAL -> 1.0 to "pre-departure-local"
                    MealScope.STOP_LOCAL -> 0.42 to "pre-departure-stop"
                    MealScope.CORRIDOR -> 0.55 to "pre-departure-corridor"
                    MealScope.DESTINATION_LOCAL -> 0.25 to "pre-departure-destination"
                    MealScope.UNKNOWN -> 0.3 to "pre-departure-unknown"
                }
                TripPhase.EN_ROUTE -> when {
                    scope == MealScope.CORRIDOR && (progressTag == null || progressTag >= slotProgress - 0.03) -> 1.0 to "enroute-forward-corridor"
                    scope == MealScope.CURRENT_LOCAL -> 0.9 to "enroute-current-local"
                    scope == MealScope.STOP_LOCAL -> 0.92 to "enroute-stop-local"
                    scope == MealScope.DESTINATION_LOCAL && (progressTag ?: 1.0) >= 0.82 -> 0.86 to "enroute-near-destination"
                    scope == MealScope.SOURCE_LOCAL -> 0.05 to "enroute-source-penalty"
                    scope == MealScope.CORRIDOR -> 0.62 to "enroute-corridor-window"
                    else -> 0.35 to "enroute-generic"
                }
                TripPhase.ARRIVED_DESTINATION -> when (scope) {
                    MealScope.DESTINATION_LOCAL, MealScope.CURRENT_LOCAL -> 1.0 to "arrived-destination-local"
                    MealScope.STOP_LOCAL -> 0.68 to "arrived-stop-local"
                    MealScope.CORRIDOR -> if ((progressTag ?: 0.0) >= 0.9) 0.64 to "arrived-near-end-corridor" else 0.18 to "arrived-corridor-penalty"
                    MealScope.SOURCE_LOCAL -> 0.0 to "arrived-source-suppressed"
                    MealScope.UNKNOWN -> 0.28 to "arrived-unknown"
                }
                TripPhase.LOCAL_EXPLORATION -> when (scope) {
                    MealScope.CURRENT_LOCAL, MealScope.DESTINATION_LOCAL -> 1.0 to "local-exploration-local"
                    MealScope.STOP_LOCAL -> 0.74 to "local-stop-local"
                    MealScope.CORRIDOR -> 0.16 to "local-corridor-penalty"
                    MealScope.SOURCE_LOCAL -> 0.0 to "local-source-suppressed"
                    MealScope.UNKNOWN -> 0.24 to "local-unknown"
                }
            }
        }

        fun distanceScore(poi: PoiPoint): Double {
            val routeDistanceKm = poi.tags["distance_from_route_km"]?.toDoubleOrNull()
            val directDistanceKm = if (slotLat != null && slotLon != null) {
                haversineKm(slotLat, slotLon, poi.lat, poi.lon)
            } else {
                poi.tags["distance_km"]?.toDoubleOrNull()
            }
            return when (tripPhase) {
                TripPhase.EN_ROUTE -> {
                    val value = routeDistanceKm ?: directDistanceKm ?: return 0.35
                    (1.0 - (value / 8.0)).coerceIn(0.0, 1.0)
                }
                TripPhase.ARRIVED_DESTINATION,
                TripPhase.LOCAL_EXPLORATION -> {
                    val value = directDistanceKm ?: return 0.45
                    (1.0 - (value / 12.0)).coerceIn(0.0, 1.0)
                }
                TripPhase.PRE_DEPARTURE -> {
                    val value = directDistanceKm ?: routeDistanceKm ?: return 0.4
                    (1.0 - (value / 15.0)).coerceIn(0.0, 1.0)
                }
            }
        }

        fun routeScore(poi: PoiPoint): Double {
            val routeProgress = poi.tags["route_progress"]?.toDoubleOrNull() ?: return if (enrouteOnly) -0.4 else 0.1
            if (routeWindow != null && routeProgress !in routeWindow) {
                return -0.5
            }
            if (enrouteOnly && routeProgress !in 0.10..0.90) {
                return -0.4
            }
            return 1.0 - kotlin.math.abs(routeProgress - slotProgress).coerceAtMost(1.0)
        }

        val routeOnly = enrouteOnly || tripPhase == TripPhase.EN_ROUTE
        val baseCandidatePool = restaurants
            .filter(::hasRealName)
            .filterNot(::excluded)
            .filter { poi ->
                if (!routeOnly) {
                    true
                } else {
                    val routeProgress = poi.tags["route_progress"]?.toDoubleOrNull()
                    val routeDistance = poi.tags["distance_from_route_km"]?.toDoubleOrNull()
                    (routeProgress != null && routeProgress in 0.05..0.95) || (routeDistance != null && routeDistance <= 5.5)
                }
            }
            .distinctBy { "${it.name.lowercase(Locale.US)}|${it.area.lowercase(Locale.US)}" }
        if (baseCandidatePool.isEmpty()) return emptyList()

        val cityMatches = baseCandidatePool.filter { cityMatch(it, cityKey) }
        val phaseFilteredPool = when (tripPhase) {
            TripPhase.ARRIVED_DESTINATION, TripPhase.LOCAL_EXPLORATION -> {
                val local = baseCandidatePool.filter { poi ->
                    val scope = scopeOf(poi)
                    scope == MealScope.CURRENT_LOCAL || scope == MealScope.DESTINATION_LOCAL || scope == MealScope.STOP_LOCAL
                }
                when {
                    local.isNotEmpty() -> local
                    cityMatches.isNotEmpty() -> cityMatches.filterNot { scopeOf(it) == MealScope.SOURCE_LOCAL }
                    else -> emptyList()
                }
            }
            TripPhase.EN_ROUTE -> {
                val ahead = baseCandidatePool.filter { poi ->
                    val scope = scopeOf(poi)
                    val routeProgress = poi.tags["route_progress"]?.toDoubleOrNull()
                    val routeDistance = poi.tags["distance_from_route_km"]?.toDoubleOrNull()
                    val inWindow = when {
                        routeWindow != null && routeProgress != null -> routeProgress in routeWindow
                        routeWindow != null && routeProgress == null -> routeDistance != null && routeDistance <= 4.5
                        else -> true
                    }
                    val forward = routeProgress == null || routeProgress >= slotProgress - 0.18
                    val scopeAllowed = scope == MealScope.CORRIDOR ||
                        scope == MealScope.STOP_LOCAL ||
                        scope == MealScope.CURRENT_LOCAL
                    inWindow && forward && scopeAllowed
                }
                when {
                    ahead.isNotEmpty() -> ahead
                    else -> emptyList()
                }
            }
            TripPhase.PRE_DEPARTURE -> {
                val local = baseCandidatePool.filter { poi ->
                    val scope = scopeOf(poi)
                    scope == MealScope.SOURCE_LOCAL || scope == MealScope.CURRENT_LOCAL
                }
                when {
                    local.isNotEmpty() -> local
                    preferCityMatch && cityMatches.isNotEmpty() -> cityMatches
                    else -> emptyList()
                }
            }
        }
        if (phaseFilteredPool.isEmpty()) {
            cachePut(mealSelectionCache, mealCacheKey, emptyList())
            return emptyList()
        }

        val mealLower = meal.lowercase(Locale.US)
        val scored = phaseFilteredPool.map { poi ->
            val scope = scopeOf(poi)
            val (mealSuitability, mealReason) = mealSuitabilityScore(poi)
            val (scopeScore, scopeReason) = localityScopeScore(poi, scope)
            val (directionScore, directionReason) = directionScore(poi)
            val openScore = openNowScore(poi)
            val metadata = metadataScore(poi)
            val sourceQuality = sourceQualityScore(poi)
            val routeFit = routeScore(poi).coerceAtLeast(0.0)
            val distance = distanceScore(poi)
            val cuisineBonus = if (poi.tags["cuisine"].isNullOrBlank()) 0.2 else 0.82
            val final = (mealSuitability * 0.26) +
                (scopeScore * 0.28) +
                (distance * 0.18) +
                (directionScore * 0.12) +
                (openScore * 0.07) +
                (metadata * 0.05) +
                (sourceQuality * 0.04) +
                (routeFit * 0.02) +
                (cuisineBonus * 0.02)
            val confidence = when {
                tripPhase == TripPhase.EN_ROUTE -> (mealSuitability * 0.45) + (scopeScore * 0.3) + (directionScore * 0.25)
                else -> (mealSuitability * 0.42) + (scopeScore * 0.36) + (distance * 0.22)
            }.coerceIn(0.0, 1.0)
            val routeProgress = poi.tags["route_progress"]?.toDoubleOrNull()
            val directionFlag = if (routeProgress == null) "unknown" else if (routeProgress >= slotProgress - 0.03) "ahead" else "behind"
            val enrichedTags = poi.tags + mapOf(
                "selection_scope" to scope.name.lowercase(Locale.US),
                "selection_phase" to tripPhase.name.lowercase(Locale.US),
                "selection_meal_slot" to mealSlotId.ifBlank { meal.lowercase(Locale.US) },
                "selection_meal_reason" to mealReason,
                "selection_direction" to directionFlag,
                "selection_confidence" to String.format(Locale.US, "%.3f", confidence),
                "selection_anchor_scope" to (anchorScope?.name?.lowercase(Locale.US) ?: "auto"),
                "selection_anchor_lat" to slotLat?.let { String.format(Locale.US, "%.5f", it) }.orEmpty(),
                "selection_anchor_lon" to slotLon?.let { String.format(Locale.US, "%.5f", it) }.orEmpty(),
                "selection_anchor_progress" to String.format(Locale.US, "%.3f", slotProgress),
                "selection_score_breakdown" to "scope=${String.format(Locale.US, "%.2f", scopeScore)},meal=${String.format(Locale.US, "%.2f", mealSuitability)},dist=${String.format(Locale.US, "%.2f", distance)},dir=${String.format(Locale.US, "%.2f", directionScore)},open=${String.format(Locale.US, "%.2f", openScore)}",
                "selection_reason" to "$scopeReason|$directionReason",
            )
            ScoredMealCandidate(
                poi = poi.copy(tags = enrichedTags),
                score = final,
                confidence = confidence,
                mealSuitability = mealSuitability,
            )
        }.sortedByDescending { it.score }

        val mealSuitabilityThreshold = when (mealLower) {
            "breakfast" -> 0.7
            "lunch", "late lunch" -> 0.7
            "dinner" -> 0.7
            "snack" -> 0.6
            else -> 0.0
        }
        val mealAligned = if (tripPhase == TripPhase.EN_ROUTE && mealSuitabilityThreshold > 0.0) {
            val strongSignalsExist = scored.any { it.mealSuitability >= 0.9 }
            if (strongSignalsExist) {
                scored.filter { it.mealSuitability >= mealSuitabilityThreshold }
            } else {
                scored
            }
        } else {
            scored
        }

        val confidenceThreshold = when (tripPhase) {
            TripPhase.EN_ROUTE -> 0.6
            TripPhase.ARRIVED_DESTINATION, TripPhase.LOCAL_EXPLORATION -> 0.58
            TripPhase.PRE_DEPARTURE -> 0.5
        }
        val strict = mealAligned
            .filter { it.confidence >= confidenceThreshold }
            .map { it.poi }
            .distinctBy { "${it.name.lowercase(Locale.US)}|${it.area.lowercase(Locale.US)}" }
            .take(2)
        if (strict.isNotEmpty()) {
            cachePut(mealSelectionCache, mealCacheKey, strict)
            return strict
        }
        if (tripPhase == TripPhase.EN_ROUTE) {
            cachePut(mealSelectionCache, mealCacheKey, emptyList())
            return emptyList()
        }

        val relaxed = mealAligned
            .filter { it.confidence >= (confidenceThreshold - 0.18) }
            .map { it.poi }
            .filter { it.name.isNotBlank() }
            .filter { poi ->
                when (tripPhase) {
                    TripPhase.ARRIVED_DESTINATION, TripPhase.LOCAL_EXPLORATION ->
                        poi.tags["selection_scope"] in setOf("destination_local", "current_local", "stop_local")
                    else -> true
                }
            }
            .distinctBy { "${it.name.lowercase(Locale.US)}|${it.area.lowercase(Locale.US)}" }
            .take(1)
        cachePut(mealSelectionCache, mealCacheKey, relaxed)
        return relaxed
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
    ): List<String> = mealOptionsForDay(
        restaurants = restaurants,
        city = city,
        progress = progress,
        meal = meal,
        preferCityMatch = preferCityMatch,
        routeWindow = routeWindow,
        excludedCities = excludedCities,
        enrouteOnly = enrouteOnly,
    ).map { it.name.trim() }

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
                agendaEvents = day.agendaEvents.map { it.copy(dateIso = date.toString(), city = day.baseCity) },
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

    private fun extractValidatedRouteStops(
        rows: List<DayPlan>,
        restaurants: List<PoiPoint>,
        hospitals: List<PoiPoint>,
        repairs: List<PoiPoint>,
        fuel: List<PoiPoint>,
        hotels: List<PoiPoint>,
        touristSpots: List<PoiPoint>,
    ): List<PoiPoint> {
        val lookup = (restaurants + hospitals + repairs + fuel + hotels + touristSpots)
            .associateBy { it.id }
        return rows
            .flatMap { it.agendaEvents }
            .filter { event ->
                event.routeStop &&
                    event.geoValidated &&
                    event.timingValidated &&
                    event.lat != null &&
                    event.lon != null
            }
            .sortedBy { it.routeProgress ?: Double.MAX_VALUE }
            .mapNotNull { event ->
                when {
                    event.poiId.isNotBlank() -> lookup[event.poiId]
                    event.lat != null && event.lon != null -> PoiPoint(
                        id = event.poiName.ifBlank { "${event.title}-${event.startTime24}" },
                        name = event.poiName.ifBlank { event.title },
                        lat = event.lat,
                        lon = event.lon,
                        category = event.type,
                        area = event.city,
                        tags = buildMap {
                            put("route_progress", event.routeProgress?.let { String.format(Locale.US, "%.3f", it) }.orEmpty())
                            put("eta_min", event.etaMin?.toString().orEmpty())
                        }.filterValues { it.isNotBlank() },
                    )
                    else -> null
                }
            }
            .distinctBy { "${it.name.lowercase(Locale.US)}|${round4(it.lat)}|${round4(it.lon)}" }
            .take(8)
    }

    private fun rerouteThroughSelectedStops(
        baseRoute: RoutePayload,
        source: GeoPoint,
        viaPoints: List<GeoPoint>,
        destination: GeoPoint,
        selectedStops: List<PoiPoint>,
        osrmUrl: String,
    ): RoutePayload {
        if (selectedStops.isEmpty()) return baseRoute
        val waypointCandidates = mutableListOf<Pair<GeoPoint, Double>>()
        viaPoints.forEach { point ->
            waypointCandidates += point to estimateRouteProgress(baseRoute.polyline, point.lat, point.lon, source, destination)
        }
        selectedStops.forEach { poi ->
            waypointCandidates += GeoPoint(poi.name, poi.lat, poi.lon) to (
                poi.tags["route_progress"]?.toDoubleOrNull()
                    ?: estimateRouteProgress(baseRoute.polyline, poi.lat, poi.lon, source, destination)
                )
        }
        val waypoints = waypointCandidates
            .sortedBy { it.second }
            .map { it.first }
            .distinctBy { "${round4(it.lat)}|${round4(it.lon)}" }
        if (waypoints.isEmpty()) return baseRoute
        val reroutePoints = listOf(source) + waypoints + listOf(destination)
        return routeWithWaypoints(reroutePoints, osrmUrl)
    }

    private fun estimateRouteProgress(
        routePolyline: List<Pair<Double, Double>>,
        lat: Double,
        lon: Double,
        source: GeoPoint,
        destination: GeoPoint,
    ): Double {
        if (routePolyline.size >= 2) {
            val reducedPolyline = samplePolyline(routePolyline, samples = min(60, routePolyline.size.coerceAtLeast(2)))
            val indexedPolyline = reducedPolyline.mapIndexed { idx, point -> idx to point }
            val denom = (indexedPolyline.size - 1).coerceAtLeast(1).toDouble()
            val nearestIdx = indexedPolyline.minByOrNull { (_, point) ->
                haversineKm(lat, lon, point.first, point.second)
            }?.first ?: 0
            return (nearestIdx.toDouble() / denom).coerceIn(0.0, 1.0)
        }
        val dSrc = haversineKm(lat, lon, source.lat, source.lon)
        val dDst = haversineKm(lat, lon, destination.lat, destination.lon)
        return if (dSrc + dDst <= 0.1) {
            0.5
        } else {
            (dSrc / (dSrc + dDst)).coerceIn(0.0, 1.0)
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

    private fun retrievalStateHintsFromCities(cities: List<String>): List<String> {
        if (cities.isEmpty()) return emptyList()
        val cityToState = mapOf(
            "bengaluru" to "Karnataka",
            "bangalore" to "Karnataka",
            "mysuru" to "Karnataka",
            "mysore" to "Karnataka",
            "mangaluru" to "Karnataka",
            "udupi" to "Karnataka",
            "hubballi" to "Karnataka",
            "hampi" to "Karnataka",
            "chennai" to "Tamil Nadu",
            "coimbatore" to "Tamil Nadu",
            "madurai" to "Tamil Nadu",
            "mumbai" to "Maharashtra",
            "pune" to "Maharashtra",
            "nagpur" to "Maharashtra",
            "nashik" to "Maharashtra",
            "hyderabad" to "Telangana",
            "warangal" to "Telangana",
            "kochi" to "Kerala",
            "munnar" to "Kerala",
            "trivandrum" to "Kerala",
            "thiruvananthapuram" to "Kerala",
            "delhi" to "Delhi",
            "jaipur" to "Rajasthan",
            "goa" to "Goa",
        )
        return cities
            .map { normalizeCityKey(it) }
            .mapNotNull { cityToState[it] }
            .distinct()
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

    private suspend fun rewriteNotesWithLoraStyle(
        rows: List<DayPlan>,
        ollamaUrl: String,
        loraModel: String,
        ollamaNumCtx: Int,
        ollamaNumKeep: Int,
        lowPowerMode: Boolean,
        fallbackHint: String?,
    ): Pair<List<DayPlan>, Boolean> {
        if (rows.isEmpty() || loraModel.isBlank()) return rows to false
        return runCatching {
            val notesPayload = JSONArray().apply {
                rows.forEach { day ->
                    put(
                        JSONObject().apply {
                            put("day", day.day)
                            put("base_city", day.baseCity)
                            put("notes", JSONArray(day.notes))
                        },
                    )
                }
            }
            val prompt = buildString {
                appendLine("You are a style rewriter for travel itinerary notes.")
                appendLine("Hard rules:")
                appendLine("1) Do not add new POIs, prices, times, schedules, or facts.")
                appendLine("2) Rewrite only for concise style.")
                appendLine("3) Preserve day numbers and keep max 3 notes per day.")
                appendLine("4) Return strict JSON only:")
                appendLine("{\"days\":[{\"day\":1,\"notes\":[\"...\"]}]}")
                appendLine("Input JSON:")
                appendLine(notesPayload.toString())
                appendLine("Output JSON:")
            }
            val reqBody = JSONObject().apply {
                put("model", loraModel)
                put("prompt", prompt)
                put("stream", false)
                put("keep_alive", "15m")
                put("options", JSONObject().apply {
                    put("temperature", 0.2)
                    put("num_predict", if (lowPowerMode) 180 else 260)
                    put("num_ctx", ollamaNumCtx.coerceIn(512, 4096))
                    put("num_keep", ollamaNumKeep.coerceIn(64, 512))
                    put("top_k", 40)
                    put("top_p", 0.9)
                    put("repeat_penalty", 1.08)
                    put("num_thread", Runtime.getRuntime().availableProcessors().coerceIn(2, 6))
                })
            }.toString().toRequestBody(jsonType)
            val req = Request.Builder()
                .url(ollamaUrl)
                .header("User-Agent", userAgent)
                .post(reqBody)
                .build()

            val responseText = http.newCall(req).execute().use { response ->
                if (!response.isSuccessful) return rows to false
                val bodyText = response.body?.string().orEmpty()
                val root = runCatching { JSONObject(bodyText) }.getOrNull() ?: return rows to false
                root.optString("response").ifBlank { bodyText }
            }
            val parsed = extractJsonObject(responseText) ?: return rows to false
            val dayArr = parsed.optJSONArray("days") ?: return rows to false
            val byDay = mutableMapOf<Int, List<String>>()
            for (i in 0 until dayArr.length()) {
                val row = dayArr.optJSONObject(i) ?: continue
                val dayNo = row.optInt("day", -1)
                if (dayNo <= 0) continue
                val candidateNotes = mutableListOf<String>()
                val notes = row.optJSONArray("notes") ?: JSONArray()
                for (n in 0 until notes.length()) {
                    val line = notes.optString(n).trim()
                    if (line.isNotBlank()) candidateNotes += line
                }
                if (candidateNotes.isNotEmpty()) {
                    byDay[dayNo] = candidateNotes
                }
            }
            val styled = rows.map { day ->
                val proposed = byDay[day.day].orEmpty()
                val safeNotes = safeStyleRewriteNotes(
                    original = day.notes,
                    proposed = proposed,
                )
                day.copy(notes = safeNotes)
            }
            val changed = styled.zip(rows).any { (a, b) -> a.notes != b.notes }
            if (changed && fallbackHint == "offline-model-not-installed") {
                Log.d(TAG, "LoRA style pass applied while offline base model is not installed.")
            }
            styled to changed
        }.getOrElse { rows to false }
    }

    private fun safeStyleRewriteNotes(
        original: List<String>,
        proposed: List<String>,
    ): List<String> {
        if (proposed.isEmpty()) {
            return original
        }
        val originalTokenSet = noteTokenSet(original.joinToString(" "))
        val accepted = proposed.map { it.trim() }.filter { it.isNotBlank() }.filter { line ->
            val tokens = noteTokenSet(line)
            if (tokens.isEmpty() || originalTokenSet.isEmpty()) {
                true
            } else {
                val overlap = tokens.count { originalTokenSet.contains(it) }.toDouble() / tokens.size.toDouble()
                overlap >= 0.35
            }
        }.take(3)
        return when {
            accepted.isNotEmpty() -> accepted
            else -> original.take(3)
        }
    }

    private fun noteTokenSet(value: String): Set<String> =
        Regex("[A-Za-z][A-Za-z0-9'_-]{2,}")
            .findAll(value.lowercase(Locale.US))
            .map { it.value }
            .toSet()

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
        val geometryReliable: Boolean,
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

    private enum class AgendaEventKind {
        Travel,
        Meal,
        Sightseeing,
        HotelCheckIn,
        HotelStay,
    }

    private enum class DaySlot {
        Morning,
        Afternoon,
        Evening,
    }

    private enum class MealScope {
        SOURCE_LOCAL,
        STOP_LOCAL,
        CORRIDOR,
        DESTINATION_LOCAL,
        CURRENT_LOCAL,
        UNKNOWN,
    }

    private data class AgendaEvent(
        val kind: AgendaEventKind,
        val startMin: Int,
        val endMin: Int,
        val title: String,
        val detail: String,
        val slotHint: DaySlot?,
        val sortOrder: Int,
        val poi: PoiPoint? = null,
        val routeStop: Boolean = false,
        val geoValidated: Boolean = false,
        val timingValidated: Boolean = true,
    )

    private data class ScoredMealCandidate(
        val poi: PoiPoint,
        val score: Double,
        val confidence: Double,
        val mealSuitability: Double,
    )

    private data class AgendaTravelSegment(
        val fromCity: String,
        val toCity: String,
        val travelMinutes: Int,
        val modeLabel: String,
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
