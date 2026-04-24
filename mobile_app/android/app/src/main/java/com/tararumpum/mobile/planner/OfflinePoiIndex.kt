package com.tararumpum.mobile.planner

import android.content.Context
import com.tararumpum.mobile.model.PoiPoint
import java.io.File
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONObject

/**
 * Offline POI index for India datasets.
 * Uses a grid-cell spatial index in memory (no vector DB) and can hot-load
 * nearby locality packs from assets on demand.
 */
class OfflinePoiIndex private constructor(
    initialPoints: List<PoiRecord>,
    private val cellDeg: Double,
    private var localityPackSources: List<LocalityPackSource> = emptyList(),
) {
    private val packLoadLock = Any()
    private val loadedPackKeys = linkedSetOf<String>()

    @Volatile
    private var points: List<PoiRecord> = dedupePoints(initialPoints)

    @Volatile
    private var cellIndex: Map<Long, IntArray> = buildCellIndex(points, cellDeg)

    fun queryNear(
        lat: Double,
        lon: Double,
        categories: Set<String>,
        radiusM: Int,
        limit: Int,
    ): List<PoiPoint> {
        if (limit <= 0) {
            return emptyList()
        }
        val radiusKm = radiusM.coerceAtLeast(250) / 1000.0
        ensureNearbyPacksForLocations(
            samples = listOf(lat to lon),
            radiusKm = radiusKm,
        )
        val snapshotPoints = points
        val snapshotIndex = cellIndex
        if (snapshotPoints.isEmpty()) {
            return emptyList()
        }
        val normalizedCats = normalizeCategories(categories)
        val candidateIds = collectCandidates(
            index = snapshotIndex,
            centerLat = lat,
            centerLon = lon,
            radiusKm = radiusKm,
        )
        val out = mutableListOf<ScoredPoi>()
        for (idx in candidateIds) {
            val row = snapshotPoints.getOrNull(idx) ?: continue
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
                        "distance_from_route_km" to String.format(Locale.US, "%.2f", scored.distanceKm),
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
        if (limit <= 0 || polyline.isEmpty()) {
            return emptyList()
        }
        val routeSamples = samplePolyline(polyline, samples.coerceIn(2, 18))
        val radiusKm = radiusM.coerceAtLeast(250) / 1000.0
        ensureNearbyPacksForLocations(
            samples = routeSamples,
            radiusKm = radiusKm,
        )
        val snapshotPoints = points
        val snapshotIndex = cellIndex
        if (snapshotPoints.isEmpty()) {
            return emptyList()
        }
        val normalizedCats = normalizeCategories(categories)

        val candidateIds = linkedSetOf<Int>()
        routeSamples.forEach { sample ->
            val candidates = collectCandidates(
                index = snapshotIndex,
                centerLat = sample.first,
                centerLon = sample.second,
                radiusKm = radiusKm,
            )
            candidates.forEach { idx -> candidateIds += idx }
        }

        val out = mutableListOf<ScoredPoi>()
        for (idx in candidateIds) {
            val row = snapshotPoints.getOrNull(idx) ?: continue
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
                        "distance_from_route_km" to String.format(Locale.US, "%.2f", scored.distanceKm),
                        "offline_source" to "true",
                    ),
                )
            }
    }

    fun preloadFor(
        lat: Double,
        lon: Double,
        radiusM: Int = 12_000,
    ): Int = ensureNearbyPacksForLocations(listOf(lat to lon), radiusM.coerceAtLeast(250) / 1000.0)

    fun preloadForHints(
        cityHints: List<String>,
        stateHints: List<String> = emptyList(),
        tagHints: List<String> = emptyList(),
        maxPacks: Int = 12,
    ): Int {
        if (localityPackSources.isEmpty()) return 0
        val cityKeys = cityHints.map { normalizeHint(it) }.filter { it.isNotBlank() }.toSet()
        val stateKeys = stateHints.map { normalizeHint(it) }.filter { it.isNotBlank() }.toSet()
        val tagKeys = tagHints.map { normalizeHint(it) }.filter { it.isNotBlank() }.toSet()
        if (cityKeys.isEmpty() && stateKeys.isEmpty() && tagKeys.isEmpty()) return 0

        val desired = localityPackSources
            .flatMap { source ->
                source.registry.selectByHints(cityKeys, stateKeys, tagKeys).map { source to it }
            }
            .sortedWith(compareByDescending<Pair<LocalityPackSource, LocalityPackDescriptor>> { it.second.priority })
            .take(maxPacks.coerceAtLeast(1))

        if (desired.isEmpty()) return 0
        synchronized(packLoadLock) {
            val pending = desired.filterNot { (_, descriptor) -> loadedPackKeys.contains(descriptor.loadKey) }
            return loadDescriptorsLocked(pending)
        }
    }

    fun stats(): Stats =
        Stats(
            points = points.size,
            indexedCells = cellIndex.size,
            loadedPacks = synchronized(packLoadLock) { loadedPackKeys.size },
            availablePacks = localityPackSources.sumOf { it.registry.descriptors.size },
        )

    fun refreshDownloadedBundles(context: Context): Int {
        val newSources = downloadedPackSources(context)
        if (newSources.isEmpty()) return 0
        synchronized(packLoadLock) {
            val existingIds = localityPackSources.mapTo(linkedSetOf()) { it.id }
            val delta = newSources.filterNot { existingIds.contains(it.id) }
            if (delta.isEmpty()) return 0
            localityPackSources = localityPackSources + delta
            return delta.size
        }
    }

    data class Stats(
        val points: Int,
        val indexedCells: Int,
        val loadedPacks: Int = 0,
        val availablePacks: Int = 0,
    )

    companion object {
        private const val DefaultLocalityPackManifest = "locality_packs/index.json"
        private const val DownloadedBundleDirName = "offline_packs"

        fun fromSeededAsset(
            context: Context,
            assetName: String = "india_offline_poi.json",
            cellDeg: Double = 0.12,
        ): OfflinePoiIndex {
            val normalizedCellDeg = cellDeg.coerceIn(0.04, 0.25)
            val assetLoader: (String) -> String? = { name ->
                runCatching {
                    context.assets.open(name).bufferedReader().use { it.readText() }
                }.getOrNull()
            }
            val text = assetLoader(assetName).orEmpty().ifBlank { "[]" }
            val docs = parse(text)
            val packSources = mutableListOf<LocalityPackSource>()
            parseLocalityPackRegistry(
                manifestText = assetLoader(DefaultLocalityPackManifest),
                sourceId = "assets",
            )?.let { registry ->
                packSources += LocalityPackSource(
                    id = "assets",
                    registry = registry,
                    textLoader = assetLoader,
                )
            }
            packSources += downloadedPackSources(context)
            return OfflinePoiIndex(
                initialPoints = docs,
                cellDeg = normalizedCellDeg,
                localityPackSources = packSources,
            )
        }

        fun fromJson(jsonText: String, cellDeg: Double = 0.12): OfflinePoiIndex {
            val normalizedCellDeg = cellDeg.coerceIn(0.04, 0.25)
            return OfflinePoiIndex(
                initialPoints = parse(jsonText),
                cellDeg = normalizedCellDeg,
            )
        }

        internal fun fromJsonWithLocalityPacks(
            baseJsonText: String,
            localityManifestText: String,
            packAssetTexts: Map<String, String>,
            cellDeg: Double = 0.12,
        ): OfflinePoiIndex {
            val normalizedCellDeg = cellDeg.coerceIn(0.04, 0.25)
            return OfflinePoiIndex(
                initialPoints = parse(baseJsonText),
                cellDeg = normalizedCellDeg,
                localityPackSources = listOfNotNull(
                    parseLocalityPackRegistry(
                        manifestText = localityManifestText,
                        sourceId = "test",
                    )?.let { registry ->
                        LocalityPackSource(
                            id = "test",
                            registry = registry,
                            textLoader = { name -> packAssetTexts[name] },
                        )
                    },
                ),
            )
        }

        internal fun downloadableBundleDirectory(context: Context): File =
            File(context.filesDir, DownloadedBundleDirName)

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

        private fun downloadedPackSources(context: Context): List<LocalityPackSource> {
            val roots = buildList {
                add(downloadableBundleDirectory(context))
                context.getExternalFilesDir(null)?.let { add(File(it, DownloadedBundleDirName)) }
            }.distinctBy { it.absolutePath }

            val sources = mutableListOf<LocalityPackSource>()
            for (root in roots) {
                if (!root.exists()) continue
                val candidateDirs = buildList {
                    add(root)
                    root.listFiles()
                        ?.filter { it.isDirectory }
                        ?.sortedBy { it.name }
                        ?.forEach(::add)
                }
                for (dir in candidateDirs) {
                    val manifestFile = File(dir, "index.json")
                    if (!manifestFile.exists()) continue
                    val manifestText = runCatching { manifestFile.readText() }.getOrNull()
                    val sourceId = "downloaded:${dir.absolutePath}"
                    val registry = parseLocalityPackRegistry(
                        manifestText = manifestText,
                        sourceId = sourceId,
                    ) ?: continue
                    sources += LocalityPackSource(
                        id = sourceId,
                        registry = registry,
                        textLoader = { name -> resolveBundlePackText(dir, name) },
                    )
                }
            }
            return sources
        }

        private fun resolveBundlePackText(root: File, requestedName: String): String? {
            val candidateNames = linkedSetOf<String>().apply {
                add(requestedName)
                add(File(requestedName).name)
                add("locality_packs/${File(requestedName).name}")
            }
            for (name in candidateNames) {
                val file = File(root, name)
                if (file.exists() && file.isFile) {
                    return runCatching { file.readText() }.getOrNull()
                }
            }
            return null
        }

        private fun parseLocalityPackRegistry(
            manifestText: String?,
            sourceId: String,
        ): LocalityPackRegistry? {
            val raw = manifestText?.trim().orEmpty()
            if (raw.isBlank()) return null
            return runCatching {
                val packsArray = if (raw.startsWith("[")) {
                    JSONArray(raw)
                } else {
                    JSONObject(raw).optJSONArray("packs") ?: JSONArray()
                }
                val descriptors = buildList {
                    for (i in 0 until packsArray.length()) {
                        val row = packsArray.optJSONObject(i) ?: continue
                        val key = row.optString("key").trim()
                        if (key.isBlank()) continue
                        val assetName = row.optString("asset").trim()
                        if (assetName.isBlank()) continue
                        val centerLat = row.optDouble("center_lat", Double.NaN)
                        val centerLon = row.optDouble("center_lon", Double.NaN)
                        val radiusKm = row.optDouble("radius_km", Double.NaN)
                        if (!centerLat.isFinite() || !centerLon.isFinite() || !radiusKm.isFinite()) continue
                        val cityHints = row.optJSONArray("cities")?.toStringList().orEmpty()
                        val stateHints = row.optJSONArray("states")?.toStringList().orEmpty()
                        val tags = row.optJSONArray("tags")?.toStringList().orEmpty()
                        val priority = row.optInt("priority", 0)
                        add(
                            LocalityPackDescriptor(
                                sourceId = sourceId,
                                key = key,
                                assetName = assetName,
                                centerLat = centerLat,
                                centerLon = centerLon,
                                radiusKm = radiusKm.coerceIn(5.0, 120.0),
                                cityHints = cityHints,
                                stateHints = stateHints,
                                tags = tags,
                                priority = priority,
                            ),
                        )
                    }
                }
                LocalityPackRegistry(descriptors.sortedByDescending { it.priority })
            }.getOrNull()
        }

        private fun JSONArray.toStringList(): List<String> =
            buildList {
                for (i in 0 until length()) {
                    optString(i).trim().takeIf { it.isNotBlank() }?.let(::add)
                }
            }

        private fun dedupePoints(points: List<PoiRecord>): List<PoiRecord> {
            if (points.isEmpty()) return emptyList()
            val seen = linkedSetOf<String>()
            val out = mutableListOf<PoiRecord>()
            for (row in points) {
                val key = stableKey(row)
                if (seen.add(key)) {
                    out += row
                }
            }
            return out
        }

        private fun stableKey(row: PoiRecord): String =
            listOf(
                row.name.trim().lowercase(),
                row.area.trim().lowercase(),
                row.category.trim().lowercase(),
                String.format(Locale.US, "%.3f", row.lat),
                String.format(Locale.US, "%.3f", row.lon),
            ).joinToString("|")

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

        private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6371.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
            return 2 * r * atan2(sqrt(a), sqrt(1 - a))
        }
    }

    private fun ensureNearbyPacksForLocations(
        samples: List<Pair<Double, Double>>,
        radiusKm: Double,
    ): Int {
        if (localityPackSources.isEmpty()) return 0
        val candidateDescriptors = localityPackSources.flatMap { source ->
            source.registry.selectForLocations(
                samples = samples,
                radiusKm = radiusKm,
            ).map { source to it }
        }
        if (candidateDescriptors.isEmpty()) return 0

        synchronized(packLoadLock) {
            val pending = candidateDescriptors.filterNot { (_, descriptor) ->
                loadedPackKeys.contains(descriptor.loadKey)
            }
            return loadDescriptorsLocked(pending)
        }
    }

    private fun loadDescriptorsLocked(
        descriptors: List<Pair<LocalityPackSource, LocalityPackDescriptor>>,
    ): Int {
        if (descriptors.isEmpty()) return 0
        val existing = points.toMutableList()
        val seenKeys = existing.mapTo(linkedSetOf()) { stableKey(it) }
        var loadedCount = 0
        descriptors.forEach { (source, descriptor) ->
            val packText = source.textLoader(descriptor.assetName).orEmpty()
            if (packText.isBlank()) return@forEach
            val packPoints = parse(packText)
            if (packPoints.isEmpty()) return@forEach
            packPoints.forEach { row ->
                val stableKey = stableKey(row)
                if (seenKeys.add(stableKey)) {
                    existing += row
                }
            }
            loadedPackKeys += descriptor.loadKey
            loadedCount += 1
        }
        if (loadedCount > 0) {
            points = existing
            cellIndex = buildCellIndex(existing, cellDeg)
        }
        return loadedCount
    }

    private fun collectCandidates(
        index: Map<Long, IntArray>,
        centerLat: Double,
        centerLon: Double,
        radiusKm: Double,
    ): IntArray {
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
                index[key]?.forEach { idx -> out += idx }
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

    private data class LocalityPackDescriptor(
        val sourceId: String,
        val key: String,
        val assetName: String,
        val centerLat: Double,
        val centerLon: Double,
        val radiusKm: Double,
        val cityHints: List<String>,
        val stateHints: List<String>,
        val tags: List<String>,
        val priority: Int,
    ) {
        val loadKey: String
            get() = "$sourceId:$key"
    }

    private data class LocalityPackSource(
        val id: String,
        val registry: LocalityPackRegistry,
        val textLoader: (String) -> String?,
    )

    private data class LocalityPackRegistry(
        val descriptors: List<LocalityPackDescriptor>,
    ) {
        fun selectForLocations(
            samples: List<Pair<Double, Double>>,
            radiusKm: Double,
        ): List<LocalityPackDescriptor> {
            if (samples.isEmpty() || descriptors.isEmpty()) return emptyList()
            return descriptors.mapNotNull { descriptor ->
                val bestDistance = samples.minOfOrNull { sample ->
                    haversineKm(
                        lat1 = sample.first,
                        lon1 = sample.second,
                        lat2 = descriptor.centerLat,
                        lon2 = descriptor.centerLon,
                    )
                } ?: return@mapNotNull null
                val loadRadius = descriptor.radiusKm + radiusKm + 10.0
                if (bestDistance <= loadRadius) {
                    descriptor to bestDistance
                } else {
                    null
                }
            }.sortedWith(
                compareBy<Pair<LocalityPackDescriptor, Double>> { it.second }
                    .thenByDescending { it.first.priority },
            ).map { it.first }
        }

        fun selectByHints(
            cityKeys: Set<String>,
            stateKeys: Set<String>,
            tagKeys: Set<String>,
        ): List<LocalityPackDescriptor> {
            if (descriptors.isEmpty()) return emptyList()
            val normalizeHintKey: (String) -> String = { value ->
                value.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")
            }
            return descriptors.filter { descriptor ->
                val descriptorCityKeys = descriptor.cityHints.map(normalizeHintKey)
                val descriptorStateKeys = descriptor.stateHints.map(normalizeHintKey)
                val descriptorTagKeys = descriptor.tags.map(normalizeHintKey)
                val cityMatch = cityKeys.isNotEmpty() && descriptorCityKeys.any { hint ->
                    cityKeys.any { key -> hint == key || hint.contains(key) || key.contains(hint) }
                }
                val stateMatch = stateKeys.isNotEmpty() && descriptorStateKeys.any { stateKeys.contains(it) }
                val tagMatch = tagKeys.isNotEmpty() && descriptorTagKeys.any { tag ->
                    tagKeys.any { key -> tag == key || tag.contains(key) || key.contains(tag) }
                }
                cityMatch || stateMatch || tagMatch
            }
        }
    }

    private fun normalizeHint(value: String): String =
        value.trim().lowercase(Locale.US).replace(Regex("\\s+"), " ")
}
