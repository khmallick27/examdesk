package com.moneyflow.pulse

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.moneyflow.pulse.data.Budget
import com.moneyflow.pulse.data.Goal
import com.moneyflow.pulse.data.PendingDetection
import com.moneyflow.pulse.data.Recurring
import com.moneyflow.pulse.data.TxSource
import com.moneyflow.pulse.data.TxType
import com.moneyflow.pulse.data.Txn
import com.moneyflow.pulse.domain.Periods
import com.moneyflow.pulse.ui.AppRoot
import com.moneyflow.pulse.ui.FinanceViewModel
import com.moneyflow.pulse.ui.theme.MoneyFlowTheme
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the real app UI (no mocks) with SYNTHETIC demo data and captures screenshots with Roborazzi.
 * Run `./gradlew recordRoborazziDebug` to write PNGs; a normal test run still checks the screens render and show the data.
 */
@OptIn(ExperimentalTestApi::class, ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h852dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val app: MoneyFlowApp get() = ApplicationProvider.getApplicationContext()
    private val dir = "build/screenshots"

    @Before fun seed() { runBlocking { seedData() } }

    private suspend fun seedData() {
        val repo = app.repo
        app.settings.update { it.copy(onboarded = true, autoDetect = true, detectMode = "REVIEW", enabledApps = setOf("com.phonepe.app", "com.google.android.apps.nbu.paisa.user")) }
        repo.deleteAllData()
        val dao = app.db.dao()
        val cats = dao.allCategories().associateBy { it.name }
        val acc = dao.allAccounts().associateBy { it.name }
        dao.upsertAccount(acc.getValue("Bank Account 1").copy(name = "SBI Savings", openingBalance = 4_250_000))
        dao.upsertAccount(acc.getValue("Cash").copy(openingBalance = 350_000))
        val bank = acc.getValue("Bank Account 1").id; val upi = acc.getValue("UPI").id; val cash = acc.getValue("Cash").id
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        fun t(daysAgo: Int, amt: Long, type: String, cat: String?, merchant: String, a: Long = upi, method: String = "UPI", src: String = TxSource.MANUAL, app: String = "") =
            Txn(amount = amt, timestamp = now - daysAgo * day - (daysAgo % 5) * 3_600_000L, type = type, categoryId = cat?.let { cats.getValue(it).id }, accountId = a,
                merchant = merchant, paymentMethod = method, source = src, sourceApp = app)
        val list = mutableListOf<Txn>()
        for (m in 0..5) {
            val base = m * 30
            list += t(base + Periods.date(now).dayOfMonth - 1, 6_500_000L + m * 50_000L, TxType.INCOME, "Salary", "Acme Technologies", bank, "Net Banking")
            list += t(base + 3, 1_800_000L, TxType.EXPENSE, "Rent", "House rent", bank, "Net Banking")
            list += t(base + 6, 240_000 + m * 9_000L, TxType.EXPENSE, "Groceries", "BigBasket")
            list += t(base + 9, 160_000 - m * 7_000L, TxType.EXPENSE, "Restaurants", "Barbeque Nation", method = "Credit Card")
            list += t(base + 12, 135_000L, TxType.EXPENSE, "Electricity", "WBSEDCL")
            list += t(base + 15, 300_000 + (m % 3) * 120_000L, TxType.EXPENSE, "Shopping", "Myntra")
            list += t(base + 18, 89_900L, TxType.EXPENSE, "Internet", "Airtel Xstream", bank)
        }
        list += t(0, 45_000, TxType.EXPENSE, "Food", "Swiggy", src = TxSource.NOTIFICATION, app = "PhonePe")
        list += t(0, 12_000, TxType.EXPENSE, "Travel", "Ola Auto", cash, "Cash", src = TxSource.VOICE)
        list += t(1, 250_000, TxType.EXPENSE, "Fuel", "Indian Oil", method = "Debit Card")
        list += t(1, 34_900, TxType.REFUND, "Shopping", "Myntra refund", src = TxSource.NOTIFICATION, app = "Google Pay")
        list += t(2, 1_200_000, TxType.INCOME, "Freelancing", "Upwork client", bank, "Net Banking")
        list += t(2, 500_000, TxType.TRANSFER, null, "", bank).copy(toAccountId = cash, paymentMethod = "Cash")
        list += t(4, 79_900, TxType.EXPENSE, "Entertainment", "PVR Cinemas")
        dao.insertTxns(list)
        val food = cats.getValue("Food").id; val shopping = cats.getValue("Shopping").id
        dao.upsertBudget(Budget(name = "Monthly spending", amount = 5_000_000))
        dao.upsertBudget(Budget(name = "Shopping", categoryId = shopping, amount = 450_000))
        dao.upsertBudget(Budget(name = "Food", categoryId = food, amount = 300_000, period = "WEEKLY"))
        dao.upsertGoal(Goal(name = "Emergency Fund", emoji = "🛟", target = 30_000_000, saved = 18_500_000, deadline = now + 240 * day, reminder = true, colorIndex = 3))
        dao.upsertGoal(Goal(name = "Goa Vacation", emoji = "🏖️", target = 6_000_000, saved = 2_100_000, deadline = now + 120 * day, colorIndex = 1))
        dao.upsertRecurring(Recurring(title = "House rent", type = TxType.EXPENSE, amount = 1_800_000, categoryId = cats.getValue("Rent").id, accountId = bank, nextDue = now + 3 * day, anchorDay = 5))
        dao.upsertRecurring(Recurring(title = "Salary", type = TxType.INCOME, amount = 6_500_000, categoryId = cats.getValue("Salary").id, accountId = bank, nextDue = now + 12 * day, autoPost = true, anchorDay = 1))
        dao.upsertRecurring(Recurring(title = "Home loan EMI", type = TxType.EXPENSE, amount = 2_245_000, categoryId = cats.getValue("EMI").id, accountId = bank, nextDue = now - day, anchorDay = 10))
        dao.insertPending(PendingDetection(amount = 34_000, type = TxType.EXPENSE, merchant = "Zomato", timestamp = now - 600_000, sourceApp = "Google Pay", referenceId = "433322211100",
            status = "SUCCESS", confidence = 70, explanation = "Amount ₹340 read from “₹340”. Expense because the text says “paid”. Reference ID 433322211100 captured. Source: Google Pay.",
            snippet = "Payment successful — You paid ₹340 to Zomato", paymentMethod = "UPI"))
    }

    private fun launch(theme: String = "light", palette: Int = 0) {
        rule.setContent {
            val vm: FinanceViewModel = viewModel()
            MoneyFlowTheme(theme, palette) { AppRoot(vm, null) {} }
        }
        rule.waitUntil(15_000) { rule.onAllNodesWithText("to review", substring = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    private fun tab(label: String) { rule.onAllNodesWithText(label).onFirst().performClick(); rule.waitForIdle() }
    private fun shot(name: String) = rule.onRoot().captureRoboImage("$dir/$name.png")
    private fun waitText(t: String) = rule.waitUntil(10_000) { rule.onAllNodes(hasText(t, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    @Test fun homeLight() { launch(); waitText("Total tracked balance"); waitText("to review"); shot("01-home-light") }
    @Test fun homeDark() { launch("dark"); waitText("Total tracked balance"); shot("02-home-dark") }
    @Test fun transactions() { launch(); tab("Transactions"); waitText("Swiggy"); shot("03-transactions") }
    @Test fun analytics() { launch(); tab("Analytics"); waitText("Income vs expense"); shot("04-analytics") }
    @Test fun budgets() { launch(); tab("Budget"); waitText("Monthly spending"); shot("05-budgets") }
    @Test fun goals() { launch(); tab("Budget"); tab("🎯 Goals"); waitText("Emergency Fund"); shot("06-goals") }
    @Test fun recurring() { launch(); tab("Budget"); tab("🔄 Recurring"); waitText("Home loan EMI"); shot("07-recurring") }
    @Test fun settings() { launch(); tab("Settings"); waitText("Appearance"); shot("08-settings") }
    @Test fun reviewInbox() { launch(); tab("Settings"); tab("Review inbox"); waitText("Zomato"); shot("09-review-inbox") }
    @Test fun autoDetect() { launch(); tab("Settings"); tab("Payment notification detection"); waitText("Notification access"); shot("10-auto-detect") }
    @Test fun addTransactionSheet() {
        launch(); rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Add transaction")).onFirst().performClick()
        waitText("Payment method"); rule.waitForIdle(); captureScreenRoboImage("$dir/11-add-transaction.png")
    }
    @Test fun oceanPaletteDark() { launch("dark", 1); tab("Analytics"); waitText("Spending by category"); shot("12-analytics-ocean-dark") }

    @Config(qualifiers = "w320dp-h640dp-mdpi")
    @Test fun smallPhone() { launch(); waitText("Total tracked balance"); shot("13-small-phone-320dp") }

    @Config(qualifiers = "w393dp-h2200dp-xxhdpi")
    @Test fun analyticsFullPage() { launch(); tab("Analytics"); waitText("Income vs expense"); shot("14-analytics-full") }
}
