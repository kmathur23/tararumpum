package com.tararumpum.mobile.planner

import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

enum class QueryIntent {
    Itinerary,
    DayPlan,
    FindPlaces,
    RouteStops,
}

enum class MealIntent {
    Breakfast,
    Lunch,
    Dinner,
    Snack,
    Any,
}

enum class TripPhase {
    PRE_DEPARTURE,
    EN_ROUTE,
    ARRIVED_DESTINATION,
    LOCAL_EXPLORATION,
}

data class QuerySpec(
    val intent: QueryIntent = QueryIntent.Itinerary,
    val sourceCity: String = "",
    val destinationCity: String = "",
    val viaCities: List<String> = emptyList(),
    val cityHints: List<String> = emptyList(),
    val stateHints: List<String> = emptyList(),
    val radiusKm: Int? = null,
    val durationDays: Int = 1,
    val pace: String = "",
    val interests: Set<String> = emptySet(),
    val categoryHints: Set<String> = emptySet(),
    val transportPreference: String? = null,
    val budgetTier: String? = null,
    val openToday: Boolean = false,
    val openNow: Boolean = false,
    val withKids: Boolean = false,
    val mealIntent: MealIntent = MealIntent.Any,
    val tripPhase: TripPhase = TripPhase.PRE_DEPARTURE,
    val canonicalTerms: Set<String> = emptySet(),
    val expandedTerms: Set<String> = emptySet(),
    val complexityScore: Int = 0,
)

data class GroundedPoi(
    val name: String,
    val category: String,
    val area: String,
    val day: Int? = null,
    val etaMinutes: Int? = null,
    val distanceKm: Double? = null,
    val whySelected: String = "",
    val source: String = "",
    val lastUpdated: String = "",
    val unknowns: List<String> = emptyList(),
)

data class GroundedPoiGroup(
    val label: String,
    val day: Int? = null,
    val area: String = "",
    val pois: List<GroundedPoi> = emptyList(),
)

data class RouteGroundFact(
    val factId: String = "",
    val title: String,
    val city: String = "",
    val segmentLabel: String = "",
    val distanceKm: Double? = null,
    val etaMinutes: Int? = null,
    val whySelected: List<String> = emptyList(),
    val constraintsMatched: List<String> = emptyList(),
    val source: String = "",
    val lastUpdated: String = "",
    val unknowns: List<String> = emptyList(),
)

data class StopGroundFact(
    val factId: String = "",
    val day: Int,
    val activityKey: String,
    val city: String = "",
    val whySelected: List<String> = emptyList(),
    val constraintsMatched: List<String> = emptyList(),
    val source: String = "",
    val lastUpdated: String = "",
    val unknowns: List<String> = emptyList(),
)

object QuerySpecExtractor {
    private val configLock = Any()
    private val tokenRegex = Regex("[a-z0-9]+")
    private val normalizeRegex = Regex("[^a-z0-9 ]")
    private val whitespaceRegex = Regex("\\s+")
    private val radiusRegex = Regex("(\\d{1,3})\\s*km")

    private val baseInterestSynonyms = mapOf(
        "beach" to setOf("beach", "beaches", "coast", "coastal", "sea", "shore"),
        "heritage" to setOf("heritage", "history", "historical", "palace", "fort", "museum", "monument"),
        "food" to setOf("food", "cuisine", "restaurant", "street food", "eatery", "breakfast", "lunch", "dinner"),
        "pilgrimage" to setOf("pilgrimage", "temple", "mandir", "shrine", "darshan", "church", "mosque"),
        "nature" to setOf("nature", "park", "lake", "waterfall", "forest", "green", "garden"),
        "mountain" to setOf("mountain", "hill", "ghat", "peak", "valley"),
        "snow" to setOf("snow", "snowfall", "glacier", "winter"),
        "desert" to setOf("desert", "dune", "sand"),
        "kids" to setOf("kids", "children", "family", "zoo", "theme park"),
        "nightlife" to setOf("nightlife", "night", "pub", "bar", "music"),
        "explore" to setOf("explore", "offbeat", "hidden", "less known", "local"),
    )

