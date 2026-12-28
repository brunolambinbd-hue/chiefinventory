# Plan d'action — Prise en charge des sous-catégories d'ingrédients (Option 2 : mots-clés + convention sans migration Room)

Ce document détaille la mise en œuvre de l'**Option 2** pour reconnaître, conserver, afficher en gras et ignorer proprement côté métier (*Que cuisiner*, Liste de courses, liens cliquables) les **sous-catégories d'ingrédients** (ex. `Pour la pâte :`, `La pommade (le pistou) :`, `Génoise :`, `Crème mousseline :`, `Pour le beurre d'escargot :`), aussi bien pour les **recettes scannées par OCR**, l'**import Web**, la **saisie manuelle** que les **packs Wikibooks**.

- **Contrainte d'architecture** : **zéro migration Room** (la table `recipe_ingredients` reste inchangée).
- **Principe directeur** : **une seule source de vérité** (`IngredientParser.isIngredientSubHeader`), pilotée par des mots-clés externalisés dans les ressources XML (`res-ocr/values/`), consommée uniformément par l'OCR, le parseur d'ingrédients, l'affichage hypertexte, *Que cuisiner*, la Liste de courses et l'outil d'audit Wikibooks.
- **Exigences de qualité** : ordre *Longest Match First* (`docs/xml_ordering_rules.md`), documentation `vocabulary.md`, 100 % couverture de branches JaCoCo sur les classes modifiées, et vérification de non-régression sur les 347 recettes Wikibooks via `tools/audit_wikibooks_clickable.py --diff`.

---

## Vue d'ensemble des étapes

| Étape | Périmètre | Fichiers principaux | Statut |
|---|---|---|---|
| **Étape 1** | Vocabulaire XML & prédicat unique `isIngredientSubHeader` avec garde-fous stricts | `ocr_step3_ingredient_sub_headers.xml`, `OcrVocabulary.kt`, `OcrVocabularyLoader.kt`, `IngredientParser.kt`, `vocabulary.md` + tests | [x] Terminé |
| **Étape 2** | Branchement pipeline OCR (`Ocr1Corrector`, `Ocr3Categorizer*`, `Ocr4Merger`, `Ocr4MergerIngredientSplitter`) | `Ocr1Corrector.kt`, `Ocr3Categorizer3_BlockC_Reappearance.kt`, `Ocr3Categorizer5_BlockE_Dispatch.kt`, `Ocr4Merger.kt`, `Ocr4MergerIngredientSplitter.kt` + tests | [x] Terminé |
| **Étape 3** | Persistance intacte & mise en forme visuelle (gras, sans lien cliquable) | `IngredientParser.kt`, `RecipeShoppingBeautifier.kt`, `OcrIngredientSpannableFormatter.kt`, `EditRecipeActivity.kt` + tests | [x] Terminé |
| **Étape 4** | Filtrage métier *Que cuisiner*, Liste de courses & Audit Wikibooks | `MatchRecipeInventoryEngine.kt`, `RecipeShoppingPlanner.kt`, `WikibooksClickableAuditRunnerTest.kt`, `audit_wikibooks_clickable.py` + tests | [x] Terminé |
| **Étape 5** | Restauration ciblée de **37 sous-catégories culinaires** dans **19 recettes** des packs Wikibooks + synchro `starter_recipes_seed.json` | `recipes_seed_be/fr/it.json`, `starter_recipes_seed.json`, `StarterRecipeSeedLoaderTest.kt` | [x] Terminé |

---

## Étape 1 — Vocabulaire XML & prédicat unique `IngredientParser.isIngredientSubHeader` *(Terminé)*

**Objectif** : élargir la reconnaissance au-delà des 13 phrases fixes `Pour ...` tout en garantissant **0 faux positif** sur les vrais ingrédients.

