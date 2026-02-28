package com.tararumpum.mobile.data.karnataka

import android.content.Context
import org.json.JSONArray

data class KarnatakaAliasEntry(
    val city: String,
    val district: String,
    val aliases: List<String>,
)

class KarnatakaAliasRegistry private constructor(private val entries: List<KarnatakaAliasEntry>) {
    private val cityToEntry: Map<String, KarnatakaAliasEntry> = buildMap {
        this@KarnatakaAliasRegistry.entries.forEach { entry ->
            put(KarnatakaText.normalize(entry.city), entry)
            entry.aliases.forEach { alias -> put(KarnatakaText.normalize(alias), entry) }
        }
    }

    fun districtFor(cityOrLocality: String): String? = cityToEntry[KarnatakaText.normalize(cityOrLocality)]?.district

    fun aliasesFor(cityOrLocality: String): List<String> = cityToEntry[KarnatakaText.normalize(cityOrLocality)]?.aliases ?: emptyList()

    companion object {
        fun fromAsset(context: Context, assetName: String = "karnataka/karnataka_aliases.json"): KarnatakaAliasRegistry {
            val text = context.assets.open(assetName).bufferedReader().use { it.readText() }
            val arr = JSONArray(text)
            val entries = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val aliasesJson = obj.optJSONArray("aliases") ?: JSONArray()
                    val aliases = buildList {
                        for (j in 0 until aliasesJson.length()) add(aliasesJson.getString(j))
                    }
                    add(
                        KarnatakaAliasEntry(
                            city = obj.getString("city"),
                            district = obj.optString("district", obj.getString("city")),
                            aliases = aliases,
                        ),
                    )
                }
            }
            return KarnatakaAliasRegistry(entries)
        }
    }
}
