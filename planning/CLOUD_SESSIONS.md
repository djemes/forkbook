# Forkbook: cloud sessions

Cloud sessions (Claude Code on the web) run in a fresh Linux container that clones `djemes/forkbook` from GitHub. They can only see what's on GitHub, so `CLAUDE.md` and `planning/` are committed. Checked in the planning session (2026-10-31):
- there's **no emulator** (no `/dev/kvm`);
- the default network blocked `dl.google.com`, where the Android SDK downloads from;
- Maven Google and Gradle are reachable;
- there are 4 CPUs and 15 GB RAM.

Checked in the first cloud session (2026-10-31): with the domains below allowed, all of them answer, and so do Maven Google and Gradle. Maven Central rate-limits the container (HTTP 429), so the setup script points cloud builds at Google's mirror of Central (see below).

## 1. One-time setup (owner, in the claude.ai environment settings)
Open the cloud environment menu in a session's title bar → **Edit** (steps: [cloud environments docs](https://code.claude.com/docs/en/cloud-environments#network-access)).
1. **Network access:** keep package managers allowed. Under Allowed domains add:
   - `dl.google.com` (Android SDK)
   - `fdc.nal.usda.gov` and `api.nal.usda.gov` (Phase 2 food DB build and tests)
   - `world.openfoodfacts.org`
2. **Setup script:** paste the contents of `tools/cloud/setup.sh` (written in Phase 0; outline below). The script can't read the environment's secrets, and it doesn't need any.
3. **Repositories:** the session uses `djemes/forkbook`. Forkcast can be attached **read-only** when a session needs it (the session asks to add `djemes/forkcast`; it must never push there).
4. **No secrets** in the cloud environment: no signing key, no AI keys. Debug builds use the standard debug key; AI code is tested against a fake server (like Forkcast's `tools/screenshots/fake_ai.py`) or recorded fixtures.

### `tools/cloud/setup.sh`
The script is in the repo. It installs command-line tools build 15859902 (SHA-1 checked; newer builds add an Android CLI that collects usage data), `platform-tools`, `platforms;android-37.0` and `build-tools;37.0.0`, then writes `local.properties`.
- Build 15859902 still ships `bin/android`, a launcher that downloads that CLI the first time it runs. Nothing uses it, so the script deletes it.
- Maven Central answers cloud containers with HTTP 429. Gradle treats that as an error instead of trying the next repository, and Robolectric can't download its `android-all` jars, so builds and screenshot tests fail. The script writes a Gradle init script to `~/.gradle/init.d/` that sends Central requests, including Robolectric's, to Google's mirror (`maven-central.storage-download.googleapis.com`), which serves the same files. CI and local builds don't run the script.
- It always exits 0. If the SDK download fails, the session still starts, and the pure Kotlin modules still work with `-PjvmOnly`.
- `.github/workflows/cloud-setup-check.yml` proves it on a clean Linux machine. Run that workflow by hand after changing the script.
- Checked in the first cloud session: `sdkmanager` works through the container's proxy, the script finds the checkout, and `./gradlew assembleDebug testDebugUnitTest lintDebug detekt` and `verifyRoborazziDebug` pass (about 8 minutes from a cold Gradle cache).
- After changing the script, paste it into the environment's setup box again.

## 2. Rules for every cloud session
- Read `CLAUDE.md`, then the phase's section in `planning/ROADMAP.md` and the relevant parts of the other planning docs.
- Work on branch `phase-N-short-name` from the latest `main`. Push often (the container is temporary), and open a PR when the phase is done. Don't merge it yourself.
- Verify:
  - Run the JVM module tests (with no SDK: `./gradlew -PjvmOnly :core:model:test :core:domain:test :core:importer:test :core:network:test`) and, if the SDK is set up, `./gradlew assembleDebug testDebugUnitTest lintDebug detekt` and the Roborazzi screenshot tests.
  - Push and check the **GitHub Actions** CI result before calling the phase done. If CI fails, fix the cause.
  - Never skip or disable tests to get green.
- UI checks without an emulator: Roborazzi screenshots for phone (411×891 dp) and tablet (800×1280 / 1280×800 dp), light and dark. Attach the key screenshots to the PR description.
- List in the PR anything that needs a **local device check** (timers, share sheet from real apps, camera, OCR on real pages). Batch them for Phase 8.
- Cost discipline:
  - Read only the files you need.
  - Don't re-run full builds when a module test answers the question.
  - Don't attach Forkcast unless the phase needs code from it.
- Update `planning/` docs when a decision changes, after asking the owner, and mention it in the PR.

## 3. Phase prompt (paste into a new cloud session; change N, the name and any notes)
```
You're working on Forkbook (repo djemes/forkbook), my Android recipe and cooking app, in a cloud session.
Read CLAUDE.md first, then planning/ROADMAP.md "Phase N: <name>", then the parts of
planning/PRODUCT_REQUIREMENTS.md, planning/ARCHITECTURE.md and planning/TECHNICAL_DECISIONS.md that the
phase references. Follow planning/CLOUD_SESSIONS.md §2.

Goal: complete Phase N on branch phase-N-<short-name>, meeting its acceptance criteria, and open a PR.
Before writing code, give me a short plan (tasks in order, risks, anything in the docs you disagree with) and
wait for my OK. If you need Forkcast code, add djemes/forkcast read-only and copy from it; never push to it.
If something needs my phone or the emulator, list it in the PR under "Local checks".
Notes for this phase: <anything new since planning, or "none">
```

## 4. After a cloud phase
The owner reviews the PR (the CI result, the screenshots, the "Local checks" list), merges it, and starts the next phase's session. Before the credit expires, make sure everything is pushed. Unpushed work in a cloud container is lost when it's reclaimed.
