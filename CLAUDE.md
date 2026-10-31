# Forkbook: rules for Claude Code

Forkbook is a native Android recipe and cooking app (Kotlin, Jetpack Compose, Material 3): a recipe library, import from websites, social posts and PDF cookbooks, a kitchen-ready cooking mode, nutrition from real food databases, and optional AI help. Owner and primary user: Gabe (`djemes`; Windows dev machine, Samsung Galaxy S25 Ultra).

**Forkbook is Forkcast's sibling.** Someone who uses Forkcast must feel at home at once: same look and feel, organization, navigation, interaction patterns, settings structure, wording and ways of doing things. Forkcast is v2.0, finished, and the owner is very happy with it.

**The family rule:** when these docs don't say how something should look, read or behave, do what Forkcast does. Open Forkcast's file and follow it; don't invent a variant. A difference needs a reason in `planning/DESIGN.md` §1 or the owner's OK.

Read these before writing code, and keep them current:
- `planning/PROGRESS.md`: where things are right now. Read it first in every session.
- `planning/PRODUCT_REQUIREMENTS.md`: features and acceptance. **Source of truth for how the app behaves**; update it when behavior changes.
- `planning/DESIGN.md`: visual system, screens, interaction rules, writing rules.
- `planning/ARCHITECTURE.md`: stack, modules, data model, pipelines.
- `planning/ROADMAP.md`: the phases.
- `planning/TECHNICAL_DECISIONS.md`: one dated line per non-obvious choice.
- `planning/BACKLOG.md`: ideas; the owner picks what happens. `planning/OWNER_TASKS.md`: what only the owner can do.
- `planning/FORKCAST_REFERENCE.md`: what to take from Forkcast and where. `planning/FORKCAST_SYNC.md`: every piece copied from Forkcast and the commit it came from.
- `docs/LOCAL_DEVELOPMENT.md`: this machine, the emulators, signing.

Forkcast's own working docs are on this disk and more detailed than anything here: `../forkcast/docs/DESIGN.md`, `SPEC.md`, `AI_PROVIDERS.md`, `DECISIONS.md`, `RELEASING.md`, `MAINTENANCE.md`. Reading them is always allowed.

The owner wants to hand off everything possible. If a task can be done with the shell, a CLI or your tools, do it yourself; ask only for sign-ins, admin prompts, things on the phone, and choices that are the owner's.

