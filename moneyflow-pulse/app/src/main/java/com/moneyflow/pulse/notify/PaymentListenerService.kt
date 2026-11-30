package com.moneyflow.pulse.notify

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.moneyflow.pulse.MoneyFlowApp
import com.moneyflow.pulse.domain.SupportedApps
import kotlinx.coroutines.launch

/**
 * Receives notifications only after the user grants Notification access in Android settings.
 * Everything from apps the user has not enabled is dropped on the first line; nothing is stored or sent anywhere
 * unless the parser recognises a completed or pending money movement.
 */
class PaymentListenerService : NotificationListenerService() {
    private val seen = object : LinkedHashMap<Int, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Long>?) = size > 200
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val app = application as MoneyFlowApp
        val s = app.settings.value
        if (!s.autoDetect || sbn.packageName !in s.enabledApps) return
        val supported = SupportedApps.byPkg(sbn.packageName) ?: return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        // Apps re-post the same notification when it updates; process each distinct content once.
        val sig = (sbn.packageName + title + text).hashCode()
        synchronized(seen) { if (seen.containsKey(sig)) return; seen[sig] = sbn.postTime }
        app.scope.launch { app.repo.processNotification(supported, title, text, sbn.postTime) }
    }
}
