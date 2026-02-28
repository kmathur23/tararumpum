package com.tararumpum.mobile.planner

import java.time.LocalDate
import kotlin.system.measureNanoTime
import org.junit.Assert.assertTrue
import org.junit.Test

class RetrievalEvaluationHarnessTest {

    @Test
    fun reportsLatencyRecallAndConstraintSatisfaction() {
        val store = FileRagStore.fromJsonText(sampleDocsJson())
        val cases = listOf(
            EvalCase(
                source = "Bangaluru",
                destination = "Mysore",
                viaCities = listOf("Mandya"),
                interests = listOf("food", "heritage"),
                startDate = LocalDate.parse("2026-02-17"),
                topK = 3,
                expectedTitles = listOf("Bengaluru to Mysuru corridor note", "Mysuru heritage pacing"),
                expectedConstraintHits = listOf("bengaluru", "mysuru", "heritage"),
            ),
            EvalCase(
                source = "Banaras",
                destination = "Banaras",
                viaCities = emptyList(),
                interests = listOf("pilgrimage", "heritage"),
                startDate = LocalDate.parse("2026-11-10"),
                topK = 2,
                expectedTitles = listOf("Varanasi ghat timing"),
                expectedConstraintHits = listOf("varanasi", "heritage"),
            ),
        )

        val report = RetrievalEvaluationHarness.run(store, cases)
        println(
            "Retrieval eval latencyMs=${report.avgLatencyMs} recall@K=${report.recallAtK} " +
                "constraintSatisfaction=${report.constraintSatisfactionRate}",
        )

        assertTrue(report.avgLatencyMs < 20.0)
        assertTrue(report.recallAtK >= 0.75)
        assertTrue(report.constraintSatisfactionRate >= 0.75)
    }

    private fun sampleDocsJson(): String = """
        [
          {
            "id": "r1",
            "city": "Bengaluru",
            "region": "Karnataka",
            "title": "Bengaluru to Mysuru corridor note",
            "content": "Weekend outbound traffic from Bengaluru peaks in late morning; breakfast halts work best early.",
            "tags": ["bengaluru", "mysuru", "food", "route"],
            "source": "curated guide",
            "source_type": "curated-offline",
            "last_updated": "2026-01-05"
          },
          {
            "id": "r2",
            "city": "Mysuru",
            "region": "Karnataka",
            "title": "Mysuru heritage pacing",
            "content": "Split palace and market visits across time windows.",
            "tags": ["mysuru", "heritage", "palace"],
            "source": "curated guide",
            "source_type": "curated-offline",
            "last_updated": "2026-01-03"
          },
          {
            "id": "r3",
            "city": "Varanasi",
            "region": "Uttar Pradesh",
            "title": "Varanasi ghat timing",
            "content": "Arrive before late morning crowds at the ghats for darshan and riverfront walking.",
            "tags": ["varanasi", "heritage", "pilgrimage", "ghat"],
            "source": "curated guide",
            "source_type": "curated-offline",
            "last_updated": "2026-01-02"
          },
          {
            "id": "r4",
            "city": "Bangalore",
            "region": "Karnataka",
            "title": "Bangalore live food update",
            "content": "Late live update from a highway cafe.",
            "tags": ["bangalore", "food"],
            "source": "overpass sync",
            "source_type": "overpass-live",
            "last_updated": "2025-04-01"
          }
        ]
    """.trimIndent()
}

private data class EvalCase(
    val source: String,
    val destination: String,
    val viaCities: List<String>,
    val interests: List<String>,
    val startDate: LocalDate,
    val topK: Int,
    val expectedTitles: List<String>,
    val expectedConstraintHits: List<String>,
)

private object RetrievalEvaluationHarness {
    data class Report(
        val avgLatencyMs: Double,
        val recallAtK: Double,
        val constraintSatisfactionRate: Double,
    )

    fun run(store: FileRagStore, cases: List<EvalCase>): Report {
        var totalLatencyNs = 0L
        var hits = 0
        var expected = 0
        var constraintHits = 0
        var constraintExpected = 0
        cases.forEach { case ->
            var insights: List<com.tararumpum.mobile.model.RagInsight> = emptyList()
            val elapsedNs = measureNanoTime {
                insights = store.retrieve(
                    source = case.source,
                    destination = case.destination,
                    viaCities = case.viaCities,
                    interests = case.interests,
                    startDate = case.startDate,
                    topK = case.topK,
                )
            }
            totalLatencyNs += elapsedNs
            val titles = insights.map { it.title.lowercase() }
            case.expectedTitles.forEach { expectedTitle ->
                expected += 1
                if (titles.any { it.contains(expectedTitle.lowercase()) }) {
                    hits += 1
                }
            }
            val spec = QuerySpecExtractor.fromTripContext(
                source = case.source,
                destination = case.destination,
                viaCities = case.viaCities,
                interests = case.interests,
                startDate = case.startDate,
                durationDays = 2,
                pace = "balanced",
            )
            val normalizedTerms = (spec.expandedTerms + spec.cityHints + spec.interests + spec.categoryHints).map { it.lowercase() }.toSet()
            case.expectedConstraintHits.forEach { token ->
                constraintExpected += 1
                if (normalizedTerms.contains(token.lowercase())) {
                    constraintHits += 1
                }
            }
        }
        return Report(
            avgLatencyMs = (totalLatencyNs / 1_000_000.0) / cases.size.coerceAtLeast(1),
            recallAtK = hits.toDouble() / expected.coerceAtLeast(1).toDouble(),
            constraintSatisfactionRate = constraintHits.toDouble() / constraintExpected.coerceAtLeast(1).toDouble(),
        )
    }
}
