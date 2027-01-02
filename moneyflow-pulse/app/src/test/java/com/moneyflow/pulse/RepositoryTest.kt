package com.moneyflow.pulse

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.moneyflow.pulse.data.AppDatabase
import com.moneyflow.pulse.data.Budget
import com.moneyflow.pulse.data.DetectOutcome
import com.moneyflow.pulse.data.Recurring
import com.moneyflow.pulse.data.Repository
import com.moneyflow.pulse.data.SettingsStore
import com.moneyflow.pulse.data.TxSource
import com.moneyflow.pulse.data.TxType
import com.moneyflow.pulse.data.Txn
import com.moneyflow.pulse.domain.Periods
import com.moneyflow.pulse.domain.Stats
import com.moneyflow.pulse.domain.SupportedApps
import com.moneyflow.pulse.notify.Notifier
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

class FakeNotifier(ctx: Context) : Notifier(ctx) {
    val posted = mutableListOf<Triple<String, String, String>>()
    override fun post(channel: String, id: Int, title: String, text: String, open: String) { posted += Triple(channel, title, text) }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class RepositoryTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsStore
    private lateinit var notifier: FakeNotifier
    private lateinit var repo: Repository
    private val phonepe = SupportedApps.byPkg("com.phonepe.app")!!
    private val sms = SupportedApps.byPkg("com.google.android.apps.messaging")!!
    private val now = System.currentTimeMillis()

    private fun open() {
        db = AppDatabase.build(ctx, "test.db")
        notifier = FakeNotifier(ctx)
        repo = Repository(db, settings, notifier)
    }

    @Before fun setUp() = runBlocking {
        ctx.deleteDatabase("test.db")
        settings = SettingsStore(ctx)
        open(); repo.ensureSeeded()
    }

    @After fun tearDown() { db.close() }

    private suspend fun all() = db.dao().allTransactions()
    private suspend fun cat(name: String) = db.dao().allCategories().first { it.name == name }.id
    private suspend fun acc(type: String) = db.dao().allAccounts().first { it.type == type }.id

    @Test fun defaultsAreSeeded() = runBlocking {
        val cats = db.dao().allCategories().map { it.name }
        listOf("Groceries", "Shopping", "Restaurants", "Food", "Travel", "Fuel", "Electricity", "Internet", "Mobile Recharge", "Rent", "Medical", "Education", "EMI", "Entertainment", "Miscellaneous",
            "Salary", "Business", "Freelancing", "Interest", "Cashback", "Refund", "Other Income").forEach { assertTrue(it, it in cats) }
        assertEquals(listOf("Cash", "Bank Account 1", "Bank Account 2", "UPI", "Wallet", "Credit Card"), db.dao().allAccounts().map { it.name })
        repo.ensureSeeded(); assertEquals(6, db.dao().allAccounts().size) // idempotent
    }

    @Test fun crudAndPersistenceAcrossRestart() = runBlocking {
        val id = repo.saveTxn(Txn(amount = 45_000, timestamp = now, type = TxType.EXPENSE, categoryId = cat("Restaurants"), accountId = acc("UPI"), merchant = "Barbeque Nation"))
        repo.saveTxn(all().first { it.id == id }.copy(amount = 47_500, note = "with tip"))
        repo.saveTxn(Txn(amount = 3_500_000, timestamp = now, type = TxType.INCOME, categoryId = cat("Salary"), accountId = acc("BANK")))
        val toDelete = repo.saveTxn(Txn(amount = 100, timestamp = now, type = TxType.EXPENSE, accountId = acc("CASH")))
        repo.deleteTxn(all().first { it.id == toDelete })
        db.close(); open() // simulate app restart
        val t = all()
        assertEquals(2, t.size)
        assertEquals(47_500L, t.first { it.id == id }.amount); assertEquals("with tip", t.first { it.id == id }.note)
        assertEquals(3_500_000L - 47_500L, Stats.totalBalance(db.dao().allAccounts(), t))
        assertEquals(t, repo.transactions.first())
    }

