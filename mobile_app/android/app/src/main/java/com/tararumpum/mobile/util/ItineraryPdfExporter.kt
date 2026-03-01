package com.tararumpum.mobile.util

import android.content.ContentValues
import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.tararumpum.mobile.model.DayPlan
import com.tararumpum.mobile.model.ItineraryPlan
import com.tararumpum.mobile.model.PoiPoint
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class PdfExportResult(
    val uri: Uri,
    val locationLabel: String,
)

data class ShareablePdf(
    val uri: Uri,
    val fileName: String,
)

object ItineraryPdfExporter {
    private const val pageWidth = 595
    private const val pageHeight = 842
    private const val margin = 36f

    fun exportToDownloads(context: Context, plan: ItineraryPlan): PdfExportResult {
        val fileName = defaultFileName(plan)
        val bytes = createPdfBytes(plan)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/TaraRumPum")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Unable to create Downloads entry for PDF.")
            resolver.openOutputStream(uri)?.use { stream ->
                stream.write(bytes)
            } ?: throw IllegalStateException("Unable to write itinerary PDF.")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return PdfExportResult(uri = uri, locationLabel = "Downloads/TaraRumPum/$fileName")
        }

        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
        val outDir = File(base, "TaraRumPum").apply { mkdirs() }
        val outFile = File(outDir, fileName)
        outFile.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        return PdfExportResult(uri = uri, locationLabel = outFile.absolutePath)
    }

    fun exportToShareCache(context: Context, plan: ItineraryPlan): ShareablePdf {
        val bytes = createPdfBytes(plan)
        val fileName = defaultFileName(plan)
        val outDir = File(context.cacheDir, "shared").apply { mkdirs() }
        val outFile = File(outDir, fileName)
        outFile.writeBytes(bytes)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        return ShareablePdf(uri = uri, fileName = fileName)
    }

    private fun defaultFileName(plan: ItineraryPlan): String {
        val source = sanitizeFilePart(plan.source.name)
        val destination = sanitizeFilePart(plan.destination.name)
        val stamp = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm", Locale.US).format(LocalDateTime.now())
        return "itinerary_${source}_to_${destination}_$stamp.pdf"
    }

    private fun sanitizeFilePart(value: String): String {
        val cleaned = value.lowercase(Locale.US).replace(Regex("[^a-z0-9]+"), "_").trim('_')
        return cleaned.ifBlank { "trip" }.take(28)
    }

    private fun createPdfBytes(plan: ItineraryPlan): ByteArray {
        val doc = PdfDocument()
        val writer = PdfWriter(doc)

        writer.title("TaraRumPum Travel Itinerary")
        writer.line("Route: ${plan.summary.routeOverview}")
        writer.line("Generated: ${DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US).format(LocalDateTime.now())}")
        writer.divider()

        writer.section("Trip Summary")
        writer.bullet("Distance: ${plan.summary.distanceKm} km")
        writer.bullet("Road time: ${plan.summary.roadTimeHr} hr")
        writer.bullet("Selected days: ${plan.summary.selectedTripDays}")
        writer.bullet("Recommended days: ${plan.summary.recommendedTripDays}")
        writer.bullet("Transport suggestion: ${plan.summary.bestTransportMode}")
        writer.bullet("Recommended start: ${plan.summary.recommendedStartTime}")
        writer.bullet("Avoid driving after: ${plan.summary.avoidNightDrivingAfter}")
        writer.bullet(plan.summary.dayFitMessage)

        writer.section("User Day Plan")
        plan.userDayPlan.forEach { day ->
            writeDay(writer, day)
        }

        writer.section("Recommended Day Plan")
        plan.recommendedDayPlan.forEach { day ->
            writeDay(writer, day)
        }

        writer.section("Travel Segments")
        plan.travelSegments.forEach { segment ->
            writer.subHeading("${segment.fromCity} -> ${segment.toCity}")
            writer.bullet("Distance: ${segment.distanceKm} km | Road: ${segment.roadDurationText}")
            writer.bullet("Optimal mode: ${segment.optimalMode}")
            segment.options.take(4).forEach { option ->
                writer.line(
                    "- ${option.mode}: ${option.durationText} | ${option.pickupPoint} -> ${option.dropPoint}",
                    indent = 16f,
                )
            }
        }

        writer.section("Service Stops (Top Picks)")
        writePoiSection(writer, "Restaurants", plan.restaurants)
        writePoiSection(writer, "Hospitals", plan.hospitals)
        writePoiSection(writer, "Repair Shops", plan.repairShops)
        writePoiSection(writer, "Fuel Stations", plan.fuelStations)
        writePoiSection(writer, "Hotels", plan.hotels)

        if (plan.ragInsights.isNotEmpty()) {
            writer.section("Route Insights")
            plan.ragInsights.forEach { insight ->
                writer.subHeading(insight.title)
                writer.line(insight.content)
                writer.line("Source: ${insight.source}", indent = 10f)
            }
        }

        writer.divider()
        writer.line("Copyright © Arav Mathur | Email: strikekapil@gmail.com")

        writer.finish()
        ByteArrayOutputStream().use { out ->
            doc.writeTo(out)
            doc.close()
            return out.toByteArray()
        }
    }

    private fun writeDay(writer: PdfWriter, day: DayPlan) {
        writer.subHeading("Day ${day.day} - ${day.baseCity}")
        if (day.agendaEvents.isNotEmpty()) {
            day.agendaEvents.forEach { event ->
                writer.bullet("${event.startTime24} ${event.title}${if (event.detail.isNotBlank()) " | ${event.detail}" else ""}")
            }
        } else {
            writer.bullet("Morning: ${day.morning.joinToString(", ")}")
            writer.bullet("Afternoon: ${day.afternoon.joinToString(", ")}")
            writer.bullet("Evening: ${day.evening.joinToString(", ")}")
        }
        day.notes.forEach { writer.line("- Note: $it", indent = 14f) }
    }

    private fun writePoiSection(writer: PdfWriter, title: String, points: List<PoiPoint>) {
        writer.subHeading(title)
        if (points.isEmpty()) {
            writer.line("No entries available.")
            return
        }
        points.take(5).forEach { poi ->
            writer.bullet("${poi.name} | ${poi.area} | ${poi.category}")
        }
    }

    private class PdfWriter(private val doc: PdfDocument) {
        private val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val subHeadingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = 1f
        }

        private var pageNo = 0
        private var page: PdfDocument.Page? = null
        private var y = margin

        fun finish() {
            page?.let { doc.finishPage(it) }
            page = null
        }

        fun title(text: String) {
            writeText(text, titlePaint, 0f, topGap = 0f, bottomGap = 8f)
        }

        fun section(text: String) {
            writeText(text, sectionPaint, 0f, topGap = 10f, bottomGap = 6f)
        }

        fun subHeading(text: String) {
            writeText(text, subHeadingPaint, 0f, topGap = 8f, bottomGap = 4f)
        }

        fun bullet(text: String) {
            line("• $text", indent = 0f)
        }

        fun line(text: String, indent: Float = 0f) {
            writeText(text, bodyPaint, indent, topGap = 0f, bottomGap = 2f)
        }

        fun divider() {
            ensurePage()
            val canvas = page!!.canvas
            ensureSpace(lineHeight(bodyPaint) + 4f)
            canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
            y += 8f
        }

        private fun writeText(
            text: String,
            paint: Paint,
            indent: Float,
            topGap: Float,
            bottomGap: Float,
        ) {
            ensurePage()
            y += topGap
            val maxWidth = pageWidth - margin * 2 - indent
            val lines = wrapText(text, paint, maxWidth)
            ensureSpace(lines.size * lineHeight(paint) + bottomGap)
            val canvas = page!!.canvas
            val lineHeight = lineHeight(paint)
            for (line in lines) {
                canvas.drawText(line, margin + indent, y, paint)
                y += lineHeight
            }
            y += bottomGap
        }

        private fun ensurePage() {
            if (page != null) {
                return
            }
            openNewPage()
        }

        private fun ensureSpace(requiredHeight: Float) {
            if (page == null) {
                openNewPage()
                return
            }
            if (y + requiredHeight <= pageHeight - margin) {
                return
            }
            openNewPage()
        }

        private fun openNewPage() {
            page?.let { doc.finishPage(it) }
            pageNo += 1
            val info = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNo).create()
            page = doc.startPage(info)
            y = margin
        }

        private fun lineHeight(paint: Paint): Float {
            val metrics = paint.fontMetrics
            return (metrics.descent - metrics.ascent) + 3f
        }

        private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
            val compact = text.trim().replace(Regex("\\s+"), " ")
            if (compact.isEmpty()) {
                return listOf("")
            }
            val words = compact.split(" ")
            val out = mutableListOf<String>()
            var current = ""
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                if (paint.measureText(candidate) <= maxWidth) {
                    current = candidate
                } else {
                    if (current.isNotEmpty()) {
                        out += current
                    }
                    current = if (paint.measureText(word) <= maxWidth) {
                        word
                    } else {
                        // Fallback for very long token
                        splitLongWord(word, paint, maxWidth).also { pieces ->
                            if (pieces.size > 1) {
                                out += pieces.dropLast(1)
                            }
                        }.last()
                    }
                }
            }
            if (current.isNotEmpty()) {
                out += current
            }
            return out
        }

        private fun splitLongWord(word: String, paint: Paint, maxWidth: Float): List<String> {
            val chunks = mutableListOf<String>()
            var cursor = 0
            while (cursor < word.length) {
                var end = word.length
                while (end > cursor && paint.measureText(word.substring(cursor, end)) > maxWidth) {
                    end -= 1
                }
                if (end <= cursor) {
                    end = (cursor + 1).coerceAtMost(word.length)
                }
                chunks += word.substring(cursor, end)
                cursor = end
            }
            return chunks
        }
    }
}
