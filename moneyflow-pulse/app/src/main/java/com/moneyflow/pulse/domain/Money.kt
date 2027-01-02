package com.moneyflow.pulse.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import kotlin.math.abs

object Money {
    /** 123456789 paise -> "₹12,34,567.89" (Indian lakh/crore grouping). */
    fun format(paise: Long, showPaise: Boolean = true, sign: Boolean = false): String {
        val neg = paise < 0
        val a = abs(paise)
        val rupees = a / 100
        val p = a % 100
        val digits = rupees.toString()
        val grouped = if (digits.length <= 3) digits else {
            val head = digits.dropLast(3)
            val tail = digits.takeLast(3)
            head.reversed().chunked(2).joinToString(",").reversed() + "," + tail
        }
        val body = "₹" + grouped + if (showPaise && p != 0L) "." + p.toString().padStart(2, '0') else ""
        return when {
            neg -> "-$body"
            sign && paise > 0 -> "+$body"
            else -> body
        }
    }

    /** Compact form for chart labels: ₹950, ₹12.5K, ₹3.2L, ₹1.1Cr */
    fun compact(paise: Long): String {
        val r = abs(paise) / 100.0
        val s = when {
            r >= 1e7 -> "%.1fCr".format(r / 1e7)
            r >= 1e5 -> "%.1fL".format(r / 1e5)
            r >= 1e3 -> "%.1fK".format(r / 1e3)
            else -> "%.0f".format(r)
        }.replace(".0", "")
        return (if (paise < 0) "-₹" else "₹") + s
    }

    /** "1,250.5" / "₹ 1250" / "১২৫০" -> 125050 paise; null when not a positive number. */
    fun parse(text: String): Long? {
        val clean = Digits.normalize(text).replace(",", "").replace("₹", "").replace("rs", "", true).trim()
        val v = clean.toBigDecimalOrNull() ?: return null
        if (v.signum() <= 0) return null
        return v.movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).toLong()
    }

    fun toPlain(paise: Long): String = "%d.%02d".format(paise / 100, abs(paise % 100))
}

object Digits {
    /** Converts Devanagari (०-९) and Bengali (০-৯) digits to ASCII. */
    fun normalize(s: String): String = buildString(s.length) {
        for (c in s) append(
            when (c) {
                in '०'..'९' -> '0' + (c - '०')
                in '০'..'৯' -> '0' + (c - '০')
                else -> c
            }
        )
    }
}

/** Calendar helpers. All boundaries are in the device's time zone; `to` values are inclusive. */
object Periods {
    var zone: ZoneId = ZoneId.systemDefault()

    fun date(ts: Long): LocalDate = Instant.ofEpochMilli(ts).atZone(zone).toLocalDate()
    fun start(d: LocalDate): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()
    fun end(d: LocalDate): Long = start(d.plusDays(1)) - 1

    fun today(now: Long) = start(date(now))..end(date(now))
    fun week(now: Long): LongRange {
        val d = date(now).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return start(d)..end(d.plusDays(6))
    }
    fun month(now: Long, offset: Long = 0): LongRange {
        val d = date(now).withDayOfMonth(1).plusMonths(offset)
        return start(d)..end(d.plusMonths(1).minusDays(1))
    }
    /** Indian financial year: 1 April – 31 March. */
    fun financialYear(now: Long): LongRange {
        val d = date(now)
        val startYear = if (d.monthValue >= 4) d.year else d.year - 1
        return start(LocalDate.of(startYear, 4, 1))..end(LocalDate.of(startYear + 1, 3, 31))
    }
    fun monthKey(ts: Long): String = date(ts).let { "%04d-%02d".format(it.year, it.monthValue) }

    private val dayFmt = DateTimeFormatter.ofPattern("dd MMM yyyy")
    private val shortFmt = DateTimeFormatter.ofPattern("dd MMM")
    private val timeFmt = DateTimeFormatter.ofPattern("hh:mm a")
    private val monthFmt = DateTimeFormatter.ofPattern("MMM yy")
    fun fmtDay(ts: Long): String = date(ts).format(dayFmt)
    fun fmtShort(ts: Long): String = date(ts).format(shortFmt)
    fun fmtTime(ts: Long): String = Instant.ofEpochMilli(ts).atZone(zone).format(timeFmt)
    fun fmtMonth(ts: Long): String = date(ts).format(monthFmt)
    fun fmtRange(r: LongRange) = "${fmtDay(r.first)} – ${fmtDay(r.last)}"
}
