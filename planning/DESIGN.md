# Forkbook: design guide

**Forkcast's `../forkcast/docs/DESIGN.md` applies to everything this file doesn't change.** This file holds Forkbook's own screens, tokens and words, and says where Forkbook differs on purpose. Forkcast's section numbers are written "Forkcast §6". When in doubt, choose the quieter option, and when still in doubt, do what Forkcast does.

Material 3 is the component foundation. The family identity sits on top: one typeface, the same neutrals and macro colors, the same shapes and motion, the same plain voice. Each app adds its own accent, icon and one bold element.

## 1. Idea

**The recipe is a book you can cook from.** The logo is a fork on an open book, built the way Forkcast's fork-in-a-ring is, so the two icons read as a pair and are told apart at a glance by shape and color.

Forkcast's one bold element is the budget ring. Forkbook's is **cooking mode**: big type, one step at a time, timers you can trust. Everything else (library, lists, settings, forms) stays plain and disciplined.

### Different from Forkcast on purpose
| Forkbook | Why |
|---|---|
| Library is home, not Today; no ring, budget, day navigation or forecast | It's a recipe collection, not a daily log |
| Tablet and landscape layouts (§14) | People cook with a tablet on the counter |
| Tomato accent, fork-on-book icon, wine for errors, pine as secondary | Tell the two apps apart; red errors would look like tomato buttons |
| Bigger type and targets in cooking mode; the screen stays on there | Hands are busy and the phone is an arm's length away |
| Timers, import queue, review screen, share target, cookbook checklist, bundled food database | Features Forkcast doesn't have |
| First run asks only for units | No body data, so no budget questions |
| No profile, weight, water, widget, Quick Settings tiles, meal report, Health Connect writes | Those belong to Forkcast |
| Terms add allergens, food safety, AI-written recipes and imported content | Different risks from a calorie tracker |

Anything not in this table should match Forkcast.

## 2. Color

| Token | Light | Dark | Use |
|---|---|---|---|
| `tomato` (primary) | `#B93622` | `#FF8A73` | Primary buttons, selected states, the logo; everywhere Forkcast is pine |
| `tomatoDeep` | `#8F2415` | `#E85D45` | Pressed states, icon gradient end |
| `pine` (secondary) | `#0F7B5F` | `#5FCFA9` | The family link. Never a primary action |
| `apricot` (accent) | `#F08A3E` | `#FFB27A` | `AI·review` outline, highlights. Never for errors. Decoration only in light theme |
| `plum` (tertiary, over) | `#8C4A8E` | `#D69AD8` | A value past a meal target. Deliberately not red: going over is information, not failure |
| `ink`, `porcelain`, `surface`, `muted` | as Forkcast §2 | as Forkcast §2 | Text, background, sheets, secondary text |
| `error` (wine) | `#9B1B4B` | `#FFB0CC` | Errors only, always with an icon and text. Forkcast's red is too close to tomato |
| `forecast` grey | `#AEB2B0` | `#636866` | Anything that's a guess |

Macro colors and their `proteinText`, `carbsText`, `fatText`, `apricotText` shades are Forkcast's, unchanged (Forkcast §2, §9). Bars and dots use the hues; words and numbers use the text shades.

Rules (as Forkcast): color is never the only signal; all text meets WCAG AA in both themes (`ContrastTest`); "Use wallpaper colors" is opt-in and off by default.

## 3. Type

Manrope only, bundled as a variable TTF, weights 400, 600, 800; tabular figures on every number that updates. Roles are Forkcast §3, plus:

| Role | Size / line | Weight | Notes |
|---|---|---|---|
| Timer countdown | 56 / 60 | 800 | Forkcast's ring-number role, tnum, tight tracking |
| Cooking step text | 28 / 38 | 400 | VERIFY on the S25 at arm's length, Phase 3 |
| Cooking ingredient line | 20 / 28 | 400 | Amount in 600 |

Sentence case everywhere, no all-caps. Numbers use grouping; units follow a thin space in small text (`32 g`). Usable at 200 % font scale: rows grow, nothing truncates an important number.

