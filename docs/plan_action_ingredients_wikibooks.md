# Plan d'action — Reconnaissance des ingrédients & qualité des recettes Wikibooks

> **Principe d'exécution** : progression incrémentale **du plus simple au plus complexe** (données seeds → exclusions & beautify → parser d'ingrédients → unités contextuelles → composés multi-mots → overlay de taxonomie OFF → seeding versionné, DAO & caches).  
> **Règle de validation** : exécuter **l'intégralité de la suite de tests unitaires** (`:app:testDebugUnitTest`) à la fin de **chaque étape** avant de passer à la suivante.

---

## Synthèse des 39 points couverts

| Catégorie | Points issus des retours terrain | Étape cible |
|---|---|---|
| **Beautify Wikibooks** | `cuiller(s)` → `cuillère(s)`, suppression des `...` / `…` en fin de texte | Étape 1 |
| **Non-ingrédients & ustensiles (non cliquables)** | `Goût` n'est pas un ingrédient ; `Grès` (`pot en grès`), `linge`, `doseur`, `casserole`, `dame-jeanne`, `bouteilles` **conservés dans le texte** de la section ingrédients, mais **sans lien cliquable** | Étape 2 |
| **Bug `nameStartInLine` & états** | `Petits pois`, `Petits pois écossés`, **ingrédients râpés** (`râpé/râpée/râpés/râpées`), **ingrédients séchés** (`séché/séchée/séchés/séchées`, `sec/sèche/secs/sèches`), `Menthe verte séchée`, `Haricots blancs secs`, `Pain rassis`, `Lard cru` | Étape 3 (+ Étapes 6–7) |
| **Unité contextuelle** | `Noisette` peut être une unité (`une noisette de beurre`) sans casser le fruit à coque (`10 noisettes toastées`) | Étape 4 |
| **Composés en 1 seul lien** | `Levure de vin`, `Alcool de fraise`, `Liqueur d'anis`, `Bouillon de légumes`, `Fleurs de courgettes`, `Hachis de porc`, `Poitrine de lard`, `Baie de genévrier`, `Fécule de maïs`, `Farine de froment`, `Lait de coco` (5.1) ; `Gelée au Madère`, `Concassé de tomates`, `Fromage mozzarella`, `Noix muscade` (5.2) | Étape 5.1 & 5.2 (+ Étapes 6–7) |
| **Overlay taxonomie OFF (données & fusion pure)** | Enrichissement de 16 taxons OFF existants (`Sucre roux`, `Sucre complet`, `Sucre cristallisé`, `Farine de froment`, `Farine de blé noir`, `Fécule de maïs`, `Levure boulangère`, `Levure sèche de boulanger`, `Noix muscade`, `Concassé de tomates`, `Hachis de porc`, `Fromage mozzarella`, `Jambon fumé`, `Lait de coco`, `Bouillon de légumes`, `Baie de genévrier`) + 20 nouveaux taxons absents d'OFF (`Sucre gélifiant`, `Bicarbonate de soude`, `Jambon blanc`, `Mozzarella di bufala`, `Fleurs de courgettes`, `Pain rassis`, `Levure de vin`, `Liqueur d'anis`, `Alcool de fraise`, `Gelée au madère`, `Poitrine de lard`, `Lard cru`, `Menthe verte séchée`, `Haricots blancs secs`, + râpés/séchés) | Étape 6 |
| **Seeding versionné, DAO & caches** | Mise à jour automatique sur smartphones déjà installés (`TAXONOMY_SEED_VERSION`), recherche DAO sur `synonyms`, exposition des synonymes FR dans `offTaxonomyList`, invalidation des caches RAM & bilan complet des 39 points | Étape 7 |

---

## Étape 1 — Beautify de la lecture Wikibooks *(très simple, risque minimal)*

- [x] **Statut** : Terminé

### Objectifs
1. **Beautify `cuiller` → `cuillère` (et `cuillers` → `cuillères`) à la lecture** :
   - Normaliser `\bcuiller\b` → `cuillère` et `\bcuillers\b` → `cuillères` (en préservant la casse initiale et sans altérer `cuillerée(s)`) dans `StarterRecipeSeedLoader.kt` (ingrédients et instructions lus depuis les seeds) et dans `RecipeShoppingBeautifier.kt` (champs `unit`, `ingredientName`, `supplementalInfo`).
2. **Suppression des points de suspension `...` et `…` (`\u2026`) en fin de texte** :
   - Étendre `TRAILING_PUNCTUATION_CHARS` / le nettoyage terminal de `RecipeShoppingBeautifier.kt` et `StarterRecipeSeedLoader.kt` pour supprimer les `...` et `…` en fin de ligne d'ingrédient et d'instruction.
3. *(Principe conservé)* : ne **pas** supprimer les lignes de matériel (ex. `Un pot en grès`, `Un linge propre`, `Un verre doseur`, `Une casserole`) du texte des recettes Wikibooks ; seul le lien cliquable est désactivé à l'Étape 2.

### Recettes Wikibooks retenues comme base de test
1. **`Compote d'abricots`** (`app/src/main/assets/seeds/recipes_seed_fr.json`, L5467–5494) — combine à la fois **`cuiller`** et **`…`** en fin de ligne :
   - `"100 ml/3 cuiller à soupe d'eau"` → `cuillère`
   - `"éventuellement un peu de cannelle : 1 bâton ou une cuiller à café en poudre"` → `cuillère`
   - `"de la menthe…"` → `"de la menthe"` (sans `…`)
2. **`Gosettes aux pommes`** (`app/src/main/assets/seeds/recipes_seed_be.json`, L280–308) — unités structurées avec `cuiller` :
   - `"1 cuiller à café de cannelle en poudre"`, `"1 cuiller à soupe de farine de blé"`, `"1 cuiller à soupe de lait"`, `"1/2 cuiller à café de sucre semoule"` → unité normalisée en `cuillère à café` / `cuillère à soupe`.
