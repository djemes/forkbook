# Progress

Read this first in every session. Update it after every finished piece of work and keep it short: this file is where things stand now, not a history. History is in git and `TECHNICAL_DECISIONS.md`.

## Now

**Phases 0, 1 and 2 are built.** Phases 1 and 2 are in open PRs. **Next: Phase 2.5, Family alignment** (`ROADMAP.md`), once the PRs below are merged. Nothing is on the phone yet.

## Current state

| | |
|---|---|
| Open PRs | `djemes/forkbook` #2 Phase 1 → `main`, #3 Phase 2 → #2's branch, #4 stop tracking working files → #3's branch |
| Repository | Private (owner, 2026-10-31) |
| Formats | User DB v2, food database release `2026-10-31.1`, no backup format yet, no agreement yet |
| Build | Gradle 9.8.2, AGP 9.4.1, Kotlin 2.4.21, compile/target SDK 37, minSdk 29 |
| Signing | Release key in `keys/`, alias `forkbook` |

## Open with Claude

- Phase 2's PR lists notes for later phases: `statedNutritionJson` is assumed flat per serving, and Phase 4 takes DB version 3 and rebases on Phase 2.