## 4. Shape, spacing, elevation
As Forkcast §4: 4 dp grid, 16 dp screen padding, 24 dp between groups; radii by hierarchy (sheets 28, groups and recipe cards 20, text fields 12, chips fully rounded); almost no elevation, no shadows on groups, no decorative gradients outside the icon. Cover images use the card's 20 dp corners.

## 5. Library (home)

```
┌──────────────────────────────────────┐
│ Library                       🛒   ⚙ │  header icons, like Today's ▥ and ⚙
│ 🔍 Search recipes                    │  becomes the Ask bar in Phase 6
│ [Imports · 2] [Filters] [Sort]     ▦ │  Imports shows only when there's something in it
│                                      │
│ ┌────┐ Chicken teriyaki bowl       ★ │
│ │    │ 548 kcal · 42 g protein       │  nutrition status shown when not Calculated
│ └────┘ Imported · website · 35 min   │
│ ┌────┐ Lentil soup                   │
│ │    │ at least 310 kcal · Partial   │
│ └────┘ Mine · 50 min                 │
│                              ( Add ) │  extended FAB, like Today's Log
└──────────────────────────────────────┘
```

- **One home, no bottom bar or rail** (owner, 2026-10-31), the same model as Forkcast: everything starts from this screen. The cart icon opens the Shopping list, the gear opens Settings, both as full pages with a back arrow.
- Recipes are list rows on `background`, or a grid; a group's `surface` isn't needed for a plain list.
- Favorites use the star, like Forkcast (`ic_star`, `ic_star_outline`), never a heart.
- Deleting a recipe shows a snackbar with Undo.
- **First run:** while the library is empty, "Start your library" with "Add a recipe" and a Help link, like Today's "Start your log" (Forkcast SPEC §4.2).
- Time-based cards sit above the list, Forkcast's way: "Time for a backup", "Add your API keys again", "Forkbook closed unexpectedly".

## 6. Add sheet

The Add button opens a bottom sheet in the Log sheet's style (Forkcast §6; `ui/today/LogSheet.kt`): the title, primary actions as large tiles in one row (two rows of two at large font sizes), then smaller rows.

- Tiles: **Link** · **PDF** · **Photo** · **Write**. Link pastes a URL, PDF and Photo start a cookbook import, Write opens the recipe editor.
- Rows: Paste text · Imports (with its count).
- Tiles stay visible with AI off, like Photo and Describe in Forkcast. Where a path needs AI, it opens "Set up AI (optional)" (§10).
- Until Phase 4 there is one way to add a recipe, so the button stays "New recipe" and opens the editor directly.

## 7. Recipe detail and editor

**Detail:** cover, title, origin badge, times and servings, then a filled "Start cooking", then ingredients, steps, nutrition, notes, source. A star toggles favorite. ⋮ (`ic_more_vert`, "More options") holds Edit, Duplicate, Add to shopping list and Delete (error color). Source links open through `LinkOpener` in a Custom Tab, like every outside link in Forkcast.

**Badges** are tiny and textual, like Forkcast's source badges: `Mine`, `Imported · website`, `AI-generated`, `USDA`, `OFF`, `≈ estimate`. `AI·review` keeps the apricot outline until reviewed.

**Nutrition** keeps Forkcast's visual language: macro bars and colors, tabular figures, "All nutrients" expandable. Bars fill when they scroll into view. Values with a status other than Calculated say so in words ("at least 310 kcal"), never by color alone; Unavailable is "—", never 0.

**Editor:** match Forkcast's recipe editor (`ui/recipes/RecipeEditScreen.kt`). Back arrow on the left, ⋮ on the right for Delete, and a full-width 56 dp **Save** at the bottom above the keyboard, with one line above it saying what's still missing. Nothing is saved until Save. Back with changes asks Forkcast's "Discard changes?" through the shared `DiscardChangesDialog` (Discard / Keep editing). Forms step back by the keyboard's height (`keyboardAware`).

## 8. Cooking mode (the bold element)

