package com.moneyflow.pulse.data

import androidx.room.withTransaction
import com.moneyflow.pulse.domain.BackupCodec
import com.moneyflow.pulse.domain.CsvCodec
import com.moneyflow.pulse.domain.Dedupe
import com.moneyflow.pulse.domain.DedupeResult
import com.moneyflow.pulse.domain.Money
import com.moneyflow.pulse.domain.NotificationParser
import com.moneyflow.pulse.domain.Periods
import com.moneyflow.pulse.domain.Recurrence
import com.moneyflow.pulse.domain.RecurringMatch
import com.moneyflow.pulse.domain.Snapshot
import com.moneyflow.pulse.domain.Stats
import com.moneyflow.pulse.domain.SupportedApp
import com.moneyflow.pulse.domain.VoiceParser
import com.moneyflow.pulse.notify.Notifier
import kotlin.math.roundToInt

/** What happened to a notification; returned for logging and tests. */
enum class DetectOutcome { IGNORED, FAILED_IGNORED, DUPLICATE, MERGED, SAVED, REVIEW }

class Repository(private val db: AppDatabase, private val settings: SettingsStore, private val notifier: Notifier) {
    private val dao = db.dao()

    val transactions = dao.transactions()
    val accounts = dao.accounts()
    val categories = dao.categories()
    val budgets = dao.budgets()
    val goals = dao.goals()
    val recurring = dao.recurring()
    val pending = dao.pending()

    suspend fun ensureSeeded() = Defaults.seedIfEmpty(db)

    // ---------- Transactions ----------
    suspend fun saveTxn(t: Txn): Long {
        require(t.amount > 0) { "Amount must be positive" }
        require(t.type != TxType.TRANSFER || (t.toAccountId != null && t.toAccountId != t.accountId)) { "Choose two different accounts for a transfer" }
        val id = if (t.id == 0L) dao.insertTxn(t) else { dao.updateTxn(t); t.id }
        checkBudgets(System.currentTimeMillis())
        return id
    }

    suspend fun deleteTxn(t: Txn) = dao.deleteTxn(t)

    suspend fun defaultAccountId(): Long {
        val accs = dao.allAccounts()
        return accs.firstOrNull { it.id == settings.value.defaultAccountId }?.id
            ?: accs.firstOrNull { it.type == "UPI" }?.id ?: accs.firstOrNull()?.id ?: 0
    }

    /** Learned first (same merchant before), then keyword rules, then a sensible fallback. */
    suspend fun guessCategory(merchant: String, type: String): Long? {
        val cats = dao.allCategories()
        val kind = if (type == TxType.INCOME) "INCOME" else "EXPENSE"
        if (merchant.isNotBlank()) {
            dao.allTransactions().firstOrNull { it.merchant.equals(merchant, true) && it.categoryId != null && it.type == type }
                ?.let { return it.categoryId }
            VoiceParser.parse(merchant).category?.let { n -> cats.firstOrNull { it.name == n && it.kind == kind }?.let { return it.id } }
        }
        val fallback = when (type) { TxType.INCOME -> "Other Income"; TxType.TRANSFER -> return null; else -> "Miscellaneous" }
        return cats.firstOrNull { it.name == fallback && it.kind == kind }?.id
    }

