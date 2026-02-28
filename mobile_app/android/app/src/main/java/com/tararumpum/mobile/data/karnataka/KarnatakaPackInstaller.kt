package com.tararumpum.mobile.data.karnataka

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.GZIPInputStream
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val PackTag = "KarnatakaPackInstaller"

data class PackInstallResult(
    val version: String,
    val poiCount: Int,
    val format: String,
    val sourceUrl: String?,
)

class KarnatakaPackInstaller(
    private val context: Context,
    private val client: OkHttpClient = OkHttpClient(),
) {
    private val boundary by lazy { KarnatakaBoundary.fromAsset(context) }
    private val aliases by lazy { KarnatakaAliasRegistry.fromAsset(context) }

    suspend fun installBundledBaseline(): PackInstallResult = withContext(Dispatchers.IO) {
        val assets = context.assets
        val indexText = assets.open("locality_packs/index.json").bufferedReader().use { it.readText() }
        val index = JSONObject(indexText)
        val packs = index.getJSONArray("packs")
        val rows = mutableListOf<PoiEntity>()
        val fts = mutableListOf<PoiFtsRow>()
        val aliasRows = mutableListOf<PoiAliasEntity>()
        for (i in 0 until packs.length()) {
            val pack = packs.getJSONObject(i)
            val states = pack.optJSONArray("states") ?: JSONArray()
            val isKarnataka = (0 until states.length()).any { states.optString(it) == KarnatakaStateName }
            if (!isKarnataka) continue
            val assetName = pack.getString("asset")
            val payload = assets.open(assetName).bufferedReader().use { it.readText() }
            val materialized = parsePackRows(payload)
            rows += materialized.first
            fts += materialized.second
            aliasRows += materialized.third
        }
        installIntoRoom(
            rows = rows,
            ftsRows = fts,
            aliasRows = aliasRows,
            version = "bundled-karnataka-v1",
            sourceUrl = "asset://locality_packs",
            checksumSha256 = KarnatakaText.sha256(indexText.toByteArray()),
            format = "asset-json",
            manifestJson = indexText,
        )
    }

    suspend fun installFromManifest(manifestUrl: String): PackInstallResult = withContext(Dispatchers.IO) {
        val manifestText = fetchText(manifestUrl)
        val manifest = KarnatakaPackManifest.fromJson(manifestText)
        val target = File.createTempFile("karnataka_pack", if (manifest.format == "sqlite-gzip") ".db.gz" else ".db", context.cacheDir)
        fetchToFile(manifest.dataUrl, target)
        verifyChecksum(target, manifest.checksumSha256, manifest.format)
        when (manifest.format) {
            "sqlite", "sqlite-gzip" -> installSQLitePack(target, manifest, manifestText)
            "jsonl-gzip", "jsonl" -> installJsonPack(target, manifest, manifestText)
            else -> error("Unsupported Karnataka pack format: ${manifest.format}")
        }
    }

    suspend fun installFromBundleDirectory(bundleDir: File): PackInstallResult = withContext(Dispatchers.IO) {
        val manifestFile = File(bundleDir, "index.json")
        require(manifestFile.exists()) { "Bundle manifest missing: ${manifestFile.absolutePath}" }
        val manifestText = manifestFile.readText()
        val rows = mutableListOf<PoiEntity>()
        val fts = mutableListOf<PoiFtsRow>()
        val aliasRows = mutableListOf<PoiAliasEntity>()
        val packs = JSONObject(manifestText).optJSONArray("packs") ?: JSONArray()
        for (i in 0 until packs.length()) {
            val pack = packs.getJSONObject(i)
            val file = File(bundleDir, File(pack.getString("asset")).name)
            if (!file.exists()) continue
            val materialized = parsePackRows(file.readText())
            rows += materialized.first
            fts += materialized.second
            aliasRows += materialized.third
        }
        installIntoRoom(
            rows = rows,
            ftsRows = fts,
            aliasRows = aliasRows,
            version = "bundle-${bundleDir.name}",
            sourceUrl = bundleDir.absolutePath,
            checksumSha256 = KarnatakaText.sha256(manifestText.toByteArray()),
            format = "bundle-json",
            manifestJson = manifestText,
        )
    }

    private suspend fun installSQLitePack(tempFile: File, manifest: KarnatakaPackManifest, manifestJson: String): PackInstallResult {
        val dbPath = context.getDatabasePath(KarnatakaPackDatabase.DB_NAME)
        dbPath.parentFile?.mkdirs()
        val unpacked = if (manifest.format == "sqlite-gzip") gunzipToTemp(tempFile) else tempFile
        KarnatakaPackDatabase.closeInstance()
        val staging = File(dbPath.parentFile, "${dbPath.name}.stage")
        unpacked.copyTo(staging, overwrite = true)
        if (dbPath.exists()) {
            val backup = File(dbPath.parentFile, "${dbPath.name}.bak")
            dbPath.copyTo(backup, overwrite = true)
            dbPath.delete()
        }
        staging.renameTo(dbPath)
        val db = KarnatakaPackDatabase.get(context)
        db.packMetadataDao().upsert(
            PackMetadataEntity(
                packVersion = manifest.version,
                installedAt = System.currentTimeMillis(),
                sourceUrl = manifest.dataUrl,
                checksumSha256 = manifest.checksumSha256,
                licenseSummary = manifest.licenseSummary,
                poiCount = db.poiDao().count(),
                format = manifest.format,
                manifestJson = manifestJson,
            ),
        )
        return PackInstallResult(manifest.version, db.poiDao().count(), manifest.format, manifest.dataUrl)
    }

    private suspend fun installJsonPack(tempFile: File, manifest: KarnatakaPackManifest, manifestJson: String): PackInstallResult {
        val text = if (manifest.format == "jsonl-gzip") gunzipToText(tempFile) else tempFile.readText()
        val rows = mutableListOf<PoiEntity>()
        val ftsRows = mutableListOf<PoiFtsRow>()
        val aliasRows = mutableListOf<PoiAliasEntity>()
        text.lineSequence().filter { it.isNotBlank() }.forEachIndexed { index, line ->
            val obj = JSONObject(line)
            val parsed = parseRawPoi(obj)
            if (parsed != null) {
                val entity = parsed.toEntity(index)
                rows += entity
                ftsRows += parsed.toFts(entity.stableId)
                aliasRows += parsed.aliases.map { alias ->
                    PoiAliasEntity(
                        poiId = entity.stableId,
                        alias = alias,
                        normalizedAlias = KarnatakaText.normalize(alias),
                    )
                }
            }
        }
        return installIntoRoom(rows, ftsRows, aliasRows, manifest.version, manifest.dataUrl, manifest.checksumSha256, manifest.format, manifestJson)
    }

    private suspend fun installIntoRoom(
        rows: List<PoiEntity>,
        ftsRows: List<PoiFtsRow>,
        aliasRows: List<PoiAliasEntity>,
        version: String,
        sourceUrl: String?,
        checksumSha256: String,
        format: String,
        manifestJson: String,
    ): PackInstallResult {
        val db = KarnatakaPackDatabase.get(context)
        db.withTransaction {
            db.poiDao().clearAliases()
            db.poiDao().clearPoi()
            db.poiDao().insertAll(rows)
            db.poiDao().insertAliases(aliasRows)
            val sqlDb = db.openHelper.writableDatabase
            Fts5Indexer.clear(sqlDb)
            Fts5Indexer.insertAll(sqlDb, ftsRows)
            db.packMetadataDao().clear()
            db.packMetadataDao().upsert(
                PackMetadataEntity(
                    packVersion = version,
                    installedAt = System.currentTimeMillis(),
                    sourceUrl = sourceUrl,
                    checksumSha256 = checksumSha256,
                    licenseSummary = KarnatakaLicenseSummary,
                    poiCount = rows.size,
                    format = format,
                    manifestJson = manifestJson,
                ),
            )
        }
        db.openHelper.writableDatabase.execSQL("ANALYZE")
        return PackInstallResult(version = version, poiCount = rows.size, format = format, sourceUrl = sourceUrl)
    }

    private fun parsePackRows(payload: String): Triple<List<PoiEntity>, List<PoiFtsRow>, List<PoiAliasEntity>> {
        val arr = JSONArray(payload)
        val raw = mutableListOf<RawPoi>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            parseRawPoi(obj)?.let { raw += it }
        }
        val deduped = dedupe(raw)
        val entities = mutableListOf<PoiEntity>()
        val fts = mutableListOf<PoiFtsRow>()
        val aliasesOut = mutableListOf<PoiAliasEntity>()
        deduped.forEachIndexed { index, item ->
            val entity = item.toEntity(index)
            entities += entity
            fts += item.toFts(entity.stableId)
            aliasesOut += item.aliases.map { alias ->
                PoiAliasEntity(
                    poiId = entity.stableId,
                    alias = alias,
                    normalizedAlias = KarnatakaText.normalize(alias),
                )
            }
        }
        return Triple(entities, fts, aliasesOut)
    }

    private fun parseRawPoi(obj: JSONObject): RawPoi? {
        val lat = obj.optDouble("lat", Double.NaN)
        val lon = obj.optDouble("lon", Double.NaN)
        if (lat.isNaN() || lon.isNaN() || !boundary.contains(lat, lon)) return null
        val name = obj.optString("name").trim().ifBlank { return null }
        val tagsJson = obj.optJSONObject("tags")
        val tags = buildMap<String, String> {
            if (tagsJson != null) {
                tagsJson.keys().forEach { key -> put(key, tagsJson.optString(key)) }
            }
        }.toMutableMap()
        val city = obj.optString("city").ifBlank { tags["city"].orEmpty() }.ifBlank { obj.optString("area") }
        val district = tags["district"].orEmpty().ifBlank { aliases.districtFor(city).orEmpty() }.ifBlank { city }
        val category = obj.optString("category").ifBlank { "amenity" }
        val subtype = tags["type"].orEmpty().ifBlank { tags["subtype"].orEmpty() }.ifBlank {
            when (category.lowercase()) {
                "restaurant" -> tags["cuisine"].orEmpty().ifBlank { "restaurant" }
                "hotel" -> "hotel"
                "hospital" -> "hospital"
                "fuel" -> "fuel_station"
                "repair" -> "repair_shop"
                else -> category.lowercase()
            }
        }
        val type = when (category.lowercase()) {
            "restaurant" -> "RESTAURANT"
            "hotel" -> "HOTEL"
            "hospital", "fuel", "repair" -> "AMENITY"
            else -> "ATTRACTION"
        }
        val explicitAliases = buildList {
            val arr = obj.optJSONArray("aliases") ?: JSONArray()
            for (i in 0 until arr.length()) add(arr.optString(i))
            addAll(aliases.aliasesFor(city))
        }.filter { it.isNotBlank() }.distinct()
        val sourceRef = obj.optString("id").ifBlank { "asset:${KarnatakaText.normalize(name)}:${lat}:${lon}" }
        return RawPoi(
            stableId = sourceRef,
            name = name,
            type = type,
            subtype = subtype,
            lat = lat,
            lon = lon,
            locality = obj.optString("locality").ifBlank { obj.optString("area") },
            city = city.ifBlank { district },
            district = district.ifBlank { city },
            address = obj.optString("address").ifBlank { null },
            tags = tags,
            description = obj.optString("description").ifBlank { null },
            openingHours = obj.optString("opening_hours").ifBlank { tags["opening_hours"] },
            phone = obj.optString("phone").ifBlank { tags["phone"] ?: tags["contact:phone"] },
            website = obj.optString("website").ifBlank { tags["website"] ?: tags["contact:website"] },
            cuisine = obj.optString("cuisine").ifBlank { tags["cuisine"] },
            priceBand = obj.optString("price_band").ifBlank { tags["price_band"] ?: tags["nightly_fare_inr"] },
            rating = obj.optDouble("rating", Double.NaN).takeUnless { it.isNaN() },
            source = obj.optString("source").ifBlank { "OTHER" },
            sourceRef = sourceRef,
            license = obj.optString("license").ifBlank { KarnatakaLicenseSummary },
            lastUpdated = obj.optLong("last_updated", System.currentTimeMillis()),
            popularityScore = popularityScore(type, subtype, tags),
            aliases = explicitAliases,
        )
    }

    private fun dedupe(raw: List<RawPoi>): List<RawPoi> {
        val groups = linkedMapOf<String, MutableList<RawPoi>>()
        raw.forEach { poi ->
            val key = "${poi.type}|${poi.subtype}|${KarnatakaText.normalize(poi.name)}"
            groups.getOrPut(key) { mutableListOf() }.add(poi)
        }
        val out = mutableListOf<RawPoi>()
        groups.values.forEach { sameKey ->
            val merged = mutableListOf<RawPoi>()
            sameKey.forEach { candidate ->
                val existing = merged.indexOfFirst { current ->
                    KarnatakaGeo.haversineKm(current.lat, current.lon, candidate.lat, candidate.lon) <= 0.15
                }
                if (existing >= 0) {
                    merged[existing] = mergeRaw(merged[existing], candidate)
                } else {
                    merged += candidate
                }
            }
            out += merged
        }
        return out
    }

    private fun mergeRaw(a: RawPoi, b: RawPoi): RawPoi {
        val richer = if (richness(a) >= richness(b)) a else b
        val other = if (richer === a) b else a
        val mergedTags = richer.tags.toMutableMap().apply { putAll(other.tags) }
        return richer.copy(
            tags = mergedTags,
            aliases = (richer.aliases + other.aliases).distinct(),
            sourceRef = listOf(richer.sourceRef, other.sourceRef).distinct().joinToString(","),
            popularityScore = max(richer.popularityScore, other.popularityScore),
        )
    }

    private fun richness(item: RawPoi): Int = listOf(item.phone, item.website, item.openingHours, item.description, item.cuisine, item.priceBand)
        .count { !it.isNullOrBlank() } + item.tags.size

    private fun popularityScore(type: String, subtype: String, tags: Map<String, String>): Double {
        var score = when (type) {
            "ATTRACTION" -> 0.76
            "HOTEL" -> 0.72
            "RESTAURANT" -> 0.74
            else -> 0.58
        }
        if (subtype.contains("museum", true) || subtype.contains("palace", true) || subtype.contains("fort", true)) score += 0.08
        if (!tags["opening_hours"].isNullOrBlank()) score += 0.04
        if (!tags["website"].isNullOrBlank()) score += 0.03
        if (!tags["phone"].isNullOrBlank()) score += 0.03
        return score.coerceAtMost(1.0)
    }

    private fun verifyChecksum(file: File, expectedSha256: String, format: String) {
        val bytes = if (format == "sqlite-gzip" || format == "jsonl-gzip") gunzipBytes(file) else file.readBytes()
        val actual = KarnatakaText.sha256(bytes)
        require(actual.equals(expectedSha256, ignoreCase = true)) { "Checksum mismatch for Karnataka pack" }
    }

    private fun gunzipBytes(file: File): ByteArray = GZIPInputStream(FileInputStream(file)).use { it.readBytes() }
    private fun gunzipToText(file: File): String = gunzipBytes(file).decodeToString()
    private fun gunzipToTemp(file: File): File {
        val out = File.createTempFile("karnataka_pack_unpack", ".db", context.cacheDir)
        GZIPInputStream(FileInputStream(file)).use { input -> FileOutputStream(out).use { output -> input.copyTo(output) } }
        return out
    }

    private fun fetchText(url: String): String = client.newCall(Request.Builder().url(url).build()).execute().use { response ->
        require(response.isSuccessful) { "Failed to fetch $url (${response.code})" }
        response.body?.string().orEmpty()
    }

    private fun fetchToFile(url: String, target: File) {
        client.newCall(Request.Builder().url(url).build()).execute().use { response ->
            require(response.isSuccessful) { "Failed to download $url (${response.code})" }
            target.outputStream().use { output -> response.body?.byteStream()?.copyTo(output) }
        }
    }

    private data class RawPoi(
        val stableId: String,
        val name: String,
        val type: String,
        val subtype: String,
        val lat: Double,
        val lon: Double,
        val locality: String?,
        val city: String,
        val district: String,
        val address: String?,
        val tags: Map<String, String>,
        val description: String?,
        val openingHours: String?,
        val phone: String?,
        val website: String?,
        val cuisine: String?,
        val priceBand: String?,
        val rating: Double?,
        val source: String,
        val sourceRef: String,
        val license: String,
        val lastUpdated: Long,
        val popularityScore: Double,
        val aliases: List<String>,
    ) {
        fun toEntity(index: Int): PoiEntity = PoiEntity(
            stableId = stableId.ifBlank { "poi:${KarnatakaText.normalize(name)}:${index}" },
            name = name,
            normalizedName = KarnatakaText.normalize(name),
            type = type,
            subtype = subtype,
            lat = lat,
            lon = lon,
            locality = locality,
            city = city,
            district = district,
            address = address,
            tagsCompact = KarnatakaText.compactTags(tags),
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
            geoCell = KarnatakaGeo.geoCell(lat, lon),
        )

        fun toFts(poiId: String): PoiFtsRow = PoiFtsRow(
            poiId = poiId,
            name = name,
            subtype = subtype,
            city = city,
            district = district,
            tagsKeywords = listOfNotNull(cuisine, tags["type"], tags["recommended_dishes"], tags["menu_highlights"]).joinToString(" "),
            description = description,
        )
    }
}
