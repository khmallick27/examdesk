package com.moneyflow.pulse.domain

import com.moneyflow.pulse.data.Recurring
import com.moneyflow.pulse.data.TxSource
import com.moneyflow.pulse.data.Txn
import kotlin.math.abs

sealed interface DedupeResult {
    data object Unique : DedupeResult
    data class Duplicate(val of: Txn, val why: String) : DedupeResult
    /** Looks like something the user already entered by hand — never auto-save, ask instead. */
    data class Possible(val of: Txn, val why: String) : DedupeResult
}

sealed interface RecurringMatch {
    data object None : RecurringMatch
    /** An auto-posted recurring entry already exists: enrich it instead of adding a second one. */
    data class MergeInto(val txn: Txn) : RecurringMatch
    /** A remind-only schedule is due: link the new entry to it and advance the schedule. */
    data class Fulfils(val recurring: Recurring) : RecurringMatch
}

object Dedupe {
    const val CROSS_APP_WINDOW = 10 * 60_000L
    const val SAME_APP_WINDOW = 3 * 60_000L
    const val RECURRING_WINDOW = 3 * 86_400_000L

    /** The same UPI payment typically yields a PhonePe/GPay notification AND a bank SMS/app alert. */
    fun check(amount: Long, type: String, ts: Long, ref: String, sourceApp: String, existing: List<Txn>): DedupeResult {
        if (ref.isNotBlank()) existing.firstOrNull { sameRef(it.referenceId, ref) }?.let {
            return DedupeResult.Duplicate(it, "Same reference ID ($ref) already recorded")
        }
        for (t in existing) {
            if (t.amount != amount || t.type != type) continue
            val dt = abs(t.timestamp - ts)
            val bothRefs = ref.isNotBlank() && t.referenceId.isNotBlank()
            if (bothRefs) continue // different references = different payments
            when (t.source) {
                TxSource.NOTIFICATION -> {
                    val window = if (t.sourceApp == sourceApp) SAME_APP_WINDOW else CROSS_APP_WINDOW
                    if (dt <= window) return DedupeResult.Duplicate(t, "Same amount from ${t.sourceApp.ifBlank { "another alert" }} ${dt / 60_000} min apart")
                }
                TxSource.MANUAL, TxSource.VOICE ->
                    if (dt <= CROSS_APP_WINDOW) return DedupeResult.Possible(t, "You entered ${Money.format(amount)} manually ${dt / 60_000} min apart")
            }
        }
        return DedupeResult.Unique
    }

    /** Bank alerts sometimes show only the last digits of the 12-digit UPI reference. */
    fun sameRef(a: String, b: String): Boolean {
        if (a.isBlank() || b.isBlank()) return false
        if (a.equals(b, true)) return true
        val (s, l) = if (a.length < b.length) a to b else b to a
        return s.length >= 6 && s.all { it.isDigit() } && l.endsWith(s)
    }

    fun matchRecurring(amount: Long, type: String, ts: Long, existing: List<Txn>, schedules: List<Recurring>): RecurringMatch {
        existing.firstOrNull {
            it.source == TxSource.RECURRING && it.type == type && close(it.amount, amount) && abs(it.timestamp - ts) <= RECURRING_WINDOW
        }?.let { return RecurringMatch.MergeInto(it) }
        schedules.firstOrNull {
            it.active && !it.autoPost && it.type == type && close(it.amount, amount) && abs(it.nextDue - ts) <= RECURRING_WINDOW
        }?.let { return RecurringMatch.Fulfils(it) }
        return RecurringMatch.None
    }

    /** within 2 % — bills such as electricity vary slightly */
    private fun close(a: Long, b: Long) = abs(a - b) * 50 <= maxOf(a, b)

    /** Import duplicate check: same minute, amount, type and merchant, or same reference. */
    fun importKey(t: Txn) = "${t.timestamp / 60_000}|${t.amount}|${t.type}|${t.merchant.lowercase().trim()}"
}
