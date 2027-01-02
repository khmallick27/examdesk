package com.moneyflow.pulse.ui

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognizerIntent
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.moneyflow.pulse.data.Txn
import com.moneyflow.pulse.data.TxSource
import com.moneyflow.pulse.domain.VoiceParser
import com.moneyflow.pulse.notify.Notifier
import com.moneyflow.pulse.ui.screens.AccountsScreen
import com.moneyflow.pulse.ui.screens.AnalyticsScreen
import com.moneyflow.pulse.ui.screens.AutoDetectScreen
import com.moneyflow.pulse.ui.screens.BudgetScreen
import com.moneyflow.pulse.ui.screens.CategoriesScreen
import com.moneyflow.pulse.ui.screens.HomeScreen
import com.moneyflow.pulse.ui.screens.ReviewScreen
import com.moneyflow.pulse.ui.screens.SettingsScreen
import com.moneyflow.pulse.ui.screens.TransactionsScreen
import com.moneyflow.pulse.ui.screens.EditorRequest
import com.moneyflow.pulse.ui.screens.TxnEditorSheet
import com.moneyflow.pulse.ui.theme.LocalPalette
import com.moneyflow.pulse.ui.theme.MoneyFlowTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    private val unlocked = MutableStateFlow(false)
    private val openRoute = MutableStateFlow<String?>(null)
    private var stoppedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        openRoute.value = intent.getStringExtra(Notifier.EXTRA_OPEN)
        setContent {
            val vm: FinanceViewModel = viewModel()
            val s by vm.settings.collectAsState()
            val isUnlocked by unlocked.collectAsState()
            LaunchedEffect(s.appLock) {
                if (s.appLock) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                if (s.appLock && !unlocked.value) authenticate() else if (!s.appLock) unlocked.value = true
            }
            MoneyFlowTheme(s.theme, s.palette) {
                if (s.appLock && !isUnlocked) LockScreen { authenticate() }
                else AppRoot(vm, openRoute.collectAsState().value) { openRoute.value = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(Notifier.EXTRA_OPEN)?.let { openRoute.value = it }
    }

    override fun onStop() { super.onStop(); stoppedAt = SystemClock.elapsedRealtime() }

    override fun onStart() {
        super.onStart()
        // Re-lock after 60 s in the background.
        if (stoppedAt != 0L && SystemClock.elapsedRealtime() - stoppedAt > 60_000) {
            unlocked.value = false
            if (getSharedPreferences("settings", MODE_PRIVATE).getBoolean("appLock", false)) authenticate()
        }
    }

    fun authenticate() {
        val allowed = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) {
            // No screen lock set up on the device: nothing to verify against, so don't lock the user out of their data.
            unlocked.value = true; return
        }
        val prompt = BiometricPrompt(this, mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { unlocked.value = true }
        })
        prompt.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock MoneyFlow Pulse").setSubtitle("Use fingerprint, face or screen lock").setAllowedAuthenticators(allowed).build())
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    Box(Modifier.fillMaxSize().background(LocalPalette.current.gradient), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("💸", fontSize = 64.sp)
            Text("MoneyFlow Pulse", style = MaterialTheme.typography.headlineMedium, color = Color.White)
            Spacer(Modifier.height(24.dp))
            Button(onClick = onUnlock, shape = CircleShape) { Icon(Icons.Rounded.Fingerprint, null); Text("  Unlock") }
        }
    }
}

data class Tab(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)
val Tabs = listOf(
    Tab("home", "Home", Icons.Rounded.Home), Tab("transactions", "Transactions", Icons.Rounded.ReceiptLong),
    Tab("analytics", "Analytics", Icons.Rounded.Analytics), Tab("budget", "Budget", Icons.Rounded.Savings), Tab("settings", "Settings", Icons.Rounded.Settings),
)

