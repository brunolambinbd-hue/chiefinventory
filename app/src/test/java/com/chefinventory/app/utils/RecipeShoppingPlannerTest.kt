package com.chefinventory.app.utils

import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.model.StockPolicy
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RecipeShoppingPlannerTest {

    private val recipe = Recipe(id = 42L, title = "Lasagnes faciles")

    @Test
    fun `buildPlan returns zero candidates when all recipe ingredients are in stock including canonical multilingual match`() {
        val resolver = CanonicalIngredientResolver(
            listOf(
                OpenFoodFactsTaxonomy(
                    cleanName = "lasagnes",
                    canonicalId = "en:lasagne",
                    multilingualNames = "lasagnes, lasaña, lasagna"
                )
            )
        )
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = 42L, ingredientName = "Feuilles de lasagnes", quantityRequired = 250.0, unit = "g"),
            RecipeIngredient(recipeId = 42L, ingredientName = "Sel")
        )
        val pantry = listOf(
            Ingredient(id = 1L, name = "Lasaña integral", quantity = 1.0, stockPolicy = StockPolicy.ON_DEMAND),
            Ingredient(id = 2L, name = "Sel fin", quantity = 1.0, stockPolicy = StockPolicy.PERMANENT, minThreshold = 0.5)
        )

        val plan = RecipeShoppingPlanner.buildPlan(recipe, recipeIngredients, pantry, resolver)

        assertThat(plan.totalRequired).isEqualTo(2)
        assertThat(plan.totalInStock).isEqualTo(2)
        assertThat(plan.candidates).isEmpty()
    }

    @Test
    fun `buildPlan marks missing ingredients already covered by permanent restock list as deselected by default`() {
        val resolver = CanonicalIngredientResolver(
            listOf(
                OpenFoodFactsTaxonomy(
                    cleanName = "lait",
                    canonicalId = "en:milk",
                    multilingualNames = "lait, melk, milk"
                )
            )
        )
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = 42L, ingredientName = "Lait", quantityRequired = 50.0, unit = "cl"),
            RecipeIngredient(recipeId = 42L, ingredientName = "Ricotta", quantityRequired = 250.0, unit = "g", supplementalInfo = "fraîche"),
            RecipeIngredient(recipeId = 42L, ingredientName = "Basilic", quantityRequired = 1.0, unit = "botte"),
            RecipeIngredient(recipeId = 42L, ingredientName = "Poivre")
        )
        val pantry = listOf(
            // Lait est PERMANENT et en rupture (déjà sur la liste de courses)
            Ingredient(id = 1L, name = "Lait demi-écrémé", quantity = 0.0, stockPolicy = StockPolicy.PERMANENT, minThreshold = 6.0),
            // Ricotta est ON_DEMAND à 0 -> PAS sur la liste de courses permanente
            Ingredient(id = 2L, name = "Ricotta", quantity = 0.0, stockPolicy = StockPolicy.ON_DEMAND),
            // Poivre est PERMANENT à quantité null -> déjà sur la liste de courses
            Ingredient(id = 3L, name = "Poivre noir", quantity = null, stockPolicy = StockPolicy.PERMANENT, minThreshold = 1.0),
            // Beurre est PERMANENT et bien en stock (pas en rupture)
            Ingredient(id = 4L, name = "Beurre", quantity = 2.0, stockPolicy = StockPolicy.PERMANENT, minThreshold = 1.0)
        )

        val plan = RecipeShoppingPlanner.buildPlan(recipe, recipeIngredients, pantry, resolver)

        assertThat(plan.totalRequired).isEqualTo(4)
        assertThat(plan.totalInStock).isEqualTo(0)
        assertThat(plan.candidates).hasSize(4)

        val laitCandidate = plan.candidates.first { it.recipeIngredient.ingredientName == "Lait" }
        assertThat(laitCandidate.alreadyInStockShoppingList).isTrue()
        assertThat(laitCandidate.preselected).isFalse()
        assertThat(laitCandidate.displayLabel).isEqualTo("50 cl Lait")

        val ricottaCandidate = plan.candidates.first { it.recipeIngredient.ingredientName == "Ricotta" }
        assertThat(ricottaCandidate.alreadyInStockShoppingList).isFalse()
        assertThat(ricottaCandidate.preselected).isTrue()
        assertThat(ricottaCandidate.displayLabel).isEqualTo("250 g Ricotta (fraîche)")

        val basilicCandidate = plan.candidates.first { it.recipeIngredient.ingredientName == "Basilic" }
        assertThat(basilicCandidate.alreadyInStockShoppingList).isFalse()
        assertThat(basilicCandidate.preselected).isTrue()

        val poivreCandidate = plan.candidates.first { it.recipeIngredient.ingredientName == "Poivre" }
        assertThat(poivreCandidate.alreadyInStockShoppingList).isTrue()
        assertThat(poivreCandidate.preselected).isFalse()
    }

    @Test
    fun `buildItemsToInsert deduplicates against active existing items ignores blank names and re-adds bought items`() {
        val existing = listOf(
            RecipeShoppingItem(id = 1L, recipeId = 42L, recipeTitle = "Lasagnes faciles", ingredientName = "Ricotta", isBought = false),
            RecipeShoppingItem(id = 2L, recipeId = 42L, recipeTitle = "Lasagnes faciles", ingredientName = "Basilic", isBought = true)
        )
        val selected = listOf(
            RecipeIngredient(recipeId = 42L, ingredientName = "  ricotta  ", quantityRequired = 250.0, unit = "g"),
            RecipeIngredient(recipeId = 42L, ingredientName = "Basilic", quantityRequired = 1.0, unit = " botte ", supplementalInfo = " frais "),
            RecipeIngredient(recipeId = 42L, ingredientName = "Basilic", quantityRequired = 2.0, unit = "botte"),
            RecipeIngredient(recipeId = 42L, ingredientName = "Parmesan", quantityRequired = 100.0, unit = "   ", supplementalInfo = "   "),
            RecipeIngredient(recipeId = 42L, ingredientName = "   ")
        )

        val toInsert = RecipeShoppingPlanner.buildItemsToInsert(
            recipe = recipe,
            selectedIngredients = selected,
            existingForRecipe = existing,
            nowMillis = 12345L
        )

        assertThat(toInsert).hasSize(2)
        assertThat(toInsert[0]).isEqualTo(
            RecipeShoppingItem(
                recipeId = 42L,
                recipeTitle = "Lasagnes faciles",
                ingredientName = "Basilic",
                quantity = 1.0,
                unit = "botte",
                supplementalInfo = "frais",
                isBought = false,
                createdAt = 12345L
            )
        )
        assertThat(toInsert[1]).isEqualTo(
            RecipeShoppingItem(
                recipeId = 42L,
                recipeTitle = "Lasagnes faciles",
                ingredientName = "Parmesan",
                quantity = 100.0,
                unit = null,
                supplementalInfo = null,
                isBought = false,
                createdAt = 12345L
            )
        )
    }

    @Test
    fun `matchesIngredientName covers blank and text fallback branches`() {
        assertThat(MatchRecipeInventoryEngine.matchesIngredientName("", "Lait")).isFalse()
        assertThat(MatchRecipeInventoryEngine.matchesIngredientName("Lait", "   ")).isFalse()
        assertThat(MatchRecipeInventoryEngine.matchesIngredientName("Crème liquide", "Crème")).isTrue()
        assertThat(MatchRecipeInventoryEngine.matchesIngredientName("Beurre", "Tomates")).isFalse()

        // Default canonicalResolver = null and default nowMillis
        val defaultPlan = RecipeShoppingPlanner.buildPlan(
            recipe = recipe,
            recipeIngredients = listOf(RecipeIngredient(recipeId = 42L, ingredientName = "Tomates")),
            pantryIngredients = emptyList()
        )
        assertThat(defaultPlan.candidates).hasSize(1)
        val defaultItems = RecipeShoppingPlanner.buildItemsToInsert(
            recipe = recipe,
            selectedIngredients = listOf(RecipeIngredient(recipeId = 42L, ingredientName = "Tomates")),
            existingForRecipe = emptyList()
        )
        assertThat(defaultItems).hasSize(1)
    }

    @Test
    fun testBuildPlanAndInsert_BeautifiesLegacyMozzarellaAndDeduplicatesCleanly() {
        val legacyMozza = RecipeIngredient(
            recipeId = 42L,
            ingredientName = "boule de mozzarella",
            quantityRequired = null,
            unit = null,
            supplementalInfo = "Une"
        )

        val plan = RecipeShoppingPlanner.buildPlan(
            recipe = recipe,
            recipeIngredients = listOf(legacyMozza),
            pantryIngredients = emptyList()
        )
        assertThat(plan.candidates).hasSize(1)
        assertThat(plan.candidates[0].displayLabel).isEqualTo("1 boule mozzarella")
        assertThat(plan.candidates[0].recipeIngredient.quantityRequired).isEqualTo(1.0)
        assertThat(plan.candidates[0].recipeIngredient.unit).isEqualTo("boule")
        assertThat(plan.candidates[0].recipeIngredient.ingredientName).isEqualTo("mozzarella")
        assertThat(plan.candidates[0].recipeIngredient.supplementalInfo).isNull()

        val inserted = RecipeShoppingPlanner.buildItemsToInsert(
            recipe = recipe,
            selectedIngredients = listOf(legacyMozza),
            existingForRecipe = emptyList(),
            nowMillis = 555L
        )
        assertThat(inserted).containsExactly(
            RecipeShoppingItem(
                recipeId = 42L,
                recipeTitle = "Lasagnes faciles",
                ingredientName = "mozzarella",
                quantity = 1.0,
                unit = "boule",
                supplementalInfo = null,
                isBought = false,
                createdAt = 555L
            )
        )

        // Déduplication contre une ligne legacy déjà persistée
        val deduped = RecipeShoppingPlanner.buildItemsToInsert(
            recipe = recipe,
            selectedIngredients = listOf(legacyMozza),
            existingForRecipe = listOf(
                RecipeShoppingItem(
                    id = 9L,
                    recipeId = 42L,
                    recipeTitle = "Lasagnes faciles",
                    ingredientName = "boule de mozzarella",
                    supplementalInfo = "Une",
                    isBought = false
                )
            )
        )
        assertThat(deduped).isEmpty()
    }
}