    @Test fun rejectsInvalidTransactions() = runBlocking {
        val a = acc("CASH")
        assertTrue(runCatching { repo.saveTxn(Txn(amount = 0, timestamp = now, type = TxType.EXPENSE, accountId = a)) }.isFailure)
        assertTrue(runCatching { repo.saveTxn(Txn(amount = 10, timestamp = now, type = TxType.TRANSFER, accountId = a, toAccountId = a)) }.isFailure)
    }

    @Test fun reviewFirstModeSendsToInbox() = runBlocking {
        settings.update { it.copy(detectMode = "REVIEW") }
        assertEquals(DetectOutcome.REVIEW, repo.processNotification(phonepe, "Payment Successful", "Paid ₹250 to Swiggy. UPI Ref No. 412345678901", now))
        assertTrue(all().isEmpty())
        val p = db.dao().allPending().single()
        assertEquals(25_000L, p.amount); assertTrue(p.explanation.isNotBlank())
        assertEquals("New transaction to review", notifier.posted.last().second)
        repo.approve(p, repo.pendingAsTxn(p))
        assertEquals(1, all().size); assertTrue(db.dao().allPending().isEmpty())
        assertEquals(cat("Food"), all().single().categoryId) // "Swiggy" keyword → Food
    }

    @Test fun automaticModeSavesAndDeduplicatesAcrossApps() = runBlocking {
        settings.update { it.copy(detectMode = "AUTO") }
        assertEquals(DetectOutcome.SAVED, repo.processNotification(phonepe, "Payment Successful", "Paid ₹1,200 to Zomato successfully", now))
        val saved = all().single()
        assertEquals(TxSource.NOTIFICATION, saved.source); assertEquals("PhonePe", saved.sourceApp); assertEquals(acc("UPI"), saved.accountId)
        // the bank SMS for the same payment 2 minutes later must not create a second entry, but adds the reference
        assertEquals(DetectOutcome.DUPLICATE, repo.processNotification(sms, "AX-HDFCBK", "Rs 1,200.00 debited from A/c XX1234 to VPA zomato@hdfcbank (UPI Ref No 433322211100). Avl Bal Rs 25,430.55", now + 120_000))
        assertEquals(1, all().size); assertEquals("433322211100", all().single().referenceId)
    }

    @Test fun failedPromoAndPendingHandling() = runBlocking {
        settings.update { it.copy(detectMode = "AUTO", ignoredFailed = 0) }
        assertEquals(DetectOutcome.FAILED_IGNORED, repo.processNotification(phonepe, "Payment failed", "Payment of ₹750 to Airtel failed", now))
        assertEquals(1, settings.value.ignoredFailed)
        assertEquals(DetectOutcome.IGNORED, repo.processNotification(phonepe, "Offer", "Get flat ₹100 cashback on bills! Offer ends soon", now))
        assertEquals(DetectOutcome.REVIEW, repo.processNotification(phonepe, "Pending", "Payment of ₹2,000 to Ravi Electricals is pending", now))
        assertTrue(all().isEmpty()); assertEquals(1, db.dao().allPending().size)
    }

    @Test fun manualEntryMakesDetectionAPossibleDuplicate() = runBlocking {
        settings.update { it.copy(detectMode = "AUTO") }
        repo.saveTxn(Txn(amount = 45_000, timestamp = now, type = TxType.EXPENSE, accountId = acc("CASH"), merchant = "Cafe"))
        assertEquals(DetectOutcome.REVIEW, repo.processNotification(phonepe, "Paid", "Paid ₹450 to Cafe Coffee Day. UPI Ref 512345678901", now + 60_000))
        assertTrue(db.dao().allPending().single().explanation.startsWith("⚠️ Possible duplicate"))
    }

