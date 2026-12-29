package com.example.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

data class ReportSectionData(
    val title: String,
    val rows: List<Pair<String, String>>,
)

data class FullReportPayload(
    val filenameBase: String,
    val title: String,
    val subtitle: String,
    val generatedLabel: String,
    val summaryCards: List<Pair<String, String>>,
    val sections: List<ReportSectionData>,
)

object ReportExporter {

    fun exportCsvAndShare(context: Context, filename: String, headers: List<String>, rows: List<List<String>>): Result<String> {
        return try {
            val csv = buildString {
                appendLine(headers.joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" })
                for (row in rows) {
                    appendLine(row.joinToString(",") { "\"${it.replace("\"", "\"\"")}\"" })
                }
            }
            val dir = File(context.cacheDir, "reports").apply { mkdirs() }
            val file = File(dir, filename)
            file.writeText(csv, Charsets.UTF_8)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, filename)
                    put(MediaStore.Downloads.MIME_TYPE, "text/csv")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/PharmacyReports")
                }
                context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)?.let { uri ->
                    context.contentResolver.openOutputStream(uri)?.use { out -> FileInputStream(file).use { it.copyTo(out) } }
                }
            }

            val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/csv"
                    putExtra(Intent.EXTRA_STREAM, shareUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                },
                "Export CSV Report",
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            Result.success("Exported $filename")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportFullReportPng(context: Context, payload: FullReportPayload): Result<String> {
        return try {
            val width = 1080
            val pad = 48f
            val cardGap = 20f
            val cardWidth = (width - (pad * 2f) - cardGap) / 2f
            val cardHeight = 118f
            val summaryRows = (payload.summaryCards.size + 1) / 2

            // Pre-compute dynamic height accurately so nothing ever gets clipped
            var estimatedHeight = 190f // header
            estimatedHeight += 32f + summaryRows * (cardHeight + cardGap)
            payload.sections.forEach { section ->
                if (section.rows.isNotEmpty()) {
                    estimatedHeight += 76f + (section.rows.size * 58f)
                }
            }
            estimatedHeight += 96f // footer
            val totalHeight = estimatedHeight.toInt().coerceIn(720, 6000)

            val bitmap = Bitmap.createBitmap(width, totalHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.parseColor("#F5F9F8"))

            val teal = Color.parseColor("#0B6E69")
            val tealDark = Color.parseColor("#074E4A")
            val ink = Color.parseColor("#0F1F1E")
            val muted = Color.parseColor("#546B69")
            val cardBg = Color.WHITE
            val strokeColor = Color.parseColor("#D5E3E1")
            val altRowBg = Color.parseColor("#EDF4F3")

            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = teal }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = 38f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#DFF4F2"); textSize = 24f
            }
            val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg }
            val cardStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = strokeColor; style = Paint.Style.STROKE; strokeWidth = 2f
            }
            val kpiLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = muted; textSize = 21f }
            val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = tealDark; textSize = 30f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val secTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = tealDark; textSize = 28f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val rowLeftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink; textSize = 23f }
            val rowRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = teal; textSize = 23f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.RIGHT
            }
            val altRowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = altRowBg }
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = muted; textSize = 20f; textAlign = Paint.Align.CENTER
            }

            // Header band
            canvas.drawRect(0f, 0f, width.toFloat(), 170f, headerPaint)
            canvas.drawText(payload.title.take(44), pad, 76f, titlePaint)
            canvas.drawText(payload.subtitle.take(64), pad, 120f, subPaint)
            canvas.drawText(payload.generatedLabel.take(64), pad, 150f, Paint(subPaint).apply { textSize = 19f })

            var y = 204f

            // 2-column summary KPI cards
            payload.summaryCards.forEachIndexed { idx, (label, value) ->
                val col = idx % 2
                val row = idx / 2
                val left = pad + col * (cardWidth + cardGap)
                val top = y + row * (cardHeight + cardGap)
                val rect = RectF(left, top, left + cardWidth, top + cardHeight)
                canvas.drawRoundRect(rect, 18f, 18f, cardPaint)
                canvas.drawRoundRect(rect, 18f, 18f, cardStroke)
                canvas.drawText(label.take(30), left + 22f, top + 44f, kpiLabelPaint)
                canvas.drawText(value.take(24), left + 22f, top + 90f, kpiValuePaint)
            }
            y += summaryRows * (cardHeight + cardGap) + 18f

            // Detailed Sections
            payload.sections.forEach { section ->
                if (section.rows.isNotEmpty() && y < totalHeight - 110f) {
                    canvas.drawText(section.title.take(44), pad, y + 32f, secTitlePaint)
                    y += 48f
                    section.rows.forEachIndexed { rIdx, (leftText, rightText) ->
                        if (y > totalHeight - 88f) return@forEachIndexed
                        val rowRect = RectF(pad, y, width - pad, y + 54f)
                        if (rIdx % 2 == 0) {
                            canvas.drawRoundRect(rowRect, 10f, 10f, altRowPaint)
                        }
                        canvas.drawText(leftText.take(44), pad + 16f, y + 35f, rowLeftPaint)
                        canvas.drawText(rightText.take(22), width - pad - 16f, y + 35f, rowRightPaint)
                        y += 58f
                    }
                    y += 24f
                }
            }

            canvas.drawText(payload.generatedLabel, width / 2f, (y + 32f).coerceAtMost(totalHeight - 24f), footerPaint)
            val croppedHeight = (y + 64f).toInt().coerceIn(500, totalHeight)
            val finalBitmap = if (croppedHeight < totalHeight) {
                Bitmap.createBitmap(bitmap, 0, 0, width, croppedHeight)
            } else bitmap

            val filename = "${payload.filenameBase}.png"
            val dir = File(context.cacheDir, "reports").apply { mkdirs() }
            val file = File(dir, filename)
            FileOutputStream(file).use { out -> finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PharmacyReports")
                }
                context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)?.let { uri ->
                    context.contentResolver.openOutputStream(uri)?.use { out -> FileInputStream(file).use { it.copyTo(out) } }
                }
            }

            if (finalBitmap !== bitmap) finalBitmap.recycle()
            bitmap.recycle()

            val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            context.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, shareUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    "Share PNG Report",
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            Result.success("PNG saved to Gallery: $filename")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportFullReportPdf(context: Context, payload: FullReportPayload): Result<String> {
        val lines = mutableListOf<String>()
        lines.add(payload.subtitle)
        lines.add(payload.generatedLabel)
        lines.add(" ")
        lines.add("SUMMARY")
        payload.summaryCards.forEach { (k, v) -> lines.add("$k: $v") }
        payload.sections.forEach { section ->
            if (section.rows.isNotEmpty()) {
                lines.add(" ")
                lines.add("--- ${section.title} ---")
                section.rows.forEach { (left, right) -> lines.add("$left  |  $right") }
            }
        }
        return exportPdfReport(context, "${payload.filenameBase}.pdf", payload.title, lines, payload.subtitle)
    }

    fun exportPdfReport(
        context: Context,
        filename: String,
        title: String,
        lines: List<String>,
        subtitle: String = "",
    ): Result<String> {
        return try {
            val pdf = PdfDocument()
            val pageW = 595
            val pageH = 842
            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0B6E69") }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE; textSize = 17f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#DFF4F2"); textSize = 10.5f
            }
            val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#074E4A"); textSize = 11.5f; typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F1F1E"); textSize = 10.5f
            }
            val altPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EFF5F4") }
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#546B69"); textSize = 9.5f }

            val linesPerPage = 39
            val chunks = lines.ifEmpty { listOf("No data for selected period.") }.chunked(linesPerPage)
            chunks.forEachIndexed { pageIndex, pageLines ->
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageIndex + 1).create())
                val canvas = page.canvas

                // Styled Header Bar
                canvas.drawRect(0f, 0f, pageW.toFloat(), 76f, headerPaint)
                canvas.drawText(title.take(54), 36f, 34f, titlePaint)
                if (subtitle.isNotBlank()) {
                    canvas.drawText(subtitle.take(78), 36f, 56f, subPaint)
                }

                var y = 104f
                pageLines.forEachIndexed { idx, line ->
                    val isHeading = line == "SUMMARY" || line.startsWith("---")
                    if (isHeading) {
                        canvas.drawText(line.replace("---", "").trim(), 36f, y, headingPaint)
                        y += 18f
                    } else if (line.isBlank()) {
                        y += 8f
                    } else {
                        if (idx % 2 == 0) {
                            canvas.drawRect(32f, y - 12f, pageW - 32f, y + 5f, altPaint)
                        }
                        canvas.drawText(line.take(90), 38f, y, bodyPaint)
                        y += 17f
                    }
                }

                canvas.drawText("Page ${pageIndex + 1} / ${chunks.size}", 36f, pageH - 22f, footerPaint)
                pdf.finishPage(page)
            }
            val dir = File(context.cacheDir, "reports").apply { mkdirs() }
            val file = File(dir, filename)
            FileOutputStream(file).use { pdf.writeTo(it) }
            pdf.close()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, filename)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/PharmacyReports")
                }
                context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)?.let { uri ->
                    context.contentResolver.openOutputStream(uri)?.use { out -> FileInputStream(file).use { it.copyTo(out) } }
                }
            }
            val shareUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            context.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, shareUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    "Share PDF Report",
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            Result.success("PDF saved to Downloads: $filename")
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
