package com.tararumpum.mobile.planner

import android.content.Context
import android.net.Uri
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.tararumpum.mobile.data.EndpointSettings
import com.tararumpum.mobile.model.DayPlan
import com.tararumpum.mobile.model.GeoPoint
import com.tararumpum.mobile.model.ItineraryPlan
import com.tararumpum.mobile.model.PoiPoint
import com.tararumpum.mobile.model.RagInsight
import com.tararumpum.mobile.model.TravelOption
import com.tararumpum.mobile.model.TravelSegment
import com.tararumpum.mobile.model.TripRequest
import com.tararumpum.mobile.model.TripSummary
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.TimeUnit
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
    private val defaultOnDeviceModelUrl: String,
    private val defaultOnDeviceModelFile: String,
    private val userAgent: String,
) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .callTimeout(9, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val ragDocs: List<RagDoc> by lazy { loadRagDocs() }
    private val onDeviceLock = Any()
    private val cacheLock = Any()
    private val geocodeCache = linkedMapLru<GeoPoint>(128)
    private val routeCache = linkedMapLru<RoutePayload>(64)
    private val overpassCache = linkedMapLru<List<PoiPoint>>(320)
    @Volatile private var onDeviceInference: LlmInference? = null
    @Volatile private var onDeviceModelPath: String? = null

    suspend fun generate(request: TripRequest, endpointSettings: EndpointSettings): ItineraryPlan =
        withContext(Dispatchers.IO) {
            val nominatimUrl = ensureHttpUrl(endpointSettings.nominatimUrl, defaultNominatimUrl)
            val osrmUrl = ensureHttpUrl(endpointSettings.osrmUrl, defaultOsrmUrl)
            val overpassEndpoints = parseHttpUrlCsv(
                endpointSettings.overpassEndpointsCsv,
                defaultOverpassEndpointsCsv,
            )
            val ollamaUrl = ensureHttpUrl(endpointSettings.ollamaUrl, defaultOllamaUrl)
            val llamaModel = endpointSettings.llamaModel?.ifBlank { null }?.take(64) ?: defaultLlamaModel
            val onDeviceModelUrl = endpointSettings.onDeviceModelUrl?.ifBlank { null } ?: defaultOnDeviceModelUrl
            val onDeviceModelFile = endpointSettings.onDeviceModelFile?.ifBlank { null } ?: defaultOnDeviceModelFile
            val sourceCity = request.source.trim().take(120)
            val destinationCity = request.destination.trim().take(120)
            if (sourceCity.isBlank() || destinationCity.isBlank()) {
                throw IllegalArgumentException("Source and destination are required.")
            }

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
            val source = geoBundle.source
            val destination = geoBundle.destination
            val viaPoints = geoBundle.viaPoints

            val routePoints = listOf(source) + viaPoints + destination
            val route = routeWithWaypoints(routePoints, osrmUrl)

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

            val routeSamples = when {
                route.distanceKm < 220 -> 3
                route.distanceKm < 520 -> 4
                else -> 5
            }
            val poiBundle = coroutineScope {
                val spotsDeferred = async {
                    queryCityPois(
                        lat = destination.lat,
                        lon = destination.lon,
                        selector = "\"tourism\"~\"attraction|museum|viewpoint|theme_park|zoo\"",
                        radiusM = 10000,
                        limit = 14,
                        overpassEndpoints = overpassEndpoints,
                    )
                }
                val hotelsDeferred = async {
                    queryCityPois(
                        lat = destination.lat,
                        lon = destination.lon,
                        selector = "\"tourism\"~\"hotel|guest_house|hostel\"",
                        radiusM = 9000,
                        limit = 8,
                        overpassEndpoints = overpassEndpoints,
                    )
                }
                val foodDeferred = async {
                    queryPoisAlongRoute(
                        polyline = route.polyline,
                        selector = "\"amenity\"~\"restaurant|cafe|fast_food\"",
                        radiusM = 2800,
                        routeSamples = routeSamples,
                        limit = 10,
                        overpassEndpoints = overpassEndpoints,
                    )
                }
                val hospitalDeferred = async {
                    queryPoisAlongRoute(
                        polyline = route.polyline,
                        selector = "\"amenity\"~\"hospital|clinic\"",
                        radiusM = 4200,
                        routeSamples = routeSamples,
                        limit = 8,
                        overpassEndpoints = overpassEndpoints,
                    )
                }
                val repairDeferred = async {
                    queryPoisAlongRoute(
                        polyline = route.polyline,
                        selector = "\"shop\"=\"car_repair\"",
                        radiusM = 4200,
                        routeSamples = routeSamples,
                        limit = 8,
                        overpassEndpoints = overpassEndpoints,
                    )
                }
                val fuelDeferred = async {
                    queryPoisAlongRoute(
                        polyline = route.polyline,
                        selector = "\"amenity\"=\"fuel\"",
                        radiusM = 4200,
                        routeSamples = routeSamples,
                        limit = 8,
                        overpassEndpoints = overpassEndpoints,
                    )
                }
                PoiBundle(
                    destinationSpots = spotsDeferred.await(),
                    hotels = hotelsDeferred.await(),
                    foodStopsRaw = foodDeferred.await(),
                    hospitalsRaw = hospitalDeferred.await(),
                    repairsRaw = repairDeferred.await(),
                    fuelRaw = fuelDeferred.await(),
                )
            }
            val destinationSpots = poiBundle.destinationSpots
            val hotels = poiBundle.hotels
            val foodStopsRaw = poiBundle.foodStopsRaw
            val hospitalsRaw = poiBundle.hospitalsRaw
            val repairsRaw = poiBundle.repairsRaw
            val fuelRaw = poiBundle.fuelRaw

            val restaurants = enrichFoodStops(filterEnroutePoints(foodStopsRaw, source, destination, route.distanceKm))
            val hospitals = filterEnroutePoints(hospitalsRaw, source, destination, route.distanceKm)
            val repairs = filterEnroutePoints(repairsRaw, source, destination, route.distanceKm)
            val fuel = filterEnroutePoints(fuelRaw, source, destination, route.distanceKm)

            val ragInsights = retrieveRagInsights(
                source = source.name,
                destination = destination.name,
                viaCities = viaPoints.map { it.name },
                interests = request.interests,
                startDate = request.startDate,
                topK = 5,
            )

            val deterministic = buildDeterministicDayPlan(
                source = source.name,
                destination = destination.name,
                viaStops = request.viaStops,
                days = recommendedDays,
                pace = pace,
                destinationSpots = destinationSpots,
            )

            val installedOnDeviceModelPath = OnDeviceModelStore.installedModelPath(context, onDeviceModelFile)
            val llmDayPlan = withTimeoutOrNull(12_000) {
                tryGenerateOnDeviceDayPlan(
                    request = request,
                    destination = destination.name,
                    recommendedDays = recommendedDays,
                    pace = pace,
                    touristSpots = destinationSpots,
                    ragInsights = ragInsights,
                    modelPath = installedOnDeviceModelPath,
                    modelFileName = onDeviceModelFile,
                )
            }?.takeIf { it.dayPlan != null } ?: withTimeoutOrNull(13_000) {
                tryGenerateLlamaDayPlan(
                    request = request,
                    destination = destination.name,
                    recommendedDays = recommendedDays,
                    pace = pace,
                    touristSpots = destinationSpots,
                    ragInsights = ragInsights,
                    ollamaUrl = ollamaUrl,
                    preferredModel = llamaModel,
                    fallbackHint = if (installedOnDeviceModelPath == null && onDeviceModelUrl.isNotBlank()) {
                        "offline-model-not-installed"
                    } else {
                        null
                    },
                )
            } ?: LlmResult(dayPlan = null, modelName = null)

            val plannerModel = llmDayPlan.modelName ?: "deterministic"
            val llmBase = llmDayPlan.dayPlan ?: emptyList()
            val baseDayPlan = selectDiverseDayPlan(
                llmPlan = llmBase,
                deterministicPlan = deterministic,
                recommendedDays = recommendedDays,
            )
            val cityCoords = routePoints.associateBy({ normalizeCityKey(it.name) }, { it.lat to it.lon })
            val userDayPlan = annotateDayPlan(
                coerceDayPlan(baseDayPlan, selectedDays, destination.name, pace),
                startDate = request.startDate,
                cityCoords = cityCoords,
            )
            val recommendedDayPlan = annotateDayPlan(
                coerceDayPlan(baseDayPlan, recommendedDays, destination.name, pace),
                startDate = request.startDate,
                cityCoords = cityCoords,
            )

            val travelSegments = buildTravelSegments(routePoints, route.distanceKm, route.durationHr, pace)
            val driveGuidance = buildDriveGuidance(route.durationHr, request.avoidNightDriving)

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

            ItineraryPlan(
                summary = summary,
                source = source,
                destination = destination,
                viaPoints = viaPoints,
                routePolyline = route.polyline,
                userDayPlan = userDayPlan,
                recommendedDayPlan = recommendedDayPlan,
                travelSegments = travelSegments,
                restaurants = restaurants.take(5),
                hospitals = hospitals.take(5),
                repairShops = repairs.take(5),
                fuelStations = fuel.take(5),
                hotels = hotels.take(5),
                touristSpots = destinationSpots.take(8),
                ragInsights = ragInsights.take(5),
            )
        }

    private fun geocodeCity(city: String, nominatimUrl: String): GeoPoint {
        val cacheKey = "${nominatimUrl.lowercase(Locale.US)}|${city.lowercase(Locale.US)}"
        cacheGet(geocodeCache, cacheKey)?.let { return it }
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
            return GeoPoint(label, lat, lon).also { cachePut(geocodeCache, cacheKey, it) }
        }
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
            return RoutePayload(distanceKm = distanceKm, durationHr = durationHr, polyline = polyline)
                .also { cachePut(routeCache, routeCacheKey, it) }
        }
    }

    private fun queryCityPois(
        lat: Double,
        lon: Double,
        selector: String,
        radiusM: Int,
        limit: Int,
        overpassEndpoints: List<String>,
    ): List<PoiPoint> = queryOverpass(lat, lon, selector, radiusM, limit, overpassEndpoints)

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
        val samples = samplePolyline(polyline, routeSamples)
        val batches = samples.map { (lat, lon) ->
            async { queryOverpass(lat, lon, selector, radiusM, limit, overpassEndpoints) }
        }.awaitAll()

        val all = mutableListOf<PoiPoint>()
        val seen = linkedSetOf<String>()
        for (batch in batches) {
            for (poi in batch) {
                if (seen.add(poi.id)) {
                    all.add(poi)
                }
                if (all.size >= limit) {
                    return@coroutineScope all
                }
            }
        }
        all
    }

    private fun queryOverpass(
        lat: Double,
        lon: Double,
        selector: String,
        radiusM: Int,
        limit: Int,
        endpoints: List<String>,
    ): List<PoiPoint> {
        val deadline = System.currentTimeMillis() + 7_000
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
        val body = query.toRequestBody("text/plain".toMediaType())

        var lastError: Throwable? = null
        for (endpoint in endpoints) {
            if (System.currentTimeMillis() > deadline) {
                break
            }
            try {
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
                    if (out.isNotEmpty()) {
                        cachePut(overpassCache, cacheKey, out)
                        return out
                    }
                }
            } catch (t: Throwable) {
                lastError = t
            }
        }
        if (lastError != null) {
            cachePut(overpassCache, cacheKey, emptyList())
            return emptyList()
        }
        cachePut(overpassCache, cacheKey, emptyList())
        return emptyList()
    }

    private fun retrieveRagInsights(
        source: String,
        destination: String,
        viaCities: List<String>,
        interests: List<String>,
        startDate: LocalDate,
        topK: Int,
    ): List<RagInsight> {
        if (ragDocs.isEmpty()) {
            return emptyList()
        }
        val month = startDate.format(DateTimeFormatter.ofPattern("MM"))
        val queryTokens = tokenize(listOf(source, destination, viaCities.joinToString(" "), interests.joinToString(" ")).joinToString(" "))
        val scored = ragDocs.map { doc ->
            val docTokens = tokenize("${doc.title} ${doc.content} ${doc.tags.joinToString(" ")}")
            val overlap = queryTokens.intersect(docTokens).size.toDouble()
            val monthBoost = if (doc.months.isNotEmpty() && doc.months.contains(month)) 1.0 else 0.0
            val score = overlap + monthBoost
            score to doc
        }.filter { it.first > 0.0 }.sortedByDescending { it.first }

        return scored.take(topK).map {
            RagInsight(
                title = it.second.title,
                content = it.second.content,
                source = it.second.source,
                tags = it.second.tags,
            )
        }
    }

    private fun buildLlmPromptJson(
        request: TripRequest,
        destination: String,
        recommendedDays: Int,
        pace: String,
        touristSpots: List<PoiPoint>,
        ragInsights: List<RagInsight>,
    ): JSONObject {
        val spots = touristSpots.map { it.name }.distinct().take(12)
        val ragText = ragInsights.joinToString("\n") { "${it.title}: ${it.content}" }.take(1200)

        return JSONObject().apply {
            put("system", "You are an India travel planner. Return only valid JSON.")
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
                    put("india_knowledge_context", ragText)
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
                                put("notes", JSONArray().put("Travel tip"))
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
    ): List<DayPlan>? {
        val parsed = extractJsonObject(text) ?: return null
        val dayPlan = parsed.optJSONArray("day_plan") ?: return null
        val normalized = mutableListOf<DayPlan>()
        for (i in 0 until recommendedDays) {
            val raw = if (i < dayPlan.length()) dayPlan.optJSONObject(i) else null
            normalized += normalizeDay(i + 1, destination, raw)
        }
        return normalized
    }

    private fun tryGenerateOnDeviceDayPlan(
        request: TripRequest,
        destination: String,
        recommendedDays: Int,
        pace: String,
        touristSpots: List<PoiPoint>,
        ragInsights: List<RagInsight>,
        modelPath: String?,
        modelFileName: String,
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
                ragInsights = ragInsights,
            )
            val prompt = buildString {
                append("Return only JSON. No markdown or explanation.\n")
                append("Schema root key must be day_plan.\n")
                append(promptJson.toString())
            }
            val raw = onDeviceGenerateResponse(modelPath, prompt) ?: return LlmResult(dayPlan = null, modelName = null)
            val normalized = parseDayPlanFromLlmText(raw, destination, recommendedDays)
                ?: return LlmResult(dayPlan = null, modelName = null)
            val modelLabel = "on-device:${File(modelFileName).name}"
            LlmResult(dayPlan = normalized, modelName = modelLabel)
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
                    val options = LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(modelPath)
                        .setMaxTokens(1536)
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

    private fun tryGenerateLlamaDayPlan(
        request: TripRequest,
        destination: String,
        recommendedDays: Int,
        pace: String,
        touristSpots: List<PoiPoint>,
        ragInsights: List<RagInsight>,
        ollamaUrl: String,
        preferredModel: String,
        fallbackHint: String? = null,
    ): LlmResult {
        val candidateModels = linkedSetOf<String>().apply {
            add(preferredModel.ifBlank { defaultLlamaModel })
            add(defaultLlamaModel)
            add("gemma3:1b")
            add("gemma3:12b")
            if (fallbackHint == "offline-model-not-installed") {
                add("llama3.2:1b")
            }
        }.take(3).toList()

        val promptJson = buildLlmPromptJson(
            request = request,
            destination = destination,
            recommendedDays = recommendedDays,
            pace = pace,
            touristSpots = touristSpots,
            ragInsights = ragInsights,
        )

        for (model in candidateModels) {
            try {
                val reqBody = JSONObject().apply {
                    put("model", model)
                    put("prompt", promptJson.toString())
                    put("stream", false)
                    put("options", JSONObject().apply {
                        put("temperature", 0.25)
                        put("num_predict", 160)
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
                    val normalized = parseDayPlanFromLlmText(text, destination, recommendedDays) ?: return@use
                    return LlmResult(dayPlan = normalized, modelName = model)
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

    private fun annotateDayPlan(
        rows: List<DayPlan>,
        startDate: LocalDate,
        cityCoords: Map<String, Pair<Double, Double>>,
    ): List<DayPlan> {
        return rows.mapIndexed { index, day ->
            val date = startDate.plusDays(index.toLong())
            val cityKey = normalizeCityKey(day.baseCity)
            val lat = cityCoords[cityKey]?.first ?: 20.0
            val weather = estimateWeatherShort(lat = lat, month = date.monthValue)
            day.copy(dateIso = date.toString(), weatherShort = weather)
        }
    }

    private fun estimateWeatherShort(lat: Double, month: Int): String {
        val tropical = lat in -8.0..23.0
        return when {
            month in 6..9 && tropical -> "Rainy"
            month in 6..9 -> "Cloudy"
            month in 11..2 && lat > 24 -> "Cool"
            month in 3..5 && lat > 24 -> "Warm"
            month in 3..5 -> "Hot"
            else -> "Pleasant"
        }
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
        val filtered = points.filter { poi ->
            val dSrc = haversineKm(poi.lat, poi.lon, source.lat, source.lon)
            val dDst = haversineKm(poi.lat, poi.lon, destination.lat, destination.lon)
            dSrc >= buffer && dDst >= buffer
        }
        return if (filtered.isEmpty()) points else filtered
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

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * atan2(sqrt(a), sqrt(1 - a))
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

    private fun tokenize(value: String): Set<String> {
        return Regex("[a-z0-9]+")
            .findAll(value.lowercase(Locale.US))
            .map { it.value }
            .filter { it.length >= 3 }
            .toSet()
    }

    private fun ensureHttpUrl(candidate: String?, fallback: String): String {
        val clean = candidate?.trim().orEmpty()
        if (clean.startsWith("https://") || clean.startsWith("http://")) {
            return clean
        }
        return fallback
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

    private fun loadRagDocs(): List<RagDoc> {
        return try {
            val text = context.assets.open("india_travel_knowledge.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(text)
            buildList {
                for (i in 0 until arr.length()) {
                    val row = arr.optJSONObject(i) ?: continue
                    val tagsArr = row.optJSONArray("tags") ?: JSONArray()
                    val monthsArr = row.optJSONArray("months") ?: JSONArray()
                    val tags = buildList {
                        for (j in 0 until tagsArr.length()) add(tagsArr.optString(j))
                    }.filter { it.isNotBlank() }
                    val months = buildList {
                        for (j in 0 until monthsArr.length()) add(monthsArr.optString(j))
                    }.filter { it.isNotBlank() }
                    add(
                        RagDoc(
                            title = row.optString("title"),
                            content = row.optString("content"),
                            source = row.optString("source", "India local travel knowledge"),
                            tags = tags,
                            months = months,
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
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

    private data class RagDoc(
        val title: String,
        val content: String,
        val source: String,
        val tags: List<String>,
        val months: List<String>,
    )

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

    private data class LlmResult(
        val dayPlan: List<DayPlan>?,
        val modelName: String?,
    )
}
