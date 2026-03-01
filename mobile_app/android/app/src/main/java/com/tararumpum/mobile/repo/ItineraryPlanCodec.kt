package com.tararumpum.mobile.repo

import com.tararumpum.mobile.model.AgendaItem
import com.tararumpum.mobile.model.DayPlan
import com.tararumpum.mobile.model.GeoPoint
import com.tararumpum.mobile.model.ItineraryPlan
import com.tararumpum.mobile.model.PlannerTelemetry
import com.tararumpum.mobile.model.PoiPoint
import com.tararumpum.mobile.model.RagInsight
import com.tararumpum.mobile.model.TravelOption
import com.tararumpum.mobile.model.TravelSegment
import com.tararumpum.mobile.model.TripSummary
import org.json.JSONArray
import org.json.JSONObject

internal object ItineraryPlanCodec {
    fun encode(plan: ItineraryPlan): String {
        val root = JSONObject()
        root.put("summary", summaryJson(plan.summary))
        root.put("source", geoJson(plan.source))
        root.put("destination", geoJson(plan.destination))
        root.put("viaPoints", JSONArray().apply { plan.viaPoints.forEach { put(geoJson(it)) } })
        root.put("routePolyline", JSONArray().apply {
            plan.routePolyline.forEach { (lat, lon) ->
                put(JSONArray().put(lat).put(lon))
            }
        })
        root.put("routeGeometryReliable", plan.routeGeometryReliable)
        root.put("userDayPlan", JSONArray().apply { plan.userDayPlan.forEach { put(dayJson(it)) } })
        root.put("recommendedDayPlan", JSONArray().apply { plan.recommendedDayPlan.forEach { put(dayJson(it)) } })
        root.put("travelSegments", JSONArray().apply { plan.travelSegments.forEach { put(segmentJson(it)) } })
        root.put("restaurants", poiArray(plan.restaurants))
        root.put("hospitals", poiArray(plan.hospitals))
        root.put("repairShops", poiArray(plan.repairShops))
        root.put("fuelStations", poiArray(plan.fuelStations))
        root.put("hotels", poiArray(plan.hotels))
        root.put("touristSpots", poiArray(plan.touristSpots))
        root.put("selectedRouteStops", poiArray(plan.selectedRouteStops))
        root.put("ragInsights", JSONArray().apply { plan.ragInsights.forEach { put(insightJson(it)) } })
        root.put("telemetry", plan.telemetry?.let { telemetryJson(it) })
        return root.toString()
    }

