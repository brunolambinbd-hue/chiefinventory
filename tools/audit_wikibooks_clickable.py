#!/usr/bin/env python3
"""
Audit interactif des ingrédients cliquables sur l'ensemble des 347 recettes Wikibooks.

Architecture (Approche A — 100 % fidèle au code Kotlin de l'application) :
1. Lance le runner Kotlin `WikibooksClickableAuditRunnerTest` via Gradle, qui exécute
   exactement le pipeline d'`EditRecipeActivity` :
   `StarterRecipeSeedLoader` -> `RecipeShoppingBeautifier.parseToRecipeIngredients`
   -> `EditRecipeActivity.formatIngredientForDisplay`
   -> `IngredientParser.findCoreIngredientSpansWithIndex`
   -> `CanonicalIngredientResolver.resolve`
2. Exporte le résultat brut dans `app/build/reports/wikibooks_audit/audit_raw.json`.
3. Analyse automatiquement chaque ligne pour détecter les anomalies métier
   (0 lien inattendu, non résolu canoniquement, composé potentiellement tronqué,
   multi-spans, liens conservés entre parenthèses, qualité de texte).
4. Génère un rapport HTML interactif (`report.html`) avec soulignement fidèle à l'app
   et filtres instantanés, un résumé Markdown (`anomalies_summary.md`), et un mode
   `--diff` pour comparer deux snapshots avant/après modification.

Exemples d'utilisation :
  python tools/audit_wikibooks_clickable.py
  python tools/audit_wikibooks_clickable.py --open
  python tools/audit_wikibooks_clickable.py --no-run --only-anomalies
  python tools/audit_wikibooks_clickable.py --no-run --recipe "Apothermum"
  python tools/audit_wikibooks_clickable.py --no-run --category POSSIBLE_TRUNCATION_AFTER
  python tools/audit_wikibooks_clickable.py --save-baseline build_baseline.json
  python tools/audit_wikibooks_clickable.py --diff build_baseline.json
"""

from __future__ import annotations

import argparse
import collections
import html
import json
import os
import re
import shutil
import subprocess
import sys
import unicodedata
import webbrowser
from pathlib import Path
from typing import Any

# Assure un affichage UTF-8 propre sous Windows PowerShell / cmd
if hasattr(sys.stdout, "reconfigure"):
    try:
        sys.stdout.reconfigure(encoding="utf-8")
        sys.stderr.reconfigure(encoding="utf-8")
    except Exception:
        pass

PROJECT_ROOT = Path(__file__).resolve().parent.parent
DEFAULT_REPORT_DIR = PROJECT_ROOT / "app" / "build" / "reports" / "wikibooks_audit"
DEFAULT_JSON_PATH = DEFAULT_REPORT_DIR / "audit_raw.json"
DEFAULT_HTML_PATH = DEFAULT_REPORT_DIR / "report.html"
DEFAULT_MD_PATH = DEFAULT_REPORT_DIR / "anomalies_summary.md"

RUNNER_CLASS = "com.chefinventory.app.audit.WikibooksClickableAuditRunnerTest"