    // ---------- Notification detection pipeline ----------
    suspend fun processNotification(app: SupportedApp, title: String, text: String, postedAt: Long): DetectOutcome {
        val parsed = NotificationParser.parse(app.label, app.kind, title, text) ?: return DetectOutcome.IGNORED
        // Apps outside the known list (the "all apps" mode) need slightly stronger evidence to be saved without review.
        val d = if (app.kind == "OTHER") parsed.copy(confidence = parsed.confidence - 10) else parsed
        if (d.status == "FAILED") {
            settings.update { it.copy(ignoredFailed = it.ignoredFailed + 1) }
            return DetectOutcome.FAILED_IGNORED
        }
        return db.withTransaction {
            val nearby = dao.transactionsBetween(postedAt - 4 * 86_400_000L, postedAt + 4 * 86_400_000L)
            // Items waiting in the review inbox count too (negative ids mark them), so the app alert and the bank SMS
            // for one payment never become two review items.
            val waiting = dao.allPending().map {
                Txn(id = -it.id, amount = it.amount, timestamp = it.timestamp, type = it.type, accountId = 0,
                    source = TxSource.NOTIFICATION, sourceApp = it.sourceApp, referenceId = it.referenceId)
            }
            when (val dup = Dedupe.check(d.amount, d.type, postedAt, d.referenceId, app.label, nearby + waiting)) {
                is DedupeResult.Duplicate -> {
                    val t = dup.of
                    if (t.id < 0) return@withTransaction DetectOutcome.DUPLICATE
                    if (t.referenceId.isBlank() && d.referenceId.isNotBlank() || t.merchant.isBlank() && d.merchant.isNotBlank())
                        dao.updateTxn(t.copy(referenceId = t.referenceId.ifBlank { d.referenceId }, merchant = t.merchant.ifBlank { d.merchant }))
                    return@withTransaction DetectOutcome.DUPLICATE
                }
                is DedupeResult.Possible -> {
                    addPending(app, d, postedAt, text, title, "⚠️ Possible duplicate: ${dup.why}. ")
                    return@withTransaction DetectOutcome.REVIEW
                }
                DedupeResult.Unique -> Unit
            }
            val match = Dedupe.matchRecurring(d.amount, d.type, postedAt, nearby, dao.allRecurring())
            if (match is RecurringMatch.MergeInto) {
                val t = match.txn
                dao.updateTxn(t.copy(source = TxSource.NOTIFICATION, sourceApp = app.label, referenceId = d.referenceId.ifBlank { t.referenceId },
                    merchant = t.merchant.ifBlank { d.merchant }, amount = d.amount, timestamp = postedAt))
                return@withTransaction DetectOutcome.MERGED
            }
            val auto = settings.value.detectMode == "AUTO" && d.status == "SUCCESS" &&
                d.confidence >= NotificationParser.AUTO_SAVE_CONFIDENCE && d.type != TxType.TRANSFER
            if (!auto) {
                addPending(app, d, postedAt, text, title, if (match is RecurringMatch.Fulfils) "Matches recurring “${match.recurring.title}”. " else "")
                return@withTransaction DetectOutcome.REVIEW
            }
            val rec = (match as? RecurringMatch.Fulfils)?.recurring
            dao.insertTxn(
                Txn(amount = d.amount, timestamp = postedAt, type = d.type, categoryId = rec?.categoryId ?: guessCategory(d.merchant, d.type),
                    accountId = rec?.accountId ?: defaultAccountId(), merchant = d.merchant, paymentMethod = d.paymentMethod,
                    note = "Auto-detected: ${d.explanation}".take(500), source = TxSource.NOTIFICATION, sourceApp = app.label,
                    referenceId = d.referenceId, recurringId = rec?.id)
            )
            if (rec != null) dao.upsertRecurring(rec.copy(nextDue = Recurrence.next(rec.nextDue, rec.frequency, rec.anchorDay)))
            DetectOutcome.SAVED
        }.also { outcome ->
            when (outcome) {
                DetectOutcome.SAVED -> {
                    notifier.post(Notifier.DETECT, 1001, "Saved ${Money.format(d.amount)} ${d.type.lowercase()}", "${d.merchant.ifBlank { app.label }} · from ${app.label}. Tap to review or edit.", "transactions")
                    checkBudgets(System.currentTimeMillis())
                }
                DetectOutcome.REVIEW -> notifier.post(Notifier.DETECT, 1002, "New transaction to review", "${Money.format(d.amount)} ${d.type.lowercase()} · ${d.merchant.ifBlank { app.label }}", "review")
                else -> Unit
            }
        }
    }

