package com.tararumpum.mobile.data.karnataka

import android.content.Context
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import com.tararumpum.mobile.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val BuilderWorkerName = "KarnatakaPackBuilder"

internal data class DistrictTile(
    val key: String,
    val district: String,
    val minLat: Double,
    val minLon: Double,
    val maxLat: Double,
    val maxLon: Double,
)

internal data class CollectorSpec(
    val key: String,
    val overpassFilter: String,
    val fallbackType: String,
    val fallbackSubtype: String,
)

internal data class CollectedPoi(
    val stableId: String,
    val name: String,
    val lat: Double,
    val lon: Double,
    val district: String,
    val tags: Map<String, String>,
    val source: String,
    val sourceRef: String,
    val type: String,
    val subtype: String,
) {
    val aliases: List<String>
        get() = listOf(name, district, tags["addr:city"].orEmpty(), tags["brand"].orEmpty()).filter { it.isNotBlank() }

    fun toEntity(): PoiEntity {
        val city = tags["addr:city"].orEmpty().ifBlank { district }
        return PoiEntity(
            stableId = stableId,
            name = name,
            normalizedName = KarnatakaText.normalize(name),
            type = type,
            subtype = subtype,
            lat = lat,
            lon = lon,
            locality = tags["addr:suburb"] ?: tags["addr:place"] ?: district,
            city = city,
            district = district,
            address = listOf(tags["addr:housenumber"], tags["addr:street"], tags["addr:postcode"]).filterNotNull().filter { it.isNotBlank() }.joinToString(", ").ifBlank { null },
            tagsCompact = KarnatakaText.compactTags(tags),
            description = tags["description"],
            openingHours = tags["opening_hours"],
            phone = tags["phone"] ?: tags["contact:phone"],
            website = tags["website"] ?: tags["contact:website"] ?: tags["wikipedia"],
            cuisine = tags["cuisine"],
            priceBand = tags["price"] ?: tags["charge"],
            rating = null,
            source = source,
            sourceRef = sourceRef,
            license = KarnatakaLicenseSummary,
            lastUpdated = System.currentTimeMillis(),
            popularityScore = 0.55 + if (!tags["wikidata"].isNullOrBlank()) 0.15 else 0.0,
            geoCell = KarnatakaGeo.geoCell(lat, lon),
        )
    }

    fun toFts(): PoiFtsRow = PoiFtsRow(
        poiId = stableId,
        name = name,
        subtype = subtype,
        city = tags["addr:city"].orEmpty().ifBlank { district },
        district = district,
        tagsKeywords = listOfNotNull(tags["cuisine"], tags["tourism"], tags["historic"], tags["natural"], tags["amenity"], tags["leisure"]).joinToString(" "),
        description = tags["description"],
    )
}

internal class OverpassCollectorClient(
    private val client: OkHttpClient = OkHttpClient(),
) {
    suspend fun collect(
        tile: DistrictTile,
        spec: CollectorSpec,
        endpoint: String,
        sinceEpochMs: Long? = null,
    ): List<CollectedPoi> = withContext(Dispatchers.IO) {
        val newerClause = sinceEpochMs?.let {
            val iso = Instant.ofEpochMilli(it).atOffset(ZoneOffset.UTC).format(DateTimeFormatter.ISO_INSTANT)
            "(newer:\"$iso\")"
        }.orEmpty()
        val query = """
            [out:json][timeout:45];
            (
              node$newerClause[${spec.overpassFilter}](${tile.minLat},${tile.minLon},${tile.maxLat},${tile.maxLon});
              way$newerClause[${spec.overpassFilter}](${tile.minLat},${tile.minLon},${tile.maxLat},${tile.maxLon});
              relation$newerClause[${spec.overpassFilter}](${tile.minLat},${tile.minLon},${tile.maxLat},${tile.maxLon});
            );
            out center tags;
        """.trimIndent()
        var lastError: Throwable? = null
        repeat(3) { attempt ->
            runCatching {
                client.newCall(
                    Request.Builder()
                        .url(endpoint)
                        .post(okhttp3.FormBody.Builder().add("data", query).build())
                        .build(),
                ).execute().use { response ->
                    require(response.isSuccessful) { "Overpass ${response.code}" }
                    response.body?.string().orEmpty()
                }
            }.onSuccess { body ->
                return@withContext parseOverpass(body, tile, spec)
            }.onFailure {
                lastError = it
                if (attempt < 2) {
                    delay((300L * (attempt + 1)).coerceAtMost(1200L))
                }
            }
        }
        throw lastError ?: IllegalStateException("Overpass query failed")
    }

    private fun parseOverpass(jsonText: String, tile: DistrictTile, spec: CollectorSpec): List<CollectedPoi> {
        val arr = JSONObject(jsonText).optJSONArray("elements") ?: JSONArray()
        val out = mutableListOf<CollectedPoi>()
        for (i in 0 until arr.length()) {
            val row = arr.optJSONObject(i) ?: continue
            val tagsObj = row.optJSONObject("tags") ?: JSONObject()
            val name = tagsObj.optString("name").trim()
            if (name.isBlank()) continue
            val lat = row.optDouble("lat", Double.NaN).takeUnless { it.isNaN() }
                ?: row.optJSONObject("center")?.optDouble("lat", Double.NaN)
                ?: Double.NaN
            val lon = row.optDouble("lon", Double.NaN).takeUnless { it.isNaN() }
                ?: row.optJSONObject("center")?.optDouble("lon", Double.NaN)
                ?: Double.NaN
            if (lat.isNaN() || lon.isNaN()) continue
            val tags = buildMap<String, String> {
                tagsObj.keys().forEach { key -> put(key, tagsObj.optString(key)) }
            }
            out += CollectedPoi(
                stableId = "osm:${row.optString("type")}:${row.optLong("id")}",
                name = name,
                lat = lat,
                lon = lon,
                district = tile.district,
                tags = tags,
                source = "OSM",
                sourceRef = "${row.optString("type")}/${row.optLong("id")}",
                type = spec.fallbackType,
                subtype = spec.fallbackSubtype,
            )
        }
        return out
    }
}

