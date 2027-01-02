package com.moneyflow.pulse.domain

import com.moneyflow.pulse.data.Budget
import com.moneyflow.pulse.data.Category
import com.moneyflow.pulse.data.Txn
import kotlin.math.abs
import kotlin.math.roundToInt

data class Insight(val emoji: String, val text: String, val tone: Int /* -1 warn, 0 info, 1 good */)

/**
 * Rule-based insights computed only from recorded data. Each rule returns nothing when data is insufficient,
 * so we never state a conclusion the numbers don't support. A future AI provider can implement [InsightProvider].
 */
interface InsightProvider { fun insights(txns: List<Txn>, categories: List<Category>, budgets: List<Budget>, now: Long): List<Insight> }

object RuleInsights : InsightProvider {
    override fun insights(txns: List<Txn>, categories: List<Category>, budgets: List<Budget>, now: Long): List<Insight> {
        val out = mutableListOf<Insight>()
        val month = Periods.month(now)
        val prev = Periods.month(now, -1)
        val dayOfMonth = Periods.date(now).dayOfMonth

        // Category change vs last month (only meaningful when both months have real spending)
        val cur = Stats.categorySlices(txns, categories, month).associateBy { it.label }
        val old = Stats.categorySlices(txns, categories, prev).associateBy { it.label }
        cur.values.mapNotNull { s ->
            val o = old[s.label] ?: return@mapNotNull null
            if (o.value < 50_000) return@mapNotNull null // ignore tiny bases (< ₹500)
            val pct = (s.value - o.value) * 100.0 / o.value
            if (abs(pct) >= 15) s to pct else null
        }.sortedByDescending { abs(it.second) }.take(2).forEach { (s, pct) ->
            val up = pct > 0
            out += Insight(s.emoji, "${s.label} spending ${if (up) "increased" else "decreased"} by ${abs(pct).roundToInt()}% compared with last month" +
                if (up && dayOfMonth < 28) " (and the month isn't over yet)." else ".", if (up) -1 else 1)
        }

        // Budget usage
        budgets.map { Stats.budgetProgress(it, txns, categories, now) }.filter { it.pct >= 50 }.sortedByDescending { it.pct }.take(2).forEach {
            out += Insight(if (it.pct >= 100) "🚨" else "⚠️", "You have used ${it.pct.roundToInt()}% of your ${it.budget.name} budget" +
                if (it.pct >= 100) " — over by ${Money.format(-it.remaining, false)}." else ".", -1)
        }

        val avg = Stats.averageDaily(txns, month, now)
        if (avg > 0) out += Insight("📅", "Your average daily spending this month is ${Money.format(avg, false)}.", 0)

        val t = Stats.totals(txns, month)
        if (t.income > 0) {
            val p = t.savingsPct.roundToInt()
            out += if (p >= 0) Insight("🌱", "You saved $p% of your recorded income this month.", if (p >= 20) 1 else 0)
            else Insight("📉", "Recorded spending exceeds recorded income this month by ${Money.format(-t.savings, false)}.", -1)
        }

        Stats.topMerchants(txns, month, 1).firstOrNull()?.let { (m, v) ->
            out += Insight("🏪", "Most spent at $m this month: ${Money.format(v, false)}.", 0)
        }

        val w = Stats.weekly(txns, now, 2)
        if (w.size == 2 && w[0].a > 0 && w[1].a > 0) {
            val pct = (w[1].a - w[0].a) * 100.0 / w[0].a
            if (abs(pct) >= 20) out += Insight(if (pct > 0) "📈" else "✅", "This week's spending is ${abs(pct).roundToInt()}% ${if (pct > 0) "higher" else "lower"} than last week.", if (pct > 0) -1 else 1)
        }
        return out
    }
}
