package com.moneyflow.pulse.domain

import com.moneyflow.pulse.data.TxType

/** One supported notification source. Package names are the apps' public Play Store IDs. */
data class SupportedApp(val pkg: String, val label: String, val kind: String, val note: String = "")

object SupportedApps {
    val all = listOf(
        SupportedApp("com.phonepe.app", "PhonePe", "UPI"),
        SupportedApp("com.google.android.apps.nbu.paisa.user", "Google Pay", "UPI"),
        SupportedApp("net.one97.paytm", "Paytm", "UPI"),
        SupportedApp("in.org.npci.upiapp", "BHIM", "UPI"),
        SupportedApp("in.amazon.mShop.android.shopping", "Amazon Pay", "UPI"),
        SupportedApp("com.dreamplug.androidapp", "CRED", "UPI"),
        SupportedApp("com.sbi.lotusintouch", "SBI YONO", "Bank"),
        SupportedApp("com.snapwork.hdfc", "HDFC Bank", "Bank"),
        SupportedApp("com.csam.icici.bank.imobile", "ICICI iMobile", "Bank"),
        SupportedApp("com.axis.mobile", "Axis Mobile", "Bank"),
        SupportedApp("com.msf.kbank.mobile", "Kotak Mobile", "Bank"),
        SupportedApp("com.bankofbaroda.mconnect", "Bank of Baroda", "Bank"),
        SupportedApp("com.pnb.pnbone", "PNB ONE", "Bank"),
        SupportedApp(
            "com.google.android.apps.messaging", "Google Messages (bank SMS alerts)", "SMS",
            "Reads only the notification of an incoming SMS — no SMS permission. Non-transaction messages are discarded immediately.",
        ),
        SupportedApp(
            "com.samsung.android.messaging", "Samsung Messages (bank SMS alerts)", "SMS",
            "Reads only the notification of an incoming SMS — no SMS permission. Non-transaction messages are discarded immediately.",
        ),
    )
    fun byPkg(pkg: String) = all.firstOrNull { it.pkg == pkg }
}

data class Detection(
    val amount: Long,
    /** INCOME, EXPENSE, REFUND or TRANSFER */
    val type: String,
    val merchant: String,
    val referenceId: String,
    /** SUCCESS, PENDING or FAILED */
    val status: String,
    val confidence: Int,
    val explanation: String,
    val paymentMethod: String,
)

/**
 * Rule-based extraction of a payment from a notification's title + text.
 * Returns null for anything that is not a money movement (promotions, OTPs, bill reminders, collect requests…).
 */
object NotificationParser {
    const val AUTO_SAVE_CONFIDENCE = 75

    private const val NUM = """([0-9][0-9,]*(?:\.[0-9]{1,2})?)"""
    private val amountBefore = Regex("""(?:₹|\brs\.?|\binr|\brupees?)\s*$NUM""", RegexOption.IGNORE_CASE)
    private val amountAfter = Regex("""\b$NUM\s*(?:₹|/-|\brs\b|\brupees?\b|\binr\b)""", RegexOption.IGNORE_CASE)
    /** SBI writes "debited by 250.0" with no currency sign. */
    private val amountAfterVerb = Regex("""\b(?:debited|credited)\s+(?:by|for|with|of)\s+$NUM(?![\d-])""", RegexOption.IGNORE_CASE)
    /** Axis: "UPI/P2M/433312345683/SWIGGY" carries the reference and the payee. */
    private val upiPath = Regex("""\bUPI/(?:P2[AM]/)?(\d{9,})/([A-Za-z0-9@&'._ -]{2,40}?)(?=/|\s|$)""", RegexOption.IGNORE_CASE)
    private val balanceWords = Regex("""(avl|avail|available|bal|balance|limit|outstanding|total due|min(?:imum)? due)\W*(?:\w+\W*){0,2}$""", RegexOption.IGNORE_CASE)

    private val sensitive = listOf("otp", "one time password", "one-time password", "verification code", "upi pin", "mpin", "cvv")
    private val promo = listOf(
        "offer", "win ", "up to ₹", "upto ₹", "up to rs", "upto rs", "get flat", "flat ₹", "% off", "coupon", "discount",
        "pre-approved", "pre approved", "loan of", "apply now", "claim now", "recharge now", "pay now", "bill is due", "due on",
        "due date", "is due", "will be debited", "will be deducted", "scheduled for", "reminder", "has requested", "requested ₹",
        "requested rs", "collect request", "request of", "is requesting", "expires", "limited time", "earn ", "scratch card",
    )
    private val failedWords = listOf("failed", "declined", "unsuccessful", "could not be", "not successful", "was rejected", "has been rejected")
    private val pendingWords = listOf("pending", "processing", "in progress", "awaiting", "under process")
    private val successWords = listOf("successful", "successfully", "success", "completed", "done")
    private val refundWords = listOf("refund", "refunded", "reversed", "reversal", "credited back", "money back")
    private val transferWords = listOf("added to your wallet", "added to wallet", "added to paytm wallet", "wallet top-up", "wallet topup", "self transfer", "to self")

