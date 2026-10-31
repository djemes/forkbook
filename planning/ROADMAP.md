# Forkbook: development roadmap

Each phase is one branch and one PR, reviewed and merged by the owner, built on the owner's PC. Phases follow `CLAUDE.md`, "How work runs": plan and questions, the owner's OK, build, test, PR, summary.
Requirement IDs refer to `PRODUCT_REQUIREMENTS.md`. "Match Forkcast's X" means open that Forkcast file or doc section and follow it (`FORKCAST_REFERENCE.md`).

| Phase | Name | Status | Depends on |
|---|---|---|---|
| 0 | Foundation | Done | — |
| 1 | Library core | PR #2 | 0 |
| 2 | Nutrition engine | PR #3 | 1 |
| 2.5 | Family alignment | **Next** | 2 |
| 3 | Cooking mode and timers | | 2.5 |
| 4 | Import: web, share target, social | | 2.5 |
| 5 | AI layer and cookbook import | | 4 |
| 6 | Ask, ideas, write and adapt | | 2, 5 |
| 7 | Shopping list, targets, backups | | 2.5 |
| 8 | Polish and release 1.0 | | all |
| 9 | Send to Forkcast | After 1.0 | 8 |

Phases 3 and 4 can run side by side if they touch different modules. Keep to one writer per set of files.

---

## Phase 0: Foundation (done)
Gradle skeleton, modules, flavors, signing, lint, detekt, CI, gitleaks, theme, navigation shell, Roborazzi, placeholder icon. The tab shell from this phase is replaced in Phase 2.5.

## Phase 1: Library core (PR #2)
LIB-1…7, NAV-2, NAV-3, SET-1, part of SET-7.
- Room user DB, repositories, FTS search, filters and sorts.
- Screens: Library, Recipe detail, Recipe editor; duplicate, delete with undo, favorite, cover image. Origin badges, personal-only flag.

**Acceptance:** create, edit, duplicate, delete and undo work. Search finds by ingredient in < 100 ms with 1,000 seeded recipes (test). Screenshot tests for Library, Detail and Editor on phone + tablet, light + dark. Migration test infrastructure is in place.

## Phase 2: Nutrition engine (PR #3)
NUT-1…7, CK-7 and CK-8 math (UI in Phase 3), SET-4.
- `tools/fooddb/`, `IngredientLineParser`, `UnitConverter`, `Scaler`, `NutritionCalculator`, `TemperatureConverter`, ported USDA and OFF clients, matching, match picker, nutrition panel, status badges.

**Acceptance:** for 20 hand-checked fixture recipes, calculated kcal per serving is within ±5 % of a manual calculation from the same USDA foods. Partial and unavailable values never show as 0. Changing servings or amounts updates nutrition live. Offline nutrition works with no key.

## Phase 2.5: Family alignment
Goal: Forkbook feels like Forkcast before more screens are built on the wrong shell. **UI layer only; no schema change, and the data model, repositories and nutrition engine stay as they are.** Follow `DESIGN.md`. List every copied piece in `FORKCAST_SYNC.md`, and check that file's Phase 0–2 rows.

**Shell (retrofit)**
- NAV-1: remove `ForkbookNavShell` and `NavigationSuiteScaffold`. Library is the one home; Shopping list and Settings open from its header as full pages with a back arrow. Drop the `material3-adaptive` navigation-suite dependency if nothing else uses it, and keep the list-detail pane.
- Use type-safe `@Serializable` destinations like `ForkcastNavHost.kt`.
- Screen transitions: shared axis X forward, the back slide, predictive back, as in `ForkcastNavHost.kt`. Today's plain fade goes.
- `LocalUriHandler` → `LinkOpener` at the root; source links open in Custom Tabs (IMP-11).

