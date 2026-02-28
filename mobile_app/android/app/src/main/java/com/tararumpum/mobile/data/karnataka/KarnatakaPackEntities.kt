package com.tararumpum.mobile.data.karnataka

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "karnataka_poi",
    indices = [
        Index(value = ["stable_id"], unique = true),
        Index(value = ["type"]),
        Index(value = ["subtype"]),
        Index(value = ["city"]),
        Index(value = ["district"]),
        Index(value = ["geo_cell"]),
        Index(value = ["last_updated"]),
    ],
)
data class PoiEntity(
    @PrimaryKey(autoGenerate = true)
    val rowId: Long = 0,
    @ColumnInfo(name = "stable_id")
    val stableId: String,
    val name: String,
    val normalizedName: String,
    val type: String,
    val subtype: String?,
    val lat: Double,
    val lon: Double,
    val locality: String?,
    val city: String,
    val district: String?,
    val state: String = "Karnataka",
    val address: String?,
    val tagsCompact: String?,
    val description: String?,
    val openingHours: String?,
    val phone: String?,
    val website: String?,
    val cuisine: String?,
    val priceBand: String?,
    val rating: Double?,
    val source: String,
    val sourceRef: String,
    val license: String,
    @ColumnInfo(name = "last_updated")
    val lastUpdated: Long,
    val popularityScore: Double,
    @ColumnInfo(name = "geo_cell")
    val geoCell: String,
)

data class PoiFtsRow(
    val poiId: String,
    val name: String,
    val subtype: String?,
    val city: String,
    val district: String?,
    val tagsKeywords: String?,
    val description: String?,
)

@Entity(
    tableName = "karnataka_poi_alias",
    indices = [Index(value = ["alias"]), Index(value = ["poi_id"])],
)
data class PoiAliasEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "poi_id")
    val poiId: String,
    val alias: String,
    val normalizedAlias: String,
)

@Entity(tableName = "karnataka_pack_metadata")
data class PackMetadataEntity(
    @PrimaryKey
    val packVersion: String,
    val installedAt: Long,
    val sourceUrl: String?,
    val checksumSha256: String,
    val licenseSummary: String,
    val poiCount: Int,
    val format: String,
    val manifestJson: String,
)

@Entity(tableName = "karnataka_pack_checkpoint")
data class BuilderCheckpointEntity(
    @PrimaryKey
    val checkpointKey: String,
    val workerName: String,
    val stage: String,
    val chunkKey: String,
    val status: String,
    val attempts: Int,
    val cursor: String?,
    val updatedAt: Long,
    val lastError: String?,
)

@Entity(tableName = "karnataka_pack_stats")
data class PackBuildStatsEntity(
    @PrimaryKey
    val buildId: String,
    val startedAt: Long,
    val finishedAt: Long?,
    val totalCollected: Int,
    val totalInserted: Int,
    val totalMerged: Int,
    val totalRejectedOutsideBoundary: Int,
    val manifestJson: String,
)