    /** strong phrases where the user is the receiver even though "paid"/"sent" appears */
    private val incomeStrong = listOf("paid you", "sent you", "received from", "credited to your", "has been credited", "is credited", "credited with", "you received", "you've received", "you have received", "money received", "deposited")
    private val incomeWords = listOf("received", "credited", "credit of", "cr.", "got ₹", "got rs")
    private val expenseWords = listOf("paid", "sent", "debited", "spent", "payment of", "transferred to", "purchase", "withdrawn", "withdrawal", "dr.", "paying", "payment to")

    private val refRegex = Regex(
        """(?:upi\s*ref(?:erence)?|upi|ref(?:erence)?|utr|txn|transaction|rrn|order)\.?\s*(?:no|number|id|#)?\.?\s*[:#-]?\s*([A-Za-z0-9]{6,24})""",
        RegexOption.IGNORE_CASE,
    )

    fun parse(appLabel: String, kind: String, title: String, text: String): Detection? {
        val raw = "$title. $text".replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
        val norm = Digits.normalize(raw)
        val lower = norm.lowercase()
        if (sensitive.any { lower.contains(it) }) return null
        if (promo.any { lower.contains(it) }) return null

        val (amount, amountNote) = findAmount(norm) ?: return null
        val reasons = mutableListOf<String>()
        reasons += amountNote

        val status = when {
            failedWords.any { lower.contains(it) } -> "FAILED"
            pendingWords.any { lower.contains(it) } -> "PENDING"
            else -> "SUCCESS"
        }

        var confidence = 40
        val type: String
        val firstIncome = firstIndex(lower, incomeWords)
        val firstExpense = firstIndex(lower, expenseWords)
        val strongIncome = incomeStrong.firstOrNull { lower.contains(it) }
        val refund = refundWords.firstOrNull { lower.contains(it) }
        val transfer = transferWords.firstOrNull { lower.contains(it) }
        when {
            refund != null -> { type = TxType.REFUND; confidence += 20; reasons += "Refund/reversal wording “$refund” — counted as money back, not income" }
            transfer != null -> { type = TxType.TRANSFER; confidence -= 15; reasons += "“$transfer” looks like moving money between your own accounts" }
            strongIncome != null -> { type = TxType.INCOME; confidence += 25; reasons += "Income because the text says “$strongIncome”" }
            firstIncome == null && firstExpense == null -> return null
            firstExpense == null -> { type = TxType.INCOME; confidence += 20; reasons += "Income because the text says “${wordAt(lower, firstIncome!!, incomeWords)}”" }
            firstIncome == null -> { type = TxType.EXPENSE; confidence += 20; reasons += "Expense because the text says “${wordAt(lower, firstExpense, expenseWords)}”" }
            else -> {
                // Bank alerts mention both sides ("debited from your a/c … credited to VPA …"); the first verb describes your account.
                type = if (firstExpense < firstIncome) TxType.EXPENSE else TxType.INCOME
                confidence += 5
                val w = if (type == TxType.EXPENSE) wordAt(lower, firstExpense, expenseWords) else wordAt(lower, firstIncome, incomeWords)
                reasons += "Both credit and debit words found; “$w” appears first, so classified as ${type.lowercase()}"
            }
        }
        if (successWords.any { lower.contains(it) } || lower.contains("debited") || lower.contains("credited")) confidence += 10
        when (status) {
            "FAILED" -> reasons += "Marked FAILED (failure wording found) — not recorded"
            "PENDING" -> { confidence -= 20; reasons += "Payment is still pending — needs your review" }
        }

        val ref = (refRegex.findAll(norm).map { it.groupValues[1] } + upiPath.findAll(norm).map { it.groupValues[1] })
            .firstOrNull { r -> r.count { it.isDigit() } >= 6 }.orEmpty()
        if (ref.isNotEmpty()) { confidence += 10; reasons += "Reference ID $ref captured" }

        val merchant = findMerchant(norm, type)
        if (merchant.isNotEmpty()) { confidence += 5; reasons += "Payee/payer “$merchant” extracted" }

        val method = when {
            lower.contains("credit card") -> "Credit Card"
            lower.contains("debit card") || Regex("""\bcard\b""").containsMatchIn(lower) -> "Debit Card"
            Regex("""\b(neft|imps|rtgs)\b""").containsMatchIn(lower) -> "Net Banking"
            lower.contains("wallet") -> "Wallet"
            lower.contains("upi") || lower.contains("vpa") || kind == "UPI" -> "UPI"
            else -> "UPI"
        }
        reasons += "Source: $appLabel"
        return Detection(amount, type, merchant, ref, status, confidence.coerceIn(0, 100), reasons.joinToString(". ") + ".", method)
    }