3. Cas complémentaires : pluriel `"6 cuillers à soupe d'huile d'olive"` (`Ratatouille2` / `recipes_seed_fr.json`), instruction `"Soulever la pâte à la cuiller."` (`Brioche`), `"1 cuillerée à café"` préservé, et fin de phrase avec `"..."` ASCII.

### Fichiers concernés
- `app/src/main/java/com/chefinventory/app/utils/StarterRecipeSeedLoader.kt`
- `app/src/main/java/com/chefinventory/app/utils/RecipeShoppingBeautifier.kt`
- *(Optionnel, selon choix)* : nettoyage identique dans `tools/generate_seed_recipes_json.py`

### Validation
- Nouveaux tests unitaires dans `StarterRecipeSeedLoaderTest.kt` (chargés directement depuis les assets réels `recipes_seed_fr.json` → `Compote d'abricots` et `recipes_seed_be.json` → `Gosettes aux pommes`) et `RecipeShoppingBeautifierTest.kt`.
- Exécution complète : `:app:testDebugUnitTest`.

---

## Étape 2 — Désactiver les liens cliquables sur les non-ingrédients & ustensiles (`Goût`, `Grès`, `linge`, `doseur`, `casserole`)

- [x] **Statut** : Terminé

### Objectifs
1. **Conserver intégralement le texte** de la section ingrédients (ex. `Un pot en grès`, `Un linge propre`, `Un verre doseur`, `Une dame-jeanne`, `Une casserole`, `Des bouteilles`), tout en empêchant `IngredientParser.findCoreIngredientSpansWithIndex` de créer un lien cliquable sur les ustensiles et mots de contexte non-alimentaires.
2. **Stockage 100 % data-driven dans un fichier XML dédié** :
   - **Fichier XML** : `app/src/main/res-ocr/values/ocr_shared_non_ingredients.xml`
   - **Tableau XML** : `<string-array name="non_ingredient_span_exclusions">` (trié par longueur décroissante selon `docs/xml_ordering_rules.md`)
   - **Contenu initial** :
     - *Ustensiles / matériel* : `dame-jeanne`, `thermomètre`, `bouteilles`, `bouteille`, `casserole`, `passoire`, `saladier`, `torchon`, `doseur`, `mixeur`, `moule`, `poêle`, `linge`, `tamis`, `grès`
     - *Mots de contexte non-alimentaires* : `assaisonnement`, `facultatif`, `suivant`, `propre`, `selon`, `votre`, `goûts`, `gouts`, `goût`, `gout`
   - **Pourquoi un fichier dédié (et non `ocr_step3_ingredient_exclusions.xml`)** : `ingredient_semantic_exclusions` est utilisé par `Ocr3CategorizerIngredientDetector.cleanIngredientSemantics(...)` pour **supprimer** des mots du texte OCR, alors que `non_ingredient_span_exclusions` **préserve le texte intact** et désactive uniquement la création de `ClickableSpan` dans `IngredientParser`.
   - **Intégration `OcrVocabulary` (procédure `vocabulary.md`)** : propriété `nonIngredientSpanExclusions: List<String> = emptyList()` dans `OcrVocabulary.kt`, chargement dans `OcrVocabulary.fromResources` et `OcrVocabularyLoader.loadFromProjectResources`, assertion dans `OcrVocabularyLoaderTest.kt`.
3. Corriger deux effets de bord dans `findWordByWordFallbackSpansNormalized` (`IngredientParser.kt`) :
   - Éviter les faux matchs en sous-chaîne sur `cleanItem.contains(cleanWAccent)` (ex. `"gout"` qui matchait `"goutte"` ou `"ragoût"`).
   - Empêcher le fallback ultime (`if (spans.isEmpty())`) de créer un lien cliquable sur un mot appartenant à `nonIngredientSpanExclusions`.
4. **Documentation** : documenter `app/src/main/res-ocr/values/ocr_shared_non_ingredients.xml` et le tableau `non_ingredient_span_exclusions` dans `vocabulary.md`.

### Recettes Wikibooks retenues comme base de test
1. **`Vin de rhubarbe`** (`app/src/main/assets/seeds/recipes_seed_fr.json`, L7336–7355) — réunit les ustensiles aux côtés de vrais ingrédients :
   - Liens attendus sur les vrais ingrédients : `"Des jeunes tiges de rhubarbe"` → `rhubarbe`, `"4 litres d'eau"` → `eau`, `"2,5 kg de sucre"` → `sucre`.
   - Texte conservé mais **0 lien cliquable** sur : `"Un pot en grès"`, `"Un linge propre"`, `"Un verre doseur"`, `"Une dame-jeanne"`, `"Une casserole"`, `"Des bouteilles"`.
2. **`Gratin de potiron`**, **`Flan aux œufs au chocolat`** et **`Carrés de céréales de riz soufflé à la guimauve`** (`recipes_seed_fr.json`) — `"goût"` à côté d'un vrai ingrédient :
   - `"poivre (suivant goût)"` → lien uniquement sur `poivre` (jamais `goût`).
   - `"zestes de citron selon goût"` → lien uniquement sur `zestes de citron` (jamais `goût`).
   - `"extrait de vanille au goût"` → lien uniquement sur `extrait de vanille` (jamais `goût`).
3. **`Salade russe au poulet`** et **`Pan bagnat`** (`recipes_seed_fr.json`) — cas limites `goût` / `gouts` sans accent :
   - `"assaisonnement suivant le goût"` → aucun lien sur `goût`.
   - `"4 filets d'anchois au sel (suivant les gouts)"` → aucun lien sur `gouts` / `suivant`.

### Fichiers concernés
- `app/src/main/res-ocr/values/ocr_shared_non_ingredients.xml` *(nouveau)*
- `app/src/main/java/com/chefinventory/app/utils/OcrVocabulary.kt`
- `app/src/main/java/com/chefinventory/app/utils/OcrVocabularyLoader.kt`
- `app/src/main/java/com/chefinventory/app/utils/IngredientParser.kt`
- `vocabulary.md` *(documentation du nouveau fichier XML et de son rôle)*

