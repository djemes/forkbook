# Forkbook: product requirements

Priority labels: **MVP** = needed for 1.0. **Later** = planned, not in 1.0. **Future** = possibility, design shouldn't block it.
IDs (e.g. `LIB-3`) are referenced from `ROADMAP.md`. How it looks and reads is in `DESIGN.md`. Where this file doesn't say, do what Forkcast does.

---

## 1. Main use cases
1. "I saw a recipe on Instagram." Share the Reel to Forkbook, then later review and save a clean recipe with nutrition.
2. "I want to cook from my cookbook PDF." Import the PDF, tick the recipes I want, review, save.
3. "I have 650 kcal left and want something Asian with chicken." Get matches from my library first, then AI ideas, then a full recipe with real calculated nutrition.
4. "Make this lasagna lighter." AI adapts it, shows what changed and the before/after nutrition, and saves it as a new version linked to the original.
5. "I'm cooking now." One step at a time, tap "25 minutes" to start a timer, check off ingredients, switch to grams because I only have a scale.
6. "What's in this?" Calories, macros and micronutrients per serving, with clear completeness.
7. (Later) "I ate this." Send it to Forkcast as servings.

## 2. Navigation and home
- **NAV-1 (MVP)** One home, the same model as Forkcast (owner, 2026-10-31): **Library** is the only top-level screen, with no bottom bar or rail at any window size. Its header has icons for **Shopping list** and **Settings**, which open as full pages with a back arrow. Imports are reached from the Library (an "Imports" chip with a count when something is waiting) and from the Add sheet.
- **NAV-2 (MVP)** At the top of the Library, an **Ask bar**: "Ask for a recipe…". See §5. Until Ask exists (Phase 6), the same place is a plain library search field ("Search recipes").
- **NAV-3 (MVP)** Adaptive layouts. Phone: list, then detail. Wide windows (840 dp and up, e.g. a tablet in landscape): list and detail side by side. A portrait tablet shows the list, then the detail full-width in two columns. Cooking mode: steps on one side, ingredients and timers on the other.
- **NAV-4 (MVP)** **Add button** (Phase 4): an extended floating button, like Today's Log, opens the Add sheet (`DESIGN.md` §6): Link, PDF, Photo, Write, Paste text, Imports. Until then it's "New recipe" and opens the editor.

## 3. Recipe library (LIB)
- **LIB-1 (MVP)** Each recipe has:
  - title, description, cover image;
  - ingredients (with groups such as "For the sauce"), steps (with optional sections);
  - prep, cook and total time (total is computed when missing, but can be overridden);
  - servings (and yield text, e.g. "1 loaf");
  - cuisine, categories and tags;
  - personal notes;
  - origin and source (URL, site or author, cookbook title and page);
  - nutrition (calculated, see §7);
  - created, updated, last-cooked date and times-cooked count.
- **LIB-2 (MVP)** Create manually, edit, duplicate, delete (with undo), favorite.
- **LIB-3 (MVP)** **Origin badge** on every recipe, one of:
  - `Mine`
  - `Imported · website`
  - `Imported · Instagram/TikTok/YouTube`
  - `Imported · cookbook`
  - `AI-generated`
  - `AI-adapted from "<parent>"` (linked)

  It's set by the system, not editable (a duplicate of an imported recipe stays imported, with a link to the original).
- **LIB-4 (MVP)** Search across title, ingredients, tags, cuisine and notes. Instant, offline (full-text search).
- **LIB-5 (MVP)** Filters and sorts:
  - favorites, cuisine, category or tag, total time (≤ 15/30/60 min);
  - calories per serving range, protein per serving minimum;
  - origin;
  - "has complete nutrition"; recipes with partial nutrition can meet a minimum but not a maximum;
  - recently added, recently cooked, never cooked.
