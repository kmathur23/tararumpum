package com.tararumpum.mobile.data.karnataka

import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KarnatakaPackSupportTest {
    @Test
    fun normalizer_handles_aliases() {
        assertTrue(KarnatakaText.normalize("Bengaluru") == KarnatakaText.normalize("bengaluru"))
        assertTrue(KarnatakaText.normalize("Mysore Palace") == "mysore palace")
    }

    @Test
    fun boundary_asset_has_polygon() {
        val file = File("src/main/assets/karnataka/karnataka_boundary.geojson")
        val json = JSONObject(file.readText())
        val coords = json.getJSONObject("geometry").getJSONArray("coordinates")
        assertTrue(coords.length() > 0)
    }

    @Test
    fun alias_asset_contains_karnataka_cities() {
        val file = File("src/main/assets/karnataka/karnataka_aliases.json")
        val arr = JSONArray(file.readText())
        val cities = buildSet {
            for (i in 0 until arr.length()) add(arr.getJSONObject(i).getString("city"))
        }
        assertTrue(cities.contains("Bengaluru"))
        assertTrue(cities.contains("Mysuru"))
        assertTrue(cities.contains("Mangaluru"))
    }

    @Test
    fun geo_cell_changes_with_distance() {
        val a = KarnatakaGeo.geoCell(12.9716, 77.5946)
        val b = KarnatakaGeo.geoCell(15.3173, 75.7139)
        assertFalse(a == b)
    }
}
