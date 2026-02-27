package com.tararumpum.mobile.planner

import android.content.Context
import android.net.Uri
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.tararumpum.mobile.data.EndpointSettings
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
import java.time.LocalDate
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.TimeUnit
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
    private val onDeviceLock = Any()
    private val cacheLock = Any()
    private val adaptiveTuner = AdaptivePlannerTuner()
    private val geocodeCache = linkedMapLru<GeoPoint>(128)
    private val routeCache = linkedMapLru<RoutePayload>(64)
    private val overpassCache = linkedMapLru<List<PoiPoint>>(320)
    private val planCache = linkedMapLru<ItineraryPlan>(24)
    private val weatherCache = linkedMapLru<Map<String, WeatherProfile>>(128)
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

    suspend fun generate(request: TripRequest, endpointSettings: EndpointSettings): ItineraryPlan =
        withContext(Dispatchers.IO) {
            val requestStartNs = System.nanoTime()
            val adaptiveProfile = adaptiveTuner.currentProfile()
            var geocodeMs = 0L
            var routeMs = 0L
            var poiMs = 0L
            var ragMs = 0L
            var llmMs = 0L
            var weatherMs = 0L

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
            val llamaCppGpuLayers = defaultLlamaCppGpuLayers.coerceIn(0, 120)
            val llamaCppThreads = if (defaultLlamaCppThreads > 0) {
                defaultLlamaCppThreads.coerceIn(1, 16)
            } else {
                Runtime.getRuntime().availableProcessors().coerceIn(2, 8)
            }
            val ollamaNumCtx = endpointSettings.ollamaNumCtx?.toIntOrNull()?.coerceIn(512, 8192) ?: defaultOllamaNumCtx
            val ollamaNumKeep = endpointSettings.ollamaNumKeep?.toIntOrNull()?.coerceIn(64, 1024) ?: defaultOllamaNumKeep
            val tunedOllamaNumCtx = (ollamaNumCtx * adaptiveProfile.ollamaCtxScale).toInt().coerceIn(512, 8192)
            val keepByRatio = (tunedOllamaNumCtx * adaptiveProfile.ollamaKeepRatio).toInt().coerceIn(64, 1024)
            val tunedOllamaNumKeep = when (adaptiveProfile.mode) {
                "quality" -> maxOf(ollamaNumKeep, keepByRatio)
                else -> minOf(ollamaNumKeep, keepByRatio)
            }.coerceIn(64, (tunedOllamaNumCtx - 64).coerceAtLeast(64))
            val onDeviceModelUrl = endpointSettings.onDeviceModelUrl?.ifBlank { null } ?: defaultOnDeviceModelUrl
            val onDeviceModelFile = endpointSettings.onDeviceModelFile?.ifBlank { null } ?: defaultOnDeviceModelFile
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

            val routePoints = listOf(source) + viaPoints + destination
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
            val ragStartNs = System.nanoTime()
            val ragGrounding = retrieveGroundedRagInsights(
                source = source.name,
                destination = destination.name,
                viaCities = viaPoints.map { it.name },
                interests = request.interests,
                startDate = request.startDate,
                dayPlanHints = deterministic,
                routeTopK = adaptiveProfile.ragTopK,
                stopTopK = 2,
                maxStopFacts = 2,
            )
            val ragInsights = ragGrounding.routeFacts
            ragMs = elapsedMs(ragStartNs)

            val installedOnDeviceModelPath = OnDeviceModelStore.installedModelPath(context, onDeviceModelFile)
            val llmStartNs = System.nanoTime()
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
                        destination = destination.name,
                        recommendedDays = recommendedDays,
                        pace = pace,
                        touristSpots = destinationSpots,
                        enrouteRestaurants = restaurants,
                        enrouteHospitals = hospitals,
                        ragGrounding = ragGrounding,
                        allowedActivities = allowedActivities,
                        modelPath = installedOnDeviceModelPath,
                        modelFileName = onDeviceModelFile,
                        llamaCppBinPath = llamaCppBinPath,
                        llamaCppGpuLayers = llamaCppGpuLayers,
                        llamaCppThreads = llamaCppThreads,
                        numPredict = adaptiveProfile.llmNumPredict,
                    )
                }?.takeIf { it.dayPlan != null } ?: if (ollamaReachable) {
                    withTimeoutOrNull(adaptiveProfile.llmFallbackTimeoutMs) {
                        tryGenerateLlamaDayPlan(
                            request = request,
                            destination = destination.name,
                            recommendedDays = recommendedDays,
                            pace = pace,
                            touristSpots = destinationSpots,
                            enrouteRestaurants = restaurants,
                            enrouteHospitals = hospitals,
                            ragGrounding = ragGrounding,
                            allowedActivities = allowedActivities,
                            ollamaUrl = ollamaUrl,
                            preferredModel = llamaModel,
                            ollamaNumCtx = tunedOllamaNumCtx,
                            ollamaNumKeep = tunedOllamaNumKeep,
                            numPredict = adaptiveProfile.llmNumPredict,
                            samplingTopK = adaptiveProfile.samplingTopK,
                            samplingTopP = adaptiveProfile.samplingTopP,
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
        cacheGet(geocodeCache, cacheKey)?.let { return it }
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
        cacheGet(routeCache, routeCacheKey)?.let { return it }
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
    ): List<PoiPoint> {
        val categories = selectorToOfflineCategories(selector)
        val offline = offlinePoiIndex.queryNear(
            lat = lat,
            lon = lon,
            categories = categories,
            radiusM = radiusM,
            limit = limit,
        )
        val enoughOffline = offline.size >= minOf(limit, 4)
        if (enoughOffline) {
            return offline.take(limit)
        }
        val online = queryOverpass(lat, lon, selector, radiusM, limit, overpassEndpoints)
        return mergePoiLists(offline, online, limit)
    }

    private suspend fun queryPoisAlongRoute(
        polyline: List<Pair<Double, Double>>,
        selector: String,
        radiusM: Int,
        routeSamples: Int,
        limit: Int,
        overpassEndpoints: List<String>,
    ): List<PoiPoint> = coroutineScope {
        if (polyline.isEmpty()) {
            return@coroutineScope emptyList()
        }
        val categories = selectorToOfflineCategories(selector)
        val offline = offlinePoiIndex.queryAlongRoute(
            polyline = polyline,
            categories = categories,
            radiusM = radiusM,
            samples = routeSamples,
            limit = limit,
        )
        val enoughOffline = offline.size >= minOf(limit, 5)
        if (enoughOffline) {
            return@coroutineScope offline.take(limit)
        }
        val samples = samplePolyline(polyline, routeSamples)
        val perSampleLimit = maxOf(3, (limit / samples.size.coerceAtLeast(1)) + 2)
        val batches = samples.map { (lat, lon) ->
            async { queryOverpass(lat, lon, selector, radiusM, perSampleLimit, overpassEndpoints) }
        }.awaitAll()

        val all = mutableListOf<PoiPoint>()
        val seen = linkedSetOf<String>()
        for (batch in batches) {
            for (poi in batch) {
                if (seen.add(poi.id)) {
                    all.add(poi)
                }
                if (all.size >= limit) {
                    return@coroutineScope mergePoiLists(offline, all, limit)
                }
            }
        }
        mergePoiLists(offline, all, limit)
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
        cacheGet(overpassCache, cacheKey)?.let { return it.take(limit) }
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
        source: String,
        destination: String,
        viaCities: List<String>,
        interests: List<String>,
        startDate: LocalDate,
        dayPlanHints: List<DayPlan>,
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
        return ragStore.retrieveGrounded(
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
        destination: String,
        recommendedDays: Int,
        pace: String,
        touristSpots: List<PoiPoint>,
        enrouteRestaurants: List<PoiPoint>,
        enrouteHospitals: List<PoiPoint>,
        ragGrounding: FileRagStore.GroundingBundle,
        allowedActivities: List<String>,
    ): JSONObject {
        val spots = touristSpots.map { it.name }.distinct().take(12)
        val restaurantContext = enrouteRestaurants.take(8).map { poi ->
            JSONObject().apply {
                put("name", poi.name)
                put("eta_min", poi.tags["eta_min"]?.toIntOrNull() ?: -1)
                put("dishes", poi.tags["recommended_dishes"].orEmpty())
            }
        }
        val hospitalContext = enrouteHospitals.take(6).map { poi ->
            JSONObject().apply {
                put("name", poi.name)
                put("eta_min", poi.tags["eta_min"]?.toIntOrNull() ?: -1)
                put("phone", poiPhoneFromTags(poi.tags).orEmpty())
            }
        }
        val routeFacts = ragGrounding.routeFacts.take(8).map { fact ->
            JSONObject().apply {
                put("fact_id", fact.factId)
                put("city", fact.city)
                put("source", fact.source)
                put("text", fact.content)
            }
        }
        val stopFactOptions = ragGrounding.stopFacts.entries.take(50).map { (key, facts) ->
            val day = key.removePrefix("d").substringBefore(":").toIntOrNull() ?: -1
            val activityKey = key.substringAfter(":", "")
            JSONObject().apply {
                put("day", day)
                put("activity", activityKey)
                put("fact_ids", JSONArray(facts.map { it.factId }))
            }
        }
        val factLibrary = ragGrounding.factLookup.values.take(64).map { fact ->
            JSONObject().apply {
                put("fact_id", fact.factId)
                put("text", fact.content)
            }
        }

        return JSONObject().apply {
            put(
                "system",
                "You are an India travel planner. Return only valid JSON. " +
                    "Use only allowed_activities for morning/afternoon/evening. " +
                    "Use only fact IDs from grounding options. Never invent places.",
            )
            put("task", "Generate day-wise itinerary.")
            put(
                "input",
                JSONObject().apply {
                    put("source", request.source)
                    put("destination", destination)
                    put("days", recommendedDays)
                    put("pace", pace)
                    put("interests", JSONArray(request.interests))
                    put("candidate_spots", JSONArray(spots))
                    put("enroute_restaurants", JSONArray(restaurantContext))
                    put("enroute_hospitals", JSONArray(hospitalContext))
                    put("allowed_activities", JSONArray(allowedActivities.take(80)))
                    put("route_facts", JSONArray(routeFacts))
                    put("stop_fact_options", JSONArray(stopFactOptions))
                    put("fact_library", JSONArray(factLibrary))
                },
            )
            put(
                "output_schema",
                JSONObject().apply {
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
        destination: String,
        recommendedDays: Int,
        pace: String,
        touristSpots: List<PoiPoint>,
        enrouteRestaurants: List<PoiPoint>,
        enrouteHospitals: List<PoiPoint>,
        ragGrounding: FileRagStore.GroundingBundle,
        allowedActivities: List<String>,
        modelPath: String?,
        modelFileName: String,
        llamaCppBinPath: String,
        llamaCppGpuLayers: Int,
        llamaCppThreads: Int,
        numPredict: Int,
    ): LlmResult {
        if (modelPath.isNullOrBlank()) {
            return LlmResult(dayPlan = null, modelName = null)
        }
        return try {
            val promptJson = buildLlmPromptJson(
                request = request,
                destination = destination,
                recommendedDays = recommendedDays,
                pace = pace,
                touristSpots = touristSpots,
                enrouteRestaurants = enrouteRestaurants,
                enrouteHospitals = enrouteHospitals,
                ragGrounding = ragGrounding,
                allowedActivities = allowedActivities,
            )
            val prompt = buildString {
                append("Return only JSON. No markdown or explanation.\n")
                append("Schema root key must be day_plan.\n")
                append(promptJson.toString())
            }
            val useLlamaCpp = modelPath.lowercase(Locale.US).endsWith(".gguf") && llamaCppBinPath.isNotBlank()
            if (useLlamaCpp) {
                val rawLlamaCpp = llamaCppGenerateResponse(
                    binaryPath = llamaCppBinPath,
                    modelPath = modelPath,
                    prompt = prompt,
                    numPredict = numPredict,
                    numCtx = 2048,
                    threads = llamaCppThreads,
                    gpuLayers = llamaCppGpuLayers,
                )
                if (!rawLlamaCpp.isNullOrBlank()) {
                    val parsed = parseDayPlanFromLlmText(rawLlamaCpp, destination, recommendedDays)
                    if (parsed != null) {
                        val label = "llama.cpp:${File(modelPath).name}"
                        return LlmResult(dayPlan = parsed.dayPlan, modelName = label, dayFactIds = parsed.dayFactIds)
                    }
                }
            }
            val raw = onDeviceGenerateResponse(modelPath, prompt) ?: return LlmResult(dayPlan = null, modelName = null)
            val parsed = parseDayPlanFromLlmText(raw, destination, recommendedDays)
                ?: return LlmResult(dayPlan = null, modelName = null)
            val modelLabel = "mediapipe:${File(modelFileName).name}"
            LlmResult(dayPlan = parsed.dayPlan, modelName = modelLabel, dayFactIds = parsed.dayFactIds)
        } catch (_: Throwable) {
            LlmResult(dayPlan = null, modelName = null)
        }
    }

    private fun onDeviceGenerateResponse(modelPath: String, prompt: String): String? {
        val inference = getOrCreateOnDeviceInference(modelPath) ?: return null
        return try {
            inference.generateResponse(prompt).takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    private fun llamaCppGenerateResponse(
        binaryPath: String,
        modelPath: String,
        prompt: String,
        numPredict: Int,
        numCtx: Int,
        threads: Int,
        gpuLayers: Int,
    ): String? {
        return try {
            val bin = File(binaryPath)
            if (!bin.exists() || !bin.canExecute()) {
                return null
            }
            val args = mutableListOf<String>().apply {
                add(bin.absolutePath)
                add("-m")
                add(modelPath)
                add("-p")
                add(prompt)
                add("-n")
                add(numPredict.coerceIn(64, 192).toString())
                add("--ctx-size")
                add(numCtx.coerceIn(1024, 4096).toString())
                add("--temp")
                add("0.2")
                add("--top-k")
                add("40")
                add("--top-p")
                add("0.9")
                add("--repeat-penalty")
                add("1.05")
                add("--no-display-prompt")
                add("-t")
                add(threads.coerceIn(1, 16).toString())
                if (gpuLayers > 0) {
                    add("-ngl")
                    add(gpuLayers.coerceIn(1, 120).toString())
                }
            }
            val process = ProcessBuilder(args)
                .redirectErrorStream(true)
                .start()
            val output = StringBuilder()
            process.inputStream.bufferedReader().use { reader ->
                val finished = process.waitFor(18, TimeUnit.SECONDS)
                output.append(reader.readText())
                if (!finished) {
                    process.destroy()
                    if (process.isAlive) {
                        process.destroyForcibly()
                    }
                }
            }
            output.toString().takeIf { it.isNotBlank() }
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
            val backendOrder = listOf("GPU", "NNAPI", "CPU")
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
        destination: String,
        recommendedDays: Int,
        pace: String,
        touristSpots: List<PoiPoint>,
        enrouteRestaurants: List<PoiPoint>,
        enrouteHospitals: List<PoiPoint>,
        ragGrounding: FileRagStore.GroundingBundle,
        allowedActivities: List<String>,
        ollamaUrl: String,
        preferredModel: String,
        ollamaNumCtx: Int,
        ollamaNumKeep: Int,
        numPredict: Int,
        samplingTopK: Int,
        samplingTopP: Double,
        fallbackHint: String? = null,
    ): LlmResult {
        val candidateModels = linkedSetOf<String>().apply {
            add(preferredModel.ifBlank { defaultLlamaModel })
            if (defaultLoraModel.isNotBlank()) {
                add(defaultLoraModel)
            }
            add("gemma3:1b")
            add(defaultLlamaModel)
            add("gemma3:12b")
            if (fallbackHint == "offline-model-not-installed") {
                add("llama3.2:1b")
            }
            add("llama3.2:1b")
        }.map { it.trim() }.filter { it.isNotBlank() }.take(5)

        val promptJson = buildLlmPromptJson(
            request = request,
            destination = destination,
            recommendedDays = recommendedDays,
            pace = pace,
            touristSpots = touristSpots,
            enrouteRestaurants = enrouteRestaurants,
            enrouteHospitals = enrouteHospitals,
            ragGrounding = ragGrounding,
            allowedActivities = allowedActivities,
        )
        val prompt = buildString {
            append("Return only JSON. No markdown or explanation.\n")
            append("Schema root key must be day_plan.\n")
            append(promptJson.toString())
        }

        for (model in candidateModels) {
            try {
                val reqBody = JSONObject().apply {
                    put("model", model)
                    put("prompt", prompt)
                    put("stream", false)
                    put("keep_alive", "20m")
                    put("options", JSONObject().apply {
                        put("temperature", 0.2)
                        put("num_predict", numPredict.coerceIn(64, 160))
                        put("num_ctx", ollamaNumCtx.coerceIn(512, 8192))
                        put("num_keep", ollamaNumKeep.coerceIn(64, 1024))
                        put("top_k", samplingTopK.coerceIn(8, 128))
                        put("top_p", samplingTopP.coerceIn(0.7, 0.98))
                        put("repeat_penalty", 1.05)
                        put("num_thread", Runtime.getRuntime().availableProcessors().coerceIn(2, 8))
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
                    val body = JSONObject(handled.body?.string().orEmpty())
                    val text = body.optString("response")
                    val parsed = parseDayPlanFromLlmText(text, destination, recommendedDays) ?: return@use
                    return LlmResult(dayPlan = parsed.dayPlan, modelName = model, dayFactIds = parsed.dayFactIds)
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
                "Option 2: ${alt.getOrElse(0) { "-" }}; Option 3: ${alt.getOrElse(1) { alt.getOrElse(0) { "-" } }}"
            }
        }

        fun primaryWithOptions(primary: String, options: List<String>): String {
            val extras = optionText(options)
            return if (extras.isBlank()) primary else "$primary ($extras)"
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
                val breakfastHour = (startHour + (driveHours * 0.35).coerceAtLeast(1.2)).coerceAtMost(11.0)
                val arrivalHour = startHour + driveHours
                val checkInHour = (arrivalHour + 0.5).coerceAtLeast(13.0)
                val lunchHour = if (checkInHour <= 14.0) 14.0 else (checkInHour + 0.4).coerceAtMost(15.5)

                morningLines += "${hourLabel(startHour)} Journey start: $sourceCity -> ${day.baseCity}"
                morningLines += "${hourLabel(breakfastHour)} Breakfast stop: ${primaryWithOptions(breakfastOptions.first(), breakfastOptions)}"
                morningLines += "${hourLabel((breakfastHour + 1.5).coerceAtMost(12.0))} Quick stop: $morningPlace$morningHint"

                afternoonLines += "${hourLabel(arrivalHour)} Reach ${day.baseCity} • check-in window starts $checkIn"
                afternoonLines += "${hourLabel(lunchHour)} Lunch at ${primaryWithOptions(lunchOptions.first(), lunchOptions)}"
                afternoonLines += if (driveHours > 4.5) {
                    "${hourLabel((lunchHour + 1.2).coerceAtMost(17.0))} Rest at hotel or light visit: $afternoonPlace$afternoonHint"
                } else {
                    "${hourLabel((lunchHour + 1.1).coerceAtMost(17.0))} Explore: $afternoonPlace$afternoonHint"
                }

                eveningLines += "18:30 Explore: $eveningPlace$eveningHint"
                eveningLines += "20:00 Dinner at ${primaryWithOptions(dinnerOptions.first(), dinnerOptions)}"
                eveningLines += "21:30 Stay options: $hotelSummary • Check-out $checkOut"
            } else {
                morningLines += "08:30 Breakfast at ${primaryWithOptions(breakfastOptions.first(), breakfastOptions)}"
                morningLines += "10:00 Excursion: $morningPlace$morningHint"

                afternoonLines += "13:00 Lunch at ${primaryWithOptions(lunchOptions.first(), lunchOptions)}"
                afternoonLines += "15:00 Continue: $afternoonPlace$afternoonHint"
                afternoonLines += "16:30 Optional: Rest at hotel or continue local exploration"

                eveningLines += "18:30 Explore: $eveningPlace$eveningHint"
                eveningLines += "20:00 Dinner at ${primaryWithOptions(dinnerOptions.first(), dinnerOptions)}"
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
    ): List<String> {
        val cityKey = normalizeCityKey(city)
        val cityMatches = restaurants.filter { poi ->
            val poiCity = normalizeCityKey(poi.tags["city"].orEmpty())
            val areaMatch = normalizeCityKey(poi.area).contains(cityKey)
            val nameMatch = normalizeCityKey(poi.name).contains(cityKey)
            (cityKey.isNotBlank() && (poiCity == cityKey || areaMatch || nameMatch))
        }
        val pool = (if (preferCityMatch && cityMatches.isNotEmpty()) cityMatches else restaurants)
            .filter { it.name.isNotBlank() && !it.name.equals("Nearby option", ignoreCase = true) }
            .distinctBy { "${it.name.lowercase(Locale.US)}|${it.area.lowercase(Locale.US)}" }
        if (pool.isEmpty()) {
            val mealLabel = meal.replaceFirstChar { it.uppercaseChar() }
            return listOf(
                "Local $mealLabel place in $city",
                "$city $mealLabel kitchen",
                "$city travelers $mealLabel stop",
            )
        }
        val targetEta = when (meal.lowercase(Locale.US)) {
            "breakfast" -> 120
            "lunch" -> 300
            else -> 540
        }
        val ranked = pool.sortedBy { poi ->
            val p = poi.tags["route_progress"]?.toDoubleOrNull()
            val progressScore = if (p != null) abs(p - progress) else 0.35
            val eta = poi.tags["eta_min"]?.toIntOrNull() ?: targetEta
            val etaScore = abs(eta - targetEta) / 1000.0
            progressScore + etaScore
        }
        val mealLabel = meal.replaceFirstChar { it.uppercaseChar() }
        val out = ranked
            .map { it.name.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(3)
            .toMutableList()
        val fallbackPool = listOf(
            "Local $mealLabel place in $city",
            "$city $mealLabel kitchen",
            "$city traveler $mealLabel stop",
        )
        fallbackPool.forEach { candidate ->
            if (out.size < 3 && out.none { it.equals(candidate, ignoreCase = true) }) {
                out += candidate
            }
        }
        while (out.size < 3) {
            out += "Local $mealLabel option ${out.size + 1}"
        }
        return out.take(3)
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
            append("v9|")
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
}