    private val baseCategorySynonyms = mapOf(
        "restaurant" to setOf("restaurant", "cafe", "food", "eatery", "diner"),
        "hotel" to setOf("hotel", "stay", "resort", "guest house", "hostel"),
        "hospital" to setOf("hospital", "clinic", "doctor", "emergency"),
        "repair" to setOf("repair", "garage", "mechanic", "tyre", "service"),
        "fuel" to setOf("fuel", "petrol", "diesel", "pump"),
        "tourist" to setOf("tourist", "attraction", "museum", "palace", "temple", "fort", "viewpoint"),
        "rest_stop" to setOf("rest stop", "break", "halt", "washroom", "rest area"),
        "scenic" to setOf("scenic", "viewpoint", "sunrise", "sunset", "lake", "waterfall"),
    )

    private val baseAliasGroups = listOf(
        listOf("bengaluru", "bangalore"),
        listOf("mysuru", "mysore"),
        listOf("varanasi", "banaras", "benares"),
        listOf("thiruvananthapuram", "trivandrum"),
        listOf("kochi", "cochin"),
        listOf("mumbai", "bombay"),
        listOf("kolkata", "calcutta"),
        listOf("chennai", "madras"),
        listOf("prayagraj", "allahabad"),
        listOf("pune", "poona"),
        listOf("vadodara", "baroda"),
        listOf("thrissur", "trichur"),
        listOf("alappuzha", "alleppey"),
        listOf("tiruchirappalli", "trichy"),
        listOf("thoothukudi", "tuticorin"),
        listOf("kanniyakumari", "kanyakumari"),
        listOf("odisha", "orissa"),
        listOf("uttarakhand", "uttaranchal"),
    )

    @Volatile private var interestSynonyms: Map<String, Set<String>> = baseInterestSynonyms
    @Volatile private var categorySynonyms: Map<String, Set<String>> = baseCategorySynonyms
    @Volatile private var aliasGroups: List<List<String>> = baseAliasGroups
    @Volatile private var aliasLookup: Map<String, Set<String>> = buildAliasLookup(baseAliasGroups)

    fun installSynonymConfig(jsonText: String) {
        if (jsonText.isBlank()) return
        synchronized(configLock) {
            val parsed = runCatching { JSONObject(jsonText) }.getOrNull() ?: return
            val mergedInterest = mergeSynonymMap(interestSynonyms, parseSynonymMap(parsed.optJSONObject("interest_synonyms")))
            val mergedCategory = mergeSynonymMap(categorySynonyms, parseSynonymMap(parsed.optJSONObject("category_synonyms")))
            val extraAliasGroups = parseAliasGroups(parsed.optJSONArray("alias_groups"))
            interestSynonyms = mergedInterest
            categorySynonyms = mergedCategory
            aliasGroups = (aliasGroups + extraAliasGroups).distinctBy { group -> group.joinToString("|") }
            aliasLookup = buildAliasLookup(aliasGroups)
        }
    }

