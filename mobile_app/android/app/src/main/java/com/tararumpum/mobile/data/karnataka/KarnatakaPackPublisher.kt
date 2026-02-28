package com.tararumpum.mobile.data.karnataka

import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.zip.GZIPOutputStream
import org.json.JSONArray
import org.json.JSONObject

data class PublishedPackArtifact(
    val version: String,
    val recordCount: Int,
    val dataFile: File,
    val manifestFile: File,
    val checksumSha256: String,
    val sizeBytes: Long,
)

object KarnatakaPackPublisher {
    fun publishFromBundleDirectory(
        bundleDir: File,
        outputDir: File,
        version: String = "karnataka-prebuilt-${LocalDate.now(ZoneOffset.UTC)}",
    ): PublishedPackArtifact {
        require(bundleDir.exists()) { "Bundle directory missing: ${bundleDir.absolutePath}" }
        outputDir.mkdirs()
        val manifest = JSONObject(File(bundleDir, "index.json").readText())
        val packs = manifest.optJSONArray("packs") ?: JSONArray()
        val seen = linkedSetOf<String>()
        val rows = mutableListOf<JSONObject>()
        for (i in 0 until packs.length()) {
            val pack = packs.optJSONObject(i) ?: continue
            val assetName = pack.optString("asset")
            val assetFile = File(bundleDir, File(assetName).name)
            if (!assetFile.exists()) continue
            val payload = JSONArray(assetFile.readText())
            for (j in 0 until payload.length()) {
                val item = payload.optJSONObject(j) ?: continue
                val dedupeKey = item.optString("id").ifBlank {
                    listOf(
                        KarnatakaText.normalize(item.optString("name")),
                        "%.4f".format(item.optDouble("lat", 0.0)),
                        "%.4f".format(item.optDouble("lon", 0.0)),
                    ).joinToString("|")
                }
                if (seen.add(dedupeKey)) {
                    rows += item
                }
            }
        }

        val dataFile = File(outputDir, "$version.jsonl.gz")
        GZIPOutputStream(FileOutputStream(dataFile)).bufferedWriter().use { writer ->
            rows.forEach { row ->
                writer.append(row.toString())
                writer.newLine()
            }
        }
        val checksum = KarnatakaText.sha256(dataFile.readBytes())
        val manifestJson = JSONObject(
            mapOf(
                "version" to version,
                "format" to "jsonl-gzip",
                "data_url" to dataFile.name,
                "checksum_sha256" to checksum,
                "size_bytes" to dataFile.length(),
                "built_at_epoch_ms" to Instant.now().toEpochMilli(),
                "license_summary" to KarnatakaLicenseSummary,
                "record_count" to rows.size,
                "source_bundle" to bundleDir.name,
            ),
        )
        val manifestFile = File(outputDir, "pack_version.json")
        manifestFile.writeText(manifestJson.toString(2))
        return PublishedPackArtifact(
            version = version,
            recordCount = rows.size,
            dataFile = dataFile,
            manifestFile = manifestFile,
            checksumSha256 = checksum,
            sizeBytes = dataFile.length(),
        )
    }
}