    @Test fun refundIsRecordedAsRefund() = runBlocking {
        settings.update { it.copy(detectMode = "AUTO") }
        repo.processNotification(phonepe, "Refund", "Refund of ₹349 from Myntra has been credited to your account. Ref 778899001122", now)
        val t = all().single(); assertEquals(TxType.REFUND, t.type)
        assertEquals(34_900L, Stats.totalBalance(db.dao().allAccounts(), all()))
    }

    @Test fun recurringIsNotCountedTwice() = runBlocking {
        settings.update { it.copy(detectMode = "AUTO") }
        val day = 86_400_000L
        // auto-posting schedule: posted by the daily job, then the real UPI notification arrives
        repo.saveRecurring(Recurring(title = "Internet", type = TxType.EXPENSE, amount = 59_900, categoryId = cat("Internet"), accountId = acc("BANK"), nextDue = now - day, autoPost = true))
        repo.runDaily(now)
        assertEquals(1, all().size)
        assertEquals(DetectOutcome.MERGED, repo.processNotification(phonepe, "Paid", "Paid ₹599 to Airtel Broadband. UPI Ref 600000000001", now))
        assertEquals(1, all().size); assertEquals("600000000001", all().single().referenceId)
        // remind-only schedule due in 2 days: the detected payment is linked and the schedule advances
        val rentDue = now + 2 * day
        repo.saveRecurring(Recurring(title = "Rent", type = TxType.EXPENSE, amount = 1_500_000, categoryId = cat("Rent"), accountId = acc("BANK"), nextDue = rentDue))
        assertEquals(DetectOutcome.SAVED, repo.processNotification(phonepe, "Paid", "Paid ₹15,000 to Mr Landlord. UPI Ref 600000000002", now))
        val rent = all().first { it.amount == 1_500_000L }
        assertEquals(cat("Rent"), rent.categoryId)
        val sched = db.dao().allRecurring().first { it.title == "Rent" }
        assertEquals(rent.recurringId, sched.id); assertTrue(sched.nextDue > rentDue + 25 * day)
    }

    @Test fun dailyJobPostsMissedRecurringAndRemindsOnce() = runBlocking {
        val day = 86_400_000L
        val start = Periods.start(Periods.date(now).minusMonths(2))
        repo.saveRecurring(Recurring(title = "Salary", type = TxType.INCOME, amount = 3_500_000, categoryId = cat("Salary"), accountId = acc("BANK"), nextDue = start, autoPost = true))
        repo.saveRecurring(Recurring(title = "Electricity", type = TxType.EXPENSE, amount = 120_000, categoryId = cat("Electricity"), accountId = acc("BANK"), nextDue = now + day / 2, remindDaysBefore = 1))
        repo.runDaily(now)
        assertEquals(3, all().count { it.source == TxSource.RECURRING })
        assertTrue(db.dao().allRecurring().first { it.title == "Salary" }.nextDue > now)
        assertEquals(1, notifier.posted.count { it.second.contains("Electricity") })
        repo.runDaily(now + 1000)
        assertEquals(3, all().count { it.source == TxSource.RECURRING }) // nothing posted twice
        assertEquals(1, notifier.posted.count { it.second.contains("Electricity") }) // reminder not repeated
    }

    @Test fun budgetAlertsAt50And80And100OncePerLevel() = runBlocking {
        repo.saveBudget(Budget(name = "Food", categoryId = cat("Food"), amount = 100_000))
        suspend fun spend(v: Long) = repo.saveTxn(Txn(amount = v, timestamp = now, type = TxType.EXPENSE, categoryId = cat("Food"), accountId = acc("UPI")))
        spend(30_000); assertTrue(notifier.posted.none { it.first == Notifier.BUDGET })
        spend(25_000); assertEquals("Food budget: 50%", notifier.posted.last().second)
        spend(1_000); assertEquals(1, notifier.posted.count { it.first == Notifier.BUDGET })
        spend(30_000); assertEquals("Food budget: 80%", notifier.posted.last().second)
        spend(20_000); assertEquals("Food budget: 100%", notifier.posted.last().second)
        assertEquals(3, notifier.posted.count { it.first == Notifier.BUDGET })
    }

