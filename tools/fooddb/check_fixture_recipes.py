#!/usr/bin/env python3
"""Writes the expected nutrition for the hand-checked fixture recipes (tools/fooddb/fixtures/recipes.py).

Reads energy straight from the raw USDA CSV zips (label energy, else Atwater specific, else general), so the
expected numbers don't depend on the app or on build_fooddb.py. Output:
core/data/src/test/resources/nutrition/fixture_recipes.json, read by FixtureRecipesTest.

    python3 -X utf8 tools/fooddb/check_fixture_recipes.py [--downloads build/fooddb-downloads]
"""
import argparse, csv, io, json, sys, zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(Path(__file__).with_name("fixtures")))
from recipes import RECIPES  # noqa: E402

OUT = ROOT / "core/data/src/test/resources/nutrition/fixture_recipes.json"


def energy(downloads: Path, wanted: set[int]) -> dict[int, float]:
    found: dict[int, dict[str, float]] = {}
    for zp in sorted(downloads.glob("*.zip")):
        with zipfile.ZipFile(zp) as z:
            def rows(name):
                member = next(n for n in z.namelist() if n.endswith("/" + name))
                return csv.DictReader(io.TextIOWrapper(z.open(member), encoding="utf-8"))
            by_nbr = {r["nutrient_nbr"]: r["id"] for r in rows("nutrient.csv")}
            survey = "survey" in zp.name
            for r in rows("food_nutrient.csv"):
                if not r["fdc_id"].isdigit() or int(r["fdc_id"]) not in wanted or not r["amount"]:
                    continue
                nid = by_nbr.get(r["nutrient_id"]) if survey else r["nutrient_id"]
                if nid in ("1008", "2048", "2047"):
                    found.setdefault(int(r["fdc_id"]), {}).setdefault(nid, float(r["amount"]))
    return {f: e.get("1008", e.get("2048", e.get("2047"))) for f, e in found.items()}


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--downloads", type=Path, default=ROOT / "build/fooddb-downloads")
    args = p.parse_args()
    ids = {fdc for _, _, lines in RECIPES for _, fdc, _ in lines if fdc}
    kcal = energy(args.downloads, ids)
    missing = ids - kcal.keys()
    if missing:
        sys.exit(f"no energy for {sorted(missing)}")
    out = []
    for title, servings, lines in RECIPES:
        total = sum(kcal[fdc] * grams / 100 for _, fdc, grams in lines if fdc)
        out.append({
            "title": title,
            "servings": servings,
            "expectedKcalPerServing": round(total / servings, 1),
            "lines": [{"text": t, "fdcId": fdc, "grams": round(g, 2), "kcalPer100g": kcal.get(fdc)} for t, fdc, g in lines],
        })
        print(f"{title:38} {total / servings:7.1f} kcal per serving")
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(out, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"Wrote {OUT}")


if __name__ == "__main__":
    main()