- Full screen, no top bar chrome beyond back and step progress. One step at a time; swipe or tap to move, with the day-swipe feel of Today (dragging follows the finger).
- Step text in the cooking role (§3). Durations are chips in `primaryContainer`; a tap starts a timer named after the step.
- Timer tray along the bottom: name, countdown in tabular figures, pause, +1 min, cancel. A finished timer uses tomato with sound and vibration, never the error color: finishing isn't a mistake.
- Temporary states look temporary: the units chip reads "US · this recipe only ✕" in `primaryContainer`.
- Finish: "Done cooking" and an optional note. A quiet confirmation; no streaks or scores.

## 9. Imports and review

**Waiting states follow Forkcast's estimate status card** (Forkcast §6, "While it isn't done"; `ui/photo/EstimateStage.kt`): one status at a time, an icon, a headline ("Waiting for a connection", "Waiting for the AI limit to reset") and one or two plain lines saying why and when the next try is. Failed uses the error container, says what was tried, and lists actions as full-width buttons (Retry now, Paste the caption, Discard). "Details" expands for troubleshooting. Never just "Something went wrong".

**Review** follows Forkcast's review screen: top bar with ⋮, edits are a draft until Save, leaving with changes asks "Discard changes?". Each field shows where it came from: from the source, AI-filled, or missing. Warnings are plain sentences.

**Share target:** a small confirmation ("Saved to Imports") and straight back to the app the user was in.

## 10. AI

Match Forkcast's AI screens (`ui/ai/`, Forkcast SPEC §4.6–4.7):
- **AI is optional.** Paths that need it stay visible and open "Set up AI (optional)" with Set up now / Not now, before any permission prompt. Nothing else mentions AI while it isn't set up.
- **Add AI** opens the same five-step guide: choose, what this means, get a key, paste and check, done.
- AI service cards: name, service · model, status, last test, Test, Edit, Delete, ↑ ↓ arrows with two or more services, one line explaining the order.
- The first send to each service shows the consent sheet.
- Saved keys use the shared `SavedKey` field: masked, show and copy behind the phone's unlock, one unlock lasts a minute or until the screen is left, `FLAG_SECURE` while visible, the clipboard cleared after a minute.

## 11. Settings

Same structure as Forkcast §7 and SPEC §4.12: a full page from the gear, with a back arrow; `SettingsScaffold`; standard M3 list rows, each with a one-line summary, opening its own screen. Nothing is set inline on this page.

- **Ko-fi card** at the top, `github` build only (§12).
- **Your cooking:** Units · Cooking · Meal targets
- **Data and connections:** AI services · Food databases · Backup & data
- **App:** Notifications · Updates · Appearance · Language · Help · About

Entries appear with the phase that builds them. Health Connect joins Data and connections if it's built (DSC-7). Debug builds add a collapsed Advanced for developer tools. On each screen, expert options sit behind the shared `AdvancedSection`.

**About**, in Forkcast's order: name and version, Check for updates (github build), Source and releases, Report a problem, Support Forkbook, Terms, privacy and licenses, the privacy summary, Attributions. While the repository is private, Source and releases and Report a problem aren't shown, because they'd open a page only the owner can see.

## 12. Ko-fi card
Exactly Forkcast §7 (`ui/settings/SupportCard.kt`): above the first group, min 64 dp, 20 dp corners, `surfaceContainerLow`; Ko-fi's official cup at 36 dp, never redrawn; "Support on Ko-fi" over "Free and ad-free. Tips help keep it that way."; × hides it with a snackbar ("Hidden. You can still support Forkbook from Settings › About.") and Undo. It comes back after 90 days or a new major version. Same page as Forkcast. `Distribution.hasDonationLink` gates it. No reminders or nags anywhere else.

## 13. First run, Backup, Help

**First run** (Forkcast SPEC §4.1, `ui/legal/`, `ui/onboarding/`): the agreement gate before anything else; Welcome (two lines, "Everything stays on your phone. No account, no ads."); "Get started" with a smaller "Moving from another phone? Restore a backup"; one question, Units; then **Extras, if you want them**: AI, automatic backup and notifications as cards that say what they give, what they need and "Later: Settings › …", and show "Ready" once set up. Permissions are asked in context, with a sentence first.

