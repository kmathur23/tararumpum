package com.tararumpum.mobile.data.karnataka

import android.os.SystemClock
import androidx.sqlite.db.SimpleSQLiteQuery
import com.tararumpum.mobile.util.LruMap
import kotlin.math.exp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PoiSearchService(
    private val db: KarnatakaPackDatabase,
    private val cacheSize: Int = 96,
) {
    private val responseCache = LruMap<String, SearchResponse>(cacheSize)
    private val cacheLock = Any()

    suspend fun search(filters: SearchFilters): SearchResponse = withContext(Dispatchers.Default) {
        val started = SystemClock.elapsedRealtime()
        val key = cacheKey(filters)
        synchronized(cacheLock) { responseCache[key] }?.let { cached ->
            return@withContext cached.copy(
                stats = cached.stats.copy(totalMs = SystemClock.elapsedRealtime() - started, cacheHit = true),
            )
        }
        val dbStart = SystemClock.elapsedRealtime()
        val candidates = queryCandidates(filters)
        val dbMs = SystemClock.elapsedRealtime() - dbStart
        val rerankStart = SystemClock.elapsedRealtime()
        val reranked = rerank(filters, candidates)
        val rerankMs = SystemClock.elapsedRealtime() - rerankStart
        val out = SearchResponse(
            results = reranked,
            stats = SearchStats(
                totalMs = SystemClock.elapsedRealtime() - started,
                dbMs = dbMs,
                rerankMs = rerankMs,
                cacheHit = false,
                candidateCount = candidates.size,
            ),
        )
        synchronized(cacheLock) { responseCache[key] = out }
        out
    }

    suspend fun latestMetadata(): PackMetadataEntity? = db.packMetadataDao().latest()

    private suspend fun queryCandidates(filters: SearchFilters): List<PoiEntity> {
        val query = filters.query.trim()
        return if (query.isBlank()) {
            val geoCells = geoCells(filters)
            db.poiDao().nearbyPrefilter(
                geoCells = geoCells.ifEmpty { listOf("-1:-1") },
                city = filters.city,
                district = filters.district,
                type = filters.type,
                subtype = filters.subtype,
                limit = filters.limit * 8,
            )
        } else {
            val args = mutableListOf<Any>()
            val sql = buildString {
                append(
                    "SELECT p.stable_id, p.name, p.normalizedName, p.type, p.subtype, p.lat, p.lon, p.locality, p.city, p.district, p.state, p.address, " +
                        "p.tagsCompact, p.description, p.openingHours, p.phone, p.website, p.cuisine, p.priceBand, p.rating, p.source, p.sourceRef, p.license, p.last_updated AS lastUpdated, p.popularityScore, p.geo_cell AS geoCell, " +
                        "bm25(karnataka_poi_fts, 8.0, 5.0, 3.0, 2.5, 1.0, 0.5) AS ftsRank " +
                        "FROM karnataka_poi_fts JOIN karnataka_poi p ON p.stable_id = karnataka_poi_fts.poi_id WHERE karnataka_poi_fts MATCH ? ",
                )
                args += buildMatchQuery(query)
                filters.type?.let { append("AND p.type = ? "); args += it }
                filters.subtype?.let { append("AND p.subtype = ? "); args += it }
                filters.city?.let { append("AND p.city = ? "); args += it }
                filters.district?.let { append("AND p.district = ? "); args += it }
                val geoCells = geoCells(filters)
                if (geoCells.isNotEmpty()) {
                    append("AND p.geo_cell IN (")
                    append(geoCells.joinToString(",") { "?" })
                    append(") ")
                    args.addAll(geoCells)
                }
                append("ORDER BY ftsRank LIMIT ?")
                args += filters.limit.coerceAtLeast(10) * 8
            }
            db.poiDao().rawSearch(SimpleSQLiteQuery(sql, args.toTypedArray())).map { it.toEntity() }
        }
    }

    private fun rerank(filters: SearchFilters, candidates: List<PoiEntity>): List<SearchResult> {
        val geoLat = filters.lat
        val geoLon = filters.lon
        val requestedType = filters.type?.lowercase()
        val requestedSubtype = filters.subtype?.lowercase()
        val mealType = filters.mealType?.trim()?.lowercase()
        val seenFamilies = hashMapOf<String, Int>()
        return candidates.mapNotNull { poi ->
            val distanceKm = if (geoLat != null && geoLon != null) KarnatakaGeo.haversineKm(geoLat, geoLon, poi.lat, poi.lon) else null
            if (distanceKm != null && filters.radiusKm != null && distanceKm > filters.radiusKm) return@mapNotNull null
            val relevance = textualScore(filters.query, poi)
            val geoScore = when {
                distanceKm == null -> 0.5
                else -> exp(-(distanceKm / (filters.radiusKm ?: 12.0)).coerceAtLeast(0.05))
            }
            val typeBoost = when {
                requestedType == null -> 0.0
                poi.type.lowercase() == requestedType -> 0.18
                else -> -0.08
            }
            val subtypeBoost = when {
                requestedSubtype == null -> 0.0
                poi.subtype.orEmpty().lowercase().contains(requestedSubtype) -> 0.16
                else -> 0.0
            }
            val budgetBoost = if (filters.budget != null && poi.priceBand?.contains(filters.budget, ignoreCase = true) == true) 0.08 else 0.0
            val vegBoost = if (filters.vegFriendly == true && poi.tagsCompact?.contains("veg", ignoreCase = true) == true) 0.08 else 0.0
            val mealBoost = if (requestedType == "restaurant" && !mealType.isNullOrBlank()) {
                mealSuitabilityScore(poi, mealType) * 0.14
            } else {
                0.0
            }
            val familyKey = "${poi.type}:${poi.subtype}"
            val diversityPenalty = (seenFamilies[familyKey] ?: 0) * 0.07
            seenFamilies[familyKey] = (seenFamilies[familyKey] ?: 0) + 1
            val final = (relevance * 0.42) + (geoScore * 0.28) + (poi.popularityScore * 0.2) + typeBoost + subtypeBoost + budgetBoost + vegBoost + mealBoost - diversityPenalty
            SearchResult(
                poi = poi,
                relevanceScore = relevance,
                geoScore = geoScore,
                finalScore = final,
                distanceKm = distanceKm,
                reasons = buildList {
                    if (relevance > 0.55) add("text-match")
                    if (geoScore > 0.55) add("nearby")
                    if (typeBoost > 0.0) add("type-match")
                    if (subtypeBoost > 0.0) add("subtype-match")
                    if (poi.popularityScore >= 0.8) add("high-popularity")
                    if (mealBoost >= 0.08) add("meal-fit")
                },
            )
        }.sortedByDescending { it.finalScore }.take(filters.limit)
    }

    private fun mealSuitabilityScore(poi: PoiEntity, mealType: String): Double {
        val text = buildString {
            append(poi.normalizedName)
            append(' ')
            append(poi.subtype.orEmpty().lowercase())
            append(' ')
            append(poi.cuisine.orEmpty().lowercase())
            append(' ')
            append(poi.tagsCompact.orEmpty().lowercase())
        }
        return when (mealType) {
            "breakfast" -> if (listOf("breakfast", "idli", "dosa", "tiffin", "coffee", "bakery").any { it in text }) 1.0 else 0.22
            "lunch" -> if (listOf("lunch", "thali", "meal", "meals", "biryani").any { it in text }) 1.0 else 0.3
            "snack", "snacks", "tea" -> if (listOf("snack", "tea", "coffee", "bakery", "chaat").any { it in text }) 1.0 else 0.28
            "dinner" -> if (listOf("dinner", "grill", "bar", "bistro", "multicuisine").any { it in text }) 1.0 else 0.34
            else -> 0.4
        }
    }

    private fun textualScore(query: String, poi: PoiEntity): Double {
        if (query.isBlank()) return 0.4
        val normalized = KarnatakaText.normalize(query)
        var score = 0.0
        if (poi.normalizedName.contains(normalized)) score += 0.55
        if (poi.subtype.orEmpty().lowercase().contains(normalized)) score += 0.18
        if (poi.city.lowercase().contains(normalized) || poi.district.orEmpty().lowercase().contains(normalized)) score += 0.12
        if (poi.tagsCompact.orEmpty().lowercase().contains(normalized)) score += 0.10
        if (poi.description.orEmpty().lowercase().contains(normalized)) score += 0.05
        return score.coerceAtMost(1.0)
    }

    private fun buildMatchQuery(query: String): String = KarnatakaText.normalize(query)
        .split(' ')
        .filter { it.length >= 2 }
        .joinToString(" AND ") { "$it*" }
        .ifBlank { "*" }

    private fun geoCells(filters: SearchFilters): List<String> = if (filters.lat != null && filters.lon != null) {
        KarnatakaGeo.surroundingCells(filters.lat, filters.lon, filters.radiusKm ?: 12.0)
    } else {
        emptyList()
    }

    private fun cacheKey(filters: SearchFilters): String = listOf(
        filters.query.trim().lowercase(),
        filters.lat?.let { "%.4f".format(it) },
        filters.lon?.let { "%.4f".format(it) },
        filters.radiusKm?.let { "%.1f".format(it) },
        filters.type,
        filters.subtype,
        filters.city,
        filters.district,
        filters.vegFriendly,
        filters.budget,
        filters.mealType?.trim()?.lowercase(),
        filters.tripPhase?.trim()?.lowercase(),
        filters.destinationKey?.trim()?.lowercase(),
        filters.routeProgressBucket,
        filters.requestScopeId?.trim()?.lowercase(),
        filters.limit,
    ).joinToString("|")

    private fun PoiSearchRow.toEntity(): PoiEntity = PoiEntity(
        stableId = stable_id,
        name = name,
        normalizedName = normalizedName,
        type = type,
        subtype = subtype,
        lat = lat,
        lon = lon,
        locality = locality,
        city = city,
        district = district,
        state = state,
        address = address,
        tagsCompact = tagsCompact,
        description = description,
        openingHours = openingHours,
        phone = phone,
        website = website,
        cuisine = cuisine,
        priceBand = priceBand,
        rating = rating,
        source = source,
        sourceRef = sourceRef,
        license = license,
        lastUpdated = lastUpdated,
        popularityScore = popularityScore,
        geoCell = geoCell,
    )
}
