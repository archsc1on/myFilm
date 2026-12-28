# AGENTS.md — OpenCode Engineering & Security Guidelines

## 1. Project Context
This is a lightweight, open-source Android anime/donghua streaming app combining:
- **UI/UX**: Jetpack Compose + Material 3 inspired by AnimeX (minimalist, dark-mode first, clean earth-tone/dynamic accents, smooth transitions).
- **Backend**: CloudStream core engine (`MainAPI` / `ExtractorApi` / `.cs3` plugin loader).
- **Build Target**: Compiled strictly via **GitHub Actions** (no local Android Studio assumption).

## 2. Anti-Bloat & Scope Boundaries
DO NOT add or scaffold:
- Manga/Manhwa/Manhua readers, torrent engines, local web servers, cloud backup systems, or internal user accounts.
- Over-abstracted Clean Architecture layers with single-line pass-through UseCases. Keep it pragmatic: `UI (Compose) -> ViewModel (StateFlow) -> Repository -> Data/CloudStream Core`.
- Unused template resources, placeholder comments, or dead code.

## 3. Code Style & Writing Rules (Anti-AI Slop)
- **Idiomatic Kotlin Only**: Use `val` over `var`, immutable data classes, `StateFlow` for UI state, and structured concurrency (`viewModelScope`, `Dispatchers.IO`). Never use `GlobalScope` or `runBlocking` in production code.
- **No Slop Comments**: Do not write obvious comments explaining *what* the code does (e.g., `// Get the list of episodes`). Write brief comments **only** for *why* (non-obvious workarounds, security guards, regex quirks, or Media3 edge cases).
- **Compose Hygiene**:
  - Hoist state; keep composables small, focused, and stateless where possible.
  - Always use `key` in `LazyColumn` / `LazyRow` / `LazyVerticalGrid`.
  - Avoid generic "AI dashboard" look: stick to consistent spacing tokens (4dp/8dp/16dp/24dp), clear visual hierarchy, and restrained animations.
- **Dependency Discipline**: All dependency versions MUST live in `gradle/libs.versions.toml`. Never hardcode library versions inside `build.gradle.kts`.

## 4. Security Rules (CRITICAL — Dynamic Plugin Environment)
Because this app dynamically downloads and executes external CloudStream `.cs3` plugins, treat all external data, URLs, and plugin payloads as **untrusted**:

### A. Plugin & Dynamic Code Loading (`DexClassLoader`)
- **Read-Only Storage**: When loading `.cs3` / `.dex` files on Android 14+ (API 34+), always set the downloaded plugin file to **read-only** (`file.setReadOnly()`) before passing it to `DexClassLoader`, and store it strictly inside `context.codeCacheDir` or `context.filesDir/plugins` (never external/public storage).
- **Path Traversal Guard**: Always validate filenames and ZIP/repository extraction paths using `canonicalPath.startsWith(targetDir.canonicalPath)` before writing to disk.
- **Repo URL Validation**: Only allow `https://` URLs for extension repositories and downloads (block `http://`, `file://`, `content://`, and `javascript://`).

### B. Network & WebView Hardening
- **TLS Everywhere**: Keep `android:usesCleartextTraffic="false"` in `AndroidManifest.xml` (only relax via domain-specific `network_security_config.xml` if a specific legacy extractor strictly requires it).
- **Timeouts & Redirects**: Configure OkHttp with explicit connect/read/write timeouts and handle redirects safely to avoid SSRF-like internal network probing.
- **WebView (If Used for CloudFlare/Extractors)**:
  - Disable `allowFileAccess`, `allowContentAccess`, `allowFileAccessFromFileURLs`, and `allowUniversalAccessFromFileURLs`.
  - Never expose `@JavascriptInterface` with powerful native methods (file I/O, shell exec, intent launching) to untrusted pages.

### C. Android Component & Data Security
- **Secrets & Keystores**: NEVER hardcode API keys, signing passwords, or keystore paths in Kotlin files, `build.gradle.kts`, or git history. Always read signing credentials from environment variables (`System.getenv(...)`) populated by GitHub Secrets.
- **Exported Components**: Set `android:exported="false"` on all Activities, Services, and Receivers unless explicitly required (e.g., `MainActivity` launcher intent).
- **Logging Hygiene**: Do not log full response bodies, cookies, auth tokens, or user watch history URLs in release builds. Wrap debug logs behind `if (BuildConfig.DEBUG)`.
- **Room Database**: Use parameterized queries only (DAO `@Query`). Never concatenate raw strings into SQL queries.
- **Input Sanitization**: Catch and gracefully handle malformed JSON, null fields, and unexpected types from external scrapers so one broken extension cannot crash the app.

## 5. GitHub Actions & Gradle Rules
- Every code or dependency change must keep `.github/workflows/build.yml` green.
- Ensure Kotlin, AGP, Compose Compiler, and KSP versions in `libs.versions.toml` are strictly compatible.
- Never commit `local.properties`, `*.jks`, `*.keystore`, or `build/` artifacts.

## 6. Agent Workflow
1. Read existing files before editing; make minimal, targeted diffs instead of rewriting whole files unnecessarily.
2. When adding a feature or fixing a bug, explicitly check if any **Section 4 Security Rule** applies.
3. After modifying code, summarize strictly: **what changed**, **why**, and **any remaining edge cases/risks** (no fluff).
