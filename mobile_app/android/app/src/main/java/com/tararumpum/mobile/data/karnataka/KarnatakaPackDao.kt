package com.tararumpum.mobile.data.karnataka

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.sqlite.db.SupportSQLiteQuery

@Dao
interface PoiDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<PoiEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAliases(items: List<PoiAliasEntity>)

    @Query("DELETE FROM karnataka_poi")
    suspend fun clearPoi()

    @Query("DELETE FROM karnataka_poi_alias")
    suspend fun clearAliases()

    @Query("DELETE FROM karnataka_poi WHERE stable_id IN (:poiIds)")
    suspend fun deletePoiByIds(poiIds: List<String>)

    @Query("DELETE FROM karnataka_poi_alias WHERE poi_id IN (:poiIds)")
    suspend fun deleteAliasesByPoiIds(poiIds: List<String>)

    @Query("SELECT COUNT(*) FROM karnataka_poi")
    suspend fun count(): Int

    @Query("SELECT * FROM karnataka_poi LIMIT :limit")
    suspend fun all(limit: Int = 200_000): List<PoiEntity>

    @Query("SELECT * FROM karnataka_poi WHERE stable_id = :stableId LIMIT 1")
    suspend fun findByStableId(stableId: String): PoiEntity?

    @Query(
        "SELECT * FROM karnataka_poi WHERE normalizedName = :normalizedName " +
            "AND (:district IS NULL OR district = :district) " +
            "LIMIT :limit",
    )
    suspend fun findByNormalizedName(
        normalizedName: String,
        district: String?,
        limit: Int = 5,
    ): List<PoiEntity>

    @RawQuery
    suspend fun rawSearch(query: SupportSQLiteQuery): List<PoiSearchRow>

    @Query(
        "SELECT * FROM karnataka_poi WHERE geo_cell IN (:geoCells) " +
            "AND (:city IS NULL OR city = :city) " +
            "AND (:district IS NULL OR district = :district) " +
            "AND (:type IS NULL OR type = :type) " +
            "AND (:subtype IS NULL OR subtype = :subtype) " +
            "LIMIT :limit",
    )
    suspend fun nearbyPrefilter(
        geoCells: List<String>,
        city: String?,
        district: String?,
        type: String?,
        subtype: String?,
        limit: Int,
    ): List<PoiEntity>

    @Query("SELECT district AS name, COUNT(*) AS count FROM karnataka_poi GROUP BY district ORDER BY count DESC")
    suspend fun countsByDistrict(): List<NameCountRow>

    @Query("SELECT city AS name, COUNT(*) AS count FROM karnataka_poi GROUP BY city ORDER BY count DESC")
    suspend fun countsByCity(): List<NameCountRow>

}

@Dao
interface PackMetadataDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PackMetadataEntity)

    @Query("SELECT * FROM karnataka_pack_metadata ORDER BY installedAt DESC LIMIT 1")
    suspend fun latest(): PackMetadataEntity?

    @Query("DELETE FROM karnataka_pack_metadata")
    suspend fun clear()
}

@Dao
interface BuilderCheckpointDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: BuilderCheckpointEntity)

    @Query("SELECT * FROM karnataka_pack_checkpoint WHERE checkpointKey = :key LIMIT 1")
    suspend fun find(key: String): BuilderCheckpointEntity?

    @Query("SELECT * FROM karnataka_pack_checkpoint WHERE workerName = :workerName")
    suspend fun forWorker(workerName: String): List<BuilderCheckpointEntity>

    @Query("DELETE FROM karnataka_pack_checkpoint WHERE workerName = :workerName")
    suspend fun clearWorker(workerName: String)
}

@Dao
interface PackBuildStatsDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: PackBuildStatsEntity)

    @Query("SELECT * FROM karnataka_pack_stats ORDER BY startedAt DESC LIMIT 1")
    suspend fun latest(): PackBuildStatsEntity?
}

data class PoiSearchRow(
    val stable_id: String,
    val name: String,
    val normalizedName: String,
    val type: String,
    val subtype: String?,
    val lat: Double,
    val lon: Double,
    val locality: String?,
    val city: String,
    val district: String?,
    val state: String,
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
    val lastUpdated: Long,
    val popularityScore: Double,
    val geoCell: String,
    val ftsRank: Double,
)

data class NameCountRow(
    val name: String?,
    val count: Int,
)