# Heuristiques d'anomalies (lecture seule — n'affecte jamais le moteur Kotlin)
RE_SUBHEADER = re.compile(r"^(?:pour\s+(?:la|le|les|l['’]|un|une)\b|garniture\b|sauce\b|p[âa]te\b|farce\b|cr[èe]me\b|gla[çc]age\b).*:?\s*$", re.IGNORECASE)
RE_TIME_METADATA = re.compile(
    r"^(?:(?:temps|dur[eé]e)(?:\s+de)?$|(?:temps|dur[eé]e)\s+(?:de\s+)?(?:pr[eé]paration|cuisson|repos|r[eé]alisation)\s*:?|"
    r"(?:pr[eé]paration|cuisson|repos|r[eé]alisation)\s*:|"
    r"(?:attente|marinade|marinage|mac[eé]ration|refroidissement)\s*:\s*\d+(?:\s*[-–àa]\s*\d+)?\s*(?:mn|min|minutes?|h|heures?|j|jours?|nuits?)\b)",
    re.IGNORECASE,
)
RE_ONLY_NUMBER_OR_PUNCT = re.compile(r"^[\d\s/.,;:()\-+¼½¾⅓⅔]+$")
RE_PLAIN_CUILLER = re.compile(r"(?<!\w)cuillers?(?!\w)", re.IGNORECASE)
RE_PLAIN_OEUF = re.compile(r"(?<!\w)oeufs?(?!\w)", re.IGNORECASE)
RE_TRAILING_ELLIPSIS = re.compile(r"(?:\.{2,}|…)\s*$")
RE_ACTION_VERB_LINE = re.compile(
    r"^(?:couper|d[ée]couper|passer|servir|m[ée]langer|ajouter|verser|mettre|cuire|faire)\b",
    re.IGNORECASE,
)
RE_AFTER_DE_WORD = re.compile(
    r"^\s*(?:de\s+la|de\s+l['’]|du|des|de|d['’]|au|aux)\s+([a-zà-öø-ÿœæA-ZÀ-ÖØ-ÞŒÆ][a-zà-öø-ÿœæ'-]{2,})",
    re.IGNORECASE,
)
RE_AFTER_QUALIFIER = re.compile(
    r"^\s+(paill[ée]e?s?|alimentaires?|s[ée]ch[ée]e?s?|secs?|s[èe]ches?|complets?|compl[èe]tes?|"
    r"roux|cristallis[ée]e?s?|g[ée]lifiants?|boulang[èe]res?|fum[ée]e?s?|crus?|crues?|"
    r"en\s+poudre|en\s+grains?|liquoreux|moelleux|jaunes?|blanches?|blancs?|noirs?|noires?|verts?|vertes?|rouges?)\b",
    re.IGNORECASE,
)
RE_BEFORE_COMPOUND_HEAD = re.compile(
    r"(?:^|[\s(])(poudre|farine|f[ée]cule|huile|jus|zeste|extrait|essence|cr[èe]me|sauce|bouillon|vinaigre|"
    r"sirop|liqueur|alcool|gel[ée]e|marmelade|confiture|coulis|pur[ée]e|p[âa]te|mousse|flocons?|graines?|"
    r"fleurs?|feuilles?|baies?|gousses?|filets?|tranches?|hachis|poitrine|bicarbonate|levure|sucre|"
    r"fromage|beurre|lait|pain|vin|pignons?)\s+(?:de\s+la\s+|de\s+l['’]\s*|du\s+|des\s+|de\s+|d['’]\s*|à\s+)?$",
    re.IGNORECASE,
)
RE_POWDER_WORD = re.compile(r"\bpoudres?\b", re.IGNORECASE)
RE_SEED_WORD = re.compile(r"\bgraines?\b", re.IGNORECASE)
RE_SPOON_CAFE_EN_POUDRE = re.compile(
    r"(?:cuill[èe]re?s?|cuiller[ée]e?s?|c\.)\s+[àa]\s+caf[ée]\s+en\s+poudre\b",
    re.IGNORECASE,
)
RE_NON_SUCRE_EN_POUDRE = re.compile(r"\bnon\s+sucr[ée]e?s?\s+en\s+poudre\b", re.IGNORECASE)
RE_PAREN_REDUCED_POWDER = re.compile(r"\([^)]*r[ée]duite?s?\s+en\s+poudre[^)]*\)", re.IGNORECASE)
RE_FARINE_EN_POUDRE = re.compile(r"\bfarine\s+en\s+poudre\b", re.IGNORECASE)
# Taxons bruts qui possèdent un taxon poudre dédié distinct dans OFF (ex. cacao en poudre -> en:cocoa-powder)
POWDER_DEDICATED_CANONICAL_HINTS = {
    "en:cocoa": "en:cocoa-powder",
    "en:cinnamon": "en:cinnamon-powder",
    "en:garlic": "en:garlic-powder",
    "en:onion": "en:onion-powder",
    "en:almond": "en:powdered-almonds",
    "en:vanilla": "en:vanilla-powder",
    "en:milk": "en:milk-powder",
    "en:whole-milk": "en:whole-milk-powder",
}
# Prépositions suivies de mots non alimentaires fréquents (évite les faux positifs de troncature)
NON_FOOD_DE_COMPLEMENTS = {
    "qualite", "preference", "saison", "cuisine", "table", "campagne", "mer", "source",
    "taille", "diametre", "largeur", "longueur", "epaisseur", "haut", "cote", "cotes",
    "poids", "volume", "choix", "gout", "base", "type", "style", "sorte", "bonne", "bon",
    "premier", "premiere", "tres", "env", "environ", "plus", "moins", "tout", "tous",
    "four", "poele", "grill", "barbecue", "feu", "froid", "chaud", "glace", "frais",
    "fleur", "bouquet", "temps", "minutes", "heures",
    "moulin", "pays", "potager", "bouillabaisse",
}
# États de conservation/cuisson qui ne désignent pas un autre produit pour ces taxons précis
BENIGN_QUALIFIER_BY_CANONICAL = {
    "en:colour": {"rouge", "rouges", "vert", "verts", "verte", "vertes", "jaune", "jaunes", "bleu", "bleue", "noir", "blanc"},
    "en:prune": {"seche", "seches", "sechee", "sechees", "sec", "secs"},
    "en:flour": {"en poudre"},
    "en:bread": {"sec", "secs", "seche", "seches"},
    "en:lasagne": {"sec", "secs", "seche", "seches"},
    "en:fennel": {"sec", "secs", "seche", "seches"},
    "fr:fromage-de-hollande": {"sec", "secs", "seche", "seches"},
}
# Noms de tête qui ne signalent pas une troncature avant un ingrédient (ex. "gousses d'ail", "tranches de jambon")
UNIT_LIKE_HEADS = {"gousses", "gousse", "tranches", "tranche", "feuilles", "feuille", "filets", "filet"}

ANOMALY_LABELS = {
    "NO_SPAN_UNEXPECTED": ("Sans lien (inattendu)", "danger"),
    "UNRESOLVED_CANONICAL": ("Non résolu canonique", "danger"),
    "POWDER_SEED_ISSUE": ("Poudres & Graines (à vérifier)", "warning"),
    "POSSIBLE_TRUNCATION_AFTER": ("Tronqué possible (après)", "warning"),
    "POSSIBLE_TRUNCATION_BEFORE": ("Tronqué possible (avant)", "warning"),
    "POWDER_OR_SEED": ("Poudres & Graines (toutes)", "info"),
    "MULTI_SPAN": ("Multi-spans", "info"),
    "PAREN_SPAN": ("Lien dans parenthèses", "purple"),
    "TEXT_QUALITY": ("Qualité texte", "warning"),
    "NO_SPAN_EXCLUDED": ("Exclu volontaire (OK)", "muted"),
}

ACTIONABLE_ANOMALIES = {
    "NO_SPAN_UNEXPECTED",
    "UNRESOLVED_CANONICAL",
    "POWDER_SEED_ISSUE",
    "POSSIBLE_TRUNCATION_AFTER",
    "POSSIBLE_TRUNCATION_BEFORE",
    "TEXT_QUALITY",
}


def strip_accents(text: str) -> str:
    nfd = unicodedata.normalize("NFD", text)
    return "".join(ch for ch in nfd if unicodedata.category(ch) != "Mn").lower().strip()


def run_kotlin_audit(output_json: Path) -> None:
    """Lance le runner Kotlin via Gradle pour générer le JSON d'audit."""
    gradlew = PROJECT_ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")
    if not gradlew.exists():
        raise FileNotFoundError(f"Wrapper Gradle introuvable : {gradlew}")

    output_json.parent.mkdir(parents=True, exist_ok=True)
    cmd = [
        str(gradlew),
        ":app:testDebugUnitTest",
        "--tests",
        RUNNER_CLASS,
        f"-PwikibooksAuditOutput={output_json.resolve()}",
    ]
    print(f"▶ Exécution du runner Kotlin via Gradle...\n  {' '.join(cmd)}")
    proc = subprocess.run(cmd, cwd=str(PROJECT_ROOT))
    if proc.returncode != 0:
        sys.exit(f"❌ Échec Gradle (code {proc.returncode}). Vérifiez la compilation ou les logs ci-dessus.")
    if not output_json.exists():
        sys.exit(f"❌ Le fichier JSON attendu n'a pas été généré : {output_json}")
    print(f"✅ Export Kotlin terminé : {output_json}")


