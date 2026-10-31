# Forkbook: rules for Claude Code

Forkbook is a personal Android recipe and cooking companion (Kotlin, Jetpack Compose, Material 3). Owner: Gabe (`djemes`). Product and technical context lives in `planning/` (temporary; it's removed at roadmap Phase 8, and then this file is trimmed to the rules that still apply).

## Non-negotiables
1. **Forkcast is read-only.** Never modify `djemes/forkcast` or its local folder: no edits, commits, branches, pushes, settings, or Gradle runs inside it. Reading it and copying code out of it is fine.
2. **Nutrition numbers come from food databases, never from AI.** AI may structure text, normalize ingredient names, estimate an *amount* (flagged "≈ estimate" and editable) and write recipes. Nutrients are always calculated from database foods, and each value carries its status (Calculated, Partial, Stated by source, Unavailable).
3. **AI only on a user action, and cheaply.** Rules and local parsing first, AI as a fallback. Batch, cache, use the smallest model that works, send no more text than needed. No background AI calls the user didn't start, except queued jobs they started (imports).
4. **What AI may receive:** recipe text, ingredients, the user's request, and the meal's targets (e.g. "≤ 650 kcal, ≥ 40 g protein"). **Never** body or health data: weight, age, sex, goals, daily history, Health Connect data. Ask for consent before the first send to each provider (same flow as Forkcast).
5. **No telemetry, no analytics, no ads, no servers of ours.** Data stays on the phone except calls to services the user set up. HTTPS only (except a user's own OpenAI-compatible server).
6. **Secrets:** API keys live in the Tink-encrypted SecretStore and are never logged, put in the JSON data export or Android backup, or committed. One exception, the same as Forkcast (owner, 2026-10-31): a Forkbook backup file carries them in `secrets.json`, encrypted with the backup password, or readable only in the user-initiated unencrypted copy behind a warning and the phone's unlock. The backup password itself is never in a file. The signing key lives in git-ignored `keys/` and in GitHub Actions secrets, **never in a cloud session**. gitleaks runs in CI.
7. **No hardcoded user-facing text.** Every string goes in resources (custom lint enforces this). Format numbers, units and dates through locale-aware formatters. Build for many languages from day one: English ships first, then pt-BR.
8. **Database:** Room with exported schemas. Every schema change gets a migration and a migration test. Never use destructive fallback. User data and the bundled food database are separate database files.
9. **Never write nutrition to Health Connect.** Forkcast already does, and writing too would double-count. Forkbook may only *read* nutrition, with permission.
10. **Adaptive UI:** every screen must work on an S25-class phone (≈411×891 dp) and a tablet (≈800×1280 dp portrait and landscape), light and dark. Screenshot tests cover both.

## Working rules
- Kotlin style: official. detekt and lint must stay green. Don't add a baseline entry to hide new issues.
- Pure logic (parsers, unit math, scaling, nutrition math, timer parsing, import heuristics) goes in pure-Kotlin modules with unit tests. These build and test without the Android SDK.
- Before pushing: `./gradlew assembleDebug testDebugUnitTest lintDebug detekt`. In a cloud session without the SDK, at least run the pure-Kotlin module tests and let CI do the rest; check the CI result before calling a phase done.
- One branch per roadmap phase or task, `phase-N-short-name`. Never push to `main` directly after Phase 0; open a PR.
- Commit messages: plain English, what and why. Don't put model names in commits, code or docs.
- Dependencies: pin versions in `gradle/libs.versions.toml` with a comment saying when they were checked. Prefer AndroidX and libraries Forkcast already uses. Ask before adding a new third-party library and state its license (it must be GPL-3.0-compatible).
- When a decision in `planning/TECHNICAL_DECISIONS.md` turns out wrong, say so, propose the change, and after approval update every planning doc that mentions it.
- Mark anything you couldn't verify with `VERIFY:` in code comments or docs.
- Ask the owner before anything hard to undo or outward-facing: repo creation, secrets, releases, deleting data, force-pushes.

## Commands
- Build and check: `./gradlew assembleDebug testDebugUnitTest lintDebug detekt`
- Pure-Kotlin tests only, no SDK needed: `./gradlew -PjvmOnly :core:model:test :core:domain:test :core:importer:test :core:network:test`
- Screenshot tests: `./gradlew verifyRoborazziDebug`; re-record on purpose with `recordRoborazziDebug`.
- Filtered test runs need the real task, e.g. `:app:testGithubDebugUnitTest --tests "*Name*"`; the `testDebugUnitTest` alias rejects `--tests`.
- On the owner's PC, use `tools/gw.sh` instead of `./gradlew`, and read `docs/LOCAL_DEVELOPMENT.md`. Never install on the owner's phone: set `ANDROID_SERIAL` to an emulator.
