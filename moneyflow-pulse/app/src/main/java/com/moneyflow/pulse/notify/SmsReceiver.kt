package com.moneyflow.pulse.notify

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.moneyflow.pulse.MoneyFlowApp
import com.moneyflow.pulse.data.Repository
import kotlinx.coroutines.launch

/**
 * Live bank-SMS detection. Every UPI payment from any app (PhonePe, GPay, Paytm, bank apps…) makes the bank send an SMS,
 * so this one source covers all of them. Works even when the app is closed. Only bank-style senders are parsed.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val app = ctx.applicationContext as MoneyFlowApp
        if (!app.settings.value.smsDetect) return
        val msgs = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        // A long SMS arrives as several parts from one sender.
        val rows = msgs.groupBy { it.originatingAddress.orEmpty() }.map { (sender, parts) ->
            Repository.SmsRow(sender, parts.joinToString("") { it.messageBody.orEmpty() }, parts.first().timestampMillis)
        }
        val done = goAsync()
        app.scope.launch { try { rows.forEach { app.repo.processSms(it) } } finally { done.finish() } }
    }
}

object SmsInbox {
    const val SCAN_DAYS = 90

    /** Processes bank SMS not seen yet (e.g. received while the app was force-stopped), at most [SCAN_DAYS] back. */
    suspend fun catchUp(app: MoneyFlowApp): Map<com.moneyflow.pulse.data.DetectOutcome, Int> {
        val s = app.settings.value
        if (!s.smsDetect || !canRead(app)) return emptyMap()
        val since = maxOf(s.smsImportedUntil, System.currentTimeMillis() - SCAN_DAYS * 86_400_000L)
        return app.repo.importSms(read(app, since))
    }

    fun canRead(ctx: Context) = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    /** Inbox messages received after [since] (epoch ms). Empty when the permission is missing. */
    fun read(ctx: Context, since: Long): List<Repository.SmsRow> {
        if (!canRead(ctx)) return emptyList()
        val out = mutableListOf<Repository.SmsRow>()
        ctx.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI, arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} > ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} ASC",
        )?.use { c -> while (c.moveToNext()) out += Repository.SmsRow(c.getString(0).orEmpty(), c.getString(1).orEmpty(), c.getLong(2)) }
        return out
    }
}
