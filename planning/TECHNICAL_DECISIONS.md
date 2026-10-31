# Forkbook: technical decisions

Status:
- **Confirmed**: agreed with the owner. Change only with the owner's approval.
- **Recommended**: the planning session's recommendation. The first session validates it, and items marked *needs approval* are presented before building.
- **Open**: still to decide; the phase in brackets is when.

Date of planning: 2026-10-31. Add new entries at the end, dated.

## Confirmed
| # | Decision | Why |
|---|---|---|
| C1 | Separate app **Forkbook**, `app.forkbook`, private repo `djemes/forkbook`. Forkcast is read-only reference | Independence; no accidental coupling |
| C2 | License: **GPL-3.0 plus Forkcast's additional permission** (ML Kit / Play services). Copying Forkcast code is allowed | Same owner; ML Kit is used for OCR |
| C3 | Same stack, module style and conventions as Forkcast | Proven; same person maintains both |
| C4 | Same design family; **distinct accent** (tomato red, where Forkcast is green: primary color, logo); family link must stay obvious | Owner request (changed from terracotta, 2026-10-31) |
| C5 | Forkbook owns recipes; Forkcast stays the food log; the share format is one-way and per serving (changed 2026-10-31) | One source of truth; least to maintain |
| C6 | Nutrition only from food databases; AI never produces nutrient numbers; statuses Calculated / Partial / Stated by source / Unavailable | Accuracy and trust |
| C7 | AI may receive the request and the **meal-level** targets; never body or health data; consent per provider | Owner agreed; Forkcast's privacy rule |
| C8 | Minimize AI cost; Gemini free tier as default; **no live web search** in the app; "find it on the web" hand-off to a Custom Tab | Owner uses free tier |
| C9 | Social import: caption first, follow links, otherwise a "find the full recipe" search hand-off, then a caption-only fallback | Owner idea; most posts come from a web page |
| C10 | Cookbook import from PDF or pasted text with a **checklist** of detected recipes | Owner request |
| C11 | Budget: typed in by hand for everyone; Health Connect "eaten today" and Forkcast "remaining" later and optional | Works for people without Forkcast |
| C12 | Timers in-app (multiple, notifications) plus a "Use my Clock app" option | Owner wants tap-to-start like the Claude app |
| C13 | Home = Library with an Ask bar, no bottom bar or rail (2026-10-31); phone portrait first, landscape and **tablet** supported; emulator checks on an S25-class phone and a tablet | Owner request |
| C14 | Cover images: own photos and source images only; no AI images | Cost |
| C15 | MVP shopping list = "add this recipe's ingredients" plus a simple list; pantry and meal planning later | Avoid overbuilding |
| C16 | Backups: reuse Forkcast's encrypted backup system | Proven |
| C17 | Distribution like Forkcast: GitHub releases plus updater; Play flavor prepared, unused. Repository private for now (2026-10-31) | Same model |
| C18 | English and pt-BR, every new string in both from Phase 2.5; built for more languages (changed 2026-10-31) | Owner request; Forkcast's rule |
| C19 | Units default in Settings; a **temporary** per-recipe toggle (As written · Metric · US), clearly styled as temporary | Owner request |
| C20 | ~~Planning docs committed until Phase 8~~ Superseded 2026-10-31: `CLAUDE.md` and `planning/` are local only, kept for good | Forkcast's rule; no more cloud sessions |
| C21 | ~~Heavy development in cloud sessions~~ Superseded 2026-10-31: all work is local | The owner no longer uses cloud sessions |

