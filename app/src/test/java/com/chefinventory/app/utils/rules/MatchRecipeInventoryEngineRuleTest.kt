package com.chefinventory.app.utils.rules

import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.utils.MatchRecipeInventoryEngine
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * Suite de tests unitaires de Niveau A vérifiant l'évaluation de la faisabilité des recettes
 * d'après le taux de couverture du stock du garde-manger.
 */
class MatchRecipeInventoryEngineRuleTest {

    @Test
    fun `evaluateRecipesFeasibility should rank 100 percent match recipe at the top`() {
        val recipe1 = Recipe(id = 1L, title = "Tarte aux chicons")
        val recipe2 = Recipe(id = 2L, title = "Roulade de jambon de Parme")

        val ingr1 = listOf(
            RecipeIngredient(recipeId = 1L, ingredientName = "chicons", quantityRequired = 1.0, unit = "kg"),
            RecipeIngredient(recipeId = 1L, ingredientName = "beurre", quantityRequired = 100.0, unit = "g")
        )

        val ingr2 = listOf(
            RecipeIngredient(recipeId = 2L, ingredientName = "jambon de Parme", quantityRequired = 2.0, unit = "paquets"),
            RecipeIngredient(recipeId = 2L, ingredientName = "melon", quantityRequired = 1.0, unit = "pièce")
        )

        val recipeIngredientsMap = mapOf(1L to ingr1, 2L to ingr2)

        val pantry = listOf(
            Ingredient(id = 10L, name = "Chicons / Endives", quantity = 1.0, unit = "kg"),
            Ingredient(id = 11L, name = "Beurre doux", quantity = 250.0, unit = "g"),
            Ingredient(id = 12L, name = "Jambon de Parme", quantity = 0.0, unit = "paquets") // Out of stock
        )

        val matches = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipe1, recipe2),
            recipeIngredientsMap = recipeIngredientsMap,
            pantryIngredients = pantry
        )

        assertWithMessage("Les 2 recettes doivent être évaluées pour leur faisabilité")
            .that(matches)
            .hasSize(2)

        // Recipe 1 (Tarte aux chicons) has 2/2 ingredients in stock -> 100%
        val topMatch = matches.first()
        assertWithMessage("La recette à 100% 'Tarte aux chicons' doit figurer en première position")
            .that(topMatch.recipe.title)
            .isEqualTo("Tarte aux chicons")

        assertWithMessage("Le pourcentage de correspondance de la première recette doit valoir 100.0%")
            .that(topMatch.matchPercentage)
            .isEqualTo(100.0)

        assertWithMessage("La liste des ingrédients manquants pour la première recette doit être vide")
            .that(topMatch.missingIngredients)
            .isEmpty()

        // Recipe 2 (Roulade de jambon) has 0/2 ingredients in stock -> 0%
        val secondMatch = matches[1]
        assertWithMessage("La recette à 0% 'Roulade de jambon de Parme' doit figurer en seconde position")
            .that(secondMatch.recipe.title)
            .isEqualTo("Roulade de jambon de Parme")

        assertWithMessage("Le pourcentage de correspondance de la seconde recette doit valoir 0.0%")
            .that(secondMatch.matchPercentage)
            .isEqualTo(0.0)

        assertWithMessage("L'ingrédient manquant 'jambon de Parme' doit être indiqué")
            .that(secondMatch.missingIngredients.first())
            .contains("jambon de Parme")
    }

    /**
     * Vérifie le cas réel : un ingrédient `ON_DEMAND` en stock nommé `"Mozarella"` (1 seul `z`, quantité 1)
     * satisfait bien `"mozzarella"` (2 `z`) dans *Lasagnes faciles*, avec et sans [com.chefinventory.app.utils.CanonicalIngredientResolver].
     */
    @Test
    fun testEvaluateRecipesFeasibility_DoubleLetterVariantMozarellaMatchesMozzarella() {
        val lasagnes = Recipe(id = 42L, title = "Lasagnes faciles")
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = 42L, ingredientName = "mozzarella", quantityRequired = 1.0, unit = "boule"),
            RecipeIngredient(recipeId = 42L, ingredientName = "mozzarella di buffala", quantityRequired = 1.0, unit = "boule"),
            RecipeIngredient(recipeId = 42L, ingredientName = "cannelle", quantityRequired = 1.0, unit = "pincée"),
            RecipeIngredient(recipeId = 42L, ingredientName = "parmesan", quantityRequired = 50.0, unit = "g")
        )
        val pantry = listOf(
            Ingredient(
                id = 5L,
                name = "Mozarella",
                quantity = 1.0,
                unit = "",
                stockPolicy = com.chefinventory.app.model.StockPolicy.ON_DEMAND,
                supplementalInfo = "Delhaize • 200g"
            ),
            Ingredient(
                id = 6L,
                name = "Canelle moulue",
                quantity = 1.0,
                stockPolicy = com.chefinventory.app.model.StockPolicy.PERMANENT
            )
        )

        // 1. Sans resolver canonique (repli texte dédoublé dans les 2 sens : pantry⊃req et req⊃pantry)
        val matchNoResolver = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(lasagnes),
            recipeIngredientsMap = mapOf(42L to recipeIngredients),
            pantryIngredients = pantry,
            canonicalResolver = null
        ).first()
        assertWithMessage("Mozarella et Canelle moulue doivent être reconnus en stock (3/4)")
            .that(matchNoResolver.totalInStock)
            .isEqualTo(3)
        assertWithMessage("Seul le parmesan doit rester manquant")
            .that(matchNoResolver.missingRecipeIngredients.map { it.ingredientName })
            .containsExactly("parmesan")

        // 2. Avec resolver canonique OpenFoodFacts
        val resolver = com.chefinventory.app.utils.CanonicalIngredientResolver(
            listOf(
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "mozzarella", canonicalId = "en:mozzarella"),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "cannelle", canonicalId = "en:cinnamon"),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "parmesan", canonicalId = "en:parmesan")
            )
        )
        val matchWithResolver = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(lasagnes),
            recipeIngredientsMap = mapOf(42L to recipeIngredients),
            pantryIngredients = pantry,
            canonicalResolver = resolver
        ).first()
        assertWithMessage("Mozarella et Canelle moulue doivent être reconnus via la taxonomie dédoublée (3/4)")
            .that(matchWithResolver.totalInStock)
            .isEqualTo(3)
        assertWithMessage("Seul le parmesan doit rester manquant avec resolver")
            .that(matchWithResolver.missingRecipeIngredients.map { it.ingredientName })
            .containsExactly("parmesan")
    }

    /**
     * Vérifie le cas réel `"Soupe d'oignons maison"` vs `"oignon"` (ainsi que `"Confiture de fraises"`,
     * `"Tomates"` vs `"coulis de tomates"`, `"Huile d'olive"` vs `"olives"`), tout en préservant les
     * correspondances légitimes (`"Soupe d'oignons maison"` ↔ `"soupe d'oignons"`, `"Courgettes en dés"` ↔ `"courgettes"`).
     */
    @Test
    fun testEvaluateRecipesFeasibility_PreparedDishDoesNotSatisfyRawIngredientComplement() {
        val lasagnes = Recipe(id = 50L, title = "Lasagnes faciles")
        val lasagnesIngredients = listOf(
            RecipeIngredient(recipeId = 50L, ingredientName = "oignon", quantityRequired = 1.0),
            RecipeIngredient(recipeId = 50L, ingredientName = "coulis de tomates", quantityRequired = 600.0, unit = "g"),
            RecipeIngredient(recipeId = 50L, ingredientName = "olives", quantityRequired = 50.0, unit = "g"),
            RecipeIngredient(recipeId = 50L, ingredientName = "courgettes", quantityRequired = 2.0)
        )
        val soupeRecipe = Recipe(id = 51L, title = "Soupe à l'oignon express")
        val soupeIngredients = listOf(
            RecipeIngredient(recipeId = 51L, ingredientName = "soupe d'oignons", quantityRequired = 1.0),
            RecipeIngredient(recipeId = 51L, ingredientName = "huile d'olive", quantityRequired = 1.0, unit = "c. à soupe")
        )

        val pantry = listOf(
            Ingredient(id = 4L, name = "Soupe d'oignons maison", quantity = 2.0, unit = "boîtes", stockPolicy = com.chefinventory.app.model.StockPolicy.GARDEN),
            Ingredient(id = 7L, name = "Tomates", quantity = 3.0, unit = "pièces"),
            Ingredient(id = 8L, name = "Huile d'olive vierge extra", quantity = 1.0, unit = "L"),
            Ingredient(id = 9L, name = "Courgettes en dés", quantity = 3.0, unit = "sachets", stockPolicy = com.chefinventory.app.model.StockPolicy.GARDEN)
        )

        val resolver = com.chefinventory.app.utils.CanonicalIngredientResolver(
            listOf(
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "oignon", canonicalId = "en:onion"),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "tomate", canonicalId = "en:tomato"),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "olive", canonicalId = "en:olive"),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "huile d'olive", canonicalId = "en:olive-oil"),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "courgette", canonicalId = "en:courgette")
            )
        )

        for (activeResolver in listOf(null, resolver)) {
            val matches = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
                recipes = listOf(lasagnes, soupeRecipe),
                recipeIngredientsMap = mapOf(50L to lasagnesIngredients, 51L to soupeIngredients),
                pantryIngredients = pantry,
                canonicalResolver = activeResolver
            )

            val lasagnesMatch = matches.first { it.recipe.id == 50L }
            assertWithMessage("Seules les courgettes sont en stock (Soupe d'oignons != oignon, Tomates != coulis, Huile != olives)")
                .that(lasagnesMatch.totalInStock)
                .isEqualTo(1)
            assertWithMessage("oignon, coulis de tomates et olives doivent rester manquants")
                .that(lasagnesMatch.missingRecipeIngredients.map { it.ingredientName })
                .containsExactly("oignon", "coulis de tomates", "olives")

            val soupeMatch = matches.first { it.recipe.id == 51L }
            assertWithMessage("Soupe d'oignons maison et Huile d'olive satisfont bien soupe d'oignons + huile d'olive")
                .that(soupeMatch.totalInStock)
                .isEqualTo(2)
        }
    }

    /**
     * Vérifie la parité stricte entre le moteur pré-indexé/mémoïsé [MatchRecipeInventoryEngine.evaluateRecipesFeasibility]
     * et la comparaison unitaire [MatchRecipeInventoryEngine.matchesIngredientName], ainsi que la rapidité
     * sur 347 recettes × 100 articles en stock.
     */
    @Test
    @com.parabd.lib.traceability.CoveredRequirement("4.6.1.1")
    fun testEvaluateRecipesFeasibility_LargeCatalogParityAndPerformance() {
        val resolver = com.chefinventory.app.utils.CanonicalIngredientResolver(
            listOf(
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "lait", canonicalId = "en:milk"),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                    cleanName = "lait entier",
                    canonicalId = "en:whole-milk",
                    parentsStr = "en:milk"
                ),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "beurre", canonicalId = "en:butter"),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "oignon", canonicalId = "en:onion"),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "farine", canonicalId = "en:flour"),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "tomate", canonicalId = "en:tomato"),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "mozzarella", canonicalId = "en:mozzarella")
            )
        )

        val pantry = mutableListOf(
            Ingredient(id = 1L, name = "Lait entier bio", quantity = 2.0),
            Ingredient(id = 2L, name = "Beurre doux", quantity = 1.0),
            Ingredient(id = 3L, name = "Mozarella", quantity = 1.0),
            Ingredient(id = 4L, name = "Soupe d'oignons maison", quantity = 1.0),
            Ingredient(id = 5L, name = "Sel fin", quantity = 1.0),
            Ingredient(id = 6L, name = "Farine T55", quantity = 0.0)
        )
        for (i in 7..100) {
            pantry.add(Ingredient(id = i.toLong(), name = "Produit garde-manger $i", quantity = 1.0))
        }

        val sampleIngredientNames = listOf(
            "lait",
            "beurre",
            "mozzarella",
            "oignon",
            "sel",
            "farine",
            "coulis de tomates",
            "Produit garde-manger 42",
            "   ",
            "ingrédient inexistant"
        )
        val recipes = (1..347).map { idx -> Recipe(id = idx.toLong(), title = "Recette $idx") }
        val map = recipes.associate { recipe ->
            recipe.id to sampleIngredientNames.mapIndexed { idx, name ->
                RecipeIngredient(id = recipe.id * 100 + idx, recipeId = recipe.id, ingredientName = name)
            }
        }

        val startMs = System.currentTimeMillis()
        val matches = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = recipes,
            recipeIngredientsMap = map,
            pantryIngredients = pantry,
            canonicalResolver = resolver
        )
        val elapsedMs = System.currentTimeMillis() - startMs

        assertWithMessage("Toutes les 347 recettes doivent être évaluées").that(matches).hasSize(347)
        assertWithMessage("L'évaluation de 347 recettes × 100 articles doit rester rapide (< 2000 ms, mesuré: ${elapsedMs}ms)")
            .that(elapsedMs)
            .isLessThan(2000L)

        // Vérifie la parité stricte ingrédient par ingrédient avec matchesIngredientName
        val availablePantry = pantry.filter { (it.quantity ?: 0.0) > 0.0 }
        val expectedMissing = sampleIngredientNames.filter { reqName ->
            availablePantry.none { p ->
                MatchRecipeInventoryEngine.matchesIngredientName(p.name, reqName, resolver)
            }
        }
        val firstMatch = matches.first()
        assertWithMessage("Les ingrédients manquants doivent être strictement identiques à la comparaison unitaire")
            .that(firstMatch.missingRecipeIngredients.map { it.ingredientName })
            .containsExactlyElementsIn(expectedMissing)
    }
}
