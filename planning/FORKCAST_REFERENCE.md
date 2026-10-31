# Forkcast reference (read-only)

Forkcast (`djemes/forkcast`, Kotlin/Compose calorie tracker, v2.0) is the model for how Forkbook is built and how it looks. **Never modify it.** Read it, copy code out of it, and adapt.

This file was written from Forkcast's **committed** code at commit `27bf4dd` (2026-10-31). Forkcast's richest context lives in git-ignored local files, on this disk at `../forkcast/` (`CLAUDE.md`, `docs/`: SPEC, DESIGN.md, AI_PROVIDERS.md, DECISIONS.md, `docs/archive/` for the roadmap and phases). Read those directly; the summary at the end of this file is a shortcut. Log every copy in `FORKCAST_SYNC.md`.

## Copy, then rename (`app.forkcast` → `app.forkbook`, `Forkcast` → `Forkbook`)
| What | Path in Forkcast | Notes |
|---|---|---|
| Build conventions | `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml`, `app/build.gradle.kts` | Versioning by commit count, flavors, signing from `keys/`, build dir outside OneDrive, detekt for all modules, `testDebugUnitTest` alias for JVM modules, task aliases for the github flavor, license copy task |
| Lint rules | `lint-checks/` | No hardcoded user-facing text |
| detekt config | `config/detekt/detekt.yml` | Start without a baseline (fresh code) |
| CI | `.github/workflows/ci.yml`, `secret-scan.yml`, `release.yml` (later) | Rename artifacts; keep concurrency and retention choices |
| Theme | `app/src/main/kotlin/app/forkcast/ui/theme/` (`Color.kt`, `Type.kt`, `Theme.kt`, `Motion.kt`), `res/font/manrope.ttf` | New primary (tomato) and error (wine); keep neutrals, macro colors, text shades, tabular numbers |
| Common UI | `ui/common/` (`ToggleRow`, `AdvancedSection`, `Discard`, `Entrance`, `Keyboard`, `LinkOpener` (Custom Tabs), `SavedKey`, `SecureWindow`, `DeviceAuth`) | Phase 2.5. Not `PortionSlider`, `EntryActions` or `MealTimeField` |
| Navigation | `navigation/ForkcastNavHost.kt` | Typed destinations, transitions, predictive back, `LocalHelp` |
| Settings | `ui/settings/` (`SettingsScreen`, `SettingsScaffold`, `AppearanceScreen`, `AboutScreen`, `LanguageScreen`, `NotificationsScreen`) | Keep the term list at the top of `SettingsScreen.kt` |
| First run and legal | `ui/legal/`, `ui/onboarding/` (welcome, extras cards), `MainActivity` gate, `TERMS.md`, `PRIVACY.md` | Phase 2.5; no body questions |
| Help | `ui/help/` | Phase 2.5 |
| Language | `AppLanguage.kt`, `res/xml/locales_config.xml`, `LOCALIZATION.md` | Phase 2.5 |
| Nutrient model | `core/model/.../NutrientKey.kt`, `Food.kt` (`Nutrients`, `forGrams`, `plus`, `sumNutrients`, `ServingSize`) | **Keep `NutrientKey` names identical** (integration contract) |
| Recipe math | `core/domain/.../RecipeMath.kt`, `PortionScale.kt`, `UnitConversions.kt` | Starting point for scaling and units |
| Food clients | `core/network/.../UsdaClient.kt`, `OffClient.kt`, `NutrientMaps.kt`, `Http.kt`, `HttpsOnly.kt`, `NetworkWaiter.kt` | USDA data types and the nutrient-ID mapping are already solved |
| AI layer | `core/network/.../ai/` (`MealEstimator`, `AiChain`, `AiDefaults`, `AiHttp`, `ClaudeEstimator`, `GeminiEstimator`, `OpenAiCompatEstimator`, `QuotaWindows`, `MealSchema`, `MealPrompt`), `ai/ai_defaults.json` | Generalize to typed tasks (ARCHITECTURE §6); keep `AiError`, key scrubbing, cooldowns, the "never send health data" test |
| AI data and consent | `core/data/.../ai/`, `repository/AiRepository.kt`, `ConsentRepository.kt`, `db/AiEntities.kt`, `ui/ai/` | Settings › AI services UX, usage and cost |
| Secrets | `core/data/.../secrets/SecretStore.kt` | Tink AES-GCM plus a Keystore-wrapped keyset; excluded from backup |
| Settings | `core/model/.../AppSettings.kt`, `core/data/.../settings/` | DataStore JSON pattern |
| Backups | `core/data/.../backup/` (`BackupCrypto`, `BackupFile`, `BackupRepository`, `BackupSecrets`, `PhotoArchive`, `folder/`), `core/domain/.../BackupPassword.kt`, `BackupRetention.kt`, `ui/backup/` | Argon2id + Tink; automatic folder backups |
| Notifications | `core/data/.../notify/` (`Channels`, `Notifier`, `NotificationEngine`) | Channel and permission patterns for timers |
| Updater | `core/data/.../update/`, `core/network/.../update/GitHubReleases.kt`, `app/.../update/`, `ui/settings/UpdatesScreen.kt` | Phase 8, **from tag `v1.8.9`**, the last version with the token, because this repo is private |
| Manifest privacy | `app/src/main/AndroidManifest.xml` | Remove ML Kit's datatransport backend; FileProvider; `enableOnBackInvokedCallback`; locale config |
| Text recognition | `ui/scan/LabelScan.kt`, `Camera.kt` | ML Kit text recognition setup (for cookbook OCR) |
| Docs style | `PRIVACY.md`, `TERMS.md`, `SECURITY.md` for Phase 8; `README.md`, `INSTALL.md`, `SUPPORT.md`, `CONTRIBUTING.md` if the repo goes public | Check every claim against Forkbook's code |
| Screenshot tooling | `tools/screenshots/` (`capture.py`, `fake_ai.py`) and `tools/seed/` | Emulator capture with demo data; fake AI server for repeatable captures |

