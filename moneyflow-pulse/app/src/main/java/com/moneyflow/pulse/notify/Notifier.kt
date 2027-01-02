package com.moneyflow.pulse.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.moneyflow.pulse.R
import com.moneyflow.pulse.ui.MainActivity

/** Posts the app's own local notifications. Silently does nothing when the user denied the permission. */
open class Notifier(private val context: Context) {
    companion object {
        const val DETECT = "detections"
        const val BUDGET = "budgets"
        const val REMIND = "reminders"
        const val EXTRA_OPEN = "open"

        fun createChannels(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(DETECT, "Detected payments", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Transactions detected from payment notifications" })
            nm.createNotificationChannel(NotificationChannel(BUDGET, "Budget alerts", NotificationManager.IMPORTANCE_HIGH).apply { description = "50%, 80% and 100% budget warnings" })
            nm.createNotificationChannel(NotificationChannel(REMIND, "Bills & goal reminders", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Upcoming recurring payments and savings goals" })
        }
    }

    fun canPost(): Boolean = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    open fun post(channel: String, id: Int, title: String, text: String, open: String = "home") {
        if (!canPost()) return
        val intent = Intent(context, MainActivity::class.java).putExtra(EXTRA_OPEN, open).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(context, id, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_stat_pulse).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true)
            .setColor(0xFF7C3AED.toInt()).build()
        try { NotificationManagerCompat.from(context).notify(id, n) } catch (_: SecurityException) { }
    }
}