def analyze_audit_data(data: dict[str, Any]) -> dict[str, Any]:
    """Enrichit chaque ligne d'ingrédient avec ses drapeaux d'anomalies et calcule les stats."""
    meta = data.get("metadata", {})
    raw_exclusions = meta.get("nonIngredientExclusions", [])
    exclusions_norm = [strip_accents(x) for x in raw_exclusions if x and x.strip()]

    counts: collections.Counter[str] = collections.Counter()
    recipes_out = []
    total_lines = 0
    total_spans = 0
    actionable_lines = 0

    for recipe in data.get("recipes", []):
        lines_out = []
        recipe_anomalies: set[str] = set()

        for line in recipe.get("lines", []):
            total_lines += 1
            display = line.get("displayLine", "")
            raw_line = line.get("rawSeedLine", "")
            spans = line.get("spans", [])
            total_spans += len(spans)

            flags: list[str] = []
            notes: list[str] = []
            display_norm = strip_accents(display)

            # 1. Aucun span cliquable
            if not spans:
                is_excluded = any(
                    re.search(rf"(?<!\w){re.escape(ex)}(?!\w)", display_norm)
                    for ex in exclusions_norm
                )
                is_subheader = bool(line.get("isSubHeader")) or bool(RE_SUBHEADER.match(display.strip()))
                is_time_meta = bool(RE_TIME_METADATA.search(display.strip()))
                is_action_line = bool(RE_ACTION_VERB_LINE.match(display.strip()))
                if is_excluded or is_subheader or is_time_meta or is_action_line:
                    flags.append("NO_SPAN_EXCLUDED")
                    notes.append("Sous-titre, durée, instruction ou exclusion non-ingrédient connue")
                else:
                    flags.append("NO_SPAN_UNEXPECTED")
                    if RE_ONLY_NUMBER_OR_PUNCT.match(display.strip()):
                        notes.append("Ligne orpheline/numérique sans ingrédient")
                    else:
                        notes.append("Aucun lien cliquable détecté")

            # 2. Spans non résolus canoniquement / parenthèses / troncatures
            unresolved_texts = []
            paren_texts = []
            for sp in spans:
                sp_text = sp.get("text", "")
                start = int(sp.get("start", 0))
                end = int(sp.get("end", 0))
                if not sp.get("canonicalId"):
                    unresolved_texts.append(sp_text)
                if sp.get("inParentheses"):
                    paren_texts.append(sp_text)

                # Vérifie texte juste après le span (s'il n'y a pas un autre span collé juste après)
                after = display[end:]
                has_next_span_soon = any(
                    other is not sp and 0 <= int(other.get("start", 0)) - end <= 6
                    for other in spans
                )
                if after and not has_next_span_soon:
                    m_de = RE_AFTER_DE_WORD.match(after)
                    if m_de:
                        next_word = strip_accents(m_de.group(1))
                        if next_word not in NON_FOOD_DE_COMPLEMENTS and not after.lstrip().startswith("("):
                            if "POSSIBLE_TRUNCATION_AFTER" not in flags:
                                flags.append("POSSIBLE_TRUNCATION_AFTER")
                            notes.append(f"'{sp_text}' suivi de '{m_de.group(0).strip()}'")
                    else:
                        m_qual = RE_AFTER_QUALIFIER.match(after)
                        if m_qual:
                            qual_norm = strip_accents(m_qual.group(1))
                            cid = sp.get("canonicalId")
                            tail_after_qual = after[m_qual.end():].lstrip()
                            is_choice_modifier = (
                                qual_norm in {"cru", "crue", "crus", "crues", "fume", "fumee", "fumes", "fumees"}
                                and (tail_after_qual.startswith(",") or tail_after_qual.lower().startswith("ou "))
                            )
                            is_benign_for_cid = cid in BENIGN_QUALIFIER_BY_CANONICAL and qual_norm in BENIGN_QUALIFIER_BY_CANONICAL[cid]
                            if not is_choice_modifier and not is_benign_for_cid:
                                if "POSSIBLE_TRUNCATION_AFTER" not in flags:
                                    flags.append("POSSIBLE_TRUNCATION_AFTER")
                                notes.append(f"'{sp_text}' suivi du qualificatif '{m_qual.group(1)}'")

                # Vérifie mot-clé culinaire immédiatement avant le span (non inclus dans le span)
                before = display[:start]
                has_prev_span_soon = any(
                    other is not sp and 0 <= start - int(other.get("end", 0)) <= 6
                    for other in spans
                )
                if before and not has_prev_span_soon:
                    m_before = RE_BEFORE_COMPOUND_HEAD.search(before)
                    if m_before:
                        head = strip_accents(m_before.group(1))
                        if head not in UNIT_LIKE_HEADS:
                            if "POSSIBLE_TRUNCATION_BEFORE" not in flags:
                                flags.append("POSSIBLE_TRUNCATION_BEFORE")
                            notes.append(f"'{m_before.group(0).strip()}' avant '{sp_text}'")

            if unresolved_texts:
                flags.append("UNRESOLVED_CANONICAL")
                notes.append("Sans canonicalId : " + ", ".join(unresolved_texts))
            if len(spans) >= 2:
                flags.append("MULTI_SPAN")
                notes.append(f"{len(spans)} liens : " + " | ".join(s.get("text", "") for s in spans))
            if paren_texts:
                flags.append("PAREN_SPAN")
                notes.append("Dans parenthèses : " + ", ".join(paren_texts))

            # 2bis. Audit dédié Poudres & Graines
            has_powder = bool(RE_POWDER_WORD.search(display))
            has_seed = bool(RE_SEED_WORD.search(display))
            if (has_powder or has_seed) and "NO_SPAN_EXCLUDED" not in flags:
                flags.append("POWDER_OR_SEED")
                ps_notes: list[str] = []
                span_texts_norm = [strip_accents(s.get("text", "")) for s in spans]
                span_cids = [s.get("canonicalId") for s in spans]

                if has_powder:
                    if RE_SPOON_CAFE_EN_POUDRE.search(display) and "en:coffee-powder" in span_cids:
                        ps_notes.append("Faux positif unité 'cuillère à café en poudre' -> en:coffee-powder")
                    if RE_NON_SUCRE_EN_POUDRE.search(display) and "en:sugar" in span_cids:
                        ps_notes.append("Faux positif 'non sucré en poudre' -> en:sugar")
                    cleaned_for_powder = RE_PAREN_REDUCED_POWDER.sub("", display)
                    cleaned_for_powder = RE_SPOON_CAFE_EN_POUDRE.sub("", cleaned_for_powder)
                    cleaned_for_powder = RE_FARINE_EN_POUDRE.sub("", cleaned_for_powder)
                    powder_in_line = len(RE_POWDER_WORD.findall(cleaned_for_powder))
                    powder_in_spans = sum(len(RE_POWDER_WORD.findall(t)) for t in span_texts_norm)
                    if powder_in_spans < powder_in_line:
                        ps_notes.append("Mention 'poudre' non capturée par un lien")
                    for s, t_norm in zip(spans, span_texts_norm):
                        cid = s.get("canonicalId")
                        if t_norm in {"poudre", "poudres"}:
                            ps_notes.append(f"Lien poudre trop générique : '{s.get('text')}' ({cid or 'NULL'})")
                        elif RE_POWDER_WORD.search(t_norm) and cid in POWDER_DEDICATED_CANONICAL_HINTS:
                            ps_notes.append(
                                f"'{s.get('text')}' résout vers '{cid}' au lieu du taxon poudre '{POWDER_DEDICATED_CANONICAL_HINTS[cid]}'"
                            )

                if has_seed:
                    if not any(RE_SEED_WORD.search(t) for t in span_texts_norm):
                        ps_notes.append("Mention 'graine(s)' absente des liens détectés")
                    for s, t_norm in zip(spans, span_texts_norm):
                        cid = s.get("canonicalId")
                        if cid == "en:seed" or t_norm in {"graine", "graines"}:
                            ps_notes.append(f"Lien graine trop générique : '{s.get('text')}' ({cid or 'NULL'})")

                if ps_notes:
                    flags.append("POWDER_SEED_ISSUE")
                    notes.extend(ps_notes)

            # 3. Qualité texte résiduelle
            tq_notes = []
            if RE_PLAIN_CUILLER.search(display):
                tq_notes.append("'cuiller' résiduel")
            if RE_PLAIN_OEUF.search(display):
                tq_notes.append("'oeuf' sans ligature")
            if RE_TRAILING_ELLIPSIS.search(display):
                tq_notes.append("'...' en fin de ligne")
            if RE_ONLY_NUMBER_OR_PUNCT.match(display.strip()):
                tq_notes.append("ligne purement numérique")
            if tq_notes:
                flags.append("TEXT_QUALITY")
                notes.append("Qualité texte : " + ", ".join(tq_notes))

            is_actionable = any(f in ACTIONABLE_ANOMALIES for f in flags)
            if is_actionable:
                actionable_lines += 1
            for f in flags:
                counts[f] += 1
                recipe_anomalies.add(f)

            enriched = dict(line)
            enriched["flags"] = flags
            enriched["notes"] = notes
            enriched["isActionable"] = is_actionable
            enriched["rawSeedLine"] = raw_line
            lines_out.append(enriched)

        recipe_copy = dict(recipe)
        recipe_copy["lines"] = lines_out
        recipe_copy["flags"] = sorted(recipe_anomalies)
        recipe_copy["hasActionable"] = any(l["isActionable"] for l in lines_out)
        recipes_out.append(recipe_copy)

    return {
        "metadata": meta,
        "stats": {
            "recipeCount": len(recipes_out),
            "totalLines": total_lines,
            "totalSpans": total_spans,
            "actionableLines": actionable_lines,
            "flagCounts": dict(counts),
        },
        "recipes": recipes_out,
    }


