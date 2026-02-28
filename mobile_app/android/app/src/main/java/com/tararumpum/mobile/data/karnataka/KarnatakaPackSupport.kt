package com.tararumpum.mobile.data.karnataka

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal const val KarnatakaStateName = "Karnataka"
internal const val KarnatakaLicenseSummary = "OpenStreetMap contributors (ODbL), Wikidata (CC0), app-curated metadata"

internal data class LatLon(val lat: Double, val lon: Double)

internal data class KarnatakaBoundary(val ring: List<LatLon>) {
    fun contains(lat: Double, lon: Double): Boolean {
        if (ring.size < 3) return false
        var inside = false
        var j = ring.lastIndex
        for (i in ring.indices) {
            val xi = ring[i].lon
            val yi = ring[i].lat
            val xj = ring[j].lon
            val yj = ring[j].lat
            val intersect = ((yi > lat) != (yj > lat)) &&
                (lon < (xj - xi) * (lat - yi) / ((yj - yi).takeIf { abs(it) > 1e-9 } ?: 1e-9) + xi)
            if (intersect) inside = !inside
            j = i
        }
        return inside
    }

    companion object {
        fun fromAsset(context: Context, assetName: String = "karnataka/karnataka_boundary.geojson"): KarnatakaBoundary {
            val text = context.assets.open(assetName).bufferedReader().use { it.readText() }
            val obj = JSONObject(text)
            val coordinates = when (obj.optString("type")) {
                "FeatureCollection" -> obj.getJSONArray("features").getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
                "Feature" -> obj.getJSONObject("geometry").getJSONArray("coordinates")
                else -> obj.getJSONArray("coordinates")
            }
            val outer = if (coordinates.getJSONArray(0).opt(0) is JSONArray) coordinates.getJSONArray(0) else coordinates
            val ring = buildList {
                for (i in 0 until outer.length()) {
                    val pair = outer.getJSONArray(i)
                    add(LatLon(lat = pair.getDouble(1), lon = pair.getDouble(0)))
                }
            }
            return KarnatakaBoundary(ring)
        }
    }
}

internal data class TaxonomyRule(
    val matchTag: String,
    val matchValue: String,
    val type: String,
    val subtype: String,
)

internal class KarnatakaTaxonomy private constructor(private val rules: List<TaxonomyRule>) {
    fun classify(tags: Map<String, String>): Pair<String, String>? {
        val lowered = tags.mapKeys { it.key.lowercase() }.mapValues { it.value.lowercase() }
        return rules.firstOrNull { rule ->
            val value = lowered[rule.matchTag] ?: return@firstOrNull false
            value == rule.matchValue || value.contains(rule.matchValue)
        }?.let { it.type to it.subtype }
    }

    companion object {
        fun fromAsset(context: Context, assetName: String = "karnataka/karnataka_taxonomy.json"): KarnatakaTaxonomy {
            val text = context.assets.open(assetName).bufferedReader().use { it.readText() }
            val arr = JSONArray(text)
            val rules = buildList {
                for (i in 0 until arr.length()) {
                    val row = arr.getJSONObject(i)
                    add(
                        TaxonomyRule(
                            matchTag = row.getString("tag"),
                            matchValue = row.getString("value"),
                            type = row.getString("type"),
                            subtype = row.getString("subtype"),
                        ),
                    )
                }
            }
            return KarnatakaTaxonomy(rules)
        }
    }
}

internal object KarnatakaText {
    fun normalize(value: String): String = Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
        .replace("[\\p{InCombiningDiacriticalMarks}]".toRegex(), "")
        .replace("[^a-z0-9 ]".toRegex(), " ")
        .replace("\\s+".toRegex(), " ")
        .trim()

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes)
        .joinToString("") { "%02x".format(it) }

    fun compactTags(tags: Map<String, String>): String? =
        tags.entries
            .filter { it.key.isNotBlank() && it.value.isNotBlank() }
            .sortedBy { it.key }
            .joinToString("|") { "${it.key}=${it.value}" }
            .ifBlank { null }
}

internal object KarnatakaGeo {
    fun geoCell(lat: Double, lon: Double, cellDeg: Double = 0.08): String {
        val latCell = ((lat + 90.0) / cellDeg).toInt()
        val lonCell = ((lon + 180.0) / cellDeg).toInt()
        return "$latCell:$lonCell"
    }

    fun surroundingCells(lat: Double, lon: Double, radiusKm: Double, cellDeg: Double = 0.08): List<String> {
        val centerLat = ((lat + 90.0) / cellDeg).toInt()
        val centerLon = ((lon + 180.0) / cellDeg).toInt()
        val delta = kotlin.math.ceil(radiusKm / 8.8).toInt().coerceAtLeast(1)
        return buildList {
            for (dLat in -delta..delta) {
                for (dLon in -delta..delta) {
                    add("${centerLat + dLat}:${centerLon + dLon}")
                }
            }
        }
    }

    fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val earthRadiusKm = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadiusKm * c
    }
}
