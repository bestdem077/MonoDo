# MonoDo — AI Agent Rulebook & Operational Guidelines

Single source of truth for **every AI agent and developer** modifying **MonoDo**. Read all rules before editing code, Gradle, Manifest, resources, or CI workflows.

---

## 1. Official Identity & Permanent Locks (NEVER BREAK)

These locks guarantee every new APK installs **cleanly in-place** over existing user installs with **zero data loss**:

| Field | Locked Value | Rule |
|---|---|---|
| `applicationId` | `com.aistudio.monodo.kxmpzq` | **FIXED FOREVER.** Never rename — changing creates a duplicate app and strands user data. |
| `namespace` | `com.example` | **FIXED FOREVER.** Keep Kotlin package paths & `R` class intact. |
| `app_name` | `MonoDo` | Keep in `strings.xml` and `metadata.json`. |
| Launcher Icon / Logo | `ic_launcher*`, `ic_monodo_logo` | **NEVER** modify or regenerate unless the user explicitly asks to redesign the logo. |
| Signing Keystore | `debug.keystore.base64`, `signingConfigs`, CI keystore block | **NEVER** modify, delete, or regenerate. Changing breaks in-place APK upgrades. |
| GitHub Repo | `bestdem077/MonoDo` | Keep `BuildConfig.GITHUB_REPO` locked for in-app updates. |
| Room Migrations | `AppDatabase` (**Version 13**) | **NEVER** enable `fallbackToDestructiveMigration()`. Always increment DB version with an explicit non-destructive `Migration(old, new)`. |

---

## 2. Semantic Versioning & Changelog Rules (Every Release)

Whenever shipping changes or preparing a GitHub push, bump the version cleanly and keep all files in sync:

- **Patch (`3.1.x`)**: Small UI tweaks, bug fixes, minor polish.
- **Minor (`3.x.0`)**: New features, new tools/integrations, or schema additions.
- **Major (`x.0.0`)**: Major architectural overhaul or full UX milestone.
- **`baseVersionCode` (currently `13`)**: **ALWAYS strictly increase** (`>= 13`), never decrease. Preserve CI `GITHUB_RUN_NUMBER` + `MONODO_RELEASE_TAG` logic in `app/build.gradle.kts`.

**Files to sync on every version bump:**
1. `app/build.gradle.kts` (`baseVersionCode`, `baseVersionName`)
2. `app/src/main/res/values/strings.xml` (`app_version`)
3. `.github/workflows/build-apk.yml` (fallback `BASE_VERSION` & `BASE_CODE` defaults only)
4. `CHANGELOG.md` (add concise bullet points under the new version heading)
5. `README.md` (update version badge/highlights for Minor/Major updates)
6. `AGENTS.md` (update version & Room DB version if changed)

---

## 3. Visual Design & Feel Guardrails (Protect MonoDo's Identity)

- **Swiss Paper Minimalism + Single Accent:** Maintain crisp monochrome surfaces across all **3 themes** (`Light Paper`, `Dark Slate`, `Pure Black AMOLED`) with **Royal Blue (`#2563EB`)** as the primary accent.
- **No "AI Slop" Aesthetics:** Avoid neon glows, noisy gradients, rainbow category tags, oversized decorative cards, or cluttered multi-row badges. Prefer tight typography, clean `1.dp` borders, compact inline metadata, and generous breathing room.
- **Theme Token Discipline:** Always use `MonoDoThemeTokens.colors` (never hardcode light-only hex colors like `Color.Black` / `Color.White` on adaptive surfaces) so Light Paper, Dark Slate, and Pure Black AMOLED all stay crisp and legible.
- **Zero Dummy Data:** Always boot cleanly into a pristine empty database; never pre-populate fake tasks, notes, or birthdays.

---

## 4. Android Compatibility Guardrails (`minSdk = 24` to `targetSdk = 36`)

Every change must work smoothly on both older (Android 7–11) and latest (Android 12–16) devices:

- **Edge-to-Edge & Insets:** Preserve `enableEdgeToEdge()`, `statusBarsPadding()`, `navigationBarsPadding()`, and `imePadding()` inside bottom sheets and forms so keyboards and gesture bars never cover inputs or primary buttons.
- **Runtime Permissions:**
  - Android 13+ (`Build.VERSION_CODES.TIRAMISU`): Always check & request `POST_NOTIFICATIONS` before arming reminders/briefings.
  - Voice Dictation: Always check & request `RECORD_AUDIO` at runtime before opening `AudioRecord`; always release `AudioRecord` & close WebSocket on sheet dismiss / `onCleared()`.