internal class WikidataEnrichmentClient(
    private val client: OkHttpClient = OkHttpClient(),
) {
    suspend fun enrich(qid: String): Map<String, String> = withContext(Dispatchers.IO) {
        if (qid.isBlank()) return@withContext emptyMap()
        val url = "https://www.wikidata.org/wiki/Special:EntityData/${qid}.json"
        runCatching {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@use emptyMap<String, String>()
                val body = response.body?.string().orEmpty()
                val obj = JSONObject(body).optJSONObject("entities")?.optJSONObject(qid) ?: return@use emptyMap<String, String>()
                buildMap {
                    obj.optJSONObject("descriptions")?.optJSONObject("en")?.optString("value")?.takeIf { it.isNotBlank() }?.let { put("description", it) }
                    obj.optJSONObject("sitelinks")?.optJSONObject("enwiki")?.optString("url")?.takeIf { it.isNotBlank() }?.let { put("website", it) }
                }
            }
        }.getOrElse { emptyMap() }
    }
}

internal class KarnatakaPackBuilder(
    private val context: Context,
    private val db: KarnatakaPackDatabase = KarnatakaPackDatabase.get(context),
    private val overpassClient: OverpassCollectorClient = OverpassCollectorClient(),
    private val wikidataClient: WikidataEnrichmentClient = WikidataEnrichmentClient(),
    private val overpassEndpoints: List<String>,
) {
    private val boundary by lazy { KarnatakaBoundary.fromAsset(context) }
    private val taxonomy by lazy { KarnatakaTaxonomy.fromAsset(context) }
    private val aliases by lazy { KarnatakaAliasRegistry.fromAsset(context) }
    private val ogdImporter by lazy {
        KarnatakaOgdImporter(
            context = context,
            db = db,
            nominatimUrl = BuildConfig.NOMINATIM_URL,
            boundary = boundary,
            aliases = aliases,
        )
    }
    private val tiles by lazy { loadTiles(context) }
    private val collectors = listOf(
        CollectorSpec("restaurants", "\"amenity\"~\"restaurant|cafe|fast_food|food_court\"", "RESTAURANT", "restaurant"),
        CollectorSpec("hotels", "\"tourism\"~\"hotel|hostel|guest_house|resort|camp_site|apartment\"", "HOTEL", "hotel"),
        CollectorSpec("attractions", "\"tourism\"~\"attraction|museum|gallery|zoo|theme_park\"", "ATTRACTION", "attraction"),
        CollectorSpec("heritage", "\"historic\"~\".*\"", "ATTRACTION", "heritage"),
        CollectorSpec("nature", "\"natural\"~\"waterfall|peak|beach\"", "ATTRACTION", "nature"),
        CollectorSpec("leisure", "\"leisure\"~\"park|garden\"", "ATTRACTION", "park"),
        CollectorSpec("worship", "\"amenity\"=\"place_of_worship\"", "ATTRACTION", "temple"),
        CollectorSpec("transit", "\"railway\"=\"station\"", "TRANSIT", "station"),
        CollectorSpec("bus", "\"amenity\"=\"bus_station\"", "TRANSIT", "bus_station"),
        CollectorSpec("air", "\"aeroway\"=\"aerodrome\"", "TRANSIT", "airport"),
        CollectorSpec("hospitals", "\"amenity\"=\"hospital\"", "AMENITY", "hospital"),
        CollectorSpec("fuel", "\"amenity\"=\"fuel\"", "AMENITY", "fuel_station"),
    )

    suspend fun buildOrRefresh(
        buildId: String = "karnataka-${Instant.now().toEpochMilli()}",
        sinceEpochMs: Long? = null,
    ): ValidationStats = coroutineScope {
        db.packBuildStatsDao().upsert(
            PackBuildStatsEntity(
                buildId = buildId,
                startedAt = System.currentTimeMillis(),
                finishedAt = null,
                totalCollected = 0,
                totalInserted = 0,
                totalMerged = 0,
                totalRejectedOutsideBoundary = 0,
                manifestJson = "{}",
            ),
        )
        val allCollected = mutableListOf<CollectedPoi>()
        var rejectedOutside = 0
        var mergedCount = 0
        for (collector in collectors) {
            for (tile in tiles) {
                val checkpointKey = "${collector.key}:${tile.key}"
                val checkpoint = db.builderCheckpointDao().find(checkpointKey)
                if (checkpoint?.status == "done" && sinceEpochMs == null) continue
                val endpoint = overpassEndpoints[(tile.key.hashCode().absoluteValue()) % overpassEndpoints.size]
                val collected = runCatching {
                    overpassClient.collect(
                        tile = tile,
                        spec = collector,
                        endpoint = endpoint,
                        sinceEpochMs = sinceEpochMs,
                    )
                }.getOrElse { emptyList() }
                val normalized = enrichAndNormalize(collected)
                val inside = normalized.filter { boundary.contains(it.lat, it.lon) }
                rejectedOutside += normalized.size - inside.size
                val deduped = dedupeCollectedPois(inside)
                mergedCount += (inside.size - deduped.size).coerceAtLeast(0)
                upsertChunk(deduped)
                allCollected += deduped
                db.builderCheckpointDao().upsert(
                    BuilderCheckpointEntity(
                        checkpointKey = checkpointKey,
                        workerName = BuilderWorkerName,
                        stage = collector.key,
                        chunkKey = tile.key,
                        status = "done",
                        attempts = (checkpoint?.attempts ?: 0) + 1,
                        cursor = null,
                        updatedAt = System.currentTimeMillis(),
                        lastError = null,
                    ),
                )
            }
        }
        val ogdStats = runCatching { ogdImporter.importConfiguredSources() }.getOrDefault(
            KarnatakaOgdImportStats(
                sourcesVisited = 0,
                rowsParsed = 0,
                imported = 0,
                matchedExisting = 0,
                geocoded = 0,
                skipped = 0,
            ),
        )
        val validation = validateCurrent()
        db.packBuildStatsDao().upsert(
            PackBuildStatsEntity(
                buildId = buildId,
                startedAt = db.packBuildStatsDao().latest()?.startedAt ?: System.currentTimeMillis(),
                finishedAt = System.currentTimeMillis(),
                totalCollected = allCollected.size,
                totalInserted = validation.totalPois,
                totalMerged = mergedCount,
                totalRejectedOutsideBoundary = rejectedOutside,
                manifestJson = JSONObject(
                    mapOf(
                        "buildId" to buildId,
                        "collected" to allCollected.size,
                        "inserted" to validation.totalPois,
                        "outsideBoundary" to rejectedOutside,
                        "sinceEpochMs" to sinceEpochMs,
                        "ogdImported" to ogdStats.imported,
                        "ogdMatchedExisting" to ogdStats.matchedExisting,
                    ),
                ).toString(),
            ),
        )
        validation.copy(mergedPois = mergedCount)
    }

    suspend fun validateCurrent(): ValidationStats {
        val poiDao = db.poiDao()
        val all = poiDao.nearbyPrefilter(
            geoCells = allGeoCells(),
            city = null,
            district = null,
            type = null,
            subtype = null,
            limit = 100_000,
        )
        val outside = all.count { !boundary.contains(it.lat, it.lon) }
        return ValidationStats(
            totalPois = all.size,
            outsideBoundary = outside,
            mergedPois = 0,
            cityCounts = poiDao.countsByCity().map { (it.name ?: "Unknown") to it.count },
            districtCounts = poiDao.countsByDistrict().map { (it.name ?: "Unknown") to it.count },
        )
    }

    private suspend fun enrichAndNormalize(items: List<CollectedPoi>): List<CollectedPoi> = coroutineScope {
        items.map { item ->
            async {
                val tags = item.tags.toMutableMap()
                item.tags["wikidata"]?.takeIf { it.startsWith("Q") }?.let { qid ->
                    wikidataClient.enrich(qid).forEach { (k, v) -> if (tags[k].isNullOrBlank()) tags[k] = v }
                }
                val classified = taxonomy.classify(tags)
                item.copy(
                    tags = tags,
                    type = classified?.first ?: item.type,
                    subtype = classified?.second ?: item.subtype,
                    district = aliases.districtFor(item.district).orEmpty().ifBlank { item.district },
                )
            }
        }.awaitAll()
    }

    private suspend fun upsertChunk(items: List<CollectedPoi>) {
        if (items.isEmpty()) return
        val entities = items.map { it.toEntity() }
        val ids = entities.map { it.stableId }
        val fts = items.map { it.toFts() }
        val aliasRows = items.flatMap { item ->
            item.aliases.distinct().map { alias ->
                PoiAliasEntity(poiId = item.stableId, alias = alias, normalizedAlias = KarnatakaText.normalize(alias))
            }
        }
        db.withTransaction {
            db.poiDao().deleteAliasesByPoiIds(ids)
            db.poiDao().deletePoiByIds(ids)
            db.poiDao().insertAll(entities)
            db.poiDao().insertAliases(aliasRows)
            val sqlDb = db.openHelper.writableDatabase
            Fts5Indexer.deleteByPoiIds(sqlDb, ids)
            Fts5Indexer.insertAll(sqlDb, fts)
        }
        db.openHelper.writableDatabase.execSQL("ANALYZE")
    }

    private fun dedupeCollectedPois(items: List<CollectedPoi>): List<CollectedPoi> {
        if (items.size < 2) return items
        val sorted = items.sortedBy { "${it.type}|${it.subtype}|${KarnatakaText.normalize(it.name)}" }
        val out = mutableListOf<CollectedPoi>()
        for (item in sorted) {
            val normalizedName = KarnatakaText.normalize(item.name)
            val existingIndex = out.indexOfFirst { existing ->
                existing.type == item.type &&
                    existing.subtype == item.subtype &&
                    KarnatakaText.normalize(existing.name) == normalizedName &&
                    KarnatakaGeo.haversineKm(existing.lat, existing.lon, item.lat, item.lon) <= 0.15
            }
            if (existingIndex == -1) {
                out += item
            } else {
                val existing = out[existingIndex]
                out[existingIndex] = mergeCollectedPoi(existing, item)
            }
        }
        return out
    }

    private fun mergeCollectedPoi(primary: CollectedPoi, secondary: CollectedPoi): CollectedPoi {
        val mergedTags = (primary.tags + secondary.tags).toMutableMap()
        if (primary.tags.size >= secondary.tags.size) {
            secondary.tags.forEach { (k, v) -> if (mergedTags[k].isNullOrBlank()) mergedTags[k] = v }
        } else {
            primary.tags.forEach { (k, v) -> if (mergedTags[k].isNullOrBlank()) mergedTags[k] = v }
        }
        return primary.copy(
            tags = mergedTags,
            sourceRef = listOf(primary.sourceRef, secondary.sourceRef).distinct().joinToString(","),
        )
    }

    private fun allGeoCells(): List<String> = buildList {
        for (tile in tiles) {
            add(KarnatakaGeo.geoCell(tile.minLat, tile.minLon))
            add(KarnatakaGeo.geoCell(tile.maxLat, tile.maxLon))
        }
    }.distinct()
    companion object {
        private fun loadTiles(context: Context): List<DistrictTile> {
            val text = context.assets.open("karnataka/karnataka_district_tiles.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(text)
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val bbox = obj.getJSONArray("bbox")
                    add(
                        DistrictTile(
                            key = obj.getString("key"),
                            district = obj.getString("district"),
                            minLat = bbox.getDouble(0),
                            minLon = bbox.getDouble(1),
                            maxLat = bbox.getDouble(2),
                            maxLon = bbox.getDouble(3),
                        ),
                    )
                }
            }
        }
    }
}

class KarnatakaPackBuildWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val endpoints = inputData.getString("overpass_endpoints")
            ?.split(',')
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()
            .ifEmpty { listOf("https://overpass-api.de/api/interpreter") }
        val builder = KarnatakaPackBuilder(
            context = applicationContext,
            overpassEndpoints = endpoints,
        )
        return runCatching {
            val sinceEpochMs = if (inputData.getBoolean("force_full", false)) {
                null
            } else {
                val db = KarnatakaPackDatabase.get(applicationContext)
                val latestBuild = db.packBuildStatsDao().latest()?.finishedAt
                val latestInstall = db.packMetadataDao().latest()?.installedAt
                listOfNotNull(latestBuild, latestInstall).maxOrNull()
            }
            val stats = builder.buildOrRefresh(sinceEpochMs = sinceEpochMs)
            Result.success(
                Data.Builder()
                    .putInt("total_pois", stats.totalPois)
                    .putInt("outside_boundary", stats.outsideBoundary)
                    .putInt("merged_pois", stats.mergedPois)
                    .build(),
            )
        }.getOrElse {
            Result.retry()
        }
    }
}

private fun Int.absoluteValue(): Int = if (this < 0) -this else this
