# Forkbook: development roadmap

Each phase is one branch and one PR (after Phase 0), reviewed and merged by the owner. "Where" says whether the phase needs the owner's PC.
Requirement IDs refer to `PRODUCT_REQUIREMENTS.md`.

**Cloud credit plan:** the credit runs out in a few days. Phases 1, 2, 4 and 5 are the most logic-heavy and the best fit for the cloud, so do them first there. Phase 3's code can also be written in the cloud, with device verification batched into Phase 8. If credit remains, continue with 6 and 7.
**Parallel work:** after Phase 1 is merged, up to two cloud sessions may run at once if they touch different modules (e.g. Phase 2 in `:core:domain` + nutrition and Phase 4 in `:core:importer`). More than two isn't recommended (merge conflicts, review load).

| Phase | Name | Where | Depends on |
|---|---|---|---|
| 0 | Foundation | **Local** | — |
| 1 | Library core | Cloud | 0 |
| 2 | Nutrition engine | Cloud | 1 |
| 3 | Cooking mode and timers | Cloud code, **local** check | 1 (2 for the units chip) |
| 4 | Import: web, share target, social | Cloud (+ local share test) | 1, 2 |
| 5 | AI layer and cookbook import | Cloud | 4 |
| 6 | Ask, ideas, write and adapt | Cloud | 2, 5 |
| 7 | Shopping list, targets, backups | Cloud | 1 |
| 8 | Polish and release 1.0 | **Local** | all |
| 9 | Forkcast integration | Local, both repos | 8 |

---

