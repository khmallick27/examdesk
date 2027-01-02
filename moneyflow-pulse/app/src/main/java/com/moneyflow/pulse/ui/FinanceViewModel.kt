package com.moneyflow.pulse.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.moneyflow.pulse.MoneyFlowApp
import com.moneyflow.pulse.data.Account
import com.moneyflow.pulse.data.AppSettings
import com.moneyflow.pulse.data.Budget
import com.moneyflow.pulse.data.Category
import com.moneyflow.pulse.data.Goal
import com.moneyflow.pulse.data.PendingDetection
import com.moneyflow.pulse.data.Recurring
import com.moneyflow.pulse.data.Repository
import com.moneyflow.pulse.data.SettingsStore
import com.moneyflow.pulse.data.Txn
import com.moneyflow.pulse.domain.RuleInsights
import com.moneyflow.pulse.domain.Stats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FinanceViewModel(app: Application) : AndroidViewModel(app) {
    private val mf = app as MoneyFlowApp
    val repo: Repository = mf.repo
    val settingsStore: SettingsStore = mf.settings
    val settings: StateFlow<AppSettings> = settingsStore.state

    private fun <T> state(f: kotlinx.coroutines.flow.Flow<T>, init: T) = f.stateIn(viewModelScope, SharingStarted.Eagerly, init)

    val txns = state(repo.transactions, emptyList())
    val accounts = state(repo.accounts, emptyList())
    val categories = state(repo.categories, emptyList())
    val budgets = state(repo.budgets, emptyList())
    val goals = state(repo.goals, emptyList())
    val recurring = state(repo.recurring, emptyList())
    val pending = state(repo.pending, emptyList())

    val dashboard = state(combine(accounts, categories, txns) { a, c, t -> Stats.dashboard(a, c, t, System.currentTimeMillis()) }, null)
    val insights = state(combine(txns, categories, budgets) { t, c, b -> RuleInsights.insights(t, c, b, System.currentTimeMillis()) }, emptyList())

    /** One-shot user messages (snackbars). */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    fun say(m: String) { messages.tryEmit(m) }

    private fun io(okMsg: String? = null, block: suspend () -> Unit) = viewModelScope.launch(Dispatchers.IO) {
        try { block(); okMsg?.let(::say) } catch (e: Exception) { say(e.message ?: "Something went wrong") }
    }

    fun saveTxn(t: Txn) = io(if (t.id == 0L) "Transaction saved" else "Transaction updated") { repo.saveTxn(t) }
    fun deleteTxn(t: Txn) = deleteWithUndo(t)
    /** Deleted transactions are offered back through a snackbar "Undo". */
    val deleted = MutableSharedFlow<Txn>(extraBufferCapacity = 4)
    fun deleteWithUndo(t: Txn) = io { repo.deleteTxn(t); deleted.tryEmit(t) }
    fun restoreTxn(t: Txn) = io { repo.saveTxn(t.copy(id = 0)) }
    fun approve(p: PendingDetection, t: Txn) = io("Added to transactions") { repo.approve(p, t) }
    fun reject(p: PendingDetection) = io("Dismissed") { repo.reject(p) }
    fun approveAll() = io { say("Added ${repo.approveAll()} transaction(s)") }
    /** Scans the SMS inbox for bank alerts not processed yet and reports what was found. */
    fun scanSms() = io {
        val c = com.moneyflow.pulse.notify.SmsInbox.catchUp(mf)
        val saved = c[com.moneyflow.pulse.data.DetectOutcome.SAVED] ?: 0
        val review = c[com.moneyflow.pulse.data.DetectOutcome.REVIEW] ?: 0
        val dup = (c[com.moneyflow.pulse.data.DetectOutcome.DUPLICATE] ?: 0) + (c[com.moneyflow.pulse.data.DetectOutcome.MERGED] ?: 0)
        say(if (saved + review + dup == 0) "No new bank transactions found in SMS" else "Bank SMS: $saved saved, $review to review, $dup already recorded")
    }
    fun quickApprove(p: PendingDetection) = io("Added to transactions") { repo.approve(p, repo.pendingAsTxn(p)) }
    suspend fun pendingAsTxn(p: PendingDetection) = repo.pendingAsTxn(p)
    suspend fun guessCategory(merchant: String, type: String) = repo.guessCategory(merchant, type)
    suspend fun defaultAccountId() = repo.defaultAccountId()

    fun saveAccount(a: Account) = io("Account saved") { repo.saveAccount(a) }
    fun deleteAccount(a: Account) = io { say(if (repo.deleteAccount(a)) "Account deleted" else "Account has history, so it was archived") }
    fun saveCategory(c: Category) = io("Category saved") { repo.saveCategory(c) }
    fun deleteCategory(c: Category) = io("Category deleted") { repo.deleteCategory(c) }
    fun saveBudget(b: Budget) = io("Budget saved") { repo.saveBudget(b) }
    fun deleteBudget(b: Budget) = io("Budget deleted") { repo.deleteBudget(b) }
    fun saveGoal(g: Goal) = io("Goal saved") { repo.saveGoal(g) }
    fun deleteGoal(g: Goal) = io("Goal deleted") { repo.deleteGoal(g) }
    fun saveRecurring(r: Recurring) = io("Recurring item saved") { repo.saveRecurring(r) }
    fun deleteRecurring(r: Recurring) = io("Recurring item deleted") { repo.deleteRecurring(r) }
    fun markPaid(r: Recurring) = io("Recorded and moved to next due date") { repo.markRecurringPaid(r, System.currentTimeMillis()) }

    fun updateSettings(f: (AppSettings) -> AppSettings) = settingsStore.update(f)
    fun deleteAll() = io("All data deleted") { repo.deleteAllData() }
}
