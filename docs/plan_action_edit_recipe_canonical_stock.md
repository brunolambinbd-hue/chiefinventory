# Plan d'action — Clic intelligent & statut de stock canonique dans `EditRecipeActivity` (2.1 + 2.2)

## Objectif métier
Enrichir la fiche recette (`EditRecipeActivity`) en composant `IngredientParser` (détection des spans cliquables) avec `CanonicalIngredientResolver` + la logique de `MatchRecipeInventoryEngine` (résolution sémantique à la volée, **zéro migration Room**) afin d'obtenir :
- **Volet 2.1 (Clic intelligent)** : cliquer sur un ingrédient ouvre directement la fiche existante du garde-manger s'il est déjà référencé (même sous un synonyme, un pluriel, une langue étrangère ou à quantité `0`), ou ouvre une création pré-remplie proprement sans créer de doublon.
- **Volet 2.2 (Indicateur visuel de stock)** : chaque lien cliquable reflète immédiatement son statut dans le garde-manger (100 % cohérent avec *« Que cuisiner (par mon Garde-Manger) ? »*), sans modifier le texte brut éditable de `etIngredients`, et se rafraîchit au retour de `EditIngredientActivity`.

---

## Principes directeurs (non-régression)
1. **Zéro migration Room** : aucun `canonicalId` persisté dans `recipe_ingredients` ; toute résolution est effectuée à la volée en $O(1)$ depuis le cache RAM de `ChefInventoryApplication`.
2. **Zéro altération du texte de `etIngredients`** : aucun emoji ni préfixe ajouté dans le texte éditable (uniquement des `Span` visuels) afin que `saveRecipe()` et l'édition manuelle restent strictement intacts.
3. **Cohérence stricte avec `MatchRecipeInventoryEngine`** : un ingrédient affiché « en stock » dans `EditRecipeActivity` doit être exactement considéré « en stock » dans *« Que cuisiner »* (mêmes règles : `quantity > 0`, sel/poivre, `CanonicalIngredientResolver`, garde-fou plats préparés, repli texte + lettres doublées).
4. **Accessibilité & Light/Dark Mode** : couleurs dédiées dans `res/values/colors.xml` et `res/values-night/colors.xml` avec contraste lisible sur fond clair comme sur fond sombre.

---

## Décisions UX validées

| # | Sujet | Choix retenu |
|---|---|---|
| **D1** | **Palette d'états visuels (2.2) — 2 états simplifiés** | 🟢 **Disponible** (`stock_garden_text` : `#1B5E20` / `#C8E6C9`, `qty > 0` quelle que soit la politique) et 🟠 **À acheter** (`stock_low_text` : `#E65100` / `#FFE0B2`, `qty == 0` ou absent). La politique (`GARDEN`/`PERMANENT`/`ON_DEMAND`) reste exploitée en arrière-plan pour le départage et le sélecteur `D3b`. |
| **D2** | **Nom pré-rempli lors d'une création (`Missing`) (2.1)** | Libellé cliqué nettoyé et capitalisé (ou nom canonique français si synonyme étranger reconnu), créé automatiquement en politique `ON_DEMAND` par `EditIngredientActivity` |
| **D3** | **Cas multi-correspondances (`allMatches.size > 1`) — D3b** | Affichage d'un `AlertDialog` de choix listant chaque fiche compatible avec sa politique (`Jardin` / `Permanent` / `Ponctuel`) et sa quantité actuelle + option *« Créer un nouvel ingrédient »* |

---

## Étapes d'implémentation

### Étape 1 — Moteur pur de résolution « Span d'ingrédient ↔ Garde-manger » *(Terminée)*
- **Fichier** : `RecipeIngredientStockResolver.kt` + `IngredientStockVisualState` (`AVAILABLE`, `TO_BUY`) + `IngredientStockMatch` (`InStock`, `OutOfStockExisting`, `Missing`).
- **Pré-indexation $O(P)$** réutilisant strictement les primitives de `MatchRecipeInventoryEngine` + `CanonicalIngredientResolver`.
- **Départage respectant `StockPolicy`** :
  - `qty > 0` : `GARDEN` > `PERMANENT` > `ON_DEMAND`
  - `qty <= 0` : `PERMANENT` > `ON_DEMAND` > `GARDEN`
