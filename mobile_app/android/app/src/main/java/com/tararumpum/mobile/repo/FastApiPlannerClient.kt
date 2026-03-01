package com.tararumpum.mobile.repo

import android.net.Uri
import com.tararumpum.mobile.model.DayPlan
import com.tararumpum.mobile.model.GeoPoint
import com.tararumpum.mobile.model.ItineraryPlan
import com.tararumpum.mobile.model.AgendaItem
import com.tararumpum.mobile.model.PoiPoint
import com.tararumpum.mobile.model.RagInsight
import com.tararumpum.mobile.model.TravelOption
import com.tararumpum.mobile.model.TravelSegment
import com.tararumpum.mobile.model.TripRequest
import com.tararumpum.mobile.model.TripSummary
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class RemoteTripContext(
    val tripId: String,
    val remoteUserId: String,
    val source: String,
    val destination: String,
)

data class RemotePlannerResult(
    val plan: ItineraryPlan,
    val context: RemoteTripContext,
)

data class RemoteFeedbackResult(
    val tokensAwarded: Int,
    val newBalance: Int,
)

data class RemoteTokenBalance(
    val balance: Int,
    val premiumUntil: String?,
)

data class RemoteRedeemResult(
    val success: Boolean,
    val balance: Int,
    val premiumUntil: String?,
    val message: String,
)

