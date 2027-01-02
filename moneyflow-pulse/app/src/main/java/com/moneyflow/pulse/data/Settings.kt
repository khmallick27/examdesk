package com.moneyflow.pulse.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class AppSettings(
    /** system | light | dark */
    val theme: String = "system",
    val palette: Int = 0,
    val autoDetect: Boolean = false,
    /** AUTO = save high-confidence detections, REVIEW = everything goes to the inbox */
    val detectMode: String = "REVIEW",
    val enabledApps: Set<String> = emptySet(),
    val defaultAccountId: Long = 0,
    val appLock: Boolean = false,
    val budgetAlerts: Boolean = true,
    val reminders: Boolean = true,
    val voiceLanguage: String = "en-IN",
    val onboarded: Boolean = false,
    val ignoredFailed: Int = 0,
    /** Read bank SMS alerts (opt-in; needs the SMS permission). */
    val smsDetect: Boolean = false,
    /** Read payment notifications from any app, not just the switched-on list. */
    val allApps: Boolean = false,
    /** Newest SMS timestamp already processed, so inbox scans never repeat work. */
    val smsImportedUntil: Long = 0,
    val listenerConnectedAt: Long = 0,
    val lastSeenAt: Long = 0,
    val lastSeenApp: String = "",
)

/** Small, synchronous preferences store exposed as a StateFlow so Compose recomposes on change. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<AppSettings> = _state
    val value get() = _state.value

    private fun read() = AppSettings(
        theme = prefs.getString("theme", "system")!!,
        palette = prefs.getInt("palette", 0),
        autoDetect = prefs.getBoolean("autoDetect", false),
        detectMode = prefs.getString("detectMode", "REVIEW")!!,
        enabledApps = prefs.getStringSet("enabledApps", emptySet())!!.toSet(),
        defaultAccountId = prefs.getLong("defaultAccountId", 0),
        appLock = prefs.getBoolean("appLock", false),
        budgetAlerts = prefs.getBoolean("budgetAlerts", true),
        reminders = prefs.getBoolean("reminders", true),
        voiceLanguage = prefs.getString("voiceLanguage", "en-IN")!!,
        onboarded = prefs.getBoolean("onboarded", false),
        ignoredFailed = prefs.getInt("ignoredFailed", 0),
        smsDetect = prefs.getBoolean("smsDetect", false),
        allApps = prefs.getBoolean("allApps", false),
        smsImportedUntil = prefs.getLong("smsImportedUntil", 0),
        listenerConnectedAt = prefs.getLong("listenerConnectedAt", 0),
        lastSeenAt = prefs.getLong("lastSeenAt", 0),
        lastSeenApp = prefs.getString("lastSeenApp", "")!!,
    )

    fun update(f: (AppSettings) -> AppSettings) {
        val s = f(_state.value)
        prefs.edit()
            .putString("theme", s.theme).putInt("palette", s.palette)
            .putBoolean("autoDetect", s.autoDetect).putString("detectMode", s.detectMode)
            .putStringSet("enabledApps", s.enabledApps).putLong("defaultAccountId", s.defaultAccountId)
            .putBoolean("appLock", s.appLock).putBoolean("budgetAlerts", s.budgetAlerts)
            .putBoolean("reminders", s.reminders).putString("voiceLanguage", s.voiceLanguage)
            .putBoolean("onboarded", s.onboarded).putInt("ignoredFailed", s.ignoredFailed)
            .putBoolean("smsDetect", s.smsDetect).putBoolean("allApps", s.allApps).putLong("smsImportedUntil", s.smsImportedUntil)
            .putLong("listenerConnectedAt", s.listenerConnectedAt).putLong("lastSeenAt", s.lastSeenAt).putString("lastSeenApp", s.lastSeenApp)
            .apply()
        _state.value = s
    }
}
