# Plan d'action — Résolution des 111 lignes `UNRESOLVED_CANONICAL` (Audit Wikibooks)

Ce document fait suite à la mise en place de l'outil d'audit complet des **347 recettes Wikibooks** (`tools/audit_wikibooks_clickable.py` + `WikibooksClickableAuditRunnerTest.kt`) et recense de façon structurée et progressive les actions à mener pour résorber les lignes dont un lien cliquable n'est pas encore résolu canoniquement (`canonicalId == null`).

- **Point de départ initial (audit #1)** : **111** lignes `UNRESOLVED_CANONICAL` sur 2 812 lignes affichées (3 009 liens).
- **État courant après les 3 correctifs parseur (Étape 0)** : **110** lignes `UNRESOLVED_CANONICAL` (0 `NO_SPAN_UNEXPECTED`, 0 `TEXT_QUALITY`, 8 `NO_SPAN_EXCLUDED`).
- **Méthode** : avancée par étapes indépendantes, du plus simple (exclusions XML) au plus structurant (taxonomie & nettoyage ciblé des seeds). À chaque étape :
  1. Tests unitaires ciblés + `Run All Unit Tests` (0 échec, 0 régression).
  2. Vérification d'impact sur les 347 recettes via :
     ```powershell
     python tools/audit_wikibooks_clickable.py --diff app/build/reports/wikibooks_audit/baseline.json
     ```
  3. Préservation de la couverture JaCoCo et respect de l'ordre *Longest Match First* (`docs/xml_ordering_rules.md`).

---

## Vue d'ensemble des étapes

| Étape | Périmètre | Impact estimé (`UNRESOLVED_CANONICAL`) | Statut |
|---|---|---:|---|
| **Étape 0** | Outil d'audit + 3 bugs parseur (`langoustines`, `café`, `Maïzena®`) | 111 → **110** *(+ 3 spans corrigés)* | [x] Terminé |
| **Étape 1** | Exclusions non-ingrédients : ustensiles & lignes de temps (`Préparation :`, `Cuisson :`, `Repos :`) | −10 lignes (→ ~100) | [ ] À faire |
| **Étape 2** | Enrichissement de **23 taxons OFF existants** (`enrichExisting`) — zéro doublon | −32 lignes (→ ~68) | [ ] À faire |
| **Étape 3** | Ajout des **18 nouveaux taxons culinaires courants** (`addEntries` — Lot 2A) | −38 lignes (→ ~30) | [ ] À faire |
| **Étape 4** | *(Optionnel — selon aval)* Spécialités régionales, gibiers & cocktails (`addEntries` — Lot 2B, **12 entrées**) | −14 lignes (→ ~16) | [ ] À valider |
| **Étape 5** | *(Optionnel — selon aval)* Nettoyage ciblé des ~16 résidus éditoriaux Wikibooks dans les seeds JSON | −16 lignes (→ **0**) | [ ] À valider |

---

## Étape 0 — Outil d'audit et 3 correctifs parseur *(Terminé)*

- [x] Création de `WikibooksClickableAuditRunnerTest.kt` et `tools/audit_wikibooks_clickable.py` (rapport HTML interactif + synthèse Markdown + `--diff`).
- [x] Fix `OcrRegexes.Ingredients.ARTICLE_PREFIX_OPTIONAL_SPACE` : `"6 langoustines (belles)"` → `langoustines` (plus de troncature `ngoustines`).
- [x] Fix `HOMONYM_FOOD_UNITS` + garde-fou `isSpoonOrCupUnitMatch` : `"15 cl café très fort"` → `café` (`en:coffee`), `"3 cl liqueur de café"` → `liqueur de café`, sans faux lien sur `cuillère à café` / `cuil. à café` / `cuillère à soupe`.
- [x] Centralisation de `WORD_TRIM_CHARS` (`®`, `™`, `©`, `«`, `»`, `"`) : `"100 g Maïzena®"` → `Maïzena`.

---

## Étape 1 — Exclusions non-ingrédients (ustensiles & lignes de temps)

**Objectif** : empêcher la création de liens cliquables sur du matériel de cuisine ou des lignes de temps qui figurent dans la section ingrédients Wikibooks, tout en conservant le texte intact à l'écran.

### 1.1 Ustensiles à ajouter dans `app/src/main/res-ocr/values/ocr_shared_non_ingredients.xml`
Respecter strictement l'ordre *Longest Match First* et mettre à jour `vocabulary.md` si nécessaire :
- `piques en bois`
- `autocuiseur`
- `sauteuse`
- `mixeur`
- `jatte`
- `bois` *(vérifier via `--diff` qu'aucun aliment type `"champignons des bois"` / `"fraises des bois"` n'est impacté — sinon exclure uniquement `piques en bois` et `piques`)*

**Recettes concernées (3 lignes)** :
- *Poulet basquaise* : `"1 sauteuse ou un autocuiseur"` → 0 lien
- *Dattes au chorizo et au bacon* : `"Piques en bois"` → 0 lien
- *Boissons/Limonade au citron* : `"1 jatte avec couvercle"` → 0 lien

### 1.2 Lignes de métadonnées de temps dans les ingrédients (`IngredientParser.findCoreIngredientSpansWithIndex`)
Détecter les lignes purement descriptives de durée au format `^(?:préparation|cuisson|repos|attente|marinade|macération)\s*:` (déjà reconnu par `RecipeMetadataParser`) et retourner `emptyList()` (aucun lien cliquable sur `Préparation`, `Cuisson`, `Repos`, `minutes`).

**Recettes concernées (6 lignes)** :
- *Mannala* : `"Préparation : 30 min"`, `"Cuisson : 15 min"`, `"Repos : 120 min"`
- *Tripes à la mode de Caen* : `"Préparation : 30 minutes. Cuisson : 15 heures"`
- *Boulettes de riz gluant aux haricots rouges* : `"Préparation : 20-30 minutes"`, `"Cuisson : 10 minutes"`

### 1.3 Validation Étape 1
- Tests unitaires dans `IngredientParserTest.kt` et `OcrVocabularyLoaderTest.kt`.
- Vérification `audit_wikibooks_clickable.py --diff` (0 régression sur `"fraises des bois"`, `"fruits des bois"`, etc.).

---

## Étape 2 — Enrichissement de 23 taxons OFF existants (`enrichExisting`)

**Objectif** : relier les variantes françaises, codes additifs `E...` et orthographes usuelles aux **taxons déjà présents** dans `off_french_taxonomy.json` — sans créer de doublon canonique.

**Fichiers concernés** :
- `app/src/main/assets/custom_taxonomy_overrides.json` (section `enrichExisting`)
- `app/src/main/java/com/chefinventory/app/data/OpenFoodFactsTaxonomyLoader.kt` (`CURRENT_TAXONOMY_SEED_VERSION`)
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
| 8 | `en:corn-starch` | `amidon de maïs` | `maïzena, maizena` | *Crumble au citron2, Mont-Blanc* |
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
| 23 | `en:white-wine` | `vin blanc` | `blanc d'alsace, vin blanc d'alsace` | *Fleischschnacka* |

> **Point de décision optionnel** : faut-il aussi enrichir `en:rum` (`rhum`) avec la marque `bacardi, bacardi 151` (*Boissons/Cocktails/Zombie*) ?

### Validation Étape 2
- Test d'intégrité `testCustomTaxonomyOverridesAsset_IntegrityAndMergeAgainstOffTaxonomy` + assertions bout-en-bout (`spansOf`, `resolver.resolve`, `searchTaxonomy`).
- `audit_wikibooks_clickable.py --diff` : vérifier la chute d'environ **−32** lignes `UNRESOLVED_CANONICAL`.

---

## Étape 3 — Ajout des 18 nouveaux taxons culinaires courants (`addEntries` — Lot 2A)

**Objectif** : ajouter les ingrédients de cuisine usuels réellement absents de `off_french_taxonomy.json`, chacun rattaché à un parent OFF vérifié afin d'assurer la cohérence hiérarchique du garde-manger (*Que cuisiner*).

| # | `canonicalId` proposé | `cleanName` | `synonyms` | `parentsStr` (vérifié OFF) | Catégorie (`categoryCode`) | Recettes résolues |
|---:|---|---|---|---|---|---|
| 1 | `fr:bouquet-garni` | `bouquet garni` | `bouquets garnis` | `en:herb` | Épicerie & Divers (`10`) | **12 recettes** |
| 2 | `fr:safran` | `safran` | `dose de safran, pistils de safran` | `en:spice` | Épicerie & Divers (`10`) | **6 lignes** (*Bouillabaisse, Risotto, Pastilla, Riz à la Catalane, Pasta con le sarde*) |
| 3 | `fr:saucisse` | `saucisse` | `saucisses, saucisse blanche, saucisses blanches, saucisse de montbéliard, saucisses de montbéliard` | `en:pork-meat` | Viandes Rouges (`4`) | *Riz à la Catalane, Bousale, Choucroute* (×2) |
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

*(19 entrées au total avec `vin paillé` inclus.)*

### Validation Étape 3
- Tests unitaires dans `OpenFoodFactsTaxonomyLoaderTest.kt` et `CanonicalIngredientResolverTest.kt` (notamment `areEquivalent("vin paillé", "vin doux") == true` et `areEquivalent("vin paillé", "vin") == true` en sens enfant→parent, `false` en sens inverse).
- `audit_wikibooks_clickable.py --diff` : vérifier la chute supplémentaire d'environ **−38** lignes `UNRESOLVED_CANONICAL` (et la disparition de `1 dl vin paillé` des troncatures !).

---

## Étape 4 *(Optionnelle — à valider)* — Spécialités régionales, gibiers & cocktails (Lot 2B — 12 entrées)

**Objectif** : couvrir les ingrédients plus spécifiques (gibiers, terroirs régionaux, cocktails) rencontrés dans des recettes Wikibooks particulières.

| # | `canonicalId` proposé | `cleanName` | `synonyms` | `parentsStr` (vérifié OFF) | Catégorie (`categoryCode`) | Recette(s) |
|---:|---|---|---|---|---|---|
| 1 | `fr:faisan` | `faisan` | `faisans` | `en:poultry` | Volailles (`5`) | *Salmis* |
| 2 | `fr:pigeon` | `pigeon` | `pigeons, pigeon ramier, pigeons ramiers, palombe, palombes` | `en:poultry` | Volailles (`5`) | *Salmis, Pastilla* |
| 3 | `fr:becasse` | `bécasse` | `bécasses, becasse, becasses` | `en:poultry` | Volailles (`5`) | *Salmis* |
| 4 | `fr:ventreche` | `ventrèche` | `ventreche` | `en:pork-meat` | Viandes Rouges (`4`) | *Riz à la Catalane* |
| 5 | `fr:pissala` | `pissala` | `null` | `en:anchovy` | Épicerie & Divers (`10`) | *Pissaladière* |
| 6 | `fr:bredes-mafanes` | `brèdes mafanes` | `bredes mafanes, brèdes` | `en:leaf-vegetable` | Fruits & Légumes (`1`) | *Purée aux brèdes mafanes* |
| 7 | `fr:masteilles` | `masteilles` | `masteille` | `en:bread` | Épicerie & Divers (`10`) | *Tarte à masteilles* |
| 8 | `fr:cremovo` | `cremovo` | `null` | `en:liqueur` | Boissons (`9`) | *Mousse au chocolat au cremovo* |
| 9 | `fr:fromage-de-hollande` | `fromage de hollande` | `hollande` | `en:cheese` | Produits Laitiers & Crémerie (`2`) | *Soupe au pistou* |
| 10 | `fr:schnaps` | `schnaps` | `null` | `en:alcohol` | Boissons (`9`) | *Beerawecka* |
| 11 | `fr:aperol` | `aperol` | `aperol spritz` | `en:liqueur` | Boissons (`9`) | *Boissons/Cocktails/Spritz* |
| 12 | `fr:infusion-au-jasmin` | `infusion au jasmin` | `tisane au jasmin` | `en:tea` | Boissons (`9`) | *Soufflé jasmina* |

---

## Étape 5 *(Optionnelle — à valider)* — Nettoyage des ~16 résidus éditoriaux Wikibooks dans les seeds JSON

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
- *Choucroute* & *Choucroute 2* : `"appelées « knacks »"` (commentaire sur les saucisses de Strasbourg)
- *Tarte à l'oignon* : `"1 recette traditionnelle venant d'Alsace"`
- *Lassi sucré* : `"Il est préférable de le servir frais"`, `"passer le tout au mixeur"`
- *Salade de morue* : `"épaisse"` (suite de la ligne précédente)
- *Crème au beurre* : `"parfum"` (note libre)

> **Règle de synchronisation impérative** : toute modification de `seeds/recipes_seed_fr.json` (ou `be`/`it`) impose de régénérer/synchroniser `starter_recipes_seed.json` pour préserver l'invariant `BE + FR + IT == starter_recipes_seed.json` vérifié par `StarterRecipeSeedLoaderTest`.

---

## Versioning & déploiement

- Afin d'éviter de multiples incréments inutiles de `CURRENT_TAXONOMY_SEED_VERSION` :
  - On peut incrémenter `custom_taxonomy_overrides.json` (`version: 4 → 5`) et `CURRENT_TAXONOMY_SEED_VERSION` (`5 → 6`) **une seule fois** à la fin des étapes taxonomiques retenues (Étapes 2, 3, et éventuellement 4).
  - Les étapes seront committées progressivement après validation complète (`Run All Unit Tests` + `audit_wikibooks_clickable.py --diff`).

---

## Points à valider avant lancement du codage

1. **Étape 1** (exclusions ustensiles + lignes `Préparation :` / `Cuisson :` / `Repos :`) : **OK ?**
2. **Étape 2** (23 `enrichExisting` — avec ou sans la marque `bacardi` sur `en:rum` ?) : **OK ?**
3. **Étape 3** (19 `addEntries` Lot 2A + `paillé`/`paille` dans `wine_color_qualifiers`) : **OK ?**
4. **Étape 4** (12 `addEntries` Lot 2B — gibiers, spécialités régionales, cocktails) : **Inclure ou laisser de côté ?**
5. **Étape 5** (nettoyage des ~16 lignes cassées/phrases narratives dans les seeds Wikibooks) : **Inclure ou laisser tel quel ?**