    fun fromTripContext(
        source: String,
        destination: String,
        viaCities: List<String>,
        interests: List<String>,
        startDate: LocalDate,
        durationDays: Int,
        pace: String,
        dayStopTexts: List<String> = emptyList(),
        transportHint: String? = null,
    ): QuerySpec {
        val normalizedSource = normalizePhrase(source)
        val normalizedDestination = normalizePhrase(destination)
        val geoInputs = listOf(source, destination) + viaCities + interests + dayStopTexts
        val stateHints = geoInputs.mapNotNull { parseStateHint(it) }.distinct()
        val nearHints = geoInputs.mapNotNull { parseNearHint(it) }
        val cityHints = buildList {
            add(normalizedSource)
            add(normalizedDestination)
            viaCities.mapTo(this) { normalizePhrase(it) }
            nearHints.mapTo(this) { it.city }
        }.filter { it.isNotBlank() }.distinct()
        val rawInterestTerms = interests.flatMap { phraseTokens(it) } + dayStopTexts.flatMap { phraseTokens(it) }
        val normalizedInterests = normalizeInterests(interests + dayStopTexts)
        val categoryHints = normalizeCategories(interests + dayStopTexts)
        val transportPreference = inferTransportPreference(transportHint, rawInterestTerms, viaCities)
        val intent = classifyIntent(
            viaCities = viaCities,
            dayStopTexts = dayStopTexts,
            interests = interests,
            durationDays = durationDays,
        )
        val radiusKm = nearHints.mapNotNull { it.radiusKm }.firstOrNull()
            ?: geoInputs.firstNotNullOfOrNull { parseRadiusKm(it) }
        val budgetTier = inferBudgetTier(interests + dayStopTexts)
        val openToday = geoInputs.any { value -> normalizePhrase(value).contains("open today") }
        val openNow = geoInputs.any { value -> normalizePhrase(value).contains("open now") || normalizePhrase(value).contains("now open") }
        val withKids = normalizedInterests.contains("kids")
        val mealIntent = inferMealIntent(interests + dayStopTexts)
        val tripPhase = inferTripPhase(intent, durationDays)
        val canonicalTerms = linkedSetOf<String>().apply {
            cityHints.flatMapTo(this) { expandTerms(listOf(it)) }
            stateHints.flatMapTo(this) { expandTerms(listOf(it)) }
            rawInterestTerms.flatMapTo(this) { expandTerms(listOf(it)) }
            add(startDate.month.name.lowercase(Locale.US))
            add(pace.trim().lowercase(Locale.US))
            if (durationDays <= 1) add("day trip")
            if (viaCities.isNotEmpty()) add("multi city")
            budgetTier?.let { add(it) }
            transportPreference?.let { add(it) }
            if (openToday) add("open today")
            if (openNow) add("open now")
            if (withKids) add("kids")
            if (mealIntent != MealIntent.Any) add(mealIntent.name.lowercase(Locale.US))
            add(tripPhase.name.lowercase(Locale.US))
        }
        val expandedTerms = linkedSetOf<String>().apply {
            canonicalTerms.flatMapTo(this) { expandTerms(listOf(it)) }
            normalizedInterests.flatMapTo(this) { expandTerms(listOf(it)) }
            categoryHints.flatMapTo(this) { expandTerms(listOf(it)) }
            stateHints.flatMapTo(this) { expandTerms(listOf(it)) }
        }
        val complexityScore = buildComplexityScore(
            viaCities = viaCities,
            transportPreference = transportPreference,
            durationDays = durationDays,
            interests = normalizedInterests,
            categoryHints = categoryHints,
            budgetTier = budgetTier,
            withKids = withKids,
        )
        return QuerySpec(
            intent = intent,
            sourceCity = normalizedSource,
            destinationCity = normalizedDestination,
            viaCities = viaCities.map { normalizePhrase(it) }.filter { it.isNotBlank() },
            cityHints = cityHints,
            stateHints = stateHints,
            radiusKm = radiusKm ?: when (intent) {
                QueryIntent.RouteStops -> 12
                QueryIntent.DayPlan -> 25
                else -> null
            },
            durationDays = durationDays.coerceAtLeast(1),
            pace = pace.trim().lowercase(Locale.US),
            interests = normalizedInterests,
            categoryHints = categoryHints,
            transportPreference = transportPreference,
            budgetTier = budgetTier,
            openToday = openToday,
            openNow = openNow,
            withKids = withKids,
            mealIntent = mealIntent,
            tripPhase = tripPhase,
            canonicalTerms = canonicalTerms,
            expandedTerms = expandedTerms,
            complexityScore = complexityScore,
        )
    }

    fun expandTerms(terms: Iterable<String>): Set<String> {
        val out = linkedSetOf<String>()
        terms.forEach { term ->
            val normalized = normalizePhrase(term)
            if (normalized.isBlank()) return@forEach
            out += normalized
            aliasLookup[normalized]?.forEach { out += it }
            phraseTokens(normalized).forEach { token ->
                out += token
                aliasLookup[token]?.forEach { out += it }
            }
        }
        return out
    }

