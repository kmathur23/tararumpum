package com.tararumpum.mobile.model

import java.time.LocalDate

data class ViaStop(
    val city: String,
    val days: Int,
)

data class TripRequest(
    val source: String,
    val destination: String,
    val viaStops: List<ViaStop>,
    val startDate: LocalDate,
    val days: Int,
    val travelers: Int = 2,
    val preferredHotelStars: Int = 3,
    val pace: String,
    val interests: List<String>,
    val optimizeWaypoints: Boolean,
    val avoidNightDriving: Boolean,
)

data class GeoPoint(
    val name: String,
    val lat: Double,
    val lon: Double,
)

data class PoiPoint(
    val id: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val category: String,
    val area: String,
    val tags: Map<String, String>,
)

data class TravelOption(
    val mode: String,
    val durationText: String,
    val pickupPoint: String,
    val dropPoint: String,
    val notes: String,
    val isOptimal: Boolean,
)

data class TravelSegment(
    val fromCity: String,
    val toCity: String,
    val distanceKm: Double,
    val roadDurationText: String,
    val optimalMode: String,
    val options: List<TravelOption>,
)

data class DayPlan(
    val day: Int,
    val baseCity: String,
    val dateIso: String = "",
    val weatherShort: String = "",
    val temperatureC: Int? = null,
    val rainfallMm: Int? = null,
    val morning: List<String>,
    val afternoon: List<String>,
    val evening: List<String>,
    val notes: List<String>,
    val agendaEvents: List<AgendaItem> = emptyList(),
)

data class AgendaItem(
    val type: String,
    val title: String,
    val detail: String,
    val startTime24: String,
    val endTime24: String = "",
    val dateIso: String = "",
    val poiId: String = "",
    val poiName: String = "",
    val lat: Double? = null,
    val lon: Double? = null,
    val city: String = "",
    val slot: String = "",
    val routeStop: Boolean = false,
    val geoValidated: Boolean = false,
    val timingValidated: Boolean = true,
    val routeProgress: Double? = null,
    val etaMin: Int? = null,
)

data class RagInsight(
    val title: String,
    val content: String,
    val source: String,
    val tags: List<String> = emptyList(),
    val factId: String = "",
    val city: String = "",
    val score: Double = 0.0,
)

data class PlannerTelemetry(
    val totalMs: Long,
    val geocodeMs: Long,
    val routeMs: Long,
    val poiMs: Long,
    val ragMs: Long,
    val llmMs: Long,
    val weatherMs: Long,
    val modeUsed: String,
    val nextMode: String,
    val cacheHit: Boolean = false,
)

data class TripSummary(
    val routeOverview: String,
    val pace: String,
    val distanceKm: Double,
    val roadTimeHr: Double,
    val bestTransportMode: String,
    val selectedTripDays: Int,
    val recommendedTripDays: Int,
    val dayFitMessage: String,
    val recommendedStartTime: String,
    val avoidNightDrivingAfter: String,
    val viaCities: List<String>,
    val plannerModel: String,
)

data class ItineraryPlan(
    val summary: TripSummary,
    val source: GeoPoint,
    val destination: GeoPoint,
    val viaPoints: List<GeoPoint>,
    val routePolyline: List<Pair<Double, Double>>,
    val routeGeometryReliable: Boolean = true,
    val userDayPlan: List<DayPlan>,
    val recommendedDayPlan: List<DayPlan>,
    val travelSegments: List<TravelSegment>,
    val restaurants: List<PoiPoint>,
    val hospitals: List<PoiPoint>,
    val repairShops: List<PoiPoint>,
    val fuelStations: List<PoiPoint>,
    val hotels: List<PoiPoint>,
    val touristSpots: List<PoiPoint>,
    val selectedRouteStops: List<PoiPoint> = emptyList(),
    val ragInsights: List<RagInsight>,
    val telemetry: PlannerTelemetry? = null,
)
