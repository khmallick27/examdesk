package com.moneyflow.pulse.domain

import com.moneyflow.pulse.data.Account
import com.moneyflow.pulse.data.Budget
import com.moneyflow.pulse.data.Category
import com.moneyflow.pulse.data.TxType
import com.moneyflow.pulse.data.Txn
import java.time.LocalDate

data class Totals(val income: Long, val expense: Long, val refunds: Long) {
    /** spending after refunds/reversals */
    val netExpense get() = expense - refunds
    val savings get() = income - netExpense
    val savingsPct get() = if (income > 0) (savings * 100.0 / income) else 0.0
}

data class Slice(val label: String, val emoji: String, val colorIndex: Int, val value: Long, val categoryId: Long? = null)
data class Point(val label: String, val start: Long, val a: Long, val b: Long = 0)

data class Dashboard(
    val balance: Long,
    val today: Long,
    val week: Long,
    val month: Totals,
    val prevMonth: Totals,
    /** % change of this month's spending vs last month; null when last month had none */
    val expenseChangePct: Double?,
    val topCategory: Slice?,
)

data class BudgetProgress(val budget: Budget, val spent: Long, val range: LongRange) {
    val pct get() = if (budget.amount > 0) spent * 100.0 / budget.amount else 0.0
    val level get() = when { pct >= 100 -> 100; pct >= 80 -> 80; pct >= 50 -> 50; else -> 0 }
    val remaining get() = budget.amount - spent
}

object Stats {
    /** Signed effect of a transaction on one account. */
    fun effect(t: Txn, accountId: Long): Long = when (t.type) {
        TxType.INCOME, TxType.REFUND -> if (t.accountId == accountId) t.amount else 0
        TxType.EXPENSE -> if (t.accountId == accountId) -t.amount else 0
        TxType.TRANSFER -> (if (t.toAccountId == accountId) t.amount else 0) - (if (t.accountId == accountId) t.amount else 0)
        else -> 0
    }

    fun accountBalances(accounts: List<Account>, txns: List<Txn>): Map<Long, Long> =
        accounts.associate { a -> a.id to a.openingBalance + txns.sumOf { effect(it, a.id) } }

    /** Total tracked balance: opening balances + income + refunds − expenses. Transfers net to zero. */
    fun totalBalance(accounts: List<Account>, txns: List<Txn>): Long =
        accounts.sumOf { it.openingBalance } + txns.sumOf {
            when (it.type) { TxType.INCOME, TxType.REFUND -> it.amount; TxType.EXPENSE -> -it.amount; else -> 0 }
        }

    fun totals(txns: List<Txn>, range: LongRange? = null): Totals {
        val s = if (range == null) txns else txns.filter { it.timestamp in range }
        return Totals(
            income = s.filter { it.type == TxType.INCOME }.sumOf { it.amount },
            expense = s.filter { it.type == TxType.EXPENSE }.sumOf { it.amount },
            refunds = s.filter { it.type == TxType.REFUND }.sumOf { it.amount },
        )
    }

    fun netSpend(txns: List<Txn>, range: LongRange, categoryIds: Set<Long>? = null): Long =
        txns.filter { it.timestamp in range && (categoryIds == null || it.categoryId in categoryIds) }.sumOf {
            when (it.type) { TxType.EXPENSE -> it.amount; TxType.REFUND -> -it.amount; else -> 0 }
        }.coerceAtLeast(0)

    fun dashboard(accounts: List<Account>, categories: List<Category>, txns: List<Txn>, now: Long): Dashboard {
        val month = totals(txns, Periods.month(now))
        val prev = totals(txns, Periods.month(now, -1))
        val change = if (prev.netExpense > 0) (month.netExpense - prev.netExpense) * 100.0 / prev.netExpense else null
        return Dashboard(
            balance = totalBalance(accounts, txns),
            today = netSpend(txns, Periods.today(now)),
            week = netSpend(txns, Periods.week(now)),
            month = month, prevMonth = prev, expenseChangePct = change,
            topCategory = categorySlices(txns, categories, Periods.month(now)).firstOrNull(),
        )
    }

    /** Spending per top-level category (subcategories roll up into their parent), net of refunds, largest first. */
    fun categorySlices(txns: List<Txn>, categories: List<Category>, range: LongRange): List<Slice> {
        val byId = categories.associateBy { it.id }
        fun root(id: Long?): Category? { var c = id?.let { byId[it] }; while (c?.parentId != null) c = byId[c.parentId] ?: break; return c }
        return txns.filter { it.timestamp in range && (it.type == TxType.EXPENSE || it.type == TxType.REFUND) }
            .groupBy { root(it.categoryId)?.id }
            .map { (id, list) ->
                val c = id?.let { byId[it] }
                val v = list.sumOf { if (it.type == TxType.EXPENSE) it.amount else -it.amount }
                Slice(c?.name ?: "Uncategorised", c?.emoji ?: "❔", c?.colorIndex ?: 15, v, id)
            }.filter { it.value > 0 }.sortedByDescending { it.value }
    }

