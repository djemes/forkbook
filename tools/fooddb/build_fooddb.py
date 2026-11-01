#!/usr/bin/env python3
"""Build Forkbook's bundled food database, fooddb.db, from USDA FoodData Central downloads.

Usage (from the repo root, Python 3.10+, standard library only):
    python3 -X utf8 tools/fooddb/build_fooddb.py [--downloads DIR] [--out PATH]

The datasets are pinned below by file name and SHA-256, so the same inputs always give the same file.
The schema comes from Room's exported JSON for FoodDatabase, so Room accepts the file as is. USDA FDC
data is public domain (CC0 1.0): https://fdc.nal.usda.gov/

What goes in (planning/ARCHITECTURE.md §3.2):
  food      every Foundation, SR Legacy and FNDDS food, nutrients per 100 g per NutrientKey (null = absent)
  portion   household measures ("1 cup, chopped" = 160 g)
  food_fts  names, porter-stemmed
  synonym   tools/fooddb/synonyms.csv, checked against the names it expects
  info      dataset releases and the release id the app expects
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import io
import json
import os
import re
import sqlite3
import sys
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SCHEMA = ROOT / "core/data/schemas/app.forkbook.core.data.fooddb.FoodDatabase/1.json"
SYNONYMS = Path(__file__).with_name("synonyms.csv")
DEFAULT_OUT = ROOT / "core/data/src/main/assets/fooddb/fooddb.db"
BASE_URL = "https://fdc.nal.usda.gov/fdc-datasets/"

# Must equal FoodDatabase.RELEASE. Bump both whenever the file changes.
RELEASE = "2026-10-31.2"

# Checked 2026-10-31. Foundation 2026-10-29's CSV zip has no food.csv, food_nutrient.csv or
# food_portion.csv, so the build uses the April 2026 release. SR Legacy's last release is 2018-04.
DATASETS = [
    {
        "key": "FOUNDATION",
        "file": "FoodData_Central_foundation_food_csv_2026-04-30.zip",
        "sha256": "70457ee9d9342f43bda2010318c85f04210c689fdeb9cd2da4c513b0e8dbc655",
        "ids_file": "foundation_food.csv",
        "nutrient_ids_are_numbers": False,
    },
    {
        "key": "SR_LEGACY",
        "file": "FoodData_Central_sr_legacy_food_csv_2018-04.zip",
        "sha256": "b80817294b8850530aaedf2e515c02593b1824f763a0ff356e5c2081643e6fd0",
        "ids_file": "sr_legacy_food.csv",
        "nutrient_ids_are_numbers": False,
    },
    {
        "key": "FNDDS",
        "file": "FoodData_Central_survey_food_csv_2024-10-31.zip",
        "sha256": "5ccc25ec2777a8982fbb61378a42f415316173eb11e48c9a8ba4cb19f5a4f29c",
        "ids_file": "survey_fndds_food.csv",
        # FNDDS 2024's food_nutrient.csv holds the old nutrient numbers (208, 203…) in nutrient_id.
        "nutrient_ids_are_numbers": True,
    },
]

# SR Legacy categories left out: baby foods only hijack matches ("Babyfood, carrots").
SKIP_CATEGORIES = {"Baby Foods"}

# FDC nutrient id → NutrientKey, as in Forkcast's UsdaNutrientMap. Energy is handled separately.
NUTRIENTS = {
    1003: "PROTEIN_G",
    1004: "FAT_G",
    1005: "CARBS_G",
    1258: "SAT_FAT_G",
    1257: "TRANS_FAT_G",
    1292: "MONO_FAT_G",
    1293: "POLY_FAT_G",
    1253: "CHOLESTEROL_MG",
    1079: "FIBER_G",
    2000: "SUGARS_G",
    1063: "SUGARS_G",  # "Sugars, Total" in Foundation foods; 2000 wins when both exist
    1235: "ADDED_SUGARS_G",
    1093: "SODIUM_MG",
    1092: "POTASSIUM_MG",
    1087: "CALCIUM_MG",
    1089: "IRON_MG",
    1090: "MAGNESIUM_MG",
    1106: "VITAMIN_A_UG",  # RAE
    1162: "VITAMIN_C_MG",
    1114: "VITAMIN_D_UG",  # D2 + D3
    1178: "VITAMIN_B12_UG",
    1057: "CAFFEINE_MG",
    1018: "ALCOHOL_G",
    1051: "WATER_G",
}
PREFERRED_FIRST = [2000, 1063]
# Label energy, then Atwater specific, then Atwater general (Forkcast's order); kJ only as a last resort.
ENERGY_KCAL_IDS = [1008, 2048, 2047]
ENERGY_KJ_ID = 1062

UNIT_FACTORS = {  # (FDC unit, our unit) → factor
    ("G", "G"): 1.0, ("MG", "G"): 0.001,
    ("MG", "MG"): 1.0, ("G", "MG"): 1000.0, ("UG", "MG"): 0.001,
    ("UG", "UG"): 1.0, ("MG", "UG"): 1000.0,
}


def our_unit(key: str) -> str:
    return key.rsplit("_", 1)[1]


def fetch(downloads: Path, ds: dict) -> Path:
    path = downloads / ds["file"]
    if not path.exists():
        url = BASE_URL + ds["file"]
        print(f"Downloading {url}", file=sys.stderr)
        tmp = path.with_suffix(".part")
        with urllib.request.urlopen(url, timeout=300) as r, open(tmp, "wb") as f:
            while chunk := r.read(1 << 20):
                f.write(chunk)
        tmp.rename(path)
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    if digest != ds["sha256"]:
        sys.exit(f"{path.name}: SHA-256 {digest} doesn't match the pinned {ds['sha256']}")
    return path


def rows(z: zipfile.ZipFile, name: str):
    member = next((n for n in z.namelist() if n.endswith("/" + name) or n == name), None)
    if member is None:
        sys.exit(f"{z.filename}: no {name}")
    with z.open(member) as raw:
        yield from csv.DictReader(io.TextIOWrapper(raw, encoding="utf-8", newline=""))


def fdc_of(row: dict) -> int | None:
    text = (row.get("fdc_id") or "").strip()
    return int(text) if text.isdigit() else None


def number(text: str) -> float | None:
    try:
        return float(text) if text not in ("", None) else None
    except ValueError:
        return None


LEADING_AMOUNT = re.compile(r"^\s*(\d+(?:\.\d+)?(?:\s*/\s*\d+)?|\d+\s+\d+/\d+)\s+(.*)$")


def split_amount(text: str) -> tuple[float, str]:
    """'1 cup' → (1.0, 'cup'); '1/2 cup' → (0.5, 'cup'); 'Quantity not specified' → (1.0, text)."""
    m = LEADING_AMOUNT.match(text)
    if not m:
        return 1.0, text.strip()
    amount_text, rest = m.group(1), m.group(2)
    if " " in amount_text.strip() and "/" in amount_text:
        whole, frac = amount_text.split()
        n, d = frac.split("/")
        amount = float(whole) + float(n) / float(d)
    elif "/" in amount_text:
        n, d = amount_text.replace(" ", "").split("/")
        amount = float(n) / float(d)
    else:
        amount = float(amount_text)
    return amount, rest.strip()


def portion_label(ds_key: str, row: dict, units: dict[str, str]) -> tuple[float, str] | None:
    unit = units.get(row["measure_unit_id"], "")
    desc = (row.get("portion_description") or "").strip()
    modifier = (row.get("modifier") or "").strip()
    amount = number(row.get("amount") or "")
    if ds_key == "FNDDS":
        # FNDDS keeps the whole measure in portion_description; modifier is a code.
        if not desc:
            return None
        return split_amount(desc)
    if unit and unit != "undetermined":
        label = f"{unit}, {modifier}" if modifier else unit
        if desc:
            label = f"{label}, {desc}"
    else:
        label = modifier or desc
    if not label:
        return None
    return (amount if amount and amount > 0 else 1.0), label


def load_dataset(path: Path, ds: dict, foods: dict, portions: list, nutrient_meta: dict) -> None:
    with zipfile.ZipFile(path) as z:
        ids = {fdc for r in rows(z, ds["ids_file"]) if (fdc := fdc_of(r)) is not None}
        units = {r["id"]: r["name"] for r in rows(z, "measure_unit.csv")}
        nutrient_rows = list(rows(z, "nutrient.csv"))
        by_nbr = {r["nutrient_nbr"]: int(r["id"]) for r in nutrient_rows if r.get("nutrient_nbr")}
        for r in nutrient_rows:
            nutrient_meta.setdefault(int(r["id"]), r["unit_name"].upper())
        categories = {}
        for cat_file in ("food_category.csv", "wweia_food_category.csv"):
            if any(n.endswith("/" + cat_file) for n in z.namelist()):
                for r in rows(z, cat_file):
                    cid = r.get("id") or r.get("wweia_food_category")
                    categories[cid] = r.get("description") or r.get("wweia_food_category_description")

        kept = {}
        for r in rows(z, "food.csv"):
            fdc = fdc_of(r)
            if fdc not in ids:
                continue
            category = categories.get(r["food_category_id"])
            if category in SKIP_CATEGORIES:
                continue
            kept[fdc] = {"fdcId": fdc, "name": r["description"].strip(), "dataType": ds["key"], "category": category,
                         "raw": {}}

        for r in rows(z, "food_nutrient.csv"):
            food = kept.get(fdc_of(r))
            if food is None:
                continue
            nid_text = r["nutrient_id"]
            nid = by_nbr.get(nid_text) if ds["nutrient_ids_are_numbers"] else int(nid_text)
            value = number(r["amount"])
            if nid is None or value is None:
                continue
            food["raw"].setdefault(nid, value)

        for r in rows(z, "food_portion.csv"):
            fdc = fdc_of(r)
            if fdc not in kept:
                continue
            grams = number(r["gram_weight"])
            label = portion_label(ds["key"], r, units)
            if not grams or grams <= 0 or label is None:
                continue
            portions.append((fdc, label[0], label[1], grams))

        for fdc, food in kept.items():
            if fdc in foods:
                sys.exit(f"fdcId {fdc} is in two datasets")
            foods[fdc] = food


def nutrients_of(raw: dict[int, float], meta: dict[int, str]) -> dict[str, float]:
    out: dict[str, float] = {}
    for nid in ENERGY_KCAL_IDS:
        if nid in raw and meta.get(nid) == "KCAL":
            out["ENERGY_KCAL"] = raw[nid]
            break
    else:
        if ENERGY_KJ_ID in raw:
            out["ENERGY_KCAL"] = raw[ENERGY_KJ_ID] / 4.184
    ordered = PREFERRED_FIRST + [n for n in NUTRIENTS if n not in PREFERRED_FIRST]
    for nid in ordered:
        key = NUTRIENTS[nid]
        if key in out or nid not in raw:
            continue
        factor = UNIT_FACTORS.get((meta.get(nid, ""), our_unit(key)))
        if factor is None:
            sys.exit(f"nutrient {nid}: unit {meta.get(nid)} can't convert to {key}")
        out[key] = round(raw[nid] * factor, 6)
    return out


def load_synonyms(foods: dict) -> list[tuple[str, int]]:
    out = []
    seen = set()
    with open(SYNONYMS, encoding="utf-8", newline="") as f:
        for line_no, r in enumerate(csv.DictReader(row for row in f if not row.startswith("#")), start=2):
            alias = r["alias"].strip().lower()
            fdc = int(r["fdc_id"])
            expected = r["usda_name"].strip()
            if alias in seen:
                sys.exit(f"synonyms.csv: '{alias}' twice")
            seen.add(alias)
            food = foods.get(fdc)
            if food is None:
                sys.exit(f"synonyms.csv: '{alias}' → {fdc}, which isn't in the database")
            if food["name"] != expected:
                sys.exit(f"synonyms.csv: '{alias}' → {fdc} is '{food['name']}', not '{expected}'")
            out.append((alias, fdc))
    return sorted(out)


def build(out: Path, downloads: Path) -> None:
    schema = json.loads(SCHEMA.read_text(encoding="utf-8"))["database"]
    entities = {e["tableName"]: e for e in schema["entities"]}
    nutrient_columns = [f["columnName"] for f in entities["food"]["fields"] if f["columnName"].isupper()]

    foods: dict[int, dict] = {}
    portions: list = []
    meta: dict[int, str] = {}
    for ds in DATASETS:
        load_dataset(fetch(downloads, ds), ds, foods, portions, meta)
    synonyms = load_synonyms(foods)

    out.parent.mkdir(parents=True, exist_ok=True)
    tmp = out.with_suffix(".tmp")
    tmp.unlink(missing_ok=True)
    db = sqlite3.connect(tmp)
    db.execute("PRAGMA page_size = 4096")
    for name, entity in entities.items():
        db.execute(entity["createSql"].replace("${TABLE_NAME}", name))
        for index in entity.get("indices") or []:
            db.execute(index["createSql"].replace("${TABLE_NAME}", name))
    # Room's content-sync triggers fill food_fts as foods go in.
    for trigger in entities["food_fts"].get("contentSyncTriggers") or []:
        db.execute(trigger)

    columns = ["fdcId", "name", "dataType", "category"] + nutrient_columns
    sql = f"INSERT INTO food ({', '.join(columns)}) VALUES ({', '.join('?' * len(columns))})"
    missing_energy = 0
    for fdc in sorted(foods):
        food = foods[fdc]
        n = nutrients_of(food["raw"], meta)
        if "ENERGY_KCAL" not in n:
            missing_energy += 1
        db.execute(sql, [food["fdcId"], food["name"], food["dataType"], food["category"]] +
                   [n.get(c) for c in nutrient_columns])

    seen = set()
    portion_rows = []
    for fdc, amount, label, grams in sorted(portions, key=lambda p: (p[0], p[2], p[1], p[3])):
        k = (fdc, amount, label.lower())
        if k in seen:
            continue
        seen.add(k)
        portion_rows.append((len(portion_rows) + 1, fdc, amount, label, round(grams, 3)))
    db.executemany("INSERT INTO portion (id, fdcId, amount, label, grams) VALUES (?, ?, ?, ?, ?)", portion_rows)
    db.executemany("INSERT INTO synonym (alias, fdcId) VALUES (?, ?)", synonyms)

    info = {"release": RELEASE, "source": "USDA FoodData Central (CC0 1.0)"}
    for ds in DATASETS:
        info[f"dataset.{ds['key']}"] = ds["file"]
    db.executemany("INSERT INTO info (key, value) VALUES (?, ?)", sorted(info.items()))

    for q in schema["setupQueries"]:
        db.execute(q)
    db.execute(f"PRAGMA user_version = {schema['version']}")
    # Don't keep the content-sync triggers: the app never writes, and Room doesn't check them.
    for (name,) in db.execute("SELECT name FROM sqlite_master WHERE type = 'trigger'").fetchall():
        db.execute(f"DROP TRIGGER {name}")
    db.execute("INSERT INTO food_fts(food_fts) VALUES ('optimize')")
    db.commit()
    db.execute("VACUUM")
    db.close()
    os.replace(tmp, out)

    by_type = {}
    for f in foods.values():
        by_type[f["dataType"]] = by_type.get(f["dataType"], 0) + 1
    size = out.stat().st_size
    print(f"Wrote {out} ({size / 1e6:.2f} MB): {len(foods)} foods {by_type}, {len(portion_rows)} portions, "
          f"{len(synonyms)} synonyms; {missing_energy} foods without energy")


def main() -> None:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--downloads", type=Path, default=ROOT / "build/fooddb-downloads",
                   help="where the USDA zips are cached (default: build/fooddb-downloads)")
    p.add_argument("--out", type=Path, default=DEFAULT_OUT)
    args = p.parse_args()
    args.downloads.mkdir(parents=True, exist_ok=True)
    build(args.out, args.downloads)


if __name__ == "__main__":
    main()
