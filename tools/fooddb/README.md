# Food database build

`build_fooddb.py` builds `core/data/src/main/assets/fooddb/fooddb.db`, the bundled offline USDA database (NUT-1, `planning/ARCHITECTURE.md` §3.2). Python 3.10+, standard library only.

```
python3 -X utf8 tools/fooddb/build_fooddb.py
```

It downloads the pinned USDA FoodData Central CSV releases into `build/fooddb-downloads/` (git-ignored), checks each file's SHA-256, and writes the database. The same inputs give a byte-identical file.

## Inputs (checked 2026-10-31)
| Dataset | Release | Foods kept |
|---|---|---|
| Foundation Foods | 2026-04-30 | 395 |
| SR Legacy | 2018-04 (final) | 7,448 (baby foods left out) |
| FNDDS (Survey) | 2024-10-31 | 5,432 |

Foundation 2026-10-29's CSV zip has no `food.csv`, `food_nutrient.csv` or `food_portion.csv`, so the April release is used. FNDDS 2024's `food_nutrient.csv` carries the old nutrient numbers (208, 203…) in `nutrient_id`; the script maps them through `nutrient.csv`.

USDA FDC data is public domain (CC0 1.0).

## Output (release `2026-10-31.1`)
4.78 MB, about 1.5 MB compressed in the APK. 13,275 foods, 35,738 portions, 659 synonyms. 73 foods have no energy value (mostly Foundation "0 % moisture" research samples); the app shows energy for them as unavailable, never 0.

## Schema
The tables come from Room's exported schema, `core/data/schemas/app.forkbook.core.data.fooddb.FoodDatabase/1.json`, so Room opens the file without a migration. Nutrient columns are named after `NutrientKey`. Energy is label energy (FDC 1008), then Atwater specific (2048), then Atwater general (2047), then kJ ÷ 4.184; never computed from macros.

## Changing it
1. Edit the entities in `core/data/.../fooddb/FoodDbEntities.kt` if the shape changes, and compile `:core:data` to re-export the schema.
2. Bump `RELEASE` here **and** `FoodDatabase.RELEASE`. Phones keep their copy until the release changes. `FoodDbAssetTest` checks that the two match.
3. Run the script and commit the new file. If it grows past 5 MB, ask the owner first.

## Synonyms
`synonyms.csv` maps ingredient names as people write them ("scallion", "all-purpose flour") to a USDA food. Aliases are lowercase and singular, the form `IngredientNames.normalize` produces. Each row also names the USDA food it expects, and the build stops if a release renames or drops it.