**Shared parts (retrofit)**
- Copy `ui/common`: `AdvancedSection`, `DeviceAuth`, `Discard`, `Entrance`, `Keyboard`, `LinkOpener`, `SavedKey`, `SecureWindow`, `ToggleRow`.
- Editor: match Forkcast's recipe editor (DESIGN §7): back arrow, ⋮, full-width Save at the bottom with a "what's missing" line; the shared discard dialog and its wording.
- Settings: SET-0 structure with `SettingsScaffold`, one-line summaries and sub-screens. Appearance and About move to their own screens; Units is built now because first run asks it.
- Food databases: `KeyItem` → `SavedKey` (show and copy behind the phone's unlock, `FLAG_SECURE`, clipboard clearing). USDA gets Forkcast's numbered steps and "Check and save": a rejected key isn't saved, and no connection offers "Save anyway".
- Favorites: star, not heart (`ic_star`, `ic_star_outline`).
- Wording pass over all 244 strings against DESIGN §16, for example "System default" for "Same as the phone" and "Use wallpaper colors".
- Motion: `ScreenEntrance`, bars filling on first sight, `animateItem` on the library list and ingredient rows.
- About: Forkcast's order, attributions (USDA, Open Food Facts) and the non-affiliation note, food credits on matched foods.

**Added foundations**
- FIRST-1…3: the agreement gate, Welcome, Units, Extras (with the cards that exist), the empty Library. `DevicePrefs` for per-phone state. First drafts of `TERMS.md` and `PRIVACY.md`, true of what's built, with the recipe-specific sections (LEGAL-1…3).
- HELP-1…3: the Help framework, with entries for what's built and a glossary.
- SET-8, language: `values-pt-rBR/` with every existing string, `locales_config.xml`, `AppLanguage`, Settings › Language, `android:localeConfig`, `pt-rBR` in `localeFilters`; lint's missing-translation check as an error.
- Guard tests: `WritingRulesTest`, `ManifestPrivacyTest`, `BackupRulesTest`, `AppLanguageTest`, `HelpLinksTest`, `AgreementScreenTest`, `LegalDocsTest`, `KeyProtectionTest`.
- Rewrite `ShellNavigationTest` and `ShellScreenshotTest`; re-record the Roborazzi baselines on purpose and check them by eye.
- Reword the `no-android-sdk` job's comment in `ci.yml`, which still mentions cloud sessions.

**Acceptance**
- From Library, Settings and Shopping list are one tap away, with no bottom bar or rail on any window size.
- Side by side on the emulator with Forkcast: back swipe, Settings layout, discard dialog, saved key, snackbars and motion match.
- A fresh install opens on the agreement, can't pass without both confirmations, and reaches an empty Library with "Start your library". Decline closes the app.
- The app runs in pt-BR with nothing in English except the legal texts; the pseudo-locales show no clipped or hardcoded text.
- Every guard test is in CI and green; all phone and tablet screenshots, light and dark, were looked at.

## Phase 3: Cooking mode and timers
CK-1…11, SET-2, SET-9.
- `TimerParser` (domain, tests). Timer engine (Room, AlarmManager, receivers, boot reschedule, notification channels, chronometer notification, Live Update on 16+). Clock-app hand-off. Permission flows (notifications, exact alarms) in context, Forkcast's way: one plain sentence, then the system dialog.
- Cooking UI per DESIGN §8: step pager, mise en place, ingredients for this step, timer tray, servings scaler, units chip (temporary styling + reset), keep screen on, finish screen. Tablet two-pane. State restoration.
- `ClockFormat` for every time shown. Settings › Cooking and Settings › Notifications (Forkcast's channel and permission patterns). Help entries. pt-BR for all new strings.
- Add the notifications card to first run's Extras.

**Acceptance:** unit and screenshot tests pass; Robolectric tests for timer state transitions. The NFR-4 test matrix in `ARCHITECTURE.md` §8 passes on the emulator; the same matrix on the S25 goes to the owner with a `v1.0.0-beta.N` (Phase 8 at the latest). Two simultaneous timers ring correctly. The units chip resets on leaving the recipe and never changes the Settings default.

## Phase 4: Import: web, share target, social
IMP-1…4, 6 (without the "watch video" option), 9…11, plus the IMP-5 and IMP-7 flows without AI (AI comes in Phase 5).
- `ShareActivity`, `import_job`, `ImportWorker` (network constraint, retries; each run schedules its own next try, never WorkManager's hidden backoff), Imports screen (queue, states, retry, discard) with Forkcast's status card (DESIGN §9).
- **Add button and Add sheet** (NAV-4, retrofit of "New recipe"): match Forkcast's Log sheet.
- `:core:importer`: JSON-LD/microdata Recipe extraction (fixtures from 30+ real sites saved as test files), main-text extraction, URL classification, TikTok and YouTube oEmbed, Instagram preview metadata, a "paste caption" input, YouTube Data API (optional key).
- Review screen with provenance markers, edits as a draft; duplicate detection; attribution.
- Update `PRIVACY.md` for the new connections. Help entries for every import error.

**Acceptance:** ≥ 90 % of the 30 fixture sites import title, ingredients and steps with **zero AI calls**. Sharing a link from Chrome returns the user to Chrome with a confirmation (emulator; real Instagram, TikTok and YouTube apps in Phase 8). Offline share → queued → processed when online.

## Phase 5: AI layer and cookbook import
DSC-11, SET-3, IMP-5…8 with AI, NUT-3 AI fallback.
- Port Forkcast's providers, `AiChain`, `AiDefaults` (`ai_defaults.json`), `GuideLinks`, per-recipient consent, usage and cost.
- **Match Forkcast's AI screens** (DESIGN §10): Settings › AI services, the five-step setup guide, "Set up AI (optional)", service cards with arrows, Add backup model, soft key-format check, key check before saving.
- Typed tasks: `parse_recipe`, `normalize_ingredients`, `find_source`, `segment_cookbook`. Result cache. Limit-paced queue (`WAITING_AI_QUOTA`) with visible next-try times.
- Cookbook: PDF picker and share, text layer + OCR fallback, `CookbookSegmenter` rules + checklist UI, batch parse with progress.
- A request-privacy unit test (no body or health data in any serialized request). `NoSecretAnywhereTest`. Consent test: no request without recorded consent.
- Add the AI card to first run's Extras. Update `PRIVACY.md`.

**Acceptance:** a 20-recipe text PDF produces a correct checklist with ≥ 18/20 recipes detected **by rules alone**. A 3-page scanned sample is readable after OCR. Reaching a limit pauses the queue and resumes after the reset. Each AI call's cost appears in usage. With no AI service, every core feature works and no screen shows an AI error.

## Phase 6: Ask, ideas, write and adapt
DSC-1…6.
- `AskParser` (rules) with library results and fit hints; "Get ideas", "Write this recipe", "Find it on the web" hand-off; Adapt sheet with presets; before → after nutrition diff; AI-adapted lineage.

**Acceptance:** "650 kcal, chicken, Asian" shows library matches with zero AI calls. Ideas take one call. A written recipe's nutrition is calculated locally, and an off-target result is flagged with a fix offered. An adapted recipe saves as a new linked recipe.

## Phase 7: Shopping list, targets, backups
SHOP-1…2, SET-5, SET-6.
- Shopping list; Settings › Meal targets.
- **Match Forkcast's Backup & data** (DESIGN §13; `ui/backup/`, Forkcast SPEC §4.11) control for control, including the phone's unlock on every sensitive action. The file is `2026-10-29_0300_forkbook-backup.forkbook` with `manifest.json`, `forkbook.json`, `secrets.json`, `images/`. Export schema file and round-trip test. No separate JSON export button, as in Forkcast 2.0.
- "Time for a backup" card; "Backup problems" channel; Android backup rules, `BackupRulesTest` extended; missing-keys card after a device restore.
- First run: "Restore a backup" and the automatic backup card.

**Acceptance:** backup → wipe → restore reproduces every recipe, image, setting, timer preference and API key (keys per `CLAUDE.md` rule 6, encrypted unless the user chose the unencrypted copy). A wrong password changes nothing. Retention presets on seeded backups keep exactly the expected files and never touch other files. Damaged, oversized and wrong-format files are refused. A migration test runs from the first released schema.

## Phase 8: Polish and release 1.0
The repository stays private (owner, 2026-10-31).
- Emulator passes on the S25 AVD + tablet AVD (portrait/landscape, light/dark, font scale 2.0, TalkBack spot-check). The Phase 3 timer matrix on the real S25. Share from the real Instagram, TikTok, YouTube and Chrome apps (records O3).
- Baseline profile; startup and scroll checks (NFR-3); APK size check.
- **Updater with a token** (SET-7): port Forkcast's page as it was while Forkcast was private (tag `v1.8.9`): Settings › Updates, with the GitHub token under Advanced through `SavedKey`, never in a backup. Checksums, signing-certificate check, Beta updates, automatic daily check. Every request stays authenticated, and the asset request carries exactly one `Accept` header.
- SET-10: **Ko-fi card** and Support Forkbook in About; `Distribution.hasDonationLink`.
- Crash reports (`CrashReports`, the Library card, Save report…).
- Icon and logo (DESIGN §17). Help complete; `HelpLinksTest` green.
- `release.yml`, `.github/release-notes/`, GitHub secrets. Release assets: `Forkbook-vX.Y.Z.apk`, `SHA256SUMS`, R8 mapping.
- Legal: final `TERMS.md` and `PRIVACY.md` against the shipped app; permissions table test. `SECURITY.md` adapted from Forkcast's current one, every claim checked against Forkbook's code. README stays a short developer page while private.
- Write `planning/RELEASING.md`, `MAINTENANCE.md` and move machine notes as Forkcast has them; yearly check includes `FORKCAST_SYNC.md`.
- Tag `v1.0.0`. The owner installs it from the release page, then Settings › Updates carries every later version.

**Acceptance:** all NFRs checked. A fresh install, and an update from the previous beta with realistic data, both work on the emulator. The release APK is signed; the updater updates from a private release with a token and refuses a wrong checksum or certificate; a fresh install on the S25 from the release page works. No claim in `PRIVACY.md`, `TERMS.md` or `SECURITY.md` is untrue of the shipped app.

## Phase 9: Send to Forkcast (after 1.0; optional)
One-way, per serving (owner, 2026-10-31). Details in `ARCHITECTURE.md` §11.
- Freeze **share format v1** with a JSON Schema and fixtures in Forkbook.
- Forkbook: "Send to Forkcast" (INT-1; explicit intent if installed, share sheet otherwise).
- Forkcast has no way to receive this today. The owner asks for a **separate Forkcast-session prompt** to build its side. This phase never edits Forkcast.

## Going public (not scheduled; the owner decides)
Everything Forkbook needs to go public, kept out of the phases while the repository is private. Follow Forkcast's `docs/archive/roadmap-2.0/PHASE_5_PUBLIC.md`.
- Secret scan and personal-information review of the full history; decide about old commits that hold `planning/` (O6). A history clean-up must keep the commit count rising.
- README as a product page, INSTALL, SUPPORT, CONTRIBUTING, FUNDING, issue templates, Pages site.
- Replace the updater's token with Forkcast's tokenless version; show Source and releases and Report a problem in About.
- Trademark check, lawyer review, Android developer verification.

## Future
See `BACKLOG.md`.
