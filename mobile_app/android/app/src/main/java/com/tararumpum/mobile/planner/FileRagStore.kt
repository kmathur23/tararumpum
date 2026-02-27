package com.tararumpum.mobile.planner

import android.content.Context
import com.tararumpum.mobile.model.RagInsight
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.LinkedHashMap
import java.util.Locale
import org.json.JSONArray

/**
 * File-backed (JSON) RAG store with in-memory token index + query cache.
 * No vector database is used.
 */
class FileRagStore private constructor(
    private val docs: List<RagDoc>,
    maxQueryCache: Int,
) {
    private val tokenIndex: Map<String, IntArray> = buildTokenIndex(docs)
    private val lock = Any()
    private val queryCache = linkedMapLru<List<RagInsight>>(maxQueryCache.coerceIn(1, 2048))
    private val groundingCache = linkedMapLru<GroundingBundle>((maxQueryCache / 2).coerceIn(1, 1024))

    fun retrieve(
        source: String,
        destination: String,
        viaCities: List<String>,
        interests: List<String>,
        startDate: LocalDate,
        topK: Int,
    ): List<RagInsight> {
        if (docs.isEmpty() || topK <= 0) {
            return emptyList()
        }
        val month = startDate.format(DateTimeFormatter.ofPattern("MM"))
        val routeCities = listOf(source, destination) + viaCities
        val routeCitySet = routeCitySet(routeCities)
        val routeTokenSet = tokenize(routeCities.joinToString(" "))
        val interestSet = interests.map { it.trim().lowercase(Locale.US) }.filter { it.isNotBlank() }.toSet()
        val queryTokens = tokenize(
            listOf(
                source,
                destination,
                viaCities.joinToString(" "),
                interests.joinToString(" "),
                "roadtrip safety india",
            ).joinToString(" "),
        )
        if (queryTokens.isEmpty()) {
            return emptyList()
        }
        val cacheKey = buildString {
            append("route|")
            append(month)
            append("|")
            append(topK)
            append("|")
            append(routeCitySet.sorted().joinToString(","))
            append("|")
            append(interestSet.sorted().joinToString(","))
            append("|")
            append(queryTokens.sorted().joinToString(","))
        }
        synchronized(lock) {
            queryCache[cacheKey]?.let { cached ->
                return cached.take(topK)
            }
        }

        val scored = scoreDocs(
            queryTokens = queryTokens,
            month = month,
            routeCitySet = routeCitySet,
            routeTokenSet = routeTokenSet,
            interestSet = interestSet,
            cityHintTokens = emptySet(),
            limit = topK.coerceAtLeast(1),
        )
        val output = scored.mapIndexed { idx, item ->
            item.toInsight(
                factId = "R${(idx + 1).toString().padStart(2, '0')}",
            )
        }
        synchronized(lock) {
            queryCache[cacheKey] = output
        }
        return output
    }

    fun retrieveGrounded(
        source: String,
        destination: String,
        viaCities: List<String>,
        interests: List<String>,
        startDate: LocalDate,
        dayStops: List<DayStopHint>,
        routeTopK: Int = 8,
        stopTopK: Int = 2,
        maxStopFacts: Int = 2,
    ): GroundingBundle {
        if (docs.isEmpty()) {
            return GroundingBundle()
        }
        val safeRouteTopK = routeTopK.coerceIn(1, 32)
        val safeStopTopK = stopTopK.coerceIn(1, 8)
        val safeMaxStopFacts = maxStopFacts.coerceIn(1, safeStopTopK)

        val month = startDate.format(DateTimeFormatter.ofPattern("MM"))
        val routeCities = listOf(source, destination) + viaCities
        val routeCitySet = routeCitySet(routeCities)
        val routeTokenSet = tokenize(routeCities.joinToString(" "))
        val interestSet = interests.map { it.trim().lowercase(Locale.US) }.filter { it.isNotBlank() }.toSet()
        val stopHints = dayStops
            .mapNotNull { hint ->
                val cleanActivity = cleanActivity(hint.activity)
                val cleanCity = hint.city.trim().ifBlank { destination }
                if (cleanActivity.isBlank()) {
                    null
                } else {
                    DayStopHint(day = hint.day.coerceAtLeast(1), city = cleanCity, activity = cleanActivity)
                }
            }
            .distinctBy { stopKey(it.day, it.activity) }
        val cacheKey = buildString {
            append("ground|")
            append(month)
            append("|r=")
            append(safeRouteTopK)
            append("|s=")
            append(safeStopTopK)
            append("|m=")
            append(safeMaxStopFacts)
            append("|route=")
            append(routeCitySet.sorted().joinToString(","))
            append("|i=")
            append(interestSet.sorted().joinToString(","))
            append("|stops=")
            append(stopHints.joinToString(";") { "${it.day}:${normalizeText(it.activity)}" })
        }
        synchronized(lock) {
            groundingCache[cacheKey]?.let { cached -> return cached }
        }

        val routeQueryTokens = tokenize(
            (routeCities + interests + listOf("roadtrip", "safety", "hospitals", "restaurants")).joinToString(" "),
        )
        val routeScored = scoreDocs(
            queryTokens = routeQueryTokens,
            month = month,
            routeCitySet = routeCitySet,
            routeTokenSet = routeTokenSet,
            interestSet = interestSet,
            cityHintTokens = emptySet(),
            limit = safeRouteTopK,
        )
        val routeFacts = routeScored.mapIndexed { idx, row ->
            row.toInsight(factId = "R${(idx + 1).toString().padStart(2, '0')}")
        }

        var stopCounter = 1
        fun nextStopFactId(): String = "S${(stopCounter++).toString().padStart(3, '0')}"

        val stopFacts = linkedMapOf<String, List<RagInsight>>()
        stopHints.forEach { hint ->
            val key = stopKey(hint.day, hint.activity)
            val queryTokens = tokenize(
                listOf(
                    hint.city,
                    hint.activity,
                    source,
                    destination,
                    interests.joinToString(" "),
                    "travel itinerary india",
                ).joinToString(" "),
            )
            val rows = scoreDocs(
                queryTokens = queryTokens,
                month = month,
                routeCitySet = routeCitySet,
                routeTokenSet = routeTokenSet,
                interestSet = interestSet,
                cityHintTokens = tokenize(hint.city),
                limit = safeStopTopK,
            )
            val mapped = if (rows.isNotEmpty()) {
                rows.take(safeMaxStopFacts).map { row ->
                    row.toInsight(factId = nextStopFactId())
                }
            } else {
                routeFacts.take(safeMaxStopFacts)
            }
            if (mapped.isNotEmpty()) {
                stopFacts[key] = mapped
            }
        }

        val result = GroundingBundle(
            routeFacts = routeFacts,
            stopFacts = stopFacts,
        )
        synchronized(lock) {
            groundingCache[cacheKey] = result
        }
        return result
    }

    fun stats(): Stats =
        synchronized(lock) {
            Stats(
                docs = docs.size,
                indexedTokens = tokenIndex.size,
                queryCacheEntries = queryCache.size,
                groundingCacheEntries = groundingCache.size,
            )
        }

    data class DayStopHint(
        val day: Int,
        val city: String,
        val activity: String,
    )

    data class GroundingBundle(
        val routeFacts: List<RagInsight> = emptyList(),
        val stopFacts: Map<String, List<RagInsight>> = emptyMap(),
    ) {
        val factLookup: Map<String, RagInsight>
            get() {
                val out = linkedMapOf<String, RagInsight>()
                routeFacts.forEach { fact ->
                    if (fact.factId.isNotBlank() && !out.containsKey(fact.factId)) {
                        out[fact.factId] = fact
                    }
                }
                stopFacts.values.flatten().forEach { fact ->
                    if (fact.factId.isNotBlank() && !out.containsKey(fact.factId)) {
                        out[fact.factId] = fact
                    }
                }
                return out
            }
    }

    data class Stats(
        val docs: Int,
        val indexedTokens: Int,
        val queryCacheEntries: Int,
        val groundingCacheEntries: Int,
    )

    companion object {
        private val tokenRegex = Regex("[a-z0-9]+")
        private val spaceRegex = Regex("\\s+")

        fun fromSeededAsset(
            context: Context,
            assetName: String = "india_travel_knowledge.json",
            fileName: String = "india_travel_knowledge.db.json",
            maxQueryCache: Int = 256,
        ): FileRagStore {
            val file = ensureSeededFile(context, assetName, fileName)
            val text = runCatching { file.readText() }.getOrDefault("[]")
            return fromJsonText(text, maxQueryCache = maxQueryCache)
        }

        fun fromJsonText(jsonText: String, maxQueryCache: Int = 256): FileRagStore {
            val docs = parseDocs(jsonText)
            return FileRagStore(docs = docs, maxQueryCache = maxQueryCache)
        }

        fun stopKey(day: Int, activity: String): String =
            "d${day.coerceAtLeast(1)}:${normalizeText(activity)}"

        private fun ensureSeededFile(context: Context, assetName: String, fileName: String): File {
            val folder = File(context.filesDir, "rag").apply {
                if (!exists()) {
                    mkdirs()
                }
            }
            val target = File(folder, sanitizeFileName(fileName))
            if (target.exists() && target.length() > 0L) {
                return target
            }
            runCatching {
                context.assets.open(assetName).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }
            return target
        }

        private fun sanitizeFileName(fileName: String): String {
            val cleaned = fileName.trim().replace(Regex("[^a-zA-Z0-9._-]"), "_")
            return if (cleaned.isBlank()) "india_travel_knowledge.db.json" else cleaned
        }

        private fun parseDocs(jsonText: String): List<RagDoc> {
            return runCatching {
                val arr = JSONArray(jsonText)
                buildList {
                    for (i in 0 until arr.length()) {
                        val row = arr.optJSONObject(i) ?: continue
                        val content = row.optString("content")
                            .ifBlank { row.optString("fact") }
                            .ifBlank { row.optString("text") }
                            .trim()
                        if (content.isBlank()) {
                            continue
                        }
                        val city = row.optString("city").trim()
                        val region = row.optString("region").trim()
                        val id = row.optString("id").trim().ifBlank { "doc-${i + 1}" }
                        val title = row.optString("title").trim().ifBlank {
                            if (city.isNotBlank()) "$city travel note" else "India travel note ${i + 1}"
                        }
                        val source = row.optString("source", "India local travel knowledge")
                            .ifBlank { "India local travel knowledge" }
                        val tags = jsonArrayStrings(row.optJSONArray("tags"))
                        val months = jsonArrayStrings(row.optJSONArray("months"))
                            .map { it.trim() }
                            .filter { it.length == 2 }
                        val tokens = tokenize("$id $title $content ${tags.joinToString(" ")} $city $region $source")
                        add(
                            RagDoc(
                                id = id,
                                title = title,
                                content = content,
                                source = source,
                                tags = tags,
                                months = months,
                                city = city,
                                region = region,
                                tokens = tokens,
                            ),
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }

        private fun jsonArrayStrings(arr: JSONArray?): List<String> {
            if (arr == null || arr.length() == 0) {
                return emptyList()
            }
            return buildList {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i).trim()
                    if (value.isNotBlank()) {
                        add(value)
                    }
                }
            }
        }

        private fun tokenize(text: String): Set<String> {
            return tokenRegex.findAll(text.lowercase(Locale.US))
                .map { it.value }
                .filter { it.length >= 3 }
                .toSet()
        }

        private fun normalizeText(text: String): String =
            text.trim().lowercase(Locale.US).replace(spaceRegex, " ")

        private fun cleanActivity(value: String): String {
            val trimmed = value.trim()
            if (trimmed.isBlank() || trimmed.equals("unnamed", ignoreCase = true)) {
                return ""
            }
            return trimmed
        }

        private fun routeCitySet(routeCities: List<String>): Set<String> =
            routeCities.mapNotNull { city ->
                city.trim()
                    .substringBefore(",")
                    .trim()
                    .lowercase(Locale.US)
                    .ifBlank { null }
            }.toSet()

        private fun buildTokenIndex(docs: List<RagDoc>): Map<String, IntArray> {
            if (docs.isEmpty()) {
                return emptyMap()
            }
            val mutable = linkedMapOf<String, MutableList<Int>>()
            docs.forEachIndexed { idx, doc ->
                doc.tokens.forEach { token ->
                    mutable.getOrPut(token) { mutableListOf() }.add(idx)
                }
            }
            return mutable.mapValues { (_, ids) -> ids.toIntArray() }
        }

        private fun <T> linkedMapLru(maxEntries: Int): LinkedHashMap<String, T> =
            object : LinkedHashMap<String, T>(16, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, T>?): Boolean {
                    return size > maxEntries
                }
            }
    }

    private fun scoreDocs(
        queryTokens: Set<String>,
        month: String,
        routeCitySet: Set<String>,
        routeTokenSet: Set<String>,
        interestSet: Set<String>,
        cityHintTokens: Set<String>,
        limit: Int,
    ): List<ScoredDoc> {
        if (queryTokens.isEmpty() || docs.isEmpty()) {
            return emptyList()
        }
        val candidateIds = linkedSetOf<Int>()
        queryTokens.forEach { token ->
            tokenIndex[token]?.forEach { idx -> candidateIds += idx }
        }
        if (candidateIds.isEmpty()) {
            docs.indices.forEach { idx ->
                val doc = docs[idx]
                if (
                    doc.months.contains(month) ||
                    routeCitySet.contains(doc.city.lowercase(Locale.US))
                ) {
                    candidateIds += idx
                }
            }
        }
        if (candidateIds.isEmpty()) {
            docs.indices.forEach { idx -> candidateIds += idx }
        }

        val scored = candidateIds.mapNotNull { idx ->
            val doc = docs.getOrNull(idx) ?: return@mapNotNull null
            val overlap = queryTokens.intersect(doc.tokens).size.toDouble()
            val monthBoost = if (doc.months.isNotEmpty() && doc.months.contains(month)) 1.0 else 0.0
            val routeCityBoost = if (doc.city.isNotBlank() && routeCitySet.contains(doc.city.lowercase(Locale.US))) {
                1.2
            } else {
                0.0
            }
            val routeTagBoost = if (routeTokenSet.isNotEmpty() && doc.tags.any { tag ->
                    routeTokenSet.contains(tag.trim().lowercase(Locale.US))
                }
            ) {
                0.45
            } else {
                0.0
            }
            val interestBoost = doc.tags.count { tag ->
                interestSet.contains(tag.trim().lowercase(Locale.US))
            } * 0.35
            val cityHintBoost = if (cityHintTokens.isNotEmpty() && cityHintTokens.any { token ->
                    doc.tokens.contains(token)
                }
            ) {
                0.6
            } else {
                0.0
            }
            val score = overlap + monthBoost + routeCityBoost + routeTagBoost + interestBoost + cityHintBoost
            if (score <= 0.0) {
                null
            } else {
                ScoredDoc(doc = doc, score = score)
            }
        }.sortedByDescending { it.score }

        return scored.take(limit.coerceAtLeast(1))
    }

    private fun ScoredDoc.toInsight(factId: String): RagInsight =
        RagInsight(
            title = doc.title,
            content = doc.content,
            source = doc.source,
            tags = doc.tags,
            factId = factId,
            city = doc.city,
            score = score,
        )

    private data class RagDoc(
        val id: String,
        val title: String,
        val content: String,
        val source: String,
        val tags: List<String>,
        val months: List<String>,
        val city: String,
        val region: String,
        val tokens: Set<String>,
    )

    private data class ScoredDoc(
        val doc: RagDoc,
        val score: Double,
    )
}
