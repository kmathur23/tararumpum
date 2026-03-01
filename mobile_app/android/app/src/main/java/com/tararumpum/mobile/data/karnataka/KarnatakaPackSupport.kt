package com.tararumpum.mobile.data.karnataka

import android.content.Context
import com.tararumpum.mobile.data.region.RegionalBoundary
import com.tararumpum.mobile.data.region.RegionalStatePackCatalog
import com.tararumpum.mobile.data.region.RegionalStatePackId
import com.tararumpum.mobile.data.region.RegionalTaxonomy
import org.json.JSONArray
import java.security.MessageDigest
import java.text.Normalizer
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

internal const val KarnatakaStateName = "Karnataka"
internal const val KarnatakaLicenseSummary = "OpenStreetMap contributors (ODbL), Wikidata (CC0), app-curated metadata"
private val KarnatakaStateSpec = RegionalStatePackCatalog.spec(RegionalStatePackId.KARNATAKA)

internal class KarnatakaBoundary private constructor(
    private val delegate: RegionalBoundary,
) {
    fun contains(lat: Double, lon: Double): Boolean = delegate.contains(lat, lon)

    companion object {
        fun fromAsset(context: Context, assetName: String = KarnatakaStateSpec.boundaryAsset ?: "karnataka/karnataka_boundary.geojson"): KarnatakaBoundary =
            KarnatakaBoundary(RegionalBoundary.fromAsset(context, assetName))
    }
}

internal data class TaxonomyRule(
    val matchTag: String,
    val matchValue: String,
    val type: String,
    val subtype: String,
)

internal class KarnatakaTaxonomy private constructor(private val delegate: RegionalTaxonomy) {
    fun classify(tags: Map<String, String>): Pair<String, String>? = delegate.classify(tags)

    companion object {
        fun fromAsset(context: Context, assetName: String = KarnatakaStateSpec.taxonomyAsset): KarnatakaTaxonomy =
            KarnatakaTaxonomy(RegionalTaxonomy.fromAsset(context, assetName))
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
