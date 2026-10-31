# Forkbook: architecture

Status markers: **[C]** confirmed with the owner. **[R]** recommended, so the first session validates it. **[V]** needs verification against current docs or versions.

## 1. Stack [C]
Same as Forkcast. Start from Forkcast's `gradle/libs.versions.toml` and re-check versions.

| Concern | Choice |
|---|---|
| Language | Kotlin (Forkcast's version), JVM 17 target, built with JDK 21 in CI |
| UI | Jetpack Compose, Material 3, `material3-adaptive` (NavigationSuiteScaffold, ListDetailPaneScaffold) [R][V] |
| DI | Hilt |
| Navigation | Navigation Compose, same approach as Forkcast [R] |
| Persistence | Room (user DB plus a read-only bundled food DB), DataStore holding a JSON `AppSettings` |
| Network | Ktor client (OkHttp engine), kotlinx.serialization |
| Background | WorkManager (imports, AI queue, backups, update check), AlarmManager (timers) |
| Images | Coil 3; cover photos from the system camera app (`TakePicture`) and the Photo Picker, so no camera or storage permission. CameraX only if a later phase needs a live camera view |
| On-device ML | ML Kit text recognition (cookbook OCR), ML Kit barcode (OFF lookup, later) |
| HTML parsing | Jsoup (MIT) [R] |
| PDF text | PdfBox-Android (Apache-2.0) for the text layer; `PdfRenderer` plus ML Kit OCR for scanned pages [R][V: library maintenance and size; Android 15+ has platform PDF text APIs but minSdk is 29] |
| Crypto | Tink (SecretStore), BouncyCastle Argon2id (backup password), copied from Forkcast |
| Quality | detekt, Android lint plus the custom `:lint-checks` (no hardcoded text), gitleaks, Robolectric, Truth, Turbine |
| Screenshots | Roborazzi (Robolectric), with phone and tablet qualifiers, light and dark [R][V] |
| Performance | Baseline Profile module (Phase 8) |

## 2. Modules [R]
```
:app                 UI (Compose), navigation, ViewModels, DI wiring, share-target activity, notifications UI
:core:model          Plain data classes and enums (Recipe, Ingredient, Step, NutrientKey, Origin, …) — no Android
:core:domain         Pure Kotlin: ingredient-line parser, unit conversion, scaling and rounding, nutrition math,
                     timer-duration parser, Ask-request parser, nutrition status rules, search ranking
:core:importer       Pure Kotlin: schema.org Recipe extraction (JSON-LD/microdata via Jsoup), page main-text
                     extraction, social caption handling, cookbook candidate detection, draft assembly
:core:data           Room (user DB), bundled food DB access, repositories, WorkManager workers, timer engine,
                     backups, SecretStore, settings
:core:network        Ktor clients: USDA FDC, Open Food Facts, oEmbed (TikTok/YouTube), YouTube Data API, page fetcher,
                     AI providers + AiChain
:lint-checks         Copied from Forkcast
:baselineprofile     Added in Phase 8
tools/fooddb/        Script that builds the bundled USDA database from FDC downloads (not an app module)
tools/cloud/         Cloud-session setup script
```
**Why `:core:importer` is separate:** it's the largest body of tricky logic, it's pure JVM, and it can be developed and tested in cloud sessions **without the Android SDK**. Same for `:core:domain` and `:core:model`. Keep Android types out of these three.

## 3. Data model [R]
IDs are UUID strings (like Forkcast), which keeps future sync and sharing possible. Times are epoch ms. All user text stays as entered.

### 3.1 User database (`forkbook.db`)
**`recipe`**
- `id`, `title`, `description?`, `coverImagePath?`
- `servings: Double`, `yieldText?`, `prepMin?`, `cookMin?`, `totalMin?`, `totalMinIsManual: Boolean`, `cookedWeightG?`
- `cuisine?`, `notes?`, `language?` (BCP-47, as written)
- `origin: Origin` (`MANUAL`, `IMPORTED_WEB`, `IMPORTED_SOCIAL`, `IMPORTED_COOKBOOK`, `AI_GENERATED`, `AI_ADAPTED`)
- `sourcePlatform?` (`WEB`, `INSTAGRAM`, `TIKTOK`, `YOUTUBE`, `PDF`, `TEXT`, `PHOTO`), `sourceUrl?`, `sourceName?`, `sourceAuthor?`, `cookbookTitle?`, `cookbookPage?`
- `parentRecipeId?` (adapted from, or duplicated from), `personalOnly: Boolean`
- `statedNutritionJson?` (the source's own numbers, kept separate)
- `isFavorite`, `isDraft`, `createdAt`, `updatedAt`, `lastCookedAt?`, `timesCooked`

**`recipe_ingredient`**
- `id`, `recipeId`, `position`, `groupLabel?`
- `originalText` (exactly as written; always kept)
- parsed: `quantity?`, `quantityMax?` (for ranges), `unit?` (canonical `Unit` enum or null), `unitRaw?`, `name`, `preparation?` ("diced"), `isOptional`, `notCounted` ("to taste")
- resolved: `grams?`, `gramsSource?` (`STATED`, `USDA_PORTION`, `DENSITY`, `AI_ESTIMATE`, `USER`), `foodId?` (→ `food_cache.id`), `matchStatus` (`MATCHED`, `ESTIMATED_AMOUNT`, `UNMATCHED`, `NOT_COUNTED`), `matchConfidence?`

**`recipe_step`**
- `id`, `recipeId`, `position`, `sectionLabel?`, `text`
- Timers and step-to-ingredient links are **derived at runtime** by `:core:domain` parsers. They aren't stored, so edits never go stale.

**`tag`** (`id`, `name`, `kind`: `CATEGORY` | `TAG` | `COURSE` | `DIET`) and **`recipe_tag`**.

**`food_cache`**
- Foods used by recipes, snapshotted so nutrition doesn't change under the user: `id`, `source` (`USDA_BUNDLED`, `USDA`, `OFF`, `CUSTOM`), `sourceId`, `name`, `brand?`, `nutrientsPer100gJson`, `portionsJson` (label + grams), `fetchedAt`.
- Same shape as Forkcast's `Food`.

**`ingredient_match_memory`**
- Normalized ingredient name → `foodId` the user chose or confirmed (like Forkcast's AI match cache).

**`import_job`**
- `id`, `createdAt`, `input` (URL, text, or content URI copied into app storage), `kind` (`URL`, `TEXT`, `PDF`, `IMAGE`)
- `platform?`, `status` (`QUEUED`, `FETCHING`, `WAITING_NETWORK`, `WAITING_AI_QUOTA`, `NEEDS_INPUT` (e.g. paste caption), `CANDIDATES_READY` (cookbook checklist), `READY_FOR_REVIEW`, `SAVED`, `FAILED`, `DISCARDED`)
- `draftJson?`, `candidatesJson?`, `error?`, `linkedJobId?` (the post that led to this web page), `resultRecipeId?`

**`shopping_item`**
- `id`, `text`, `quantity?`, `unit?`, `recipeId?`, `checked`, `position`, `createdAt`

**`kitchen_timer`**
- `id`, `label`, `recipeId?`, `stepIndex?`, `durationMs`, `endsAt?` (running), `remainingMs?` (paused), `state` (`RUNNING`, `PAUSED`, `RINGING`, `DONE`)
- Persisted so timers survive process death and reboot.

**`ai_profile`**, **`usage_record`**: copied from Forkcast's AI entities, renamed where needed.

Full-text search: an FTS4 table over title, description, ingredient names, tags, cuisine and notes, kept in sync by the repository (or triggers) [R].

### 3.2 Bundled food database (`fooddb.db`, read-only asset) [R]
- Built by `tools/fooddb/` from USDA FDC downloads (Foundation, SR Legacy, FNDDS). Public domain (CC0).
- Contents:
  - `food` (`fdcId`, `name`, `dataType`, nutrients per 100 g for every `NutrientKey`, null when absent);
  - `portion` (`fdcId`, `label` like "1 cup, chopped", `grams`);
  - an FTS table on names;
  - `synonym` (a curated alias → `fdcId` list, e.g. "scallion" → green onions; extended per language later).
- Opened as a separate read-only database, one file per release: `noBackupFiles/fooddb/fooddb-<release>.db`, copied from the APK on first open. A new `FoodDatabase.RELEASE` is a new file name and older files are deleted, so an app update needs no migration, and user data isn't touched because recipes snapshot their foods in `food_cache`.
- Target size: under ~15 MB compressed in the APK [V].

### 3.3 Settings (DataStore JSON, like Forkcast's `AppSettings`)
`appearance`, `units` (default system), `cooking` (keepScreenOn, useClockApp, volumeKeys), `targets` (dailyBudgetKcal?, defaultMealKcal?, defaultProteinG?), `ai` (as in Forkcast), `foodDatabases`, `backup`, `updates`. Secrets never go here.

## 4. Ingredient and nutrition pipeline [R]
```
"2 cups (250 g) all-purpose flour, sifted"
  → IngredientLineParser (domain, deterministic): qty 2, unit CUP, weight hint 250 g, name "all-purpose flour", prep "sifted"
  → grams: stated weight (250 g) > USDA portion (cup → g for that food) > density table > AI estimate (flagged) > unknown
  → match: match-memory > synonym table > local FTS ranking (bundled DB; SR Legacy before Foundation)
           (online USDA/OFF search runs only from the match picker, when the user asks)
           > AI normalization fallback: one batched call per recipe returns {line → canonical English name, usda_query, gram estimate for count/volume units}
  → nutrients = food.per100g × grams / 100   (Forkcast's `forGrams`)
  → RecipeNutrition = sum over counted ingredients; per serving = ÷ servings; per 100 g = ÷ cooked weight (Forkcast's RecipeMath)
  → status per nutrient: CALCULATED | PARTIAL (n unmatched) | UNAVAILABLE; plus STATED_BY_SOURCE shown separately
```
- Parser coverage: Unicode and ASCII fractions, mixed numbers, ranges ("2–3"), "x" counts, metric and US units with abbreviations and plurals, "1 (14 oz) can", "a pinch / to taste / handful", parentheticals, "or" alternatives (take the first; keep the original text). Built so other languages can add unit words and number words later.
- Scaling: `quantity × factor`, then kitchen rounding (US: nearest ⅛ … ¼ by size; metric: g to 1/5/10 by magnitude; spoons to ¼ tsp). Counted items show fractions plus grams.
- Units: a `UnitSystem` of `AS_WRITTEN`, `METRIC` or `US`, applied at display time only. Stored data is never converted. Temperature conversion in step text (°F ↔ °C, "gas mark" as later).

## 5. Import pipeline [R]
```
Share/Paste/File ─▶ ImportJob(QUEUED) persisted immediately ─▶ ImportWorker (WorkManager, network constraint)
   URL ─▶ classify host
      web       ─▶ fetch HTML (Ktor; size cap ~3 MB, 15 s timeout, ≤5 redirects, http/https only, no JS)
                   ─▶ JSON-LD/microdata Recipe? ─yes▶ map to Draft (no AI)
                                                 ─no ▶ main-text extraction ─▶ AI parse_recipe (text capped)
      tiktok    ─▶ oEmbed caption ─▶ caption URL? follow : (recipe-like? AI parse_recipe : AI find_source)
      instagram ─▶ page preview metadata (og:description) if available, else NEEDS_INPUT "paste caption" ─▶ as tiktok
      youtube   ─▶ oEmbed title (+ Data API description if key) ─▶ links? follow : AI parse/find_source
   PDF/TEXT/IMAGE ─▶ text (PdfBox text layer | PdfRenderer→ML Kit OCR | as is)
                   ─▶ CookbookSegmenter (rules; AI only for ambiguous spans) ─▶ CANDIDATES_READY (checklist)
                   ─▶ for each ticked candidate: AI parse_recipe (queued, paced) ─▶ READY_FOR_REVIEW
Draft ─▶ ingredient pipeline (§4) ─▶ Review screen ─▶ Save (Recipe + ingredients + steps + food_cache)
```
- Share target: a separate exported `ShareActivity` (translucent, no history) that accepts `ACTION_SEND` (text/plain, application/pdf, image/*) and `ACTION_SEND_MULTIPLE` (images). It copies the content URI's bytes into app storage (URI grants don't last), creates the job, shows a snackbar or toast, and finishes.
- Social-platform rules change often. Keep each platform behind a small `SourceAdapter` interface so one breaking doesn't affect the others, and tests use saved fixtures.
- **Prompt injection:** page and caption text is untrusted. AI output is schema-constrained JSON and always reviewed by the user. AI output never triggers network calls or actions by itself. Only URLs found in the *source text* are followed, and only http/https.

## 6. AI layer [R]
Adapted from Forkcast's `MealEstimator` / `AiChain` / `AiDefaults` / consent / usage.
- Generalize to **typed tasks**: `interface AiTask<T> { val id; val schema; fun prompt(input): Prompt; fun parse(json): T; val textOnly; val maxOutputTokens }` and `interface AiProvider { listModels(); testConnection(); run(task, input): Result<AiResult<T>> }`, with Gemini, Claude and OpenAI-compatible implementations ported from Forkcast's estimators. `AiChain` stays as is: order, cooldowns, needs-attention, Network/Refused short-circuits.
- **Tasks** (each with its own JSON schema and a prompt version id, like Forkcast's `meal-v3`):
  1. `parse_recipe`: unstructured text → RecipeDraft.
  2. `normalize_ingredients`: batched lines → canonical name, `usda_query`, gram estimate where needed.
  3. `find_source`: caption → dish, creator or site guess, search query.
  4. `segment_cookbook`: ambiguous text span → recipe boundaries (fallback only).
  5. `suggest_ideas`: request + targets → 3–5 ideas (no nutrient numbers).
  6. `write_recipe`: idea + targets → RecipeDraft (grams preferred).
  7. `adapt_recipe`: recipe + goal → RecipeDraft + change list.
  8. (Later) `cooking_question`.
- **Never in any request:** body or health data. A unit test inspects serialized requests (Forkcast does the same).
- **Defaults (`ai_defaults.json`):** a cheap model (e.g. Gemini Flash-Lite) for `parse`, `normalize`, `find_source`, `segment`; a stronger free model (e.g. Gemini Flash) for `ideas`, `write`, `adapt`. Model IDs and prices live in data, as in Forkcast [V current IDs and free-tier limits at setup].
- **Quota pacing:** one AI queue for background jobs (cookbook batches) with a per-minute pace and a "waiting for quota until HH:MM" state. The chain's cooldowns drive it.
- **Caching:** cache AI results by (task, prompt version, normalized input hash) so re-importing the same page or re-running costs nothing.

## 7. Search and Ask [R]
- `AskParser` (domain, rules, no AI) extracts:
  - kcal max ("650 calories", "under 500 kcal"), protein min ("high protein" → default ≥ 30 g, configurable);
  - time ("quick" → ≤ 30 min), cuisine words, meal type, ingredient nouns;
  - "similar to X".
- Library results: FTS match plus filters, ranked. Recipes over the kcal target get a "fits at 0.7 serving" hint (local math).
- AI only on "Get ideas" or "Write". The parsed constraints are passed as structured fields, not just free text.

## 8. Timers [R][V]
Goal: Clock-app reliability without a foreground service.
- **TimerParser** (domain) finds durations in step text (en: s/sec/min/minutes/hr/hours, ranges, "1½", "1 hour 15 minutes"; ignores "overnight"/"until golden"). Spans are rendered as chips.
- **Engine** (`:core:data`): `kitchen_timer` rows are the source of truth.
  - **Start** → write the row → schedule an exact alarm with AlarmManager at `endsAt` → post or update an **ongoing countdown notification** (`setUsesChronometer(true)` + `setChronometerCountDown(true)`). The system renders the countdown with no service. On Android 16+, a promoted **Live Update** (`ProgressStyle`) where the permission is granted.
  - **Alarm fires** → BroadcastReceiver → state `RINGING` → high-importance notification on a "Timer alarms" channel with alarm-usage sound and vibration, plus Stop and +1 min actions. If cooking mode is visible, also an in-app alert.
  - **Boot or time change** → reschedule running timers (`RECEIVE_BOOT_COMPLETED`). Expired-while-off timers are shown as "finished at 18:42".
- **Exact alarms:**
  - `SCHEDULE_EXACT_ALARM` is denied by default for new installs on Android 14+. Request it **in context** the first time a timer starts, with a rationale.
  - If it's denied, offer (a) **use the Clock app** (`AlarmClock.ACTION_SET_TIMER` with `EXTRA_LENGTH`, `EXTRA_MESSAGE`, `EXTRA_SKIP_UI`; needs the normal `SET_ALARM` permission) or (b) continue with an inexact alarm and a visible "may ring late" note.
  - `USE_EXACT_ALARM` is policy-restricted on Play to alarm or calendar apps. Don't use it unless the Play policy is checked and allows a kitchen timer [V].
- Notification permission (Android 13+) is requested the first time a timer starts.
- Test matrix (local, emulator plus S25): app in background, app swiped away, Doze (`adb shell dumpsys deviceidle force-idle`), reboot, DND with alarms allowed, two timers ending together, locale 12/24 h.

## 9. UI architecture [R]
- One activity. Compose screens with a ViewModel each (`StateFlow<UiState>`, one-off events as a channel, the same pattern as Forkcast).
- Theme module copied from Forkcast (`Color.kt`, `Type.kt`, `Theme.kt`, `Motion.kt`), renamed `ForkbookColors` and `ForkbookTheme`. Manrope bundled.
- **Accent:** tomato replaces pine as primary, everywhere Forkcast is green (buttons, selected states, the logo). Pine stays as a **secondary** color (the family link), alongside the same ink, porcelain and surface neutrals, macro colors and forecast grey. Values, checked by `ContrastTest`:
  - light primary `#B93622` (5.81:1 on white, 5.34 on porcelain), deep `#8F2415`;
  - dark primary `#FF8A73` (8.05:1 on `#0E1512`), deep `#E85D45`;
  - secondary = Forkcast pine (`#0F7B5F` / `#5FCFA9`); text on containers uses `pineDeep`;
  - tertiary = plum (`#8C4A8E` / `#D69AD8`); apricot stays available as an accent;
  - error = wine (`#9B1B4B` / `#FFB0CC`), because Forkcast's red is too close to tomato. Errors still carry an icon and text.

  Dynamic color stays optional, as in Forkcast.
- **Icon:** the same construction as Forkcast's (a fork inside a ring) → a fork on an open book, in Forkbook's colors. Adaptive and monochrome layers like Forkcast's `assets/brand`.
- **Adaptive layouts:** window size classes decide one pane or two. Recipe detail uses a two-column layout (ingredients | steps) on expanded width. Cooking mode uses a two-pane layout (step | ingredients + timers).
- **Screenshot tests** (Roborazzi) for key screens at: phone 411×891 dp (S25-class), tablet 800×1280 dp portrait and 1280×800 dp landscape; light and dark; font scale 1.0 and 2.0 for the most important screens.

## 10. Backups and export [C reuse]
Copy Forkcast's encrypted backup system (Argon2id password, Tink, single file, automatic folder backups with retention) and the JSON export with a published schema (`forkbook-export-v1.json`). Images are included in backups. Keys follow Forkcast's rule (owner, 2026-10-31): a backup carries them in `secrets.json`, encrypted with the backup password, or readable only in the user-initiated unencrypted copy behind a warning and the phone's unlock. They're never in the JSON export or Android backup, and the backup password is never in a file.

## 11. Forkcast compatibility [R], implemented later (Phase 9)
- **Shared vocabulary, not shared code:** identical `NutrientKey` names and units, per-100 g plus grams, `ServingSize(label, grams)`, source enums mappable to Forkcast's `FoodSource` (USDA, OFF, CUSTOM, plus a new `RECIPE_IMPORT` on Forkcast's side, its decision).
- **Share format v1** (`application/vnd.forkbook.recipe+json`, a file named `*.forkbook.json`):
```json
{
  "format": "forkbook.recipe-share",
  "version": 1,
  "exportedAt": "2026-11-05T18:30:00-05:00",
  "app": { "id": "app.forkbook", "version": "1.0.0" },
  "recipe": {
    "id": "uuid", "title": "Chicken teriyaki rice bowl",
    "servings": 4.0, "servingLabel": "serving",
    "totalGrams": 1480.0, "servingGrams": 370.0,
    "origin": "IMPORTED_WEB",
    "source": { "name": "Example Kitchen", "url": "https://…" },
    "nutritionPerServing": { "ENERGY_KCAL": 548.0, "PROTEIN_G": 42.1, "CARBS_G": 61.0, "FAT_G": 13.2 },
    "nutritionStatus": "CALCULATED",
    "notCounted": ["salt to taste"],
    "ingredients": [
      { "text": "800 g chicken thighs", "name": "Chicken, thigh, meat only, raw", "grams": 800.0,
        "food": { "source": "USDA", "id": "2646171" },
        "nutrientsPer100g": { "ENERGY_KCAL": 121.0, "PROTEIN_G": 19.7 },
        "status": "MATCHED" }
    ]
  }
}
```
  This covers **Option A** (Forkcast logs N servings × `nutritionPerServing`) and **Option B** (Forkcast logs the ingredients with editable grams). Forkcast chooses which.
- **Transport, local first:**
  1. An explicit `ACTION_SEND` to `app.forkcast` with the file as a `content://` URI (FileProvider, read grant), when Forkcast is installed (a `<queries>` entry).
  2. Otherwise the normal share sheet with the same file.

  No shared signing key is needed and no exported ContentProvider. Later, remote sync can carry the same JSON.
- **Reverse direction (later):** Forkcast answers "remaining today" through an explicit activity-result intent that the user approves, or through Health Connect math (eaten) plus a typed budget. Decided in Phase 9.
- **Double counting:** Forkbook never writes nutrition to Health Connect.

## 12. Security and privacy [C]
Forkcast's model:
- private storage; SecretStore (Tink and Keystore) for keys; `FLAG_SECURE` on key screens; clipboard clearing;
- HTTPS only, enforced in code by the `httpsOnly` Ktor plugin (only a user's own OpenAI-compatible server may opt out, per request), because `network_security_config` can't scope cleartext to an address typed at run time; no telemetry (strip ML Kit's datatransport backend like Forkcast);
- consent per AI provider; a PRIVACY.md listing every outbound destination (USDA, OFF, TikTok/YouTube oEmbed, YouTube Data API, the pages you import, AI providers, GitHub);
- size caps and timeouts on all downloads; images re-encoded (EXIF stripped) before storage.

## 13. Build and release [C reuse]
Copied from Forkcast:
- `versionCode` = commit count, `versionName` from tags;
- one signing key for debug and release on the owner's PC; CI signs from secrets;
- `github` and `play` flavors (play off by default);
- build output outside OneDrive on Windows;
- CI: build, test, lint and detekt on push and PR, gitleaks, a release workflow on tags, the in-app updater from GitHub releases.

The repo is private at first. Forkcast's updater works without a token only for public repos. For a private repo, either defer the updater until public, or install releases manually (adb or file). Decide in Phase 8 [open].
