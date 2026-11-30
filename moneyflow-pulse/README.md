# MoneyFlow Pulse — Smart Money Manager (Android)

A colourful, privacy-first personal finance app for Indian users, tracking income and expenses in ₹.
Native **Kotlin + Jetpack Compose (Material 3)**, MVVM, Room, Coroutines/Flow, WorkManager and Android's
official `NotificationListenerService`. Works fully offline: the app has **no INTERNET permission**.

| Home (light) | Home (dark) | Analytics | Add transaction |
|---|---|---|---|
| ![](docs/screenshots/01-home-light.png) | ![](docs/screenshots/02-home-dark.png) | ![](docs/screenshots/04-analytics.png) | ![](docs/screenshots/11-add-transaction.png) |

| Transactions | Budgets | Goals | Recurring | Review inbox | Auto-detect |
|---|---|---|---|---|---|
| ![](docs/screenshots/03-transactions.png) | ![](docs/screenshots/05-budgets.png) | ![](docs/screenshots/06-goals.png) | ![](docs/screenshots/07-recurring.png) | ![](docs/screenshots/09-review-inbox.png) | ![](docs/screenshots/10-auto-detect.png) |

> **About the screenshots.** They were rendered from the real app code by Robolectric + Roborazzi
> (`ScreenshotTest.kt`) using **synthetic demo data**. They are not photos of a physical phone. Full-length
> analytics: `docs/screenshots/14-analytics-full.png`; 320 dp small phone: `13-small-phone-320dp.png`;
> "Ocean" palette in dark mode: `12-analytics-ocean-dark.png`.

---

## 1. Download / install the APK

The ready-made debug APK is at **`dist/MoneyFlowPulse-2.0.0-debug.apk`** (SHA-256 in `dist/SHA256SUMS.txt`).
It runs on Android 8.0 (API 26) and later and targets Android 15 (API 35).

### Install it on your Android phone
1. Copy the APK to the phone (USB cable, Google Drive or Telegram "Saved messages"), or download it directly on the phone.
2. Tap the file in **Files / Downloads**.
3. If Android blocks it, tap **Settings → Allow from this source** for the app you opened it with (Files, Chrome or Drive), then go back and tap **Install**.
4. If Play Protect warns that the app is from an unknown developer, tap **More details → Install anyway**. This happens because it is a self-built debug APK, not a Play Store release.
5. Open **MoneyFlow Pulse**. On Android 13+ you are asked once whether to allow notifications. These are only the app's own budget alerts and reminders, and the app works if you say no.

Installing over an older MoneyFlow APK keeps your data **only if** it was signed with the same key. Otherwise, uninstall the old app first (back up your data before doing that).

### Turn on automatic UPI detection (notification access)
1. In the app open **Settings → Payment notification detection** and switch the feature **On**.
2. Tap **Grant notification access** and switch on **MoneyFlow Pulse – UPI payment detection** in the Android screen that opens. Confirm with **Allow**.
3. **Android 13 and later, sideloaded APKs:** if the switch is greyed out or you see "Restricted setting", go back to the app and tap **Open App info**. Tap **⋮** (top-right) → **Allow restricted settings**, confirm with your screen lock, and repeat step 2. *(Android imposes this on every app installed from an APK file.)*
4. Back in the app, switch on each app you want monitored, for example PhonePe, Google Pay, Paytm, BHIM or your bank. Apps installed on the phone are shown first, and **Show all supported apps** lists the rest.
5. Choose **Automatic Save** or **Review First**.
6. Use **Test the detector** to paste any payment notification text and see exactly how it would be read.
7. Optional: on Xiaomi, Oppo, Vivo, Realme or Samsung, allow the app to run in the background (**App info → Battery → Unrestricted / No restrictions**). Aggressive battery savers can otherwise stop the listener.

---

## 2. Build it yourself on Windows 11