def render_highlighted_html(display_line: str, spans: list[dict[str, Any]]) -> str:
    """Construit le HTML d'une ligne d'ingrédient avec spans soulignés en bleu comme dans EditRecipeActivity."""
    if not spans:
        return html.escape(display_line)

    ordered = sorted(spans, key=lambda s: (int(s.get("start", 0)), int(s.get("end", 0))))
    parts: list[str] = []
    cursor = 0
    for sp in ordered:
        start = max(cursor, min(int(sp.get("start", 0)), len(display_line)))
        end = max(start, min(int(sp.get("end", 0)), len(display_line)))
        if start > cursor:
            parts.append(html.escape(display_line[cursor:start]))
        seg = display_line[start:end]
        cid = sp.get("canonicalId")
        cname = sp.get("canonicalCleanName")
        ccat = sp.get("canonicalCategory")
        if cid:
            tip = f"{cid} — {cname or '?'} ({ccat or 'Sans catégorie'})"
            cls = "ing-span resolved"
        else:
            tip = "NON RÉSOLU dans CanonicalIngredientResolver"
            cls = "ing-span unresolved"
        if sp.get("inParentheses"):
            cls += " in-paren"
        parts.append(f'<span class="{cls}" title="{html.escape(tip, quote=True)}">{html.escape(seg)}</span>')
        cursor = end
    if cursor < len(display_line):
        parts.append(html.escape(display_line[cursor:]))
    return "".join(parts)


