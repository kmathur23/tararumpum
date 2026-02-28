package com.tararumpum.mobile.data.karnataka

import android.content.Context
import androidx.room.RoomDatabase.Callback
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PoiEntity::class,
        PoiAliasEntity::class,
        PackMetadataEntity::class,
        BuilderCheckpointEntity::class,
        PackBuildStatsEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class KarnatakaPackDatabase : RoomDatabase() {
    abstract fun poiDao(): PoiDao
    abstract fun packMetadataDao(): PackMetadataDao
    abstract fun builderCheckpointDao(): BuilderCheckpointDao
    abstract fun packBuildStatsDao(): PackBuildStatsDao

    companion object {
        const val DB_NAME: String = "karnataka_pack.db"

        @Volatile
        private var INSTANCE: KarnatakaPackDatabase? = null

        fun get(context: Context): KarnatakaPackDatabase {
            INSTANCE?.let { return it }
            return synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    KarnatakaPackDatabase::class.java,
                    DB_NAME,
                ).addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        createFts5Tables(db)
                    }

                    override fun onOpen(db: SupportSQLiteDatabase) {
                        super.onOpen(db)
                        createFts5Tables(db)
                    }
                }).build().also { INSTANCE = it }
            }
        }

        fun closeInstance() {
            synchronized(this) {
                INSTANCE?.close()
                INSTANCE = null
            }
        }

        private fun createFts5Tables(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE VIRTUAL TABLE IF NOT EXISTS karnataka_poi_fts USING fts5(" +
                    "poi_id UNINDEXED, name, subtype, city, district, tagsKeywords, description, tokenize='unicode61'" +
                    ")",
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_karnataka_alias_normalized ON karnataka_poi_alias(normalizedAlias)")
        }
    }
}