### 1.1 Ressource XML (`app/src/main/res-ocr/values/ocr_step3_ingredient_sub_headers.xml`)
- Conserver `ingredient_sub_headers` (13 expressions `Pour ...` existantes, triées *Longest Match First*) pour la rétrocompatibilité stricte des tests existants.
- Ajouter un second tableau dédié **`ingredient_sub_header_keywords`** (trié *Longest Match First*) listant les noyaux culinaires de sous-sections utilisés dans les livres de cuisine et Wikibooks :
  - Préparations de base / pâtes : `pâte à crêpes`, `pâte à nouilles`, `pâte feuilletée`, `pâte brisée`, `pâte levée`, `pâte sablée`, `pâte sucrée`, `pâte`, `biscuit`, `génoise`, `crumble`, `streusel`, `appareil`, `base`
  - Sauces, crèmes & garnitures : `beurre d'escargot`, `crème mousseline`, `crème pâtissière`, `crème anglaise`, `crème chantilly`, `court-bouillon`, `accompagnement`, `vinaigrette`, `gremolata`, `béchamel`, `garniture`, `décoration`, `marinade`, `mousseline`, `chantilly`, `meringue`, `pommade`, `glaçage`, `nappage`, `finition`, `dressage`, `bouillon`, `ganache`, `croûtons`, `croutons`, `service`, `montage`, `rouille`, `pistou`, `farce`, `sauce`, `sirop`, `pesto`, `soupe`, `crème`, `glace`
  - Coupes / blocs structurels : `ingrédients facultatifs`, `facultatif`, `optionnel`, `variante`, `légumes`, `viande`, `poissons`, `fruits`
- Brancher `ingredientSubHeaderKeywords: List<String>` dans `OcrVocabulary` et `OcrVocabularyLoader`, et documenter le tableau dans `vocabulary.md`.

