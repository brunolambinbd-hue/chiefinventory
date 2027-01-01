package com.chefinventory.app.utils

import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test

/**
 * Suite de tests unitaires de Type B vérifiant l'évaluation de la faisabilité des recettes
 * d'après la comparaison directe en minuscules du garde-manger.
 *
 * @see REQ-4.6.1.1
 * @see REQ-4.6.1.2
 */
class MatchRecipeInventoryEngineTypeBTest {

    @Test
    fun `loadVocabSafely with throwing loader should return null`() {
        val result = MatchRecipeInventoryEngine.loadVocabSafely { throw RuntimeException("Resource exception") }
        assertThat(result).isNull()
    }

    @Test
    fun `buildUnitPrefixPattern with null vocabulary should return valid regex`() {
        val regexNull = MatchRecipeInventoryEngine.buildUnitPrefixPattern(null)
        assertThat(regexNull.pattern).contains("cuillère")

        val mockVocab = OcrVocabularyLoader.loadFromProjectResources().copy(culinaryMeasurementUnits = listOf("g", "   ", "cl"))
        val regexWithBlank = MatchRecipeInventoryEngine.buildUnitPrefixPattern(mockVocab)
        assertThat(regexWithBlank.pattern).contains("g")
    }

    @Test
    fun `evaluateRecipesFeasibility should match pepper only seasoning and recipe contains pantry`() {
        // Pepper only seasoning (isSel = false, isPoivre = true L135)
        val recipe1 = Recipe(id = 70L, title = "Poivre seul")
        val recipeIngr1 = listOf(RecipeIngredient(recipeId = 70L, ingredientName = "Poivre noir", quantityRequired = null))
        val pantry1 = listOf(Ingredient(id = 1L, name = "Poivre vert", quantity = 1.0))

        val matches1 = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(listOf(recipe1), mapOf(70L to recipeIngr1), pantry1)
        assertThat(matches1.first().totalInStock).isEqualTo(1)

        // CleanReq contains CleanPantry (recipe: "Farine de blé T55", pantry: "Farine" L142)
        val recipe2 = Recipe(id = 71L, title = "Farine spéciale")
        val recipeIngr2 = listOf(RecipeIngredient(recipeId = 71L, ingredientName = "Farine de blé T55", quantityRequired = 250.0))
        val pantry2 = listOf(Ingredient(id = 2L, name = "Farine", quantity = 1.0))

        val matches2 = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(listOf(recipe2), mapOf(71L to recipeIngr2), pantry2)
        assertThat(matches2.first().totalInStock).isEqualTo(1)

        // Seasoning pepper requirement with sel in pantry (covers cleanPantry.contains("sel") L148)
        val recipe3 = Recipe(id = 90L, title = "Poivre seul")
        val recipeIngr3 = listOf(RecipeIngredient(recipeId = 90L, ingredientName = "Poivre noir", quantityRequired = null))
        val pantry3 = listOf(Ingredient(id = 3L, name = "Sel fin", quantity = 1.0))

        val matches3 = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(listOf(recipe3), mapOf(90L to recipeIngr3), pantry3)
        assertThat(matches3.first().totalInStock).isEqualTo(1)

        // Seasoning requirement with unrelated item in pantry (covers cleanPantry.contains("poivre") == false L148 and supplementalInfo.isBlank() L106)
        val recipe4 = Recipe(id = 91L, title = "Poivre seul 2")
        val recipeIngr4 = listOf(RecipeIngredient(recipeId = 91L, ingredientName = "Poivre noir", quantityRequired = 1.0, unit = "g", supplementalInfo = "   "))
        val pantry4 = listOf(Ingredient(id = 4L, name = "Farine de blé", quantity = 1.0))

        val matches4 = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(listOf(recipe4), mapOf(91L to recipeIngr4), pantry4)
        assertThat(matches4.first().totalInStock).isEqualTo(0)
        assertThat(matches4.first().missingIngredients.first()).contains("1 g de Poivre noir")
    }

