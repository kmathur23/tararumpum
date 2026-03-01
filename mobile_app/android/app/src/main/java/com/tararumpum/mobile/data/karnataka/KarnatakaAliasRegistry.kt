package com.tararumpum.mobile.data.karnataka

import android.content.Context
import com.tararumpum.mobile.data.region.RegionalAliasRegistry
import com.tararumpum.mobile.data.region.RegionalStatePackCatalog
import com.tararumpum.mobile.data.region.RegionalStatePackId

private val KarnatakaAliasSpec = RegionalStatePackCatalog.spec(RegionalStatePackId.KARNATAKA)

class KarnatakaAliasRegistry private constructor(private val delegate: RegionalAliasRegistry) {
    fun districtFor(cityOrLocality: String): String? = delegate.districtFor(cityOrLocality)

    fun aliasesFor(cityOrLocality: String): List<String> = delegate.aliasesFor(cityOrLocality)

    companion object {
        fun fromAsset(context: Context, assetName: String = KarnatakaAliasSpec.aliasAsset): KarnatakaAliasRegistry =
            KarnatakaAliasRegistry(RegionalAliasRegistry.fromAsset(context, assetName))
    }
}