## Adapt the idea, don't copy
- Forkcast's `Recipe` / `RecipeIngredient` / `RecipeEditScreen`: far simpler than Forkbook's model. Use them as reference for nutrient snapshotting only.
- `ComponentMatcher` / `AiMatching` / AI match cache: the pattern for ingredient matching and match memory.
- `NutritionLabelParser`, `SearchRanking`: reference for rule-based parsing and ranking style.
- Review screens (`ui/photo/ReviewScreen.kt`): reference for "review before saving" UX with provenance.

## Don't bring over
Health Connect *write*, water, weight, budget/TDEE logic, Glance widget, QS tiles, barcode-first logging flows, meal report, `tools/hcseed`.

## Forkcast conventions worth keeping
- Short "why" comments with dated owner decisions (`(owner, 2026-10-23)`). Spec references in KDoc.
- Version catalog comments saying when each version was checked.
- `NutrientKey` and other persisted enums: never rename, append only.
- Every schema change has a migration and a test; no destructive fallback.
- Plain, friendly, short UI text; estimates labeled as estimates.
- Light and dark contrast measured, with darker "text" shades for colored numbers.
- English + pt-BR + pseudo-locales (`en-XA`, `ar-XB`) in debug; `localeFilters` limiting library strings.

---

## Notes from Forkcast's local docs
Summarized on 2026-10-31 from Forkcast's git-ignored `CLAUDE.md`, `docs/` (DESIGN, AI_PROVIDERS, DECISIONS, DEVELOPMENT, RELEASING, MAINTENANCE) and the Claude memory notes for that project, at commit `27bf4dd`. It's a shortcut; the originals are at `../forkcast/`. Section numbers point at them.

### Non-negotiables that carry over (Forkcast `CLAUDE.md`)
All of these are now in Forkbook's `CLAUDE.md` too:
- **Offline first:** everything local works with no network; network features degrade and queue.
- **Snapshots:** "Log entries snapshot their nutrients. Editing a food later must never change past days." In Forkbook, this is why `food_cache` exists.
- **Units:** store grams, kcal and mg; convert only at the UI edge.
- **No medical claims:** never "treat", "cure", "diagnose", "prescribe", "medical-grade", "clinically". AI output is always labeled an estimate.
- **Accessibility:** a content description on every icon button, 48 dp touch targets, 200 % font scale, color never the only signal, TalkBack completes the main flows.
- **General audience first:** plain language, sensible defaults, advanced options tucked away. "Nothing requires knowing what an API is unless the user opts into AI."
- **Repositories** are the only layer that touches Room, network, files or Health Connect. MVVM: `UiState` as `StateFlow`, events as sealed interfaces.
- **Features only in the `github` build** are gated by one distribution flag (`Distribution.current`), never by ad-hoc checks.
- **Model IDs and guide URLs** are never hardcoded in logic. They live in `ai_defaults.json` and one links file.
- **Secrets:** never print, echo or ask the owner to paste one. Generate them inside scripts that write straight to the destination (a file outside git, `gh secret set`).
- **Rewrites:** no history rewrites, tag or release deletions, or force-pushes without the owner's explicit OK.
- **The owner hands off everything possible.** If it can be done with the shell or a CLI, do it. Ask only for sign-ins, admin prompts, things on the phone, and choices that are the owner's.