def write_html_report(analyzed: dict[str, Any], out_html: Path) -> None:
    """Génère un rapport HTML autonome et interactif filtrable en 1 clic."""
    meta = analyzed["metadata"]
    stats = analyzed["stats"]
    flag_counts = stats["flagCounts"]

    recipe_blocks: list[str] = []
    for rec in analyzed["recipes"]:
        rec_title = rec.get("title", "")
        rec_cat = rec.get("category", "")
        rec_origin = rec.get("cuisineOrigin") or ""
        rec_url = rec.get("sourceUrl") or ""
        rec_flags = " ".join(rec["flags"])
        rec_actionable = "1" if rec["hasActionable"] else "0"

        line_rows: list[str] = []
        for ln in rec["lines"]:
            display = ln.get("displayLine", "")
            raw_line = ln.get("rawSeedLine", "")
            spans = ln.get("spans", [])
            flags = ln.get("flags", [])
            notes = ln.get("notes", [])
            highlighted = render_highlighted_html(display, spans)

            badges = "".join(
                f'<span class="badge badge-{ANOMALY_LABELS[f][1]}">{html.escape(ANOMALY_LABELS[f][0])}</span>'
                for f in flags
                if f in ANOMALY_LABELS
            )
            span_summary = " ".join(
                f'<code class="tag-pill {"ok" if s.get("canonicalId") else "err"}">'
                f'{html.escape(s.get("text", ""))} → {html.escape(str(s.get("canonicalId") or "NULL"))}'
                f"</code>"
                for s in spans
            )
            raw_diff_html = ""
            if raw_line and raw_line.strip() != display.strip():
                raw_diff_html = f'<div class="raw-line">Brut seed : {html.escape(raw_line)}</div>'
            notes_html = ""
            if notes:
                notes_html = f'<div class="notes">{" • ".join(html.escape(n) for n in notes)}</div>'

            search_blob = strip_accents(
                f"{rec_title} {display} {raw_line} "
                + " ".join(str(s.get("canonicalId") or "") for s in spans)
            )
            row_cls = "ing-row actionable" if ln["isActionable"] else "ing-row"
            line_rows.append(
                f'<tr class="{row_cls}" data-flags="{html.escape(" ".join(flags))}" '
                f'data-actionable="{"1" if ln["isActionable"] else "0"}" '
                f'data-search="{html.escape(search_blob, quote=True)}">'
                f'<td class="col-line"><div class="display-line">{highlighted}</div>{raw_diff_html}{notes_html}</td>'
                f'<td class="col-spans">{span_summary or "<span class=muted>—</span>"}</td>'
                f'<td class="col-flags">{badges or "<span class=badge-ok>OK</span>"}</td>'
                f"</tr>"
            )

        url_link = (
            f' <a class="wiki-link" href="{html.escape(rec_url, quote=True)}" target="_blank" rel="noopener">Wikibooks ↗</a>'
            if rec_url
            else ""
        )
        recipe_blocks.append(
            f'<section class="recipe-card" data-flags="{html.escape(rec_flags)}" '
            f'data-actionable="{rec_actionable}" '
            f'data-title="{html.escape(strip_accents(rec_title), quote=True)}">'
            f'<header class="recipe-header">'
            f'<div><span class="recipe-idx">#{rec["index"] + 1}</span> '
            f'<strong>{html.escape(rec_title)}</strong> '
            f'<span class="meta-pill">{html.escape(rec_cat)}</span> '
            f'<span class="meta-pill">{html.escape(rec_origin)}</span>{url_link}</div>'
            f'<div class="recipe-count">{len(rec["lines"])} lignes</div>'
            f"</header>"
            f'<table class="ing-table"><tbody>{"".join(line_rows)}</tbody></table>'
            f"</section>"
        )

    filter_buttons = [
        ("ALL", f'Tout ({stats["totalLines"]})'),
        ("ACTIONABLE", f'Anomalies actionnables ({stats["actionableLines"]})'),
    ]
    for code, (label, _) in ANOMALY_LABELS.items():
        filter_buttons.append((code, f"{label} ({flag_counts.get(code, 0)})"))

    buttons_html = "\n".join(
        f'<button class="filter-btn{" active" if code == "ACTIONABLE" else ""}" data-filter="{code}">{html.escape(lbl)}</button>'
        for code, lbl in filter_buttons
    )

    page = f"""<!DOCTYPE html>
<html lang="fr">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>Audit Wikibooks — Ingrédients cliquables ({stats["recipeCount"]} recettes)</title>
<style>
  :root {{
    --bg: #0f172a; --card: #1e293b; --border: #334155; --text: #e2e8f0; --muted: #94a3b8;
    --primary: #38bdf8; --danger: #f87171; --warning: #fbbf24; --info: #60a5fa;
    --purple: #c084fc; --ok: #4ade80;
  }}
  * {{ box-sizing: border-box; }}
  body {{ margin: 0; font-family: system-ui, -apple-system, Segoe UI, Roboto, sans-serif; background: var(--bg); color: var(--text); }}
  .topbar {{ position: sticky; top: 0; z-index: 10; background: #0b1220ee; backdrop-filter: blur(8px); border-bottom: 1px solid var(--border); padding: 14px 20px; }}
  h1 {{ margin: 0 0 6px; font-size: 1.25rem; }}
  .subtitle {{ color: var(--muted); font-size: 0.85rem; margin-bottom: 12px; }}
  .kpis {{ display: flex; flex-wrap: wrap; gap: 10px; margin-bottom: 12px; }}
  .kpi {{ background: var(--card); border: 1px solid var(--border); border-radius: 8px; padding: 8px 12px; font-size: 0.85rem; }}
  .kpi strong {{ font-size: 1.05rem; color: var(--primary); }}
  .controls {{ display: flex; flex-wrap: wrap; gap: 8px; align-items: center; margin-bottom: 10px; }}
  input[type=search] {{ background: var(--card); border: 1px solid var(--border); color: var(--text); border-radius: 8px; padding: 8px 12px; min-width: 280px; font-size: 0.9rem; }}
  .filter-bar {{ display: flex; flex-wrap: wrap; gap: 6px; }}
  .filter-btn {{ background: var(--card); color: var(--text); border: 1px solid var(--border); border-radius: 999px; padding: 5px 12px; font-size: 0.8rem; cursor: pointer; }}
  .filter-btn.active {{ background: var(--primary); color: #0f172a; border-color: var(--primary); font-weight: 600; }}
  main {{ max-width: 1400px; margin: 16px auto; padding: 0 16px 40px; }}
  .status-line {{ color: var(--muted); font-size: 0.85rem; margin-bottom: 12px; }}
  .recipe-card {{ background: var(--card); border: 1px solid var(--border); border-radius: 10px; margin-bottom: 14px; overflow: hidden; }}
  .recipe-header {{ display: flex; justify-content: space-between; align-items: center; padding: 10px 14px; background: #162032; border-bottom: 1px solid var(--border); gap: 8px; }}
  .recipe-idx {{ color: var(--muted); font-size: 0.8rem; margin-right: 4px; }}
  .meta-pill {{ background: #0f172a; color: var(--muted); border: 1px solid var(--border); border-radius: 6px; padding: 2px 7px; font-size: 0.75rem; margin-left: 4px; }}
  .wiki-link {{ color: var(--primary); font-size: 0.78rem; margin-left: 8px; text-decoration: none; }}
  .recipe-count {{ color: var(--muted); font-size: 0.8rem; white-space: nowrap; }}
  .ing-table {{ width: 100%; border-collapse: collapse; font-size: 0.9rem; }}
  .ing-row td {{ padding: 8px 14px; border-top: 1px solid #263449; vertical-align: top; }}
  .ing-row.actionable {{ background: rgba(251, 191, 36, 0.05); }}
  .col-line {{ width: 46%; }}
  .col-spans {{ width: 32%; }}
  .col-flags {{ width: 22%; text-align: right; }}
  .ing-span {{ color: var(--primary); text-decoration: underline; text-underline-offset: 3px; font-weight: 500; cursor: help; }}
  .ing-span.unresolved {{ color: var(--danger); text-decoration-style: wavy; }}
  .ing-span.in-paren {{ color: var(--purple); }}
  .raw-line {{ font-size: 0.76rem; color: var(--muted); margin-top: 2px; }}
  .notes {{ font-size: 0.78rem; color: var(--warning); margin-top: 3px; }}
  .tag-pill {{ display: inline-block; font-size: 0.74rem; padding: 2px 6px; border-radius: 5px; margin: 1px 3px 1px 0; background: #0f172a; border: 1px solid var(--border); }}
  .tag-pill.ok {{ color: #93c5fd; }}
  .tag-pill.err {{ color: var(--danger); border-color: var(--danger); }}
  .badge {{ display: inline-block; font-size: 0.72rem; font-weight: 600; padding: 2px 8px; border-radius: 999px; margin: 1px 0 1px 4px; }}
  .badge-danger {{ background: rgba(248,113,113,0.18); color: var(--danger); }}
  .badge-warning {{ background: rgba(251,191,36,0.18); color: var(--warning); }}
  .badge-info {{ background: rgba(96,165,250,0.18); color: var(--info); }}
  .badge-purple {{ background: rgba(192,132,252,0.18); color: var(--purple); }}
  .badge-muted {{ background: rgba(148,163,184,0.18); color: var(--muted); }}
  .badge-ok {{ color: var(--ok); font-size: 0.75rem; font-weight: 600; }}
  .muted {{ color: var(--muted); }}
  .hidden {{ display: none !important; }}
</style>
</head>
<body>
<div class="topbar">
  <h1>Audit Wikibooks — Ingrédients cliquables ChefInventory</h1>
  <div class="subtitle">
    Généré le {html.escape(str(meta.get("generatedAt", "")))} •
    Seed : <code>{html.escape(str(meta.get("seedFile", "")))}</code> •
    Taxonomie : {meta.get("taxonomyCount", 0)} taxons ({meta.get("taxonomyCleanNamesCount", 0)} noms/synonymes) •
    Overlay v{meta.get("overlayVersion", "?")} (seed v{meta.get("taxonomySeedVersion", "?")})
  </div>
  <div class="kpis">
    <div class="kpi">Recettes : <strong>{stats["recipeCount"]}</strong></div>
    <div class="kpi">Lignes affichées : <strong>{stats["totalLines"]}</strong></div>
    <div class="kpi">Liens cliquables : <strong>{stats["totalSpans"]}</strong></div>
    <div class="kpi">Anomalies actionnables : <strong style="color:var(--warning)">{stats["actionableLines"]}</strong></div>
    <div class="kpi">Sans lien inattendu : <strong style="color:var(--danger)">{flag_counts.get("NO_SPAN_UNEXPECTED", 0)}</strong></div>
    <div class="kpi">Non résolus : <strong style="color:var(--danger)">{flag_counts.get("UNRESOLVED_CANONICAL", 0)}</strong></div>
  </div>
  <div class="controls">
    <input type="search" id="searchBox" placeholder="Rechercher recette, ingrédient ou canonicalId (ex: vin, sucre, en:egg)...">
    <label style="font-size:0.82rem;color:var(--muted);cursor:pointer;">
      <input type="checkbox" id="showWholeRecipe"> Afficher toute la recette quand une ligne correspond
    </label>
  </div>
  <div class="filter-bar">
    {buttons_html}
  </div>
</div>
<main>
  <div class="status-line" id="statusLine"></div>
  {"".join(recipe_blocks)}
</main>
<script>
  let activeFilter = "ACTIONABLE";
  const searchBox = document.getElementById("searchBox");
  const showWholeRecipe = document.getElementById("showWholeRecipe");
  const statusLine = document.getElementById("statusLine");
  const cards = Array.from(document.querySelectorAll(".recipe-card"));
  const buttons = Array.from(document.querySelectorAll(".filter-btn"));

  function norm(s) {{
    return (s || "").normalize("NFD").replace(/[\\u0300-\\u036f]/g, "").toLowerCase().trim();
  }}

  function applyFilters() {{
    const q = norm(searchBox.value);
    const whole = showWholeRecipe.checked;
    let visibleRecipes = 0;
    let visibleLines = 0;

    for (const card of cards) {{
      const rows = Array.from(card.querySelectorAll(".ing-row"));
      const titleMatch = q && card.dataset.title.includes(q);
      let matchedRows = 0;

      for (const row of rows) {{
        const flags = (row.dataset.flags || "").split(" ").filter(Boolean);
        const filterOk =
          activeFilter === "ALL" ||
          (activeFilter === "ACTIONABLE" && row.dataset.actionable === "1") ||
          flags.includes(activeFilter);
        const searchOk = !q || titleMatch || row.dataset.search.includes(q);
        const show = filterOk && searchOk;
        row.dataset.matched = show ? "1" : "0";
        if (show) matchedRows++;
      }}

      if (matchedRows > 0) {{
        card.classList.remove("hidden");
        visibleRecipes++;
        for (const row of rows) {{
          const showRow = whole || row.dataset.matched === "1";
          row.classList.toggle("hidden", !showRow);
          if (showRow) visibleLines++;
        }}
      }} else {{
        card.classList.add("hidden");
      }}
    }}
    statusLine.textContent = `Affichage : ${{visibleLines}} ligne(s) dans ${{visibleRecipes}} recette(s) (filtre : ${{activeFilter}})`;
  }}

  for (const btn of buttons) {{
    btn.addEventListener("click", () => {{
      buttons.forEach(b => b.classList.remove("active"));
      btn.classList.add("active");
      activeFilter = btn.dataset.filter;
      applyFilters();
    }});
  }}
  searchBox.addEventListener("input", applyFilters);
  showWholeRecipe.addEventListener("change", applyFilters);
  applyFilters();
</script>
</body>
</html>
"""
    out_html.parent.mkdir(parents=True, exist_ok=True)
    out_html.write_text(page, encoding="utf-8")


