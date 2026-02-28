package com.tararumpum.mobile.data.karnataka

import android.os.SystemClock

data class KarnatakaBenchmarkCase(
    val name: String,
    val filters: SearchFilters,
)

data class KarnatakaBenchmarkResult(
    val name: String,
    val totalMs: Long,
    val dbMs: Long,
    val rerankMs: Long,
    val resultCount: Int,
)

class KarnatakaSearchBenchmark(
    private val service: PoiSearchService,
) {
    suspend fun runDefaultSuite(): List<KarnatakaBenchmarkResult> {
        val suite = listOf(
            KarnatakaBenchmarkCase("1 day Mysuru heritage + food", SearchFilters(query = "palace museum food", city = "Mysuru", district = "Mysuru", limit = 10)),
            KarnatakaBenchmarkCase("1 day Gokarna beach + sunset", SearchFilters(query = "beach sunset cafe", city = "Gokarna", district = "Uttara Kannada", limit = 10)),
            KarnatakaBenchmarkCase("Bengaluru to Mysuru scenic stops", SearchFilters(query = "fort bird sanctuary food", district = "Mandya", limit = 10)),
            KarnatakaBenchmarkCase("2 days Bengaluru family", SearchFilters(query = "museum park shopping", city = "Bengaluru", limit = 10)),
            KarnatakaBenchmarkCase("3 days Hampi heritage + market", SearchFilters(query = "temple museum market", district = "Vijayanagara", limit = 10)),
        )
        return suite.map { test ->
            val started = SystemClock.elapsedRealtime()
            val response = service.search(test.filters)
            KarnatakaBenchmarkResult(
                name = test.name,
                totalMs = SystemClock.elapsedRealtime() - started,
                dbMs = response.stats.dbMs,
                rerankMs = response.stats.rerankMs,
                resultCount = response.results.size,
            )
        }
    }
}
