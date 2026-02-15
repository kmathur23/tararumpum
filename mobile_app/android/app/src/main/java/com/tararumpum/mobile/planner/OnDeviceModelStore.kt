package com.tararumpum.mobile.planner

import android.content.Context
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

object OnDeviceModelStore {
    private val http = OkHttpClient.Builder().build()
    private val safeFileNameRegex = Regex("[^a-zA-Z0-9._-]")

    fun modelDirectory(context: Context): File =
        File(context.filesDir, "models").apply {
            if (!exists()) {
                mkdirs()
            }
        }

    fun modelFile(context: Context, fileName: String): File {
        val safeName = sanitizeFileName(fileName)
        return File(modelDirectory(context), safeName)
    }

    fun installedModelPath(context: Context, fileName: String): String? {
        val file = modelFile(context, fileName)
        return if (file.exists() && file.isFile && file.length() > 0L) {
            file.absolutePath
        } else {
            null
        }
    }

    fun installedModelSizeBytes(context: Context, fileName: String): Long {
        val file = modelFile(context, fileName)
        return if (file.exists() && file.isFile) file.length() else 0L
    }

    suspend fun installFromUrl(
        context: Context,
        url: String,
        fileName: String,
        userAgent: String,
    ): File = withContext(Dispatchers.IO) {
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty()) {
            throw IllegalArgumentException("Model URL is required.")
        }
        val target = modelFile(context, fileName)
        if (target.exists() && target.length() > 0L) {
            return@withContext target
        }

        val temp = File(target.parentFile, "${target.name}.download")
        if (temp.exists()) {
            temp.delete()
        }

        val req = Request.Builder()
            .url(cleanUrl)
            .header("User-Agent", userAgent)
            .build()
        http.newCall(req).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("Model download failed: HTTP ${response.code}")
            }
            val body = response.body ?: throw IOException("Empty model response body.")
            temp.outputStream().use { out ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) {
                            break
                        }
                        out.write(buffer, 0, read)
                    }
                    out.flush()
                }
            }
        }

        if (!temp.exists() || temp.length() <= 0L) {
            throw IOException("Downloaded model file is empty.")
        }
        if (target.exists()) {
            target.delete()
        }
        val moved = temp.renameTo(target)
        if (!moved) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        target
    }

    private fun sanitizeFileName(fileName: String): String {
        val cleaned = fileName.trim().replace(safeFileNameRegex, "_")
        return if (cleaned.isBlank()) "offline_model.task" else cleaned
    }
}
