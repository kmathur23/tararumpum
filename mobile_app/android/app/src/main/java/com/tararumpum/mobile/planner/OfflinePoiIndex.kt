package com.tararumpum.mobile.planner

import android.content.Context
import com.tararumpum.mobile.model.PoiPoint
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.json.JSONArray

/**
 * Offline POI index for large India datasets.
 * Uses a grid-cell spatial index in memory (no vector DB).
 */
class OfflinePoiIndex private constructor(
    private val points: List<PoiRecord>,
    private val cellIndex: Map<Long, IntArray>,
    private val cellDeg: Double,
) {
    fun queryNear(
        lat: Double,
        lon: Double,
        categories: Set<String>,
        radiusM: Int,
        limit: Int,
    ): List<PoiPoint> {
        if (points.isEmpty() || limit <= 0) {
            return emptyList()
        }
        val radiusKm = radiusM.coerceAtLeast(250) / 1000.0
        val normalizedCats = normalizeCategories(categories)
        val candidateIds = collectCandidates(
            centerLat = lat,
            centerLon = lon,
            radiusKm = radiusKm,
        )
        val out = mutableListOf<ScoredPoi>()
        for (idx in candidateIds) {
            val row = points.getOrNull(idx) ?: continue
            if (normalizedCats.isNotEmpty() && !matchesCategory(row.category, normalizedCats)) {
                continue
            }
            val distanceKm = haversineKm(lat, lon, row.lat, row.lon)
            if (distanceKm > radiusKm) continue
            out += ScoredPoi(distanceKm = distanceKm, poi = row)
        }
        return out.sortedBy { it.distanceKm }
            .take(limit)
            .map { scored ->
                scored.poi.toPoiPoint(
                    extraTags = mapOf(
                        "distance_from_route_km" to String.format("%.2f", scored.distanceKm),
                        "offline_source" to "true",
                    ),
                )
            }
    }

    fun queryAlongRoute(
        polyline: List<Pair<Double, Double>>,
        categories: Set<String>,
        radiusM: Int,
        samples: Int,
        limit: Int,
    ): List<PoiPoint> {
        if (points.isEmpty() || limit <= 0 || polyline.isEmpty()) {
            return emptyList()
        }
        val routeSamples = samplePolyline(polyline, samples.coerceIn(2, 18))
        val radiusKm = radiusM.coerceAtLeast(250) / 1000.0
        val normalizedCats = normalizeCategories(categories)

        val candidateIds = linkedSetOf<Int>()
        routeSamples.forEach { sample ->
            val candidates = collectCandidates(
                centerLat = sample.first,
                centerLon = sample.second,
                radiusKm = radiusKm,
            )
            candidates.forEach { idx -> candidateIds += idx }
        }

        val out = mutableListOf<ScoredPoi>()
        for (idx in candidateIds) {
            val row = points.getOrNull(idx) ?: continue
            if (normalizedCats.isNotEmpty() && !matchesCategory(row.category, normalizedCats)) {
                continue
            }
            var bestDistanceKm = Double.MAX_VALUE
            for (sample in routeSamples) {
                val distanceKm = haversineKm(sample.first, sample.second, row.lat, row.lon)
                if (distanceKm < bestDistanceKm) {
                    bestDistanceKm = distanceKm
                }
            }
            if (bestDistanceKm <= radiusKm) {
                out += ScoredPoi(distanceKm = bestDistanceKm, poi = row)
            }
        }

        return out.sortedBy { it.distanceKm }
            .take(limit)
            .map { scored ->
                scored.poi.toPoiPoint(
                    extraTags = mapOf(
                        "distance_from_route_km" to String.format("%.2f", scored.distanceKm),
                        "offline_source" to "true",
                    ),
                )
            }
    }

    fun stats(): Stats = Stats(points = points.size, indexedCells = cellIndex.size)

    data class Stats(
        val points: Int,
        val indexedCells: Int,
    )

    companion object {
        fun fromSeededAsset(
            context: Context,
            assetName: String = "india_offline_poi.json",
            cellDeg: Double = 0.12,
        ): OfflinePoiIndex {
            val text = runCatching {
                context.assets.open(assetName).bufferedReader().use { it.readText() }
            }.getOrDefault("[]")
            return fromJson(text, cellDeg = cellDeg)
        }

        fun fromJson(jsonText: String, cellDeg: Double = 0.12): OfflinePoiIndex {
            val docs = parse(jsonText)
            val index = buildCellIndex(docs, cellDeg.coerceIn(0.04, 0.25))
            return OfflinePoiIndex(points = docs, cellIndex = index, cellDeg = cellDeg.coerceIn(0.04, 0.25))
        }

        private fun parse(jsonText: String): List<PoiRecord> {
            return runCatching {
                val arr = JSONArray(jsonText)
                buildList {
                    for (i in 0 until arr.length()) {
                        val row = arr.optJSONObject(i) ?: continue
                        val id = row.optString("id").trim().ifBlank { "offline:$i" }
                        val name = row.optString("name").trim().ifBlank { "Nearby option" }
                        val lat = row.optDouble("lat", Double.NaN)
                        val lon = row.optDouble("lon", Double.NaN)
                        if (!lat.isFinite() || !lon.isFinite()) continue
                        val category = row.optString("category").trim().ifBlank { "poi" }
                        val area = row.optString("area").trim().ifBlank { "-" }
                        val city = row.optString("city").trim()
                        val state = row.optString("state").trim()
                        val locality = row.optString("locality").trim()
                        val tags = mutableMapOf<String, String>()
                        row.optJSONObject("tags")?.let { tagObj ->
                            tagObj.keys().forEach { key ->
                                val value = tagObj.optString(key).trim()
                                if (value.isNotBlank()) {
                                    tags[key] = value
                                }
                            }
                        }
                        if (city.isNotBlank() && tags["city"].isNullOrBlank()) {
                            tags["city"] = city
                        }
                        if (state.isNotBlank() && tags["state"].isNullOrBlank()) {
                            tags["state"] = state
                        }
                        if (locality.isNotBlank() && tags["locality"].isNullOrBlank()) {
                            tags["locality"] = locality
                        }
                        row.optJSONArray("aliases")?.let { aliases ->
                            val aliasList = mutableListOf<String>()
                            for (aliasIndex in 0 until aliases.length()) {
                                aliases.optString(aliasIndex).trim().takeIf { it.isNotBlank() }?.let(aliasList::add)
                            }
                            if (aliasList.isNotEmpty() && tags["aliases"].isNullOrBlank()) {
                                tags["aliases"] = aliasList.joinToString(", ")
                            }
                        }
                        add(
                            PoiRecord(
                                id = "offline:$id",
                                name = name,
                                lat = lat,
                                lon = lon,
                                category = category,
                                area = area,
                                tags = tags,
                            ),
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

        private fun buildCellIndex(points: List<PoiRecord>, cellDeg: Double): Map<Long, IntArray> {
            if (points.isEmpty()) return emptyMap()
            val buckets = linkedMapOf<Long, MutableList<Int>>()
            points.forEachIndexed { idx, poi ->
                val key = cellKey(poi.lat, poi.lon, cellDeg)
                buckets.getOrPut(key) { mutableListOf() }.add(idx)
            }
            return buckets.mapValues { (_, ids) -> ids.toIntArray() }
        }

        private fun cellKey(lat: Double, lon: Double, cellDeg: Double): Long {
            val latCell = ((lat + 90.0) / cellDeg).toInt().coerceAtLeast(0)
            val lonCell = ((lon + 180.0) / cellDeg).toInt().coerceAtLeast(0)
            return (latCell.toLong() shl 32) or (lonCell.toLong() and 0xFFFFFFFFL)
        }

        private fun normalizeCategories(categories: Set<String>): Set<String> =
            categories.map { normalizeCategory(it) }.filter { it.isNotBlank() }.toSet()

        private fun normalizeCategory(value: String): String =
            value.trim().lowercase().replace("_", " ").replace("-", " ")

        private fun matchesCategory(category: String, normalizedCats: Set<String>): Boolean {
            val cat = normalizeCategory(category)
            if (cat in normalizedCats) return true
            return normalizedCats.any { wanted ->
                cat.contains(wanted) || wanted.contains(cat)
            }
        }
    }

    private fun collectCandidates(centerLat: Double, centerLon: Double, radiusKm: Double): IntArray {
        val latDelta = (radiusKm / 111.0).coerceAtLeast(cellDeg)
        val lonDelta = (radiusKm / (111.0 * cos(Math.toRadians(centerLat)).coerceAtLeast(0.2))).coerceAtLeast(cellDeg)
        val minLat = centerLat - latDelta
        val maxLat = centerLat + latDelta
        val minLon = centerLon - lonDelta
        val maxLon = centerLon + lonDelta

        val latStart = ((minLat + 90.0) / cellDeg).toInt()
        val latEnd = ((maxLat + 90.0) / cellDeg).toInt()
        val lonStart = ((minLon + 180.0) / cellDeg).toInt()
        val lonEnd = ((maxLon + 180.0) / cellDeg).toInt()

        val out = linkedSetOf<Int>()
        for (latCell in latStart..latEnd) {
            for (lonCell in lonStart..lonEnd) {
                val key = (latCell.toLong() shl 32) or (lonCell.toLong() and 0xFFFFFFFFL)
                cellIndex[key]?.forEach { idx -> out += idx }
            }
        }
        return out.toIntArray()
    }

    private fun PoiRecord.toPoiPoint(extraTags: Map<String, String>): PoiPoint =
        PoiPoint(
            id = id,
            name = name,
            lat = lat,
            lon = lon,
            category = category,
            area = area,
            tags = tags + extraTags,
        )

    private fun samplePolyline(polyline: List<Pair<Double, Double>>, samples: Int): List<Pair<Double, Double>> {
        if (polyline.size <= 2) return polyline
        val safeSamples = samples.coerceAtLeast(2)
        val out = mutableListOf<Pair<Double, Double>>()
        out += polyline.first()
        val step = (polyline.size - 1).toDouble() / (safeSamples - 1).toDouble()
        for (i in 1 until safeSamples - 1) {
            val idx = (i * step).toInt().coerceIn(1, polyline.lastIndex - 1)
            out += polyline[idx]
        }
        out += polyline.last()
        return out.distinct()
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

    private data class PoiRecord(
        val id: String,
        val name: String,
        val lat: Double,
        val lon: Double,
        val category: String,
        val area: String,
        val tags: Map<String, String>,
    )

    private data class ScoredPoi(
        val distanceKm: Double,
        val poi: PoiRecord,
    )
}
