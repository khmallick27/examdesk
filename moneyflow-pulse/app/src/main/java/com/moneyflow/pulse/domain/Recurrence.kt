package com.moneyflow.pulse.domain

import java.time.Instant
import java.time.LocalDateTime

object Recurrence {
    val frequencies = listOf("DAILY", "WEEKLY", "MONTHLY", "YEARLY")

    /** Next occurrence after [ts]. Monthly/yearly schedules snap back to [anchorDay] (e.g. 31st) when the month allows. */
    fun next(ts: Long, frequency: String, anchorDay: Int = 0): Long {
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(ts), Periods.zone)
        val n = when (frequency) {
            "DAILY" -> dt.plusDays(1)
            "WEEKLY" -> dt.plusWeeks(1)
            "YEARLY" -> dt.plusYears(1)
            else -> dt.plusMonths(1)
        }
        val snapped = if (anchorDay > 0 && (frequency == "MONTHLY" || frequency == "YEARLY"))
            n.withDayOfMonth(minOf(anchorDay, n.toLocalDate().lengthOfMonth())) else n
        return snapped.atZone(Periods.zone).toInstant().toEpochMilli()
    }

    /** All due dates <= now starting at [nextDue] (capped so a long-dormant schedule can't flood the ledger). */
    fun dueDates(nextDue: Long, frequency: String, anchorDay: Int, now: Long, cap: Int = 60): List<Long> {
        val out = mutableListOf<Long>()
        var d = nextDue
        while (d <= now && out.size < cap) { out += d; d = next(d, frequency, anchorDay) }
        return out
    }
}
