# MonoDo Changelog

All notable changes to **MonoDo** (`com.aistudio.monodo.kxmpzq`) are documented in this file.
Format follows semantic versioning: **Major (`X.0.0`)** · **Minor (`3.X.0`)** · **Patch (`3.1.X`)**.

---

## [3.1.1] — 2026-12-07 (`baseVersionCode = 13`)

### Changed & Added
- **Deepgram Nova-3 Realtime Voice Dictation (Replaces AssemblyAI):** Replaced AssemblyAI completely with Deepgram **Nova-3** (`nova-3`) live 16 kHz WebSocket streaming (`wss://api.deepgram.com/v1/listen`) using user-supplied BYOK Deepgram API keys (`Authorization: Token <key>`).
- **5 Curated Voice Languages (Hinglish Default):** Choose **Hinglish (`hi-Latn`)** (default — Hindi in English/Roman script), **Multi-Language (`multi`)** (Hindi + English code-switching), **English (India) (`en-IN`)**, **Hindi (`hi`)** (Devanagari), or **Global English (`en`)** directly in Settings → AI & Voice → Voice (Deepgram).
- **Live Words, Smart Format & Reliable Streaming:** Enabled live interim transcripts (`interim_results=true`), Smart Format punctuation (`smart_format=true`, `punctuate=true`, `endpointing=300`), periodic `KeepAlive` heartbeats during pauses, graceful `CloseStream` flush on Stop, and 1-tap **Test Deepgram Key** verification.

### Removed
- Removed all AssemblyAI client code, speech model pickers, manual Hinglish prompt fields, and legacy AssemblyAI preference keys (auto-cleaned on save).

---

## [3.1.0] — 2026-12-07 (`baseVersionCode = 12`)

### Added
- **BYOK AI Task Assistant (Settings → AI & Voice Assistant):** Configure your own API keys for **Google Gemini**, **OpenRouter**, and **Custom OpenAI-compatible Endpoints** independently, fetch live models or enter custom Model IDs, test connections, and keep strictly 1 active provider at a time.
- **AI Mode in New Task Sheet:** Describe single or multiple tasks naturally in English, Hindi, or Hinglish to generate a structured quick-preview checklist with priority, category, due date, exact reminder alarms, recurrence, and subtasks (plus 1-tap Edit in Manual Form).
- **AssemblyAI Realtime Voice Dictation:** Stream live 16 kHz microphone audio directly into the AI prompt composer with selectable Speech Models (`AssemblyAI STT 3.7 Realtime`, `AssemblyAI STT 3.7 Realtime Agent`, `Universal 3.6 Pro`), 25 languages including Hindi/Hinglish, and tap-Stop transcript review before generation.
- **7-Day Recently Deleted Tasks (Trash):** Soft-deleted tasks stay recoverable in Settings → **Recently Deleted Tasks** for 7 days with 1-tap Restore, Restore All, and Permanent Delete (Room DB v13 non-destructive `MIGRATION_12_13`).

### Fixed & Hardened
- Prevented soft-deleted tasks in Trash from firing stale reminder alarms or being completed from home widgets.
- Excluded device-private BYOK API keys (`monodo_ai_config_prefs.xml`) and App Lock PIN hashes (`monodo_user_prefs.xml`) from Android Cloud Backup & JSON exports.
- Enforced strict non-lenient calendar date validation in AI JSON parsing so impossible dates (e.g., Feb 31) are rejected safely.
- Hardened `.gitignore` to block temporary screenshots (`public/`), `.env`, keystores, and APK artifacts from public GitHub pushes.

---

## [3.0.0] — 2026-12-06 (`baseVersionCode = 11`)

### Added
- **Custom 4-Digit App Lock PIN & Recovery:** Dedicated on-device salted SHA-256 4-digit PIN lock with random PIN generator, lockout backoff, and Security Question + Date of Birth recovery.
- **Work Tracker (Tools → Work):** Replaced generic Pomodoro with cumulative Work Streams (e.g., Research, Scripting, Editing) tracking custom focus blocks across Today, Weekly, and All-Time breakdowns while keeping breaks unlogged (Room DB v11).
- **Notes Links & Custom Birthday Wishes:** Clickable validated `http/https` link attachments inside Notes, custom personal/global birthday wish templates, and exact eve reminder times (Room DB v12).

### Improved
- Refined monochrome Swiss Paper Task Cards with clean inline metadata and compact icon-only Focus button, removing clashing multi-color filter badges.
- Upgraded background notifications and Doze-proof exact alarms with a Settings Background Alert Self-Test tool and cleaner notification layout.
- Simplified New Task sheet into compact Swiss Paper option rows.

---

## [2.1.0] — 2026-12-05 (`baseVersionCode = 10`)

### Added
- In-app GitHub Release Updater (`bestdem077/MonoDo`) with live download progress, `FileProvider` install, and zero-permission Downloads folder export.
- Friends & Family Birthdays tracker with pre-midnight & 12 AM alarms and 1-tap Wish Templates.
- Reusable Task Routine Templates, Monthly Calendar view, 7-Day Habit Dot Matrix, Zen Focus Mode, 3 Themes (Light Paper / Dark Slate / Pure Black AMOLED), Home Screen Widgets, and Offline JSON Backup & Restore.
