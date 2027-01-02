package com.moneyflow.pulse.notify

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.moneyflow.pulse.MoneyFlowApp
import com.moneyflow.pulse.domain.NotificationParser
import com.moneyflow.pulse.domain.SupportedApp
import com.moneyflow.pulse.domain.SupportedApps
import kotlinx.coroutines.launch

/**
 * Receives notifications only after the user grants Notification access in Android settings.
 * Notifications from apps that aren't switched on are dropped on the first line; nothing is stored or sent anywhere
 * unless the parser recognises a completed or pending money movement.
 */
class PaymentListenerService : NotificationListenerService() {
    private val seen = object : LinkedHashMap<Int, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Long>?) = size > 200
    }

    companion object {
        /** Chat apps: people type "paid 500" in messages, so they are never read, even in all-apps mode. */
        val CHAT_APPS = setOf(
            "com.whatsapp", "com.whatsapp.w4b", "org.telegram.messenger", "com.instagram.android", "com.facebook.orca",
            "com.facebook.katana", "com.snapchat.android", "com.discord", "com.google.android.apps.dynamite",
            "com.microsoft.teams", "com.Slack", "com.twitter.android", "com.truecaller",
        )
    }

    override fun onListenerConnected() {
        val app = application as MoneyFlowApp
        app.settings.update { it.copy(listenerConnectedAt = System.currentTimeMillis()) }
        // Payments already sitting in the notification shade when access was granted are picked up too.
        runCatching { activeNotifications }.getOrNull()?.forEach(::onNotificationPosted)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val app = application as MoneyFlowApp
        val s = app.settings.value
        if (!s.autoDetect || sbn.packageName == packageName) return
        val known = SupportedApps.byPkg(sbn.packageName)
        val source: SupportedApp = when {
            known != null && (sbn.packageName in s.enabledApps || s.allApps) -> known
            s.allApps && sbn.packageName !in CHAT_APPS -> SupportedApp(sbn.packageName, labelOf(sbn.packageName), "OTHER")
            else -> return
        }
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        // SMS-app notifications: only bank-style senders, never messages from people.
        if (source.kind == "SMS" && !NotificationParser.isBankLikeSender(title)) return
        // Apps re-post the same notification when it updates; process each distinct content once.
        val sig = (sbn.packageName + title + text).hashCode()
        synchronized(seen) { if (seen.containsKey(sig)) return; seen[sig] = sbn.postTime }
        if (source.kind != "OTHER") app.settings.update { it.copy(lastSeenAt = System.currentTimeMillis(), lastSeenApp = source.label) }
        app.scope.launch { app.repo.processNotification(source, title, text, sbn.postTime) }
    }

    private fun labelOf(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)
}
