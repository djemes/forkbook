# Phase 2 hand-off (cloud session ran out of credit, 2026-10-31)

Branch `phase-2-nutrition` (from `phase-1-library-core`). Delete this file when Phase 2's PR is opened.

## Done and tested (commits before the last one)
- `tools/fooddb/` builds `fooddb.db` (4.78 MB, ~1.5 MB compressed, release `2026-10-31.2`): Foundation 2026-04-30 (the 2026-10-29 CSV zip is missing files), SR Legacy 2018-04, FNDDS 2024-10-31; 677 synonyms. Byte-reproducible.
- `:core:domain`: IngredientLineParser (420-line table test), GramResolver, NutritionCalculator, FoodRanking, UnitConverter, KitchenRounding, Scaler, TemperatureConverter.
- `:core:network`: USDA and OFF clients ported from Forkcast.
- `:core:data`: DB v2 + migration test, FoodDbFiles (asset → noBackupFiles, file name per release, no migrations), FoodRepository (memory → synonyms → ranked FTS; online only from the picker), NutritionRepository (resolve on save), NutritionUpkeep (v1 recipes), SecretStore (USDA + YouTube keys), FoodDatabaseSettings, LibrarySql nutrition filters, INTERNET/ACCESS_NETWORK_STATE.
- Acceptance: FixtureRecipesTest, 20 recipes all within ±5 % (expected values from raw USDA CSVs via `tools/fooddb/check_fixture_recipes.py`). FoodMatchingTest: 94 common lines.

## Last commit: WIP, not compiled
`app/` UI started: `res/values/strings_nutrition.xml`, `ui/nutrition/` (NutritionView, NutritionPanel, NutrientText, MatchPicker), and `RecipeDetailViewModel` rewritten (nutrition + picker state). `RecipeDetailScreen` doesn't use them yet.

## Left to do
1. Make `:app` compile; wire `RecipeDetailScreen`: header kcal summary + StatusBadge, per-ingredient match line (tap → picker), NutritionPanel (left column on wide panes, after steps on phones), MatchPickerSheet; hook actions in `LibraryRoute.DetailPane`.
2. Editor: live "Nutrition per serving" card (debounced `NutritionRepository.resolve(persist = false)` on the form).
3. Library filter sheet: nutrition section (min/max kcal, min protein, complete only) → `LibraryFilters.nutrition`.
4. Settings › Food databases (SET-4): offline note, USDA online switch, USDA key (masked, add/replace/remove, Test via `UsdaClient.testKey`), OFF switch, YouTube key. FLAG_SECURE on key entry.
5. Startup: `SecretStore.refresh()` and `NutritionUpkeep.calculateMissing()` in an app scope.
6. Licenses: USDA (CC0) and OFF (ODbL) data entries (strings exist).
7. Screenshot tests (phone + tablet, light + dark) for detail with nutrition, picker, filter sheet, settings; fix `LibraryViewModelTest` etc. if needed.
8. Full check: `./gradlew assembleDebug testDebugUnitTest lintDebug detekt`, then `verifyRoborazziDebug`.
9. Docs, after asking the owner: TECHNICAL_DECISIONS log (O1 answered; SR Legacy ranked before Foundation; food DB opened per-release file instead of createFromAsset+migration; partial recipes pass min but not max filters; optional ingredients not counted; range = midpoint; online search only from the picker; strings_nutrition.xml split), ARCHITECTURE §3.2/§4, PRODUCT_REQUIREMENTS if wording changes.
10. Open the PR (base `phase-1-library-core`, or `main` once #2 is merged) with "Local checks": SecretStore on a real device (Keystore), USDA online search with a real key, first-launch food DB copy time on the S25, picker/panel at font scale 2.0.

## Known gaps to mention in the PR
- Foods without cup/spoon portions (many meats; fine since recipes weigh them) can't weigh volume lines; Phase 5's AI amount estimate covers the rest.
- "roma tomato" uses the medium-tomato portion (123 g), not USDA's "plum tomato" (62 g).
- `statedNutritionJson` format assumed: flat `{"ENERGY_KCAL": 548, …}` per serving. Phase 4 should write that, or change `NutritionView.stated`.
- Phase 4 must take DB version 3 and rebase on this branch.