    fun decode(raw: String?): ItineraryPlan? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val root = JSONObject(raw)
            ItineraryPlan(
                summary = parseSummary(root.getJSONObject("summary")),
                source = parseGeo(root.getJSONObject("source")),
                destination = parseGeo(root.getJSONObject("destination")),
                viaPoints = parseGeoArray(root.optJSONArray("viaPoints")),
                routePolyline = parsePolyline(root.optJSONArray("routePolyline")),
                routeGeometryReliable = root.optBoolean("routeGeometryReliable", root.optJSONArray("routePolyline")?.length()?.let { it > 2 } ?: false),
                userDayPlan = parseDayArray(root.optJSONArray("userDayPlan")),
                recommendedDayPlan = parseDayArray(root.optJSONArray("recommendedDayPlan")),
                travelSegments = parseSegmentArray(root.optJSONArray("travelSegments")),
                restaurants = parsePoiArray(root.optJSONArray("restaurants")),
                hospitals = parsePoiArray(root.optJSONArray("hospitals")),
                repairShops = parsePoiArray(root.optJSONArray("repairShops")),
                fuelStations = parsePoiArray(root.optJSONArray("fuelStations")),
                hotels = parsePoiArray(root.optJSONArray("hotels")),
                touristSpots = parsePoiArray(root.optJSONArray("touristSpots")),
                selectedRouteStops = parsePoiArray(root.optJSONArray("selectedRouteStops")),
                ragInsights = parseInsightArray(root.optJSONArray("ragInsights")),
                telemetry = root.optJSONObject("telemetry")?.let { parseTelemetry(it) },
            )
        }.getOrNull()
    }

    private fun summaryJson(summary: TripSummary): JSONObject =
        JSONObject().apply {
            put("routeOverview", summary.routeOverview)
            put("pace", summary.pace)
            put("distanceKm", summary.distanceKm)
            put("roadTimeHr", summary.roadTimeHr)
            put("bestTransportMode", summary.bestTransportMode)
            put("selectedTripDays", summary.selectedTripDays)
            put("recommendedTripDays", summary.recommendedTripDays)
            put("dayFitMessage", summary.dayFitMessage)
            put("recommendedStartTime", summary.recommendedStartTime)
            put("avoidNightDrivingAfter", summary.avoidNightDrivingAfter)
            put("viaCities", JSONArray().apply { summary.viaCities.forEach { put(it) } })
            put("plannerModel", summary.plannerModel)
        }

    private fun parseSummary(json: JSONObject): TripSummary =
        TripSummary(
            routeOverview = json.optString("routeOverview"),
            pace = json.optString("pace"),
            distanceKm = json.optDouble("distanceKm"),
            roadTimeHr = json.optDouble("roadTimeHr"),
            bestTransportMode = json.optString("bestTransportMode"),
            selectedTripDays = json.optInt("selectedTripDays"),
            recommendedTripDays = json.optInt("recommendedTripDays"),
            dayFitMessage = json.optString("dayFitMessage"),
            recommendedStartTime = json.optString("recommendedStartTime"),
            avoidNightDrivingAfter = json.optString("avoidNightDrivingAfter"),
            viaCities = parseStringArray(json.optJSONArray("viaCities")),
            plannerModel = json.optString("plannerModel"),
        )

    private fun geoJson(point: GeoPoint): JSONObject =
        JSONObject().apply {
            put("name", point.name)
            put("lat", point.lat)
            put("lon", point.lon)
        }

    private fun parseGeo(json: JSONObject): GeoPoint =
        GeoPoint(
            name = json.optString("name"),
            lat = json.optDouble("lat"),
            lon = json.optDouble("lon"),
        )

    private fun parseGeoArray(arr: JSONArray?): List<GeoPoint> {
        if (arr == null) return emptyList()
        val out = mutableListOf<GeoPoint>()
        for (idx in 0 until arr.length()) {
            val row = arr.optJSONObject(idx) ?: continue
            out += parseGeo(row)
        }
        return out
    }

    private fun dayJson(day: DayPlan): JSONObject =
        JSONObject().apply {
            put("day", day.day)
            put("baseCity", day.baseCity)
            put("dateIso", day.dateIso)
            put("weatherShort", day.weatherShort)
            put("temperatureC", day.temperatureC)
            put("rainfallMm", day.rainfallMm)
            put("morning", JSONArray().apply { day.morning.forEach { put(it) } })
            put("afternoon", JSONArray().apply { day.afternoon.forEach { put(it) } })
            put("evening", JSONArray().apply { day.evening.forEach { put(it) } })
            put("notes", JSONArray().apply { day.notes.forEach { put(it) } })
            put("agendaEvents", JSONArray().apply { day.agendaEvents.forEach { put(agendaJson(it)) } })
        }

    private fun parseDayArray(arr: JSONArray?): List<DayPlan> {
        if (arr == null) return emptyList()
        val out = mutableListOf<DayPlan>()
        for (idx in 0 until arr.length()) {
            val row = arr.optJSONObject(idx) ?: continue
            out += DayPlan(
                day = row.optInt("day"),
                baseCity = row.optString("baseCity"),
                dateIso = row.optString("dateIso"),
                weatherShort = row.optString("weatherShort"),
                temperatureC = row.optInt("temperatureC").takeIf { !row.isNull("temperatureC") },
                rainfallMm = row.optInt("rainfallMm").takeIf { !row.isNull("rainfallMm") },
                morning = parseStringArray(row.optJSONArray("morning")),
                afternoon = parseStringArray(row.optJSONArray("afternoon")),
                evening = parseStringArray(row.optJSONArray("evening")),
                notes = parseStringArray(row.optJSONArray("notes")),
                agendaEvents = parseAgendaArray(row.optJSONArray("agendaEvents")),
            )
        }
        return out
    }

    private fun agendaJson(item: AgendaItem): JSONObject =
        JSONObject().apply {
            put("type", item.type)
            put("title", item.title)
            put("detail", item.detail)
            put("startTime24", item.startTime24)
            put("endTime24", item.endTime24)
            put("dateIso", item.dateIso)
            put("poiId", item.poiId)
            put("poiName", item.poiName)
            put("lat", item.lat ?: JSONObject.NULL)
            put("lon", item.lon ?: JSONObject.NULL)
            put("city", item.city)
            put("slot", item.slot)
            put("routeStop", item.routeStop)
            put("geoValidated", item.geoValidated)
            put("timingValidated", item.timingValidated)
            put("routeProgress", item.routeProgress ?: JSONObject.NULL)
            put("etaMin", item.etaMin ?: JSONObject.NULL)
        }

    private fun parseAgendaArray(arr: JSONArray?): List<AgendaItem> {
        if (arr == null) return emptyList()
        val out = mutableListOf<AgendaItem>()
        for (idx in 0 until arr.length()) {
            val row = arr.optJSONObject(idx) ?: continue
            out += AgendaItem(
                type = row.optString("type"),
                title = row.optString("title"),
                detail = row.optString("detail"),
                startTime24 = row.optString("startTime24"),
                endTime24 = row.optString("endTime24"),
                dateIso = row.optString("dateIso"),
                poiId = row.optString("poiId"),
                poiName = row.optString("poiName"),
                lat = row.optDouble("lat").takeIf { !row.isNull("lat") },
                lon = row.optDouble("lon").takeIf { !row.isNull("lon") },
                city = row.optString("city"),
                slot = row.optString("slot"),
                routeStop = row.optBoolean("routeStop"),
                geoValidated = row.optBoolean("geoValidated"),
                timingValidated = row.optBoolean("timingValidated", true),
                routeProgress = row.optDouble("routeProgress").takeIf { !row.isNull("routeProgress") },
                etaMin = row.optInt("etaMin").takeIf { !row.isNull("etaMin") },
            )
        }
        return out
    }

    private fun segmentJson(segment: TravelSegment): JSONObject =
        JSONObject().apply {
            put("fromCity", segment.fromCity)
            put("toCity", segment.toCity)
            put("distanceKm", segment.distanceKm)
            put("roadDurationText", segment.roadDurationText)
            put("optimalMode", segment.optimalMode)
            put("options", JSONArray().apply {
                segment.options.forEach { option ->
                    put(JSONObject().apply {
                        put("mode", option.mode)
                        put("durationText", option.durationText)
                        put("pickupPoint", option.pickupPoint)
                        put("dropPoint", option.dropPoint)
                        put("notes", option.notes)
                        put("isOptimal", option.isOptimal)
                    })
                }
            })
        }

    private fun parseSegmentArray(arr: JSONArray?): List<TravelSegment> {
        if (arr == null) return emptyList()
        val out = mutableListOf<TravelSegment>()
        for (idx in 0 until arr.length()) {
            val row = arr.optJSONObject(idx) ?: continue
            val optionsJson = row.optJSONArray("options")
            val options = mutableListOf<TravelOption>()
            if (optionsJson != null) {
                for (optIdx in 0 until optionsJson.length()) {
                    val opt = optionsJson.optJSONObject(optIdx) ?: continue
                    options += TravelOption(
                        mode = opt.optString("mode"),
                        durationText = opt.optString("durationText"),
                        pickupPoint = opt.optString("pickupPoint"),
                        dropPoint = opt.optString("dropPoint"),
                        notes = opt.optString("notes"),
                        isOptimal = opt.optBoolean("isOptimal"),
                    )
                }
            }
            out += TravelSegment(
                fromCity = row.optString("fromCity"),
                toCity = row.optString("toCity"),
                distanceKm = row.optDouble("distanceKm"),
                roadDurationText = row.optString("roadDurationText"),
                optimalMode = row.optString("optimalMode"),
                options = options,
            )
        }
        return out
    }

    private fun poiArray(items: List<PoiPoint>): JSONArray =
        JSONArray().apply {
            items.forEach { point ->
                put(JSONObject().apply {
                    put("id", point.id)
                    put("name", point.name)
                    put("lat", point.lat)
                    put("lon", point.lon)
                    put("category", point.category)
                    put("area", point.area)
                    val tags = JSONObject()
                    point.tags.forEach { (key, value) -> tags.put(key, value) }
                    put("tags", tags)
                })
            }
        }

    private fun parsePoiArray(arr: JSONArray?): List<PoiPoint> {
        if (arr == null) return emptyList()
        val out = mutableListOf<PoiPoint>()
        for (idx in 0 until arr.length()) {
            val row = arr.optJSONObject(idx) ?: continue
            val tagsObj = row.optJSONObject("tags")
            val tags = linkedMapOf<String, String>()
            if (tagsObj != null) {
                val iter = tagsObj.keys()
                while (iter.hasNext()) {
                    val key = iter.next()
                    tags[key] = tagsObj.optString(key)
                }
            }
            out += PoiPoint(
                id = row.optString("id"),
                name = row.optString("name"),
                lat = row.optDouble("lat"),
                lon = row.optDouble("lon"),
                category = row.optString("category"),
                area = row.optString("area"),
                tags = tags,
            )
        }
        return out
    }

    private fun insightJson(insight: RagInsight): JSONObject =
        JSONObject().apply {
            put("title", insight.title)
            put("content", insight.content)
            put("source", insight.source)
            put("tags", JSONArray().apply { insight.tags.forEach { put(it) } })
            put("factId", insight.factId)
            put("city", insight.city)
            put("score", insight.score)
        }

    private fun parseInsightArray(arr: JSONArray?): List<RagInsight> {
        if (arr == null) return emptyList()
        val out = mutableListOf<RagInsight>()
        for (idx in 0 until arr.length()) {
            val row = arr.optJSONObject(idx) ?: continue
            out += RagInsight(
                title = row.optString("title"),
                content = row.optString("content"),
                source = row.optString("source"),
                tags = parseStringArray(row.optJSONArray("tags")),
                factId = row.optString("factId"),
                city = row.optString("city"),
                score = row.optDouble("score"),
            )
        }
        return out
    }

    private fun telemetryJson(telemetry: PlannerTelemetry): JSONObject =
        JSONObject().apply {
            put("totalMs", telemetry.totalMs)
            put("geocodeMs", telemetry.geocodeMs)
            put("routeMs", telemetry.routeMs)
            put("poiMs", telemetry.poiMs)
            put("ragMs", telemetry.ragMs)
            put("llmMs", telemetry.llmMs)
            put("weatherMs", telemetry.weatherMs)
            put("modeUsed", telemetry.modeUsed)
            put("nextMode", telemetry.nextMode)
            put("cacheHit", telemetry.cacheHit)
        }

    private fun parseTelemetry(json: JSONObject): PlannerTelemetry =
        PlannerTelemetry(
            totalMs = json.optLong("totalMs"),
            geocodeMs = json.optLong("geocodeMs"),
            routeMs = json.optLong("routeMs"),
            poiMs = json.optLong("poiMs"),
            ragMs = json.optLong("ragMs"),
            llmMs = json.optLong("llmMs"),
            weatherMs = json.optLong("weatherMs"),
            modeUsed = json.optString("modeUsed"),
            nextMode = json.optString("nextMode"),
            cacheHit = json.optBoolean("cacheHit"),
        )

    private fun parsePolyline(arr: JSONArray?): List<Pair<Double, Double>> {
        if (arr == null) return emptyList()
        val out = mutableListOf<Pair<Double, Double>>()
        for (idx in 0 until arr.length()) {
            val row = arr.optJSONArray(idx) ?: continue
            val lat = row.optDouble(0)
            val lon = row.optDouble(1)
            out += lat to lon
        }
        return out
    }

    private fun parseStringArray(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val out = mutableListOf<String>()
        for (idx in 0 until arr.length()) {
            val value = arr.optString(idx)
            if (value.isNotBlank()) out += value
        }
        return out
    }
}
