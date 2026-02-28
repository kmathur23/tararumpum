package com.tararumpum.mobile.planner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflinePoiIndexTest {

    @Test
    fun loadsNearbyLocalityPackOnDemand() {
        val baseJson = """
            [
              {"id":"base_1","name":"Base Cafe","lat":12.9716,"lon":77.5946,"category":"restaurant","area":"MG Road","city":"Bengaluru","state":"Karnataka"}
            ]
        """.trimIndent()
        val manifestJson = """
            {
              "packs": [
                {
                  "key": "bengaluru_local",
                  "asset": "locality_packs/bengaluru_local.json",
                  "center_lat": 12.9716,
                  "center_lon": 77.5946,
                  "radius_km": 12.0,
                  "cities": ["Bengaluru"],
                  "states": ["Karnataka"],
                  "tags": ["metro"],
                  "priority": 10
                }
              ]
            }
        """.trimIndent()
        val packJson = """
            [
              {"id":"pack_rest_1","name":"Pack Dosa House","lat":12.9720,"lon":77.5950,"category":"restaurant","area":"Brigade Road","city":"Bengaluru","state":"Karnataka"},
              {"id":"pack_rest_2","name":"Pack Coffee Club","lat":12.9730,"lon":77.5960,"category":"restaurant","area":"Church Street","city":"Bengaluru","state":"Karnataka"}
            ]
        """.trimIndent()

        val index = OfflinePoiIndex.fromJsonWithLocalityPacks(
            baseJsonText = baseJson,
            localityManifestText = manifestJson,
            packAssetTexts = mapOf("locality_packs/bengaluru_local.json" to packJson),
        )

        val beforeStats = index.stats()
        val results = index.queryNear(
            lat = 12.9717,
            lon = 77.5947,
            categories = setOf("restaurant"),
            radiusM = 2000,
            limit = 5,
        )
        val afterStats = index.stats()

        assertEquals(0, beforeStats.loadedPacks)
        assertEquals(1, afterStats.loadedPacks)
        assertTrue(results.any { it.name == "Pack Dosa House" })
        assertTrue(results.any { it.name == "Pack Coffee Club" })
    }
}