    fun incomeSlices(txns: List<Txn>, categories: List<Category>, range: LongRange): List<Slice> {
        val byId = categories.associateBy { it.id }
        return txns.filter { it.timestamp in range && it.type == TxType.INCOME }.groupBy { it.categoryId }
            .map { (id, l) -> val c = id?.let { byId[it] }; Slice(c?.name ?: "Uncategorised", c?.emoji ?: "❔", c?.colorIndex ?: 15, l.sumOf { it.amount }, id) }
            .sortedByDescending { it.value }
    }

    /** Income (a) vs net expense (b) for each of the last [months] calendar months, oldest first. */
    fun monthly(txns: List<Txn>, now: Long, months: Int): List<Point> = (months - 1 downTo 0).map { off ->
        val r = Periods.month(now, -off.toLong())
        val t = totals(txns, r)
        Point(Periods.fmtMonth(r.first), r.first, t.income, t.netExpense)
    }

    fun daily(txns: List<Txn>, range: LongRange): List<Point> {
        val out = mutableListOf<Point>()
        var d = Periods.date(range.first)
        val last = Periods.date(range.last)
        while (!d.isAfter(last) && out.size < 400) {
            val r = Periods.start(d)..Periods.end(d)
            out += Point(d.dayOfMonth.toString(), r.first, netSpend(txns, r))
            d = d.plusDays(1)
        }
        return out
    }

    fun weekly(txns: List<Txn>, now: Long, weeks: Int): List<Point> = (weeks - 1 downTo 0).map { off ->
        val start = Periods.week(now).first
        val d: LocalDate = Periods.date(start).minusWeeks(off.toLong())
        val r = Periods.start(d)..Periods.end(d.plusDays(6))
        Point(Periods.fmtShort(r.first), r.first, netSpend(txns, r))
    }

    fun averageDaily(txns: List<Txn>, range: LongRange, now: Long): Long {
        val end = minOf(range.last, Periods.end(Periods.date(now)))
        if (end < range.first) return 0
        val days = (Periods.date(end).toEpochDay() - Periods.date(range.first).toEpochDay() + 1).coerceAtLeast(1)
        return netSpend(txns, range.first..end) / days
    }

    fun topMerchants(txns: List<Txn>, range: LongRange, n: Int = 5): List<Pair<String, Long>> =
        txns.filter { it.timestamp in range && it.type == TxType.EXPENSE && it.merchant.isNotBlank() }
            .groupBy { it.merchant.trim().lowercase() }
            .map { (_, l) -> l.first().merchant.trim() to l.sumOf { it.amount } }
            .sortedByDescending { it.second }.take(n)

    fun paymentMethods(txns: List<Txn>, range: LongRange): List<Pair<String, Long>> =
        txns.filter { it.timestamp in range && it.type == TxType.EXPENSE }
            .groupBy { it.paymentMethod }.map { (k, l) -> k to l.sumOf { it.amount } }.sortedByDescending { it.second }

    // ---- Budgets ----
    fun budgetRange(b: Budget, now: Long): LongRange = when (b.period) {
        "DAILY" -> Periods.today(now)
        "WEEKLY" -> Periods.week(now)
        "CUSTOM" -> (b.customStart ?: Periods.month(now).first)..(b.customEnd ?: Periods.month(now).last)
        else -> Periods.month(now)
    }

    fun periodKey(b: Budget, now: Long): String = budgetRange(b, now).first.toString()

    fun budgetProgress(b: Budget, txns: List<Txn>, categories: List<Category>, now: Long): BudgetProgress {
        val r = budgetRange(b, now)
        val ids = b.categoryId?.let { id -> setOf(id) + categories.filter { it.parentId == id }.map { it.id } }
        return BudgetProgress(b, netSpend(txns, r, ids), r)
    }

    /** Threshold newly crossed (50/80/100) that has not been alerted yet in this period, else null. */
    fun newAlertLevel(p: BudgetProgress, now: Long): Int? {
        val key = periodKey(p.budget, now)
        val already = if (p.budget.alertPeriodKey == key) p.budget.lastAlertLevel else 0
        return p.level.takeIf { it > already && it > 0 }
    }
}