    fun phoneticKey(raw: String): String {
        val token = normalizePhrase(raw).replace(" ", "")
        if (token.isBlank()) return ""
        val first = token.first()
        val mapped = buildString {
            append(first)
            token.drop(1).forEach { ch ->
                val code = when (ch) {
                    'b', 'f', 'p', 'v' -> '1'
                    'c', 'g', 'j', 'k', 'q', 's', 'x', 'z' -> '2'
                    'd', 't' -> '3'
                    'l' -> '4'
                    'm', 'n' -> '5'
                    'r' -> '6'
                    else -> '0'
                }
                if (code != '0') append(code)
            }
        }
        return mapped.take(6)
    }

    private fun buildAliasLookup(): Map<String, Set<String>> {
        return buildAliasLookup(aliasGroups)
    }

    private fun buildAliasLookup(groups: List<List<String>>): Map<String, Set<String>> {
        val out = linkedMapOf<String, MutableSet<String>>()
        groups.forEach { group ->
            val normalized = group.map { normalizePhrase(it) }.filter { it.isNotBlank() }
            normalized.forEach { value ->
                val peers = normalized.filterNot { it == value }.toMutableSet()
                peers.addAll(normalized.flatMap { phraseTokens(it) })
                out.getOrPut(value) { linkedSetOf() }.addAll(peers)
            }
        }
        return out
    }

    private fun normalizeInterests(values: List<String>): Set<String> =
        buildSet {
            values.flatMap { phraseTokens(it) }.forEach { token ->
                interestSynonyms.forEach { (key, variants) ->
                    if (token == key || variants.contains(token)) add(key)
                }
            }
        }

    private fun normalizeCategories(values: List<String>): Set<String> =
        buildSet {
            values.flatMap { phraseTokens(it) }.forEach { token ->
                categorySynonyms.forEach { (key, variants) ->
                    if (token == key || variants.contains(token)) add(key)
                }
            }
        }

    private fun classifyIntent(
        viaCities: List<String>,
        dayStopTexts: List<String>,
        interests: List<String>,
        durationDays: Int,
    ): QueryIntent {
        if (dayStopTexts.size >= 2) return QueryIntent.DayPlan
        if (viaCities.isNotEmpty()) return QueryIntent.RouteStops
        if (durationDays <= 1 && interests.isNotEmpty()) return QueryIntent.FindPlaces
        if (interests.size >= 2) return QueryIntent.FindPlaces
        return QueryIntent.Itinerary
    }

    private fun inferMealIntent(values: List<String>): MealIntent {
        val normalized = values.joinToString(" ") { normalizePhrase(it) }
        return when {
            listOf("breakfast", "brunch", "tiffin", "idli", "dosa").any { normalized.contains(it) } -> MealIntent.Breakfast
            listOf("lunch", "thali", "meal", "meals").any { normalized.contains(it) } -> MealIntent.Lunch
            listOf("dinner", "supper").any { normalized.contains(it) } -> MealIntent.Dinner
            listOf("snack", "snacks", "tea", "coffee").any { normalized.contains(it) } -> MealIntent.Snack
            else -> MealIntent.Any
        }
    }

    private fun inferTripPhase(intent: QueryIntent, durationDays: Int): TripPhase =
        when (intent) {
            QueryIntent.RouteStops -> TripPhase.EN_ROUTE
            QueryIntent.DayPlan -> if (durationDays <= 1) TripPhase.LOCAL_EXPLORATION else TripPhase.ARRIVED_DESTINATION
            QueryIntent.FindPlaces -> TripPhase.LOCAL_EXPLORATION
            QueryIntent.Itinerary -> TripPhase.PRE_DEPARTURE
        }

    private fun inferTransportPreference(
        explicitHint: String?,
        rawTerms: List<String>,
        viaCities: List<String>,
    ): String? {
        val hint = explicitHint?.trim()?.lowercase(Locale.US)
        if (!hint.isNullOrBlank()) return hint
        return when {
            rawTerms.any { it.contains("train") || it.contains("rail") } -> "train"
            rawTerms.any { it.contains("bus") } -> "bus"
            rawTerms.any { it.contains("flight") || it.contains("airport") || it.contains("fly") } -> "flight"
            viaCities.isNotEmpty() -> "car"
            else -> null
        }
    }

