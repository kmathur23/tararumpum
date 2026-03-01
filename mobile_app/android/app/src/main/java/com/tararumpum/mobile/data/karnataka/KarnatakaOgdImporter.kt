package com.tararumpum.mobile.data.karnataka

import android.content.Context
import androidx.room.withTransaction
import com.tararumpum.mobile.BuildConfig
import java.io.ByteArrayInputStream
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

internal data class KarnatakaOgdSource(
    val key: String,
    val title: String,
    val pageUrl: String,
    val directDataUrl: String?,
    val type: String,
    val subtype: String,
    val license: String,
)

data class KarnatakaOgdImportStats(
    val sourcesVisited: Int,
    val rowsParsed: Int,
    val imported: Int,
    val matchedExisting: Int,
    val geocoded: Int,
    val skipped: Int,
)

internal data class KarnatakaOgdRecord(
    val key: String,
    val name: String,
    val district: String?,
    val locality: String?,
    val description: String?,
    val sourcePageUrl: String,
    val type: String,
    val subtype: String,
    val license: String,
)

internal class KarnatakaOgdImporter(
    private val context: Context,
    private val db: KarnatakaPackDatabase,
    private val nominatimUrl: String,
    private val boundary: KarnatakaBoundary = KarnatakaBoundary.fromAsset(context),
    private val aliases: KarnatakaAliasRegistry = KarnatakaAliasRegistry.fromAsset(context),
    private val client: OkHttpClient = OkHttpClient(),
) {
    private val geocodeCache = linkedMapOf<String, Pair<Double, Double>?>()

    suspend fun importConfiguredSources(): KarnatakaOgdImportStats = withContext(Dispatchers.IO) {
        val sources = loadSources()
        val allRows = mutableListOf<KarnatakaOgdRecord>()
        sources.forEach { source ->
            val payload = runCatching { fetchSourcePayload(source) }.getOrNull() ?: return@forEach
            allRows += parseSourcePayload(source, payload)
        }
        if (allRows.isEmpty()) {
            return@withContext KarnatakaOgdImportStats(
                sourcesVisited = sources.size,
                rowsParsed = 0,
                imported = 0,
                matchedExisting = 0,
                geocoded = 0,
                skipped = 0,
            )
        }

        val poiDao = db.poiDao()
        val entities = mutableListOf<PoiEntity>()
        val aliasesOut = mutableListOf<PoiAliasEntity>()
        val ftsRows = mutableListOf<PoiFtsRow>()
        var matchedExisting = 0
        var geocoded = 0
        var skipped = 0

        for (row in allRows) {
            val normalizedName = KarnatakaText.normalize(row.name)
            val district = row.district?.ifBlank { null } ?: aliases.districtFor(row.locality.orEmpty())
            val matched = poiDao.findByNormalizedName(normalizedName, district, limit = 3).firstOrNull()
            val coords = if (matched != null) {
                matchedExisting += 1
                matched.lat to matched.lon
            } else {
                val resolved = geocodeOgdRecord(row)
                if (resolved != null) {
                    geocoded += 1
                }
                resolved
            }
            if (coords == null || !boundary.contains(coords.first, coords.second)) {
                skipped += 1
                continue
            }
            val stableId = "ogd:${row.key}:${normalizedName}:${district ?: "unknown"}"
            val city = row.locality?.takeIf { it.isNotBlank() } ?: district ?: KarnatakaStateName
            val tags = buildMap<String, String> {
                put("official_source", "karnataka_ogd")
                put("source_page", row.sourcePageUrl)
                district?.let { put("district", it) }
                row.locality?.takeIf { it.isNotBlank() }?.let { put("locality", it) }
                if (row.subtype == "museum") put("tourism", "museum")
                if (row.subtype == "monument") put("historic", "monument")
            }
            entities += PoiEntity(
                stableId = stableId,
                name = row.name,
                normalizedName = normalizedName,
                type = row.type,
                subtype = row.subtype,
                lat = coords.first,
                lon = coords.second,
                locality = row.locality ?: district,
                city = city,
                district = district,
                address = row.locality,
                tagsCompact = KarnatakaText.compactTags(tags),
                description = row.description,
                openingHours = null,
                phone = null,
                website = row.sourcePageUrl,
                cuisine = null,
                priceBand = null,
                rating = null,
                source = "KARNATAKA_OGD",
                sourceRef = row.sourcePageUrl,
                license = row.license,
                lastUpdated = System.currentTimeMillis(),
                popularityScore = 0.62,
                geoCell = KarnatakaGeo.geoCell(coords.first, coords.second),
            )
            aliasesOut += listOfNotNull(row.name, row.locality, district)
                .distinct()
                .map {
                    PoiAliasEntity(
                        poiId = stableId,
                        alias = it,
                        normalizedAlias = KarnatakaText.normalize(it),
                    )
                }
            ftsRows += PoiFtsRow(
                poiId = stableId,
                name = row.name,
                subtype = row.subtype,
                city = city,
                district = district,
                tagsKeywords = row.subtype,
                description = row.description,
            )
        }

        db.withTransaction {
            val ids = entities.map { it.stableId }
            if (ids.isNotEmpty()) {
                poiDao.deleteAliasesByPoiIds(ids)
                poiDao.deletePoiByIds(ids)
                poiDao.insertAll(entities)
                poiDao.insertAliases(aliasesOut)
                val sqlDb = db.openHelper.writableDatabase
                Fts5Indexer.deleteByPoiIds(sqlDb, ids)
                Fts5Indexer.insertAll(sqlDb, ftsRows)
            }
        }

        KarnatakaOgdImportStats(
            sourcesVisited = sources.size,
            rowsParsed = allRows.size,
            imported = entities.size,
            matchedExisting = matchedExisting,
            geocoded = geocoded,
            skipped = skipped,
        )
    }

    private fun loadSources(): List<KarnatakaOgdSource> {
        val text = context.assets.open("karnataka/karnataka_ogd_sources.json").bufferedReader().use { it.readText() }
        val arr = JSONArray(text)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                add(
                    KarnatakaOgdSource(
                        key = obj.getString("key"),
                        title = obj.getString("title"),
                        pageUrl = obj.getString("page_url"),
                        directDataUrl = obj.optString("direct_data_url").ifBlank { null },
                        type = obj.getString("type"),
                        subtype = obj.getString("subtype"),
                        license = obj.optString("license", "Government Open Data License - India"),
                    ),
                )
            }
        }
    }

    private fun fetchSourcePayload(source: KarnatakaOgdSource): String {
        val dataUrl = source.directDataUrl ?: discoverDownloadUrl(source.pageUrl) ?: return ""
        val bytes = fetchBytes(dataUrl)
        return when {
            dataUrl.endsWith(".zip", ignoreCase = true) -> unzipFirstText(bytes)
            else -> bytes.toString(Charsets.UTF_8)
        }
    }

    private fun discoverDownloadUrl(pageUrl: String): String? {
        val html = fetchBytes(pageUrl).toString(Charsets.UTF_8)
        val regexes = listOf(
            Regex("""href=["']([^"']+\.zip[^"']*)["']""", RegexOption.IGNORE_CASE),
            Regex("""href=["']([^"']+\.csv[^"']*)["']""", RegexOption.IGNORE_CASE),
            Regex("""href=["']([^"']*download[^"']*)["']""", RegexOption.IGNORE_CASE),
        )
        val match = regexes.asSequence().mapNotNull { it.find(html)?.groupValues?.getOrNull(1) }.firstOrNull() ?: return null
        return when {
            match.startsWith("http://") || match.startsWith("https://") -> match
            match.startsWith("/") -> UriJoin.join(pageUrl, match)
            else -> UriJoin.join(pageUrl, "/$match")
        }
    }

    private fun fetchBytes(url: String): ByteArray {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", BuildConfig.APP_USER_AGENT)
            .build()
        return client.newCall(request).execute().use { response ->
            require(response.isSuccessful) { "HTTP ${response.code} for $url" }
            response.body?.bytes() ?: ByteArray(0)
        }
    }

    private fun unzipFirstText(bytes: ByteArray): String {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && (entry.name.endsWith(".csv", true) || entry.name.endsWith(".txt", true))) {
                    return zip.readBytes().toString(Charsets.UTF_8)
                }
                entry = zip.nextEntry
            }
        }
        return ""
    }

    private fun parseSourcePayload(source: KarnatakaOgdSource, payload: String): List<KarnatakaOgdRecord> {
        if (payload.isBlank()) return emptyList()
        val rows = parseCsv(payload)
        if (rows.isEmpty()) return emptyList()
        val headers = rows.first().map { it.trim() }
        return rows.drop(1).mapNotNull { values ->
            val rowMap = headers.mapIndexedNotNull { index, header ->
                if (header.isBlank()) null else header to values.getOrElse(index) { "" }.trim()
            }.toMap()
            val district = rowMap.findValue("district")
            val name = when (source.subtype) {
                "museum" -> rowMap.findValue("museum", "name")
                else -> rowMap.findValue("monument", "name", "heritage")
            }.ifBlank { return@mapNotNull null }
            val locality = rowMap.findValue("taluk", "village", "place", "locality", "address")
            val description = rowMap.entries.joinToString(" | ") { "${it.key}: ${it.value}" }.take(400)
            KarnatakaOgdRecord(
                key = source.key,
                name = name,
                district = district.ifBlank { null },
                locality = locality.ifBlank { null },
                description = description,
                sourcePageUrl = source.pageUrl,
                type = source.type,
                subtype = source.subtype,
                license = source.license,
            )
        }
    }

    private suspend fun geocodeOgdRecord(record: KarnatakaOgdRecord): Pair<Double, Double>? {
        val query = buildList {
            add(record.name)
            record.locality?.let { add(it) }
            record.district?.let { add(it) }
            add(KarnatakaStateName)
            add("India")
        }.joinToString(", ")
        synchronized(geocodeCache) {
            if (geocodeCache.containsKey(query)) return geocodeCache[query]
        }
        val safeBase = nominatimUrl.trimEnd('/')
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "$safeBase/search?format=jsonv2&limit=1&countrycodes=in&q=$encoded"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", BuildConfig.APP_USER_AGENT)
            .build()
        val coords = runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                val arr = JSONArray(body)
                if (arr.length() == 0) return@use null
                val first = arr.getJSONObject(0)
                first.optDouble("lat", Double.NaN).toString().toDoubleOrNull()?.let { lat ->
                    first.optDouble("lon", Double.NaN).toString().toDoubleOrNull()?.let { lon ->
                        lat to lon
                    }
                }
            }
        }.getOrNull()
        synchronized(geocodeCache) {
            geocodeCache[query] = coords
            while (geocodeCache.size > 256) {
                geocodeCache.remove(geocodeCache.keys.first())
            }
        }
        delay(120L)
        return coords
    }

    private fun Map<String, String>.findValue(vararg keys: String): String {
        val lowered = entries.associate { it.key.lowercase(Locale.US) to it.value }
        return lowered.entries.firstOrNull { (key, _) -> keys.any { key.contains(it) } }?.value.orEmpty()
    }

    private fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var current = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                ch == '"' -> {
                    val next = text.getOrNull(i + 1)
                    if (inQuotes && next == '"') {
                        cell.append('"')
                        i += 1
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    current += cell.toString()
                    cell.clear()
                }
                (ch == '\n' || ch == '\r') && !inQuotes -> {
                    if (ch == '\r' && text.getOrNull(i + 1) == '\n') {
                        i += 1
                    }
                    current += cell.toString()
                    cell.clear()
                    if (current.any { it.isNotBlank() }) {
                        rows += current
                    }
                    current = mutableListOf()
                }
                else -> cell.append(ch)
            }
            i += 1
        }
        current += cell.toString()
        if (current.any { it.isNotBlank() }) {
            rows += current
        }
        return rows
    }
}

private object UriJoin {
    fun join(base: String, child: String): String {
        return URI(base).resolve(child).toString()
    }
}
