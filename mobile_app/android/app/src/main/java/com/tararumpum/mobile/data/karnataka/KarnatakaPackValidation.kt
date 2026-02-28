package com.tararumpum.mobile.data.karnataka

internal class KarnatakaPackValidator(
    private val db: KarnatakaPackDatabase,
    private val boundary: KarnatakaBoundary,
) {
    suspend fun validate(): ValidationStats {
        val rows = db.poiDao().all()
        return ValidationStats(
            totalPois = rows.size,
            outsideBoundary = rows.count { !boundary.contains(it.lat, it.lon) },
            mergedPois = 0,
            cityCounts = db.poiDao().countsByCity().map { (it.name ?: "Unknown") to it.count },
            districtCounts = db.poiDao().countsByDistrict().map { (it.name ?: "Unknown") to it.count },
        )
    }
}

suspend fun KarnatakaPackRepository.validateDetailed(context: android.content.Context): ValidationStats {
    val validator = KarnatakaPackValidator(
        db = KarnatakaPackDatabase.get(context.applicationContext),
        boundary = KarnatakaBoundary.fromAsset(context.applicationContext),
    )
    return validator.validate()
}