    @Test fun budgetAlertsRespectSetting() = runBlocking {
        settings.update { it.copy(budgetAlerts = false) }
        repo.saveBudget(Budget(name = "All", amount = 1_000))
        repo.saveTxn(Txn(amount = 5_000, timestamp = now, type = TxType.EXPENSE, accountId = acc("UPI")))
        assertTrue(notifier.posted.isEmpty())
        settings.update { it.copy(budgetAlerts = true) }
    }

    @Test fun csvImportSkipsDuplicatesOnSecondRun() = runBlocking {
        repo.saveTxn(Txn(amount = 12_345, timestamp = now, type = TxType.EXPENSE, categoryId = cat("Fuel"), accountId = acc("CASH"), merchant = "HP Petrol"))
        val csv = repo.exportCsv(null)
        assertEquals(0, repo.importCsv(csv).added) // same data → all duplicates
        val r = repo.importCsv("Date,Time,Type,Amount,Category,Account,Merchant\n2026-11-02,10:30,EXPENSE,250.00,Pets,Kotak Savings,Pet Shop\n2026-11-02,10:30,EXPENSE,250.00,Pets,Kotak Savings,Pet Shop\n")
        assertEquals(1, r.added); assertEquals(1, r.duplicates)
        assertTrue(db.dao().allCategories().any { it.name == "Pets" }); assertTrue(db.dao().allAccounts().any { it.name == "Kotak Savings" })
        val imported = all().first { it.merchant == "Pet Shop" }
        assertEquals(db.dao().allCategories().first { it.name == "Pets" }.id, imported.categoryId)
    }

    @Test fun jsonBackupRestoreWithPassword() = runBlocking {
        repo.saveTxn(Txn(amount = 99_900, timestamp = now, type = TxType.EXPENSE, accountId = acc("UPI"), merchant = "Book shop"))
        repo.saveBudget(Budget(name = "All", amount = 1_000_000))
        val backup = repo.backupJson("pass123")
        repo.deleteAllData()
        assertTrue(all().isEmpty()); assertEquals(6, db.dao().allAccounts().size)
        assertTrue(runCatching { repo.restore(backup, "nope") }.isFailure)
        assertTrue(all().isEmpty()) // failed restore leaves data untouched
        repo.restore(backup, "pass123")
        assertEquals("Book shop", all().single().merchant); assertEquals(1, db.dao().allBudgets().size)
    }

    @Test fun notificationPermissionDeniedIsSilent() {
        val app = ctx as Application
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val real = Notifier(ctx)
        assertFalse(real.canPost())
        real.post(Notifier.BUDGET, 1, "t", "x") // must not throw
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(real.canPost())
    }

    @Test fun manifestRequestsNoNetworkPermissionsAndSmsIsOptIn() {
        val info = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
        val perms = info.requestedPermissions?.toList().orEmpty()
        listOf(Manifest.permission.INTERNET, Manifest.permission.READ_CONTACTS, Manifest.permission.RECORD_AUDIO, Manifest.permission.ACCESS_FINE_LOCATION)
            .forEach { assertFalse("$it must not be requested: $perms", it in perms) }
        val sms = Manifest.permission.READ_SMS in perms && Manifest.permission.RECEIVE_SMS in perms
        assertEquals("SMS permissions only in the full build", BuildConfig.SMS_ENABLED, sms)
        if (!BuildConfig.SMS_ENABLED) assertFalse(Manifest.permission.RECEIVE_SMS in perms || Manifest.permission.READ_SMS in perms)
        assertFalse("SMS reading must be off until the user turns it on", SettingsStore(ctx).value.smsDetect)
    }

