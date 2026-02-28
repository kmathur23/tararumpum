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

data class KarnatakaBenchmarkSummary(
    val caseName: String,
    val p50Ms: Long,
    val p95Ms: Long,
    val avgMs: Long,
    val approxHeapDeltaKb: Long,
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

    suspend fun runProfiledSuite(iterations: Int = 12): List<KarnatakaBenchmarkSummary> {
        val suite = listOf(
            KarnatakaBenchmarkCase("1 day Mysuru heritage + food", SearchFilters(query = "palace museum food", city = "Mysuru", district = "Mysuru", limit = 10)),
            KarnatakaBenchmarkCase("1 day Gokarna beach + sunset", SearchFilters(query = "beach sunset cafe", city = "Gokarna", district = "Uttara Kannada", limit = 10)),
            KarnatakaBenchmarkCase("Bengaluru to Mysuru scenic stops", SearchFilters(query = "fort bird sanctuary food", district = "Mandya", limit = 10)),
            KarnatakaBenchmarkCase("2 days Bengaluru family", SearchFilters(query = "museum park shopping", city = "Bengaluru", limit = 10)),
            KarnatakaBenchmarkCase("3 days Hampi heritage + market", SearchFilters(query = "temple museum market", district = "Vijayanagara", limit = 10)),
        )
        return suite.map { test ->
            val samples = mutableListOf<Long>()
            val runtime = Runtime.getRuntime()
            System.gc()
            val heapBeforeKb = (runtime.totalMemory() - runtime.freeMemory()) / 1024
            repeat(iterations.coerceAtLeast(3)) {
                val started = SystemClock.elapsedRealtime()
                service.search(test.filters)
                samples += (SystemClock.elapsedRealtime() - started)
            }
            System.gc()
            val heapAfterKb = (runtime.totalMemory() - runtime.freeMemory()) / 1024
            val sorted = samples.sorted()
            KarnatakaBenchmarkSummary(
                caseName = test.name,
                p50Ms = percentile(sorted, 0.50),
                p95Ms = percentile(sorted, 0.95),
                avgMs = (samples.average()).toLong(),
                approxHeapDeltaKb = heapAfterKb - heapBeforeKb,
            )
        }
    }

    private fun percentile(samples: List<Long>, q: Double): Long {
        if (samples.isEmpty()) return 0L
        val index = ((samples.lastIndex) * q).toInt().coerceIn(0, samples.lastIndex)
        return samples[index]
    }
}
