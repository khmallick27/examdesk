package com.moneyflow.pulse.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FinanceDao {
    // Transactions
    @Query("SELECT * FROM transactions ORDER BY timestamp DESC, id DESC")
    fun transactions(): Flow<List<Txn>>

    @Query("SELECT * FROM transactions ORDER BY timestamp DESC, id DESC")
    suspend fun allTransactions(): List<Txn>

    @Query("SELECT * FROM transactions WHERE timestamp BETWEEN :from AND :to")
    suspend fun transactionsBetween(from: Long, to: Long): List<Txn>

    @Query("SELECT * FROM transactions WHERE referenceId = :ref AND referenceId != '' LIMIT 1")
    suspend fun byReference(ref: String): Txn?

    @Insert suspend fun insertTxn(t: Txn): Long
    @Insert suspend fun insertTxns(t: List<Txn>)
    @Update suspend fun updateTxn(t: Txn)
    @Delete suspend fun deleteTxn(t: Txn)

    // Accounts
    @Query("SELECT * FROM accounts ORDER BY id") fun accounts(): Flow<List<Account>>
    @Query("SELECT * FROM accounts ORDER BY id") suspend fun allAccounts(): List<Account>
    @Upsert suspend fun upsertAccount(a: Account): Long
    @Delete suspend fun deleteAccount(a: Account)
    @Query("SELECT COUNT(*) FROM transactions WHERE accountId = :id OR toAccountId = :id")
    suspend fun accountUsage(id: Long): Int

    // Categories
    @Query("SELECT * FROM categories ORDER BY kind DESC, parentId, name") fun categories(): Flow<List<Category>>
    @Query("SELECT * FROM categories") suspend fun allCategories(): List<Category>
    @Upsert suspend fun upsertCategory(c: Category): Long
    @Delete suspend fun deleteCategory(c: Category)
    @Query("UPDATE transactions SET categoryId = NULL WHERE categoryId = :id") suspend fun clearCategory(id: Long)
    @Query("UPDATE categories SET parentId = NULL WHERE parentId = :id") suspend fun orphanChildren(id: Long)

    // Budgets
    @Query("SELECT * FROM budgets ORDER BY categoryId IS NOT NULL, name") fun budgets(): Flow<List<Budget>>
    @Query("SELECT * FROM budgets") suspend fun allBudgets(): List<Budget>
    @Upsert suspend fun upsertBudget(b: Budget): Long
    @Delete suspend fun deleteBudget(b: Budget)

    // Goals
    @Query("SELECT * FROM goals ORDER BY id") fun goals(): Flow<List<Goal>>
    @Query("SELECT * FROM goals") suspend fun allGoals(): List<Goal>
    @Upsert suspend fun upsertGoal(g: Goal): Long
    @Delete suspend fun deleteGoal(g: Goal)

    // Recurring
    @Query("SELECT * FROM recurring ORDER BY nextDue") fun recurring(): Flow<List<Recurring>>
    @Query("SELECT * FROM recurring") suspend fun allRecurring(): List<Recurring>
    @Upsert suspend fun upsertRecurring(r: Recurring): Long
    @Delete suspend fun deleteRecurring(r: Recurring)

    // Pending detections
    @Query("SELECT * FROM pending ORDER BY timestamp DESC") fun pending(): Flow<List<PendingDetection>>
    @Query("SELECT * FROM pending") suspend fun allPending(): List<PendingDetection>
    @Insert suspend fun insertPending(p: PendingDetection): Long
    @Delete suspend fun deletePending(p: PendingDetection)

    // Restore / wipe
    @Query("DELETE FROM transactions") suspend fun wipeTxns()
    @Query("DELETE FROM accounts") suspend fun wipeAccounts()
    @Query("DELETE FROM categories") suspend fun wipeCategories()
    @Query("DELETE FROM budgets") suspend fun wipeBudgets()
    @Query("DELETE FROM goals") suspend fun wipeGoals()
    @Query("DELETE FROM recurring") suspend fun wipeRecurring()
    @Query("DELETE FROM pending") suspend fun wipePending()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putAccounts(a: List<Account>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putCategories(c: List<Category>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putTxns(t: List<Txn>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putBudgets(b: List<Budget>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putGoals(g: List<Goal>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun putRecurring(r: List<Recurring>)
}