## Recommended
| # | Recommendation | Alternative rejected | Needs approval? |
|---|---|---|---|
| R1 | Modules `:app`, `:core:model`, `:core:domain`, `:core:importer`, `:core:data`, `:core:network`, `:lint-checks` (+ `:baselineprofile` later) | One `:app` module: slower tests | Yes (Phase 0) |
| R2 | **Bundle an offline USDA database** (Foundation + SR Legacy + FNDDS) built by a script; online FDC for Branded; OFF for packaged products | Online FDC only: needs a key, rate-limited, no offline nutrition | Yes (Phase 2), with a size check |
| R3 | Deterministic ingredient parser first; AI normalization as a batched fallback | AI for every line: cost, latency, inconsistency | — |
| R4 | Jsoup for HTML; schema.org Recipe JSON-LD as the primary web path | AI parsing of every page: cost | — |
| R5 | PdfBox-Android for PDF text; PdfRenderer + ML Kit OCR for scanned pages | Platform PDF text APIs: Android 15+ only (minSdk 29) | Yes (Phase 5), with an APK-size check |
| R6 | Timers: AlarmManager exact alarm + chronometer countdown notification, **no foreground service**; `SCHEDULE_EXACT_ALARM` requested in context; Clock-app fallback; Live Updates on Android 16+ | A foreground service: Android 14+ type rules and battery; `USE_EXACT_ALARM`: Play policy | Yes (Phase 3) |
| R7 | Accent palette: tomato `#B93622` / `#FF8A73` primary, Forkcast pine as secondary, plum as tertiary, wine `#9B1B4B` / `#FFB0CC` as error. **Approved 2026-10-31** | All-new palette: loses the family link | Done |
| R8 | AI generalized into typed tasks over Forkcast's provider chain; a cheap model for parsing, a stronger free model for writing | Two separate AI stacks | — |
| R9 | Roborazzi screenshot tests (phone + tablet, light + dark) so CI checks UI without an emulator | Emulator only: slow, and not in CI | Yes (Phase 0) |
| R10 | Share format v1 as JSON over explicit `ACTION_SEND` with a FileProvider URI; no shared library, no shared signing key | Shared Gradle library: couples releases. Signature permission: needs the same key | — (Phase 9 decides details) |
| R11 | New signing key for Forkbook (not Forkcast's) | Reusing Forkcast's key: only useful for signature permissions, which aren't needed | Yes (Phase 0) |
| R12 | Separate `ShareActivity` for the share target; content copied into app storage at once | Handling shares in MainActivity: pulls the user out of the app they were in | — |
| R13 | YouTube description via an optional free Data API key; "Ask Gemini to watch the video" as a later, explicit, quota-heavy option | Page scraping: fragile, against ToS | — |

## Log of changes
- 2026-10-31 · **R1, R7, R9, R11 approved** by the owner at the start of Phase 0.
- 2026-10-31 · **Primary color is tomato red** (owner: "where in forkcast is green, like logo"), replacing terracotta. Web tomato `#FF6347` is 2.9:1 on white, too light for text, so light primary is `#B93622` (5.81 on white, 5.34 on porcelain, 4.81 on `surfaceContainerHigh`). Dark primary `#FF8A73` (8.05 on porcelain). The navigation indicator (`secondaryContainer`) is tomato-tinted too, because green there was Forkcast's primary look.
- 2026-10-31 · **Error color is wine `#9B1B4B` / `#FFB0CC`,** not Forkcast's red `#B3261E`: the hues are 8° and 3°, so a primary button and an error would look alike. This is the one neutral-family token Forkbook changes.
- 2026-10-31 · **Tertiary is plum,** not apricot-brown: `#9A4A0E` sits too close to a red-orange primary.
- 2026-10-31 · **API keys in backups follow Forkcast** (owner): a backup's `secrets.json` carries them, encrypted with the backup password, or readable only in the user-initiated unencrypted copy behind a warning and the phone's unlock. Never in the JSON data export or Android backup; the backup password is never in a file. `CLAUDE.md` rule 6 updated.
- 2026-10-31 · **GitHub secrets have no prefix,** as in Forkcast: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, mapped to `FORKBOOK_KEYSTORE_FILE`, `FORKBOOK_KEYSTORE_PASSWORD`, `FORKBOOK_KEY_ALIAS` and `FORKBOOK_KEY_PASSWORD` env vars. Not added until `release.yml` exists (Phase 8).
- 2026-10-31 · **HTTPS is enforced in code,** with Forkcast's `httpsOnly` Ktor plugin, not by `network_security_config`, which can't scope cleartext to a user's own server.
- 2026-10-31 · **Versions:** AGP 9.4.1 and lint 32.4.1 held at Forkcast's versions (AGP 9.5.0 is three days old). New: `material3-adaptive` 1.3.0 and Roborazzi 1.77.0 (Apache-2.0).
- 2026-10-31 · **Screenshots also cover a narrow phone, 360×780 dp.** The 411×891 dp "S25-class" size looks like Pixel dimensions; a real S25 is probably narrower. VERIFY on the real phone in Phase 8.
- 2026-10-31 · **Git identity is per repo,** `Gabe` with the GitHub noreply address, as in Forkcast, so no history clean-up is needed before going public.
- 2026-10-31 · **CI uploads no debug APKs,** only reports on failure: a private repo's Actions storage filled up in Forkcast.
- 2026-10-31 · **For later:** PdfBox-Android's last release is 2.0.27.0 from January 2023, so check it again before R5 is approved (Phase 5). R6 rejects `USE_EXACT_ALARM` over Play policy, which doesn't apply to the `github` flavor, so reconsider it for that flavor in Phase 3.
- 2026-10-31 · **Cover photos use the system camera app and the Photo Picker,** not CameraX (owner, Phase 1): no CAMERA or storage permission, less code, the phone's own camera UI. The capture goes to a private cache folder shared with the camera app through a FileProvider and is deleted after it's re-encoded. CameraX stays available if cookbook OCR (Phase 5) needs a live view. `ARCHITECTURE.md` §1 updated.
- 2026-10-31 · **The Library's top field is plain search until Phase 6** (owner, Phase 1): "Search recipes", so it doesn't promise Ask before Ask exists. Phase 6 turns it into the Ask bar (NAV-2, C13). `PRODUCT_REQUIREMENTS.md` NAV-2 updated.
- 2026-10-31 · **Delete undo keeps the deleted recipe in memory** while the snackbar shows (owner, Phase 1), instead of a soft-delete column every query would have to filter. If the app is killed in those seconds, the delete stands. The cover file is deleted only after the undo window.
- 2026-10-31 · **Search index is maintained by the repository,** not SQL triggers: one FTS4 row is built from four tables (recipe, ingredients, tags), so it's rewritten in the same transaction as each recipe write. unicode61 folds case and accents ("creme" finds "Crème").
- 2026-10-31 · **detekt skips `TooManyFunctions` for `@Dao` interfaces** (`config/detekt/detekt.yml`): a DAO is one function per query. Not a baseline entry; other classes are still checked.
- 2026-10-31 · **List and detail sit side by side from 840 dp wide** (Material's list-detail default; owner left it to the session, Phase 1). Landscape tablets show both panes. Portrait tablets (≈800 dp) show the list, then the recipe full-width with ingredients and steps in two columns: two panes there would leave the recipe about 400 dp, narrower than a phone. NAV-3 updated.
- 2026-10-31 · **O1 answered, Phase 2:** the bundled `fooddb.db` holds Foundation 2026-04-30 (the 2026-10-29 CSV zip is missing files), SR Legacy 2018-04 and FNDDS 2024-10-31: 13,275 foods, 677 synonyms, 4.78 MB, about 1.5 MB compressed. All three datasets fit.
- 2026-10-31 · **SR Legacy ranks before Foundation** when matching foods (owner, Phase 2).
- 2026-10-31 · **The food database opens as one file per release** (`noBackupFiles/fooddb/fooddb-<release>.db`) instead of `createFromAsset` plus a migration (owner, Phase 2). A new `FoodDatabase.RELEASE` is a new file name, so an update needs no migration or destructive fallback; older files are deleted. `ARCHITECTURE.md` §3.2 updated.
- 2026-10-31 · **Partial recipes pass minimum filters but never maximum filters** (owner, Phase 2): their numbers are lower bounds, so a minimum met stays met, and a maximum can't be promised. Recipes with no calculated nutrition pass neither. `PRODUCT_REQUIREMENTS.md` LIB-5 updated.
- 2026-10-31 · **Optional ingredients aren't counted, and a quantity range uses its midpoint** (owner, Phase 2). `PRODUCT_REQUIREMENTS.md` NUT-4 updated.
- 2026-10-31 · **Online food search runs only from the match picker,** when the user taps Search online (owner, Phase 2). Saving and the editor's live card stay offline. "Search online" sits above the local results, because a full page of foods would bury it. `ARCHITECTURE.md` §4 and `PRODUCT_REQUIREMENTS.md` NUT-3 updated.
- 2026-10-31 · **Phase 2 strings live in `strings_nutrition.xml`,** apart from `strings.xml`, so phases working in parallel don't edit the same file (owner, Phase 2).
- 2026-10-31 · **The nutrition panel's basis chooser is chips, not segments** (owner, Phase 2): three equal segments cut off "Whole recipe" on a phone, and worse at 200 % text.
- 2026-10-31 · **The cooked weight field is in the editor,** under the live nutrition card (owner, Phase 2), for NUT-6's per-100 g values.
- 2026-10-31 · **Focus is cleared when the app window opens** (owner, Phase 2). A new window focused the Library's search field by itself, so the app opened with the keyboard over the bottom bar. Turning off `ComposeUiFlags.isInitialFocusOnFocusableAvailable`, a focusable holder view and a focusable content frame didn't stop it; `ForkbookApp` clearing focus does. Seen on the Android 37 emulators. VERIFY on the real phone.
- 2026-10-31 · **Forkbook follows Forkcast's patterns** (owner): same look, organization, navigation, interaction, settings structure and wording, so a Forkcast user feels at home at once. Differences need a reason in `DESIGN.md` §1. `DESIGN.md`, `PROGRESS.md`, `OWNER_TASKS.md`, `BACKLOG.md` and `FORKCAST_SYNC.md` added; `CLAUDE.md` rewritten on Forkcast's model, keeping rule numbers 1–10 because code comments cite them.
- 2026-10-31 · **One home, no bottom bar or rail** (owner), replacing NAV-1's tabs: Library with header icons for Shopping list and Settings, and an Add button that opens a Log-style sheet. Forkcast has no tab bar. Retrofit in Phase 2.5.
- 2026-10-31 · **Phase 2.5, Family alignment** added before Phase 3: UI layer only, no schema change, so cooking and import aren't built on the old shell.
- 2026-10-31 · **Same family identity, kept:** one design system, tomato accent, fork-on-open-book icon, pine secondary, wine errors (owner).
- 2026-10-31 · **Copy Forkcast's code, no shared library** (owner). The shared systems are about 9,000 lines tied to each app's strings, theme and formats; a library would mean changing finished Forkcast and maintaining a third thing every year. `FORKCAST_SYNC.md` records each copy and its commit for the yearly check. Revisit with a third app, or if one fix is ported three or more times in a year.
- 2026-10-31 · **Forkcast integration is one-way, per serving, after 1.0** (owner). Dropped: ingredients in the share format, Forkcast's "remaining today" (DSC-8), the reverse channel. Kept at no cost: identical `NutrientKey` names. Forkcast has no way to receive this yet, and its side is a separate session.
- 2026-10-31 · **The repository stays private for now** (owner; O5 answered). Phase 8 ports Forkcast's updater from when it was private (tag `v1.8.9`), with a read-only token under Settings › Updates › Advanced. README product page, INSTALL, SUPPORT, CONTRIBUTING, Pages and the rest wait under "Going public" in `ROADMAP.md`. `PRIVACY.md`, `TERMS.md` and `SECURITY.md` are still written: the app shows the first two, and they're cheap to keep true.
- 2026-10-31 · **About hides Source and releases and Report a problem while private** (Claude's call): they'd open a page only the owner can see.
- 2026-10-31 · **The phone gets Forkbook only from a signed release** (Claude's call), resolving a conflict: `CLAUDE.md` forbade installing on it, while Phases 3 and 8 needed S25 checks. The first install is an APK from the private release page; device checks use `v1.0.0-beta.N`. Never adb.
- 2026-10-31 · **Ko-fi card and Support Forkbook, same page as Forkcast, github build only** (owner), reversing "don't bring over". Phase 8.
- 2026-10-31 · **pt-BR now** (owner, replaces "later" in C18): every new string in both languages from Phase 2.5, shipping at 1.0. The app is translated; the ingredient parser and bundled food names stay English (`BACKLOG.md`).
- 2026-10-31 · **First run asks only for Units,** after the agreement and Welcome, then Extras cards: no body data, so nothing else is needed. 18+ stays, because Gemini's API terms require it. Claude's call, following Forkcast.
- 2026-10-31 · **Terms add recipe risks** (Claude's call): allergens, food safety, AI-written recipes, imported content. They haven't had a lawyer's review.
- 2026-10-31 · **No separate JSON export,** as in Forkcast 2.0: the export is `forkbook.json` inside the backup. This replaces "JSON export" in SET-6 and Phase 7.
- 2026-10-31 · **Backup details corrected:** `FORKCAST_REFERENCE.md` described Forkcast's 1.5 design (weekly, keep 8). `ARCHITECTURE.md` §10 now follows SPEC §4.11. Forkcast's own `SECURITY.md` was out of date too, so Forkbook's is written from the corrected version and checked claim by claim.
- 2026-10-31 · **Editor, star, words:** the editor moves to Forkcast's layout (back arrow, ⋮, full-width Save at the bottom), favorites use the star instead of a heart, and shared phrases use Forkcast's exact words.
- 2026-10-31 · **Docs stay in `planning/` under their current names** (Claude's call): code comments and `.gitignore` point there, and phases stay in `ROADMAP.md` rather than separate phase files. `CLOUD_SESSIONS.md` is removed; `.ai-files-backup/` is a frozen copy, not updated.

## Open
| # | Question | When |
|---|---|---|
| O2 | Whether Live Updates (Android 16 `ProgressStyle`, promoted notifications) work well for countdowns on the S25 / One UI | Phase 3 (local) |
| O3 | Instagram: how often preview metadata gives the caption without login; whether "paste caption" is the main path | Phase 4 (test with real posts) |
| O4 | Gemini free-tier quotas for the chosen models (Google doesn't publish fixed numbers; see AI Studio) and the pacing values | Phase 5 |
| O6 | Old commits hold `CLAUDE.md` and `planning/`: whether to clean history before going public (Forkcast did) | Before going public |
| O7 | Forkcast's side of "Send to Forkcast": how it receives and logs a recipe | Phase 9 |
| O8 | Final trademark and Play name check for "Forkbook" | Before any public release |

## Research findings (2026-10-31) with sources
- **USDA FoodData Central:** data is public domain under CC0 1.0. The API defaults to 1,000 requests per hour per IP. Higher limits are on request. DEMO_KEY is much lower. [FDC API guide](https://fdc.nal.usda.gov/api-guide)
- **Open Food Facts:** under the Open Database License (Forkcast's README). Querying it is fine. Don't bundle or redistribute a copy of the database without handling ODbL share-alike, which is why only USDA is bundled.
- **Gemini free tier:** Google doesn't publish fixed free-tier numbers; limits are per project, visible in AI Studio, and not guaranteed ([rate limits](https://ai.google.dev/gemini-api/docs/rate-limits)). Third-party figures disagree ([example](https://www.memetik.ai/guides/gemini-api-free-tier-limits)), so design for small, rare calls with a quota queue. **Data use:** under the Gemini API terms, unpaid-tier content may be used to improve Google's products and may be read by human reviewers; paid tier is excluded ([terms](https://ai.google.dev/gemini-api/terms), [archived 2025 version](https://ai.google.dev/gemini-api/terms-archive/terms_11_20_25)). Recipes are low-sensitivity. Say so in the consent screen, as Forkcast does.
- **Exact alarms:** `SCHEDULE_EXACT_ALARM` is denied by default for most new installs targeting Android 13+ on Android 14. `USE_EXACT_ALARM` is granted at install but restricted by Play policy to apps whose core function needs it (alarm clock, calendar). [Schedule alarms](https://developer.android.com/training/scheduling/alarms), [Android 14 change](https://developer.android.com/about/versions/14/changes/schedule-exact-alarms)
- **Foreground services:** Android 14+ requires a declared type. `shortService` is limited to about 3 minutes. `specialUse` needs a Play review justification. That's why the timer design avoids a foreground service. [Play FGS policy](https://support.google.com/googleplay/android-developer/answer/16965181)
- **Live Updates:** Android 16 promoted ongoing notifications built on `Notification.ProgressStyle`. They need `POST_PROMOTED_NOTIFICATIONS`, and without it they still render as ongoing notifications. [ProAndroidDev overview](https://proandroiddev.com/live-updates-in-android-16-exploring-the-next-evolution-of-notifications-1a5cf5de2068), [JET write-up](https://medium.com/justeattakeaway-tech/live-updates-and-progress-notifications-for-android-16-at-jet-b0c87eab17b4) [V against official docs]
- **Clock app hand-off:** `AlarmClock.ACTION_SET_TIMER` with `EXTRA_LENGTH` (1–86,400 s), `EXTRA_MESSAGE` and `EXTRA_SKIP_UI`; uses the `SET_ALARM` permission. [AlarmClock reference](https://developer.android.com/reference/android/provider/AlarmClock)
- **TikTok:** the public oEmbed endpoint returns the video caption in `title` without authentication. [TikTok embed docs](https://developers.tiktok.com/doc/embed-videos)
- **Instagram:** Meta's oEmbed needs an app access token and App Review ("Meta oEmbed Read"), and has dropped fields such as thumbnails and author name ([Meta, 2025](https://developers.facebook.com/blog/post/2025/04/08/oembed-updates/), [Discourse note](https://meta.discourse.org/t/configure-an-app-token-for-instagram-oneboxes/223548)). Not practical for a personal app. Use the page's preview metadata or ask for a pasted caption.
- **YouTube:** the Data API has a free 10,000 units/day default quota. Caption download works only for the video owner, so other people's captions aren't available through the official API. [Errors reference](https://developers.google.com/youtube/data/reference/rest/v3/errors), [community confirmation](https://kiwix.lema.org/stackoverflow.com_en_all_2023-11/questions/73247208/youtube-data-api-v3-no-longer-returns-video-captions) [V unit cost of `videos.list`]
- **Health Connect:** `READ_NUTRITION` lets an app read nutrition records, including those written by other apps such as Forkcast, with the user's permission. [HealthPermissions](https://developer.android.com/reference/android/health/connect/HealthPermissions), [NutritionRecord](https://developer.android.com/reference/android/health/connect/datatypes/NutritionRecord)
- **Recipe structured data:** Google documents schema.org `Recipe` markup (`recipeIngredient` as strings, `recipeInstructions` as `HowToStep`/`HowToSection`, times, yield, nutrition), which recipe sites use for rich results. [Google recipe structured data](https://developers.google.com/search/docs/appearance/structured-data/recipe)
- **Copyright:** a bare ingredient list and simple directions aren't copyrightable in the US. Descriptive text, photos and cookbook compilations can be. Personal use is fine. Public sharing later must exclude cookbook recipes and copied prose and images, which is why there's a `personalOnly` flag and kept attribution. [Copyright Office Circular 33](https://www.copyright.gov/circs/circ33.pdf)
- **PDF on Android:** platform text extraction arrived with Android 15-era PdfRenderer APIs (a pre-V compat class exists for API 30–34); minSdk 29 needs a library. [Android PDF viewer docs](https://developer.android.com/develop/ui/views/layout/pdf/pdf-viewer) [V]
