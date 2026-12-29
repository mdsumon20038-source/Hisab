package com.example.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.local.SaleInvoiceEntity
import com.example.data.local.SaleItemEntity
import com.example.data.local.ShopProfileEntity
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

enum class InvoiceFormat { THERMAL_80MM, A4 }

object InvoiceGenerator {

    private fun renderInvoiceBitmap(
        profile: ShopProfileEntity,
        invoice: SaleInvoiceEntity,
        items: List<SaleItemEntity>,
        format: InvoiceFormat,
        isBn: Boolean,
    ): Bitmap {
        val width = if (format == InvoiceFormat.THERMAL_80MM) 580 else 900
        val estimatedHeight = (if (format == InvoiceFormat.THERMAL_80MM) 480 else 560) + (items.size * 58)
        val bitmap = Bitmap.createBitmap(width, estimatedHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)

        val pad = if (format == InvoiceFormat.THERMAL_80MM) 28f else 52f
        val rightEdge = width - pad

        val teal = Color.parseColor("#0B6E69")
        val dark = Color.parseColor("#0F1F1E")
        val muted = Color.parseColor("#49605E")

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = teal; textSize = if (format == InvoiceFormat.THERMAL_80MM) 28f else 36f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = dark; textSize = if (format == InvoiceFormat.THERMAL_80MM) 20f else 22f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = dark; textSize = if (format == InvoiceFormat.THERMAL_80MM) 21f else 23f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = muted; textSize = if (format == InvoiceFormat.THERMAL_80MM) 17f else 19f
            textAlign = Paint.Align.CENTER
        }
        val rightBold = Paint(boldPaint).apply { textAlign = Paint.Align.RIGHT }
        val rightBody = Paint(bodyPaint).apply { textAlign = Paint.Align.RIGHT }
        val linePaint = Paint().apply { color = Color.parseColor("#CBD5E1"); strokeWidth = 2f }

        var y = 48f
        canvas.drawText(profile.pharmacyName.ifBlank { "Pharmacy Smart Manager" }, width / 2f, y, titlePaint)
        y += 28f
        if (profile.address.isNotBlank()) {
            canvas.drawText(profile.address, width / 2f, y, mutedPaint); y += 22f
        }
        if (profile.mobile.isNotBlank()) {
            canvas.drawText("Mobile: ${profile.mobile}", width / 2f, y, mutedPaint); y += 22f
        }
        y += 6f
        canvas.drawLine(pad, y, rightEdge, y, linePaint); y += 26f

        canvas.drawText(if (isBn) "ক্যাশ মেমো / ইনভয়েস" else "CASH MEMO / INVOICE", width / 2f, y, Paint(boldPaint).apply { textAlign = Paint.Align.CENTER })
        y += 28f
        canvas.drawText("No: ${invoice.invoiceNumber}", pad, y, boldPaint)
        canvas.drawText(FormatUtils.dateTime(invoice.createdAt), rightEdge, y, Paint(mutedPaint).apply { textAlign = Paint.Align.RIGHT })
        y += 24f
        if (invoice.customerName.isNotBlank()) {
            canvas.drawText((if (isBn) "ক্রেতা: " else "Customer: ") + invoice.customerName, pad, y, bodyPaint)
            if (invoice.customerPhone.isNotBlank()) {
                canvas.drawText(invoice.customerPhone, rightEdge, y, rightBody)
            }
            y += 24f
        }
        canvas.drawLine(pad, y, rightEdge, y, linePaint); y += 24f

        // Table Header
        canvas.drawText(if (isBn) "ওষুধ / ব্যাচ" else "Medicine / Batch", pad, y, boldPaint)
        canvas.drawText(if (isBn) "পরিমাণ" else "Qty", width * 0.62f, y, Paint(boldPaint).apply { textAlign = Paint.Align.CENTER })
        canvas.drawText(if (isBn) "মোট" else "Total", rightEdge, y, rightBold)
        y += 14f
        canvas.drawLine(pad, y, rightEdge, y, linePaint); y += 26f

