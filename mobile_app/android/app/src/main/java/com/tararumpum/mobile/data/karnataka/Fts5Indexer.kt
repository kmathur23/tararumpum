package com.tararumpum.mobile.data.karnataka

import androidx.sqlite.db.SupportSQLiteDatabase

internal object Fts5Indexer {
    fun clear(db: SupportSQLiteDatabase) {
        db.execSQL("DELETE FROM karnataka_poi_fts")
    }

    fun deleteByPoiIds(db: SupportSQLiteDatabase, poiIds: List<String>) {
        if (poiIds.isEmpty()) return
        val placeholders = poiIds.joinToString(",") { "?" }
        db.execSQL("DELETE FROM karnataka_poi_fts WHERE poi_id IN ($placeholders)", poiIds.toTypedArray())
    }

    fun insertAll(db: SupportSQLiteDatabase, rows: List<PoiFtsRow>) {
        if (rows.isEmpty()) return
        val stmt = db.compileStatement(
            "INSERT INTO karnataka_poi_fts(poi_id, name, subtype, city, district, tagsKeywords, description) VALUES (?, ?, ?, ?, ?, ?, ?)",
        )
        rows.forEach { row ->
            stmt.clearBindings()
            stmt.bindString(1, row.poiId)
            stmt.bindString(2, row.name)
            if (row.subtype != null) stmt.bindString(3, row.subtype) else stmt.bindNull(3)
            stmt.bindString(4, row.city)
            if (row.district != null) stmt.bindString(5, row.district) else stmt.bindNull(5)
            if (row.tagsKeywords != null) stmt.bindString(6, row.tagsKeywords) else stmt.bindNull(6)
            if (row.description != null) stmt.bindString(7, row.description) else stmt.bindNull(7)
            stmt.executeInsert()
        }
    }
}