### Validation
- Tests unitaires dans `IngredientParserTest.kt` / `StarterRecipeSeedLoaderTest.kt` (chargés directement depuis les vraies recettes Wikibooks de `recipes_seed_fr.json`), `OcrVocabularyLoaderTest.kt` et `OcrVocabularyTest.kt`.
- Exécution complète : `:app:testDebugUnitTest`.

---

## Étape 3 — Bug `nameStartInLine` (`Petits pois`) & gestion des ingrédients **râpés** et **séchés**

- [x] **Statut** : Terminé

### Objectifs
1. **Corriger `nameStartInLine` dans `IngredientParser.findCoreIngredientSpansWithIndex`** :
   - Aujourd'hui, `cleanNameWords` élimine `"petits"` (modificateur de taille), ce qui décale `nameStartInLine` sur `"pois"` et empêche `"petits pois"` (pourtant présent dans OFF `en:garden-peas`) de matcher en entier.
   - Autoriser le démarrage de la recherche dictionnaire dès le début de `parsed.name` afin que tout composé du dictionnaire débutant par un adjectif (`petits pois`, `gros sel`, `fines herbes`, `jeunes pousses`…) soit reconnu intégralement.
2. **Traiter proprement les ingrédients râpés (`râpé`, `râpée`, `râpés`, `râpées`)** :
   - Vérifier la gestion de la forme avec et sans accent (`râpé`/`rape`…) dans `ocr_shared_modifiers.xml` et `IngredientParser.kt`.
   - Garantir que :
     - pour un ingrédient préparé à la maison (`"2 carottes râpées"`, `"noix de muscade râpée"`, `"gingembre râpé"`), le lien pointe sur l'ingrédient sans créer de faux lien sur `"râpé(e)(s)"` ;
     - pour un produit acheté râpé présent dans le dictionnaire/taxonomie (`"fromage râpé"`, `"gruyère râpé"`, `"emmental râpé"`, `"parmesan râpé"`, `"noix de coco râpée"`), l'expression complète soit reconnue si elle existe dans le dictionnaire (et correctement reliée dans `CanonicalIngredientResolver`).
3. **Traiter proprement les ingrédients séchés (`séché`, `séchée`, `séchés`, `séchées`, `sec`, `sèche`, `secs`, `sèches`, `écossé(e)(s)`)** :
   - Ajouter `écossé/écossée/écossés/écossées` et `séché/séchée/séchés/séchées` aux modificateurs de préparation (`ocr_shared_modifiers.xml`) afin qu'ils ne génèrent jamais de faux lien isolé (ex. sur `"séchée"` ou `"écossés"`).
   - Préserver la priorité du **dictionnaire exact** (Longest Match First) afin que les produits séchés distincts en rayon (`menthe verte séchée`, `haricots blancs secs`, `tomates séchées`, `raisins secs`, `abricots secs`, `champignons séchés`, `levure sèche de boulanger`) soient reconnus en un seul bloc dès qu'ils figurent dans la taxonomie (Étape 6).

### Recettes Wikibooks retenues comme base de test
1. **`Soupe minestrone`** (`app/src/main/assets/seeds/recipes_seed_it.json`) — combine **`petits pois`** et **`haricots blancs secs`** :
   - `"150 g de petits pois"` → span complet **`petits pois`** (au lieu de `pois` seul).
   - `"150 g de haricots blancs secs"` → span **`haricots blancs`** (jamais de faux lien sur `secs`).
2. **`Riz à la Catalane`** (`app/src/main/assets/seeds/recipes_seed_fr.json`) — **`petits pois écossés`** :
   - `"100 g de petits pois écossés"` → span complet **`petits pois`**, aucun faux lien sur `écossés`.
3. **`Chou-fleur à la crème`** (`recipes_seed_fr.json`) — combine **`Gros sel`** (adjectif initial) et **`emmental râpé`** :
   - `"Gros sel"` → span complet **`Gros sel`** (au lieu de `sel` seul).
   - `"100 g emmental râpé"` → span sur `emmental` (jamais de faux lien isolé sur `râpé`).
4. **`Ficelle picarde`**, **`Blettes à la voironnaise`**, **`Boissons/Cocktails/Hypocras`** et **`Melsa`** (`recipes_seed_fr.json`) — **ingrédients râpés** (avec et sans accent `rapé`) :
   - `"200 g de fromage râpé"` (*Ficelle picarde*), `"50 g de gruyère râpé"` (*Blettes à la voironnaise*) → pas de faux lien autonome sur `râpé`.
   - `"2 cuillères à soupe de gingembre frais râpé"`, `"1 cuillère à café de noix de muscade râpée"` (*Hypocras*) → liens sur `gingembre` / `noix de muscade râpée` sans lien parasite sur `râpé`/`râpée`.
   - `"100 g ou plus de pain rapé"` (*Melsa*) → forme sans accent `rapé` : lien sur `pain`, jamais sur `rapé`.