    // ---------- Bank SMS ----------
    private val sbiDebit = Repository.SmsRow("VM-SBIUPI", "Dear UPI user A/C X1234 debited by 250.0 on date 30Nov26 trf to SWIGGY Refno 433312345678. -SBI", now)

    @Test fun bankSmsIsRecordedAndPersonalSmsIgnored() = runBlocking {
        settings.update { it.copy(detectMode = "AUTO") }
        assertEquals(DetectOutcome.SAVED, repo.processSms(sbiDebit))
        val t = all().single(); assertEquals(25_000L, t.amount); assertEquals("SMS VM-SBIUPI", t.sourceApp); assertEquals(cat("Food"), t.categoryId)
        assertEquals(null, repo.processSms(Repository.SmsRow("+919876543210", "I paid Rs 500 to the shop, send it back", now)))
        assertEquals(1, all().size)
    }

    @Test fun inboxScanSkipsOtpsPromosAndNeverRepeats() = runBlocking {
        settings.update { it.copy(detectMode = "AUTO") }
        val rows = listOf(
            sbiDebit.copy(date = now - 3 * 86_400_000L),
            Repository.SmsRow("AX-HDFCBK", "123456 is your OTP for a transaction of Rs 5,000 at Amazon. Do not share.", now - 2 * 86_400_000L),
            Repository.SmsRow("AX-HDFCBK", "Pre-approved loan of Rs 2,00,000 waiting for you. Apply now", now - 86_400_000L),
            Repository.SmsRow("9876543210", "Received Rs 500 from me, reply when you get it", now),
        )
        val first = repo.importSms(rows)
        assertEquals(1, first[DetectOutcome.SAVED]); assertEquals(1, all().size)
        assertTrue("second scan finds nothing new", repo.importSms(rows).isEmpty())
        assertEquals(1, all().size)
        // a newer SMS after the scan is processed
        assertEquals(1, repo.importSms(rows + Repository.SmsRow("AX-HDFCBK", "Sent Rs.99.00 From HDFC Bank A/C *1234 To ZEPTO On 30/11/26 Ref 433312345699", now + 60_000))[DetectOutcome.SAVED])
    }

    @Test fun appAlertAndBankSmsForOnePaymentGiveOneReviewItem() = runBlocking {
        settings.update { it.copy(detectMode = "REVIEW") }
        assertEquals(DetectOutcome.REVIEW, repo.processNotification(phonepe, "Payment Successful", "Paid ₹250 to Swiggy. UPI Ref No. 433312345678", now))
        assertEquals(DetectOutcome.DUPLICATE, repo.processSms(sbiDebit.copy(date = now + 90_000)))
        assertEquals(1, db.dao().allPending().size)
    }

    @Test fun approveAllAddsEveryWaitingItem() = runBlocking {
        settings.update { it.copy(detectMode = "REVIEW") }
        repo.processNotification(phonepe, "Paid", "Paid ₹250 to Swiggy. UPI Ref No. 433312345678", now)
        repo.processNotification(phonepe, "Received", "Received ₹1,500 from Rahul Kumar. UPI Ref 433312345611", now)
        assertEquals(2, repo.approveAll())
        assertEquals(2, all().size); assertTrue(db.dao().allPending().isEmpty())
    }

    @Test fun unlistedAppsNeedStrongerEvidenceToAutoSave() = runBlocking {
        settings.update { it.copy(detectMode = "AUTO") }
        val other = com.moneyflow.pulse.domain.SupportedApp("com.example.wallet", "Example Wallet", "OTHER")
        // scores exactly the auto-save bar from a listed app, so the unlisted-app penalty sends it to review
        assertEquals(DetectOutcome.SAVED, repo.processNotification(phonepe, "Paid", "Paid ₹1,200 to Zomato successfully", now))
        assertEquals(DetectOutcome.REVIEW, repo.processNotification(other, "Paid", "Paid ₹300 to Dominos successfully", now + 3_600_000))
    }
}
