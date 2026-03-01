package com.tararumpum.mobile.data.region

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegionalPackSupportTest {
    @Test
    fun catalog_contains_next_states() {
        val ids = RegionalStatePackCatalog.specs.map { it.id }.toSet()
        assertTrue(ids.contains(RegionalStatePackId.KARNATAKA))
        assertTrue(ids.contains(RegionalStatePackId.KERALA))
        assertTrue(ids.contains(RegionalStatePackId.MAHARASHTRA))
        assertTrue(ids.contains(RegionalStatePackId.TAMIL_NADU))
    }

    @Test
    fun alias_assets_exist_for_next_states() {
        val root = File("src/main/assets/regions")
        assertTrue(File(root, "kerala_aliases.json").exists())
        assertTrue(File(root, "maharashtra_aliases.json").exists())
        assertTrue(File(root, "tamil_nadu_aliases.json").exists())
    }

    @Test
    fun karnataka_spec_is_active() {
        val spec = RegionalStatePackCatalog.spec(RegionalStatePackId.KARNATAKA)
        assertEquals("Karnataka", spec.stateName)
        assertTrue(spec.available)
    }
}