**Phone safety:** "Never touch the owner's phone over adb." The real data lives on it. The phone can stay paired over wireless debugging even when nobody mentions it, so a plain `installDebug` installs on every connected device (this happened on 2026-10-19). Always set `ANDROID_SERIAL=emulator-5554` and pass `adb -s`.

### Design tokens (DESIGN.md)
Forkbook keeps these and replaces pine as primary (`ARCHITECTURE.md` §9).

| Token | Light | Dark | Rule |
|---|---|---|---|
| `pine` / `pineDeep` | `#0F7B5F` / `#0A5A46` | `#5FCFA9` / `#3FAF8A` | Forkcast's primary; Forkbook's family link |
| `apricot` | `#F08A3E` | `#FFB27A` | Accent. Never for errors. Decoration only in light theme (~2.2:1 on porcelain) |
| `plum` | `#8C4A8E` | `#D69AD8` | Over target. "Deliberately not red: going over is information, not failure" |
| `ink` | `#14201B` | `#E6EEEA` | Primary text |
| `porcelain` | `#F3F6F4` | `#0E1512` | App background |
| `surface` | `#FFFFFF` | `#16201C` | Sheets and groups (`surfaceContainerLow`) |
| `muted` | `#5E6B65` | `#9AA8A1` | Secondary text |
| `error` | `#B3261E` | `#F2B8B5` | Errors only |

- **Macro colors (bar / dark):** protein `#4C6FFF` / `#9DB0FF`, carbs `#D99A1E` / `#F2C46B`, fat `#D45D79` / `#F29AAE`, fiber `#3E9B62` / `#86D3A3`.
- **Text on color:** the light-theme hues are for bars and dots. Words and numbers use `proteinText` `#3B57D9`, `carbsText` `#8A5A00`, `fatText` `#A8324F`, `apricotText` `#A3500F`. Dark hues already pass.
- **Forecast grey:** `#AEB2B0` / `#636866`, used for anything that's a guess.
- Color is never the only signal. All text meets WCAG AA in both themes, checked by a token contrast test in CI.
- "Use wallpaper colors" is opt-in; the brand palette is the default.

### Type, shape, spacing (DESIGN.md §3–4)
- **Font:** Manrope only, bundled as a variable TTF, weights 400, 600, 800. `fontFeatureSettings = "tnum"` on every number that updates.
- **Sizes (size/line, weight):** screen title 24/30 800; section header 17/22 600; body 16/24 400; secondary 14/20 400 muted; numbers in rows 15/20 600 tnum.
- Sentence case everywhere, no all-caps. Numbers use grouping; units follow a **thin space** (U+2009) in small text (`32 g`). It looks like a normal space in tool output.
- **Grid:** 4 dp; screen side padding 16 dp; 24 dp between groups.
- **Radii by hierarchy:** bottom sheets 28, groups 20, text fields 12, chips fully rounded.
- **Elevation:** almost none. Groups sit on `surface` against `porcelain` with no shadow. No decorative gradients outside the icon.
- **Badges** are tiny and textual: `USDA`, `OFF`, `AI`, `AI·review` (apricot outline until reviewed).
- **Times** follow the phone's 12/24-hour setting (`ClockFormat`, skeleton `Hm` or `hm`), never `ofLocalizedTime`.

### Components (DESIGN.md §6)
- **Edit screens:** save only on Save, with Cancel beside it. Back, Cancel or a swipe with changes asks "Discard changes?" (Discard / Keep editing). Forms step back by the keyboard's height.
- **Secondary actions** go in a ⋮ (`ic_more_vert`, "More options"), including Delete in the error color.
- **Waiting states:** one status card with an icon, a headline and one or two plain lines (why, and when the next try is). Failed cards list what was tried, then actions as full-width buttons. Never just "Something went wrong" with Delete. Forkbook's import states should follow this.
- **Saved keys:** masked (`••••3xYz`), show and copy behind the phone's unlock, one unlock lasts a minute or until the screen is left.