        for (item in items) {
            canvas.drawText(item.medicineName.take(28), pad, y, bodyPaint)
            canvas.drawText("${item.quantity} × ${FormatUtils.money(item.unitPrice)}", width * 0.62f, y, Paint(bodyPaint).apply { textAlign = Paint.Align.CENTER; textSize = 18f })
            canvas.drawText(FormatUtils.money(item.lineTotal), rightEdge, y, rightBold)
            y += 20f
            canvas.drawText("Batch: ${item.batchNumber}  Exp: ${FormatUtils.date(item.expiryDate)}", pad, y, Paint(mutedPaint).apply { textAlign = Paint.Align.LEFT; textSize = 15f })
            y += 30f
        }

        canvas.drawLine(pad, y, rightEdge, y, linePaint); y += 28f
        canvas.drawText(if (isBn) "সাবটোটাল" else "Subtotal", pad, y, bodyPaint)
        canvas.drawText(FormatUtils.money(invoice.subtotal), rightEdge, y, rightBody); y += 24f
        if (invoice.discountAmount > 0.0) {
            canvas.drawText(if (isBn) "ছাড় (Discount)" else "Discount", pad, y, bodyPaint)
            canvas.drawText("-${FormatUtils.money(invoice.discountAmount)}", rightEdge, y, rightBody); y += 24f
        }
        canvas.drawLine(pad, y, rightEdge, y, Paint(linePaint).apply { color = teal; strokeWidth = 3f }); y += 30f
        canvas.drawText(if (isBn) "সর্বমোট (Grand Total)" else "Grand Total", pad, y, Paint(boldPaint).apply { color = teal; textSize = 24f })
        canvas.drawText(FormatUtils.money(invoice.grandTotal), rightEdge, y, Paint(rightBold).apply { color = teal; textSize = 24f }); y += 28f
        canvas.drawText(if (isBn) "পরিশোধিত (Paid)" else "Paid", pad, y, bodyPaint)
        canvas.drawText(FormatUtils.money(invoice.paidAmount), rightEdge, y, rightBody); y += 24f
        canvas.drawText(if (isBn) "বাকি (Due)" else "Due", pad, y, boldPaint)
        canvas.drawText(FormatUtils.money(invoice.dueAmount), rightEdge, y, Paint(rightBold).apply { color = if (invoice.dueAmount > 0) Color.parseColor("#C81E1E") else dark }); y += 24f
        canvas.drawText((if (isBn) "পেমেন্ট: " else "Payment: ") + FormatUtils.paymentMethodLabel(invoice.paymentMethod, isBn), pad, y, bodyPaint)
        y += 36f
        canvas.drawLine(pad, y, rightEdge, y, linePaint); y += 28f
        canvas.drawText(if (isBn) "ধন্যবাদ! আবার আসবেন।" else "Thank you for your purchase!", width / 2f, y, mutedPaint)
        y += 20f
        canvas.drawText("Powered by Pharmacy Smart Manager", width / 2f, y, Paint(mutedPaint).apply { textSize = 14f })