- **LIB-6 (MVP)** Cover images: take a photo, pick from the gallery, or use the source's image (downloaded and stored locally, size-capped). No AI-generated images.
- **LIB-7 (MVP)** **Personal-only flag**: cookbook imports are marked personal (they can't be sent anywhere public in the future). Shown subtly in the detail view.
- **LIB-8 (Later)** Collections ("Weeknight", "Meal prep"), separate from tags.
- **LIB-9 (Later)** Ratings and "would make again".

## 4. Import (IMP)
**Flow, always:** share or paste → saved instantly to the **Imports** queue → processed (in the background; waits for network or AI quota) → **Review** screen → Save. Nothing is lost if the app is closed or offline.

- **IMP-1 (MVP)** **Android share target.**
  - Forkbook appears in the share sheet for links (text/plain) from Chrome, Instagram, TikTok, YouTube or any app, and for PDFs and images.
  - Sharing shows a small confirmation ("Saved to Imports") and returns to the app you were in, so you don't get pulled away.
- **IMP-2 (MVP)** Paste a link, or paste text, in the app.
- **IMP-3 (MVP)** **Websites.**
  - Read the page's schema.org `Recipe` data (JSON-LD, then microdata). This covers most recipe sites and needs no AI.
  - If none exists, extract the main text and use AI to parse it.
- **IMP-4 (MVP)** **TikTok:** read the caption through TikTok's public oEmbed endpoint. If the caption has a recipe, parse it. If it links to a page, follow the link.
- **IMP-5 (MVP)** **Instagram:**
  - Try the public page's preview metadata for the caption. If that's unavailable (often, without login), ask the user to paste the caption, with a "Paste" button.
  - Then the same handling as TikTok.
  - Be honest in the UI that Instagram often hides captions.
- **IMP-6 (MVP)** **YouTube:**
  - Title through oEmbed. Description through the YouTube Data API if the user adds a free key (optional, same key-entry UX as other services). Follow recipe links in the description.
  - Captions of other people's videos aren't available through the official API, so don't promise them.
  - **(Later)** An explicit "Ask Gemini to watch this video" button: Gemini can read a public YouTube video, but it uses a lot of quota. Show that before running.
- **IMP-7 (MVP)** **Find the full recipe.** For social posts without a full recipe:
  1. If the caption contains a URL, follow it.
  2. If not, one small AI call guesses the dish, the likely creator or blog, and a search query. "Find the full recipe" opens that search in a Custom Tab.
  3. The user opens the right page and shares it back to Forkbook. The new import is linked to the original post.

  Fallback: build the recipe from the caption alone, with AI-filled fields marked.
- **IMP-8 (MVP)** **Cookbooks: PDF, pasted text, page photos.**
  1. Extract text on the phone: the PDF's text layer, or on-device OCR (ML Kit) for scanned pages and photos.
  2. Detect recipe candidates with local rules (title, "Ingredients", "Serves", numbered steps), with AI only when the rules are unsure.
  3. Show a **checklist**: title, page, ticked by default, plus select all/none.
  4. Parse only the ticked recipes, one AI call each, queued and paced to the free-tier quota. Progress stays visible in Imports.
  5. Each recipe is reviewed and saved separately, or all are kept as drafts.

  Source is recorded as cookbook title and page, and recipes are marked personal-only.
- **IMP-9 (MVP)** **Review screen.**
  - Every field is editable. Fields are marked by where they came from: from the source, AI-filled, missing.
  - Ingredient lines show their parse and their nutrition match.
  - Warnings in plain words ("Servings not found — set it to calculate per-serving nutrition").
  - Save / Save as draft / Discard.
- **IMP-10 (MVP)** Duplicate detection: same URL or very similar title and ingredients gets "You already have this — open it / import anyway".
- **IMP-11 (MVP)** Source attribution is kept and shown (site name, author, link). The link opens in a Custom Tab.
- **IMP-12 (Later)** Bulk import of a list of links.

## 5. Discovery and AI (DSC)
- **DSC-1 (MVP)** The **Ask bar** accepts natural language: "something comforting", "quick dinner", "I have chicken and vegetables", "650 kcal, high protein, Asian", "homemade beef ramen".
- **DSC-2 (MVP)** **Step 1, free and instant:**
  - Local understanding of the request (keywords for cuisine, time, ingredients, calories, protein, meal type) plus library search. Show matching library recipes first.
  - Recipes that are close but above the target show "fits at 0.75 serving" or "fits with the lighter version" (see DSC-5).
- **DSC-3 (MVP)** **Step 2, one AI call, on tap:**
  - "Get ideas" returns 3–5 short ideas: name, one line on why it fits, cuisine, rough time, plus a search query.
  - No nutrition numbers in ideas. They're described as "aimed at ≤ 650 kcal" only.
- **DSC-4 (MVP)** **Step 3, on tap.** For each idea, either:
  - **"Write this recipe":** AI writes a full recipe with ingredient amounts in grams where possible. Forkbook calculates the nutrition from the database. If the result misses the target, Forkbook says so and offers to scale the portion (local) or "make it fit" (one AI adaptation call).
  - **"Find it on the web":** opens the search in a Custom Tab, then share the page back (it becomes an import).
- **DSC-5 (MVP)** **Adapt a recipe:**
  - From any recipe, "Adapt…" with presets (lighter, higher protein, fewer carbs, vegetarian, use what I have, fit a calorie target) or free text.
  - AI returns the modified recipe and a list of changes ("Swap 200 g whole-milk ricotta → 250 g part-skim ricotta").
  - Forkbook recalculates and shows **before → after** nutrition. Save as a new recipe, `AI-adapted`, linked to the original.
- **DSC-6 (MVP)** **Meal targets:**
  - In the Ask bar or the adapt sheet: calories (max) and protein (min) per serving, optionally carbs or fat.
  - Optional **daily budget** in Settings, for "what's left" math: daily budget minus what was entered as eaten today.
  - Only the meal's targets are sent to AI, never personal data.
- **DSC-7 (Later)** **"Eaten today" from Health Connect:**
  - With permission, read today's nutrition records (any app, Forkcast included). "Remaining" = daily budget − eaten.
  - Read-only. Never write.
- **DSC-8 (Dropped, owner 2026-10-31)** No "remaining today" from Forkcast: integration is one-way (INT-1).
- **DSC-9 (Later)** **Cooking assistant:**
  - Ask a question about the recipe you're cooking ("no buttermilk, what now?"), answered in context.
  - Substitution suggestions are only advice; any change to the recipe goes through Adapt.
- **DSC-10 (Future)** Optional live web search through the provider's search tools, if costs allow.
- **DSC-11 (MVP)** **AI cost transparency** (from Forkcast):
  - which service answered, tokens used and estimated cost per call;
  - a monthly total in Settings › AI services;
  - a "Using free tier" note;
  - reaching a limit shows when it resets, and queued jobs wait.

## 6. Cooking mode (CK)
- **CK-1 (MVP)**
  - Opens from a recipe ("Start cooking").
  - Large type, one step at a time, swipe or tap to go next and previous, a step progress indicator.
  - Optional step overview.
- **CK-2 (MVP)**
  - **Before you start**: an ingredient checklist (mise en place) with amounts at the chosen servings and units.
  - Timers mentioned anywhere in the recipe are listed ("You'll need: 25 min bake, 10 min rest").
- **CK-3 (MVP)** **Ingredients for this step** shown under the step text (matched by name), with full ingredients one tap away (bottom sheet on phones, side pane on tablets).
- **CK-4 (MVP)** **Tap-to-start timers.**
  - Durations in step text are highlighted as tappable chips ("25 minutes", "1 hr 15 min", "25–30 minutes", "1½ hours").
  - Tap starts a timer named after the step. A range starts at the low end; long-press to choose or edit.
- **CK-5 (MVP)** **Multiple timers at once** in a timer tray: name, time left, pause/resume, +1 min, cancel.
  - Timers show in an ongoing countdown notification (Android 16+: Live Update where available).
  - When a timer ends: alarm sound, vibration, a notification with Stop and +1 min, and an in-app alert if cooking mode is open.
  - Timers survive the app being closed, killed or the phone rebooting.
- **CK-6 (MVP)** **Clock app option:** per timer (long-press) or as the default in Settings, "Use my Clock app" hands the timer to the phone's clock.
- **CK-7 (MVP)** **Servings scaler**
  - Recalculates every amount, kitchen-friendly rounding (US fractions like ¼ ⅓ ½; sensible gram precision).
  - Eggs and other countable items stay readable ("1½ eggs (≈ 75 g)").
  - A note that cook times and pan sizes may need adjusting.
- **CK-8 (MVP)** **Units chip: As written · Metric · US.**
  - Temporary for this recipe. When it differs from the default in Settings it changes color and reads "US · this recipe only ✕".
  - ✕ or leaving the recipe returns to the default. The Settings default never changes from here.
  - Conversions:
    - volume↔volume and mass↔mass exactly;
    - volume↔mass only with ingredient data, shown as "≈";
    - temperatures in steps (350 °F ↔ 175 °C) converted too.
  - The original text is always one tap away.
- **CK-9 (MVP)** Screen stays on **only** while cooking mode is open. A toggle is on by default.
- **CK-10 (MVP)** State survives rotation, process death and switching apps: current step, checked ingredients, servings, units.
- **CK-11 (MVP)** **Finish:** "Done cooking" records the date (times cooked, last cooked) and offers a quick note ("used less salt").
- **CK-12 (Later)** Optional volume keys for next/previous step. Hands-free voice ("next") (Future).
- **CK-13 (Later)** "Send to Forkcast" from the finish screen (INT-1).

## 7. Nutrition (NUT)
- **NUT-1 (MVP)** Calculated per ingredient from:
  - a **bundled offline USDA database** (Foundation, SR Legacy, FNDDS; public domain);
  - online USDA FoodData Central (Branded; optional free key, same as Forkcast);
  - Open Food Facts (packaged products and barcode scan).
- **NUT-2 (MVP)** Tracked nutrients: the same `NutrientKey` set and names as Forkcast. Energy, protein, carbs, fat, saturated, trans, mono, poly, cholesterol, fiber, sugars, added sugars, sodium, potassium, calcium, iron, magnesium, vitamins A, C, D, B12, caffeine, alcohol, water.
  - Append only. More vitamins and minerals (e.g. zinc, folate, vitamin K, B6) may be added at the end where USDA provides them.
- **NUT-3 (MVP)** **Ingredient matching:**
  - Each ingredient line maps to a database food, matched locally first, with AI name normalization as a fallback (batched, one call per recipe).
  - The user can change the match. Choices are remembered for next time.
  - Online USDA and Open Food Facts are searched only from the match picker, when the user asks.
- **NUT-4 (MVP)** **Amounts in grams:**
  - from the stated weight, or the volume × the food's USDA portion weight, or the count × the USDA portion ("1 medium onion");
  - otherwise an AI estimate flagged "≈ estimate", editable.
  - "To taste", "a pinch" and optional ingredients aren't counted, shown as "not counted".
  - A quantity range uses its midpoint.
- **NUT-5 (MVP)** **Statuses**, shown everywhere a number appears:
  - **Calculated**: every counted ingredient matched.
  - **Partial**: some ingredients unmatched. Values are shown as "at least", with "1 of 10 ingredients not counted — fix".
  - **Stated by source**: the page's own nutrition, shown *alongside* Forkbook's calculation, never mixed with it. Labeled as not verified by Forkbook.
  - **Unavailable**: no data. Shown as "—", never as 0.

  Micronutrients show only when enough ingredients have data for that nutrient; otherwise "incomplete data".
- **NUT-6 (MVP)** Shown per serving and per whole recipe, with an optional cooked weight (per-100 g values, like Forkcast's recipes). Updates live as amounts and servings change.
- **NUT-7 (MVP)** Same visual language as Forkcast: macro colors, tabular figures, calories with protein, carbs and fat bars, a full nutrient panel.
- **NUT-8 (Later)** % daily values (Forkcast's references).

## 8. Shopping list (SHOP)
- **SHOP-1 (MVP)** "Add ingredients to shopping list" from a recipe (at the chosen servings), with items to untick first ("I have salt").
- **SHOP-2 (MVP)** One simple list: check off, edit, add a free-text item, clear checked. Grouped by recipe. Merging identical items is optional (Later).
- **SHOP-3 (Later)** Merge the same ingredient across recipes; group by aisle. Pantry and inventory (Future).

## 9. Settings (SET)
Same structure and style as Forkcast (`DESIGN.md` §11, Forkcast SPEC §4.12).
- **SET-0 (MVP)** **Structure:** a full page from the Library's gear, with a back arrow. Standard rows with a one-line summary, each opening its own screen through `SettingsScaffold`; nothing is set inline on this page. Entries appear with the phase that builds them.
  - **Your cooking:** Units · Cooking · Meal targets
  - **Data and connections:** AI services · Food databases · Backup & data
  - **App:** Notifications · Updates · Appearance · Language · Help · About

  Expert options on any screen sit behind one collapsed Advanced.
- **SET-1 (MVP)** Appearance: theme (System default, Light, Dark), "Use wallpaper colors" (off by default).
- **SET-2 (MVP)** Units: default Metric or US, from the device locale until changed. Cooking: "Use my Clock app for timers"; keep screen on while cooking.
- **SET-3 (MVP)** **AI services:** match Forkcast (`DESIGN.md` §10):
  - the five-step setup guide, "Set up AI (optional)", consent per recipient;
  - service cards with Test, Edit, Delete and ↑ ↓ for "use in this order", Add backup model, usage and cost;
  - keys entered separately; Forkbook doesn't read Forkcast's keys.
- **SET-4 (MVP)** **Food databases:** USDA key (optional, with numbered steps and "Check and save"), Open Food Facts on/off, YouTube Data API key (optional). Saved keys are masked; showing or copying one asks for the phone's unlock.
- **SET-5 (MVP)** Meal targets: daily budget (optional), default meal targets.
- **SET-6 (MVP)** Backup & data: match Forkcast's screen control for control (`ARCHITECTURE.md` §10).
- **SET-7 (MVP)** Updates (github build; the GitHub token sits under Advanced while the repository is private), About in Forkcast's order (`DESIGN.md` §11), Licenses, Privacy, Terms.
- **SET-8 (MVP)** Language: English or Português (Brasil), the same setting as Android's per-app language.
- **SET-9 (MVP)** Notifications: one Android channel per kind (timer alarms, timer countdown, imports, backup problems, updates) with an in-app toggle where it makes sense, and "Remind me to back up". Permission asked in context.
- **SET-10 (MVP)** Ko-fi card and Support Forkbook (github build; `DESIGN.md` §12).
- **SET-11 (Later)** Health Connect (read nutrition only).

## 10. Non-functional requirements (NFR)
- **NFR-1 Platform:** Android 10+ (minSdk 29), target the latest SDK like Forkcast. Phone and tablet, portrait and landscape.
- **NFR-2 Offline:** library, search, cooking mode, timers, nutrition math and the bundled food DB work offline. Imports and AI queue until online.
- **NFR-3 Performance:**
  - cold start under 1 s on the S25, with a baseline profile;
  - library scroll at 120 Hz with 1,000 recipes;
  - search results under 100 ms;
  - cover images decoded at display size.
- **NFR-4 Reliability:** a timer must fire within a few seconds of its time with the app killed or in Doze, after reboot, and in Do Not Disturb when the user allowed alarms.
- **NFR-5 Battery:** no constant background work. No foreground service for timers unless it's proven necessary.
- **NFR-6 Privacy and security:** Forkcast's rules (CLAUDE.md non-negotiables). No telemetry.
- **NFR-7 Accessibility:** TalkBack labels, 48 dp targets, font scale up to 200 % without clipping, contrast ≥ 4.5:1 for text.
- **NFR-8 Localization:** English and pt-BR; every string in resources, in both languages; pseudo-locales in debug; locale-aware formatting. Legal texts stay English only, like Forkcast's.
- **NFR-9 Data safety:** migrations tested; backups encrypted; never lose a recipe on update.
- **NFR-10 AI cost:**
  - typical web import: **0 AI calls**;
  - social or cookbook recipe: **1–2 small calls**;
  - Ask: **0** for library results, **1** for ideas, **1** per written recipe.

## 11. UX principles
1. One primary action per screen; secondary actions in a ⋮ menu (Forkcast's pattern).
2. Show where every number and field came from (source, AI, calculated) with small, consistent badges.
3. Never block on the network. Queue it, say so, and finish later with a notification.
4. Plain, friendly, short text (Forkcast's voice). Errors say what happened and what to do.
5. Temporary states look temporary (the units chip, a paused timer).
6. Kitchen ergonomics: big targets, high contrast, forgiving gestures, nothing important behind a small icon.
7. Review before saving anything AI touched.

## 12. First run (FIRST)
Match Forkcast (`ui/legal/`, `ui/onboarding/`, Forkcast SPEC §4.1).
- **FIRST-1 (MVP)** **Agreement before anything else:** the terms in full with a summary on top, two required confirmations ("I am 18 or older", "I have read and agree"), Decline closes the app. Acceptance stays on this phone. Bumping `Agreement.VERSION` asks again, with a "What changed" note.
- **FIRST-2 (MVP)** **Welcome, Units, Extras:** two lines on what Forkbook does and "Everything stays on your phone. No account, no ads."; "Get started"; a smaller "Moving from another phone? Restore a backup" (Phase 7); one question, Units; then cards for AI, automatic backup and notifications, each saying what it gives, what it needs and "Later: Settings › …". No body or health questions.
- **FIRST-3 (MVP)** An empty Library shows "Start your library" with "Add a recipe" and a Help link.

## 13. Help (HELP)
Match Forkcast (`ui/help/`).
- **HELP-1 (MVP)** Settings › Help: a searchable FAQ (case- and accent-insensitive) grouped by topic: getting started, adding recipes, nutrition and its statuses, cooking and timers, AI, backups and a new phone, updates, privacy.
- **HELP-2 (MVP)** Every error the app shows has a Help link to its entry; `HelpLinksTest` fails when one has none.
- **HELP-3 (MVP)** A glossary for words that must appear: kcal, macros, serving, %DV.

## 14. Legal (LEGAL)
Match Forkcast (`TERMS.md`, `PRIVACY.md`, `ui/legal/`).
- **LEGAL-1 (MVP)** `TERMS.md` and `PRIVACY.md` at the repo root are the live texts, shown in the app from string resources, offline, English only; `LegalDocsTest` keeps them in step. On top of Forkcast's terms: recipes and nutrition can be wrong; **check allergens and ingredients yourself**; **follow safe cooking temperatures and handling**, especially for AI-written or adapted recipes; imported recipes are for personal use and the user is responsible for what they import; not medical or dietary advice.
- **LEGAL-2 (MVP)** `PRIVACY.md` lists every connection and permission, and is updated in each phase that adds one. A test keeps its permissions list in step with the manifest.
- **LEGAL-3 (MVP)** About shows attributions (USDA, Open Food Facts) and "Not affiliated with or endorsed by" Google, Anthropic, OpenAI, the USDA, Open Food Facts, Instagram, TikTok, YouTube, Ko-fi or any recipe site.

## 15. Forkcast integration (INT)
- **INT-1 (Later, Phase 9)** **Send to Forkcast:** one-way, per serving (owner, 2026-10-31). From a recipe or the finish screen, Forkbook passes the recipe's name and per-serving nutrition; Forkcast chooses how many servings to log. No ingredients, and nothing comes back. Forkcast needs a change to receive it, in a separate session.