### Motion (DESIGN.md §8)
"Quick and snappy first; motion explains where things come from and never blocks a tap or a scroll."
- Every duration and curve lives in `ui/theme/Motion.kt`; nothing else hardcodes one.
- `SHORT` 150, `MEDIUM` 250, `LONG` 300 ms; bar and chart fill 450 ms. Staggers 25 ms and capped.
- Emphasized-decelerate for arriving, emphasized-accelerate (shorter) for leaving, standard for values changing in place.
- Entrances play once; coming back never replays them. Bars fill when they scroll into view.
- Forward is shared axis X (new screen slides 30 dp in). Back slides the page out to the right, with predictive back on.
- Per-frame work is drawing only. Staggers are tween delays, never coroutine delays, so "Remove animations" makes everything instant. Judge smoothness on the S25, not the emulator.

### Writing (DESIGN.md §9)
- "Plain, specific, kind." The button names the action and the result uses the same verb ("Add to Lunch" → "Added to Lunch").
- **One term per concept.** AI service (never "profile" or "provider" in user text), key / API key, limit (never "quota"), estimate, backup. Paths are written "Settings › AI". `WritingRulesTest` enforces this, plus no "!" and no medical claims.
- No food is called good or bad. No exclamation marks in system copy.
- Errors say what happened and what to do: "Claude rejected the API key. Check it in Settings → AI.", not "Something went wrong."

### AI providers (AI_PROVIDERS.md)
- **Thin Ktor clients, no vendor SDKs.** One sealed error type: `InvalidKey`, `RateLimited`, `QuotaExhausted`, `ModelNotFound`, `ContentRefused`, `BadResponse`, `Network`, `Timeout`, `Server`. It carries `ProviderReply` (HTTP status, code, message) with the key scrubbed.
- **Claude:** `POST /v1/messages`; `output_config.format` json_schema plus `effort`. Always send `effort`. Don't send `tool_choice` forcing, `budget_tokens`, `temperature` or a prefill (400 on current models). The schema needs `additionalProperties: false` and no `minimum`/`maximum`. Check `stop_reason`. Keys not scoped to a workspace need a header the app doesn't send, so the guide says to choose a workspace.
- **Gemini:** the **Interactions API** (`POST /v1beta/interactions`, owner approved over legacy `generateContent`), header `x-goog-api-key`, `store: false` on every request, `thinking_level` at each model's minimum (`low` on 3.8 Flash, `minimal` on 3.5 Flash-Lite and 3.6 Flash). No key-format check that blocks: `AIza…` and `AQ.…` both go out verbatim. Some AI Studio `AQ.` keys were rejected with `ACCESS_TOKEN_TYPE_UNSUPPORTED`; a Cloud console key restricted to Gemini worked.
- **Gemini free tier:** limits are per project **and per model**, so Flash-Lite on the same key is a separate free quota and a good first fallback. Daily quotas reset at midnight Pacific. Free-tier numbers aren't published. Unpaid content may be used by Google and read by reviewers. EEA, UK and Swiss users may only use paid services. Gemini API terms require users to be 18+.
- **429 parsing:** read `QuotaFailure.violations[].quotaId` and `RetryInfo.retryDelay`. Only per-day quotas named means `QuotaExhausted`; any per-minute quota, or none named, means `RateLimited`.
- **OpenAI-compatible:** `{baseUrl}/v1/chat/completions`; if `json_schema` is rejected, retry once with `json_object` and the schema in the prompt.
- **Chain ("Use in this order"):** an ordered list of AI services (provider, key, model, base URL, tier label) with on/off and Test each, moved with ↑ ↓ arrows (drag was replaced). Next service on `RateLimited`, `QuotaExhausted`, `Server`, `Timeout`, `ModelNotFound`. Stop on `ContentRefused` or `BadResponse` after one retry. `InvalidKey` skips the service, notifies once, and marks it "needs attention". A service that returned 429 is skipped until its window resets. Record which service answered and show it.
- **Default chain:** Gemini 3.8 Flash free, Gemini 3.5 Flash-Lite on the same key, then an optional paid Claude. "Add backup model" is one tap.
- **Retry now** ignores pauses for one pass. **Try with another service** runs only that one.
- **Timeouts are the classic budget trap.** A timed-out request is still processed and counted by the provider. Forkcast once returned `Result.retry()` to WorkManager, and hidden backoff re-sent full requests for hours. Now each run schedules its own next try (30 s, 2 min, 5 min; 3 tries in 15 min; quota and offline waits up to 25 h) and the row keeps an attempt log. Don't use WorkManager's backoff for AI calls. This matters most for Forkbook's cookbook queue.
- **Consent** is per recipient: Gemini, Claude, and each OpenAI-compatible host separately. It's enforced in the repository, not the UI, and stored in per-phone `DevicePrefs`, so a restored phone asks again.
- **Prompts** live in versioned resource files (`meal-v3`), and the version is recorded on each result. Validate after parsing and clamp or reject; never crash on bad output. Models copy context into output, so label context plainly ("context only; never use it in…").
- **Claude Pro has no API credits.** API keys are billed separately from subscriptions.
- **Defaults file:** really at `core/network/src/main/resources/ai/ai_defaults.json` (AI_PROVIDERS.md §2.4 still says `assets/`).