**Backup & data:** match Forkcast's backup screen (`ui/backup/`, SPEC §4.11) control for control: backup password, Back up now, Back up and share, the red "Back up without encryption", automatic backup with day circles, time and retention presets, Delete old backups, Restore with preview and Merge or Replace.

**Help:** Settings › Help, a searchable FAQ grouped by topic plus a glossary, like `ui/help/`. Every error the app shows has a Help link to its entry.

## 14. Tablet and landscape (Forkbook only)
Forkcast has no tablet layout, so these are Forkbook's own, built from the same parts:
- Library and recipe side by side from 840 dp wide. A portrait tablet shows the list, then the recipe in two columns.
- Header icons stay in the Library's header, with no rail, so the app has one navigation model at every size.
- Forms and Settings keep a 720 dp maximum width, centered.
- Cooking mode: step on one side, ingredients and timers on the other.

## 15. Motion
Forkcast §8, unchanged: every duration and curve lives in `ui/theme/Motion.kt`. Forward is shared axis X (30 dp slide, old screen out in 90 ms). Back slides the page out to the right, and predictive back follows the finger. Entrances play once and never replay on return (`ScreenEntrance`); bars fill on first sight (`onFirstVisible`); rows use `animateItem`. Per-frame work is drawing only. "Remove animations" makes everything instant.

## 16. Writing

**Plain, specific, kind.** Sentence case. The button names the action and the result uses the same verb ("Add to shopping list" → "Added to shopping list"). No exclamation marks. No food or recipe is called good or bad, and no streak guilt.

**One term per concept**, in both languages; the list also goes at the top of `SettingsScreen.kt`, and `WritingRulesTest` enforces it:
| Say | Never say | pt-BR |
|---|---|---|
| recipe, ingredient, step | dish, instruction | receita, ingrediente, passo |
| Library | collection, cookbook (for the app's list) | Biblioteca |
| import (verb), Imports (the queue) | queue, inbox | importar, Importações |
| review | verify, approve | revisar |
| serving | portion | porção |
| meal target (per serving), daily budget | goal, limit | meta da refeição, orçamento diário |
| estimate (anything AI guessed) | result, analysis | estimativa |
| AI service; the screen is "AI services" | profile, provider | serviço de IA |
| key, API key | token (except GitHub's) | chave, chave de API |
| limit | quota | limite |
| backup (a `.forkbook` file) | export | backup |
| Calculated, Partial, Stated by source, Unavailable | complete, unknown | Calculado, Parcial, Informado pela fonte, Indisponível |

Paths are written "Settings › AI services". Times follow the phone's 12/24-hour setting (`ClockFormat`). Shared phrases use Forkcast's exact words, for example "System default", "Use wallpaper colors", "Your changes haven't been saved."

| Situation | Write | Don't write |
|---|---|---|
| Over a target | "120 kcal over this meal's target." | "Too many calories!" |
| Partial nutrition | "1 of 10 ingredients not counted. Fix it." | "Nutrition error" |
| Invalid key | "Claude rejected the API key. Check it in Settings › AI services." | "Something went wrong." |
| Offline import | "Saved to Imports. It'll finish when you're back online." | "Error: network unavailable" |
| AI limit reached | "Waiting for the AI limit to reset, around 12:00 AM." | "Quota exceeded" |
| Instagram hides a caption | "Instagram didn't share this caption. Paste it here." | "Import failed." |
| Empty library | "No recipes yet." + "Add a recipe" | "No data" |

## 17. Icon assets (`assets/brand/`)
Same set and construction as Forkcast §10: `icon-foreground.svg`, `icon-background.svg`, `icon-monochrome.svg` on the 108 dp grid, art inside the 66 dp safe circle, wired into `mipmap-anydpi` with the monochrome layer; `logo.svg`, `logo-512.png` and `logo-wordmark.svg` in Phase 8. The current icon is a placeholder until the fork-on-book mark is drawn. Splash: `porcelain` background with the launcher icon.
