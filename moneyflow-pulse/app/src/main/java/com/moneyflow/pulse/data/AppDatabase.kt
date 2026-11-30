package com.moneyflow.pulse.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.withTransaction

@Database(
    entities = [Account::class, Category::class, Txn::class, Budget::class, Goal::class, Recurring::class, PendingDetection::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): FinanceDao

    companion object {
        fun build(context: Context, name: String? = "moneyflow.db"): AppDatabase {
            val b = if (name == null) Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            else Room.databaseBuilder(context, AppDatabase::class.java, name)
            return b.build()
        }
    }
}

object Defaults {
    val accounts = listOf(
        Account(name = "Cash", type = "CASH", colorIndex = 4),
        Account(name = "Bank Account 1", type = "BANK", colorIndex = 0),
        Account(name = "Bank Account 2", type = "BANK", colorIndex = 1),
        Account(name = "UPI", type = "UPI", colorIndex = 2),
        Account(name = "Wallet", type = "WALLET", colorIndex = 3),
        Account(name = "Credit Card", type = "CREDIT_CARD", colorIndex = 5),
    )

    val expense = listOf(
        "Groceries" to "🛒", "Shopping" to "🛍️", "Restaurants" to "🍽️", "Food" to "🍔", "Travel" to "✈️",
        "Fuel" to "⛽", "Electricity" to "💡", "Internet" to "🌐", "Mobile Recharge" to "📱", "Rent" to "🏠",
        "Medical" to "💊", "Education" to "🎓", "EMI" to "🏦", "Entertainment" to "🎬", "Insurance" to "🛡️",
        "Miscellaneous" to "📦",
    )
    val income = listOf(
        "Salary" to "💼", "Business" to "🏢", "Freelancing" to "💻", "Interest" to "📈",
        "Cashback" to "🎁", "Refund" to "↩️", "Other Income" to "💰",
    )

    val categories: List<Category>
        get() = expense.mapIndexed { i, (n, e) -> Category(name = n, kind = "EXPENSE", emoji = e, colorIndex = i) } +
            income.mapIndexed { i, (n, e) -> Category(name = n, kind = "INCOME", emoji = e, colorIndex = i + 3) }

    /** Seeds default accounts/categories once, when the database is empty. */
    suspend fun seedIfEmpty(db: AppDatabase) = db.withTransaction {
        val dao = db.dao()
        if (dao.allAccounts().isEmpty()) accounts.forEach { dao.upsertAccount(it) }
        if (dao.allCategories().isEmpty()) categories.forEach { dao.upsertCategory(it) }
    }
}
