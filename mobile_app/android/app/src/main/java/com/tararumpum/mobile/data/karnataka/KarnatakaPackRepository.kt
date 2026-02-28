package com.tararumpum.mobile.data.karnataka

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.workDataOf
import androidx.work.WorkManager
import com.tararumpum.mobile.BuildConfig
import java.util.concurrent.TimeUnit
import java.io.File

class KarnatakaPackRepository(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val db = KarnatakaPackDatabase.get(appContext)
    private val installer = KarnatakaPackInstaller(appContext)
    private val searchService = PoiSearchService(db)

    suspend fun installBundledBaseline(): PackInstallResult = installer.installBundledBaseline()

    suspend fun installFromManifest(manifestUrl: String): PackInstallResult = installer.installFromManifest(manifestUrl)

    suspend fun installFromBundleDirectory(bundleDir: File): PackInstallResult = installer.installFromBundleDirectory(bundleDir)

    suspend fun search(filters: SearchFilters): SearchResponse = searchService.search(filters)

    suspend fun metadata(): PackMetadataEntity? = searchService.latestMetadata()

    suspend fun latestBuildStats(): PackBuildStatsEntity? = db.packBuildStatsDao().latest()

    suspend fun validate(): ValidationStats = KarnatakaPackBuilder(
        context = appContext,
        db = db,
        overpassEndpoints = BuildConfig.OVERPASS_ENDPOINTS.split(',').map { it.trim() }.filter { it.isNotBlank() },
    ).validateCurrent()

    fun scheduleBackgroundRefresh(forceFull: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<KarnatakaPackBuildWorker>()
            .setInputData(
                workDataOf(
                    "force_full" to forceFull,
                    "overpass_endpoints" to BuildConfig.OVERPASS_ENDPOINTS,
                ),
            )
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            "karnataka-pack-refresh",
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    fun schedulePeriodicRefresh(intervalHours: Long = 24L) {
        val request = PeriodicWorkRequestBuilder<KarnatakaPackBuildWorker>(intervalHours, TimeUnit.HOURS)
            .setInputData(
                workDataOf(
                    "force_full" to false,
                    "overpass_endpoints" to BuildConfig.OVERPASS_ENDPOINTS,
                ),
            )
            .build()
        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            "karnataka-pack-refresh-periodic",
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }
}
