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

## Décisions UX à confirmer avant implémentation

| # | Sujet | Option recommandée | Alternative |
|---|---|---|---|
| **D1** | **Palette d'états visuels (2.2)** | **3 états** : 🟢 Vert = en stock (`qty > 0`), 🟠 Orange = fiche existante mais épuisée (`qty == 0`), 🔴 Rouge bordeaux / terracotta = absent du garde-manger | **2 états** : 🟢 Vert = en stock (`qty > 0`), 🟠 Orange = manquant (`qty == 0` ou absent) |
| **D2** | **Nom pré-rempli lors d'une création (`MISSING`) (2.1)** | **Nom cliqué nettoyé** (ex. `"farine de pois chiches"`) si plus précis que le nom canonique, ou **nom canonique français** (`canonicalMatch.frenchCanonicalName`) si le mot cliqué est un synonyme/étranger | Toujours le mot cliqué brut (`targetWord`, comportement actuel) |
| **D3** | **Cas multi-correspondances en stock** (ex. clic sur `"lait"` avec `"Lait entier"` + `"Lait demi-écrémé"` en stock) | **Ouverture directe** de la meilleure fiche (priorité `qty > 0` > match canonique exact > nom le plus proche) | Petit `AlertDialog` de choix entre les fiches correspondantes (+ option *« Créer un nouvel ingrédient »*) |

---

## Étapes d'implémentation

### Étape 1 — Moteur pur de résolution « Span d'ingrédient ↔ Garde-manger »
- **Fichier** : `RecipeIngredientStockResolver.kt` (dans `com.chefinventory.app.utils`, ou méthode dédiée partageant les primitives de `MatchRecipeInventoryEngine`).
- **Modèle scellé `IngredientStockMatch`** :
  - `InStock(ingredient: Ingredient, allMatches: List<Ingredient>)` — au moins un article compatible avec `quantity > 0`.
  - `OutOfStockExisting(ingredient: Ingredient, allMatches: List<Ingredient>)` — article compatible présent dans le garde-manger mais avec `quantity <= 0` ou `null`.
  - `Missing(suggestedName: String)` — aucun article compatible dans le garde-manger.
- **Pré-indexation $O(P)$** à la construction sur `pantryIngredients: List<Ingredient>` + `canonicalResolver: CanonicalIngredientResolver?` + `vocab: OcrVocabulary?` :
  - Réutilise les mêmes règles que `MatchRecipeInventoryEngine` (`cleanNameForMatching`, `preparedHeadWords`, sel/poivre, `areMatchesEquivalent`, `foldDoubleLetters`).
  - Règle de départage déterministe : `quantity > 0` > match canonique exact (`canonicalId` identique) > match enfant (`parentIds`) > repli texte > nom le plus court / ordre alphabétique.
- **Tests unitaires** (`RecipeIngredientStockResolverTest.kt`) :
  - Match exact, synonyme, multilingue (`Lasaña integral` ↔ `lasagnes`), hiérarchie (`lait entier` → `lait`), lettres doublées (`mozarella`), sel/poivre.
  - Distinction `InStock` (`qty > 0`) vs `OutOfStockExisting` (`qty == 0.0` ou `null`) vs `Missing`.
  - Garde-fou plats préparés (`Soupe d'oignons` en stock ne couvre pas `oignons`).
  - Départage déterministe en cas de plusieurs articles compatibles.

### Étape 2 — Coloration des spans & légende visuelle (Volet 2.2)
- **Ressources couleurs** (`res/values/colors.xml` + `res/values-night/colors.xml`) :
  - `recipe_ingredient_in_stock` (`#2E7D32` clair / `#81C784` sombre)
  - `recipe_ingredient_out_of_stock` (`#E65100` clair / `#FFB74D` sombre)
  - `recipe_ingredient_missing` (`#B71C1C` clair / `#EF9A9A` sombre) *(si D1 = 3 états)*
- **Évolution de `OcrIngredientSpannableFormatter.formatIngredientHyperlinks`** :
  - Ajout d'un paramètre optionnel rétro-compatible `stockResolver: RecipeIngredientStockResolver? = null` (et/ou callback `onIngredientStatusClick`).
  - Dans `ClickableSpan.updateDrawState(ds)` : applique la couleur correspondant au statut (`InStock` / `OutOfStockExisting` / `Missing`), ou `colorPrimary` par défaut quand `stockResolver == null`.
  - Sous-catégories (`isIngredientSubHeader`) inchangées : toujours en gras (`Typeface.BOLD`), non cliquables.
- **Légende discrète** dans `activity_edit_recipe.xml` (sous le libellé *Ingrédients*, visible uniquement quand le statut de stock est chargé, chaînes externalisées FR/EN dans `strings_pantry_recipes.xml`).
- **Tests unitaires** (`OcrIngredientSpannableFormatterTest.kt`) :
  - Vérification des couleurs appliquées pour chaque état, rétro-compatibilité sans `stockResolver`, intégrité stricte du texte brut.

### Étape 3 — Clic intelligent vers `EditIngredientActivity` (Volet 2.1)
- **Évolution de `OcrIngredientSpannableFormatter`** (et callback dans `EditRecipeActivity`) :
  - `InStock(ingredient)` / `OutOfStockExisting(ingredient)` → `Intent(EditIngredientActivity)` avec `EXTRA_INGREDIENT_ID = ingredient.id` (mode édition directe).
  - `Missing(suggestedName)` → `Intent(EditIngredientActivity)` avec `EXTRA_PREFILLED_NAME = suggestedName` (mode création pré-remplie).
  - *(Si D3 = sélecteur)* : affichage d'un `AlertDialog` léger lorsque `allMatches.size > 1`, avec accès direct à chaque fiche (affichant son stock actuel) + bouton *« Créer un nouvel ingrédient »*.
- **Tests unitaires** : vérification de l'Intent exact (`EXTRA_INGREDIENT_ID` vs `EXTRA_PREFILLED_NAME`) dans chaque cas.

### Étape 4 — Branchement dans `EditRecipeActivity` & rafraîchissement au retour
- Dans `EditRecipeActivity` (chargement d'une recette existante + après scan OCR) :
  - Chargement sur `Dispatchers.IO` des 3 sources (les 2 premières déjà en cache RAM = 0 ms) :
    1. `app.getOrLoadTaxonomyCleanNames()`
    2. `app.getOrLoadCanonicalResolver()`
    3. `app.database.ingredientDao().getAllSync()`
  - Construction du `RecipeIngredientStockResolver` et appel à `OcrIngredientSpannableFormatter.formatIngredientHyperlinks(...)`.
- **Rafraîchissement automatique au retour de `EditIngredientActivity`** :
  - Lancement via `ActivityResultLauncher` (ou re-vérification dans `onResume` uniquement lorsqu'un clic ingrédient vient d'avoir lieu et que le texte de `etIngredients` n'a pas été modifié par l'utilisateur).
  - Préservation de la position de scroll et des modifications non sauvegardées dans `etIngredients`.

### Étape 5 — Vérification complète & non-régression
- Tests unitaires & Robolectric sur `RecipeIngredientStockResolverTest`, `OcrIngredientSpannableFormatterTest`, `EditRecipeActivityImagePersistenceTest` / `EditRecipeActivityTest`.
- Exécution de la suite complète (`Run All Unit Tests`) + contrôle visuel Light/Dark sur l'émulateur.
