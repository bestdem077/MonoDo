# MonoDo — Minimalist Task, Work & AI Workspace (v3.1.1)

<p align="center">
  <b>Crafted with Focus by Vishal Dhangar</b><br>
  <i>A distraction-free, offline-first personal task manager, work tracker, habit tracker, and optional BYOK AI & voice workspace.</i>
</p>

---

## 🔒 Permanent Package Identity Lock (DO NOT CHANGE — FOR DEVELOPERS & AI AGENTS)

> **CRITICAL RULE:** The following Android package identity is **permanently fixed forever** and **MUST NEVER be changed, renamed, or regenerated** in any future update, refactor, or AI-assisted edit:
>
> - **Application ID (`applicationId`):** `com.aistudio.monodo.kxmpzq` *(FIXED FOREVER — DO NOT CHANGE)*
> - **Android Namespace (`namespace`):** `com.example` *(FIXED FOREVER — DO NOT CHANGE)*
> - **App Launcher Name (`app_name`):** `MonoDo`
> - **Signing Keystore:** Keep `debug.keystore.base64`, `signingConfigs` in `app/build.gradle.kts`, and the canonical keystore block in `.github/workflows/build-apk.yml` untouched.
> - **Database Migrations:** Always increment Room DB version with non-destructive `Migration` blocks (never use `fallbackToDestructiveMigration()`).
>
> Changing `applicationId` or the signing key breaks Android in-place updates, installs a duplicate app, and strands existing user data. Always follow [`AGENTS.md`](./AGENTS.md) and update [`CHANGELOG.md`](./CHANGELOG.md) on every release.

---

## Key Features (v3.1.1)

- **Swiss Minimalist UI with Royal Blue Accents:** High-contrast Light Paper, Dark Slate, and Pure Black AMOLED themes crafted with Jetpack Compose and Material 3.
- **BYOK AI Task Assistant (Settings → AI & Voice):** Bring your own API key for **Google Gemini**, **OpenRouter**, or any **Custom OpenAI-compatible Endpoint** (fetch live models or enter a custom Model ID; 1 active provider at a time). Describe tasks naturally in English, Hindi, or Hinglish to generate structured multi-task checklists with priority, category, due date, exact reminder alarms, recurrence, and subtasks.
- **Deepgram Nova-3 Realtime Voice Dictation:** Stream live 16 kHz microphone audio directly into the New Task AI composer with Deepgram **Nova-3**, Smart Format punctuation, live interim words, `KeepAlive` stability, and 5 curated languages (**Hinglish `hi-Latn`**, **Multi-Language `multi`**, **English India `en-IN`**, **Hindi `hi`**, and **Global English `en`**) with editable transcript review before generation.
- **Work Tracker (Pomodoro Blocks per Work Stream):** Track cumulative focus blocks (e.g., 25m / 50m custom) per work stream (Research, Scripting, Editing, etc.) with Today, Weekly, and All-Time breakdowns while keeping breaks unlogged.
- **7-Day Recently Deleted Tasks (Trash):** Accidentally deleted tasks remain recoverable in Settings → **Recently Deleted Tasks** for 7 days before automatic purge.
- **Custom 4-Digit App Lock PIN & Recovery:** Dedicated on-device salted SHA-256 4-digit PIN lock with random PIN generator and Security Question + Date of Birth recovery.
- **Doze-Proof Exact Alarms & Clean Notifications:** Reliable background delivery for task reminders, Daily Morning Briefing, optional Pinned Today card, and Birthday eve/midnight wishes.
- **Notes with Clickable Links & Birthdays Tracker:** Room-backed notes with validated `http/https` link attachments, plus a birthday manager with custom wish templates and exact eve reminder times.
- **Home Screen Widgets & Offline JSON Backup:** Scrollable Agenda List widget, Focus Glance tile, 1-tap offline `.json` backup/restore (API keys and PIN hashes are excluded for privacy), and in-app GitHub Release updates.

---

## Download & Install APK

Whenever code is pushed to this repository, a new versioned APK is automatically built and published to GitHub Releases.

1. Open the **[Releases](../../releases)** tab of this repository (or use **Settings → App Updates** inside MonoDo).
2. Download **`MonoDo-latest.apk`** or **`MonoDo-v3.1.1.X.apk`**.
3. Install directly over your existing MonoDo app — the package ID (`com.aistudio.monodo.kxmpzq`) and signing key stay identical so all your local data is preserved.

---

## Tech Stack & Architecture

- **Platform:** Native Android (API 24 to 36)
- **Language:** Kotlin + Jetpack Compose + Material Design 3
- **Local Persistence:** Room Database (v13, non-destructive migrations) + Device-Private SharedPreferences + Kotlin Coroutines & Flow
- **Networking (Optional):** OkHttp (in-app GitHub Release updater, user-configured BYOK LLM REST APIs, and Deepgram Nova-3 WebSocket streaming)
- **Architecture:** Clean MVVM (`TaskViewModel`)
- **CI/CD:** GitHub Actions (`.github/workflows/build-apk.yml`)

---

## Developer & Credits

- **Creator & Lead Developer:** **Vishal Dhangar**
- **Project:** MonoDo (`v3.1.1`)
- **Package ID:** `com.aistudio.monodo.kxmpzq`
- **License:** Open Source