## Phase 0: Foundation (local)
**Tasks**
- Inspect the environment; read Forkcast and its local docs read-only; add "Notes from Forkcast's local docs" to `FORKCAST_REFERENCE.md`.
- Present the foundation proposal (R1, R7, R9, R11) → approval.
- Gradle skeleton: version catalog re-checked; modules (R1); build output outside OneDrive; versioning by commit count; flavors `github`/`play`; signing from `keys/` (new key).
- Copy `:lint-checks`, `config/detekt`, `.gitignore` (keep `keys/`, but **don't** ignore `CLAUDE.md` or `planning/` for now), `.gitleaksignore` pattern, CI (`ci.yml`, `secret-scan.yml`), LICENSE files.
- Theme: `ForkbookTheme` with the tomato palette, a contrast unit test, Manrope, light and dark, dynamic color option.
- Navigation shell: Library / Shopping / Settings, adaptive (bar vs rail), empty states.
- Roborazzi set up with phone and tablet configurations and the first screenshot test.
- Placeholder launcher icon in the Forkcast style.
- `tools/cloud/setup.sh` (see `CLOUD_SESSIONS.md`).
- Private repo `djemes/forkbook` (on approval), push `main`.

**Acceptance**
- `./gradlew assembleDebug testDebugUnitTest lintDebug detekt` passes locally and in CI; gitleaks passes.
- The app installs on the S25-class AVD and the tablet AVD, light and dark. Screenshots sent to the owner.
- `:core:model`, `:core:domain` and `:core:importer` build and test with **no Android SDK** (checked by running with `ANDROID_HOME` unset, or by documented reasoning).
- The keystore is outside git; its location is reported to the owner.

## Phase 1: Library core (cloud)
LIB-1…7, NAV-1…3, SET-1, part of SET-7.
- Room user DB v1 (recipe, ingredient, step, tag, food_cache stub), schema exported, the first migration test harness.
- Repositories; FTS search; filters and sorts (nutrition filters stubbed until Phase 2).
- Screens: Library (list/grid, search, filters, Imports chip placeholder), Recipe detail (adaptive two-column on tablets), Recipe editor (ingredients and steps reorderable, groups and sections), duplicate, delete with undo, favorite, cover image (camera/gallery, re-encoded, EXIF stripped).
- Origin badges, personal-only flag (UI).
- Settings skeleton (appearance, about, licenses).

**Acceptance:** create, edit, duplicate, delete and undo work. Search finds by ingredient in < 100 ms with 1,000 seeded recipes (test). Screenshot tests for Library, Detail and Editor on phone + tablet, light + dark. Migration test infrastructure is in place.

## Phase 2: Nutrition engine (cloud)
NUT-1…7, CK-7 and CK-8 math (UI in Phase 3), SET-4.
- `tools/fooddb/`: download FDC Foundation + SR Legacy + FNDDS and build `fooddb.db` (foods, nutrients per `NutrientKey`, portions, FTS, synonyms). Report the size (O1). Pin the dataset release date.
- `IngredientLineParser`, `UnitConverter`, `Scaler` (kitchen rounding), `NutritionCalculator` (+ statuses), `TemperatureConverter`. Exhaustive unit tests (≥ 300 parser cases from real recipe lines, including fractions, ranges, cans, "to taste").
- Ported USDA and OFF clients from Forkcast; matching (memory → synonyms → FTS → online); match-picker UI; nutrition panel on the recipe detail; status badges.

**Acceptance:** for 20 hand-checked fixture recipes, calculated kcal per serving is within ±5 % of a manual calculation from the same USDA foods. Partial and unavailable values never show as 0. Changing servings or amounts updates nutrition live. Offline nutrition works with no key.

## Phase 3: Cooking mode and timers (cloud code, local check)
CK-1…11, SET-2.
- `TimerParser` (domain, tests). Timer engine (Room, AlarmManager, receivers, boot reschedule, notification channels, chronometer notification, Live Update on 16+). Clock-app hand-off. Permission flows (notifications, exact alarms) in context.
- Cooking UI: step pager, mise en place, ingredients for this step, timer tray, servings scaler, units chip (temporary styling + reset), keep screen on, finish screen. Tablet two-pane. State restoration.

**Acceptance:**
- **Cloud:** unit and screenshot tests pass; Robolectric tests for timer state transitions.
- **Local (can be batched into Phase 8):** the NFR-4 test matrix in `ARCHITECTURE.md` §8 passes on the emulator **and** the S25. Two simultaneous timers ring correctly. The units chip resets on leaving the recipe and never changes the Settings default.

## Phase 4: Import: web, share target, social (cloud + local share test)
IMP-1…4, 6 (without the "watch video" option), 9…11, plus the IMP-5 and IMP-7 flows without AI (AI comes in Phase 5).
- `ShareActivity`, `import_job`, `ImportWorker` (network constraint, retries), Imports screen (queue, states, retry, discard).
- `:core:importer`: JSON-LD/microdata Recipe extraction (fixtures from 30+ real sites saved as test files), main-text extraction, URL classification, TikTok and YouTube oEmbed, Instagram preview metadata, a "paste caption" input, YouTube Data API (optional key).
- Review screen with provenance markers; duplicate detection; attribution.

**Acceptance:** ≥ 90 % of the 30 fixture sites import title, ingredients and steps with **zero AI calls**. Sharing a link from Chrome returns the user to Chrome with a confirmation (local check on the emulator; real Instagram/TikTok/YouTube apps in Phase 8). Offline share → queued → processed when online.

## Phase 5: AI layer and cookbook import (cloud)
DSC-11, SET-3, IMP-5…8 with AI, NUT-3 AI fallback.
- Port Forkcast's providers, `AiChain`, `AiDefaults` (`ai_defaults.json`), consent, usage and cost, AI settings screens (order, keys, test).
- Typed tasks: `parse_recipe`, `normalize_ingredients`, `find_source`, `segment_cookbook`. Result cache. Quota-paced queue (`WAITING_AI_QUOTA`).
- Cookbook: PDF picker and share, text layer + OCR fallback, `CookbookSegmenter` rules + checklist UI, batch parse with progress.
- A request-privacy unit test (no body or health data in any serialized request).

**Acceptance:** a 20-recipe text PDF produces a correct checklist with ≥ 18/20 recipes detected **by rules alone**. A 3-page scanned sample is readable after OCR. Quota exhaustion pauses the queue and resumes after the reset. Each AI call's cost appears in usage.

## Phase 6: Ask, ideas, write and adapt (cloud)
DSC-1…6, 9 (Later: skip if credit is short).
- `AskParser` (rules) with library results and fit hints; "Get ideas", "Write this recipe", "Find it on the web" hand-off; Adapt sheet with presets; before → after nutrition diff; AI-adapted lineage.

**Acceptance:** "650 kcal, chicken, Asian" shows library matches with zero AI calls. Ideas take one call. A written recipe's nutrition is calculated locally, and an off-target result is flagged with a fix offered. An adapted recipe saves as a new linked recipe.

## Phase 7: Shopping list, targets, backups (cloud)
SHOP-1…2, SET-5, SET-6, export.
- Shopping list; daily budget and default meal targets; Forkcast's backup system ported (password, now/auto folder, retention, restore); JSON export + schema file.

**Acceptance:** backup → wipe → restore reproduces every recipe, image, setting, timer preference and API key (keys per `CLAUDE.md` rule 6, encrypted unless the user chose the unencrypted copy). A migration test runs from the first released schema.

## Phase 8: Polish and release 1.0 (local)
- Emulator passes on the S25 AVD + tablet AVD (portrait/landscape, light/dark, font scale 2.0, TalkBack spot-check). The Phase 3 timer matrix on the real S25. Share from the real Instagram, TikTok, YouTube and Chrome apps (records O3).
- Baseline profile; startup and scroll checks (NFR-3); APK size check.
- PRIVACY.md, TERMS.md, README, INSTALL (adapted from Forkcast); release workflow; updater decision (O5).
- **Remove `planning/`** from the repo and trim `CLAUDE.md` (O6). Keep a private copy of the planning docs outside the repo.
- Tag `v1.0.0`.

**Acceptance:** all NFRs checked; release APK signed and installed over the debug build on the S25 without data loss.

## Phase 9: Forkcast integration (later; local; two repos)
- Freeze **share format v1** (`ARCHITECTURE.md` §11) with a JSON Schema and fixtures in Forkbook.
- Forkbook: "Send to Forkcast" (explicit intent if installed, share sheet otherwise).
- Then the owner asks for a **separate Forkcast-session prompt** (written from the then-current Forkbook model) to implement Forkcast's side: receive, choose servings or ingredients, log. Optionally the reverse "remaining today" channel (O7).

## Future (not scheduled)
Pantry and inventory; meal planning; merged shopping lists by aisle; collections; ratings; hands-free voice; live web search via provider tools; cloud sync and accounts; multiple users; public sharing (excluding personal-only recipes); pt-BR and more languages; Play Store release.
