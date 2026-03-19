package com.tararumpum.mobile.data.karnataka

import org.json.JSONObject

data class KarnatakaPackManifest(
    val version: String,
    val format: String,
    val dataUrl: String,
    val checksumSha256: String,
    val sizeBytes: Long,
    val builtAtEpochMs: Long,
    val licenseSummary: String,
) {
    companion object {
        fun fromJson(text: String): KarnatakaPackManifest {
            val obj = JSONObject(text)
            return KarnatakaPackManifest(
                version = obj.getString("version"),
                format = obj.optString("format", "sqlite"),
                dataUrl = obj.getString("data_url"),
                checksumSha256 = obj.getString("checksum_sha256"),
                sizeBytes = obj.optLong("size_bytes", 0L),
                builtAtEpochMs = obj.optLong("built_at_epoch_ms", 0L),
                licenseSummary = obj.optString("license_summary", KarnatakaLicenseSummary),
            )
        }
    }
}

data class SearchFilters(
    val query: String = "",
    val lat: Double? = null,
    val lon: Double? = null,
    val radiusKm: Double? = null,
    val type: String? = null,
    val subtype: String? = null,
    val city: String? = null,
    val district: String? = null,
    val vegFriendly: Boolean? = null,
    val budget: String? = null,
    val mealType: String? = null,
    val tripPhase: String? = null,
    val destinationKey: String? = null,
    val routeProgressBucket: Int? = null,
    val requestScopeId: String? = null,
    val limit: Int = 20,
)

data class SearchResult(
    val poi: PoiEntity,
    val relevanceScore: Double,
    val geoScore: Double,
    val finalScore: Double,
    val distanceKm: Double?,
    val reasons: List<String>,
)

data class SearchStats(
    val totalMs: Long,
    val dbMs: Long,
    val rerankMs: Long,
    val cacheHit: Boolean,
    val candidateCount: Int,
)

data class SearchResponse(
    val results: List<SearchResult>,
    val stats: SearchStats,
)

data class ValidationStats(
    val totalPois: Int,
    val outsideBoundary: Int,
    val mergedPois: Int,
    val cityCounts: List<Pair<String, Int>>,
    val districtCounts: List<Pair<String, Int>>,
)