def write_markdown_summary(analyzed: dict[str, Any], out_md: Path) -> None:
    """Écrit un résumé Markdown synthétique des anomalies actionnables par catégorie."""
    stats = analyzed["stats"]
    flag_counts = stats["flagCounts"]
    lines = [
        "# Audit Wikibooks — Synthèse des anomalies d'ingrédients cliquables",
        "",
        f"- **Recettes analysées** : {stats['recipeCount']}",
        f"- **Lignes affichées** : {stats['totalLines']}",
        f"- **Liens cliquables générés** : {stats['totalSpans']}",
        f"- **Lignes avec anomalie actionnable** : {stats['actionableLines']}",
        "",
        "## Compteurs par catégorie",
        "",
        "| Catégorie | Libellé | Nombre de lignes |",
        "|---|---|---:|",
    ]
    for code, (label, _) in ANOMALY_LABELS.items():
        lines.append(f"| `{code}` | {label} | {flag_counts.get(code, 0)} |")

    for code in [
        "NO_SPAN_UNEXPECTED",
        "UNRESOLVED_CANONICAL",
        "POWDER_SEED_ISSUE",
        "POSSIBLE_TRUNCATION_AFTER",
        "POSSIBLE_TRUNCATION_BEFORE",
        "TEXT_QUALITY",
    ]:
        label = ANOMALY_LABELS[code][0]
        matches = []
        for rec in analyzed["recipes"]:
            for ln in rec["lines"]:
                if code in ln["flags"]:
                    spans_str = ", ".join(
                        f"`{s['text']}` ({s.get('canonicalId') or 'NULL'})" for s in ln["spans"]
                    ) or "*(aucun)*"
                    matches.append((rec["title"], ln["displayLine"], spans_str, " ; ".join(ln["notes"])))
        lines.extend(["", f"## {label} (`{code}` — {len(matches)} lignes)", ""])
        if not matches:
            lines.append("_Aucune ligne._")
            continue
        lines.append("| Recette | Ligne affichée | Liens détectés | Détail |")
        lines.append("|---|---|---|---|")
        for title, disp, spans_str, note in matches:
            lines.append(
                f"| {title.replace('|', '/')} | {disp.replace('|', '/')} | {spans_str.replace('|', '/')} | {note.replace('|', '/')} |"
            )

    # Synthèse dédiée des mappings Poudres & Graines (toutes les lignes)
    powder_lines = 0
    seed_lines = 0
    mapping_counts: collections.Counter[tuple[str, str, str]] = collections.Counter()
    for rec in analyzed["recipes"]:
        for ln in rec["lines"]:
            if "POWDER_OR_SEED" not in ln["flags"]:
                continue
            disp = ln["displayLine"]
            kind = "Graine" if RE_SEED_WORD.search(disp) else "Poudre"
            if RE_POWDER_WORD.search(disp):
                powder_lines += 1
            if RE_SEED_WORD.search(disp):
                seed_lines += 1
            for s in ln["spans"]:
                mapping_counts[(kind, s.get("text", "").lower(), str(s.get("canonicalId") or "NULL"))] += 1

    lines.extend([
        "",
        f"## Synthèse complète Poudres & Graines ({powder_lines} poudres, {seed_lines} graines)",
        "",
        "| Type | Lien détecté | canonicalId | Occurrences |",
        "|---|---|---|---:|",
    ])
    for (kind, txt, cid), cnt in sorted(mapping_counts.items(), key=lambda kv: (kv[0][0], -kv[1], kv[0][1])):
        lines.append(f"| {kind} | `{txt.replace('|', '/')}` | `{cid}` | {cnt} |")

    out_md.parent.mkdir(parents=True, exist_ok=True)
    out_md.write_text("\n".join(lines) + "\n", encoding="utf-8")


