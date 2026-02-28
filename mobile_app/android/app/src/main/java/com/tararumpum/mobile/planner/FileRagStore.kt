package com.tararumpum.mobile.planner

import android.content.Context
import com.tararumpum.mobile.model.RagInsight
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.LinkedHashMap
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import org.json.JSONArray

/**
 * File-backed (JSON) RAG store with in-memory hybrid lexical retrieval.
 * No vector database is used.
 */
class FileRagStore private constructor(
    private val docs: List<RagDoc>,
    maxQueryCache: Int,
) {
    private val tokenIndex: Map<String, IntArray> = buildTokenIndex(docs)
    private val idfByToken: Map<String, Double> = buildIdf(tokenIndex, docs.size)
    private val phoneticIndex: Map<String, List<String>> = buildPhoneticIndex(tokenIndex.keys)
    private val avgWeightedDocLength: Double = docs.map { it.weightedLength }.average().takeIf { it.isFinite() && it > 0.0 } ?: 1.0
    private val lock = Any()
    private val querySpecCache = linkedMapLru<QuerySpec>(maxQueryCache.coerceIn(8, 1024))
    private val queryCache = linkedMapLru<List<RagInsight>>(maxQueryCache.coerceIn(1, 2048))
    private val groundingCache = linkedMapLru<GroundingBundle>((maxQueryCache / 2).coerceIn(1, 1024))
    private var querySpecCacheHits = 0
    private var queryCacheHits = 0
    private var groundingCacheHits = 0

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
        val spec = cachedQuerySpec(
            source = source,
            destination = destination,
            viaCities = viaCities,
            interests = interests,
            startDate = startDate,
            durationDays = 1,
            pace = "balanced",
        )
        val month = startDate.format(DateTimeFormatter.ofPattern("MM"))
        val cacheKey = buildString {
            append("route|")
            append(month)
            append("|")
            append(topK)
            append("|")
            append(spec.expandedTerms.sorted().joinToString(","))
        }
        synchronized(lock) {
            queryCache[cacheKey]?.let { cached ->
                queryCacheHits += 1
                return cached.take(topK)
            }
        }

        val scored = scoreDocs(
            spec = spec,
            month = month,
            cityHint = null,
            limit = topK.coerceAtLeast(1) * 3,
        )
        val selected = selectDiverse(scored, topK)
        val output = selected.mapIndexed { idx, item ->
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
        val spec = cachedQuerySpec(
            source = source,
            destination = destination,
            viaCities = viaCities,
            interests = interests,
            startDate = startDate,
            durationDays = stopHints.maxOfOrNull { it.day } ?: 1,
            pace = "balanced",
            dayStopTexts = stopHints.map { it.activity },
        )
        if (docs.isEmpty()) {
            return GroundingBundle(querySpec = spec)
        }
        val safeRouteTopK = routeTopK.coerceIn(1, 32)
        val safeStopTopK = stopTopK.coerceIn(1, 8)
        val safeMaxStopFacts = maxStopFacts.coerceIn(1, safeStopTopK)
        val month = startDate.format(DateTimeFormatter.ofPattern("MM"))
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
            append(spec.expandedTerms.sorted().joinToString(","))
            append("|stops=")
            append(stopHints.joinToString(";") { "${it.day}:${normalizeText(it.activity)}" })
        }
        synchronized(lock) {
            groundingCache[cacheKey]?.let { cached ->
                groundingCacheHits += 1
                return cached
            }
        }

        val routeScored = scoreDocs(
            spec = spec,
            month = month,
            cityHint = null,
            limit = safeRouteTopK * 4,
        )
        val routeSelected = selectDiverse(routeScored, safeRouteTopK)
        val routeFacts = routeSelected.mapIndexed { idx, row ->
            row.toInsight(factId = "R${(idx + 1).toString().padStart(2, '0')}")
        }
        val routeFactMeta = routeSelected.mapIndexed { idx, row ->
            row.toRouteGroundFact(factId = routeFacts.getOrNull(idx)?.factId.orEmpty())
        }

        var stopCounter = 1
        fun nextStopFactId(): String = "S${(stopCounter++).toString().padStart(3, '0')}"

        val stopFacts = linkedMapOf<String, List<RagInsight>>()
        val stopFactMeta = linkedMapOf<String, StopGroundFact>()
        stopHints.forEach { hint ->
            val key = stopKey(hint.day, hint.activity)
            val stopSpec = spec.copy(
                intent = QueryIntent.DayPlan,
                cityHints = listOf(normalizeText(hint.city)),
                categoryHints = spec.categoryHints + inferCategoryHintsFromActivity(hint.activity),
                expandedTerms = spec.expandedTerms + QuerySpecExtractor.expandTerms(listOf(hint.city, hint.activity)),
            )
            val rows = scoreDocs(
                spec = stopSpec,
                month = month,
                cityHint = normalizeText(hint.city),
                limit = safeStopTopK * 4,
            )
            val selected = selectDiverse(rows, safeMaxStopFacts)
            val mapped = if (selected.isNotEmpty()) {
                selected.map { row ->
                    row.toInsight(factId = nextStopFactId())
                }
            } else {
                routeFacts.take(safeMaxStopFacts)
            }
            if (mapped.isNotEmpty()) {
                stopFacts[key] = mapped
                val metaSource = selected.firstOrNull()
                stopFactMeta[key] = if (metaSource != null) {
                    metaSource.toStopGroundFact(
                        factId = mapped.first().factId,
                        day = hint.day,
                        activityKey = key,
                        city = hint.city,
                    )
                } else {
                    StopGroundFact(
                        factId = mapped.first().factId,
                        day = hint.day,
                        activityKey = key,
                        city = hint.city,
                        whySelected = listOf("fallback-route-context"),
                        constraintsMatched = listOf("route-city-match"),
                        source = mapped.first().source,
                    )
                }
            }
        }

        val unknowns = linkedSetOf<String>().apply {
            routeSelected.flatMapTo(this) { it.doc.unknowns }
            stopFactMeta.values.flatMapTo(this) { it.unknowns }
        }.take(12)
        val confidence = computeConfidence(
            spec = spec,
            routeRows = routeSelected,
            stopMeta = stopFactMeta.values.toList(),
        )
        val requiresLiveLookup = confidence < 0.54 || unknowns.size >= 5
        val clarifyingQuestion = buildClarifyingQuestion(spec, unknowns, requiresLiveLookup)
        val result = GroundingBundle(
            querySpec = spec,
            routeFacts = routeFacts,
            stopFacts = stopFacts,
            routeFactMeta = routeFactMeta,
            stopFactMeta = stopFactMeta,
            source = "file-rag",
            lastUpdated = latestUpdate(routeSelected.map { it.doc.lastUpdated }),
            unknowns = unknowns,
            confidence = confidence,
            requiresLiveLookup = requiresLiveLookup,
            clarifyingQuestion = clarifyingQuestion,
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
                querySpecCacheEntries = querySpecCache.size,
                queryCacheEntries = queryCache.size,
                groundingCacheEntries = groundingCache.size,
                querySpecCacheHits = querySpecCacheHits,
                queryCacheHits = queryCacheHits,
                groundingCacheHits = groundingCacheHits,
            )
        }

    private fun cachedQuerySpec(
        source: String,
        destination: String,
        viaCities: List<String>,
        interests: List<String>,
        startDate: LocalDate,
        durationDays: Int,
        pace: String,
        dayStopTexts: List<String> = emptyList(),
    ): QuerySpec {
        val cacheKey = buildString {
            append(source.trim().lowercase(Locale.US))
            append('|')
            append(destination.trim().lowercase(Locale.US))
            append('|')
            append(viaCities.joinToString(",") { it.trim().lowercase(Locale.US) })
            append('|')
            append(interests.joinToString(",") { it.trim().lowercase(Locale.US) })
            append('|')
            append(startDate)
            append('|')
            append(durationDays)
            append('|')
            append(pace.trim().lowercase(Locale.US))
            append('|')
            append(dayStopTexts.joinToString(",") { normalizeText(it) })
        }
        synchronized(lock) {
            querySpecCache[cacheKey]?.let {
                querySpecCacheHits += 1
                return it
            }
        }
        val built = QuerySpecExtractor.fromTripContext(
            source = source,
            destination = destination,
            viaCities = viaCities,
            interests = interests,
            startDate = startDate,
            durationDays = durationDays,
            pace = pace,
            dayStopTexts = dayStopTexts,
        )
        synchronized(lock) {
            querySpecCache[cacheKey] = built
        }
        return built
    }

    data class DayStopHint(
        val day: Int,
        val city: String,
        val activity: String,
    )

    data class GenerationContext(
        val source: String = "",
        val destination: String = "",
        val recommendedDays: Int = 0,
        val pace: String = "",
        val interests: List<String> = emptyList(),
        val allowedActivities: List<String> = emptyList(),
    )

    data class GroundingBundle(
        val querySpec: QuerySpec = QuerySpec(),
        val routeFacts: List<RagInsight> = emptyList(),
        val stopFacts: Map<String, List<RagInsight>> = emptyMap(),
        val groupedPois: List<GroundedPoiGroup> = emptyList(),
        val routeFactMeta: List<RouteGroundFact> = emptyList(),
        val stopFactMeta: Map<String, StopGroundFact> = emptyMap(),
        val source: String = "",
        val lastUpdated: String = "",
        val unknowns: List<String> = emptyList(),
        val confidence: Double = 0.0,
        val requiresLiveLookup: Boolean = false,
        val clarifyingQuestion: String = "",
        val generationContext: GenerationContext = GenerationContext(),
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

        fun withProviderGrounding(
            groups: List<GroundedPoiGroup>,
            routeMeta: List<RouteGroundFact>,
            stopMeta: Map<String, StopGroundFact>,
            source: String,
            lastUpdated: String,
            unknowns: List<String>,
            confidence: Double,
            requiresLiveLookup: Boolean,
            clarifyingQuestion: String,
            generationContext: GenerationContext,
        ): GroundingBundle {
            return copy(
                groupedPois = groups,
                routeFactMeta = if (routeMeta.isEmpty()) routeFactMeta else routeMeta,
                stopFactMeta = if (stopMeta.isEmpty()) stopFactMeta else stopMeta,
                source = source.ifBlank { this.source },
                lastUpdated = lastUpdated.ifBlank { this.lastUpdated },
                unknowns = (this.unknowns + unknowns).distinct().take(16),
                confidence = confidence.coerceIn(0.0, 1.0),
                requiresLiveLookup = requiresLiveLookup,
                clarifyingQuestion = clarifyingQuestion.ifBlank { this.clarifyingQuestion },
                generationContext = generationContext,
            )
        }
    }

    data class Stats(
        val docs: Int,
        val indexedTokens: Int,
        val querySpecCacheEntries: Int,
        val queryCacheEntries: Int,
        val groundingCacheEntries: Int,
        val querySpecCacheHits: Int,
        val queryCacheHits: Int,
        val groundingCacheHits: Int,
    )

    companion object {
        private val tokenRegex = Regex("[a-z0-9]+")
        private val spaceRegex = Regex("\\s+")

        fun fromSeededAsset(
            context: Context,
            assetName: String = "india_travel_knowledge.json",
            fileName: String = "india_travel_knowledge.db.json",
            synonymAssetName: String = "retrieval_synonyms.json",
            maxQueryCache: Int = 256,
        ): FileRagStore {
            runCatching {
                context.assets.open(synonymAssetName).bufferedReader().use { reader ->
                    QuerySpecExtractor.installSynonymConfig(reader.readText())
                }
            }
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
                        val name = row.optString("name").trim()
                        val city = row.optString("city").trim()
                        val region = row.optString("region").trim().ifBlank { row.optString("state").trim() }
                        val id = row.optString("id").trim().ifBlank { "doc-${i + 1}" }
                        val title = row.optString("title").trim().ifBlank {
                            name.ifBlank {
                                if (city.isNotBlank()) "$city travel note" else "India travel note ${i + 1}"
                            }
                        }
                        val source = row.optString("source", "India local travel knowledge")
                            .ifBlank { "India local travel knowledge" }
                        val sourceType = row.optString("source_type").trim().ifBlank { inferSourceType(source) }
                        val category = row.optString("category").trim()
                            .ifBlank { row.optString("type").trim() }
                            .ifBlank { row.optString("poi_type").trim() }
                        val tags = jsonArrayStrings(row.optJSONArray("tags"))
                        val aliases = jsonArrayStrings(row.optJSONArray("aliases"))
                        val months = jsonArrayStrings(row.optJSONArray("months"))
                            .map { it.trim() }
                            .filter { it.length == 2 }
                        val lastUpdated = row.optString("last_updated").trim()
                            .ifBlank { row.optString("updated_at").trim() }
                        val unknowns = buildList {
                            if (row.optString("hours").isBlank()) add("hours unavailable")
                            if (row.optString("fees").isBlank()) add("fees unavailable")
                            if (row.optString("closure").isBlank()) add("closure status unavailable")
                        }.distinct().take(3)
                        val titleTokens = QuerySpecExtractor.expandTerms(listOf(title, name, city) + aliases).flatMap { tokenList(it) }
                        val categoryTokens = QuerySpecExtractor.expandTerms(listOf(category)).flatMap { tokenList(it) }
                        val tagTokens = tags.flatMap { tokenList(it) }
                        val geoTokens = QuerySpecExtractor.expandTerms(listOf(city, region)).flatMap { tokenList(it) }
                        val contentTokens = tokenList(content)
                        val termWeights = linkedMapOf<String, Double>()
                        addWeightedTerms(termWeights, titleTokens, 3.4)
                        addWeightedTerms(termWeights, categoryTokens, 2.2)
                        addWeightedTerms(termWeights, geoTokens, 2.0)
                        addWeightedTerms(termWeights, tagTokens, 1.8)
                        addWeightedTerms(termWeights, contentTokens, 1.0)
                        add(
                            RagDoc(
                                id = id,
                                title = title,
                                content = content,
                                source = source,
                                sourceType = sourceType,
                                tags = tags,
                                months = months,
                                city = city,
                                region = region,
                                category = category,
                                aliases = aliases,
                                lastUpdated = lastUpdated,
                                unknowns = unknowns,
                                titleTokens = titleTokens.toSet(),
                                categoryTokens = categoryTokens.toSet(),
                                tagTokens = tagTokens.toSet(),
                                geoTokens = geoTokens.toSet(),
                                contentTokens = contentTokens.toSet(),
                                termWeights = termWeights,
                                weightedLength = termWeights.values.sum().coerceAtLeast(1.0),
                                sourceQuality = sourceQuality(sourceType),
                                freshnessScore = freshnessScore(lastUpdated),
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

        private fun tokenList(text: String): List<String> {
            return tokenRegex.findAll(text.lowercase(Locale.US))
                .map { it.value }
                .filter { it.length >= 3 }
                .toList()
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

        private fun inferSourceType(source: String): String {
            val normalized = source.lowercase(Locale.US)
            return when {
                "user" in normalized || "saved" in normalized -> "user-saved"
                "overpass" in normalized || "openstreetmap" in normalized || "osm" in normalized -> "overpass-live"
                else -> "curated-offline"
            }
        }

        private fun sourceQuality(sourceType: String): Double = when (sourceType.lowercase(Locale.US)) {
            "curated-offline" -> 1.0
            "user-saved" -> 0.86
            "overpass-live" -> 0.64
            else -> 0.72
        }

        private fun freshnessScore(lastUpdated: String): Double {
            val parsed = runCatching { LocalDate.parse(lastUpdated) }.getOrNull() ?: return 0.52
            val ageDays = ChronoUnit.DAYS.between(parsed, LocalDate.now()).toDouble().coerceAtLeast(0.0)
            return when {
                ageDays <= 30.0 -> 1.0
                ageDays <= 180.0 -> 0.88
                ageDays <= 365.0 -> 0.72
                else -> 0.58
            }
        }

        private fun addWeightedTerms(target: MutableMap<String, Double>, tokens: List<String>, weight: Double) {
            tokens.forEach { token ->
                target[token] = (target[token] ?: 0.0) + weight
            }
        }

        private fun buildTokenIndex(docs: List<RagDoc>): Map<String, IntArray> {
            if (docs.isEmpty()) {
                return emptyMap()
            }
            val mutable = linkedMapOf<String, MutableList<Int>>()
            docs.forEachIndexed { idx, doc ->
                doc.termWeights.keys.forEach { token ->
                    mutable.getOrPut(token) { mutableListOf() }.add(idx)
                }
            }
            return mutable.mapValues { (_, ids) -> ids.toIntArray() }
        }

        private fun buildIdf(tokenIndex: Map<String, IntArray>, docCount: Int): Map<String, Double> {
            if (docCount <= 0) return emptyMap()
            return tokenIndex.mapValues { (_, ids) ->
                val df = ids.size.coerceAtLeast(1)
                ln(1.0 + ((docCount - df + 0.5) / (df + 0.5)))
            }
        }

        private fun buildPhoneticIndex(tokens: Set<String>): Map<String, List<String>> {
            val out = linkedMapOf<String, MutableList<String>>()
            tokens.forEach { token ->
                val key = QuerySpecExtractor.phoneticKey(token)
                if (key.isNotBlank()) {
                    out.getOrPut(key) { mutableListOf() }.add(token)
                }
            }
            return out
        }

        private fun <T> linkedMapLru(maxEntries: Int): LinkedHashMap<String, T> =
            object : LinkedHashMap<String, T>(16, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, T>?): Boolean {
                    return size > maxEntries
                }
            }
    }

    private fun scoreDocs(
        spec: QuerySpec,
        month: String,
        cityHint: String?,
        limit: Int,
    ): List<ScoredDoc> {
        if (docs.isEmpty()) return emptyList()
        val queryTokens = buildExpandedQueryTokens(spec, cityHint)
        if (queryTokens.isEmpty()) return emptyList()
        val candidateIds = collectCandidateIds(queryTokens, month, spec, cityHint)
        val scored = candidateIds.mapNotNull { idx ->
            val doc = docs.getOrNull(idx) ?: return@mapNotNull null
            val lexical = bm25LikeScore(doc, queryTokens)
            val categoryMatch = categoryMatch(doc, spec)
            val geoMatch = geoMatch(doc, spec, cityHint)
            val constraintMatch = constraintMatch(doc, spec, month)
            val sourceBoost = doc.sourceQuality
            val freshness = doc.freshnessScore
            val total = (0.40 * lexical) + (0.17 * categoryMatch) + (0.16 * geoMatch) + (0.13 * constraintMatch) + (0.08 * sourceBoost) + (0.06 * freshness)
            if (total <= 0.0) {
                null
            } else {
                val matchedConstraints = linkedSetOf<String>()
                if (doc.months.isNotEmpty() && doc.months.contains(month)) matchedConstraints += "season-fit"
                if (spec.cityHints.any { it.isNotBlank() && (doc.geoTokens.contains(it) || normalizeText(doc.city) == it) }) matchedConstraints += "route-city-match"
                if (spec.categoryHints.any { doc.categoryTokens.contains(it) || doc.tagTokens.contains(it) }) matchedConstraints += "category-match"
                if (spec.interests.any { doc.tagTokens.contains(it) || doc.contentTokens.contains(it) }) matchedConstraints += "interest-match"
                ScoredDoc(
                    doc = doc,
                    score = total,
                    lexicalMatch = lexical,
                    categoryMatch = categoryMatch,
                    geoMatch = geoMatch,
                    constraintMatch = constraintMatch,
                    sourceQuality = sourceBoost,
                    freshnessScore = freshness,
                    matchedConstraints = matchedConstraints,
                    whySelected = buildWhySelected(doc, lexical, categoryMatch, geoMatch, constraintMatch),
                )
            }
        }.sortedByDescending { it.score }
        return scored.take(limit.coerceAtLeast(1))
    }

    private fun buildExpandedQueryTokens(spec: QuerySpec, cityHint: String?): Set<String> {
        val baseTerms = linkedSetOf<String>().apply {
            addAll(spec.expandedTerms)
            if (!cityHint.isNullOrBlank()) {
                addAll(QuerySpecExtractor.expandTerms(listOf(cityHint)))
                add(cityHint)
            }
            addAll(spec.cityHints)
            addAll(spec.stateHints)
            addAll(spec.categoryHints)
            addAll(spec.interests)
            spec.transportPreference?.let { add(it) }
            spec.budgetTier?.let { add(it) }
            if (spec.openToday) add("open today")
            if (spec.openNow) add("open now")
        }
        val expanded = linkedSetOf<String>()
        baseTerms.forEach { term ->
            if (term.isBlank()) return@forEach
            expanded += QuerySpecExtractor.expandTerms(listOf(term))
            tokenList(term).forEach { token -> expanded += token }
        }
        return expanded
    }

    private fun collectCandidateIds(
        queryTokens: Set<String>,
        month: String,
        spec: QuerySpec,
        cityHint: String?,
    ): Set<Int> {
        val ids = linkedSetOf<Int>()
        queryTokens.forEach { token ->
            tokenIndex[token]?.forEach { ids += it }
            if (tokenIndex[token] == null) {
                approximateTokens(token).forEach { alt ->
                    tokenIndex[alt]?.forEach { ids += it }
                }
            }
        }
        if (ids.isEmpty()) {
            docs.forEachIndexed { idx, doc ->
                if (
                    doc.months.contains(month) ||
                    spec.cityHints.any { hint -> hint == normalizeText(doc.city) || doc.geoTokens.contains(hint) } ||
                    (!cityHint.isNullOrBlank() && doc.geoTokens.contains(cityHint))
                ) {
                    ids += idx
                }
            }
        }
        if (ids.isEmpty()) {
            docs.indices.forEach { ids += it }
        }
        return ids
    }

    private fun approximateTokens(token: String): Set<String> {
        if (token.length < 4) return emptySet()
        val phoneticMatches = phoneticIndex[QuerySpecExtractor.phoneticKey(token)].orEmpty()
        val out = linkedSetOf<String>()
        phoneticMatches.forEach { candidate ->
            if (abs(candidate.length - token.length) <= 2 && levenshtein(candidate, token) <= 2) {
                out += candidate
            }
            if (out.size >= 4) return@forEach
        }
        return out
    }

    private fun bm25LikeScore(doc: RagDoc, queryTokens: Set<String>): Double {
        if (queryTokens.isEmpty()) return 0.0
        val k1 = 1.35
        val b = 0.72
        return queryTokens.sumOf { token ->
            val tf = doc.termWeights[token] ?: 0.0
            if (tf <= 0.0) {
                0.0
            } else {
                val idf = idfByToken[token] ?: 0.35
                idf * ((tf * (k1 + 1.0)) / (tf + k1 * (1.0 - b + b * (doc.weightedLength / avgWeightedDocLength))))
            }
        }
    }

    private fun categoryMatch(doc: RagDoc, spec: QuerySpec): Double {
        if (spec.categoryHints.isEmpty()) return 0.0
        val exact = spec.categoryHints.count { hint -> doc.categoryTokens.contains(hint) || doc.tagTokens.contains(hint) }
        if (exact > 0) return exact * 0.9
        val fuzzy = spec.categoryHints.count { hint -> doc.contentTokens.contains(hint) }
        return fuzzy * 0.4
    }

    private fun geoMatch(doc: RagDoc, spec: QuerySpec, cityHint: String?): Double {
        var score = 0.0
        val hint = cityHint?.takeIf { it.isNotBlank() }
        if (hint != null && (doc.geoTokens.contains(hint) || normalizeText(doc.city) == hint)) {
            score += 1.0
        }
        if (spec.cityHints.any { city -> city.isNotBlank() && (doc.geoTokens.contains(city) || normalizeText(doc.city) == city) }) {
            score += 0.9
        }
        if (spec.stateHints.any { state -> state.isNotBlank() && (doc.geoTokens.contains(state) || normalizeText(doc.region) == state) }) {
            score += 0.45
        }
        if (spec.destinationCity.isNotBlank() && doc.geoTokens.contains(spec.destinationCity)) {
            score += 0.45
        }
        return score.coerceAtMost(1.6)
    }

    private fun constraintMatch(doc: RagDoc, spec: QuerySpec, month: String): Double {
        var score = 0.0
        if (doc.months.isNotEmpty() && doc.months.contains(month)) score += 0.8
        val interestHits = spec.interests.count { interest -> doc.tagTokens.contains(interest) || doc.contentTokens.contains(interest) }
        score += interestHits * 0.35
        if (spec.transportPreference == "car" && (doc.tagTokens.contains("roadtrip") || doc.contentTokens.contains("roadtrip"))) {
            score += 0.35
        }
        if (spec.intent == QueryIntent.RouteStops && (doc.tagTokens.contains("route") || doc.contentTokens.contains("route"))) {
            score += 0.35
        }
        if (spec.withKids && (doc.tagTokens.contains("kids") || doc.contentTokens.contains("family"))) {
            score += 0.25
        }
        if (spec.openToday || spec.openNow) {
            if (doc.unknowns.none { it.contains("hours", ignoreCase = true) || it.contains("closure", ignoreCase = true) }) {
                score += 0.25
            } else {
                score -= 0.12
            }
        }
        when (spec.budgetTier) {
            "budget" -> if (doc.tagTokens.contains("budget") || doc.contentTokens.contains("budget")) score += 0.25
            "luxury" -> if (doc.tagTokens.contains("luxury") || doc.contentTokens.contains("premium")) score += 0.25
        }
        return score.coerceAtMost(1.8)
    }

    private fun selectDiverse(scored: List<ScoredDoc>, limit: Int): List<ScoredDoc> {
        if (scored.size <= 1) return scored.take(limit)
        val selected = mutableListOf<ScoredDoc>()
        val remaining = scored.toMutableList()
        val cityCounts = linkedMapOf<String, Int>()
        val categoryCounts = linkedMapOf<String, Int>()
        while (selected.size < limit && remaining.isNotEmpty()) {
            val next = remaining.maxByOrNull { row ->
                val cityKey = normalizeText(row.doc.city)
                val cityPenalty = cityCounts.getOrDefault(cityKey, 0) * 0.18
                val categoryPenalty = categoryCounts.getOrDefault(row.doc.category.lowercase(Locale.US), 0) * 0.22
                val clusterBoost = if (selected.isEmpty()) 0.0 else cityCounts.getOrDefault(cityKey, 0) * 0.08
                row.score - cityPenalty - categoryPenalty + clusterBoost
            } ?: break
            selected += next
            cityCounts[normalizeText(next.doc.city)] = cityCounts.getOrDefault(normalizeText(next.doc.city), 0) + 1
            categoryCounts[next.doc.category.lowercase(Locale.US)] = categoryCounts.getOrDefault(next.doc.category.lowercase(Locale.US), 0) + 1
            remaining.remove(next)
        }
        return selected
    }

    private fun computeConfidence(
        spec: QuerySpec,
        routeRows: List<ScoredDoc>,
        stopMeta: List<StopGroundFact>,
    ): Double {
        val topScore = routeRows.firstOrNull()?.score ?: 0.0
        val topRetrieval = (topScore / (topScore + 2.8)).coerceIn(0.0, 1.0)
        val constraintRate = routeRows.take(4).map { row ->
            val maxPossible = 1.8
            (row.constraintMatch / maxPossible).coerceIn(0.0, 1.0)
        }.average().takeIf { it.isFinite() } ?: 0.0
        val geoCoherence = routeRows.take(4).map { row ->
            (row.geoMatch / 1.6).coerceIn(0.0, 1.0)
        }.average().takeIf { it.isFinite() } ?: 0.0
        val sourceQuality = routeRows.take(4).map { it.sourceQuality }.average().takeIf { it.isFinite() } ?: 0.0
        val freshness = routeRows.take(4).map { it.freshnessScore }.average().takeIf { it.isFinite() } ?: 0.0
        val stopCoverage = if (spec.intent == QueryIntent.DayPlan || spec.intent == QueryIntent.RouteStops) {
            if (stopMeta.isEmpty()) 0.2 else 0.85
        } else {
            0.75
        }
        return ((0.30 * topRetrieval) + (0.22 * constraintRate) + (0.17 * geoCoherence) + (0.13 * sourceQuality) + (0.08 * freshness) + (0.10 * stopCoverage))
            .coerceIn(0.0, 1.0)
    }

    private fun latestUpdate(values: List<String>): String =
        values.filter { it.isNotBlank() }.maxOrNull().orEmpty()

    private fun inferCategoryHintsFromActivity(activity: String): Set<String> {
        val normalized = normalizeText(activity)
        return buildSet {
            if (listOf("palace", "museum", "fort", "temple", "market", "viewpoint").any { normalized.contains(it) }) {
                add("tourist")
            }
            if (listOf("breakfast", "lunch", "dinner", "food", "cafe", "restaurant").any { normalized.contains(it) }) {
                add("restaurant")
            }
        }
    }

    private fun buildWhySelected(
        doc: RagDoc,
        lexical: Double,
        categoryMatch: Double,
        geoMatch: Double,
        constraintMatch: Double,
    ): List<String> {
        val out = linkedSetOf<String>()
        if (lexical >= 1.1) out += "strong-lexical-match"
        if (categoryMatch > 0.0) out += "category-boost"
        if (geoMatch > 0.0) out += "geo-coherent"
        if (constraintMatch > 0.0) out += "constraint-fit"
        if (doc.sourceQuality >= 0.95) out += "curated-source"
        if (doc.freshnessScore >= 0.9) out += "fresh-update"
        return out.toList()
    }

    private fun buildClarifyingQuestion(
        spec: QuerySpec,
        unknowns: List<String>,
        requiresLiveLookup: Boolean,
    ): String {
        if (requiresLiveLookup) {
            return when {
                spec.openToday || spec.openNow -> "I’m missing reliable open-now timing data. Should I do a live lookup before finalizing stops?"
                spec.transportPreference == "train" || spec.transportPreference == "bus" -> "I’m missing reliable live schedule data. Should I do a live lookup before finalizing transport timing?"
                else -> "I’m missing some live route details. Should I do a live lookup before finalizing this itinerary?"
            }
        }
        if (unknowns.any { it.contains("fees", ignoreCase = true) }) {
            return "Entry fee details are incomplete. Should I keep only free-access stops unless live lookup is allowed?"
        }
        return ""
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

    private fun ScoredDoc.toRouteGroundFact(factId: String): RouteGroundFact =
        RouteGroundFact(
            factId = factId,
            title = doc.title,
            city = doc.city,
            whySelected = whySelected,
            constraintsMatched = matchedConstraints.toList(),
            source = doc.source,
            lastUpdated = doc.lastUpdated,
            unknowns = doc.unknowns,
        )

    private fun ScoredDoc.toStopGroundFact(
        factId: String,
        day: Int,
        activityKey: String,
        city: String,
    ): StopGroundFact =
        StopGroundFact(
            factId = factId,
            day = day,
            activityKey = activityKey,
            city = city,
            whySelected = whySelected,
            constraintsMatched = matchedConstraints.toList(),
            source = doc.source,
            lastUpdated = doc.lastUpdated,
            unknowns = doc.unknowns,
        )

    private data class RagDoc(
        val id: String,
        val title: String,
        val content: String,
        val source: String,
        val sourceType: String,
        val tags: List<String>,
        val months: List<String>,
        val city: String,
        val region: String,
        val category: String,
        val aliases: List<String>,
        val lastUpdated: String,
        val unknowns: List<String>,
        val titleTokens: Set<String>,
        val categoryTokens: Set<String>,
        val tagTokens: Set<String>,
        val geoTokens: Set<String>,
        val contentTokens: Set<String>,
        val termWeights: Map<String, Double>,
        val weightedLength: Double,
        val sourceQuality: Double,
        val freshnessScore: Double,
    )

    private data class ScoredDoc(
        val doc: RagDoc,
        val score: Double,
        val lexicalMatch: Double,
        val categoryMatch: Double,
        val geoMatch: Double,
        val constraintMatch: Double,
        val sourceQuality: Double,
        val freshnessScore: Double,
        val matchedConstraints: Set<String>,
        val whySelected: List<String>,
    )

    private fun levenshtein(left: String, right: String): Int {
        if (left == right) return 0
        if (left.isEmpty()) return right.length
        if (right.isEmpty()) return left.length
        val prev = IntArray(right.length + 1) { it }
        val curr = IntArray(right.length + 1)
        for (i in 1..left.length) {
            curr[0] = i
            for (j in 1..right.length) {
                val cost = if (left[i - 1] == right[j - 1]) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost,
                )
            }
            for (j in prev.indices) {
                prev[j] = curr[j]
            }
        }
        return prev[right.length]
    }
}
