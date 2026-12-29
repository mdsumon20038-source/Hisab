package com.example.util

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.PharmacyDatabase
import com.example.data.local.ReminderSettingsEntity
import com.example.data.local.SentReminderLogEntity
import com.example.data.local.parseReminderIntervals
import java.util.Calendar

object ExpiryAlarmScheduler {
    const val ACTION_EXPIRY_CHECK = "com.aistudio.pharmacysmart.krmqvx.ACTION_EXPIRY_CHECK"
    const val CHANNEL_NORMAL = "expiry_reminders_normal"
    const val CHANNEL_URGENT_ALARM = "expiry_reminders_urgent_alarm"
    private const val REQUEST_CODE_DAILY = 9001

    fun ensureNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val normal = NotificationChannel(
            CHANNEL_NORMAL,
            "Expiry Reminders",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Medicine expiry reminders and daily summary reports"
        }

        val alarmSoundUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val urgent = NotificationChannel(
            CHANNEL_URGENT_ALARM,
            "Urgent Expiry Alarms",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Urgent sound alerts for expired or near-expiry medicine batches"
            enableVibration(true)
            setSound(alarmSoundUri, audioAttrs)
        }

        nm.createNotificationChannel(normal)
        nm.createNotificationChannel(urgent)
    }

    fun scheduleDailyReport(context: Context, hour: Int, minute: Int) {
        ensureNotificationChannels(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, ExpiryReminderReceiver::class.java).apply {
            action = ACTION_EXPIRY_CHECK
        }
        val pending = PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_DAILY,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        // Use battery-friendly inexact repeating daily alarm (no restricted USE_EXACT_ALARM needed)
        alarmManager.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            cal.timeInMillis,
            AlarmManager.INTERVAL_DAY,
            pending,
        )
    }

    suspend fun evaluateAndNotifyNow(context: Context, ownerUid: String? = null): Int {
        ensureNotificationChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) return 0
        }

        val dao = PharmacyDatabase.getInstance(context).pharmacyDao()
        val settings: ReminderSettingsEntity = (if (!ownerUid.isNullOrBlank()) dao.getReminderSettings(ownerUid) else null)
            ?: dao.getAnyReminderSettings()
            ?: ReminderSettingsEntity(ownerUid = ownerUid ?: "default")

        val enabledIntervals = parseReminderIntervals(settings.intervalsSpec)
            .filter { it.enabled }
            .sortedBy { it.days } // smallest first for tightest matching bucket

        val medicines = dao.getAllMedicines().associateBy { it.id }
        val activeBatches = dao.getAllBatches().filter { it.qtyRemaining > 0 }
        val nm = NotificationManagerCompat.from(context)
        val openIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        var notifiedCount = 0
        var expiredCount = 0
        var within7 = 0
        var within30 = 0
        var within60 = 0
        var within90 = 0

        for (batch in activeBatches) {
            val med = medicines[batch.medicineId] ?: continue
            val days = FormatUtils.daysUntilExpiry(batch.expiryDate)
            when {
                days < 0 -> expiredCount++
                days <= 7 -> within7++
                days <= 30 -> within30++
                days <= 60 -> within60++
                days <= 90 -> within90++
            }

            val matchedInterval = when {
                days < 0 -> 0
                else -> enabledIntervals.firstOrNull { days <= it.days }?.days
            } ?: continue

            if (dao.getSentReminder(batch.id, matchedInterval) != null) continue

            val isUrgent = matchedInterval <= 7
            val channel = if (isUrgent && settings.alarmSoundEnabled) CHANNEL_URGENT_ALARM else CHANNEL_NORMAL
            val title = if (days < 0) {
                "EXPIRED: ${med.name}"
            } else {
                "Expiry Alert (${days}d): ${med.name}"
            }
            val body = "Batch ${batch.batchNumber} • Qty: ${batch.qtyRemaining} • Exp: ${FormatUtils.date(batch.expiryDate)}"

            val notification = NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_pharmacy_logo_fg)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(if (isUrgent) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .build()

            try {
                nm.notify((batch.id + "_" + matchedInterval).hashCode(), notification)
                dao.insertSentReminder(SentReminderLogEntity(batchId = batch.id, intervalDays = matchedInterval))
                notifiedCount++
            } catch (_: SecurityException) {
                return notifiedCount
            }
        }

        if (expiredCount + within7 + within30 + within60 + within90 > 0) {
            val summary = "Expired: $expiredCount | ≤7d: $within7 | ≤30d: $within30 | ≤60d: $within60 | ≤90d: $within90"
            val summaryNotif = NotificationCompat.Builder(context, CHANNEL_NORMAL)
                .setSmallIcon(R.drawable.ic_pharmacy_logo_fg)
                .setContentTitle("Daily Expiry Report")
                .setContentText(summary)
                .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
                .setAutoCancel(true)
                .setContentIntent(openIntent)
                .build()
            try {
                nm.notify(REQUEST_CODE_DAILY, summaryNotif)
            } catch (_: SecurityException) {
            }
        }
        return notifiedCount
    }
}
