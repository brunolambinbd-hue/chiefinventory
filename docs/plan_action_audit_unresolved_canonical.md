# Plan d'action — Résolution des 111 lignes `UNRESOLVED_CANONICAL` (Audit Wikibooks)

Ce document fait suite à la mise en place de l'outil d'audit complet des **347 recettes Wikibooks** (`tools/audit_wikibooks_clickable.py` + `WikibooksClickableAuditRunnerTest.kt`) et recense de façon structurée et progressive les actions à mener pour résorber les lignes dont un lien cliquable n'est pas encore résolu canoniquement (`canonicalId == null`).

- **Point de départ initial (audit #1)** : **111** lignes `UNRESOLVED_CANONICAL` sur 2 812 lignes affichées (3 009 liens).
- **État courant (après Étape 4C + `tommy`/`parfum`)** : **11** lignes `UNRESOLVED_CANONICAL`, **79** `POSSIBLE_TRUNCATION_AFTER`, **7** `POSSIBLE_TRUNCATION_BEFORE`, **0** `NO_SPAN_UNEXPECTED`, **0** `TEXT_QUALITY`, **18** `NO_SPAN_EXCLUDED`.
- **Méthode** : avancée par étapes indépendantes, du plus simple (exclusions XML) au plus structurant (taxonomie & nettoyage ciblé des seeds). À chaque étape :
  1. Tests unitaires ciblés + `Run All Unit Tests` (0 échec, 0 régression).
  2. Vérification d'impact sur les 347 recettes via :
     ```powershell
     python tools/audit_wikibooks_clickable.py --diff app/build/reports/wikibooks_audit/baseline.json
     ```
  3. Préservation de la couverture JaCoCo et respect de l'ordre *Longest Match First* (`docs/xml_ordering_rules.md`).

---

## Vue d'ensemble des étapes

| Étape | Périmètre | Impact mesuré / estimé (`UNRESOLVED_CANONICAL`) | Statut |
|---|---|---:|---|
| **Étape 0** | Outil d'audit + 3 bugs parseur (`langoustines`, `café`, `Maïzena®`) | 111 → **110** *(+ 3 spans corrigés)* | [x] Terminé |
| **Étape 1** | Exclusions non-ingrédients : ustensiles & lignes de temps (`Préparation :`, `Cuisson :`, `Repos :`, durées secondaires) | −9 lignes (110 → **101**) | [x] Terminé |
| **Étape 2** | Enrichissement de **22 taxons OFF existants** (`enrichExisting`) — zéro doublon (`bacardi` traité en 4C) | −30 lignes (101 → **71**) | [x] Terminé |
| **Étape 3** | Ajout des **20 nouveaux taxons culinaires courants** (`addEntries` — Lot 2A, incluant `vin blanc d'alsace` et `vin paillé`) | −42 lignes (71 → **29**) | [x] Terminé |
| **Étape 3bis** | Hiérarchie saucisses (5 `enrichExisting` OFF + `saucisse blanche` + `gendarme`) & fix ponctuation `findPluralTolerantSpan` | −2 lignes (29 → **27**) ; troncatures 84 → **81** | [x] Terminé |
| **Étape 3ter** | Spécialités FR/BE en arbre parent → enfant : **saucissons / charcuteries** (`chorizo`, `saucisson sec`, `boudin`, `andouille`), **huîtres**, **moules** | Précision canonique (`chorizo`: `en:meat` → `fr:chorizo`) + 12 sous-types | [x] Terminé |
| **Étape 4A** | **Gibiers à poil, gibiers à plumes & volailles festives** (3 `enrichExisting` + 16 `addEntries` dont gibiers, `pintade`, `chapon`, `poularde`, `coq`, `poule`, `coucou de Malines`, `poulet de Bresse`) | −4 lignes (27 → **23**) + couverture gibier/volailles FR/BE | [x] Terminé |
| **Étape 4B** | Spécialités régionales, cocktails & infusions (8 `addEntries` + séparation générique `infusion`/`tisane` + `jasmin` sur `en:jasmine-petals`) | −9 lignes (23 → **14**) | [x] Terminé |
| **Étape 4C** | **Alcools de marque, dé-aplatissement OFF & `tommy`/`parfum`** : `bacardi`/`bacardi 151` → `en:rum`, `tommy`/`tomi` → `en:tamarind`, `parfum(s)` exclu + restauration de **9 taxons OFF** (`kirsch` ≠ `en:cherry`, `calvados`, `vodka`, `campari`, `cointreau`, `vermouth`, `armagnac`, `amaretto`, `limoncello`) | −3 lignes (14 → **11**) + **18 lignes** corrigées (`kirsch`→`en:kirsch`, alcools→taxon dédié) ; troncatures 80 → **79** | [x] Terminé |
| **Étape 5** | *(Optionnel — selon aval)* Nettoyage ciblé des **11** résidus éditoriaux Wikibooks dans 8 recettes des seeds JSON | −11 lignes (11 → **0**) | [ ] À valider |

---

## Étape 0 — Outil d'audit et 3 correctifs parseur *(Terminé)*

- [x] Création de `WikibooksClickableAuditRunnerTest.kt` et `tools/audit_wikibooks_clickable.py` (rapport HTML interactif + synthèse Markdown + `--diff`).
- [x] Fix `OcrRegexes.Ingredients.ARTICLE_PREFIX_OPTIONAL_SPACE` : `"6 langoustines (belles)"` → `langoustines` (plus de troncature `ngoustines`).
- [x] Fix `HOMONYM_FOOD_UNITS` + garde-fou `isSpoonOrCupUnitMatch` : `"15 cl café très fort"` → `café` (`en:coffee`), `"3 cl liqueur de café"` → `liqueur de café`, sans faux lien sur `cuillère à café` / `cuil. à café` / `cuillère à soupe`.
- [x] Centralisation de `WORD_TRIM_CHARS` (`®`, `™`, `©`, `«`, `»`, `"`) : `"100 g Maïzena®"` → `Maïzena`.

---

## Étape 1 — Exclusions non-ingrédients (ustensiles & lignes de temps)

**Objectif** : empêcher la création de liens cliquables sur du matériel de cuisine ou des lignes de temps qui figurent dans la section ingrédients Wikibooks, tout en conservant le texte intact à l'écran.

### 1.1 Ustensiles à ajouter dans `app/src/main/res-ocr/values/ocr_shared_non_ingredients.xml` *(Terminé)*
- [x] Ajoutés dans `ocr_shared_non_ingredients.xml` (ordre *Longest Match First* ; `mixeur` y figurait déjà) :
  - `piques en bois`
  - `autocuiseur`
  - `couvercle` *(évite un fallback sur `couvercle` dans `"1 jatte avec couvercle"`)*
  - `sauteuse`
  - `piques`, `pique`
  - `jatte`
  - `bois` *(vérifié via `--diff` sur les 347 recettes : 0 régression sur les aliments)*

**Recettes concernées (3 lignes)** :
- *Poulet basquaise* : `"1 sauteuse ou un autocuiseur"` → 0 lien
- *Dattes au chorizo et au bacon* : `"Piques en bois"` → 0 lien
- *Boissons/Limonade au citron* : `"1 jatte avec couvercle"` → 0 lien

### 1.2 Lignes de métadonnées de temps dans les ingrédients (`IngredientParser.findCoreIngredientSpansWithIndex`) *(Terminé — Option 2)*
- [x] Réutilisation directe de `OcrRegexes.Metadata.ORPHAN_TIME_HEADER` (`préparation :`, `cuisson :`, `repos :`, `réalisation :`, `temps`, `durée`) + ajout de `OcrRegexes.Metadata.SECONDARY_TIME_METADATA_LINE` exigeant une durée chiffrée obligatoire après `:` pour `attente`, `marinade`, `marinage`, `macération`, `refroidissement` (via `IngredientParser.isTimeMetadataLine`), sans jamais bloquer `"Marinade : huile d'olive, ail"` ni `"huile de cuisson"`.

**Recettes concernées (6 lignes)** :
- *Mannala* : `"Préparation : 30 min"`, `"Cuisson : 15 min"`, `"Repos : 120 min"` → 0 lien
- *Tripes à la mode de Caen* : `"Préparation : 30 minutes. Cuisson : 15 heures"` → 0 lien
- *Boulettes de riz gluant aux haricots rouges* : `"Préparation : 20-30 minutes"`, `"Cuisson : 10 minutes"` → 0 lien

### 1.3 Validation Étape 1 *(Terminé)*
- [x] Tests unitaires dédiés dans `IngredientParserTest.kt` et `OcrRegexesTest.kt`.
- [x] Vérification `audit_wikibooks_clickable.py --diff` (0 régression sur les 347 recettes).

---

## Étape 2 — Enrichissement de 22 taxons OFF existants (`enrichExisting`)

**Objectif** : relier les variantes françaises, codes additifs `E...` et orthographes usuelles aux **taxons déjà présents** dans `off_french_taxonomy.json` — sans créer de doublon canonique.

**Fichiers concernés** :
- `app/src/main/assets/custom_taxonomy_overrides.json` (section `enrichExisting`, `version: 5`)
- `app/src/main/java/com/chefinventory/app/data/OpenFoodFactsTaxonomyLoader.kt` (`CURRENT_TAXONOMY_SEED_VERSION = 6`)
- `app/src/test/java/com/chefinventory/app/data/OpenFoodFactsTaxonomyLoaderTest.kt`

| # | `canonicalId` OFF vérifié | `cleanName` OFF | Synonymes à ajouter | Recettes résolues |
|---:|---|---|---|---|
| 1 | `en:pine-nuts` | `pignon de pin` | `pignons de pins, pignons de pin, pignons, pignon` | *Apothermum, Pesto, Salade landaise* |
| 2 | `en:e428` | `e428` | `gélatine, gelatine, gélatines` | *Galaretka, Panna cotta, Mousse au chocolat* |
| 3 | `en:e406` | `e406` | `agar-agar, agar agar` | *Panna cotta* |
| 4 | `en:e336` | `e336` | `crème de tartre, creme de tartre` | *Loukoum* (×2) |
| 5 | `en:bulgur` | `boulghour` | `boulgour` | *Taboulé aux herbes* |
| 6 | `en:soy-sauce` | `sauce au soja` | `sauce de soja, sauce soja` | *Hamburger au Tofu* |
| 7 | `en:starch` | `amidon` | `fécule, fecule` | *Fondue normande, Mont-Blanc* |
| 8 | `en:corn-starch` | `amidon de maïs` | `maïzena, maizena` *(ajoutés à l'entrée existante)* | *Crumble au citron2, Mont-Blanc* |
| 9 | `en:cod` | `cabillaud` | `morue, morues` | *Croquettes de morue, Salade de morue* |
| 10 | `en:squid` | `calamar` | `calmar, calmars` | *Riz à la Catalane* |
| 11 | `en:norway-lobster` | `langoustine commune` | `langoustine, langoustines` | *Riz à la Catalane* |
| 12 | `en:shallot` | `échalote` | `échalotte, échalottes, echalotte, echalottes` | *Escargot de Bourgogne* |
| 13 | `en:chartreuse-liqueur` | `liqueur de chartreuse` | `chartreuse, chartreuse verte, chartreuse jaune` | *Ruifard de Valbonnais, TNT* |
| 14 | `en:scotch-whisky` | `whisky écossais` | `scotch` | *Tsunami* |
| 15 | `en:ice` | `glace` | `glaçon, glaçons, glacon, glacons` | *Boissons/Doré* |
| 16 | `en:pig-cheek` | `joue de cochon` | `guanciale` | *Pâtes à la carbonara* |
| 17 | `en:duck-breast` | `magret de canard` | `magret, magret séché, magret de canard séché` | *Salade landaise* |
| 18 | `fr:palette-de-porc` | `palette de porc` | `palette, palette fumée, palette de porc fumée` | *Choucroute* (×2) |
| 19 | `en:sainte-maure-cheese` | `sainte-maure fromage de chèvre` | `sainte-maure de touraine, sainte-maure` | *Tartines gratinées* |
| 20 | `en:rennet` | `présure` | `pressure` *(coquille fréquente)* | *Cuajada* |
| 21 | `en:cinnamon` | `cannelle` | `canelle` *(coquille fréquente)* | *Ganache* |
| 22 | `en:broth` | `bouillon` | `consommé, consommé blanc` | *Potée bourguignonne* |

> **Décisions validées** :
> - `blanc d'alsace` / `vin blanc d'alsace` déplacé en **Étape 3** comme taxon enfant `fr:vin-blanc-d-alsace` (`parentsStr: "en:white-wine"`, même modèle que `en:muscadet` et `fr:vin-paille`).
> - `bacardi` / `bacardi 151` (marque commerciale) **parqué pour plus tard**.

### Validation Étape 2
- Test d'intégrité `testCustomTaxonomyOverridesAsset_IntegrityAndMergeAgainstOffTaxonomy` + assertions bout-en-bout (`spansOf`, `resolver.resolve`, `searchTaxonomy`).
- `audit_wikibooks_clickable.py --diff` : vérifier la chute d'environ **−32** lignes `UNRESOLVED_CANONICAL`.

---

## Étape 3 — Ajout des 20 nouveaux taxons culinaires courants (`addEntries` — Lot 2A)

**Objectif** : ajouter les ingrédients de cuisine usuels réellement absents de `off_french_taxonomy.json`, chacun rattaché à un parent OFF vérifié afin d'assurer la cohérence hiérarchique du garde-manger (*Que cuisiner*).

| # | `canonicalId` proposé | `cleanName` | `synonyms` | `parentsStr` (vérifié OFF) | Catégorie (`categoryCode`) | Recettes résolues |
|---:|---|---|---|---|---|---|
| 1 | `fr:bouquet-garni` | `bouquet garni` | `bouquets garnis` | `en:herb` | Épicerie & Divers (`10`) | **12 recettes** |
| 2 | `fr:safran` | `safran` | `dose de safran, pistils de safran` | `en:spice` | Épicerie & Divers (`10`) | **6 lignes** (*Bouillabaisse, Risotto, Pastilla, Riz à la Catalane, Pasta con le sarde*) |
| 3 | `fr:saucisse` | `saucisse` | `saucisses` *(générique pur)* | `en:meat` | Viandes Rouges (`4`) | *Riz à la Catalane* |
| 3b | `fr:saucisse-blanche` | `saucisse blanche` | `saucisses blanches` | `fr:saucisse` | Viandes Rouges (`4`) | *Bousale* |
| 3c | `fr:gendarme` | `gendarme` | `gendarmes` | `en:smoked-sausage` | Viandes Rouges (`4`) | *Choucroute* (×2) *(+ 5 `enrichExisting` OFF : `en:montbeliard-sausage`, `fr:saucisse-de-strasbourg` + `knack(s)`, `en:morteaux-sausage`, `fr:saucisses-de-toulouse`, `en:frankfurter-sausages`)* |
| 4 | `fr:chair-a-saucisse` | `chair à saucisse` | `chair a saucisse` | `en:pork-meat` | Viandes Rouges (`4`) | *Melsa* |
| 5 | `fr:polenta` | `polenta` | `polenta savoyarde` | `en:cornmeal` | Épicerie & Divers (`10`) | *Polenta* (×2) |
| 6 | `fr:bucatini` | `bucatini` | `null` | `en:pasta` | Épicerie & Divers (`10`) | *Pasta con le sarde* |
| 7 | `fr:cannelloni` | `cannelloni` | `cannellonis` | `en:pasta` | Épicerie & Divers (`10`) | *Cannelloni* |
| 8 | `fr:brocciu` | `brocciu` | `brocciu frais, brocciu sec` | `en:cheese` | Produits Laitiers & Crémerie (`2`) | *Fiadone, Cannelloni* |
| 9 | `fr:feuille-de-brick` | `feuille de brick` | `feuilles de brick, feuille de brik, feuilles de brik, feuilles brik, brick, brik` | `en:dough` | Épicerie & Divers (`10`) | *Pastilla* |
| 10 | `fr:gelee-de-groseille` | `gelée de groseille` | `gelée de groseilles, gelee de groseille` | `en:redcurrant` | Épicerie & Divers (`10`) | *Salmis* |
| 11 | `fr:coulis-de-fruits-rouges` | `coulis de fruits rouges` | `null` | `en:red-fruit` | Épicerie & Divers (`10`) | *Flan blanc* |
| 12 | `fr:mousse-au-chocolat` | `mousse au chocolat` | `null` | `en:chocolate` | Produits Laitiers & Crémerie (`2`) | *Charlotte au chocolat* (×2) |
| 13 | `fr:pepites-de-chocolat` | `pépites de chocolat` | `pépites, pepites, pepites de chocolat` | `en:chocolate` | Épicerie & Divers (`10`) | *Cookies aux pépites de chocolat* |
| 14 | `fr:puree-de-haricots-rouges` | `purée de haricots rouges` | `puree de haricots rouges` | `en:beans` | Épicerie & Divers (`10`) | *Boulettes de riz gluant aux haricots rouges* |
| 15 | `fr:pastis` | `pastis` | `null` | `en:alcohol` | Boissons (`9`) | *Rourou, Tomate* |
| 16 | `fr:curacao` | `curaçao` | `curacao` | `en:liqueur` | Boissons (`9`) | *Fraises Romanof* |
| 17 | `fr:creme-de-menthe` | `crème de menthe` | `creme de menthe` | `en:liqueur` | Boissons (`9`) | *Loukoum* |
| 18 | `fr:fondant-patissier` | `fondant` | `fondant pâtissier, fondant patissier, fondant blanc` | `en:sugar` | Épicerie & Divers (`10`) | *Fraisier* |
| 19 | `fr:vin-paille` | `vin paillé` | `vin paille, vin de paille` | `en:sweet-wine` | Boissons (`9`) | *Apothermum* *(+ `paillé`/`paille` dans `wine_color_qualifiers` de `ocr_step3_wine_arrays.xml`)* |
| 20 | `fr:vin-blanc-d-alsace` | `vin blanc d'alsace` | `blanc d'alsace, vin blanc d’alsace, blanc d’alsace` | `en:white-wine` | Boissons (`9`) | *Fleischschnacka, Baeckeoffe* |

*(20 entrées au total avec `vin paillé` et `vin blanc d'alsace` inclus.)*

### Validation Étape 3 *(Terminé)*
- [x] Tests unitaires dans `OpenFoodFactsTaxonomyLoaderTest.kt` et `CanonicalIngredientResolverTest.kt` (`areEquivalent("vin paillé", "vin doux") == true`, `areEquivalent("vin blanc d'alsace", "vin blanc") == true`, `false` contre `vin rouge`).
- [x] `audit_wikibooks_clickable.py --diff` : **−42** lignes `UNRESOLVED_CANONICAL` (71 → **29**), 0 régression.

---

## Étape 3bis — Hiérarchie saucisses & fix ponctuation `findPluralTolerantSpan` *(Terminé)*

**Constat** : comme pour `poivre` et `sel`, Open Food Facts modélise déjà chaque type de saucisse comme un taxon propre (`en:montbeliard-sausage`, `fr:saucisse-de-strasbourg`, `en:morteaux-sausage`, `fr:saucisses-de-toulouse`, `en:frankfurter-sausages`, `en:smoked-sausage`, `en:chipolata-slim-sausage`, `en:merguez`), mais **1 616 taxons sur 5 003 (32 % d'OFF)** comportent des synonymes pluriels générés naïvement (`saucisses des montbéliards`, `saucissons às l'ails`, `huitres géantes dus pacifiques`), et `findPluralTolerantSpan` échouait dès qu'une ponctuation collait au mot final.

### 3bis.1 Hiérarchie saucisses dans `custom_taxonomy_overrides.json` *(Terminé)*
- [x] **`fr:saucisse`** nettoyé en générique pur (`synonyms: "saucisses"`, `parentsStr: "en:meat"`).
- [x] **5 `enrichExisting`** sur les taxons OFF existants :
  - `en:montbeliard-sausage` ← `saucisses de montbéliard, saucisse de montbeliard, saucisses de montbeliard`
  - `fr:saucisse-de-strasbourg` ← `saucisses de strasbourg, knack, knacks`
  - `en:morteaux-sausage` ← `saucisses de morteau`
  - `fr:saucisses-de-toulouse` ← `saucisse de toulouse`
  - `en:frankfurter-sausages` ← `saucisse de francfort`
- [x] **2 nouveaux enfants** dans `addEntries` :
  - `fr:saucisse-blanche` (`saucisse blanche` / `saucisses blanches`, `parentsStr: "fr:saucisse"`)
  - `fr:gendarme` (`gendarme` / `gendarmes`, `parentsStr: "en:smoked-sausage"`)
- [x] `UNRESOLVED_CANONICAL` : 29 → **27** (`appelées « knacks »` résolu en `fr:saucisse-de-strasbourg` ; *Choucroute* reconnaît `en:montbeliard-sausage` + `fr:gendarme`).

### 3bis.2 Correction `IngredientParser.findPluralTolerantSpan` *(Terminé)*
- [x] Tokenisation exacte via `NON_WHITESPACE_TOKEN_REGEX`, nettoyage de `WORD_TRIM_CHARS` et élisions initiales (`d'`, `l'`), avec garde-fous empêchant un composé multi-mots de traverser `(`, `)`, `,`, `.`, `;`, `:`.
- [x] Tests dédiés dans `IngredientParserTest.kt` (`testFindPluralTolerantSpan_HandlesPunctuationElisionsMultipleSpacesAndEdgeCases`).
- [x] `--diff` sur les 347 recettes : **11 améliorations, 0 régression** (`Waterzooï` : `10 pommes de terres.` corrigé de `en:apple` vers `en:potato` ; `Tapenade` : `herbe de provence` ; `Salmis` : `champignons de Paris` ; `POSSIBLE_TRUNCATION_AFTER` : 84 → **81**).

---

## Étape 3ter — Spécialités FR/BE en arbre parent → enfant (saucissons, charcuteries, huîtres, moules)

**Objectif** : appliquer la même modélisation hiérarchique propre (arbre parent → enfant, zéro aplatissement sur le générique) aux familles charcuterie, huîtres et moules, en corrigeant notamment `chorizo` qui résout aujourd'hui vers le générique `en:meat` sur 3 recettes Wikibooks (*Croque-monsieur, Dattes au chorizo et au bacon, Pizza aux poivrons*).

### 3ter.1 Enrichissements OFF existants (`enrichExisting` — 3 taxons, pluriels OFF cassés)
| # | `canonicalId` OFF vérifié | `cleanName` OFF | Synonymes à ajouter |
|---:|---|---|---|
| 1 | `en:garlic-sausage` | `saucisson à l'ail` | `saucissons à l'ail, saucisson a l'ail, saucissons a l'ail` |
| 2 | `fr:saucisson-de-porc` | `saucisson de porc` | `saucissons de porc` |
| 3 | `en:pacific-oyster` | `huitre géante du pacifique` | `huître géante du pacifique, huîtres géantes du pacifique, huitres geantes du pacifique` |

### 3ter.2 Nouveaux sous-types culinaires (`addEntries` — 12 entrées)

#### Saucissons & charcuteries (8 entrées)
| # | `canonicalId` proposé | `cleanName` | `synonyms` | `parentsStr` (vérifié OFF) | Catégorie (`categoryCode`) | Notes |
|---:|---|---|---|---|---|---|
| 1 | `fr:chorizo` | `chorizo` | `chorizos, chorizo doux, chorizo fort` | `en:cured-sausage` | Viandes Rouges (`4`) | Corrige `chorizo -> en:meat` sur 3 recettes Wikibooks |
| 2 | `fr:saucisson-sec` | `saucisson sec` | `saucissons secs` | `en:cured-sausage` | Viandes Rouges (`4`) | Classique FR absent d'OFF |
| 3 | `fr:saucisson-a-cuire` | `saucisson à cuire` | `saucissons à cuire, saucisson a cuire, saucisson de lyon` | `en:cured-sausage` | Viandes Rouges (`4`) | Spécialité lyonnaise / cuisine FR |
| 4 | `fr:rosette` | `rosette` | `rosette de lyon` | `en:cured-sausage` | Viandes Rouges (`4`) | Spécialité lyonnaise |
| 5 | `fr:boudin-noir` | `boudin noir` | `boudins noirs` | `en:pork-meat` | Viandes Rouges (`4`) | Absent d'OFF |
| 6 | `fr:boudin-blanc` | `boudin blanc` | `boudins blancs` | `en:pork-meat` | Viandes Rouges (`4`) | Absent d'OFF |
| 7 | `fr:andouille` | `andouille` | `andouilles, andouille de guémené, andouille de vire` | `en:pork-meat` | Viandes Rouges (`4`) | Absent d'OFF |
| 8 | `fr:andouillette` | `andouillette` | `andouillettes` | `en:pork-meat` | Viandes Rouges (`4`) | Absent d'OFF |

#### Huîtres (2 entrées — parent `en:oyster`, `Poissons & Crustacés`, `categoryCode: 6`)
| # | `canonicalId` proposé | `cleanName` | `synonyms` | `parentsStr` (vérifié OFF) | Catégorie (`categoryCode`) |
|---:|---|---|---|---|---|
| 9 | `fr:huitres-creuses` | `huîtres creuses` | `huître creuse, huitres creuses, huitre creuse` | `en:oyster` | Poissons & Crustacés (`6`) |
| 10 | `fr:fines-de-claire` | `fines de claire` | `fine de claire, huîtres de marennes-oléron, huitres de marennes-oleron` | `en:oyster` | Poissons & Crustacés (`6`) |

#### Moules (2 entrées — parent `en:mussel`, `Poissons & Crustacés`, `categoryCode: 6`)
| # | `canonicalId` proposé | `cleanName` | `synonyms` | `parentsStr` (vérifié OFF) | Catégorie (`categoryCode`) |
|---:|---|---|---|---|---|
| 11 | `fr:moules-de-bouchot` | `moules de bouchot` | `moule de bouchot` | `en:mussel` | Poissons & Crustacés (`6`) |
| 12 | `fr:moules-de-zelande` | `moules de zélande` | `moule de zélande, moules de zelande, moule de zelande` | `en:mussel` | Poissons & Crustacés (`6`) |

### Validation Étape 3ter *(Terminé)*
- [x] Tests unitaires dans `OpenFoodFactsTaxonomyLoaderTest.kt` (`chorizo` → `fr:chorizo` enfant de `en:cured-sausage`, `moules de bouchot` → `fr:moules-de-bouchot` enfant de `en:mussel`, `huîtres creuses` → `fr:huitres-creuses` enfant de `en:oyster`, non-équivalence croisée `boudin noir` ≠ `boudin blanc`, `huîtres creuses` ≠ `huîtres plates`, `moules de bouchot` ≠ `moules de zélande`).
- [x] `audit_wikibooks_clickable.py --diff` : basculement propre des 3 recettes `chorizo` (`en:meat` → `fr:chorizo`), 0 régression sur les 347 recettes.

---

## Étape 4A — Gibiers à poil, gibiers à plumes & volailles festives *(Validé — prêt à coder)*

**Objectif** : compléter la hiérarchie gibier (autour du parent OFF officiel `en:game-animal`) et les volailles festives/fermières FR/BE absentes d'OFF, sans recréer ce qui existe déjà (`en:deer` biche, `en:venison` viande de cerf, `en:wild-boar` sanglier, `en:rabbit` lapin, `en:partridge` perdrix, `en:quail` caille, `en:duck` canard, `en:goose` oie, `en:turkey` dinde, `en:chicken` poulet).

### 4A.1 Enrichissements OFF existants (`enrichExisting` — 3 taxons)
| # | `canonicalId` OFF vérifié | `cleanName` OFF | Synonymes à ajouter |
|---:|---|---|---|
| 1 | `en:venison` | `viande de cerf` | `cerf, cerfs, venaison, filet de cerf, pavé de cerf` |
| 2 | `en:deer` | `biche` | `viande de biche, filet de biche, pavé de biche` |
| 3 | `en:partridge` | `perdrix` | `perdreau, perdreaux` |

### 4A.2 Nouveaux gibiers à poil (`addEntries` — 5 entrées)
| # | `canonicalId` proposé | `cleanName` | `synonyms` | `parentsStr` (vérifié OFF) | Catégorie (`categoryCode`) |
|---:|---|---|---|---|---|
| 1 | `fr:chevreuil` | `chevreuil` | `chevreuils, viande de chevreuil, râble de chevreuil, filet de chevreuil` | `en:game-animal` | Viandes Rouges (`4`) |
| 2 | `fr:lievre` | `lièvre` | `lièvres, lievre, lievres, râble de lièvre` | `en:game-animal` | Viandes Rouges (`4`) |
| 3 | `fr:marcassin` | `marcassin` | `marcassins` | `en:wild-boar` | Viandes Rouges (`4`) |
| 4 | `fr:daim` | `daim` | `daims, viande de daim` | `en:deer` | Viandes Rouges (`4`) |
| 5 | `fr:lapin-de-garenne` | `lapin de garenne` | `garenne` | `en:rabbit, en:game-animal` | Viandes Rouges (`4`) |

### 4A.3 Nouveaux gibiers à plumes (`addEntries` — 4 entrées)
| # | `canonicalId` proposé | `cleanName` | `synonyms` | `parentsStr` (vérifié OFF) | Catégorie (`categoryCode`) | Recette(s) |
|---:|---|---|---|---|---|---|
| 6 | `fr:faisan` | `faisan` | `faisans, faisane` | `en:game-animal` | Volailles (`5`) | *Salmis* |
| 7 | `fr:pigeon` | `pigeon` | `pigeons, pigeonneau, pigeonneaux, pigeon ramier, pigeons ramiers, palombe, palombes` | `en:game-animal, en:poultry` | Volailles (`5`) | *Salmis, Pastilla* |
| 8 | `fr:becasse` | `bécasse` | `bécasses, becasse, becasses` | `en:game-animal` | Volailles (`5`) | *Salmis* |
| 9 | `fr:canard-colvert` | `canard colvert` | `colvert, colverts, canard sauvage` | `en:game-animal, en:duck` | Volailles (`5`) | Classique chasse |

### 4A.4 Volailles festives, fermières & emblématiques FR/BE absentes d'OFF (`addEntries` — 7 entrées)
| # | `canonicalId` proposé | `cleanName` | `synonyms` | `parentsStr` (vérifié OFF) | Catégorie (`categoryCode`) |
|---:|---|---|---|---|---|
| 10 | `fr:pintade` | `pintade` | `pintades, pintadeau, pintadeaux` | `en:poultry` | Volailles (`5`) |
| 11 | `fr:chapon` | `chapon` | `chapons` | `en:chicken` | Volailles (`5`) |
| 12 | `fr:poularde` | `poularde` | `poulardes` | `en:chicken` | Volailles (`5`) |
| 13 | `fr:coq` | `coq` | `coqs` | `en:chicken` | Volailles (`5`) |
| 14 | `fr:poule` | `poule` | `poules, poule au pot` | `en:chicken` | Volailles (`5`) |
| 15 | `fr:coucou-de-malines` | `coucou de malines` | `coucous de malines` | `en:chicken` | Volailles (`5`) |
| 16 | `fr:poulet-de-bresse` | `poulet de bresse` | `volaille de bresse, poularde de bresse, chapon de bresse` | `en:chicken` | Volailles (`5`) |

> **Règle de granularité AOP/IGP retenue** : ne pas modéliser les 35+ IGP contenant déjà le mot générique (`poulet de Janzé`, `de Loué`, `des Landes`…), mais ajouter les rôles culinaires distincts (`poule`), les appellations sans mot générique (`coucou de Malines`) et l'AOP emblématique (`poulet de Bresse`).

### Validation Étape 4A *(Terminé)*
- Tests unitaires dans `OpenFoodFactsTaxonomyLoaderTest.kt` (résolution + parents `en:game-animal` / `en:wild-boar` / `en:deer` / `en:rabbit` / `en:duck` / `en:chicken` / `en:poultry` + non-équivalences croisées `chevreuil` ≠ `sanglier`, `faisan` ≠ `bécasse`, `pintade` ≠ `canard`).
- `audit_wikibooks_clickable.py --diff` : vérifier la résolution de *Salmis* (`faisans`, `pigeons`, `bécasses`), *Pastilla* (`pigeons`), et *Coq au vin* (`coq`), avec 0 régression (notamment vérifier que `coq` ne perturbe pas `coques` / `coquillages`).

---

## Étape 4B — Spécialités régionales & cocktails restants (8 entrées) *(Terminé)*

**Objectif** : couvrir les ingrédients régionaux et boissons spécifiques restants rencontrés dans les recettes Wikibooks (`infusion au jasmin` volontairement écarté).

| # | `canonicalId` proposé | `cleanName` | `synonyms` | `parentsStr` (vérifié OFF) | Catégorie (`categoryCode`) | Recette(s) |
|---:|---|---|---|---|---|---|
| 1 | `fr:ventreche` | `ventrèche` | `ventreche` | `en:pork-meat` | Viandes Rouges (`4`) | *Riz à la Catalane* |
| 2 | `fr:pissala` | `pissala` | `null` | `en:anchovy` | Épicerie & Divers (`10`) | *Pissaladière* |
| 3 | `fr:bredes-mafanes` | `brèdes mafanes` | `bredes mafanes, brèdes` | `en:leaf-vegetable` | Fruits & Légumes (`1`) | *Purée aux brèdes mafanes* |
| 4 | `fr:masteilles` | `masteilles` | `masteille` | `en:bread` | Épicerie & Divers (`10`) | *Tarte à masteilles* |
| 5 | `fr:cremovo` | `cremovo` | `null` | `en:liqueur` | Boissons (`9`) | *Mousse au chocolat au cremovo* |
| 6 | `fr:fromage-de-hollande` | `fromage de hollande` | `hollande` | `en:cheese` | Produits Laitiers & Crémerie (`2`) | *Soupe au pistou* |
| 7 | `fr:schnaps` | `schnaps` | `null` | `en:alcohol` | Boissons (`9`) | *Beerawecka* |
| 8 | `fr:aperol` | `aperol` | `aperol spritz` | `en:liqueur` | Boissons (`9`) | *Boissons/Cocktails/Spritz* |
| 9 | *(modélisation sans combinatoire)* | `infusion` / `tisane` + `en:jasmine-petals` (`jasmin`) | `infusion(s)` / `tisane(s)` dans `compound_ingredient_de_bases` + `AU_COMPOUND_BASES` (`au`/`aux`/`à la`/`à l'`) → lien cliquable complet (`infusion au jasmin`, `infusion à la camomille`, `tisane de verveine`) résolu canoniquement par la **plante** | — | — | *Soufflé jasmina* + toute plante OFF |

---

## Étape 4C — Alcools de marque & dé-aplatissement de la branche alcool OFF (1 `enrichExisting` + 9 `addEntries`) *(Terminé)*

**Constat & règle métier retenue** :
- **Marques d'un spiritueux générique** (*Bacardi*, *Havana Club*, *Martini*, *Ricard*…) : ne pas créer de taxon dédié à la marque ; si un alias courant apparaît dans les recettes ou scans, le rattacher en synonyme au spiritueux générique (ici `bacardi, bacardi 151` → `en:rum`, Option A validée).
- **Liqueurs/apéritifs à recette propriétaire unique** (*Chartreuse*, *Campari*, *Aperol*, *Cointreau*…) et **spiritueux/eaux-de-vie distincts** (*kirsch*, *calvados*, *vodka*, *vermouth*, *armagnac*, *amaretto*, *limoncello*) : doivent disposer de leur **propre taxon feuille** afin d'éviter les faux positifs croisés dans *Que cuisiner*.
- **Bugs silencieux découverts dans `off_french_taxonomy.json`** :
  1. `kirsch` résout actuellement vers **`en:cherry` (cerise)** sur 6 recettes (*Kouglof*, *Fraisier*, *Fondue au chocolat*, *Crème Alsacienne*, *Charlotte Portugaise*, *Bûche aux marrons et au chocolat*) à cause du nom allemand `"Kirsch"` présent dans `en:cherry.multilingualNames`, alors que `en:kirsch` n'a pas été extrait en nœud propre.
  2. `calvados`, `vodka`, `campari`, `cointreau`, `vermouth` et `armagnac` sont listés dans `en:alcohol.childrenStr` mais aplatis dans `en:alcohol.synonyms` (tout comme `amaretto` et `limoncello` dans `en:liqueur.synonyms`), si bien qu'une bouteille de *Calvados* valide actuellement la *Vodka*, le *Campari*, le *Vermouth* ou le *Cointreau*.
- **Mécanisme technique garanti** : dans `CanonicalIngredientResolver`, la **Passe 1** (`cleanName` exact) a priorité absolue (`putIfAbsent`) sur la Passe 2 (`multilingualNames`) et la Passe 3 (`synonyms`). Déclarer ces 9 entrées avec leurs **IDs canoniques OFF officiels** résout immédiatement les 2 bugs sans modifier `off_french_taxonomy.json`.

### 4C.1 Enrichissements OFF existants (`enrichExisting` — 2 entrées) & exclusion `parfum(s)`
| # | `canonicalId` OFF | `cleanName` OFF | `addSynonyms` | Recette(s) |
|---:|---|---|---|---|
| 1 | `en:rum` | `rhum` | `bacardi, bacardi 151` | *Boissons/Cocktails/Zombie* |
| 2 | `en:tamarind` | `tamarin` | `tommy, tomi` | *Jus de Tamarin* (`4 bonnes poignées de tommy` → `tommy` (`en:tamarind`)) |
- Ajout de `parfums` et `parfum` dans `ocr_shared_non_ingredients.xml` (*Crème au beurre* : `parfum` → 0 lien cliquable, `NO_SPAN_EXCLUDED` 17 → 18).

### 4C.2 Restauration des 9 taxons alcools/liqueurs OFF aplatis (`addEntries` — 9 entrées)
| # | `canonicalId` OFF officiel | `cleanName` | `synonyms` | `parentsStr` (vérifié OFF) | Catégorie (`categoryCode`) | Recette(s) corrigée(s) |
|---:|---|---|---|---|---|---|
| 1 | `en:kirsch` | `kirsch` | `eau-de-vie de cerise, eau de vie de cerise` | `en:eau-de-vie` | Boissons (`9`) | *Kouglof*, *Fraisier*, *Fondue au chocolat*, *Crème Alsacienne*, *Charlotte Portugaise*, *Bûche aux marrons et au chocolat* (`en:cherry` → `en:kirsch`) |
| 2 | `en:calvados` | `calvados` | `null` | `en:eau-de-vie` | Boissons (`9`) | *Embuscade*, *Poulet de Janzé*, *Fondue normande*, *Poulet vallée d'Auge*, *Tripes à la mode de Caen* (`en:alcohol` → `en:calvados`) |
| 3 | `en:armagnac` | `armagnac` | `null` | `en:eau-de-vie` | Boissons (`9`) | Cohérence eaux-de-vie FR (`en:alcohol` → `en:armagnac`) |
| 4 | `en:vodka` | `vodka` | `vodkas` | `en:alcohol` | Boissons (`9`) | *Boissons/Cocktails/TNT* (`en:alcohol` → `en:vodka`) |
| 5 | `en:campari` | `campari` | `null` | `en:liqueur` | Boissons (`9`) | *Americano*, *Negroni*, *Spritz* (`en:alcohol` → `en:campari`) |
| 6 | `en:cointreau` | `cointreau` | `triple sec` | `en:liqueur` | Boissons (`9`) | *Fiadone* (`en:alcohol` → `en:cointreau`) |
| 7 | `en:vermouth` | `vermouth` | `vermouth rouge, vermouth blanc, vermouth sec, vermouth italien` | `en:alcohol` | Boissons (`9`) | *Americano*, *Negroni* (`en:alcohol` → `en:vermouth`) |
| 8 | `en:amaretto` | `amaretto` | `null` | `en:liqueur` | Boissons (`9`) | Dé-aplatissement `en:liqueur` → `en:amaretto` |
| 9 | `en:limoncello` | `limoncello` | `null` | `en:liqueur` | Boissons (`9`) | Dé-aplatissement `en:liqueur` → `en:limoncello` |

### Validation Étape 4C *(Terminé)*
- Tests unitaires dans `OpenFoodFactsTaxonomyLoaderTest.kt` (16/16 au vert) :
  - `Bacardi 151` / `Bacardi` → `en:rum` (`"1.5 cl Bacardi 151"` → span `Bacardi 151`).
  - `Kirsch` → `en:kirsch` (et **non** `en:cherry`), parent `en:eau-de-vie` → ancêtre `en:alcohol` ; `cerises` reste bien `en:cherry`.
  - Non-équivalences croisées strictes : `calvados` ≠ `vodka` ≠ `campari` ≠ `cointreau` ≠ `vermouth` ≠ `kirsch` ≠ `amaretto` ≠ `limoncello`, mais chacun matche un besoin générique `alcool` (`en:alcohol`) / `eau-de-vie` / `liqueur` via sa chaîne de parents.
- `audit_wikibooks_clickable.py --diff` : **19 lignes modifiées dans 17 recettes, 0 régression** (`UNRESOLVED_CANONICAL` 14 → **13**, `POSSIBLE_TRUNCATION_AFTER` 80 → **79**, 6 corrections `en:cherry` → `en:kirsch`, 12 corrections `en:alcohol` → taxon dédié).

---

## Étape 5 *(Optionnelle — à valider)* — Nettoyage des ~13 résidus éditoriaux Wikibooks dans les seeds JSON

**Constat** : ces dernières lignes ne sont **ni** des bugs du parseur **ni** des ingrédients manquants : ce sont des imperfections du scraping Wikibooks d'origine présentes directement dans `seeds/recipes_seed_fr.json` (et donc `starter_recipes_seed.json`).

### 5.1 Erreurs manifestes dans les seeds JSON (correction recommandée)
- *Fraisier* : `"3 feuilles"` (devenu `"3 feuilles feuilles"` après parsing) → vérifier la page Wikibooks d'origine (probablement `"3 feuilles de gélatine"`).
- *Sauce Romesco* : `"entre 0,5"` → ligne coupée à fusionner avec la ligne suivante dans le seed.
- *Loukoum* : `"1"` seul avant `"1/2 tasse d'eau"` → ligne coupée (`"1 1/2 tasse d'eau"`).
- *Jus de Tamarin* : `"4 bonnes poignées de tommy"` → vérifier la source Wikibooks (`tamarin` ?).
- *Crumble au citron2* : `"25 cl liquide"` → vérifier la source (`crème liquide` ?).

### 5.2 Phrases d'instructions / remarques dans la section `ingredients` (déplacement vers `instructions` ou exclusion)
- *Tapenade* : `"Suivant les habitudes de chacun"`, `"proportions peuvent changer"`
- *Carpe frite* : `"écaillée"`, `"couper en darnes de 2cm d'épaisseur"`
- *Tarte à l'oignon* : `"1 recette traditionnelle venant d'Alsace"`
- *Lassi sucré* : `"Il est préférable de le servir frais"`, `"passer le tout au mixeur"`
- *Salade de morue* : `"épaisse"` (suite de la ligne précédente)
- *Crème au beurre* : `"parfum"` (note libre)

> **Règle de synchronisation impérative** : toute modification de `seeds/recipes_seed_fr.json` (ou `be`/`it`) impose de régénérer/synchroniser `starter_recipes_seed.json` pour préserver l'invariant `BE + FR + IT == starter_recipes_seed.json` vérifié par `StarterRecipeSeedLoaderTest`.

---

## Versioning & déploiement

- `CURRENT_TAXONOMY_SEED_VERSION` est actuellement à `7` (`custom_taxonomy_overrides.json` `version: 6`).
- Conformément à ta consigne, on **ne ré-incrémente pas** `CURRENT_TAXONOMY_SEED_VERSION` tant que l'ensemble des lots taxonomiques en cours (Étape 4C…) ne sont pas finalisés avant le prochain déploiement/test sur appareil.
- Les étapes sont validées au fur et à mesure par `Run All Unit Tests` + `audit_wikibooks_clickable.py --diff`.

---

## Points restant à valider

1. **Étape 5** (nettoyage des 13 lignes cassées/phrases narratives dans les seeds Wikibooks pour passer `UNRESOLVED_CANONICAL` à **0**) : **Inclure ou laisser tel quel ?**