@Composable
fun AppRoot(vm: FinanceViewModel, openRoute: String?, consumed: () -> Unit) {
    val nav = rememberNavController()
    val snack = remember { SnackbarHostState() }
    var editor by remember { mutableStateOf<EditorRequest?>(null) }
    val scope = rememberCoroutineScope()
    val s by vm.settings.collectAsState()

    LaunchedEffect(Unit) { vm.messages.collect { snack.showSnackbar(it) } }
    // Ask once for permission to show the app's own alerts (Android 13+); the app works fully if denied.
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.updateSettings { it.copy(onboarded = true) } }
    LaunchedEffect(Unit) {
        if (!vm.settings.value.onboarded) {
            if (android.os.Build.VERSION.SDK_INT >= 33) notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            else vm.updateSettings { it.copy(onboarded = true) }
        }
    }
    LaunchedEffect(Unit) {
        vm.deleted.collect { t ->
            val r = snack.showSnackbar("Deleted ${com.moneyflow.pulse.domain.Money.format(t.amount)}", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Long)
            if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) vm.restoreTxn(t)
        }
    }
    LaunchedEffect(openRoute) {
        if (openRoute != null) {
            val route = when (openRoute) { "goals" -> "budget?tab=1"; "recurring" -> "budget?tab=2"; else -> openRoute }
            nav.navigate(route) { launchSingleTop = true }
            consumed()
        }
    }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val heard = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return@rememberLauncherForActivityResult
        scope.launch {
            val r = VoiceParser.parse(heard)
            val cat = vm.categories.value.firstOrNull { it.name == r.category && it.kind == (if (r.type == "INCOME") "INCOME" else "EXPENSE") }?.id
                ?: vm.guessCategory(r.merchant, r.type)
            val acc = if (r.paymentMethod == "Cash") vm.accounts.value.firstOrNull { it.type == "CASH" }?.id ?: vm.defaultAccountId() else vm.defaultAccountId()
            editor = EditorRequest(
                Txn(amount = r.amount ?: 0, timestamp = System.currentTimeMillis(), type = r.type, categoryId = cat, accountId = acc,
                    merchant = r.merchant, paymentMethod = r.paymentMethod ?: "UPI", note = "", source = TxSource.VOICE),
                heard = heard, doubts = r.doubts,
            )
        }
    }
    fun startVoice() {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, s.voiceLanguage)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, when (s.voiceLanguage) { "hi-IN" -> "बोलिए: \"रेस्टोरेंट में 450 रुपये खर्च किए\""; "bn-IN" -> "বলুন: \"বাজারে ৫০০ টাকা খরচ করেছি\""; else -> "Say: \"Spent 450 rupees at a restaurant\"" })
        try { voice.launch(i) } catch (_: android.content.ActivityNotFoundException) { vm.say("Speech recognition is not available on this device. Install or enable Google speech services.") }
    }
    fun newTxn() = scope.launch { editor = EditorRequest(Txn(amount = 0, timestamp = System.currentTimeMillis(), type = "EXPENSE", accountId = vm.defaultAccountId())) }

    val back by nav.currentBackStackEntryAsState()
    val route = back?.destination?.route?.substringBefore("?") ?: "home"
    val showFab = route in setOf("home", "transactions", "analytics", "budget")

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = { BottomBar(nav, route) },
        floatingActionButton = {
            AnimatedVisibility(showFab, enter = scaleIn(), exit = scaleOut()) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SmallFloatingActionButton(onClick = ::startVoice, containerColor = MaterialTheme.colorScheme.surface, contentColor = LocalPalette.current.secondary) {
                        Icon(Icons.Rounded.Mic, "Voice entry")
                    }
                    Box(
                        Modifier.size(64.dp).shadow(14.dp, RoundedCornerShape(22.dp), spotColor = LocalPalette.current.primary).clip(RoundedCornerShape(22.dp))
                            .background(LocalPalette.current.gradient),
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(onClick = { newTxn() }, color = Color.Transparent, modifier = Modifier.size(64.dp)) {
                            Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, "Add transaction", tint = Color.White, modifier = Modifier.size(32.dp)) }
                        }
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { pad ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(top = pad.calculateTopPadding()).padding(bottom = pad.calculateBottomPadding())) {
            composable("home") { HomeScreen(vm, nav, onEdit = { editor = EditorRequest(it) }, onVoice = ::startVoice, onAdd = { newTxn() }) }
            composable("transactions") { TransactionsScreen(vm, onEdit = { editor = EditorRequest(it) }) }
            composable("analytics") { AnalyticsScreen(vm) }
            composable("budget?tab={tab}", arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 })) { BudgetScreen(vm, it.arguments?.getInt("tab") ?: 0) }
            composable("settings") { SettingsScreen(vm, nav) }
            composable("review") { ReviewScreen(vm, nav, onEdit = { p, t -> editor = EditorRequest(t, pending = p) }) }
            composable("accounts") { AccountsScreen(vm, nav) }
            composable("categories") { CategoriesScreen(vm, nav) }
            composable("autodetect") { AutoDetectScreen(vm, nav) }
        }
    }
    editor?.let { req -> TxnEditorSheet(vm, req, onDismiss = { editor = null }) }
}

@Composable
private fun BottomBar(nav: NavHostController, current: String) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
        Tabs.forEach { t ->
            NavigationBarItem(
                selected = current == t.route, onClick = {
                    val target = if (t.route == "budget") "budget?tab=0" else t.route
                    nav.navigate(target) { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true }
                },
                icon = { Icon(t.icon, t.label) }, label = { Text(t.label, maxLines = 1, softWrap = false, fontSize = 10.sp, letterSpacing = 0.sp) },
                colors = NavigationBarItemDefaults.colors(indicatorColor = LocalPalette.current.primary.copy(.16f), selectedIconColor = LocalPalette.current.primary, selectedTextColor = LocalPalette.current.primary),
            )
        }
    }
}
