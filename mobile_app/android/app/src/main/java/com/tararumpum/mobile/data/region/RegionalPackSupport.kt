package com.tararumpum.mobile.data.region

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

enum class RegionalStatePackId {
    KARNATAKA,
    KERALA,
    MAHARASHTRA,
    TAMIL_NADU,
}

data class RegionalStatePackSpec(
    val id: RegionalStatePackId,
    val stateName: String,
    val aliasAsset: String,
    val boundaryAsset: String? = null,
    val taxonomyAsset: String,
    val available: Boolean,
)

object RegionalStatePackCatalog {
    val specs: List<RegionalStatePackSpec> = listOf(
        RegionalStatePackSpec(
            id = RegionalStatePackId.KARNATAKA,
            stateName = "Karnataka",
            aliasAsset = "karnataka/karnataka_aliases.json",
            boundaryAsset = "karnataka/karnataka_boundary.geojson",
            taxonomyAsset = "regions/common_taxonomy.json",
            available = true,
        ),
        RegionalStatePackSpec(
            id = RegionalStatePackId.KERALA,
            stateName = "Kerala",
            aliasAsset = "regions/kerala_aliases.json",
            taxonomyAsset = "regions/common_taxonomy.json",
            available = false,
        ),
        RegionalStatePackSpec(
            id = RegionalStatePackId.MAHARASHTRA,
            stateName = "Maharashtra",
            aliasAsset = "regions/maharashtra_aliases.json",
            taxonomyAsset = "regions/common_taxonomy.json",
            available = false,
        ),
        RegionalStatePackSpec(
            id = RegionalStatePackId.TAMIL_NADU,
            stateName = "Tamil Nadu",
            aliasAsset = "regions/tamil_nadu_aliases.json",
            taxonomyAsset = "regions/common_taxonomy.json",
            available = false,
        ),
    )

    fun spec(id: RegionalStatePackId): RegionalStatePackSpec = specs.first { it.id == id }
}

data class RegionalLatLon(val lat: Double, val lon: Double)

class RegionalBoundary private constructor(
    private val ring: List<RegionalLatLon>,
) {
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
        fun fromAsset(context: Context, assetName: String): RegionalBoundary {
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
                    add(RegionalLatLon(lat = pair.getDouble(1), lon = pair.getDouble(0)))
                }
            }
            return RegionalBoundary(ring)
        }
    }
}

data class RegionalTaxonomyRule(
    val matchTag: String,
    val matchValue: String,
    val type: String,
    val subtype: String,
)

class RegionalTaxonomy private constructor(private val rules: List<RegionalTaxonomyRule>) {
    fun classify(tags: Map<String, String>): Pair<String, String>? {
        val lowered = tags.mapKeys { it.key.lowercase() }.mapValues { it.value.lowercase() }
        return rules.firstOrNull { rule ->
            val value = lowered[rule.matchTag] ?: return@firstOrNull false
            value == rule.matchValue || value.contains(rule.matchValue)
        }?.let { it.type to it.subtype }
    }

    companion object {
        fun fromAsset(context: Context, assetName: String): RegionalTaxonomy {
            val text = context.assets.open(assetName).bufferedReader().use { it.readText() }
            val arr = JSONArray(text)
            val rules = buildList {
                for (i in 0 until arr.length()) {
                    val row = arr.getJSONObject(i)
                    add(
                        RegionalTaxonomyRule(
                            matchTag = row.getString("tag"),
                            matchValue = row.getString("value"),
                            type = row.getString("type"),
                            subtype = row.getString("subtype"),
                        ),
                    )
                }
            }
            return RegionalTaxonomy(rules)
        }
    }
}

data class RegionalAliasEntry(
    val city: String,
    val district: String,
    val aliases: List<String>,
)

class RegionalAliasRegistry private constructor(private val entries: List<RegionalAliasEntry>) {
    private val cityToEntry: Map<String, RegionalAliasEntry> = buildMap {
        this@RegionalAliasRegistry.entries.forEach { entry ->
            put(normalize(entry.city), entry)
            entry.aliases.forEach { alias -> put(normalize(alias), entry) }
        }
    }

    fun districtFor(cityOrLocality: String): String? = cityToEntry[normalize(cityOrLocality)]?.district

    fun aliasesFor(cityOrLocality: String): List<String> = cityToEntry[normalize(cityOrLocality)]?.aliases ?: emptyList()

    companion object {
        fun fromAsset(context: Context, assetName: String): RegionalAliasRegistry {
            val text = context.assets.open(assetName).bufferedReader().use { it.readText() }
            val arr = JSONArray(text)
            val entries = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val aliasesJson = obj.optJSONArray("aliases") ?: JSONArray()
                    val aliases = buildList {
                        for (j in 0 until aliasesJson.length()) add(aliasesJson.getString(j))
                    }
                    add(
                        RegionalAliasEntry(
                            city = obj.getString("city"),
                            district = obj.optString("district", obj.getString("city")),
                            aliases = aliases,
                        ),
                    )
                }
            }
            return RegionalAliasRegistry(entries)
        }

        private fun normalize(value: String): String = value.trim().lowercase()
    }
}