    private suspend fun addPending(app: SupportedApp, d: com.moneyflow.pulse.domain.Detection, at: Long, text: String, title: String, prefix: String) {
        dao.insertPending(
            PendingDetection(amount = d.amount, type = d.type, merchant = d.merchant, timestamp = at, sourceApp = app.label, referenceId = d.referenceId,
                status = d.status, confidence = d.confidence, explanation = prefix + d.explanation, snippet = "$title — $text".take(240), paymentMethod = d.paymentMethod)
        )
    }

    suspend fun approve(p: PendingDetection, edited: Txn) = db.withTransaction {
        val rec = dao.allRecurring().firstOrNull { it.active && !it.autoPost && it.type == edited.type && kotlin.math.abs(it.nextDue - edited.timestamp) <= Dedupe.RECURRING_WINDOW && kotlin.math.abs(it.amount - edited.amount) * 50 <= it.amount }
        dao.insertTxn(edited.copy(recurringId = rec?.id ?: edited.recurringId))
        if (rec != null) dao.upsertRecurring(rec.copy(nextDue = Recurrence.next(rec.nextDue, rec.frequency, rec.anchorDay)))
        dao.deletePending(p)
    }.also { checkBudgets(System.currentTimeMillis()) }

    suspend fun reject(p: PendingDetection) = dao.deletePending(p)

    /** Approves every waiting item that needs no extra input (transfers need a destination account). */
    suspend fun approveAll(): Int {
        val items = dao.allPending().filter { it.type != TxType.TRANSFER }
        items.forEach { approve(it, pendingAsTxn(it)) }
        return items.size
    }

    // ---------- Bank SMS ----------
    data class SmsRow(val sender: String, val body: String, val date: Long)

    /**
     * Runs bank SMS through the same detection pipeline as notifications. Messages from phone numbers or contacts
     * are skipped unread, and only messages newer than the last processed one are looked at.
     */
    suspend fun importSms(rows: List<SmsRow>): Map<DetectOutcome, Int> {
        val since = settings.value.smsImportedUntil
        val counts = mutableMapOf<DetectOutcome, Int>()
        for (r in rows.filter { it.date > since }.sortedBy { it.date }) {
            val o = processSms(r) ?: continue
            counts[o] = (counts[o] ?: 0) + 1
        }
        return counts
    }

    /** One SMS (live from the receiver or from a scan). Returns null when the sender is not a bank-style header. */
    suspend fun processSms(r: SmsRow): DetectOutcome? {
        if (r.date > settings.value.smsImportedUntil) settings.update { it.copy(smsImportedUntil = maxOf(it.smsImportedUntil, r.date)) }
        if (!NotificationParser.isBankLikeSender(r.sender)) return null
        return processNotification(smsApp(r.sender), r.sender, r.body, r.date)
    }

    private fun smsApp(sender: String) = SupportedApp("sms:$sender", "SMS $sender", "SMS")

    suspend fun pendingAsTxn(p: PendingDetection) = Txn(
        amount = p.amount, timestamp = p.timestamp, type = p.type, categoryId = guessCategory(p.merchant, p.type), accountId = defaultAccountId(),
        merchant = p.merchant, paymentMethod = p.paymentMethod, note = "Detected from ${p.sourceApp}", source = TxSource.NOTIFICATION,
        sourceApp = p.sourceApp, referenceId = p.referenceId,
    )

    // ---------- Simple CRUD ----------
    suspend fun saveAccount(a: Account) = dao.upsertAccount(a)
    /** Accounts with history are archived instead of deleted so balances stay correct. */
    suspend fun deleteAccount(a: Account): Boolean =
        if (dao.accountUsage(a.id) > 0) { dao.upsertAccount(a.copy(archived = true)); false } else { dao.deleteAccount(a); true }