**Requirements:** [Android Studio](https://developer.android.com/studio) Ladybug (2024.2) or newer, which bundles JDK 17/21 and the Android SDK.

**Option A — Android Studio (easiest)**
1. *File → Open…* and select the `moneyflow-pulse` folder (the one with `settings.gradle.kts`).
2. Wait for the Gradle sync. The first sync downloads dependencies, about 1 GB.
3. If prompted, let it install **Android SDK Platform 35** and **Build-Tools 35**.
4. *Build → Build App Bundle(s) / APK(s) → Build APK(s)*. The output is `app\build\outputs\apk\debug\app-debug.apk`.
5. To run on your phone: enable *Developer options → USB debugging*, plug in the phone, and press ▶ Run.

**Option B — command line (PowerShell)**
```powershell
cd path\to\moneyflow-pulse
# If Android Studio is installed in the default place, point Gradle at its SDK and JDK:
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:JAVA_HOME    = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew.bat assembleDebug          # build the APK
.\gradlew.bat testDebugUnitTest      # run all 79 tests
.\gradlew.bat recordRoborazziDebug   # (optional) regenerate screenshots into app\build\screenshots
# Install on a USB-connected phone:
& "$env:ANDROID_HOME\platform-tools\adb.exe" install -r app\build\outputs\apk\debug\app-debug.apk
```
`local.properties` is git-ignored. Android Studio creates it, or you can add a line such as `sdk.dir=C\:\\Users\\YOU\\AppData\\Local\\Android\\Sdk`.

**Release build:** `.\gradlew.bat assembleRelease` produces a minified (R8) APK. You must add your own signing config before installing it.

---

## 3. Features and status

Status key: ✅ implemented and covered by automated tests · 🟡 implemented, but verified only by building and rendering (no automated test of the device-specific part) · ⏳ planned

| Area | What's there | Status |
|---|---|---|
| **UI** | Violet/pink/turquoise/orange/emerald gradients, rounded cards, emoji category icons, animated count-up balance, animated charts, light/dark/system theme, 5 selectable colour palettes, bottom nav (Home · Transactions · Analytics · Budget · Settings), gradient FAB plus a mic FAB for one-handed use, empty states, hide-amounts toggle | ✅ rendered in 14 UI tests |
| **Transactions** | Expense, income, transfer between own accounts, refund/reversal, cash, recurring. Each has amount (stored to the paisa), date/time, type, category, merchant/payee, payment method, note, source and reference ID. Add/edit/delete (swipe to delete with **Undo**), search (merchant/note/category/amount/ref), filters (type, period, custom range, category, account), 4 sort orders | ✅ |
| **Categories** | All 15 default expense and 7 default income categories (plus Insurance), unlimited custom categories **and subcategories**; subcategories roll up into their parent in analytics and budgets | ✅ |
| **Automatic UPI detection** | Opt-in `NotificationListenerService` with per-app switches for 15 apps (PhonePe, Google Pay, Paytm, BHIM, Amazon Pay, CRED, SBI YONO, HDFC, ICICI, Axis, Kotak, BoB, PNB, and Google/Samsung Messages for bank SMS alerts). Extracts amount, direction, payee, reference/UTR, payment method and success/pending/failed status. Ignores OTPs, promotions, bill reminders and collect requests. Shows an explanation for each classification and a confidence score. **Automatic Save** (≥75 % confidence and successful) or **Review First** inbox. Cross-app duplicate prevention (same reference ID or partial UTR; same amount within 10 min across apps or 3 min within one app). An entry you typed in by hand is flagged as a *possible* duplicate rather than dropped | ✅ parser and pipeline (19 + 7 tests) · 🟡 live delivery from the real apps (needs a real phone) |
| **Voice entry** | System speech recogniser (no microphone permission needed) in English, Hindi or Bengali. Parses amount (including Devanagari/Bengali digits and words such as *hazaar / হাজার / lakh*), type, category, merchant and cash/card/UPI. The result **always** opens a prefilled confirmation sheet and lists any doubtful fields | ✅ parser (12 tests) · 🟡 recogniser on device |
| **Dashboard** | Tracked balance (opening balances + recorded transactions; transfers net to zero, refunds add back), today, this week, monthly income/expense/savings, savings %, change vs last month, top category, recent transactions, smart insights, review-inbox banner | ✅ |
| **Analytics** | Income-vs-expense bars, interactive category donut (tap a slice), daily/monthly trend, weekly comparison (8 weeks), monthly savings trend, average daily spend, top 5 categories, top merchants, payment-method split, income sources. Ranges: this month, last month, 3/6/12 months, financial year (Apr–Mar), custom. Everything is computed live from your data (Flow), with no hard-coded numbers | ✅ |
| **Budgets** | Total or per-category; daily, weekly, monthly or custom period; colour-coded progress bars; alert notifications at 50 %, 80 % and 100 %, each sent once per period; global and per-budget alert switches | ✅ |
| **Savings goals** | Templates (Emergency Fund, Vacation, Smartphone, Vehicle, Education, Custom), target, saved, deadline, progress ring, required ₹/month, add/withdraw money, optional weekly reminders | ✅ |
| **Recurring** | Salary, rent, bills, EMI, insurance, fees templates; daily/weekly/monthly/yearly; "auto-add" or "remind N days before" with Mark paid. A 31st-of-month schedule returns to the 31st after February. **No double counting**: a detected UPI payment is merged into an auto-posted entry, or linked to a due remind-only item, which then advances the schedule | ✅ |
| **Insights** | Rule-based, data-backed only: category change vs last month, budget usage, average daily spend, savings rate, top merchant, week-on-week change. Each rule stays silent when data is insufficient. An `InsightProvider` interface is ready for a future AI provider | ✅ |
| **Accounts** | Cash, Bank Account 1/2, UPI, Wallet, Credit Card. Rename, add, opening balance (negative allowed for card dues), per-account balances, default account. Accounts with history are archived instead of deleted. Payment method is stored separately from account, so nothing is counted twice | ✅ |
| **Import / export** | CSV export (all, this month, this FY) as UTF-8 with BOM so Excel shows ₹, Hindi and Bengali correctly, and protected against formula injection. CSV import with flexible columns, automatic creation of new accounts/categories, and duplicate skipping. JSON full backup and restore, optionally **AES-256-GCM password-encrypted**; a failed restore leaves your data untouched. PDF reports (this month, last month, FY) generated on the phone | ✅ codecs and repository · 🟡 PDF layout (not visually inspected) |
| **Security & privacy** | Local Room database; Android cloud backup and device transfer excluded; optional biometric/device-credential app lock (re-locks after 60 s in background, blocks screenshots); no account, no cloud, no ads, analytics or trackers; no INTERNET or SMS permission; delete-all with typed confirmation | ✅ manifest and permission tests · 🟡 lock prompt on device |

### Honest limitations
* **No direct bank or UPI-app integration exists.** PhonePe, Google Pay, Paytm and banks offer no public API for personal transaction history. Detection works only from the notifications those apps show, so a payment whose notification is disabled, never shown or unusually worded will be missed. Use manual entry, voice entry or CSV import in those cases. Balances are what *you* record; they are never synchronised with a bank.
* The notification parser is rule-based English-centric text matching (Devanagari/Bengali digits are understood). It was tested against **synthetic** notification texts modelled on common wording, not a corpus of real notifications, so some bank formats will need new rules. Use *Test the detector* and the review inbox to check it.
* Voice parsing handles digits plus multiplier words and a few number words. Fully spelled-out Hindi/Bengali numbers ("साढ़े चार सौ") are not parsed, and the app asks you to confirm instead.
* The database is protected by Android's file-based encryption and the app sandbox. It is **not** additionally encrypted with SQLCipher (planned). JSON backups can be password-encrypted.
* Reminders run through WorkManager about every 6 hours, so they are not exact to the minute.
* On very narrow (≤ 320 dp) phones the "Transactions" nav label is clipped by a few pixels.
* **The original MoneyFlow Pulse HTML and Android ZIP were not available in the build session**, so this is a fresh implementation of the written specification. If you share those files, any features they have that are missing here can be ported.

### Planned (not implemented)
⏳ SQLCipher database encryption · ⏳ home-screen widget · ⏳ optional AI insights provider · ⏳ multi-currency · ⏳ Excel `.xlsx` export (CSV opens in Excel today)

---

## 4. Test results

`./gradlew testDebugUnitTest` → **79 tests, 0 failures** (JVM + Robolectric, Android API 34 runtime):

| Suite | Tests | Covers (requirement #) |
|---|---|---|
| `NotificationParserTest` | 19 | PhonePe/GPay/Paytm/BHIM/bank-SMS wording, income/expense/refund/reversal, failed/pending, wallet top-up as transfer, promotions, collect requests, OTP skipping, balance-amount avoidance, Devanagari digits (#4, #6) |
| `VoiceParserTest` | 12 | English, Hindi, Bengali sentences, multipliers, ambiguity flags (#3) |
| `LogicTest` | 18 | ₹ formatting, balances, transfers, refunds, dashboard periods, subcategory roll-up, FY bounds, budgets/thresholds/period reset, insights, duplicate rules, recurring matching, anchor-day recurrence, CSV round-trip/escaping/errors, JSON backup + encryption (#2, #5–#7, #9, #10) |
| `RepositoryTest` (Robolectric, real Room DB) | 16 | CRUD, **persistence across database close/reopen**, invalid input, Review-First and Automatic modes end-to-end, cross-app de-duplication, failed/promo/pending handling, refund recording, recurring not double-counted, daily job (missed recurring + single reminder), budget alerts 50/80/100 once each, alert switch, CSV re-import skips duplicates, password backup/restore, **notification permission denied is silent**, **no INTERNET/SMS/contacts/mic permissions** (#1, #5–#12, #14) |
| `ScreenshotTest` (Robolectric + Roborazzi) | 14 | Every main screen renders with data in light and dark themes, two palettes, a 320 dp small phone and a tall layout (#13) |

**Not performed:** no test on a physical phone or emulator was possible in the build environment, which had no device or hardware virtualisation. Live notification delivery from real payment apps, the system speech recogniser, BiometricPrompt, system file pickers, WorkManager timing and OEM battery restrictions therefore need checking on your phone. A suggested first-run checklist: add/edit/delete an entry · turn on detection and make a ₹1 UPI payment to yourself · try voice in each language · set a small budget and cross 50 % · export CSV, PDF and an encrypted backup, then restore it.

---

## 5. Project structure
```
app/src/main/java/com/moneyflow/pulse/
├── MoneyFlowApp.kt            Application: DB, settings, repository, notification channels, WorkManager
├── data/                      Room entities, DAO, database + default seeding, settings, Repository (business rules)
├── domain/                    Pure Kotlin, unit-tested: Money/Periods, NotificationParser, VoiceParser,
│                              Dedupe, Stats, Insights, Recurrence, CsvCodec, BackupCodec
├── notify/                    PaymentListenerService (NotificationListenerService), Notifier, DailyWorker
└── ui/                        MainActivity (lock, nav, voice), FinanceViewModel, Reports (PDF),
    ├── theme/                 Material 3 theme, 5 palettes, category colours
    ├── components/            Cards, chips, pickers, Canvas charts (donut, bars, line, stack, ring)
    └── screens/               Home, Transactions, Analytics, Budget (budgets/goals/recurring), Settings,
                               Review inbox, Accounts, Categories, Auto-detect, Transaction editor sheet
app/src/test/…                 79 tests (see above)
app/schemas/                   Room schema (for future migrations)
docs/screenshots/              Rendered screens · dist/ debug APK
```

### Architecture decision: Compose instead of WebView
The reference HTML app was not available, and the spec put a premium native feel and reliable notification
handling first. The app is therefore fully native Compose. There is no WebView or JavaScript bridge, which
also removes a whole class of security risks (no web content can reach Android APIs). Charts are drawn with
Compose `Canvas`, so no third-party chart library is needed.