class FastApiPlannerClient(
    private val baseApiUrl: String,
    private val userAgent: String,
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(6, TimeUnit.SECONDS)
        .callTimeout(9, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val cityCoordFallback = mapOf(
        "bengaluru" to Pair(12.9716, 77.5946),
        "bangalore" to Pair(12.9716, 77.5946),
        "mysuru" to Pair(12.2958, 76.6394),
        "mysore" to Pair(12.2958, 76.6394),
        "mumbai" to Pair(19.0760, 72.8777),
        "pune" to Pair(18.5204, 73.8567),
        "delhi" to Pair(28.6139, 77.2090),
        "jaipur" to Pair(26.9124, 75.7873),
        "chennai" to Pair(13.0827, 80.2707),
        "hyderabad" to Pair(17.3850, 78.4867),
        "kolkata" to Pair(22.5726, 88.3639),
        "goa" to Pair(15.2993, 74.1240),
        "kochi" to Pair(9.9312, 76.2673),
        "varanasi" to Pair(25.3176, 82.9739),
        "agra" to Pair(27.1767, 78.0081),
        "leh" to Pair(34.1526, 77.5770),
        "salem" to Pair(11.6643, 78.1460),
        "manali" to Pair(32.2432, 77.1892),
        "munnar" to Pair(10.0889, 77.0595),
    )

    fun isConfigured(): Boolean = baseApiUrl.trim().startsWith("http")

    suspend fun createTrip(
        request: TripRequest,
        userName: String,
        userEmail: String,
    ): RemotePlannerResult = withContext(Dispatchers.IO) {
        require(isConfigured()) { "FastAPI base URL is not configured." }
        val startDate = request.startDate
        val endDate = startDate.plusDays((request.days - 1).coerceAtLeast(0).toLong())

        val payload = JSONObject().apply {
            put("user_email", userEmail)
            put("user_name", userName)
            put("origin", request.source.trim())
            put("destination", request.destination.trim())
            put("start_date", startDate.toString())
            put("end_date", endDate.toString())
            put("travel_mode", chooseTravelMode(request))
            put(
                "preferences",
                JSONObject().apply {
                    put("interests", JSONArray(request.interests.map { normalizeInterest(it) }))
                    put("pace", normalizePace(request.pace))
                    put("hotel_stars", request.preferredHotelStars.coerceIn(2, 5))
                },
            )
            put(
                "constraints",
                JSONObject().apply {
                    put("max_walking_km_per_day", 6.0)
                    put("day_start_time", "08:00")
                    put("day_end_time", "20:00")
                    put("travelers", request.travelers.coerceIn(1, 12))
                },
            )
            put(
                "intermediate_cities",
                JSONArray(
                    request.viaStops.map { via ->
                        JSONObject().apply {
                            put("name", via.city.trim())
                            put("stay_days", via.days.coerceIn(0, 14))
                        }
                    },
                ),
            )
        }

        val responseJson = postJson("/trips", payload)
        val tripId = responseJson.optString("trip_id")
        val remoteUserId = responseJson.optString("user_id")
        if (tripId.isBlank() || remoteUserId.isBlank()) {
            throw IllegalStateException("Invalid planner response: missing trip or user id")
        }
        val planJson = responseJson.optJSONObject("plan")
            ?: throw IllegalStateException("Invalid planner response: missing plan")

        val plan = convertPlan(request, planJson)
        RemotePlannerResult(
            plan = plan,
            context = RemoteTripContext(
                tripId = tripId,
                remoteUserId = remoteUserId,
                source = request.source,
                destination = request.destination,
            ),
        )
    }

    suspend fun submitFeedback(
        tripId: String,
        remoteUserId: String,
        rating: Int,
        answers: Map<String, String>,
        comments: String,
    ): RemoteFeedbackResult = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("trip_id", tripId)
            put("user_id", remoteUserId)
            put("rating", rating.coerceIn(1, 5))
            put("answers", JSONObject(answers))
            put("comments", comments.take(320))
        }
        val response = postJson("/feedback", payload)
        RemoteFeedbackResult(
            tokensAwarded = response.optInt("tokens_awarded", 0),
            newBalance = response.optInt("new_balance", 0),
        )
    }

    suspend fun tokenBalance(remoteUserId: String): RemoteTokenBalance = withContext(Dispatchers.IO) {
        val response = getJson("/tokens/$remoteUserId")
        RemoteTokenBalance(
            balance = response.optInt("balance", 0),
            premiumUntil = response.optString("premium_until").takeIf { it.isNotBlank() && it != "null" },
        )
    }

    suspend fun redeemTrial(remoteUserId: String): RemoteRedeemResult = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("user_id", remoteUserId)
        }
        val response = postJson("/tokens/redeem", payload)
        RemoteRedeemResult(
            success = response.optBoolean("success", false),
            balance = response.optInt("balance", 0),
            premiumUntil = response.optString("premium_until").takeIf { it.isNotBlank() && it != "null" },
            message = response.optString("message", "Updated."),
        )
    }

    private fun convertPlan(request: TripRequest, planJson: JSONObject): ItineraryPlan {
        val routeCities = jsonArrayToStringList(planJson.optJSONArray("route_cities"))
            .ifEmpty { listOf(request.source) + request.viaStops.map { it.city } + listOf(request.destination) }

        val dayPlansJson = planJson.optJSONArray("day_plans") ?: JSONArray()
        val normalizedDays = parseDayPlans(dayPlansJson)
        val selectedDayPlan = coerceDays(normalizedDays, request.days, request.destination)
        val recommendedDayPlan = normalizedDays.ifEmpty { selectedDayPlan }

        val uniqueLegs = parseTravelSegments(dayPlansJson)
        val totalDistanceKm = uniqueLegs.sumOf { it.distanceKm }
        val totalRoadHr = uniqueLegs.sumOf { segment -> durationHoursFromText(segment.roadDurationText) }
        val recommendedDays = planJson.optInt("days_recommended", request.days)
        val selectedDays = request.days

        val dayFitMessage = when {
            selectedDays < recommendedDays -> "Selected $selectedDays day(s) may be tight. Recommended: $recommendedDays days."
            selectedDays > recommendedDays + 1 -> "This route can likely be completed in around $recommendedDays days."
            else -> "Selected duration is aligned with the suggested $recommendedDays-day plan."
        }

        val allLegPoints = decodeAllLegPolylines(dayPlansJson)
        val sourceCoord = allLegPoints.firstOrNull() ?: cityCenter(request.source)
        val destCoord = allLegPoints.lastOrNull() ?: cityCenter(request.destination)

        val viaPoints = request.viaStops.map { via ->
            val coord = cityCenter(via.city)
            GeoPoint(name = via.city, lat = coord.first, lon = coord.second)
        }

        val essentialsByCategory = parseEssentials(planJson.optJSONArray("essentials_along_route"))
        val touristSpots = parseTouristSpots(dayPlansJson)

        val bestMode = chooseBestMode(uniqueLegs, request)
        val plannerModel = if (planJson.optString("narration").contains("Deterministic", ignoreCase = true)) {
            "fastapi-deterministic"
        } else {
            "fastapi-llm-narrated"
        }

        val insights = buildInsights(
            narration = planJson.optString("narration").takeIf { it.isNotBlank() } ?: "Route-ready plan",
            route = routeCities,
            selectedDays = selectedDays,
            recommendedDays = recommendedDays,
        )

        return ItineraryPlan(
            summary = TripSummary(
                routeOverview = routeCities.joinToString(" -> "),
                pace = request.pace,
                distanceKm = round1(totalDistanceKm),
                roadTimeHr = round1(totalRoadHr),
                bestTransportMode = bestMode,
                selectedTripDays = selectedDays,
                recommendedTripDays = recommendedDays,
                dayFitMessage = dayFitMessage,
                recommendedStartTime = "08:00",
                avoidNightDrivingAfter = "20:00",
                viaCities = routeCities.drop(1).dropLast(1),
                plannerModel = plannerModel,
            ),
            source = GeoPoint(name = request.source, lat = sourceCoord.first, lon = sourceCoord.second),
            destination = GeoPoint(name = request.destination, lat = destCoord.first, lon = destCoord.second),
            viaPoints = viaPoints,
            routePolyline = if (allLegPoints.size >= 2) allLegPoints else listOf(sourceCoord, destCoord),
            routeGeometryReliable = allLegPoints.size >= 2,
            userDayPlan = selectedDayPlan,
            recommendedDayPlan = recommendedDayPlan,
            travelSegments = uniqueLegs,
            restaurants = essentialsByCategory["restaurant"].orEmpty().take(5),
            hospitals = essentialsByCategory["hospital"].orEmpty().take(5),
            repairShops = essentialsByCategory["repair"].orEmpty().take(5),
            fuelStations = essentialsByCategory["fuel"].orEmpty().take(5),
            hotels = essentialsByCategory["hotel"].orEmpty().take(5),
            touristSpots = touristSpots.take(8),
            ragInsights = insights,
        )
    }

    private fun parseDayPlans(dayPlansJson: JSONArray): List<DayPlan> {
        if (dayPlansJson.length() == 0) {
            return emptyList()
        }
        val result = mutableListOf<DayPlan>()
        for (i in 0 until dayPlansJson.length()) {
            val day = dayPlansJson.optJSONObject(i) ?: continue
            val dayIndex = day.optInt("day_index", i + 1)
            val city = day.optString("city", "City")
            val dateIso = day.optString("date", "")
            val stops = day.optJSONArray("stops") ?: JSONArray()

            val morning = mutableListOf<String>()
            val afternoon = mutableListOf<String>()
            val evening = mutableListOf<String>()
            val notes = mutableListOf<String>()

            for (j in 0 until stops.length()) {
                val stop = stops.optJSONObject(j) ?: continue
                val stopName = stop.optString("name").trim()
                if (stopName.isBlank()) continue
                val startTime = stop.optString("start_time", "")
                val endTime = stop.optString("end_time", "")
                val label = if (startTime.isNotBlank() && endTime.isNotBlank()) {
                    "$startTime-$endTime $stopName"
                } else {
                    stopName
                }
                when (slotForTime(startTime)) {
                    "morning" -> morning += label
                    "afternoon" -> afternoon += label
                    else -> evening += label
                }
                stop.optString("note").takeIf { it.isNotBlank() }?.let { note -> notes += note }
            }

            result += DayPlan(
                day = dayIndex,
                baseCity = city,
                dateIso = dateIso,
                weatherShort = "",
                temperatureC = null,
                rainfallMm = null,
                morning = morning.ifEmpty { listOf("Explore local highlights") },
                afternoon = afternoon.ifEmpty { listOf("Local lunch and cultural stop") },
                evening = evening.ifEmpty { listOf("Evening city walk") },
                notes = notes.distinct().take(3),
                agendaEvents = parseAgendaEvents(stops, city, dateIso),
            )
        }
        return if (result.isEmpty()) {
            emptyList()
        } else {
            result.sortedBy { it.day }
        }
    }

    private fun parseAgendaEvents(stops: JSONArray, city: String, dateIso: String): List<AgendaItem> {
        val out = mutableListOf<AgendaItem>()
        for (j in 0 until stops.length()) {
            val stop = stops.optJSONObject(j) ?: continue
            val stopName = stop.optString("name").trim()
            if (stopName.isBlank()) continue
            val startTime = stop.optString("start_time", "")
            val endTime = stop.optString("end_time", "")
            val note = stop.optString("note", "").trim()
            out += AgendaItem(
                type = "planned_stop",
                title = stopName,
                detail = if (note.isNotBlank()) note else "Planned stop",
                startTime24 = normalizeTime24(startTime),
                endTime24 = normalizeTime24(endTime),
                dateIso = dateIso,
                city = city,
                timingValidated = startTime.isNotBlank(),
            )
        }
        return out
    }

    private fun normalizeTime24(raw: String): String {
        val clean = raw.trim()
        if (clean.isBlank()) return ""
        val match = Regex("""(\d{1,2}):(\d{2})""").find(clean) ?: return clean
        val hour = match.groupValues[1].toIntOrNull()?.coerceIn(0, 23) ?: return clean
        val minute = match.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: return clean
        return String.format(Locale.US, "%02d:%02d", hour, minute)
    }

    private fun coerceDays(base: List<DayPlan>, targetDays: Int, destination: String): List<DayPlan> {
        if (base.isEmpty()) {
            return (1..targetDays).map { day ->
                DayPlan(
                    day = day,
                    baseCity = destination,
                    morning = listOf("Explore $destination"),
                    afternoon = listOf("Local food and landmarks"),
                    evening = listOf("Leisure time"),
                    notes = emptyList(),
                )
            }
        }
        if (base.size == targetDays) return base
        if (base.size > targetDays) return base.take(targetDays)

        val out = base.toMutableList()
        var day = out.size + 1
        while (out.size < targetDays) {
            out += DayPlan(
                day = day,
                baseCity = destination,
                morning = listOf("Explore $destination"),
                afternoon = listOf("Flexible city activities"),
                evening = listOf("Rest and local market"),
                notes = emptyList(),
            )
            day += 1
        }
        return out
    }

    private fun parseTravelSegments(dayPlansJson: JSONArray): List<TravelSegment> {
        val seen = linkedSetOf<String>()
        val out = mutableListOf<TravelSegment>()
        for (i in 0 until dayPlansJson.length()) {
            val day = dayPlansJson.optJSONObject(i) ?: continue
            val legs = day.optJSONArray("travel_legs") ?: continue
            for (j in 0 until legs.length()) {
                val leg = legs.optJSONObject(j) ?: continue
                val fromCity = leg.optString("from_city", "")
                val toCity = leg.optString("to_city", "")
                val mode = leg.optString("mode", "car")
                val distance = leg.optDouble("distance_km", 0.0)
                val durationMin = leg.optInt("duration_min", 0)
                val key = "${fromCity.lowercase(Locale.US)}|${toCity.lowercase(Locale.US)}|${mode.lowercase(Locale.US)}"
                if (!seen.add(key)) continue

                val options = buildTravelOptions(fromCity, toCity, mode, distance, durationMin)
                out += TravelSegment(
                    fromCity = fromCity,
                    toCity = toCity,
                    distanceKm = round1(distance),
                    roadDurationText = minutesToDuration(durationMin),
                    optimalMode = modeLabel(mode),
                    options = options,
                )
            }
        }
        return out
    }

    private fun buildTravelOptions(
        fromCity: String,
        toCity: String,
        mode: String,
        distanceKm: Double,
        durationMin: Int,
    ): List<TravelOption> {
        val normalized = mode.lowercase(Locale.US)
        val carMin = when (normalized) {
            "car", "driving" -> durationMin
            else -> (durationMin * 1.25).roundToInt()
        }.coerceAtLeast(30)
        val trainMin = when {
            distanceKm < 120 -> (durationMin * 1.35).roundToInt()
            else -> (durationMin * 0.9).roundToInt()
        }.coerceAtLeast(45)
        val flightMin = ((distanceKm / 700.0) * 60.0 + 90.0).roundToInt().coerceAtLeast(85)

        return listOf(
            TravelOption(
                mode = "Car",
                durationText = minutesToDuration(carMin),
                pickupPoint = fromCity,
                dropPoint = toCity,
                notes = "Flexible intercity road option",
                isOptimal = normalized.contains("car") || normalized.contains("driving"),
            ),
            TravelOption(
                mode = "Train",
                durationText = minutesToDuration(trainMin),
                pickupPoint = "$fromCity Junction",
                dropPoint = "$toCity Junction",
                notes = "Comfortable long-route option",
                isOptimal = normalized.contains("train"),
            ),
            TravelOption(
                mode = "Flight",
                durationText = minutesToDuration(flightMin),
                pickupPoint = "$fromCity Airport",
                dropPoint = "$toCity Airport",
                notes = "Best for long distances",
                isOptimal = normalized.contains("flight"),
            ),
        )
    }

    private fun parseEssentials(essentialsJson: JSONArray?): Map<String, List<PoiPoint>> {
        if (essentialsJson == null) return emptyMap()
        val grouped = linkedMapOf<String, MutableList<PoiPoint>>()
        for (i in 0 until essentialsJson.length()) {
            val leg = essentialsJson.optJSONObject(i) ?: continue
            val items = leg.optJSONArray("items") ?: continue
            for (j in 0 until items.length()) {
                val item = items.optJSONObject(j) ?: continue
                val category = item.optString("category", "other").lowercase(Locale.US)
                val name = item.optString("name", "Nearby option")
                val city = item.optString("city", "Enroute")
                val coord = item.optJSONObject("coord")
                val lat = coord?.optDouble("lat") ?: cityCenter(city).first
                val lon = coord?.optDouble("lng") ?: cityCenter(city).second
                val tags = mutableMapOf<String, String>()

                val metadata = item.optJSONObject("metadata")
                metadata?.keys()?.forEach { key ->
                    val value = metadata.opt(key)?.toString()?.trim().orEmpty()
                    if (value.isNotBlank()) tags[key] = value
                }
                item.optString("phone").takeIf { it.isNotBlank() }?.let { tags["phone"] = it }
                item.optString("website").takeIf { it.isNotBlank() }?.let { tags["website"] = it }
                item.optString("url").takeIf { it.isNotBlank() }?.let { tags["website"] = it }
                val detour = item.optDouble("distance_from_route_km", 0.0)
                if (detour > 0.0) tags["detour_km"] = round1(detour).toString()
                if (category == "hotel") {
                    tags["star_rating"] = item.optInt("stars", 3).coerceIn(2, 5).toString()
                    tags["checkin"] = item.optString("checkin").ifBlank { "14:00" }
                    tags["checkout"] = item.optString("checkout").ifBlank { "11:00" }
                    if (!tags.containsKey("website")) {
                        tags["website"] = "https://www.booking.com/searchresults.html?ss=${Uri.encode(name)}"
                    }
                    tags["booking_url"] = "https://www.booking.com/searchresults.html?ss=${Uri.encode(name)}"
                }

                val poi = PoiPoint(
                    id = "${category}_${abs(name.hashCode())}",
                    name = name,
                    lat = lat,
                    lon = lon,
                    category = category,
                    area = city,
                    tags = tags,
                )
                grouped.getOrPut(category) { mutableListOf() }.add(poi)
            }
        }

        // Normalize category aliases expected by existing UI.
        val normalized = linkedMapOf<String, List<PoiPoint>>()
        normalized["restaurant"] = (grouped["restaurant"] ?: emptyList())
        normalized["hospital"] = (grouped["hospital"] ?: emptyList())
        normalized["repair"] = (grouped["repair"] ?: emptyList())
        normalized["fuel"] = grouped["fuel"] ?: emptyList()
        normalized["hotel"] = grouped["hotel"] ?: emptyList()
        return normalized
    }

    private fun parseTouristSpots(dayPlansJson: JSONArray): List<PoiPoint> {
        val out = mutableListOf<PoiPoint>()
        val seen = linkedSetOf<String>()
        for (i in 0 until dayPlansJson.length()) {
            val day = dayPlansJson.optJSONObject(i) ?: continue
            val city = day.optString("city", "City")
            val stops = day.optJSONArray("stops") ?: continue
            for (j in 0 until stops.length()) {
                val stop = stops.optJSONObject(j) ?: continue
                val category = stop.optString("category", "").lowercase(Locale.US)
                if (category in setOf("travel", "hotel", "hospital", "repair", "fuel")) continue
                val name = stop.optString("name", "").trim()
                if (name.isBlank()) continue
                val key = "${name.lowercase(Locale.US)}|${city.lowercase(Locale.US)}"
                if (!seen.add(key)) continue
                val coord = pointForCityItem(city, j)
                out += PoiPoint(
                    id = "spot_${abs(key.hashCode())}",
                    name = name,
                    lat = coord.first,
                    lon = coord.second,
                    category = if (category.isBlank()) "tourist" else category,
                    area = city,
                    tags = emptyMap(),
                )
            }
        }
        return out
    }

    private fun decodeAllLegPolylines(dayPlansJson: JSONArray): List<Pair<Double, Double>> {
        val points = mutableListOf<Pair<Double, Double>>()
        for (i in 0 until dayPlansJson.length()) {
            val day = dayPlansJson.optJSONObject(i) ?: continue
            val legs = day.optJSONArray("travel_legs") ?: continue
            for (j in 0 until legs.length()) {
                val leg = legs.optJSONObject(j) ?: continue
                val encoded = leg.optString("polyline")
                if (encoded.isBlank()) continue
                val decoded = decodePolyline(encoded)
                if (decoded.isNotEmpty()) {
                    if (points.isEmpty()) {
                        points.addAll(decoded)
                    } else {
                        points.addAll(decoded.drop(1))
                    }
                }
            }
        }
        return points
    }

    private fun buildInsights(
        narration: String,
        route: List<String>,
        selectedDays: Int,
        recommendedDays: Int,
    ): List<RagInsight> {
        val routeText = if (route.isEmpty()) "Route" else route.joinToString(" -> ")
        val fit = if (selectedDays < recommendedDays) {
            "Suggested to extend by ${recommendedDays - selectedDays} day(s) for a relaxed trip."
        } else if (selectedDays > recommendedDays) {
            "You can shorten by ${selectedDays - recommendedDays} day(s) if needed."
        } else {
            "Selected duration is well aligned."
        }
        return listOf(
            RagInsight(
                title = "Route summary",
                content = routeText,
                source = "FastAPI planner",
                tags = listOf("route"),
            ),
            RagInsight(
                title = "Day fit",
                content = fit,
                source = "FastAPI planner",
                tags = listOf("duration"),
            ),
            RagInsight(
                title = "Planner notes",
                content = narration.take(220),
                source = "FastAPI narration",
                tags = listOf("insight"),
            ),
        )
    }

    private fun chooseBestMode(segments: List<TravelSegment>, request: TripRequest): String {
        val countByMode = mutableMapOf<String, Int>()
        segments.forEach { segment ->
            countByMode[segment.optimalMode] = (countByMode[segment.optimalMode] ?: 0) + 1
        }
        val winner = countByMode.maxByOrNull { it.value }?.key
        return winner ?: modeLabel(chooseTravelMode(request))
    }

    private fun chooseTravelMode(request: TripRequest): String {
        val p = normalizePace(request.pace)
        return when {
            p == "relaxed" && request.viaStops.size >= 2 -> "train"
            request.viaStops.isEmpty() -> "car"
            else -> "mixed"
        }
    }

    private fun normalizePace(raw: String): String {
        val lower = raw.lowercase(Locale.US)
        return when {
            lower.contains("relax") -> "relaxed"
            lower.contains("cover") || lower.contains("pack") || lower.contains("fast") -> "packed"
            else -> "balanced"
        }
    }

    private fun normalizeInterest(raw: String): String {
        val lower = raw.trim().lowercase(Locale.US)
        return when {
            lower.contains("food") -> "food"
            lower.contains("temple") || lower.contains("pilgrim") -> "pilgrimage"
            lower.contains("heritage") || lower.contains("culture") -> "culture"
            else -> lower.ifBlank { "culture" }
        }
    }

    private fun modeLabel(mode: String): String {
        val lower = mode.lowercase(Locale.US)
        return when {
            lower.contains("flight") -> "Flight"
            lower.contains("train") -> "Train"
            else -> "Car"
        }
    }

    private fun slotForTime(time: String): String {
        val hh = time.split(":").firstOrNull()?.toIntOrNull() ?: return "afternoon"
        return when {
            hh < 12 -> "morning"
            hh < 17 -> "afternoon"
            else -> "evening"
        }
    }

    private fun cityCenter(city: String): Pair<Double, Double> {
        val key = city.trim().lowercase(Locale.US)
        cityCoordFallback[key]?.let { return it }
        val hash = abs(key.hashCode())
        val lat = 8.0 + (hash % 2500) / 100.0
        val lon = 68.0 + ((hash / 2500) % 2900) / 100.0
        return lat.coerceIn(6.0, 35.0) to lon.coerceIn(68.0, 97.0)
    }

    private fun pointForCityItem(city: String, index: Int): Pair<Double, Double> {
        val base = cityCenter(city)
        val jitter = ((index % 5) + 1) * 0.006
        return (base.first + jitter) to (base.second + jitter)
    }

    private fun durationHoursFromText(text: String): Double {
        val lower = text.lowercase(Locale.US)
        val h = Regex("(\\d+)h").find(lower)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
        val m = Regex("(\\d+)m").find(lower)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: 0.0
        return h + (m / 60.0)
    }

    private fun minutesToDuration(totalMinutes: Int): String {
        val mins = totalMinutes.coerceAtLeast(0)
        val hr = mins / 60
        val rem = mins % 60
        return if (hr > 0) "${hr}h ${rem}m" else "${rem}m"
    }

    private fun round1(value: Double): Double = (value * 10.0).roundToInt() / 10.0

    private fun jsonArrayToStringList(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val out = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val v = array.optString(i)
            if (v.isNotBlank()) out += v
        }
        return out
    }

    private fun decodePolyline(encoded: String): List<Pair<Double, Double>> {
        val poly = mutableListOf<Pair<Double, Double>>()
        var index = 0
        val len = encoded.length
        var lat = 0
        var lng = 0

        while (index < len) {
            var shift = 0
            var result = 0
            var b: Int
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dlat = if (result and 1 != 0) (result shr 1).inv() else result shr 1
            lat += dlat

            shift = 0
            result = 0
            do {
                b = encoded[index++].code - 63
                result = result or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20)
            val dlng = if (result and 1 != 0) (result shr 1).inv() else result shr 1
            lng += dlng

            val latD = lat / 1E5
            val lngD = lng / 1E5
            if (latD in -90.0..90.0 && lngD in -180.0..180.0) {
                poly += latD to lngD
            }
        }
        return poly
    }

    private fun buildUrl(path: String): String {
        val cleanBase = baseApiUrl.trim().removeSuffix("/")
        val cleanPath = path.trim().removePrefix("/")
        return "$cleanBase/$cleanPath"
    }

    private fun getJson(path: String): JSONObject {
        val request = Request.Builder()
            .url(buildUrl(path))
            .header("Accept", "application/json")
            .header("User-Agent", userAgent)
            .build()

        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException(extractError(body).ifBlank { "HTTP ${response.code}" })
            }
            return JSONObject(body)
        }
    }

    private fun postJson(path: String, payload: JSONObject): JSONObject {
        val request = Request.Builder()
            .url(buildUrl(path))
            .header("Accept", "application/json")
            .header("User-Agent", userAgent)
            .post(payload.toString().toRequestBody(jsonType))
            .build()

        http.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException(extractError(body).ifBlank { "HTTP ${response.code}" })
            }
            return JSONObject(body)
        }
    }

    private fun extractError(body: String): String {
        if (body.isBlank()) return ""
        return runCatching {
            val json = JSONObject(body)
            json.optString("detail")
                .takeIf { it.isNotBlank() }
                ?: json.optString("message")
        }.getOrElse { body.take(200) }
    }
}