        val cropped = Bitmap.createBitmap(bitmap, 0, 0, width, (y + 32f).toInt().coerceAtMost(bitmap.height))
        if (cropped !== bitmap) bitmap.recycle()
        return cropped
    }

    fun savePngToGallery(
        context: Context,
        profile: ShopProfileEntity,
        invoice: SaleInvoiceEntity,
        items: List<SaleItemEntity>,
        format: InvoiceFormat,
        isBn: Boolean,
    ): Result<String> {
        return try {
            val bitmap = renderInvoiceBitmap(profile, invoice, items, format, isBn)
            try {
                val filename = "${invoice.invoiceNumber}_${format.name}.png"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, filename)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/PharmacyInvoices")
                    }
                    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: return Result.failure(IllegalStateException("Could not create MediaStore image entry."))
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                    }
                    Result.success("Saved to Pictures/PharmacyInvoices/$filename")
                } else {
                    val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "PharmacyInvoices").apply { mkdirs() }
                    val file = File(dir, filename)
                    FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
                    Result.success("Saved to ${file.name}")
                }
            } finally {
                bitmap.recycle()
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun generatePdfFile(
        context: Context,
        profile: ShopProfileEntity,
        invoice: SaleInvoiceEntity,
        items: List<SaleItemEntity>,
        format: InvoiceFormat,
        isBn: Boolean,
    ): File {
        val bitmap = renderInvoiceBitmap(profile, invoice, items, format, isBn)
        val pageWidth = if (format == InvoiceFormat.THERMAL_80MM) 226 else 595
        val pageHeight = ((bitmap.height.toFloat() / bitmap.width.toFloat()) * pageWidth).toInt().coerceAtLeast(320)
        val scaled = Bitmap.createScaledBitmap(bitmap, pageWidth, pageHeight, true)
        val pdf = PdfDocument()
        return try {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
            val page = pdf.startPage(pageInfo)
            page.canvas.drawBitmap(scaled, 0f, 0f, null)
            pdf.finishPage(page)

            val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
            val file = File(dir, "${invoice.invoiceNumber}_${format.name}.pdf")
            FileOutputStream(file).use { pdf.writeTo(it) }
            file
        } finally {
            pdf.close()
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
        }
    }

    fun savePdfToDownloads(
        context: Context,
        profile: ShopProfileEntity,
        invoice: SaleInvoiceEntity,
        items: List<SaleItemEntity>,
        format: InvoiceFormat,
        isBn: Boolean,
    ): Result<String> {
        return try {
            val file = generatePdfFile(context, profile, invoice, items, format, isBn)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, file.name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/PharmacyInvoices")
                }
                val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return Result.failure(IllegalStateException("Could not save PDF to Downloads."))
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(file).use { it.copyTo(out) }
                }
                Result.success("Saved to Downloads/PharmacyInvoices/${file.name}")
            } else {
                Result.success("PDF generated: ${file.name}")
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun shareViaWhatsApp(
        context: Context,
        profile: ShopProfileEntity,
        invoice: SaleInvoiceEntity,
        items: List<SaleItemEntity>,
        format: InvoiceFormat,
        isBn: Boolean,
    ): Result<Unit> {
        return try {
            val file = generatePdfFile(context, profile, invoice, items, format, isBn)
            val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val summary = buildString {
                append("${profile.pharmacyName.ifBlank { "Pharmacy Smart Manager" }}\n")
                append("Invoice: ${invoice.invoiceNumber}\n")
                append("Total: ${FormatUtils.money(invoice.grandTotal)} | Paid: ${FormatUtils.money(invoice.paidAmount)} | Due: ${FormatUtils.money(invoice.dueAmount)}\n")
                append(if (isBn) "ধন্যবাদ!" else "Thank you!")
            }
            val whatsappIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, summary)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                setPackage("com.whatsapp")
            }
            val pm = context.packageManager
            val targetIntent = if (whatsappIntent.resolveActivity(pm) != null) {
                whatsappIntent
            } else {
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_TEXT, summary)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    if (isBn) "ইনভয়েস শেয়ার করুন" else "Share Invoice",
                )
            }
            targetIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(targetIntent)
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun printInvoice(
        context: Context,
        profile: ShopProfileEntity,
        invoice: SaleInvoiceEntity,
        items: List<SaleItemEntity>,
        format: InvoiceFormat,
        isBn: Boolean,
    ): Result<Unit> {
        return try {
            val pdfFile = generatePdfFile(context, profile, invoice, items, format, isBn)
            val printManager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
            val adapter = object : PrintDocumentAdapter() {
                override fun onLayout(
                    oldAttributes: PrintAttributes?,
                    newAttributes: PrintAttributes,
                    cancellationSignal: android.os.CancellationSignal?,
                    callback: LayoutResultCallback,
                    extras: android.os.Bundle?,
                ) {
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onLayoutCancelled(); return
                    }
                    val info = PrintDocumentInfo.Builder("${invoice.invoiceNumber}.pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(1)
                        .build()
                    callback.onLayoutFinished(info, true)
                }

                override fun onWrite(
                    pages: Array<out PageRange>,
                    destination: ParcelFileDescriptor,
                    cancellationSignal: android.os.CancellationSignal?,
                    callback: WriteResultCallback,
                ) {
                    try {
                        FileInputStream(pdfFile).use { input ->
                            FileOutputStream(destination.fileDescriptor).use { output ->
                                input.copyTo(output)
                            }
                        }
                        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    } catch (e: Exception) {
                        callback.onWriteFailed(e.message)
                    }
                }
            }
            printManager.print("Invoice_${invoice.invoiceNumber}", adapter, PrintAttributes.Builder().build())
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