    suspend fun saveCategory(c: Category) = dao.upsertCategory(c)
    suspend fun deleteCategory(c: Category) = db.withTransaction { dao.clearCategory(c.id); dao.orphanChildren(c.id); dao.deleteCategory(c) }
    suspend fun saveBudget(b: Budget) { dao.upsertBudget(b); checkBudgets(System.currentTimeMillis()) }
    suspend fun deleteBudget(b: Budget) = dao.deleteBudget(b)
    suspend fun saveGoal(g: Goal) = dao.upsertGoal(g)
    suspend fun deleteGoal(g: Goal) = dao.deleteGoal(g)
    suspend fun saveRecurring(r: Recurring) = dao.upsertRecurring(if (r.anchorDay == 0) r.copy(anchorDay = Periods.date(r.nextDue).dayOfMonth) else r)
    suspend fun deleteRecurring(r: Recurring) = dao.deleteRecurring(r)

    // ---------- Budgets ----------
    suspend fun checkBudgets(now: Long) {
        val txns = dao.transactionsBetween(Periods.month(now, -1).first, Long.MAX_VALUE)
        val cats = dao.allCategories()
        for (b in dao.allBudgets()) {
            val p = Stats.budgetProgress(b, txns, cats, now)
            val level = Stats.newAlertLevel(p, now) ?: continue
            dao.upsertBudget(b.copy(lastAlertLevel = level, alertPeriodKey = Stats.periodKey(b, now)))
            if (!b.alertsEnabled || !settings.value.budgetAlerts) continue
            val msg = when (level) {
                100 -> "You've reached ${p.pct.roundToInt()}% — ${Money.format(p.spent, false)} of ${Money.format(b.amount, false)}."
                80 -> "80% used: only ${Money.format(p.remaining, false)} left."
                else -> "Half of your budget is used (${Money.format(p.spent, false)} of ${Money.format(b.amount, false)})."
            }
            notifier.post(Notifier.BUDGET, 2000 + b.id.toInt(), "${b.name} budget: $level%", msg, "budget")
        }
    }

    // ---------- Recurring + reminders ----------
    suspend fun runDaily(now: Long) {
        ensureSeeded()
        val day = 86_400_000L
        for (r in dao.allRecurring().filter { it.active }) {
            if (r.autoPost) {
                val dates = Recurrence.dueDates(r.nextDue, r.frequency, r.anchorDay, now)
                if (dates.isNotEmpty()) db.withTransaction {
                    dates.forEach { d ->
                        dao.insertTxn(Txn(amount = r.amount, timestamp = d, type = r.type, categoryId = r.categoryId, accountId = r.accountId,
                            merchant = r.merchant, paymentMethod = r.paymentMethod, note = "Recurring: ${r.title}", source = TxSource.RECURRING, recurringId = r.id))
                    }
                    dao.upsertRecurring(r.copy(nextDue = Recurrence.next(dates.last(), r.frequency, r.anchorDay)))
                }
            } else if (settings.value.reminders && r.nextDue - now <= r.remindDaysBefore * day && r.lastRemindedFor != r.nextDue) {
                val overdue = r.nextDue < now
                notifier.post(Notifier.REMIND, 3000 + r.id.toInt(), if (overdue) "Overdue: ${r.title}" else "Upcoming: ${r.title}",
                    "${Money.format(r.amount)} due ${Periods.fmtDay(r.nextDue)}. Mark it paid in Budget → Recurring.", "recurring")
                dao.upsertRecurring(r.copy(lastRemindedFor = r.nextDue))
            }
        }
        if (settings.value.reminders) for (g in dao.allGoals().filter { it.reminder && it.saved < it.target }) {
            if (now - g.lastReminderAt < 7 * day) continue
            val left = g.target - g.saved
            val days = g.deadline?.let { ((it - now) / day).coerceAtLeast(0) }
            val extra = if (days != null && days > 0) " — about ${Money.format(left / maxOf(1, days / 30), false)}/month for ${days} days" else ""
            notifier.post(Notifier.REMIND, 4000 + g.id.toInt(), "${g.emoji} ${g.name}", "${Money.format(left, false)} to go$extra.", "goals")
            dao.upsertGoal(g.copy(lastReminderAt = now))
        }
        checkBudgets(now)
    }