    private fun findAmount(text: String): Pair<Long, String>? {
        val candidates = (amountBefore.findAll(text) + amountAfter.findAll(text) + amountAfterVerb.findAll(text)).sortedBy { it.range.first }
        for (m in candidates) {
            val before = text.substring(0, m.range.first)
            if (balanceWords.containsMatchIn(before.takeLast(28))) continue // skip "Avl Bal Rs 5,000"
            val v = Money.parse(m.groupValues[1]) ?: continue
            return v to "Amount ${Money.format(v)} read from “${m.value.trim()}”"
        }
        return null
    }

    private fun firstIndex(lower: String, words: List<String>): Int? =
        words.mapNotNull { w -> Regex("""(?<![a-z])${Regex.escape(w)}""").find(lower)?.range?.first }.minOrNull()

    private fun wordAt(lower: String, idx: Int, words: List<String>) = words.first { lower.startsWith(it, idx) }

    private val stop = """(?=\s+(?:on|via|using|ref\w*|upi|utr|for|at|from|to|in|with|txn|transaction|is|was|has|a/c|ac|account|avl|bal|successfully|not you)\b|[.,;:!()]|\s+-|$)"""
    private val toRegex = Regex("""\b(?:to|at|towards)\s+(?:vpa\s+)?([A-Za-z0-9@&'._ -]{2,40}?)$stop""", RegexOption.IGNORE_CASE)
    private val fromRegex = Regex("""\b(?:from|by)\s+(?:vpa\s+)?([A-Za-z0-9@&'._ -]{2,40}?)$stop""", RegexOption.IGNORE_CASE)
    /** "Amit Sharma paid you ₹500": up to four capitalised words right before "paid/sent you" */
    /** ICICI: "debited for Rs 250.00 on 30-Nov-26; SWIGGY credited" */
    private val payeeCredited = Regex(""";\s*([A-Za-z0-9@&'._ -]{2,40}?)\s+credited\b""", RegexOption.IGNORE_CASE)
    private val payerFirst = Regex("""\b([A-Z][A-Za-z.&']*(?:\s+[A-Z][A-Za-z.&']*){0,3})\s+(?:paid|sent)\s+you""")
    private val notAName = Regex("""^(?:your|you|a/c|ac|acct|account|the|bank|xx|\*|self|card|wallet|upi|mobile|beneficiary|rs|inr|rupees?)\b|^x+\d|^\d+$""", RegexOption.IGNORE_CASE)

    /**
     * Indian commercial SMS headers look like "AX-HDFCBK" / "VM-SBIUPI-S"; personal numbers and contact names don't.
     * shortcut: header shape only, not a bank allow-list — add a list if non-bank promos slip through.
     */
    fun isBankLikeSender(sender: String): Boolean =
        Regex("""^(?:[A-Z]{2}-)?[A-Z0-9]{5,9}(?:-[A-Z])?$""").matches(sender.trim()) && sender.any { it.isLetter() }

    fun findMerchant(text: String, type: String): String {
        val tries = if (type == TxType.INCOME) listOf(payerFirst, fromRegex) else listOf(upiPath, payeeCredited, toRegex, fromRegex)
        for (r in tries) {
            for (m in r.findAll(text)) {
                val name = m.groupValues.last().trim().trim('-', '.', ' ')
                if (name.length < 2 || notAName.containsMatchIn(name)) continue
                return tidy(name)
            }
        }
        return ""
    }

    private fun tidy(s: String): String =
        if (s.contains('@')) s.lowercase()
        else s.split(' ').filter { it.isNotBlank() }.joinToString(" ") { w ->
            if (w.length <= 3 && w.all { it.isUpperCase() }) w else w.lowercase().replaceFirstChar { it.uppercase() }
        }.take(40)
}
