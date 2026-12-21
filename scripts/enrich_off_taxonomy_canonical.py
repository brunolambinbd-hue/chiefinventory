"""
Script reproductible d'enrichissement de app/src/main/assets/off_french_taxonomy.json
à partir de la taxonomie officielle Open Food Facts (ingredients.json).

Pour chaque entrée française existante :
- ajoute son identifiant canonique officiel Open Food Facts (`canonicalId`, ex. "en:lasagne"),
- ajoute ses noms canoniques multilingues (`multilingualNames`, langues fr/nl/en/de/es/it)
  dans un champ dédié, sans jamais modifier `synonyms` ni aucun autre champ existant
  (préserve intégralement le dictionnaire OCR français).
"""

import json
import os
import re
import unicodedata
import urllib.request

OFF_INGREDIENTS_TAXONOMY_URL = "https://static.openfoodfacts.org/data/taxonomies/ingredients.json"
PROJECT_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ASSET_PATH = os.path.join(PROJECT_ROOT, "app", "src", "main", "assets", "off_french_taxonomy.json")
TARGET_LANGS = ("fr", "nl", "en", "de", "es", "it")


def normalize_key(text: str) -> str:
    if not text:
        return ""
    s = text.strip().lower().replace("œ", "oe").replace("æ", "ae")
    s = unicodedata.normalize("NFD", s)
    s = "".join(ch for ch in s if unicodedata.category(ch) != "Mn")
    s = re.sub(r"\s+", " ", s).strip()
    return s


def download_official_taxonomy(cache_path: str) -> dict:
    if os.path.exists(cache_path) and os.path.getsize(cache_path) > 100_000:
        print(f"Using cached official OFF taxonomy: {cache_path}")
        with open(cache_path, "r", encoding="utf-8") as f:
            return json.load(f)
    print(f"Downloading {OFF_INGREDIENTS_TAXONOMY_URL} ...")
    req = urllib.request.Request(OFF_INGREDIENTS_TAXONOMY_URL, headers={"User-Agent": "ChefInventory-TaxonomyEnricher/1.0"})
    with urllib.request.urlopen(req, timeout=60) as r:
        raw = r.read()
    os.makedirs(os.path.dirname(cache_path), exist_ok=True)
    with open(cache_path, "wb") as f:
        f.write(raw)
    print(f"Downloaded {len(raw):,} bytes -> {cache_path}")
    return json.loads(raw.decode("utf-8"))


def main():
    cache_path = os.path.join(
        os.path.expanduser("~"),
        ".gemini", "antigravity-cli", "brain", "8bf8339e-6d62-4060-9ac2-bdad90b8d768", "scratch",
        "off_ingredients_official.json"
    )
    official = download_official_taxonomy(cache_path)

    fr_exact_index = {}
    fr_norm_index = {}
    for canonical_id, entry in official.items():
        names = entry.get("name") or {}
        fr_name = (names.get("fr") or "").strip()
        if not fr_name:
            continue
        exact_k = fr_name.lower()
        prev = fr_exact_index.get(exact_k)
        if prev is None or (not prev[0].startswith("en:") and canonical_id.startswith("en:")):
            fr_exact_index[exact_k] = (canonical_id, entry)

        norm_k = normalize_key(fr_name)
        prev_n = fr_norm_index.get(norm_k)
        if prev_n is None or (not prev_n[0].startswith("en:") and canonical_id.startswith("en:")):
            fr_norm_index[norm_k] = (canonical_id, entry)

    with open(ASSET_PATH, "r", encoding="utf-8") as f:
        local_items = json.load(f)

    matched_count = 0
    added_multilingual_total = 0

    for item in local_items:
        clean_name = (item.get("cleanName") or "").strip()
        if not clean_name:
            continue

        hit = fr_exact_index.get(clean_name.lower()) or fr_norm_index.get(normalize_key(clean_name))
        if not hit:
            item["canonicalId"] = None
            item["multilingualNames"] = None
            continue

        canonical_id, off_entry = hit
        matched_count += 1
        item["canonicalId"] = canonical_id

        seen_norm = {normalize_key(clean_name)}
        multilingual = []
        names_map = off_entry.get("name") or {}

        for lang in TARGET_LANGS:
            val = (names_map.get(lang) or "").strip()
            if val and 2 <= len(val) <= 60 and ":" not in val:
                nk = normalize_key(val)
                if nk and nk not in seen_norm:
                    seen_norm.add(nk)
                    multilingual.append(val)

        added_multilingual_total += len(multilingual)
        item["multilingualNames"] = ", ".join(multilingual) if multilingual else None

    with open(ASSET_PATH, "w", encoding="utf-8") as f:
        json.dump(local_items, f, ensure_ascii=False, indent=2)

    size_kb = os.path.getsize(ASSET_PATH) / 1024.0
    print(f"Enriched {matched_count}/{len(local_items)} entries ({matched_count*100.0/len(local_items):.1f}%)")
    print(f"Added {added_multilingual_total:,} multilingual canonical names (synonyms untouched). Asset size: {size_kb:.1f} KB")


if __name__ == "__main__":
    main()