    /** Marks a remind-only recurring item as paid: records the transaction and advances the schedule. */
    suspend fun markRecurringPaid(r: Recurring, at: Long) = db.withTransaction {
        dao.insertTxn(Txn(amount = r.amount, timestamp = at, type = r.type, categoryId = r.categoryId, accountId = r.accountId, merchant = r.merchant,
            paymentMethod = r.paymentMethod, note = "Recurring: ${r.title}", source = TxSource.RECURRING, recurringId = r.id))
        dao.upsertRecurring(r.copy(nextDue = Recurrence.next(r.nextDue, r.frequency, r.anchorDay)))
    }

    // ---------- Import / export ----------
    suspend fun exportCsv(range: LongRange?): String {
        val t = dao.allTransactions().filter { range == null || it.timestamp in range }
        return CsvCodec.export(t, dao.allAccounts(), dao.allCategories())
    }

    data class ImportSummary(val added: Int, val duplicates: Int, val errors: List<String>)

    suspend fun importCsv(text: String): ImportSummary = db.withTransaction {
        val defAcc = defaultAccountId()
        val first = CsvCodec.import(text, dao.allAccounts(), dao.allCategories(), defAcc)
        first.newAccounts.forEach { dao.upsertAccount(Account(name = it, type = "BANK", colorIndex = 6)) }
        first.newCategories.forEach { (n, k) -> dao.upsertCategory(Category(name = n, kind = k, emoji = if (k == "INCOME") "💰" else "📦", colorIndex = 7)) }
        val parsed = if (first.newAccounts.isEmpty() && first.newCategories.isEmpty()) first
        else CsvCodec.import(text, dao.allAccounts(), dao.allCategories(), defAcc)
        val existing = dao.allTransactions()
        val keys = existing.map { Dedupe.importKey(it) }.toHashSet()
        val refs = existing.map { it.referenceId }.filter { it.isNotBlank() }.toHashSet()
        val fresh = parsed.txns.filter { t ->
            val k = Dedupe.importKey(t)
            val dup = k in keys || (t.referenceId.isNotBlank() && t.referenceId in refs)
            if (!dup) { keys += k; if (t.referenceId.isNotBlank()) refs += t.referenceId }
            !dup
        }
        dao.insertTxns(fresh)
        ImportSummary(fresh.size, parsed.txns.size - fresh.size, parsed.errors)
    }

    suspend fun snapshot() = Snapshot(dao.allAccounts(), dao.allCategories(), dao.allTransactions(), dao.allBudgets(), dao.allGoals(), dao.allRecurring())

    suspend fun backupJson(password: String?): String {
        val json = BackupCodec.encode(snapshot(), System.currentTimeMillis())
        return if (password.isNullOrEmpty()) json else BackupCodec.encrypt(json, password)
    }

    /** Replaces all data with the backup's contents (atomically — a bad file leaves existing data untouched). */
    suspend fun restore(text: String, password: String?) {
        val json = if (BackupCodec.isEncrypted(text)) BackupCodec.decrypt(text, password ?: throw com.moneyflow.pulse.domain.BackupPasswordException("This backup is password-protected")) else text
        val s = BackupCodec.decode(json)
        db.withTransaction {
            wipeTables()
            dao.putAccounts(s.accounts); dao.putCategories(s.categories); dao.putTxns(s.txns)
            dao.putBudgets(s.budgets); dao.putGoals(s.goals); dao.putRecurring(s.recurring)
        }
    }

    private suspend fun wipeTables() {
        dao.wipeTxns(); dao.wipeAccounts(); dao.wipeCategories(); dao.wipeBudgets(); dao.wipeGoals(); dao.wipeRecurring(); dao.wipePending()
    }

    suspend fun deleteAllData() { db.withTransaction { wipeTables() }; ensureSeeded() }
}
