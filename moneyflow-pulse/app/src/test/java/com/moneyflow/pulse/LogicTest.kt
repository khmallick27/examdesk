package com.moneyflow.pulse

import com.moneyflow.pulse.data.Account
import com.moneyflow.pulse.data.Budget
import com.moneyflow.pulse.data.Category
import com.moneyflow.pulse.data.Goal
import com.moneyflow.pulse.data.Recurring
import com.moneyflow.pulse.data.TxSource
import com.moneyflow.pulse.data.TxType
import com.moneyflow.pulse.data.Txn
import com.moneyflow.pulse.domain.BackupCodec
import com.moneyflow.pulse.domain.BackupPasswordException
import com.moneyflow.pulse.domain.CsvCodec
import com.moneyflow.pulse.domain.Dedupe
import com.moneyflow.pulse.domain.DedupeResult
import com.moneyflow.pulse.domain.Money
import com.moneyflow.pulse.domain.Periods
import com.moneyflow.pulse.domain.Recurrence
import com.moneyflow.pulse.domain.RecurringMatch
import com.moneyflow.pulse.domain.RuleInsights
import com.moneyflow.pulse.domain.Snapshot
import com.moneyflow.pulse.domain.Stats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class LogicTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()
    private val now = at(2026, 11, 20)
    private val accounts = listOf(Account(1, "Cash", "CASH", openingBalance = 100_000), Account(2, "Bank", "BANK", openingBalance = 5_000_000))
    private val cats = listOf(
        Category(1, "Food", "EXPENSE", "🍔", 0), Category(2, "Restaurants", "EXPENSE", "🍽️", 1, parentId = 1),
        Category(3, "Shopping", "EXPENSE", "🛍️", 2), Category(10, "Salary", "INCOME", "💼", 3),
    )
    private fun tx(id: Long, amt: Long, type: String, ts: Long, cat: Long? = null, acc: Long = 2, to: Long? = null, src: String = TxSource.MANUAL, app: String = "", ref: String = "", merchant: String = "") =
        Txn(id, amt, ts, type, cat, acc, to, merchant, "UPI", "", src, app, ref)

    @Before fun tz() { Periods.zone = zone }

    // ---------- Money ----------
    @Test fun indianGrouping() {
        assertEquals("₹12,34,567.89", Money.format(123456789))
        assertEquals("₹999", Money.format(99900))
        assertEquals("-₹1,000.50", Money.format(-100050))
        assertEquals("₹1,00,000", Money.format(10_000_000, showPaise = false))
        assertEquals(125050L, Money.parse("1,250.50")); assertEquals(50000L, Money.parse("৫০০")); assertNull(Money.parse("-5")); assertNull(Money.parse("abc"))
        assertEquals("₹1.5L", Money.compact(15_000_000))
    }

    // ---------- Balances, transfers, refunds ----------
    @Test fun balancesTransfersAndRefunds() {
        val t = listOf(
            tx(1, 3_500_000, TxType.INCOME, at(2026, 11, 1), 10),
            tx(2, 45_000, TxType.EXPENSE, at(2026, 11, 2), 2),
            tx(3, 200_000, TxType.TRANSFER, at(2026, 11, 3), acc = 2, to = 1),
            tx(4, 10_000, TxType.REFUND, at(2026, 11, 4), 2),
            tx(5, 30_000, TxType.EXPENSE, at(2026, 11, 5), 3, acc = 1),
        )
        val b = Stats.accountBalances(accounts, t)
        assertEquals(100_000 + 200_000 - 30_000L, b[1])
        assertEquals(5_000_000 + 3_500_000 - 45_000 - 200_000 + 10_000L, b[2])
        // transfers do not change the total; refunds add back
        assertEquals(b.values.sum(), Stats.totalBalance(accounts, t))
        val m = Stats.totals(t, Periods.month(now))
        assertEquals(3_500_000L, m.income); assertEquals(75_000L, m.expense); assertEquals(65_000L, m.netExpense); assertEquals(3_435_000L, m.savings)
    }

    @Test fun dashboardPeriodsAndComparison() {
        val t = listOf(
            tx(1, 10_000, TxType.EXPENSE, at(2026, 11, 20, 9), 3), // today (Friday)
            tx(2, 20_000, TxType.EXPENSE, at(2026, 11, 17), 3),    // this week (Tue)
            tx(3, 40_000, TxType.EXPENSE, at(2026, 11, 3), 1),     // this month
            tx(4, 50_000, TxType.EXPENSE, at(2026, 10, 10), 1),    // last month
        )
        val d = Stats.dashboard(accounts, cats, t, now)
        assertEquals(10_000L, d.today); assertEquals(30_000L, d.week); assertEquals(70_000L, d.month.netExpense)
        assertEquals(40.0, d.expenseChangePct!!, 0.001)
        assertEquals("Food", d.topCategory!!.label) // 40,000 food vs 30,000 shopping
    }

    @Test fun subcategoriesRollUpAndRefundsNetOut() {
        val t = listOf(tx(1, 30_000, TxType.EXPENSE, at(2026, 11, 2), 2), tx(2, 20_000, TxType.EXPENSE, at(2026, 11, 3), 1), tx(3, 5_000, TxType.REFUND, at(2026, 11, 4), 2))
        val s = Stats.categorySlices(t, cats, Periods.month(now))
        assertEquals(1, s.size); assertEquals("Food", s[0].label); assertEquals(45_000L, s[0].value)
    }

    @Test fun averageDailyUsesElapsedDays() {
        val t = listOf(tx(1, 200_000, TxType.EXPENSE, at(2026, 11, 2)))
        assertEquals(10_000L, Stats.averageDaily(t, Periods.month(now), now)) // 20 days elapsed
    }

    @Test fun financialYearBoundaries() {
        val fy = Periods.financialYear(at(2026, 2, 10))
        assertEquals(at(2025, 4, 1, 0), fy.first); assertEquals(at(2026, 4, 1, 0) - 1, fy.last)
    }

    // ---------- Budgets ----------
    @Test fun budgetProgressAndAlertThresholds() {
        val b = Budget(1, "Food", categoryId = 1, amount = 100_000)
        val t = listOf(tx(1, 55_000, TxType.EXPENSE, at(2026, 11, 2), 2))
        val p = Stats.budgetProgress(b, t, cats, now)
        assertEquals(55_000L, p.spent); assertEquals(50, p.level); assertEquals(50, Stats.newAlertLevel(p, now))
        // once alerted at 50 in this period, no repeat; crossing 80 alerts again
        val alerted = b.copy(lastAlertLevel = 50, alertPeriodKey = Stats.periodKey(b, now))
        assertNull(Stats.newAlertLevel(Stats.budgetProgress(alerted, t, cats, now), now))
        val p2 = Stats.budgetProgress(alerted, t + tx(2, 30_000, TxType.EXPENSE, at(2026, 11, 5), 1), cats, now)
        assertEquals(80, Stats.newAlertLevel(p2, now))
        val p3 = Stats.budgetProgress(alerted, t + tx(3, 60_000, TxType.EXPENSE, at(2026, 11, 6), 1), cats, now)
        assertEquals(100, p3.level); assertTrue(p3.remaining < 0)
        // a new month resets the alert level
        assertEquals(null, Stats.newAlertLevel(Stats.budgetProgress(alerted, t, cats, at(2026, 12, 2)), at(2026, 12, 2)))
    }

    @Test fun weeklyAndDailyBudgets() {
        val t = listOf(tx(1, 1_000, TxType.EXPENSE, at(2026, 11, 20, 8)), tx(2, 9_000, TxType.EXPENSE, at(2026, 11, 16)), tx(3, 99_000, TxType.EXPENSE, at(2026, 11, 14)))
        assertEquals(1_000L, Stats.budgetProgress(Budget(1, "d", amount = 5_000, period = "DAILY"), t, cats, now).spent)
        assertEquals(10_000L, Stats.budgetProgress(Budget(2, "w", amount = 5_000, period = "WEEKLY"), t, cats, now).spent)
        assertEquals(109_000L, Stats.budgetProgress(Budget(3, "c", amount = 5_000, period = "CUSTOM", customStart = at(2026, 11, 14, 0), customEnd = at(2026, 11, 21, 0)), t, cats, now).spent)
    }

    // ---------- Insights only from data ----------
    @Test fun insightsAreDataBacked() {
        assertTrue(RuleInsights.insights(emptyList(), cats, emptyList(), now).isEmpty())
        val t = listOf(
            tx(1, 100_000, TxType.EXPENSE, at(2026, 10, 5), 3), tx(2, 118_000, TxType.EXPENSE, at(2026, 11, 5), 3),
            tx(3, 1_000_000, TxType.INCOME, at(2026, 11, 1), 10),
        )
        val txt = RuleInsights.insights(t, cats, listOf(Budget(1, "Shopping", 3, 138_824)), now).joinToString("\n") { it.text }
        assertTrue(txt, txt.contains("Shopping spending increased by 18%"))
        assertTrue(txt, txt.contains("You have used 85% of your Shopping budget"))
        assertTrue(txt, txt.contains("You saved 88% of your recorded income"))
    }

    // ---------- Duplicates ----------
    @Test fun crossAppDuplicateDetected() {
        val existing = listOf(tx(1, 25_000, TxType.EXPENSE, now, src = TxSource.NOTIFICATION, app = "PhonePe"))
        assertTrue(Dedupe.check(25_000, TxType.EXPENSE, now + 4 * 60_000, "", "Google Messages", existing) is DedupeResult.Duplicate)
        assertTrue(Dedupe.check(25_000, TxType.EXPENSE, now + 30 * 60_000, "", "Google Messages", existing) is DedupeResult.Unique)
        assertTrue(Dedupe.check(25_000, TxType.INCOME, now, "", "Google Messages", existing) is DedupeResult.Unique)
    }
    @Test fun referenceIdMatchingIncludingSuffix() {
        val existing = listOf(tx(1, 25_000, TxType.EXPENSE, now, src = TxSource.NOTIFICATION, app = "PhonePe", ref = "412345678901"))
        assertTrue(Dedupe.check(99_999, TxType.EXPENSE, now + 86_400_000, "5678901", "SMS", existing) is DedupeResult.Duplicate)
        // two genuinely different payments with different refs are both kept
        assertTrue(Dedupe.check(25_000, TxType.EXPENSE, now, "499999999999", "PhonePe", existing) is DedupeResult.Unique)
    }
    @Test fun manualEntryIsOnlyPossibleDuplicate() {
        val existing = listOf(tx(1, 45_000, TxType.EXPENSE, now))
        assertTrue(Dedupe.check(45_000, TxType.EXPENSE, now + 60_000, "", "PhonePe", existing) is DedupeResult.Possible)
    }
    @Test fun recurringMatching() {
        val rec = Recurring(7, "Rent", TxType.EXPENSE, 1_500_000, null, 2, nextDue = at(2026, 11, 21), autoPost = false)
        assertTrue(Dedupe.matchRecurring(1_500_000, TxType.EXPENSE, now, emptyList(), listOf(rec)) is RecurringMatch.Fulfils)
        assertTrue(Dedupe.matchRecurring(1_500_000, TxType.EXPENSE, at(2026, 11, 28), emptyList(), listOf(rec)) is RecurringMatch.None)
        val posted = tx(9, 120_000, TxType.EXPENSE, at(2026, 11, 19), src = TxSource.RECURRING)
        assertTrue(Dedupe.matchRecurring(121_500, TxType.EXPENSE, now, listOf(posted), emptyList()) is RecurringMatch.MergeInto)
    }

    // ---------- Recurrence ----------
    @Test fun monthlyKeepsAnchorDay() {
        val jan31 = at(2026, 1, 31)
        val feb = Recurrence.next(jan31, "MONTHLY", 31); assertEquals(at(2026, 2, 28), feb)
        assertEquals(at(2026, 3, 31), Recurrence.next(feb, "MONTHLY", 31))
        assertEquals(at(2026, 1, 8), Recurrence.next(at(2026, 1, 1), "WEEKLY"))
        assertEquals(at(2027, 1, 31), Recurrence.next(jan31, "YEARLY", 31))
        assertEquals(3, Recurrence.dueDates(at(2026, 9, 20), "MONTHLY", 20, now).size)
    }

    // ---------- CSV ----------
    @Test fun csvRoundTripWithQuotesAndUnicode() {
        val t = listOf(
            tx(1, 125_050, TxType.EXPENSE, at(2026, 11, 2, 9), 2, merchant = "Café, \"Spice\" Hub"),
            tx(2, 3_500_000, TxType.INCOME, at(2026, 11, 1, 10), 10, merchant = "বেতন অফিস"),
            tx(3, 200_000, TxType.TRANSFER, at(2026, 11, 3), acc = 2, to = 1),
        )
        val csv = CsvCodec.export(t, accounts, cats)
        assertTrue(csv.startsWith("﻿Date,Time,Type,Amount"))
        val r = CsvCodec.import(csv, accounts, cats, 1)
        assertTrue(r.errors.toString(), r.errors.isEmpty())
        assertEquals(3, r.txns.size)
        val e = r.txns.first { it.type == TxType.EXPENSE }
        assertEquals(125_050L, e.amount); assertEquals("Café, \"Spice\" Hub", e.merchant); assertEquals(2L, e.categoryId); assertEquals(at(2026, 11, 2, 9), e.timestamp)
        assertEquals("বেতন অফিস", r.txns.first { it.type == TxType.INCOME }.merchant)
        val tr = r.txns.first { it.type == TxType.TRANSFER }; assertEquals(2L, tr.accountId); assertEquals(1L, tr.toAccountId)
    }
    @Test fun csvEscapesFormulas() {
        val csv = CsvCodec.export(listOf(tx(1, 100, TxType.EXPENSE, now, merchant = "=HYPERLINK(\"x\")")), accounts, cats)
        assertTrue(csv.contains("\"'=HYPERLINK(\"\"x\"\")\""))
        assertEquals("=HYPERLINK(\"x\")", CsvCodec.import(csv, accounts, cats, 1).txns.single().merchant)
    }
    @Test fun csvImportReportsUnknownNamesAndBadRows() {
        val r = CsvCodec.import("Date,Amount,Category,Account\n02/11/2026,-500,Pets,HDFC Savings\nbad,10,,\n03/11/2026,abc,,\n", accounts, cats, 1)
        assertEquals(1, r.txns.size); assertEquals(TxType.EXPENSE, r.txns[0].type); assertEquals(50_000L, r.txns[0].amount)
        assertEquals(listOf("HDFC Savings"), r.newAccounts); assertEquals(listOf("Pets" to "EXPENSE"), r.newCategories); assertEquals(2, r.errors.size)
    }

    // ---------- JSON backup ----------
    @Test fun backupRoundTripAndEncryption() {
        val snap = Snapshot(accounts, cats, listOf(tx(1, 999, TxType.REFUND, now, 2, ref = "R1")), listOf(Budget(1, "All", amount = 5)),
            listOf(Goal(1, "Trip", "🏖️", 100, 20, deadline = now)), listOf(Recurring(1, "Rent", TxType.EXPENSE, 10, null, 2, nextDue = now, anchorDay = 31)))
        val json = BackupCodec.encode(snap, now)
        assertEquals(snap, BackupCodec.decode(json))
        val enc = BackupCodec.encrypt(json, "s3cret")
        assertTrue(BackupCodec.isEncrypted(enc)); assertTrue(!enc.contains("Trip"))
        assertEquals(snap, BackupCodec.decode(BackupCodec.decrypt(enc, "s3cret")))
        try { BackupCodec.decrypt(enc, "wrong"); throw AssertionError("expected failure") } catch (_: BackupPasswordException) { }
    }
}
