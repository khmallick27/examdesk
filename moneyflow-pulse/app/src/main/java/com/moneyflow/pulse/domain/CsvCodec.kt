package com.moneyflow.pulse.domain

import com.moneyflow.pulse.data.Account
import com.moneyflow.pulse.data.Category
import com.moneyflow.pulse.data.TxSource
import com.moneyflow.pulse.data.TxType
import com.moneyflow.pulse.data.Txn
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** Excel-compatible CSV (UTF-8 with BOM so ₹, Hindi and Bengali text open correctly in Excel). */
object CsvCodec {
    val HEADER = listOf("Date", "Time", "Type", "Amount", "Category", "Account", "To Account", "Merchant", "Payment Method", "Note", "Source", "Reference ID")
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    fun export(txns: List<Txn>, accounts: List<Account>, categories: List<Category>): String {
        val acc = accounts.associate { it.id to it.name }
        val cat = categories.associate { it.id to it.name }
        val sb = StringBuilder("﻿").append(HEADER.joinToString(",")).append("\r\n")
        for (t in txns.sortedBy { it.timestamp }) {
            val dt = java.time.Instant.ofEpochMilli(t.timestamp).atZone(Periods.zone)
            val row = listOf(
                dt.toLocalDate().toString(), dt.toLocalTime().format(timeFmt), t.type, Money.toPlain(t.amount),
                cat[t.categoryId].orEmpty(), acc[t.accountId].orEmpty(), acc[t.toAccountId].orEmpty(),
                t.merchant, t.paymentMethod, t.note, t.source, t.referenceId,
            )
            sb.append(row.joinToString(",") { esc(it) }).append("\r\n")
        }
        return sb.toString()
    }

    private fun esc(s: String): String {
        // Leading = + - @ would be run as formulas by Excel (CSV injection); prefix with an apostrophe.
        val safe = if (s.isNotEmpty() && s[0] in "=+-@" && s.toDoubleOrNull() == null) "'$s" else s
        return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
    }

    /** RFC-4180 parser: quoted fields, escaped quotes, embedded newlines. */
    fun parse(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val f = StringBuilder()
        var q = false
        var i = 0
        val s = text.removePrefix("﻿")
        while (i < s.length) {
            val c = s[i]
            if (q) {
                if (c == '"') { if (i + 1 < s.length && s[i + 1] == '"') { f.append('"'); i++ } else q = false } else f.append(c)
            } else when (c) {
                '"' -> q = true
                ',' -> { row += f.toString(); f.clear() }
                '\r' -> {}
                '\n' -> { row += f.toString(); f.clear(); rows += row; row = mutableListOf() }
                else -> f.append(c)
            }
            i++
        }
        if (f.isNotEmpty() || row.isNotEmpty()) { row += f.toString(); rows += row }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    data class ImportResult(val txns: List<Txn>, val newAccounts: List<String>, val newCategories: List<Pair<String, String>>, val errors: List<String>)

    /**
     * Converts CSV rows to transactions. Accepts our own export and simple bank exports with at least Date + Amount.
     * Account/category names are matched case-insensitively; unknown names are reported so the caller can create them
     * and import again (second pass then matches everything).
     */
    fun import(text: String, accounts: List<Account>, categories: List<Category>, defaultAccountId: Long): ImportResult {
        val rows = parse(text)
        if (rows.isEmpty()) return ImportResult(emptyList(), emptyList(), emptyList(), listOf("File is empty"))
        val h = rows[0].map { it.trim().lowercase() }
        fun col(vararg names: String) = names.firstNotNullOfOrNull { n -> h.indexOf(n).takeIf { it >= 0 } }
        val iDate = col("date") ?: return ImportResult(emptyList(), emptyList(), emptyList(), listOf("No 'Date' column"))
        val iAmount = col("amount") ?: return ImportResult(emptyList(), emptyList(), emptyList(), listOf("No 'Amount' column"))
        val iTime = col("time"); val iType = col("type"); val iCat = col("category"); val iAcc = col("account")
        val iTo = col("to account"); val iMer = col("merchant", "payee", "description"); val iPm = col("payment method", "method")
        val iNote = col("note", "notes", "remarks"); val iRef = col("reference id", "reference", "ref", "utr")

        val accByName = accounts.associateBy { it.name.lowercase() }
        val catByName = categories.associateBy { it.name.lowercase() }
        val newAcc = linkedSetOf<String>(); val newCat = linkedSetOf<Pair<String, String>>()
        val errors = mutableListOf<String>(); val out = mutableListOf<Txn>()

        rows.drop(1).forEachIndexed { n, r ->
            fun get(i: Int?) = i?.let { r.getOrNull(it) }?.trim()?.removePrefix("'").orEmpty()
            val line = n + 2
            val date = parseDate(get(iDate)) ?: run { errors += "Line $line: unreadable date '${get(iDate)}'"; return@forEachIndexed }
            val time = runCatching { LocalTime.parse(get(iTime)) }.getOrDefault(LocalTime.NOON)
            val rawAmt = get(iAmount)
            val amt = Money.parse(rawAmt.removePrefix("-")) ?: run { errors += "Line $line: unreadable amount '$rawAmt'"; return@forEachIndexed }
            val type = get(iType).uppercase().takeIf { it in TxType.all } ?: if (rawAmt.startsWith("-")) TxType.EXPENSE else if (iType == null) TxType.INCOME else TxType.EXPENSE
            val accName = get(iAcc); val toName = get(iTo); val catName = get(iCat)
            if (accName.isNotEmpty() && accName.lowercase() !in accByName) newAcc += accName
            if (toName.isNotEmpty() && toName.lowercase() !in accByName) newAcc += toName
            if (catName.isNotEmpty() && catName.lowercase() !in catByName) newCat += catName to (if (type == TxType.INCOME) "INCOME" else "EXPENSE")
            out += Txn(
                amount = amt, timestamp = date.atTime(time).atZone(Periods.zone).toInstant().toEpochMilli(), type = type,
                categoryId = catByName[catName.lowercase()]?.id, accountId = accByName[accName.lowercase()]?.id ?: defaultAccountId,
                toAccountId = accByName[toName.lowercase()]?.id, merchant = get(iMer), paymentMethod = get(iPm).ifEmpty { "Other" },
                note = get(iNote), source = TxSource.IMPORT, referenceId = get(iRef),
            )
        }
        return ImportResult(out, newAcc.toList(), newCat.toList(), errors)
    }

    private val dateFormats = listOf("yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yyyy", "dd/MM/yy", "dd-MMM-yyyy", "dd MMM yyyy", "d/M/yyyy").map { DateTimeFormatter.ofPattern(it, java.util.Locale.ENGLISH) }
    fun parseDate(s: String): LocalDate? = dateFormats.firstNotNullOfOrNull { f -> runCatching { LocalDate.parse(s.trim(), f) }.getOrNull() }
}