5. **`Boissons/Doré`**, **`Fromage blanc aux fruits`** (`recipes_seed_fr.json`) et **`Pizza Calzone aux aubergines`** (`recipes_seed_it.json`) — **ingrédients séchés / secs** :
   - `"1 cuillère à café de menthe verte séchée et réduite en poudre"` (*Boissons/Doré*) → lien sur `menthe verte`, jamais de faux lien sur `séchée`.
   - `"4 gros pruneaux séchés"`, `"4 dattes séchées"`, `"2 figues séchées"`, `"1 cuillère à soupe de raisins secs blonds"` (*Fromage blanc aux fruits*) → liens sur `pruneaux`, `dattes`, `figues`, `raisins secs`, jamais de faux lien isolé sur `séchés` / `séchées`.
   - `"50 g de tomates séchées"` (*Pizza Calzone aux aubergines*) → lien sur `tomates`, jamais de faux lien isolé sur `séchées` (sera promu en `tomates séchées` à l'Étape 6).

### Fichiers concernés
- `app/src/main/java/com/chefinventory/app/utils/IngredientParser.kt`
- `app/src/main/res-ocr/values/ocr_shared_modifiers.xml`

### Validation
- Tests unitaires dans `StarterRecipeSeedLoaderTest.kt` (chargés directement depuis les vraies recettes Wikibooks ci-dessus avec la taxonomie OFF) et tests d'isolation dans `IngredientParserTest.kt`.
- Exécution complète : `:app:testDebugUnitTest`.

---

## Étape 4 — `Noisette` comme unité culinaire contextuelle

- [x] **Statut** : Terminé

### Objectifs
- Permettre la reconnaissance de `noisette` / `noisettes` comme **unité de mesure** uniquement en contexte **`<quantité/article> noisette(s) de/d' <aliment>`** (ex. `"1 noisette de beurre"`, `"Une noisette de curry en pot"`, `"quelques noisettes de beurre"`).
- Préserver intégralement **`noisette` comme ingrédient** (fruit à coque) dans tous les autres contextes (`"10 noisettes toastées"`, `"100 g de noisettes"`, `"huile de noisette"`, `"poudre de noisettes"`, `"noisette du Piémont"`).
- Aligner le même garde-fou contextuel (`IngredientParser.isContextualFoodUnitValid`) pour `noix` (`"1 noix de beurre"`, `"1 grosse noix de mie de pain"`, `"1 noix de levure de boulangerie"` vs `"100 g de noix"`, `"Noix de muscade"`, `"noix de pécan"`, `"noix de coco"`, `"huile de noix"`), tout en excluant `noisette(s)` et `noix` de `ignoreModifiers` / `NON_UNIT_FOOD_WORDS` / `titleWordsToKeep`.

### Recettes Wikibooks retenues comme base de test
1. **`Curry d'aubergines`** (`app/src/main/assets/seeds/recipes_seed_fr.json`) — **`noisette` comme unité** :
   - `"Une noisette de curry en pot"` → `qty = 1.0`, `unit = "noisette"`, `ingredientName = "curry en pot"`, seul `"curry"` cliquable (aucun lien sur `"noisette"`).
2. **`Sauce Romesco`**, **`Banane au chocolat`** et **`Bonbons pralinés au chocolat`** (`recipes_seed_fr.json`) — **`noisettes` comme fruit à coque** :
   - `"10 noisettes toastées"` (*Sauce Romesco*) → `qty = 10.0`, `unit = null`, `ingredientName = "noisettes toastées"`, span cliquable sur `"noisettes"`.
   - `"quelques pignons de pin ou noisettes"` (*Banane au chocolat*) → `unit = null`, spans cliquables incluant `"noisettes"`.
   - `"fruits secs (noisettes par exemple)"` (*Bonbons pralinés au chocolat*) → `unit = null`, `ingredientName = "fruits secs"`.
3. **`Tarte au riz`** (`recipes_seed_be.json`), **`Risotto`** (`recipes_seed_it.json`), **`Chrik`** et **`Bouillabaisse`** (`recipes_seed_fr.json`) — **`noix` comme unité** :
   - `"1 noix de beurre"` (*Tarte au riz*, *Risotto*) → `qty = 1.0`, `unit = "noix"`, `ingredientName = "beurre"`, seul `"beurre"` cliquable.
   - `"1 noix de levure de boulangerie"` (*Chrik*) → `qty = 1.0`, `unit = "noix"`, `ingredientName = "levure de boulangerie"`, aucun lien sur `"noix"`.
   - `"1 grosse noix de mie de pain"` (*Bouillabaisse*) → `qty = 1.0`, `unit = "noix"`, `ingredientName = "mie de pain"`, `supplementalInfo = "grosse"`, aucun lien sur `"noix"`.
4. **`Cookies aux pépites de chocolat`**, **`Mogettes cuisinées`**, **`Brownies`** (`recipes_seed_fr.json`) et **`Biersupp`** (`recipes_seed_be.json`) — **`noix` comme fruit à coque / épice / composé** :
   - `"100 g de noix"` (*Cookies aux pépites de chocolat*) → `qty = 100.0`, `unit = "g"`, `ingredientName = "noix"`, span cliquable `"noix"`.
   - `"Noix de muscade"` (*Biersupp*) → `qty = null`, `unit = null`, `ingredientName = "Noix de muscade"`, span cliquable complet `"Noix de muscade"`.
   - `"1 g de noix de muscade"` et `"huile de noix"` (*Mogettes cuisinées*) → spans cliquables `"noix de muscade"` et `"huile de noix"`.
   - `"50 g de noix de pécan hachées"` (*Brownies*) → `qty = 50.0`, `unit = "g"`, span cliquable `"noix de pécan"`.
5. **Cas réalistes complémentaires** : `"1 noisette de beurre"`, `"quelques noisettes de beurre"`, `"1 noisette d'ail"`, `"100 g de noisettes"`, `"huile de noisette"`, `"noisette du Piémont"`, `"10 noix fraîches"`, `"1 noisette"`, `"1 noix"`, `"noix de coco"`.

### Fichiers concernés
- `app/src/main/res-ocr/values/ocr_shared_units.xml`
- `app/src/main/java/com/chefinventory/app/utils/IngredientParser.kt`
- `app/src/main/java/com/chefinventory/app/utils/RecipeShoppingBeautifier.kt`
- `app/src/main/java/com/chefinventory/app/utils/OcrRegexes.kt`
- `app/src/main/java/com/chefinventory/app/utils/Ocr3CategorizerTitleExtractor.kt`

### Validation
- Tests unitaires dédiés dans `IngredientParserTest.kt`, `RecipeShoppingBeautifierTest.kt`, `CulinaryUnitsTest.kt`, `OcrRegexesTest.kt` et `StarterRecipeSeedLoaderTest.kt` (chargés directement depuis les vraies recettes Wikibooks ci-dessus avec la taxonomie OFF).
- Exécution complète : `:app:testDebugUnitTest`.

---

## Étape 5 — Composés multi-mots en un seul lien cliquable *(découpée en 5.1 et 5.2)*

### Étape 5.1 — Enrichissement XML des bases à complément obligatoire (`de` / `d'`)

- [x] **Statut** : Terminé

#### Objectifs
Éviter les doubles liens séparés (`levure` + `vin`, `alcool` + `fraise`, `bouillon` + `légumes`, `liqueur` + `anis`, etc.) en étendant de manière 100 % *data-driven* la liste dédiée `compound_ingredient_de_bases` (séparée de `ingredient_mandatory_complements` pour ne pas déclencher de fusion abusive dans `Ocr4Merger` sur `"200 g de farine"` / `"50 cl de lait"` suivi de `"sel"`) :
1. Déclaration de `compound_ingredient_de_bases` dans `app/src/main/res-ocr/values/ocr_step4_complement_ingredients.xml` (*Longest Match First*) avec les bases composées : `bouillon`, `poitrine`, `liqueur`, `alcool`, `fleurs`, `farine`, `fécule`, `fecule`, `hachis`, `levure`, `fleur`, `baies`, `gelée`, `gelee`, `baie`, `lait`.
2. Intégration dans `OcrVocabulary.compoundIngredientDeBases`, `OcrVocabularyLoader`, `IngredientParser.getOrBuildCoreSpanIndex` (`mandatoryBases` + `fullDict` pour couvrir aussi les bases absentes d'OFF comme `hachis`, `fécule`, `gelée`, `fleurs`) et documentation dans `vocabulary.md`.
3. Non-régression vérifiée sur `Ocr4Merger` (`"200 g de farine"`, `"sel"`, `"50 cl de lait"`, `"poivre"`).

#### Recettes Wikibooks retenues comme base de test (Étape 5.1)
1. **`Boissons/Hydromel`** (`recipes_seed_fr.json`) — **`Levure de vin`** :
   - `"Levure de vin"` → **1 seul lien `"Levure de vin"`** (au lieu de `"Levure"` + `"vin"`).
2. **`Fraisier`** (`recipes_seed_fr.json`) — **`alcool de fraise`** :
   - `"50ml d'alcool de fraise"` → **1 seul lien `"alcool de fraise"`**.
3. **`Pastis landais`** (`recipes_seed_fr.json`) — **`liqueur d'anis`** :
   - `"3 cl de liqueur d'anis"` → **1 seul lien `"liqueur d'anis"`**.
4. **`Taboulé exotique aux oranges et aux pruneaux`** (`recipes_seed_fr.json`) & **`Soupe minestrone`** (`recipes_seed_it.json`) — **`bouillon de légumes`** :
   - `"60 cl de bouillon de légumes"`, `"3 cl de bouillon de basilic"`, `"2L de Bouillon de légumes"` → **1 seul lien** par ligne.
5. **`Beignets de fleurs de courgettes`** (`recipes_seed_fr.json`) — **`fleurs de courgettes`** :
   - `"3 douzaines de fleurs de courgettes"` → **1 seul lien `"fleurs de courgettes"`**.
6. **`Pâté d'oie`** (`recipes_seed_be.json`) — **`hachis de porc`** :
   - `"250 g de hachis de porc"` → **1 seul lien `"hachis de porc"`**.
7. **`Potjevleesch2`** (`recipes_seed_be.json`) & **`Salmis`** (`recipes_seed_fr.json`) — **`poitrine de lard`**, **`poitrine de porc`**, **`baies de genévrier` / `genièvre`**, **`gelée de groseille`** :
   - `"poitrine de lard (200 grammes)+200 g échine de porc"` (*Potjevleesch2*) → lien unique `"poitrine de lard"`.
   - `"baies de genévrier"` (*Potjevleesch2*) & `"4 à 5 baies de genièvre"` (*Salmis*) → **1 seul lien**.
   - `"3 cuillères à soupe de gelée de groseille"` (*Salmis*) → **1 seul lien `"gelée de groseille"`**.
8. **`Cake citron-orange`** (`recipes_seed_fr.json`) — **`fécule de maïs`** :
   - `"50 g fécule de maïs"` → **1 seul lien `"fécule de maïs"`**.
9. **`Crêpe bretonne`** (`recipes_seed_fr.json`) — **`farine de froment`** :
   - `"farine de froment (crêpe de froment)"` → **1 seul lien `"farine de froment"`** *(note : `"farine de blé noir"` étend déjà `"farine de blé"`, et sera promu en `"farine de blé noir"` à l'Étape 6 via l'overlay OFF)*.
10. **`Carottes au lait de coco, au gingembre et aux raisins secs`** (`recipes_seed_fr.json`) — **`lait de coco`** :
    - `"1 litre de lait de coco"` → **1 seul lien `"lait de coco"`**.

#### Fichiers concernés (Étape 5.1)
- `app/src/main/res-ocr/values/ocr_step4_complement_ingredients.xml`
- `app/src/main/java/com/chefinventory/app/utils/OcrVocabulary.kt`
- `app/src/main/java/com/chefinventory/app/utils/OcrVocabularyLoader.kt`
- `app/src/main/java/com/chefinventory/app/utils/IngredientParser.kt`
- `vocabulary.md`

#### Validation (Étape 5.1)
- Tests unitaires isolés dans `IngredientParserTest.kt`, `OcrVocabularyTest.kt`, `OcrVocabularyLoaderTest.kt` + tests sur les 12 vraies recettes Wikibooks ci-dessus dans `StarterRecipeSeedLoaderTest.kt` (avec `off_french_taxonomy.json`).
- Exécution complète : `:app:testDebugUnitTest`.

---

### Étape 5.2 — Extensions ciblées du parser (`au`/`aux`, `concassé de ...`, doubles spans)

- [x] **Statut** : Terminé

#### Objectifs
Traiter les 3 motifs spéciaux qui ne relèvent pas d'une simple liaison `de`/`d'` :
1. **Liaison `au`/`aux` dédiée dans `IngredientParser.kt`** :
   - Ajout de `OcrRegexes.Ingredients.COMPOUND_AU_CONNECTOR`, `AU_COMPOUND_BASES` (`gelée`, `sauce`, `mousse`, `moutarde`, `sirop`, `crème`, `beurre`, `bouillon`, `vinaigre`, `huile`, `liqueur`), `extendAuCompoundEndNormalized` et `NON_COMPLEMENT_CONTEXT_WORDS` enrichi des modes de cuisson (`FOUR`, `POELE`, `GRILL`, `BARBECUE`, `BAIN`, `FEU`, `MICRO`) + ajout de `mousse` dans `compound_ingredient_de_bases`.
2. **`Concassé de tomates` en tête d'ingrédient** :
   - Ajout de `OcrRegexes.Ingredients.NOMINALIZED_DE_COMPOUND` et `IngredientParser.findNominalizedDeCompoundSpans` : reconnaît `"concassé de tomates"` en 1 seul lien tout en conservant `concassé(e)(s)` comme modificateur ignoré en suffixe (`"tomates concassées"`, `"poivre concassé"`).
3. **Élimination des doubles spans `Fromage mozzarella` et `Noix muscade`** :
   - Ajout de `IngredientParser.mergeAdjacentCompoundSpans` : fusionne deux spans adjacents séparés uniquement par des espaces pour `fromage <fromage spécifique>` (`"fromage mozzarella"`) et `"noix muscade"`, sans fusionner en présence de virgule/conjonction ou d'aliments sans lien.

#### Recettes Wikibooks retenues comme base de test (Étape 5.2)
1. **`Potjevleesch2`** (`recipes_seed_be.json` & `recipes_seed_fr.json`) — **`gelée au madère`** :
   - `"1 sachet de gelée au madère"` → **1 seul lien `"gelée au madère"`** (et non `"gelée"` + `"madère"`).
   - Garde-fou cuisson : `"poulet au four"` / `"tomates au four"` / `"1 sachet de gelée au four"` → jamais étendu à `"au four"`.
2. **`Charlotte au chocolat`** (`recipes_seed_fr.json`) — **`mousse au chocolat`** :
   - `"200 g de mousse au chocolat"` → **1 seul lien `"mousse au chocolat"`**.
3. **`Pizza à la pancetta`** (`recipes_seed_it.json`) — **`concassé de tomates`** :
   - `"400 g de concassé de tomates"` → **1 seul lien `"concassé de tomates"`** (et non `"tomates"` seul).
   - Garde-fou suffixe : `"400 g de tomates concassées"` → jamais de lien isolé sur `"concassées"`.
4. **`Crostini à l'italienne`** (`recipes_seed_it.json`) — **`fromage mozzarella`** :
   - `"200 g de fromage mozzarella égoutté"` → **1 seul lien `"fromage mozzarella"`** (pas 2 spans séparés `"fromage"` + `"mozzarella"`).
5. **Cas terrain / OCR sans préposition — `Noix muscade`** *(complément de `Biersupp` / `Mogettes cuisinées`)* :
   - `"Noix muscade"` et `"1 noix muscade"` → **1 seul lien `"Noix muscade"` / `"noix muscade"`** (aucun double span `"Noix"` + `"muscade"`).

#### Fichiers concernés (Étape 5.2)
- `app/src/main/java/com/chefinventory/app/utils/IngredientParser.kt`
- `app/src/main/java/com/chefinventory/app/utils/OcrRegexes.kt`
- `app/src/main/res-ocr/values/ocr_step4_complement_ingredients.xml`

#### Validation (Étape 5.2)
- Tests unitaires isolés dans `IngredientParserTest.kt` + tests sur les vraies recettes Wikibooks ci-dessus dans `StarterRecipeSeedLoaderTest.kt` (avec `off_french_taxonomy.json`).
- Exécution complète : `:app:testDebugUnitTest`.

---

## Étape 6 — Fichier overlay de taxonomie OFF & logique pure de fusion *(sans Room ni SharedPreferences)*

- [x] **Statut** : Terminé

### Objectifs
Définir un overlay JSON versionné, maintenable et 100 % vérifié contre `off_french_taxonomy.json` *(sans éditer ses 75 047 lignes)*, accompagné de sa logique pure de parsing et de fusion JVM dans `OpenFoodFactsTaxonomyLoader.kt`.

### Actions détaillées (audit exact de `off_french_taxonomy.json` effectué)
1. **Créer `app/src/main/assets/custom_taxonomy_overrides.json`** au format structuré `{ "version": 1, "enrichExisting": [...], "addEntries": [...] }` :
   - **Section `enrichExisting` — 16 taxons OFF déjà présents à enrichir par `canonicalId`** *(synonymes FR manquants)* :
     - `en:brown-sugar` (`cleanName` OFF : `vergeoise`) ← `sucre roux`, `cassonade`, `sucre roux de canne`
     - `en:whole-cane-sugar` (`cleanName` OFF : `sucre de canne complet`) ← `sucre complet`
     - `en:granulated-sugar` (`cleanName` OFF : `sucre cristal`) ← `sucre cristallisé`
     - `en:wheat-flour` (`cleanName` OFF : `farine de blé`) ← `farine de froment`
     - `en:buckwheat-flour` (`cleanName` OFF : `farine de sarrasin`) ← `farine de blé noir`
     - `en:corn-starch` (`cleanName` OFF : `amidon de maïs`) ← `fécule de maïs`, `fecule de mais`
     - `en:baker-s-yeast` (`cleanName` OFF : `levure de boulanger`) ← `levure boulangère`, `levure de boulangerie`
     - `en:dry-baker-s-yeast` (`cleanName` OFF : `levure de boulanger sèche`) ← `levure sèche de boulanger`, `levure de boulanger déshydratée`
     - `en:nutmeg-nut` (`cleanName` OFF : `noix de muscade`) ← `noix muscade`
     - `en:chopped-tomato` (`cleanName` OFF : `tomate concassée`) ← `concassé de tomates`, `concassé de tomate`
     - `en:minced-pork` (`cleanName` OFF : `viande de porc hachée`) ← `hachis de porc`
     - `en:mozzarella` (`cleanName` OFF : `mozzarella`) ← `fromage mozzarella`
     - `en:smoked-cured-ham` (`cleanName` OFF : `jambon cru fumé`) ← **`jambon fumé`**
     - `en:coconut-milk` (`cleanName` OFF : `lait de noix de coco`) ← `lait de coco`
     - `en:vegetable-broth` (`cleanName` OFF : `bouillon végétal`) ← `bouillon de légumes`, `bouillon de légume`
     - `en:juniper-berry` (`cleanName` OFF : `baies de genièvre`) ← `baie de genièvre`, `baie de genévrier`, `baies de genévrier`
     - *(Déjà présent dans OFF sans besoin de création : `en:grated-emmental-cheese` = `emmental râpé`.)*
   - **Section `addEntries` — 20 nouveaux taxons absents d'OFF** *(avec `parentsStr` vérifiés dans OFF)* :
     - `fr:sucre-gelifiant` — `sucre gélifiant` (parent `en:sugar`, cat `Épicerie & Divers` / 10)
     - `en:sodium-bicarbonate` — `bicarbonate de soude` (syn. `bicarbonate alimentaire, bicarbonate de sodium`, cat `Épicerie & Divers` / 10)
     - `fr:jambon-blanc` — `jambon blanc` (syn. `jambon cuit, jambon de paris`, parent `en:ham`, cat `Viandes Rouges` / 4)
     - `fr:mozzarella-di-bufala` — `mozzarella di bufala` (syn. `mozzarella di buffala`, parent `en:mozzarella`, cat `Produits Laitiers & Crémerie` / 2)
     - `fr:fleurs-de-courgettes` — `fleurs de courgettes` (syn. `fleur de courgette, fleurs de courgette`, parent `en:courgette`, cat `Fruits & Légumes` / 1)
     - `fr:pain-rassis` — `pain rassis` (parent `en:bread`, cat `Épicerie & Divers` / 10)
     - `fr:levure-de-vin` — `levure de vin` (parent `en:yeast`, cat `Épicerie & Divers` / 10)
     - `fr:liqueur-d-anis` — `liqueur d'anis` (parent `en:liqueur`, cat `Épicerie & Divers` / 10)
     - `fr:alcool-de-fraise` — `alcool de fraise` (parent `en:alcohol`, cat `Épicerie & Divers` / 10)
     - `fr:gelee-au-madere` — `gelée au madère` (cat `Épicerie & Divers` / 10)
     - `fr:poitrine-de-lard` — `poitrine de lard` (syn. `poitrine de porc`, parent `en:pork`, cat `Viandes Rouges` / 4)
     - `fr:lard-cru` — `lard cru` (parent `en:pork`, cat `Viandes Rouges` / 4)
     - `fr:menthe-verte-sechee` — `menthe verte séchée` (parent `en:spearmint`, cat `Épicerie & Divers` / 10)
     - `fr:haricots-blancs-secs` — `haricots blancs secs` (syn. `haricot blanc sec`, parent `en:white-beans`, cat `Épicerie & Divers` / 10)
     - **Ingrédients râpés & séchés vendus tels quels absents d'OFF** :
       - `fr:fromage-rape` — `fromage râpé` (parent `en:cheese`, cat `Produits Laitiers & Crémerie` / 2)
       - `fr:gruyere-rape` — `gruyère râpé` (parent `en:cheese`, cat `Produits Laitiers & Crémerie` / 2)
       - `fr:parmesan-rape` — `parmesan râpé` (parent `en:cheese`, cat `Produits Laitiers & Crémerie` / 2)
       - `fr:noix-de-coco-rapee` — `noix de coco râpée` (syn. `coco râpé, noix de coco râpé`, parent `en:coconut`, cat `Épicerie & Divers` / 10)
       - `fr:tomates-sechees` — `tomates séchées` (syn. `tomate séchée`, parent `en:tomato`, cat `Fruits & Légumes` / 1)
       - `fr:champignons-seches` — `champignons séchés` (syn. `champignon séché`, cat `Fruits & Légumes` / 1)
2. **Ajouter les fonctions pures de parsing et fusion dans `OpenFoodFactsTaxonomyLoader.kt`** :
   - `parseOverridesJson(jsonString: String): TaxonomyOverrides` (tolérant aux entrées vides/invalides).
   - `mergeTaxonomyWithOverrides(baseItems: List<OpenFoodFactsTaxonomy>, overrides: TaxonomyOverrides): List<OpenFoodFactsTaxonomy>` :
     - fusionne les synonymes sans doublon (insensible à la casse) sur chaque taxon existant ciblé par `canonicalId`,
     - ajoute les nouvelles entrées si leur `canonicalId` n'existe pas déjà,
     - expose également une aide pure `extractOverlayFrenchTerms(overrides: TaxonomyOverrides): List<String>` pour préparer l'Étape 7.

### Recettes Wikibooks retenues comme base de test (Étapes 6 & 7)
- *Miel de pissenlits* (`recipes_seed_fr.json`) : `"500 g de sucre gélifiant, ou mettre 1 kg de sucre et 2 g d'agar-agar"`
- *Boissons/Tonic de cynorhodon* (`recipes_seed_fr.json`) : `"sucre complet ou miel (facultatif)"`
- *Fromage blanc aux fruits* (`recipes_seed_fr.json`) : `"50 g de sucre roux"`
- *Pâté d'oie* (`recipes_seed_be.json`) : `"1 cuillerée à café de sucre cristallisé"`, `"250 g de hachis de porc"`
- *Gulabjaman* (`recipes_seed_fr.json`) : `"¼ c. à café de bicarbonate de soude"`
- *Pizza familiale* (`recipes_seed_it.json`) : `"2/3 d’un sachet de levure boulangère"`, `"une boule de mozzarella di buffala"`
- *Pastis landais* (`recipes_seed_fr.json`) : `"13 g de levure sèche de boulanger"`, `"3 cl de liqueur d'anis"`
- *Pizza à la pancetta* (`recipes_seed_it.json`) : `"400 g de concassé de tomates"`, `"3 tranches de jambon fumé"`
- *Ficelle picarde* (`recipes_seed_fr.json`) : `"4 tranches fines de jambon blanc"`, `"200 g de fromage râpé"`
- *Biersupp* (`recipes_seed_be.json`) : `"Tranches de pain rassis pour les croûtons"`
- *Escargots à la bourguignonne* (`recipes_seed_fr.json`) : `"1 petite tranche de lard cru"`
- *Crêpe bretonne* (`recipes_seed_fr.json`) : `"farine de froment (crêpe de froment)"`, `"farine de blé noir (crêpe de sarrasin)"`

### Fichiers concernés (Étape 6)
- `app/src/main/assets/custom_taxonomy_overrides.json` *(nouveau)*
- `app/src/main/java/com/chefinventory/app/data/OpenFoodFactsTaxonomyLoader.kt`

### Validation (Étape 6)
- Tests unitaires dans `OpenFoodFactsTaxonomyLoaderTest.kt` :
  - intégrité complète de `custom_taxonomy_overrides.json` face à `off_french_taxonomy.json` (JSON valide, chaque `canonicalId` de `enrichExisting` existe dans OFF, chaque `parentsStr` de `addEntries` existe dans OFF, zéro doublon de `canonicalId`/`cleanName`),
  - tests de `mergeTaxonomyWithOverrides` (déduplication synonymes, JSON vide/invalide, `canonicalId` inconnu ignoré proprement).
- Tests unitaires dans `CanonicalIngredientResolverTest.kt` et `MatchRecipeInventoryEngineTypeBTest.kt` sur la liste fusionnée :
  - `Sucre roux` ↔ `Vergeoise` ↔ `Cassonade` ; `Sucre` ≠ `Sucre gélifiant` ; `Sucre complet` ↔ `Sucre de canne complet` ; `Fécule de maïs` ↔ `Amidon de maïs` ; `Farine de blé noir` ↔ `Farine de sarrasin` ; `Jambon fumé` résolu et distingué du `Jambon blanc` ; `Mozzarella di buffala` → `mozzarella` ; ingrédients râpés & séchés.
- Exécution complète : `:app:testDebugUnitTest`.

---

## Étape 7 — Seeding versionné, recherche DAO, exposition OCR & bilan des 39 points

- [ ] **Statut** : À faire

### Objectifs
Activer durablement l'overlay dans **les 3 moteurs** (Catalogue OFF, « Que cuisiner ? » / Liste de courses, Liens cliquables OCR) avec migration transparente sur les smartphones déjà installés.

### Actions détaillées
1. **Seeding versionné dans `OpenFoodFactsTaxonomyLoader.kt`** :
   - Introduire `TAXONOMY_SEED_VERSION` persisté en `SharedPreferences` (clé dédiée, ex. `off_taxonomy_prefs` / `taxonomy_seed_version`) : si la version stockée est inférieure à `CURRENT_TAXONOMY_SEED_VERSION` (ou base incomplète), exécuter `clearTaxonomy()` + chargement `off_french_taxonomy.json` + fusion `custom_taxonomy_overrides.json` + `insertAllTaxonomy(...)` + mise à jour de la version stockée.
   - Invalider les caches mémoire dès qu'un re-seeding a eu lieu : `OpenFoodFactsRepository.clearStaticCache()`, `IngredientParser.clearCoreSpanIndexCache()`, et `ChefInventoryApplication.clearCanonicalResolverCache()` (si applicable).
2. **Recherche catalogue & liens cliquables OCR sur les synonymes FR de l'overlay** :
   - Étendre `OpenFoodFactsDao.searchTaxonomy`, `searchTaxonomyPaged` et `getTaxonomyByExactName` pour prendre aussi en compte `synonyms` (aligné avec `getTaxonomyByCodePaged` / `getFilteredTaxonomyPaged`).
   - Enrichir `offTaxonomyList` (via `OpenFoodFactsRepository.getAllCleanNames()` ou `OcrVocabularyLoader.loadFromProjectResources(context, database)`) avec les termes/synonymes FR de l'overlay (`sucre roux`, `sucre complet`, `sucre cristallisé`, `fécule de maïs`, `farine de froment`, `farine de blé noir`, `jambon fumé`, `lait de coco`, `bouillon de légumes`, `levure boulangère`, etc.) afin qu'ils produisent tous un lien cliquable unique dans les recettes.
3. *(Optionnel à confirmer)* : ajouter les essentiels courants (`Sucre roux`, `Sucre complet`, `Sucre gélifiant`, `Lait de coco`, `Bicarbonate de soude`, `Fécule de maïs`, `Jambon blanc`, `Jambon fumé`, etc.) dans `app/src/main/res-catalog/values/standard_catalog_ingredients.xml`.

### Fichiers concernés (Étape 7)
- `app/src/main/java/com/chefinventory/app/data/OpenFoodFactsTaxonomyLoader.kt`
- `app/src/main/java/com/chefinventory/app/dao/OpenFoodFactsDao.kt`
- `app/src/main/java/com/chefinventory/app/repository/OpenFoodFactsRepository.kt`
- `app/src/main/java/com/chefinventory/app/ChefInventoryApplication.kt`
- `app/src/main/java/com/chefinventory/app/utils/OcrVocabularyLoader.kt`
- *(Optionnel)* `app/src/main/res-catalog/values/standard_catalog_ingredients.xml`

### Validation (Étape 7)
- Tests unitaires dans `OpenFoodFactsTaxonomyLoaderTest.kt` (seeding initial avec overlay, montée de `TAXONOMY_SEED_VERSION` sur base déjà peuplée, idempotence au second appel, invalidation des caches).
- Tests DAO / Repository (`OpenFoodFactsRepositoryTest.kt` / `OpenFoodFactsDao`) vérifiant la recherche par synonyme FR (`"sucre roux"`, `"fécule de maïs"`, `"jambon fumé"`, `"bicarbonate de soude"`).
- Test de bout en bout vérifiant **les 39 remarques** sur les vraies recettes Wikibooks via `OcrIngredientSpannableFormatter` + `CanonicalIngredientResolver`.
- Exécution complète : `:app:testDebugUnitTest` puis `:app:fullCoverageReport` en bilan final.
