package com.tararumpum.mobile.data.karnataka

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.tararumpum.mobile.BuildConfig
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

    suspend fun validate(): ValidationStats = KarnatakaPackBuilder(
        context = appContext,
        db = db,
        overpassEndpoints = BuildConfig.OVERPASS_ENDPOINTS.split(',').map { it.trim() }.filter { it.isNotBlank() },
    ).validateCurrent()

    fun scheduleBackgroundRefresh() {
        val request = OneTimeWorkRequestBuilder<KarnatakaPackBuildWorker>().build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            "karnataka-pack-refresh",
            ExistingWorkPolicy.KEEP,
            request,
        )
    }
}