- **Tests unitaires** : `RecipeIngredientStockResolverTest.kt`.

### Étape 2 — Coloration des spans & légende visuelle (Volet 2.2) *(Terminée)*
- **Couleurs Light/Dark** : `AVAILABLE` → `R.color.stock_garden_text` (vert), `TO_BUY` → `R.color.stock_low_text` (ambre / orange chaud).
- **Légende discrète** dans `activity_edit_recipe.xml` : `● Disponible   ● À acheter` (FR/EN dans `strings_pantry_recipes.xml`).
- **Tests unitaires** (`OcrIngredientSpannableFormatterTest.kt`).

### Étape 3 — Clic intelligent & sélecteur multi-fiches `D3b` (Volet 2.1) *(Terminée)*
- Lors d'un clic sur un span d'ingrédient :
  - `Missing(suggestedName)` → ouvre `EditIngredientActivity` avec `EXTRA_PREFILLED_NAME = suggestedName` (création automatique en `ON_DEMAND`).
  - `InStock` / `OutOfStockExisting` avec **1 seule fiche** (`allMatches.size == 1`) → ouvre directement `EditIngredientActivity` avec `EXTRA_INGREDIENT_ID = ingredient.id` (préserve `GARDEN`/`ON_DEMAND`/`PERMANENT`).
  - `InStock` / `OutOfStockExisting` avec **plusieurs fiches** (`allMatches.size > 1`) → ouvre un `AlertDialog` listant chaque fiche avec badge politique + quantité actuelle (ex. `🌿 Basilic (Jardin • 1 pot)`, `🛒 Basilic (Ponctuel • 0)`) + dernière entrée *« ➕ Créer un nouvel ingrédient »*.
- **Tests unitaires** : vérifie l'Intent direct (`EXTRA_INGREDIENT_ID` vs `EXTRA_PREFILLED_NAME`), le formatage des libellés du sélecteur `D3b` et l'ouverture du dialogue quand `allMatches.size > 1`.

### Étape 4 — Branchement dans `EditRecipeActivity` & rafraîchissement au retour *(Terminée)*
- Dans `EditRecipeActivity` (chargement d'une recette existante + après scan OCR) :
  - Chargement sur `Dispatchers.IO` des 3 sources (les 2 premières déjà en cache RAM = 0 ms) :
    1. `app.getOrLoadTaxonomyCleanNames()`
    2. `app.getOrLoadCanonicalResolver()`
    3. `app.database.ingredientDao().getAllSync()`
  - Construction du `RecipeIngredientStockResolver` et appel à `OcrIngredientSpannableFormatter.formatIngredientHyperlinks(...)`.
- **Rafraîchissement automatique au retour de `EditIngredientActivity`** :
  - Lancement via `ActivityResultLauncher` (ou re-vérification dans `onResume` uniquement lorsqu'un clic ingrédient vient d'avoir lieu et que le texte de `etIngredients` n'a pas été modifié par l'utilisateur).
  - Préservation de la position de scroll et des modifications non sauvegardées dans `etIngredients`.

### Étape 5 — Achats directs par variante (Phase 1 + Étape B) & vérification complète *(Terminée)*
- **Phase 1 (clic direct sur ingrédient 🟠 `À acheter` dans `EditRecipeActivity`)** : dialogue d'achat par variante dans `RecipeIngredientMatchPickerDialog` + `RecipeShoppingPlanner.buildSingleItemToInsert` (garde anti-doublon `PERMANENT` déjà en réassort stock, déduplication, bouton neutre *Gérer les fiches*).
- **Étape B (bouton global « Ajouter les manquants à la liste de courses »)** : `MissingShoppingCandidate.matchingVariantIngredients`, indicateur `(N choix)` dans `AddRecipeMissingToShoppingDialog`, sélecteur séquentiel de variantes avant insertion avec `linkedIngredientId`.
- **Tests unitaires & Robolectric** : `RecipeIngredientStockResolverTest`, `OcrIngredientSpannableFormatterTest`, `RecipeIngredientMatchPickerDialogTest`, `RecipeShoppingPlannerTest`, `AddRecipeMissingToShoppingDialogTest`, `EditRecipeActivityImagePersistenceTest`.
