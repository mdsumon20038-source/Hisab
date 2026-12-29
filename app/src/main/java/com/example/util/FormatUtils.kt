package com.example.util

import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.ceil

object FormatUtils {
    private val bdtFormatter = ThreadLocal.withInitial { DecimalFormat("#,##0.##") }
    private val dateFormat = ThreadLocal.withInitial { SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH) }
    private val isoDateFormat = ThreadLocal.withInitial { SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH) }
    private val dateTimeFormat = ThreadLocal.withInitial { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.ENGLISH) }
    private val invoiceDatePrefix = ThreadLocal.withInitial { SimpleDateFormat("yyyyMMdd", Locale.ENGLISH) }
    private val timeFormat = ThreadLocal.withInitial { SimpleDateFormat("hh:mm a", Locale.ENGLISH) }
    private val inputDateFormat = ThreadLocal.withInitial { SimpleDateFormat("dd/MM/yyyy", Locale.ENGLISH) }
    private val parseFormats = listOf("yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yyyy", "MM/yyyy", "MM-yyyy", "MMM yyyy", "yyyy/MM/dd")
    private val cachedParsers = ThreadLocal.withInitial {
        parseFormats.map { fmt ->
            fmt to SimpleDateFormat(fmt, Locale.ENGLISH).apply { isLenient = false }
        }
    }

    fun money(amount: Double, symbol: String = "৳"): String = "$symbol${bdtFormatter.get()!!.format(amount)}"

    fun date(epochMillis: Long?): String = if (epochMillis == null || epochMillis <= 0L) "—" else dateFormat.get()!!.format(Date(epochMillis))

    fun inputDate(epochMillis: Long?): String = if (epochMillis == null || epochMillis <= 0L) "" else inputDateFormat.get()!!.format(Date(epochMillis))

    fun sanitizeDecimalInput(raw: String): String {
        val sb = StringBuilder(raw.length)
        var seenDot = false
        for (c in raw) {
            when {
                c.isDigit() -> sb.append(c)
                c == '.' && !seenDot -> {
                    seenDot = true
                    sb.append(c)
                }
            }
        }
        return sb.toString()
    }

    fun isoDate(epochMillis: Long): String = isoDateFormat.get()!!.format(Date(epochMillis))

    fun dateTime(epochMillis: Long): String = dateTimeFormat.get()!!.format(Date(epochMillis))

    fun invoicePrefix(epochMillis: Long = System.currentTimeMillis()): String = "INV-${invoiceDatePrefix.get()!!.format(Date(epochMillis))}-"

    fun formatTime12h(hour: Int, minute: Int): String {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
        }
        return timeFormat.get()!!.format(cal.time)
    }

    fun parseIsoDateOrNull(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val parsers = cachedParsers.get()!!
        for ((fmt, parser) in parsers) {
            try {
                val parsed = parser.parse(trimmed) ?: continue
                val cal = Calendar.getInstance().apply {
                    time = parsed
                    if (fmt == "MM/yyyy" || fmt == "MM-yyyy" || fmt == "MMM yyyy") {
                        set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                    }
                    set(Calendar.HOUR_OF_DAY, 23)
                    set(Calendar.MINUTE, 59)
                    set(Calendar.SECOND, 59)
                    set(Calendar.MILLISECOND, 0)
                }
                return cal.timeInMillis
            } catch (_: Exception) {
                // try next pattern
            }
        }
        return null
    }

    fun startOfToday(nowMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun endOfToday(nowMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis
    }

    fun daysUntilExpiryAt(expiryMillis: Long, todayStartMillis: Long): Int {
        val diffMs = expiryMillis - todayStartMillis
        return if (diffMs < 0) {
            kotlin.math.floor(diffMs.toDouble() / 86_400_000.0).toInt()
        } else {
            ceil(diffMs.toDouble() / 86_400_000.0).toInt()
        }
    }

    fun daysUntilExpiry(expiryMillis: Long, nowMillis: Long = System.currentTimeMillis()): Int =
        daysUntilExpiryAt(expiryMillis, startOfToday(nowMillis))

    fun isExpiredAt(expiryMillis: Long, todayStartMillis: Long): Boolean =
        expiryMillis < todayStartMillis

    fun isExpired(expiryMillis: Long, nowMillis: Long = System.currentTimeMillis()): Boolean =
        isExpiredAt(expiryMillis, startOfToday(nowMillis))

    fun startOfDaysAgo(days: Int, nowMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = startOfToday(nowMillis)
            add(Calendar.DAY_OF_YEAR, -days)
        }.timeInMillis
    }

    fun utcDateToLocalBoundary(utcMillis: Long, endOfDay: Boolean): Long {
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, utc.get(Calendar.YEAR))
            set(Calendar.MONTH, utc.get(Calendar.MONTH))
            set(Calendar.DAY_OF_MONTH, utc.get(Calendar.DAY_OF_MONTH))
            if (endOfDay) {
                set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59); set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 999)
            } else {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
        }.timeInMillis
    }

    fun paymentMethodLabel(method: String, isBn: Boolean): String = when (method.uppercase()) {
        "CASH" -> if (isBn) "নগদ (Cash)" else "Cash"
        "BKASH" -> "bKash"
        "NAGAD" -> "Nagad"
        "BANK" -> if (isBn) "ব্যাংক / ডিজিটাল" else "Bank / Digital"
        "DUE" -> if (isBn) "বাকি (Credit)" else "Credit (Due)"
        "PARTIAL" -> if (isBn) "আংশিক পেমেন্ট" else "Partial"
        else -> method
    }

    fun unitsPerBox(unitsPerStrip: Int, stripsPerBox: Int): Int =
        unitsPerStrip.coerceAtLeast(1) * stripsPerBox.coerceAtLeast(1)

    fun formatStockBreakdown(qty: Int, unitsPerStrip: Int, stripsPerBox: Int, isBn: Boolean): String {
        val safeUps = unitsPerStrip.coerceAtLeast(1)
        val safeSpb = stripsPerBox.coerceAtLeast(1)
        if (safeUps <= 1 && safeSpb <= 1) return "$qty ${if (isBn) "পিস" else "pc"}"
        if (qty <= 0) return "0"
        val perBox = safeUps * safeSpb
        val boxes = if (safeSpb > 1) qty / perBox else 0
        val remAfterBox = if (safeSpb > 1) qty % perBox else qty
        val strips = if (safeUps > 1) remAfterBox / safeUps else 0
        val pieces = if (safeUps > 1) remAfterBox % safeUps else remAfterBox

        val parts = mutableListOf<String>()
        if (boxes > 0) parts += "$boxes ${if (isBn) "বক্স" else "box"}"
        if (strips > 0) parts += "$strips ${if (isBn) "পাতা" else "strip"}"
        if (pieces > 0) parts += "$pieces ${if (isBn) "পিস" else "pc"}"
        return if (parts.isEmpty()) "0" else parts.joinToString(" ")
    }
}
