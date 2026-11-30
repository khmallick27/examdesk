package com.moneyflow.pulse.ui

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.moneyflow.pulse.data.Account
import com.moneyflow.pulse.data.Category
import com.moneyflow.pulse.data.TxType
import com.moneyflow.pulse.data.Txn
import com.moneyflow.pulse.domain.Money
import com.moneyflow.pulse.domain.Periods
import com.moneyflow.pulse.domain.Stats
import java.io.OutputStream

/** Locally generated A4 PDF report (no network, no library): summary, category breakdown, full transaction list. */
object Reports {
    fun writePdf(out: OutputStream, title: String, range: LongRange, txns: List<Txn>, accounts: List<Account>, categories: List<Category>) {
        val doc = PdfDocument()
        val w = 595; val h = 842; val m = 40f
        val inRange = txns.filter { it.timestamp in range }.sortedBy { it.timestamp }
        val cat = categories.associateBy { it.id }; val acc = accounts.associateBy { it.id }
        val t = Stats.totals(inRange)
        val title1 = Paint().apply { textSize = 20f; typeface = Typeface.DEFAULT_BOLD; color = 0xFF5B21B6.toInt() }
        val bold = Paint().apply { textSize = 11f; typeface = Typeface.DEFAULT_BOLD }
        val text = Paint().apply { textSize = 10f }
        val small = Paint().apply { textSize = 8.5f; color = 0xFF555555.toInt() }
        val line = Paint().apply { color = 0xFFDDDDDD.toInt() }
        var pageNo = 0
        var page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, ++pageNo).create())
        var c = page.canvas
        var y = m

        fun newPage() {
            c.drawText("MoneyFlow Pulse · page $pageNo", m, h - 20f, small)
            doc.finishPage(page)
            page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, ++pageNo).create()); c = page.canvas; y = m
        }
        fun ensure(space: Float) { if (y + space > h - 40) newPage() }

        c.drawText(title, m, y + 16, title1); y += 30
        c.drawText("Period: ${Periods.fmtRange(range)}   ·   Generated ${Periods.fmtDay(System.currentTimeMillis())}", m, y, small); y += 22
        listOf("Income" to t.income, "Expenses" to t.expense, "Refunds / reversals" to t.refunds, "Net spending" to t.netExpense,
            "Savings" to t.savings).forEach { (k, v) -> c.drawText(k, m, y, text); c.drawText(Money.format(v), 220f, y, bold); y += 15 }
        c.drawText("Savings rate: %.1f%%".format(t.savingsPct), m, y, text); y += 24

        c.drawText("Spending by category", m, y, bold); y += 14
        Stats.categorySlices(inRange, categories, range).forEach { s ->
            ensure(14f); c.drawText(s.label, m, y, text); c.drawText(Money.format(s.value), 220f, y, text)
            c.drawText("%.1f%%".format(s.value * 100.0 / t.netExpense.coerceAtLeast(1)), 330f, y, small); y += 13
        }
        y += 14; ensure(40f)
        c.drawText("Transactions (${inRange.size})", m, y, bold); y += 14
        val cols = floatArrayOf(m, m + 62, m + 120, m + 270, m + 370, m + 445)
        listOf("Date", "Type", "Merchant / note", "Category", "Account", "Amount").forEachIndexed { i, s -> c.drawText(s, cols[i], y, small) }
        y += 4; c.drawLine(m, y, w - m, y, line); y += 12
        inRange.forEach { x ->
            ensure(13f)
            val desc = when (x.type) { TxType.TRANSFER -> "→ ${acc[x.toAccountId]?.name ?: ""}"; else -> x.merchant.ifBlank { x.note } }
            val row = listOf(Periods.fmtShort(x.timestamp), x.type.lowercase(), desc.take(28), (cat[x.categoryId]?.name ?: "").take(18), (acc[x.accountId]?.name ?: "").take(14),
                (if (x.type == TxType.EXPENSE) "-" else if (x.type == TxType.TRANSFER) "" else "+") + Money.format(x.amount))
            row.forEachIndexed { i, s -> c.drawText(s, cols[i], y, text) }
            y += 13
        }
        c.drawText("MoneyFlow Pulse · page $pageNo", m, h - 20f, small)
        doc.finishPage(page)
        doc.writeTo(out)
        doc.close()
    }
}
