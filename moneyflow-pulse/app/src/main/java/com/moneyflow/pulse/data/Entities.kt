package com.moneyflow.pulse.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** All money is stored as paise (Long) so sums never suffer floating-point drift. */

object TxType {
    const val INCOME = "INCOME"
    const val EXPENSE = "EXPENSE"
    const val TRANSFER = "TRANSFER"
    /** Refunds / reversals: money back for an earlier expense. Reduces net spending, is not income. */
    const val REFUND = "REFUND"
    val all = listOf(EXPENSE, INCOME, TRANSFER, REFUND)
}

object TxSource {
    const val MANUAL = "MANUAL"
    const val VOICE = "VOICE"
    const val NOTIFICATION = "NOTIFICATION"
    const val IMPORT = "IMPORT"
    const val RECURRING = "RECURRING"
}

val PAYMENT_METHODS = listOf("UPI", "Cash", "Debit Card", "Credit Card", "Net Banking", "Wallet", "Cheque", "Other")

@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** CASH, BANK, UPI, WALLET, CREDIT_CARD */
    val type: String,
    val openingBalance: Long = 0,
    val colorIndex: Int = 0,
    val archived: Boolean = false,
)

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** EXPENSE or INCOME (refunds use expense categories) */
    val kind: String,
    val emoji: String,
    val colorIndex: Int,
    val parentId: Long? = null,
)

@Entity(
    tableName = "transactions",
    indices = [Index("timestamp"), Index("referenceId"), Index("categoryId"), Index("accountId")],
)
data class Txn(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Long,
    val timestamp: Long,
    val type: String,
    val categoryId: Long? = null,
    val accountId: Long,
    /** Destination account for TRANSFER */
    val toAccountId: Long? = null,
    val merchant: String = "",
    val paymentMethod: String = "UPI",
    val note: String = "",
    val source: String = TxSource.MANUAL,
    /** App label that produced an auto-detected entry */
    val sourceApp: String = "",
    val referenceId: String = "",
    val recurringId: Long? = null,
)

@Entity(tableName = "budgets")
data class Budget(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** null = overall spending budget */
    val categoryId: Long? = null,
    val amount: Long,
    /** DAILY, WEEKLY, MONTHLY, CUSTOM */
    val period: String = "MONTHLY",
    val customStart: Long? = null,
    val customEnd: Long? = null,
    val alertsEnabled: Boolean = true,
    /** highest threshold (0/50/80/100) already alerted for [alertPeriodKey] */
    val lastAlertLevel: Int = 0,
    val alertPeriodKey: String = "",
)

@Entity(tableName = "goals")
data class Goal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val emoji: String,
    val target: Long,
    val saved: Long = 0,
    val deadline: Long? = null,
    val reminder: Boolean = false,
    val colorIndex: Int = 0,
    val lastReminderAt: Long = 0,
)

@Entity(tableName = "recurring")
data class Recurring(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val type: String,
    val amount: Long,
    val categoryId: Long?,
    val accountId: Long,
    val merchant: String = "",
    val paymentMethod: String = "UPI",
    /** DAILY, WEEKLY, MONTHLY, YEARLY */
    val frequency: String = "MONTHLY",
    val nextDue: Long,
    /** true = add the transaction automatically on the due date; false = remind only */
    val autoPost: Boolean = false,
    val remindDaysBefore: Int = 1,
    val active: Boolean = true,
    val lastRemindedFor: Long = 0,
    /** Day-of-month the schedule started on, so a 31st salary returns to the 31st after February. */
    val anchorDay: Int = 0,
)

/** A transaction detected from a payment notification that is waiting for the user's approval. */
@Entity(tableName = "pending")
data class PendingDetection(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Long,
    val type: String,
    val merchant: String,
    val timestamp: Long,
    val sourceApp: String,
    val referenceId: String,
    /** SUCCESS or PENDING */
    val status: String,
    val confidence: Int,
    val explanation: String,
    /** The transaction notification's own text (only for detected transactions, deleted once decided). */
    val snippet: String,
    val paymentMethod: String,
)