    @Test
    fun `evaluateRecipesFeasibility should handle empty formatted missing ingredient string`() {
        val recipe = Recipe(id = 80L, title = "Recette nom vide")
        val recipeIngr = listOf(RecipeIngredient(recipeId = 80L, ingredientName = "", quantityRequired = null, unit = null, supplementalInfo = null))

        val matches = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(listOf(recipe), mapOf(80L to recipeIngr), emptyList())
        assertThat(matches.first().missingIngredients).contains("")
    }

    @Test
    fun `evaluateRecipesFeasibility should match oil and vinegar ingredients using pure lowercase substring matching`() {
        val recipe = Recipe(id = 10L, title = "Roulade de jambon de Parme")
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = 10L, ingredientName = "huile d'olive", quantityRequired = 3.0, unit = "c. à soupe"),
            RecipeIngredient(recipeId = 10L, ingredientName = "vinaigre", quantityRequired = 1.0, unit = "c. à soupe")
        )

        val pantry = listOf(
            Ingredient(id = 1L, name = "Huile d'olive vierge extra", quantity = 1.0, unit = "L"),
            Ingredient(id = 2L, name = "Vinaigre balsamique", quantity = 50.0, unit = "cl")
        )

        val matches = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipe),
            recipeIngredientsMap = mapOf(10L to recipeIngredients),
            pantryIngredients = pantry
        )

        assertThat(matches).hasSize(1)
        val result = matches.first()
        assertThat(result.totalInStock).isEqualTo(2)
        assertThat(result.totalRequired).isEqualTo(2)
        assertThat(result.matchPercentage).isEqualTo(100.0)
        assertThat(result.missingIngredients).isEmpty()
    }

    @Test
    fun `evaluateRecipesFeasibility should format missing ingredients with quantity unit name and supplemental info`() {
        val recipe = Recipe(id = 30L, title = "Roulade de jambon de Parme")
        val recipeIngredients = listOf(
            RecipeIngredient(
                recipeId = 30L,
                ingredientName = "jambon de Parme en fines tranches",
                quantityRequired = 3.0,
                unit = "paquets de",
                supplementalInfo = "125 à 180 g"
            )
        )

        val pantry = emptyList<Ingredient>()

        val matches = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipe),
            recipeIngredientsMap = mapOf(30L to recipeIngredients),
            pantryIngredients = pantry
        )

        val result = matches.first()
        assertThat(result.missingIngredients).contains("3 paquets de jambon de Parme en fines tranches (125 à 180 g)")
    }

    @Test
    fun `evaluateRecipesFeasibility should report out of stock items in missing list when quantity is 0`() {
        val recipe = Recipe(id = 10L, title = "Roulade de jambon de Parme")
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = 10L, ingredientName = "huile d'olive", quantityRequired = 3.0, unit = "c. à soupe"),
            RecipeIngredient(recipeId = 10L, ingredientName = "vinaigre", quantityRequired = 1.0, unit = "c. à soupe")
        )

        val pantry = listOf(
            Ingredient(id = 1L, name = "Huile d'olive vierge extra", quantity = 0.0, unit = "L"), // 🔴 Out of stock
            Ingredient(id = 2L, name = "Vinaigre balsamique", quantity = 50.0, unit = "cl") // 🟢 In stock
        )

        val matches = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipe),
            recipeIngredientsMap = mapOf(10L to recipeIngredients),
            pantryIngredients = pantry
        )

        assertThat(matches).hasSize(1)
        val result = matches.first()
        assertThat(result.totalInStock).isEqualTo(1)
        assertThat(result.totalRequired).isEqualTo(2)
        assertThat(result.matchPercentage).isEqualTo(50.0)
        assertThat(result.missingIngredients.first()).contains("3 c. à soupe")
        assertThat(result.missingIngredients.first()).contains("huile d'olive")
        assertThat(result.missingIngredients.none { it.contains("vinaigre") }).isTrue()
    }

    @Test
    fun `evaluateRecipesFeasibility should match oil and vinegar even when recipe ingredientName includes spoon unit prefixes`() {
        val recipe = Recipe(id = 20L, title = "Roulade de jambon de Parme")
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = 20L, ingredientName = "c. à soupe d'huile d'olive", quantityRequired = 3.0, unit = null),
            RecipeIngredient(recipeId = 20L, ingredientName = "c. à soupe de vinaigre", quantityRequired = 1.0, unit = null)
        )

        val pantry = listOf(
            Ingredient(id = 1L, name = "Huile d'olive vierge extra", quantity = 1.0, unit = "L"),
            Ingredient(id = 2L, name = "Vinaigre balsamique", quantity = 50.0, unit = "cl")
        )

        val matches = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipe),
            recipeIngredientsMap = mapOf(20L to recipeIngredients),
            pantryIngredients = pantry
        )

        assertThat(matches).hasSize(1)
        val result = matches.first()
        assertThat(result.totalInStock).isEqualTo(2)
        assertThat(result.totalRequired).isEqualTo(2)
        assertThat(result.matchPercentage).isEqualTo(100.0)
        assertThat(result.missingIngredients).isEmpty()
    }

    @Test
    fun `evaluateRecipesFeasibility should match basic salt and pepper seasoning with sel fin or poivre du moulin in pantry`() {
        val recipe = Recipe(id = 30L, title = "Roulade de jambon de Parme")
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = 30L, ingredientName = "Sel et poivre", quantityRequired = null, unit = null)
        )

        val pantry = listOf(
            Ingredient(id = 1L, name = "Sel fin", quantity = 1.0, unit = "kg"),
            Ingredient(id = 2L, name = "Poivre du moulin", quantity = 1.0, unit = "flacon")
        )

        val matches = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipe),
            recipeIngredientsMap = mapOf(30L to recipeIngredients),
            pantryIngredients = pantry
        )

        assertThat(matches).hasSize(1)
        val result = matches.first()
        assertThat(result.totalInStock).isEqualTo(1)
        assertThat(result.matchPercentage).isEqualTo(100.0)
        assertThat(result.missingIngredients).isEmpty()
    }

    @Test
    fun `evaluateRecipesFeasibility should handle null pantry quantities and null recipe ingredient quantities`() {
        val recipe = Recipe(id = 40L, title = "Omelette nature")
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = 40L, ingredientName = "fines herbes", quantityRequired = 2.5, unit = "g", supplementalInfo = "hachées")
        )

        val pantry = listOf(
            Ingredient(id = 10L, name = "Fines herbes", quantity = null)
        )

        val matches = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipe),
            recipeIngredientsMap = mapOf(40L to recipeIngredients),
            pantryIngredients = pantry
        )

        val result = matches.first()
        assertThat(result.totalInStock).isEqualTo(0)
        assertThat(result.missingIngredients.first()).contains("2.5 g de fines herbes (hachées)")
    }

    @Test
    fun `evaluateRecipesFeasibility should return 0 percentage when recipe has no required ingredients`() {
        val recipe = Recipe(id = 50L, title = "Eau de source")

        val matches = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipe),
            recipeIngredientsMap = emptyMap(),
            pantryIngredients = emptyList()
        )

        val result = matches.first()
        assertThat(result.totalRequired).isEqualTo(0)
        assertThat(result.matchPercentage).isEqualTo(0.0)
    }

    @Test
    fun `evaluateRecipesFeasibility should handle blank ingredientName in recipe ingredient`() {
        val recipe = Recipe(id = 60L, title = "Recette test")
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = 60L, ingredientName = "   ", quantityRequired = 1.0, unit = "  ")
        )

        val pantry = listOf(
            Ingredient(id = 1L, name = "Sel", quantity = 1.0)
        )

        val matches = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipe),
            recipeIngredientsMap = mapOf(60L to recipeIngredients),
            pantryIngredients = pantry
        )

        val result = matches.first()
        assertThat(result.totalInStock).isEqualTo(0)
    }

    @Test
    fun `evaluateRecipesFeasibility matches multilingual pantry ingredients via CanonicalIngredientResolver`() {
        val taxonomy = listOf(
            com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                cleanName = "lasagnes",
                synonyms = "lasagne, lasaña",
                parentsStr = "en:pasta",
                canonicalId = "en:lasagne"
            ),
            com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                cleanName = "lait",
                synonyms = "melk, milk, leche",
                parentsStr = "en:dairy",
                canonicalId = "en:milk"
            ),
            com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                cleanName = "lait entier",
                synonyms = "volle melk, whole milk",
                parentsStr = "en:milk",
                canonicalId = "en:whole-milk"
            ),
            com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                cleanName = "beurre",
                synonyms = "boter, roomboter, butter",
                parentsStr = "en:dairy",
                canonicalId = "en:butter"
            ),
            com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                cleanName = "lait de coco",
                synonyms = "kokosmelk, coconut milk",
                parentsStr = "en:plant-milk",
                canonicalId = "en:coconut-milk"
            )
        )
        val resolver = CanonicalIngredientResolver(taxonomy)

        val recipeLasagne = Recipe(id = 70L, title = "Lasagnes maison")
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = 70L, ingredientName = "Feuilles de lasagnes", quantityRequired = 250.0, unit = "g"),
            RecipeIngredient(recipeId = 70L, ingredientName = "Lait", quantityRequired = 500.0, unit = "ml"),
            RecipeIngredient(recipeId = 70L, ingredientName = "Beurre", quantityRequired = 50.0, unit = "g")
        )

        val multilingualPantry = listOf(
            Ingredient(id = 1L, name = "Lasaña integral", quantity = 1.0),
            Ingredient(id = 2L, name = "Volle melk", quantity = 2.0, unit = "L"),
            Ingredient(id = 3L, name = "Roomboter", quantity = 250.0, unit = "g")
        )

        val matches = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipeLasagne),
            recipeIngredientsMap = mapOf(70L to recipeIngredients),
            pantryIngredients = multilingualPantry,
            canonicalResolver = resolver
        )

        val result = matches.first()
        assertThat(result.totalRequired).isEqualTo(3)
        assertThat(result.totalInStock).isEqualTo(3)
        assertThat(result.missingIngredients).isEmpty()
        assertThat(result.matchPercentage).isEqualTo(100.0)

        // Vérifie que "Lait de coco" ne satisfait PAS "Lait"
        val coconutOnlyPantry = listOf(Ingredient(id = 4L, name = "Lait de coco", quantity = 1.0))
        val coconutMatch = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipeLasagne),
            recipeIngredientsMap = mapOf(70L to listOf(RecipeIngredient(recipeId = 70L, ingredientName = "Lait"))),
            pantryIngredients = coconutOnlyPantry,
            canonicalResolver = resolver
        ).first()
        assertThat(coconutMatch.totalInStock).isEqualTo(0)

        // Vérifie le repli textuel lorsque l'ingrédient recette est connu mais l'ingrédient stock est hors taxonomie
        val unknownPantryFallback = listOf(
            Ingredient(id = 5L, name = "beurredouxmaison", quantity = 1.0),
            Ingredient(id = 6L, name = "produitexotique", quantity = 1.0)
        )
        val fallbackMatch = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipeLasagne),
            recipeIngredientsMap = mapOf(
                70L to listOf(
                    RecipeIngredient(recipeId = 70L, ingredientName = "Beurre"),
                    RecipeIngredient(recipeId = 70L, ingredientName = "Lasagnes")
                )
            ),
            pantryIngredients = unknownPantryFallback,
            canonicalResolver = resolver
        ).first()
        assertThat(fallbackMatch.totalInStock).isEqualTo(1)
    }

    /**
     * Teste unitairement [MatchRecipeInventoryEngine.cleanNameForMatching] avec le motif par défaut
     * puis avec un motif `unitPattern` explicite.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCleanNameForMatching_DefaultAndExplicitUnitPattern() {
        val cleanedDefault = MatchRecipeInventoryEngine.cleanNameForMatching("200 g de Tomates-cerises !")
        assertThat(cleanedDefault).isEqualTo("tomates cerises")

        val cleanedExplicit = MatchRecipeInventoryEngine.cleanNameForMatching(
            text = "  250 ml d'Huile (extra-vierge)  ",
            unitPattern = OcrRegexes.Matching.DEFAULT_UNIT_PREFIX_PATTERN
        )
        assertThat(cleanedExplicit).isEqualTo("huile extra vierge")
    }

    /**
     * Étape 6 : vérifie le matching garde-manger ↔ recettes avec la taxonomie OFF fusionnée
     * à `custom_taxonomy_overrides.json` :
     * - `Vergeoise` satisfait `Sucre roux`, `Amidon de maïs` satisfait `Fécule de maïs`,
     *   `Farine de sarrasin` satisfait `Farine de blé noir`,
     * - `Sucre` ne satisfait PAS `Sucre gélifiant` et `Jambon blanc` ne satisfait PAS `Jambon fumé`.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testEvaluateRecipesFeasibility_WithCustomTaxonomyOverrides_MatchesSynonymsAndDistinguishesProducts() {
        val assetsDir = listOf(
            java.io.File("src/main/assets"),
            java.io.File("app/src/main/assets")
        ).first { it.isDirectory }
        val baseJson = java.io.File(assetsDir, "off_french_taxonomy.json").readText(Charsets.UTF_8)
        val overridesJson = java.io.File(
            assetsDir,
            com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader.OVERRIDES_ASSET_FILE_NAME
        ).readText(Charsets.UTF_8)

        val merged = com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader.mergeTaxonomyWithOverrides(
            com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(baseJson),
            com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader.parseOverridesJson(overridesJson)
        )
        val resolver = CanonicalIngredientResolver(merged)

        val recipe = Recipe(id = 80L, title = "Recette test Wikibooks")
        val required = listOf(
            RecipeIngredient(recipeId = 80L, ingredientName = "Sucre roux", quantityRequired = 50.0, unit = "g"),
            RecipeIngredient(recipeId = 80L, ingredientName = "Fécule de maïs", quantityRequired = 20.0, unit = "g"),
            RecipeIngredient(recipeId = 80L, ingredientName = "Farine de blé noir", quantityRequired = 200.0, unit = "g"),
            RecipeIngredient(recipeId = 80L, ingredientName = "Sucre gélifiant", quantityRequired = 500.0, unit = "g"),
            RecipeIngredient(recipeId = 80L, ingredientName = "Jambon fumé", quantityRequired = 3.0, unit = "tranches")
        )
        val pantry = listOf(
            Ingredient(id = 1L, name = "Vergeoise", quantity = 1.0),
            Ingredient(id = 2L, name = "Amidon de maïs", quantity = 1.0),
            Ingredient(id = 3L, name = "Farine de sarrasin", quantity = 1.0),
            Ingredient(id = 4L, name = "Sucre", quantity = 1.0),
            Ingredient(id = 5L, name = "Jambon blanc", quantity = 1.0)
        )

        val result = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipe),
            recipeIngredientsMap = mapOf(80L to required),
            pantryIngredients = pantry,
            canonicalResolver = resolver
        ).first()

        assertThat(result.totalRequired).isEqualTo(5)
        assertThat(result.totalInStock).isEqualTo(3)
        assertThat(result.missingIngredients).hasSize(2)
        assertThat(result.missingIngredients.any { it.contains("Sucre gélifiant") }).isTrue()
        assertThat(result.missingIngredients.any { it.contains("Jambon fumé") }).isTrue()
    }

    /**
     * Sous-catégories d'ingrédients (Option 2 — Étape 4) : vérifie que les lignes sous-titres
     * (`Pour la soupe :`, `La pommade (le pistou) :`, `Génoise :`) ne sont jamais comptées dans
     * `totalRequired`, ne dégradent pas `matchPercentage` et n'apparaissent jamais dans
     * `missingIngredients` / `missingRecipeIngredients`.
     */
    @Test
    @CoveredRequirement("4.6.1.1")
    fun testEvaluateRecipesFeasibility_IgnoresIngredientSubHeaders() {
        val recipe = Recipe(id = 90L, title = "Soupe au pistou")
        val required = listOf(
            RecipeIngredient(recipeId = 90L, ingredientName = "Pour la soupe :"),
            RecipeIngredient(recipeId = 90L, ingredientName = "courgettes", quantityRequired = 2.0),
            RecipeIngredient(recipeId = 90L, ingredientName = "tomates", quantityRequired = 3.0),
            RecipeIngredient(recipeId = 90L, ingredientName = "La pommade (le pistou) :"),
            RecipeIngredient(recipeId = 90L, ingredientName = "basilic", quantityRequired = 3.0, unit = "pieds"),
            RecipeIngredient(recipeId = 90L, ingredientName = "huile d'olive")
        )
        val fullPantry = listOf(
            Ingredient(id = 1L, name = "Courgette", quantity = 3.0),
            Ingredient(id = 2L, name = "Tomate", quantity = 4.0),
            Ingredient(id = 3L, name = "Basilic", quantity = 1.0),
            Ingredient(id = 4L, name = "Huile d'olive", quantity = 1.0)
        )

        val fullMatch = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipe),
            recipeIngredientsMap = mapOf(90L to required),
            pantryIngredients = fullPantry
        ).first()

        assertThat(fullMatch.totalRequired).isEqualTo(4)
        assertThat(fullMatch.totalInStock).isEqualTo(4)
        assertThat(fullMatch.matchPercentage).isEqualTo(100.0)
        assertThat(fullMatch.missingIngredients).isEmpty()
        assertThat(fullMatch.missingRecipeIngredients).isEmpty()
        assertThat(fullMatch.allIngredients)
            .containsExactly("courgettes", "tomates", "basilic", "huile d'olive")

        // Stock partiel : seuls les vrais ingrédients manquants remontent, jamais les sous-titres
        val partialMatch = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipe),
            recipeIngredientsMap = mapOf(90L to required),
            pantryIngredients = fullPantry.take(2)
        ).first()

        assertThat(partialMatch.totalRequired).isEqualTo(4)
        assertThat(partialMatch.totalInStock).isEqualTo(2)
        assertThat(partialMatch.matchPercentage).isEqualTo(50.0)
        assertThat(partialMatch.missingIngredients).hasSize(2)
        assertThat(partialMatch.missingRecipeIngredients.map { it.ingredientName })
            .containsExactly("basilic", "huile d'olive")
        assertThat(partialMatch.allIngredients)
            .containsExactly("courgettes", "tomates", "basilic", "huile d'olive")

        // Couverture des branches de isSubHeaderIngredient
        val vocab = MatchRecipeInventoryEngine.loadVocabSafely()
        assertThat(
            MatchRecipeInventoryEngine.isSubHeaderIngredient(
                RecipeIngredient(recipeId = 90L, ingredientName = "Génoise :"),
                null
            )
        ).isFalse()
        assertThat(
            MatchRecipeInventoryEngine.isSubHeaderIngredient(
                RecipeIngredient(recipeId = 90L, ingredientName = "Génoise :", quantityRequired = 1.0),
                vocab
            )
        ).isFalse()
        assertThat(
            MatchRecipeInventoryEngine.isSubHeaderIngredient(
                RecipeIngredient(recipeId = 90L, ingredientName = "Génoise :", unit = "g"),
                vocab
            )
        ).isFalse()
        assertThat(
            MatchRecipeInventoryEngine.isSubHeaderIngredient(
                RecipeIngredient(recipeId = 90L, ingredientName = "Génoise :"),
                vocab
            )
        ).isTrue()
    }

    @Test
    @CoveredRequirement("4.6.1.1")
    fun testFormatMissingIngredient_StripsLegacyLeadingActionVerbConsistentWithRecipeView() {
        val legacyPanisse = RecipeIngredient(
            recipeId = 91L,
            ingredientName = "Prendre 240 g de farine de pois chiches",
            quantityRequired = null,
            unit = null,
            supplementalInfo = null
        )
        assertThat(MatchRecipeInventoryEngine.formatMissingIngredient(legacyPanisse))
            .isEqualTo("240 g de farine de pois chiches")
        assertThat(com.chefinventory.app.ui.actvity.EditRecipeActivity.formatIngredientForDisplay(legacyPanisse))
            .isEqualTo("240 g de farine de pois chiches")
    }

    @Test
    @CoveredRequirement("4.6.1.1")
    fun testInternalHelpersAndRemainingBranches_Intensive() {
        // 1. formatQuantity
        assertThat(MatchRecipeInventoryEngine.formatQuantity(null)).isEmpty()
        assertThat(MatchRecipeInventoryEngine.formatQuantity(2.0)).isEqualTo("2")
        assertThat(MatchRecipeInventoryEngine.formatQuantity(1.5)).isEqualTo("1.5")

        // 2. formatSupplementalInfo (null, blanc -> L123, texte trimmé)
        assertThat(MatchRecipeInventoryEngine.formatSupplementalInfo(null)).isEmpty()
        assertThat(MatchRecipeInventoryEngine.formatSupplementalInfo("   ")).isEmpty()
        assertThat(MatchRecipeInventoryEngine.formatSupplementalInfo("  frais  ")).isEqualTo(" (frais)")

        // 3. prepareMatchText avec mot de tête préparé au pluriel (L175 : headToken !in set mais headStemCandidate in set)
        val pluralPrepared = MatchRecipeInventoryEngine.prepareMatchText("sauces tomate", setOf("sauce"))
        assertThat(pluralPrepared.preparedHeadStem).isEqualTo("sauce")

        // 4. resolvePreparedHeadWords (null vs vocab chargé -> L229 & L293)
        val vocab = MatchRecipeInventoryEngine.loadVocabSafely()
        assertThat(MatchRecipeInventoryEngine.resolvePreparedHeadWords(null)).isEmpty()
        assertThat(MatchRecipeInventoryEngine.resolvePreparedHeadWords(vocab)).isNotEmpty()

        // 5. isSubHeaderIngredient avec unit non nul mais blanc (L278)
        assertThat(
            MatchRecipeInventoryEngine.isSubHeaderIngredient(
                RecipeIngredient(recipeId = 92L, ingredientName = "Génoise :", quantityRequired = null, unit = "   "),
                vocab
            )
        ).isTrue()

        // 6. evaluateSingleIngredientPresence (nom blanc, assaisonnement, canonique + repli nonCanonicalPantry, repli texte)
        val unitPattern = MatchRecipeInventoryEngine.resolveUnitPrefixPattern(vocab)
        val preparedHeads = MatchRecipeInventoryEngine.resolvePreparedHeadWords(vocab)
        val pantryCarrot = MatchRecipeInventoryEngine.prepareMatchText("carotte", preparedHeads)
        assertThat(
            MatchRecipeInventoryEngine.evaluateSingleIngredientPresence(
                rawIngredientName = "   ",
                unitPattern = unitPattern,
                preparedHeadWords = preparedHeads,
                hasSeasoningInPantry = true,
                canonicalResolver = null,
                canonicalIndex = null,
                allPreparedPantry = listOf(pantryCarrot),
                nonCanonicalPantry = emptyList()
            )
        ).isFalse()

        assertThat(
            MatchRecipeInventoryEngine.evaluateSingleIngredientPresence(
                rawIngredientName = "sel fin",
                unitPattern = unitPattern,
                preparedHeadWords = preparedHeads,
                hasSeasoningInPantry = true,
                canonicalResolver = null,
                canonicalIndex = null,
                allPreparedPantry = emptyList(),
                nonCanonicalPantry = emptyList()
            )
        ).isTrue()

        assertThat(
            MatchRecipeInventoryEngine.evaluateSingleIngredientPresence(
                rawIngredientName = "carottes",
                unitPattern = unitPattern,
                preparedHeadWords = preparedHeads,
                hasSeasoningInPantry = false,
                canonicalResolver = null,
                canonicalIndex = null,
                allPreparedPantry = listOf(pantryCarrot),
                nonCanonicalPantry = emptyList()
            )
        ).isTrue()
    }
}