def print_diff(old_path: Path, new_data: dict[str, Any]) -> None:
    """Compare les liens cliquables entre un snapshot JSON précédent et l'audit courant."""
    if not old_path.exists():
        sys.exit(f"❌ Fichier baseline introuvable pour --diff : {old_path}")
    old_data = json.loads(old_path.read_text(encoding="utf-8"))

    def index_by_recipe(payload: dict[str, Any]) -> dict[str, list[tuple[str, tuple[tuple[str, str | None], ...]]]]:
        idx: dict[str, list[tuple[str, tuple[tuple[str, str | None], ...]]]] = {}
        for rec in payload.get("recipes", []):
            entries = []
            for ln in rec.get("lines", []):
                sp_sig = tuple((s.get("text", ""), s.get("canonicalId")) for s in ln.get("spans", []))
                entries.append((ln.get("displayLine", ""), sp_sig))
            idx[rec.get("title", "")] = entries
        return idx

    old_idx = index_by_recipe(old_data)
    new_idx = index_by_recipe(new_data)

    changed_recipes = 0
    changed_lines = 0
    print(f"\n================ DIFF vs {old_path} ================")
    for title in sorted(set(old_idx) | set(new_idx)):
        old_lines = old_idx.get(title, [])
        new_lines = new_idx.get(title, [])
        if old_lines == new_lines:
            continue
        changed_recipes += 1
        print(f"\n📌 {title}")
        max_len = max(len(old_lines), len(new_lines))
        for i in range(max_len):
            o = old_lines[i] if i < len(old_lines) else None
            n = new_lines[i] if i < len(new_lines) else None
            if o != n:
                changed_lines += 1
                if o is not None:
                    print(f"  - AVANT : {o[0]}  ==>  {list(o[1])}")
                if n is not None:
                    print(f"  + APRÈS : {n[0]}  ==>  {list(n[1])}")
    print(f"\nTotal diff : {changed_lines} ligne(s) modifiée(s) dans {changed_recipes} recette(s).")


