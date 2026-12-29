package com.example.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.local.PharmacyDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ExpiryReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    Intent.ACTION_BOOT_COMPLETED -> {
                        val settings = PharmacyDatabase.getInstance(context).pharmacyDao().getAnyReminderSettings()
                        val hour = settings?.dailyReportHour ?: 9
                        val minute = settings?.dailyReportMinute ?: 0
                        ExpiryAlarmScheduler.scheduleDailyReport(context, hour, minute)
                    }
                    ExpiryAlarmScheduler.ACTION_EXPIRY_CHECK -> {
                        ExpiryAlarmScheduler.evaluateAndNotifyNow(context)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