- **Exact Alarms & Background Delivery:** Guard `AlarmManager.canScheduleExactAlarms()` on Android 12+ (`API 31+`) with graceful fallback (`setAndAllowWhileIdle`), and preserve `ReminderBroadcastReceiver` boot/timezone/package-replaced rescheduling.
- **Scoped Storage:** Never request legacy `READ/WRITE_EXTERNAL_STORAGE`. Use `MediaStore.Downloads` (API 29+) with cache/FileProvider fallback for APK downloads and `ActivityResultContracts.CreateDocument`/`GetContent` for JSON backup.
- **Soft-Delete (7-Day Trash) Invariant:** Every task query, notification, alarm receiver, and home widget action MUST filter `deletedAt == null` so trashed tasks never fire ghost alerts or appear in widgets.

---

## 5. Privacy, Offline-First & BYOK AI/Voice Architecture

- **100% Local User Data (No Accounts / No Cloud Sync):** Never add login, signup, OAuth, Firebase Auth, or Firestore sync. All tasks, notes, habits, work logs, birthdays, and templates stay strictly offline in Room.
- **Allowed Network Uses (Opt-In / Silent-Offline Only):**
  1. Official GitHub Releases updater (`bestdem077/MonoDo`).
  2. User-configured **BYOK AI Providers** (`data/ai/`): **Google Gemini**, **OpenRouter**, and **Custom OpenAI-compatible Endpoints** — all 3 saved independently, strictly **1 Active** provider at a time.
  3. User-configured **Deepgram Nova-3 Realtime Voice Streaming** (`wss://api.deepgram.com/v1/listen`, `Authorization: Token <key>`, fixed `model=nova-3`, 5 curated languages defaulting to Hinglish `hi-Latn`, live interim words + Smart Format + KeepAlive + CloseStream).
  - Offline behavior must remain silent and non-blocking with zero crashes.
- **BYOK Secret Safety:**
  - **NEVER** hardcode API keys or tokens in source code, tests, `.env.example`, or docs.
  - Store user keys strictly in private `SharedPreferences` (`AiConfigManager` → `monodo_ai_config_prefs`).
  - Keep `monodo_ai_config_prefs.xml` and `monodo_user_prefs.xml` excluded from **JSON backups** AND **Android Auto Backup** (`backup_rules.xml`, `data_extraction_rules.xml`).
  - Validate Custom Endpoint URLs (`AiEndpointValidator`: HTTPS for remote hosts, HTTP only for localhost/LAN), redact keys from error messages, and strictly sanitize/clamp LLM JSON output (`AiTaskJsonParser`).

---

## 6. Storage & Current App Map

- **Room Database (`AppDatabase.kt`, Version 13):** `tasks` (with 7-day `deletedAt` Trash), `notes` (with validated `links`), `habits`, `habit_logs`, `custom_categories`, `focus_sessions` (linked to Work Streams), `birthdays` (custom wishes + exact eve time), `routine_templates`, `work_streams`.
- **SharedPreferences:**
  - `UserProfileManager.kt`: Profile, onboarding flag, 3 theme modes, custom 4-digit salted SHA-256 App Lock PIN + Security Question/DOB recovery, Pinned Today toggle, Pomodoro/Work persistence, dismissed update tag.
  - `AiConfigManager.kt`: Device-private BYOK credentials for Gemini, OpenRouter, Custom Endpoint, active provider, and Deepgram Nova-3 voice config.
  - `ReminderPreferences.kt`: Daily Morning Briefing schedule.
- **Navigation (4 Tabs + Center FAB):** `Tasks` | `Stats` | `+` (New Task / Templates / AI & Voice) | `Tools` (Notes, Work Tracker, Birthdays, Widgets) | `Settings` (Profile, 3 Themes, AI & Voice, Notifications, App Lock PIN, Recently Deleted 7-day Trash, JSON Backup v8, App Updates, Reset All).

---

## 7. Pre-Push GitHub Readiness Checklist (Mandatory)

Before concluding any release or GitHub push prep:
1. **Verify Locks:** `applicationId`, `namespace`, `app_name`, launcher icons, and signing configs unchanged.
2. **Verify `.gitignore`:** `public/` (AI Studio screenshots), `.env`, `*.keystore`, `*.jks`, `debug.keystore`, `app/google-services.json`, `output_apks/`, `*.apk` are ignored; `.env.example` and `debug.keystore.base64` remain tracked.
3. **Secret Scan:** Confirm zero hardcoded API keys (`AIza`, `sk-`, Deepgram keys) in `app/src`.
4. **Version & Docs Sync:** `app/build.gradle.kts`, `strings.xml`, `build-apk.yml` fallback, `CHANGELOG.md`, and `README.md` match.
5. **Build & Tests Pass:**
   - Run `compile_applet`
   - Run `gradle :app:testDebugUnitTest --tests "com.example.ExampleUnitTest"`