def print_console_report(analyzed: dict[str, Any], args: argparse.Namespace) -> None:
    stats = analyzed["stats"]
    fc = stats["flagCounts"]
    print("\n================ BILAN AUDIT WIKIBOOKS ================")
    print(f"Recettes analysées        : {stats['recipeCount']}")
    print(f"Lignes affichées          : {stats['totalLines']}")
    print(f"Liens cliquables générés  : {stats['totalSpans']}")
    print(f"Anomalies actionnables    : {stats['actionableLines']}")
    for code, (label, _) in ANOMALY_LABELS.items():
        print(f"  - {label:<26} ({code}): {fc.get(code, 0)}")

    recipe_q = strip_accents(args.recipe) if args.recipe else ""
    search_q = strip_accents(args.search) if args.search else ""
    cat_filter = args.category.upper() if args.category else ""

    if not (recipe_q or search_q or cat_filter or args.only_anomalies):
        return

    print("\n================ RÉSULTATS FILTRÉS ================")
    shown = 0
    for rec in analyzed["recipes"]:
        if recipe_q and recipe_q not in strip_accents(rec["title"]):
            continue
        matched_lines = []
        for ln in rec["lines"]:
            if args.only_anomalies and not ln["isActionable"]:
                continue
            if cat_filter and cat_filter not in ln["flags"]:
                continue
            if search_q:
                hay = strip_accents(
                    ln["displayLine"] + " " + " ".join(str(s.get("canonicalId") or "") for s in ln["spans"])
                )
                if search_q not in hay:
                    continue
            matched_lines.append(ln)
        if not matched_lines:
            continue
        print(f"\n📖 {rec['title']} ({rec['category']})")
        for ln in matched_lines:
            spans_txt = ", ".join(f"[{s['text']} -> {s.get('canonicalId') or 'NULL'}]" for s in ln["spans"]) or "[AUCUN]"
            flags_txt = f" ({', '.join(ln['flags'])})" if ln["flags"] else ""
            print(f"  • {ln['displayLine']}  ==>  {spans_txt}{flags_txt}")
            shown += 1
            if args.limit and shown >= args.limit:
                print(f"\n... tronqué à --limit {args.limit}")
                return
    print(f"\nTotal affiché : {shown} ligne(s).")


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="Audit complet des ingrédients cliquables des 347 recettes Wikibooks (via le vrai moteur Kotlin)."
    )
    parser.add_argument("--no-run", action="store_true", help="Ne relance pas Gradle ; ré-analyse le dernier audit_raw.json.")
    parser.add_argument("--json", type=Path, default=DEFAULT_JSON_PATH, help="Chemin du fichier JSON brut produit par Kotlin.")
    parser.add_argument("--html", type=Path, default=DEFAULT_HTML_PATH, help="Chemin du rapport HTML interactif généré.")
    parser.add_argument("--md", type=Path, default=DEFAULT_MD_PATH, help="Chemin du résumé Markdown généré.")
    parser.add_argument("--open", action="store_true", help="Ouvre automatiquement le rapport HTML dans le navigateur.")
    parser.add_argument("--save-baseline", type=Path, help="Copie audit_raw.json vers ce fichier pour futurs --diff.")
    parser.add_argument("--diff", type=Path, help="Compare les liens cliquables avec un audit_raw.json précédent.")
    parser.add_argument("--only-anomalies", action="store_true", help="Affiche en console les lignes avec anomalie actionnable.")
    parser.add_argument("--category", type=str, help="Filtre console sur une catégorie d'anomalie (ex: NO_SPAN_UNEXPECTED).")
    parser.add_argument("--recipe", type=str, help="Filtre console par sous-chaîne du titre de recette.")
    parser.add_argument("--search", type=str, help="Filtre console par sous-chaîne de ligne ou canonicalId.")
    parser.add_argument("--limit", type=int, default=80, help="Nombre max de lignes affichées en console (0 = illimité).")
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    if not args.no_run:
        run_kotlin_audit(args.json)
    elif not args.json.exists():
        sys.exit(f"❌ Aucun fichier JSON trouvé ({args.json}). Lancez sans --no-run une première fois.")

    raw_data = json.loads(args.json.read_text(encoding="utf-8"))
    analyzed = analyze_audit_data(raw_data)

    write_html_report(analyzed, args.html)
    write_markdown_summary(analyzed, args.md)
    print_console_report(analyzed, args)

    if args.save_baseline:
        args.save_baseline.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(args.json, args.save_baseline)
        print(f"💾 Baseline sauvegardée : {args.save_baseline}")

    if args.diff:
        print_diff(args.diff, raw_data)

    print(f"\n📄 Rapport HTML interactif : {args.html}")
    print(f"📝 Résumé Markdown         : {args.md}")

    if args.open:
        webbrowser.open(args.html.resolve().as_uri())


if __name__ == "__main__":
    main()