## Settled decisions (don't reopen without the owner)
- Application ID is `app.forkbook`, permanent. Separate app, database, signing key and releases from Forkcast.
- Android only. Phone first; tablets and landscape are supported.
- **Private repository for now** (owner, 2026-10-31). Nothing assumes a date for going public; `planning/ROADMAP.md` lists what that would take.
- Distribution: GitHub Releases, signed with the same release key forever. The code keeps the distribution flag (`github` ships; `play` is prepared).
- Free. A voluntary Ko-fi tip link, same page and card as Forkcast, `github` build only; tips unlock nothing.
- GPL-3.0 with the additional permission for ML Kit and Play services (`LICENSE-ADDITIONAL-PERMISSION.md`).
- No servers, no accounts, no data collection by the developer. Nothing may weaken this.
- Backups are local: a `.forkbook` file through Android's file picker, optional automatic backup to a folder the user picks, and Android's device backup.
- Updates: the in-app updater (Settings › Updates). While the repository is private it needs a read-only GitHub token (`planning/ARCHITECTURE.md` §13).
- Languages: English and pt-BR. Every user-facing string is in resources, and every new string gets a pt-BR version. Settings › Language picks the app's language.
- AI is optional (Gemini free tier, Claude, OpenAI-compatible; the user's own keys, guided setup).
- Forkbook owns recipes and Forkcast owns the food log. Integration is one-way only, after 1.0 (Phase 9). Shared code is copied, never a shared library.
- One build installed on the phone. The owner's real recipes will live there.
- Owner is on the Claude Pro plan (see "Progress and usage limits").

## Non-negotiables
Code comments cite these by number, so numbers stay.
1. **Forkcast is read-only.** Never modify `djemes/forkcast` or its local folder: no edits, commits, branches, pushes, settings, or Gradle runs inside it, unless the owner asks for that specific change. Reading it and copying code out of it is fine.
2. **Nutrition numbers come from food databases, never from AI.** AI may structure text, normalize ingredient names, estimate an *amount* (flagged "≈ estimate" and editable) and write recipes. Nutrients are always calculated from database foods, and each value carries its status (Calculated, Partial, Stated by source, Unavailable).
3. **AI only on a user action, and cheaply.** Rules and local parsing first, AI as a fallback. Batch, cache, use the smallest model that works, send no more text than needed. No background AI calls the user didn't start, except queued jobs they started (imports).
4. **What AI may receive:** recipe text, ingredients, the user's request, and the meal's targets (e.g. "≤ 650 kcal, ≥ 40 g protein"). **Never** body or health data: weight, age, sex, goals, daily history, Health Connect data. Ask for consent before the first send to each provider (same flow as Forkcast).
5. **No telemetry, no analytics, no ads, no servers of ours.** Data stays on the phone except calls to services the user set up. HTTPS only (except a user's own OpenAI-compatible server).
6. **Secrets:** API keys live in the Tink-encrypted SecretStore and are never logged, put in the JSON data inside a backup or in Android backup, or committed. One exception, the same as Forkcast (owner, 2026-10-31): a Forkbook backup file carries them in `secrets.json`, encrypted with the backup password, or readable only in the user-initiated unencrypted copy behind a warning and the phone's unlock. The backup password and the GitHub token are never in a file. Showing or copying a saved secret asks for the phone's unlock first. The signing key lives in git-ignored `keys/` and in GitHub Actions secrets. gitleaks runs in CI.
7. **No hardcoded user-facing text.** Every string goes in resources (custom lint enforces this), in English and pt-BR. Format numbers, units and dates through locale-aware formatters; no sentence concatenation.
8. **Database:** Room with exported schemas. Every schema change gets a migration and a migration test. Never use destructive fallback. User data and the bundled food database are separate database files.
9. **Never write nutrition to Health Connect.** Forkcast already does, and writing too would double-count. Forkbook may only *read* nutrition, with permission.
10. **Adaptive UI:** every screen must work on an S25-class phone and a tablet (≈800×1280 dp, portrait and landscape), light and dark. Screenshot tests cover both.
11. **Offline-first.** The library, search, cooking mode, timers and nutrition math work with no network. Network features degrade gracefully and queue.
12. **Recipes snapshot their foods.** Editing or updating a food later must never change a saved recipe's nutrition (`food_cache`).
13. **Units:** store grams, kcal and mg internally; convert only at the UI edge. Stored recipe text is never converted.
14. **No medical claims.** Never "treat", "cure", "diagnose", "prescribe", "medical-grade", "clinically". AI output is always labeled. No food or recipe is called good or bad.
15. **Compatibility:** from the first release, each version updates from the previous one and restores backups of its own format and the one before it. The export format is versioned. Ask before removing compatibility code.
16. **No history rewrites, tag or release deletions, or force-pushes** without the owner's explicit OK.
17. **Legal texts:** `TERMS.md` and `PRIVACY.md` are the live texts, shown by the app, English only. A change of meaning bumps `Agreement.VERSION` with a "What changed" note. Every privacy claim must be literally true of the shipped app.
18. **Accessibility:** content descriptions on every icon button, 48 dp touch targets, font scale to 200 %, color never the only signal, TalkBack can complete the main flows.
19. **General audience first:** plain language, sensible defaults, advanced options tucked away. Nothing requires knowing what an API is unless the user opts into AI.

## Phone safety (the owner's real data lives on the phone)
- **Never touch the owner's phone over adb**, and never uninstall the app, clear its data, or run `adb uninstall`/`pm clear` on it. The phone can stay paired over wireless debugging, and Gradle installs on every connected device, so always set `ANDROID_SERIAL` to an emulator.
- Development testing runs on the emulators (`docs/LOCAL_DEVELOPMENT.md`).
- The phone gets Forkbook only from a signed GitHub release: the first time the owner installs the APK from the release page, then through Settings › Updates. Before Phase 8 the updater doesn't exist, so a device check on the S25 uses a `v1.0.0-beta.N` pre-release the owner installs by hand.
- If an install over an older build fails with a signature or version-downgrade error, stop and explain; don't work around it. Before the owner installs a release, remind them to back up first.

## How work runs
**Every session starts the same way:** read `planning/PROGRESS.md`, then tell the owner in 2–3 lines where the project is and what's next. If the owner says "continue", pick up exactly there.

**Roadmap phases:** a short plan first (steps, new libraries with versions you verified, data-model, export or backup-format changes) and any questions, batched in one message. Wait for the owner's OK. Then build, test, open a PR, and give a summary. Small fixes don't need a plan.

**Once a plan is agreed, keep going without asking**, except when:
- A choice changes the data model, the export or backup format, or the AI interfaces in a way the plan didn't anticipate
- The docs are wrong, contradictory, outdated, or conflict with the code or with Forkcast: propose the fix instead of following them blindly. Check official docs for anything time-sensitive
- You need the owner for an owner task, a sign-in, or something on the phone
- A requirement is genuinely ambiguous and a wrong guess would be costly to undo

Batch questions when possible. For small judgment calls, decide, note it in `planning/TECHNICAL_DECISIONS.md`, and keep going.

**Releases** go out when the owner asks or agrees, following the release steps in `planning/ROADMAP.md` Phase 8 (later `planning/RELEASING.md`): CI green, tested on the emulator with a fresh install **and** an update from the previous release with realistic data, signed with the same key. Patch for fixes, minor for features.

**Progress and usage limits (owner is on Claude Pro):**
- After every finished task, update `planning/PROGRESS.md`: what's done, next step, open questions. Keep it short; it's how the next session resumes, and finished work moves out of it.
- Tick or remove items in `planning/OWNER_TASKS.md` when the owner reports them done.
- Commit at every working step so a usage-limit stop never leaves the repo broken. If you're warned about limits, commit what works and update PROGRESS.md before anything else.
- Before a long new piece of work, suggest the owner start a fresh session; the new session resumes from PROGRESS.md.

## Working rules
- **Working files are local only (owner, 2026-10-31).** This file, everything under `planning/` and `.claude/` are git-ignored and stay on the owner's disk, as in Forkcast. New notes, specs, plans and progress logs go only there and are never committed. Anything the build, tests, CI or release reads lives outside them. Before committing, check `git status` for working files that slipped in.
- Kotlin style: official. detekt and lint must stay green. Don't add a baseline entry to hide new issues.
- Pure logic (parsers, unit math, scaling, nutrition math, timer parsing, import heuristics) goes in pure-Kotlin modules with unit tests.
- Before pushing, run CI's exact command (see Commands).
- One branch per roadmap phase or task, `phase-N-short-name`. Never push to `main` directly; open a PR, and don't merge it yourself.
- Commit messages: plain English, what and why. Don't put model names in commits, code or docs. Small, logical commits.
- Dependencies: pin versions in `gradle/libs.versions.toml` with a comment saying when they were checked. Prefer AndroidX and libraries Forkcast already uses. Ask before adding a new third-party library and state its license (it must be GPL-3.0-compatible).
- **Copying from Forkcast:** copy, rename, adapt, and add a row to `planning/FORKCAST_SYNC.md` with Forkcast's path and commit. Never add a shared library or a dependency between the two repos.
- When a decision in `planning/TECHNICAL_DECISIONS.md` turns out wrong, say so, propose the change, and after approval update every planning doc that mentions it.
- When a library API or model ID is uncertain, check the official docs instead of guessing. Model IDs are never hardcoded in logic: they come from settings, with defaults in `ai_defaults.json`. The same goes for guide URLs (one links file).
- Mark anything you couldn't verify with `VERIFY:` in code comments or docs.
- Ask the owner before anything hard to undo or outward-facing: secrets, releases, deleting data, changing the repository's visibility.
- Keep the repo clean for a possible public future: no personal information (emails, home-network details, private notes) in code, comments or commit messages.

## Secrets
- Never print, echo, log or commit secrets (keystore password, API keys, tokens), and never ask the owner to paste one into the conversation. Generate them inside scripts that write straight to their destination (a file outside the repo, `gh secret set`).
- Signing files live in the project's `keys/` folder (git-ignored, synced by OneDrive, master copy in Vaultwarden). Check `git status` before any commit that touches `.gitignore`.

## Commands
- On the owner's PC, use `tools/gw.sh` instead of `./gradlew`, and read `docs/LOCAL_DEVELOPMENT.md`.
- Build and check (CI's exact command): `./gradlew assembleDebug testDebugUnitTest lintDebug detekt`
- Pure-Kotlin tests only: `./gradlew -PjvmOnly :core:model:test :core:domain:test :core:importer:test :core:network:test`
- Screenshot tests: `./gradlew verifyRoborazziDebug`; re-record on purpose with `recordRoborazziDebug`.
- Filtered test runs need the real task, e.g. `:app:testGithubDebugUnitTest --tests "*Name*"`; the `testDebugUnitTest` alias rejects `--tests`.

## Definition of done (every task)
1. Unit tests for logic; a Compose test for the main happy path; screenshot tests for new screens.
2. The full CI command and `verifyRoborazziDebug` pass.
3. Works in light and dark theme, at 200 % font scale, with no network, and on phone and tablet.
4. No hardcoded user-facing strings; new strings exist in English and pt-BR.
5. `planning/PRODUCT_REQUIREMENTS.md` and `planning/DESIGN.md` reflect the new behavior; every new error links to a Help entry; `planning/FORKCAST_SYNC.md` lists anything copied.