    private fun buildComplexityScore(
        viaCities: List<String>,
        transportPreference: String?,
        durationDays: Int,
        interests: Set<String>,
        categoryHints: Set<String>,
        budgetTier: String?,
        withKids: Boolean,
    ): Int {
        var score = 0
        if (viaCities.size >= 2) score += 2
        if (durationDays >= 6) score += 1
        if (transportPreference != null && transportPreference != "car") score += 1
        if (interests.size >= 3) score += 1
        if (categoryHints.size >= 3) score += 1
        if (budgetTier != null) score += 1
        if (withKids) score += 1
        return score
    }

    private fun parseStateHint(value: String): String? {
        val raw = value.substringAfter(',', "").trim()
        return normalizePhrase(raw).ifBlank { null }
    }

    private data class NearHint(
        val city: String,
        val radiusKm: Int?,
    )

    private fun parseNearHint(value: String): NearHint? {
        val normalized = normalizePhrase(value)
        if (!normalized.contains("near ")) return null
        val city = normalized.substringAfter("near ").substringBefore(" within ").substringBefore(" around ").trim()
        if (city.isBlank()) return null
        return NearHint(city = city, radiusKm = parseRadiusKm(value))
    }

    private fun parseRadiusKm(value: String): Int? =
        radiusRegex.find(normalizePhrase(value))?.groupValues?.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 200)

    private fun inferBudgetTier(values: List<String>): String? {
        val normalized = values.joinToString(" ") { normalizePhrase(it) }
        return when {
            listOf("budget", "cheap", "economy", "value").any { normalized.contains(it) } -> "budget"
            listOf("luxury", "premium", "upscale", "five star").any { normalized.contains(it) } -> "luxury"
            listOf("midrange", "mid range", "standard").any { normalized.contains(it) } -> "midrange"
            else -> null
        }
    }

    private fun parseSynonymMap(obj: JSONObject?): Map<String, Set<String>> {
        if (obj == null) return emptyMap()
        val out = linkedMapOf<String, Set<String>>()
        obj.keys().forEach { key ->
            val values = jsonArrayToStrings(obj.optJSONArray(key))
            if (values.isNotEmpty()) {
                out[normalizePhrase(key)] = values.map { normalizePhrase(it) }.filter { it.isNotBlank() }.toSet()
            }
        }
        return out
    }

    private fun parseAliasGroups(arr: JSONArray?): List<List<String>> {
        if (arr == null || arr.length() == 0) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val row = arr.optJSONArray(i) ?: continue
                val group = jsonArrayToStrings(row).map { normalizePhrase(it) }.filter { it.isNotBlank() }.distinct()
                if (group.size >= 2) add(group)
            }
        }
    }

    private fun jsonArrayToStrings(arr: JSONArray?): List<String> {
        if (arr == null || arr.length() == 0) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val value = arr.optString(i).trim()
                if (value.isNotBlank()) add(value)
            }
        }
    }

    private fun mergeSynonymMap(
        base: Map<String, Set<String>>,
        extra: Map<String, Set<String>>,
    ): Map<String, Set<String>> {
        if (extra.isEmpty()) return base
        val out = linkedMapOf<String, MutableSet<String>>()
        base.forEach { (key, values) -> out[key] = values.toMutableSet() }
        extra.forEach { (key, values) ->
            out.getOrPut(key) { linkedSetOf() }.addAll(values)
        }
        return out.mapValues { it.value.toSet() }
    }

    private fun phraseTokens(value: String): List<String> =
        tokenRegex.findAll(normalizePhrase(value))
            .map { it.value }
            .filter { it.length >= 3 }
            .toList()

    private fun normalizePhrase(value: String): String =
        value.trim()
            .lowercase(Locale.US)
            .replace(normalizeRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()
}
