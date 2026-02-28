package com.tararumpum.mobile.data.karnataka

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KarnatakaPackPublisherTest {
    @Test
    fun publishes_versioned_pack_manifest() {
        val bundleDir = File("../../offline_pack_bundles/state_karnataka").canonicalFile
        val outputDir = File("../../karnataka_pack_dist").canonicalFile
        val artifact = KarnatakaPackPublisher.publishFromBundleDirectory(
            bundleDir = bundleDir,
            outputDir = outputDir,
            version = "karnataka-baseline-v1",
        )
        assertTrue(artifact.dataFile.exists())
        assertTrue(artifact.manifestFile.exists())
        assertTrue(artifact.recordCount > 0)
        val manifest = JSONObject(artifact.manifestFile.readText())
        assertEquals("karnataka-baseline-v1", manifest.getString("version"))
        assertEquals(artifact.dataFile.name, manifest.getString("data_url"))
        assertEquals(artifact.checksumSha256, manifest.getString("checksum_sha256"))
    }
}