### 1.2 Règle de détection centralisée `IngredientParser.isIngredientSubHeader(line, vocabulary)`
Une ligne est reconnue comme **sous-catégorie d'ingrédients** si et seulement si :
1. **Garde-fous de rejet immédiat** :
   - ligne vide ou trop longue (`> 55` caractères — rejette les paragraphes narratifs/historiques comme *Tarte à masteilles* ou *Salmis*) ;
   - commence par un chiffre, une fraction Unicode (`½`, `¼`, `¾`) ou un quantifieur numérique (`200 g de pâte...`, `1 pâte brisée`, `10 cl de sirop...`) ;
   - ligne de métadonnées de temps (`isTimeMetadataLine(line)` : `Préparation : 30 min`, `Cuisson : 15 min`, etc.) ;
   - ligne d'ingrédient avec `:` au **milieu** suivi d'une quantité ou d'ingrédients (`pastis : 2,5 cl`, `Marinade : huile d'olive, thym`, `herbe de provence: thym, romarin`).
2. **Motifs d'acceptation (au moins un requis)** :
   - **Motif A — Préfixe `Pour` + article défini (`Pour le/la/les/l'`)** : la ligne nettoyée correspond à `^pour\s+(?:la\s+|le\s+|les\s+|l')` (ex. `Pour la pâte`, `Pour la sauce :`, `Pour les crêpes`, `Pour l'accompagnement`, `Pour le pistou :`, `Pour le beurre d'escargot :`) **ou** correspond exactement à un élément de `ingredient_sub_headers` (avec ou sans `:` / `.` final) — rejette ainsi les compléments d'usage sans article (`Pour wok (avec soja)`, `Pour friture`) et les couverts (`Pour 4 personnes`) ;
   - **Motif B — Sous-titre court terminé par `:`** : la ligne brute trimmée se termine par `:` (ex. `La pommade (le pistou) :`, `Génoise :`, `Crème mousseline :`, `Pâte levée :`, `Farce :`, `Variante A :`, `Facultatif :`) **et** contient un mot-clé entier (insensible aux accents/casse) de `ingredient_sub_header_keywords` ;
   - **Motif C — Syntaxe Wiki explicite** : ligne entourée de `=== ... ===` (ou `==== ... ====`) courte (`<= 55` caractères) contenant un mot-clé de sous-section ou commençant par `Pour ` (hors `Ustensiles`, `Conseil`, `Voir aussi`, `Astuce`).

### 1.3 Tests unitaires Étape 1
- `OcrVocabularyLoaderTest` & `OcrVocabularyTest` : chargement de `ingredient_sub_header_keywords` + vérification stricte de l'ordre *Longest Match First*.
- `IngredientParserTest` :
  - Positifs : `Pour la pâte`, `Pour la sauce :`, `La pommade (le pistou) :`, `Génoise :`, `Crème mousseline :`, `Pâte à crêpes :`, `Variante A :`, `Facultatif :`, `=== Pour la gremolata ===`.
  - Négatifs (garde-fous) : `1 pâte brisée`, `200 g de sauce tomate`, `10 cl de sirop d'érable`, `crème fraîche`, `pâte feuilletée`, `pastis : 2,5 cl`, `Marinade : huile d'olive, thym`, `herbe de provence: thym, romarin`, `Préparation : 30 min`, paragraphe > 55 caractères finissant par `:`, `Ustensiles :`.
  - `findCoreIngredientSpansWithIndex` retourne `emptyList()` sur tous les positifs (0 lien cliquable sur `pistou`, `beurre`, `pâte`, `crème`… dans un sous-titre).

---

## Étape 2 — Branchement unifié dans le pipeline OCR *(Terminé)*

**Objectif** : permettre à l'OCR de livres/magazines de reconnaître et préserver intactes toutes les sous-catégories détectées par `IngredientParser.isIngredientSubHeader` (et pas seulement les 13 phrases `Pour ...`).

### Changements ciblés
- [Ocr1Corrector.kt](file:///C:/Users/bruno/AndroidStudioProjects/ChiefInventory/app/src/main/java/com/chefinventory/app/utils/Ocr1Corrector.kt) : préservation du `:` final **uniquement lorsqu'il est nécessaire à l'identification de la sous-catégorie** (`La pommade (le pistou) :`, `Génoise :`, `Crème mousseline :`), tout en continuant à décaper le `:` sur `Pour la garniture :` → `Pour la garniture` (déjà reconnu sans `:`) et sur les ingrédients ordinaires (`200 ml d'eau:`).
- [Ocr3Categorizer3_BlockC_Reappearance.kt](file:///C:/Users/bruno/AndroidStudioProjects/ChiefInventory/app/src/main/java/com/chefinventory/app/utils/Ocr3Categorizer3_BlockC_Reappearance.kt) : délégation à `!containsAction && IngredientParser.isIngredientSubHeader(workingLine, vocabulary)` (garde-fou `!containsAction` pour ne jamais rebasculer une instruction `"Pour la sauce, mélangez bien."` vers les ingrédients).
- [Ocr3Categorizer5_BlockE_Dispatch.kt](file:///C:/Users/bruno/AndroidStudioProjects/ChiefInventory/app/src/main/java/com/chefinventory/app/utils/Ocr3Categorizer5_BlockE_Dispatch.kt) : même délégation pour ne pas extraire de faux mots-clés d'ingrédients depuis un sous-titre (`La pommade (le pistou) :`, `Garniture :`, `Génoise :`).
- [Ocr4Merger.kt](file:///C:/Users/bruno/AndroidStudioProjects/ChiefInventory/app/src/main/java/com/chefinventory/app/utils/Ocr4Merger.kt) & [Ocr4MergerIngredientSplitter.kt](file:///C:/Users/bruno/AndroidStudioProjects/ChiefInventory/app/src/main/java/com/chefinventory/app/utils/Ocr4MergerIngredientSplitter.kt) : blocage de fusion dans les deux sens (`!isCurrentSubHeader && !isNextSubHeader`) et protection précoce dans `splitCombinedIngredients` pour conserver la ligne et son `:` intact.

### Validation Étape 2 *(Terminé)*
- Tests unitaires dédiés ajoutés dans `Ocr1CorrectorTest`, `Ocr3Categorizer3_BlockC_ReappearanceTest`, `Ocr3Categorizer5_BlockE_DispatchTest` et `Ocr4MergerTest` : **65/65 passés** + non-régression complète vérifiée sur les **778** tests OCR existants.

---

## Étape 3 — Persistance intacte & mise en forme visuelle (gras sans lien cliquable) *(Terminé)*

**Objectif** : garantir que le cycle **Affichage → Édition → Sauvegarde Room → Ré-ouverture** conserve intact le texte du sous-titre (sans déplacer les parenthèses ni découper la ligne) et le distingue visuellement en **gras**.

### Changements ciblés
1. **[IngredientParser.kt](file:///C:/Users/bruno/AndroidStudioProjects/ChiefInventory/app/src/main/java/com/chefinventory/app/utils/IngredientParser.kt)** (`normalizeSubHeaderForStorage`) :
   - Retire proprement les balises Wiki (`=== Pour la gremolata ===` → `"Pour la gremolata :"`, `=== Pâte ===` → `"Pâte :"`) en garantissant un `:` final pour la relecture, et préserve intacte toute sous-catégorie standard (`"La pommade (le pistou) :"`).
2. **[RecipeShoppingBeautifier.kt](file:///C:/Users/bruno/AndroidStudioProjects/ChiefInventory/app/src/main/java/com/chefinventory/app/utils/RecipeShoppingBeautifier.kt)** (`loadVocabularySafely`, `parseToRecipeIngredients`, `parseToRecipeIngredient`, `beautifyRecipeIngredient`) :
   - Détecte `IngredientParser.isIngredientSubHeader` en amont de tout découpage ou extraction de parenthèses/unités et retourne un `RecipeIngredient(quantityRequired = null, unit = null, supplementalInfo = null)` intact.
3. **[OcrIngredientSpannableFormatter.kt](file:///C:/Users/bruno/AndroidStudioProjects/ChiefInventory/app/src/main/java/com/chefinventory/app/utils/OcrIngredientSpannableFormatter.kt)** :
   - Applique `StyleSpan(Typeface.BOLD)` sur toute ligne reconnue par `IngredientParser.isIngredientSubHeader`, sans créer aucun `ClickableSpan`.
4. **[EditRecipeActivity.kt](file:///C:/Users/bruno/AndroidStudioProjects/ChiefInventory/app/src/main/java/com/chefinventory/app/ui/actvity/EditRecipeActivity.kt)** :
   - `formatIngredientForDisplay` restitue déjà intact tout sous-titre (`quantityRequired = null`, `unit = null`, `supplementalInfo = null`).

### Validation Étape 3 *(Terminé)*
- Tests unitaires dans `RecipeShoppingBeautifierTest` et `OcrIngredientSpannableFormatterTest` (+ `IngredientParserTest`, `EditRecipeActivityImagePersistenceTest`) : **102/102 passés** (0 échec).

---

## Étape 4 — Filtrage métier (*Que cuisiner*, Liste de courses & Audit Wikibooks) *(Terminé)*

**Objectif** : corriger le bug actuel où un sous-titre présent dans `recipe_ingredients` fausse le score de faisabilité et se retrouve dans la liste de courses.

### Changements ciblés
1. **[MatchRecipeInventoryEngine.kt](file:///C:/Users/bruno/AndroidStudioProjects/ChiefInventory/app/src/main/java/com/chefinventory/app/utils/MatchRecipeInventoryEngine.kt)** (`isSubHeaderIngredient`, `evaluateRecipesFeasibility`) :
   - Ajout du prédicat interne `isSubHeaderIngredient(req, vocab)` filtrant `requiredList` dès que `req.quantityRequired == null && req.unit.isNullOrBlank() && IngredientParser.isIngredientSubHeader(req.ingredientName, vocab)`.
   - `totalRequired`, `totalInStock`, `matchPercentage`, `missingIngredients` et `missingRecipeIngredients` ignorent désormais systématiquement les sous-catégories.
2. **[RecipeShoppingPlanner.kt](file:///C:/Users/bruno/AndroidStudioProjects/ChiefInventory/app/src/main/java/com/chefinventory/app/utils/RecipeShoppingPlanner.kt)** :
   - `buildPlan` hérite du filtrage via `MatchRecipeInventoryEngine.evaluateRecipesFeasibility`, et `buildItemsToInsert` applique le même garde-fou défensif en entrée.
3. **Outil d'audit Wikibooks** ([WikibooksClickableAuditRunnerTest.kt](file:///C:/Users/bruno/AndroidStudioProjects/ChiefInventory/app/src/test/java/com/chefinventory/app/audit/WikibooksClickableAuditRunnerTest.kt) + [audit_wikibooks_clickable.py](file:///C:/Users/bruno/AndroidStudioProjects/ChiefInventory/tools/audit_wikibooks_clickable.py)) :
   - Export du booléen `isSubHeader` directement calculé par `IngredientParser.isIngredientSubHeader(displayLine, vocabulary)` et exploité côté Python pour classer les sous-catégories en `NO_SPAN_EXCLUDED`.

### Validation Étape 4 *(Terminé)*
- `MatchRecipeInventoryEngineTypeBTest` + `MatchRecipeInventoryEngineRuleTest` + `RecipeShoppingPlannerTest` : **28/28 passés** (faisabilité 100 % / 50 %, 0 sous-titre dans les candidats ni dans les insertions panier, couverture de branches).
- `audit_wikibooks_clickable.py --diff` : **0 régression** sur les 347 recettes Wikibooks (2 812 lignes).

---

## Étape 5 — Restauration ciblée dans les seeds Wikibooks *(Terminé)*

**Réalisation** : restauration de **37 sous-catégories culinaires** dans **19 recettes** réparties sur les 3 packs (`recipes_seed_be.json` : 3 recettes, `recipes_seed_it.json` : 4 recettes, `recipes_seed_fr.json` : 12 recettes) et resynchronisation exacte `BE + FR + IT == starter_recipes_seed.json` (347 recettes) :
- **Pack BE (3)** : *Cougnou* (`Ingrédients facultatifs :`), *Glace aux spéculoos* (`Variante A :`, `Variante B :`), *Tarte au riz* (`Pâte levée :`, `Pour le riz au lait :`).
- **Pack IT (4)** : *Osso bucco* (`Pour la gremolata :`), *Pizza au tofu et aux champignons2* (`Pâte :`, `Garniture :`), *Pasta con le sarde* (`Facultatif :`), *Calzone* (`Pour la pâte :`, `Pour la farce :`).
- **Pack FR (12)** : *Escargot de Bourgogne* (`Pour le court-bouillon :`, `Pour le beurre d'escargot :`), *Ficelle picarde* (`Pâte à crêpes :`, `Pour la garniture :`), *Pot-au-feu* (`Légumes :`), *Bouillabaisse* (`Soupe :`, `Pour la bouillabaisse :`, `Rouille :`), *Soupe au pistou* (`La pommade (le pistou) :`), *Fleischschnacka* (`Pâte à nouilles :`, `Pour la farce :`), *Kig ha farz* (`Viande :`, `Légumes :`, `Farz :`), *Vitréais* (`Biscuit aux amandes :`, `Pour les pommes :`, `Finition :`), *Brioche* (`Variante 1 :`, `Variante 2 :`), *Cake citron-orange* (`Pâte et farce :`, `Glaçage :`), *Fraisier* (`Génoise :`, `Crème mousseline :`, `Sirop :`, `Décoration :`), *Ganache* (`Arôme (au choix, facultatif) :`).

### Validation Étape 5 *(Terminé)*
- `StarterRecipeSeedLoaderTest` (**22/22 passés**) : invariant `BE + FR + IT == starter_recipes_seed.json`, vérification que toute ligne terminée par `:` dans les 347 seeds est reconnue par `IngredientParser.isIngredientSubHeader`, et test bout-en-bout sur *Soupe au pistou* (persistance intacte, mise en gras `Typeface.BOLD` sans lien cliquable, exclusion dans `MatchRecipeInventoryEngine`).
- `audit_wikibooks_clickable.py --diff` : les 37 sous-catégories restaurées apparaissent en `NO_SPAN_EXCLUDED` (`18` → **`55`**), `NO_SPAN_UNEXPECTED = 0`, `TEXT_QUALITY = 0`, **0 régression**.