### Decisions that carry over (DECISIONS.md)
- **Build outside OneDrive:** the project stays in OneDrive and build output goes to `%LOCALAPPDATA%\<app>-build\`. GitHub is the real backup. Gradle's project cache and `.kotlin` must leave OneDrive too.
- **JDK:** the installed Oracle JDK 21 locally, Temurin 21 in CI.
- **Git identity is set per repo**, not globally: `Gabe` / the `@users.noreply.github.com` address. This keeps the real email out of commits. Forkcast later had to rewrite history to remove an email before going public.
- **Signing:** one key for every build that reaches the phone. Debug builds on the owner's PC use the release key, read from `keys/<app>-release-credentials.txt` (Java properties: `storeFile`, `storePassword`, `keyAlias`, `keyPassword`). CI debug builds use the standard debug key. A stored path that no longer exists falls back to `keys/<same file name>`; without this, builds were silently signed with the debug key (2026-10-29). Key: RSA 4096, 10,000 days. `keys/` syncs with OneDrive; Vaultwarden is the master copy, because OneDrive also syncs deletions.
- **CI signing:** repository secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, mapped to env vars `FORKCAST_KEYSTORE_FILE`, `FORKCAST_KEYSTORE_PASSWORD`, `FORKCAST_KEY_ALIAS`, `FORKCAST_KEY_PASSWORD` in `release.yml`. The prefix is on the env vars, not on the secrets.
- **Versioning:** `versionCode` = commit count, so CI needs `fetch-depth: 0`; `versionName` from the tag. Tag a commit on `main`, never an older one. **A history clean-up must keep the commit count rising** (Forkcast kept empty commits for this). Relevant to O6.
- **Releases:** CI green; emulator test of a fresh install and an update with realistic data; notes in `.github/release-notes/vX.Y.Z.md`; push the tag; the workflow builds, signs, verifies and publishes `<App>-vX.Y.Z.apk`, `SHA256SUMS` and the R8 mapping. A tag with a dash is a pre-release. Remind the owner to back up first.
- **Updater:** the APK must match both `SHA256SUMS` and GitHub's asset `digest`. The signing-certificate check is what actually stops a tampered release. Installed through PackageInstaller. Daily WorkManager check, notifies once per tag, silent failures. Ask for assets with exactly one `Accept` header, or GitHub answers with JSON (a real bug in 1.2). Pre-2.0, while private, it used a user-supplied token; the tokenless version needs a public repo. Forkbook starts with the token version.
- **Flavors:** `play` variants exist only with `-Pforkcast.play`, so each build type has one variant. `testDebugUnitTest`, `lintDebug`, `installDebug` and `connectedDebugAndroidTest` are aliases of the `github` tasks; without them the CI command quietly skips `:app`. `testDebugUnitTest` also needs registering on JVM modules, or CI never runs their tests (found 2026-10-24). Aliases reject `--tests`; filtered runs need the real task, such as `:app:testGithubDebugUnitTest --tests "*Name*"`.
- **Lint:** `lint` version = AGP + 23. Take each pair together.
- **Library choices:** Room 2.8 over Room 3. Settings as DataStore JSON, with unknown keys ignored and missing keys defaulted. detekt 2.0 alpha, because 1.23 can't handle Kotlin 2.4 (a CI tool, never shipped). `room-ktx` isn't needed since Room 2.7.
- **HTTPS is enforced in code (a Ktor plugin), not in `network_security_config`,** because Android can't scope cleartext to a user's own server. Requests opt in per call (`allowCleartext()`), so new clients are https-only by default. The refusal isn't an `IOException`, so it's never retried or shown as "No connection".
- **HTTP retries** never honor `Retry-After` (USDA sent ~4 h and Ktor waited it out). Retries stay short; long waits belong to the chain and the worker. Retries wait up to 10 s for a validated network, because the owner's phone moves between Wi-Fi and mobile data.
- **Keys in backups (Forkcast, owner 2026-10-29):** a backup's `secrets.json` holds the keys, readable only in the user-initiated unencrypted copy; the backup password itself is never in a file. Forkbook follows the same rule (`CLAUDE.md` rule 6).
- **Backups:** a zip with a manifest, streamed in 1 MiB encrypted segments (Android's GCM buffers the whole message on decrypt). Argon2id password. Automatic backups need the password and use day circles, a time and retention presets (Simple, Balanced, Long-term, Custom), the current design in SPEC §4.11; failures notify on the second in a row.
- **Compatibility:** each version updates from the previous release and restores its own format and the one before it. Ask before removing compatibility code.
- **Crash reports** hold class names and frames only, in `noBackupFilesDir`; messages can carry food names or keys.
- **ML Kit telemetry:** its datatransport queues events for `firebaselogging.googleapis.com`. The manifest removes `TransportBackendDiscovery` and `ManifestPrivacyTest` guards it. The scheduler service stays.
- **Secret scan:** gitleaks 8.30.1 in CI over the full history of every branch, with its checksum verified. Split made-up test keys into two strings so they don't trigger it.
- **CI storage:** 71 debug APKs (3.3 GB) filled a private repo's Actions storage and turned a passing build red. Artifact uploads use `continue-on-error`.
- **Android developer verification:** as of 2026-10-31 enforcement covers participating stores in BR, ID, SG and TH, not direct installs. Google plans all certified devices in 2027. Check before a public release.

### This machine (DEVELOPMENT.md and memory notes)
- JDK 21 at `C:\Program Files\Java\jdk-21.0.12` (`JAVA_HOME`). `java` on PATH is 25; Gradle uses `JAVA_HOME`.
- The Android SDK and Forkcast's build folder physically live inside the Claude desktop app's MSIX cache (`%LOCALAPPDATA%\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local\`), reached through junctions. **Uninstalling the Claude desktop app would delete the SDK.**
- **Gradle inside the Claude app:** creating new folders through those junctions fails, and Kotlin compilation hangs on its session file. Forkcast's workaround uses the real path, with the sandbox off:
  `L='C:\Users\gabri\AppData\Local\Packages\Claude_pzs8sxrjxfjjc\LocalCache\Local'; LOCALAPPDATA="$L" ./gradlew --project-cache-dir "$L\<app>-build\dot-gradle" -Pkotlin.project.persistent.dir="$L\<app>-build\dot-kotlin" --console=plain <tasks>`
- **Python:** run `python -X utf8`. The default reads scripts as cp1252 and silently mangles non-ASCII text.
- **OneDrive** can refuse a directory delete from Python; `rmdir` a moment later works.
- **Emulator:** the window hangs when started from the Claude app. Start headless: `emulator.exe -avd <name> -no-boot-anim -no-snapshot-load -no-window` (boots in about 35 s). Use `MSYS_NO_PATHCONV=1` before adb paths in Git Bash. Rotate with `adb shell cmd window user-rotation lock 1`. The Play Store image's Play Protect asks to scan a new APK. Local mock servers: `adb reverse tcp:PORT tcp:PORT` and `http://127.0.0.1:PORT` (10.0.2.2 doesn't work over the emulator's Wi-Fi).
- **Before pushing,** run CI's exact command. `:app:lintDebug` alone missed a `:core:data` lint error and turned three pushes red.
- **AI without a key:** `tools/screenshots/fake_ai.py` as an OpenAI-compatible service.
