package com.chefinventory.app.utils

import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.model.effectiveMinThreshold
import com.chefinventory.app.model.effectiveQuantity
import java.util.Locale

data class MissingShoppingCandidate(
    val recipeIngredient: RecipeIngredient,
    val displayLabel: String,
    val alreadyInStockShoppingList: Boolean,
    val preselected: Boolean
)

data class RecipeShoppingPlan(
    val recipe: Recipe,
    val totalRequired: Int,
    val totalInStock: Int,
    val candidates: List<MissingShoppingCandidate>
)

/**
 * Calcule les ingrédients manquants d'une recette à ajouter à la liste de courses,
 * détecte les doublons déjà présents dans les ruptures du stock permanent, et
 * construit la liste dédupliquée des [RecipeShoppingItem] à persister.
 */
object RecipeShoppingPlanner {

    fun buildPlan(
        recipe: Recipe,
        recipeIngredients: List<RecipeIngredient>,
        pantryIngredients: List<Ingredient>,
        canonicalResolver: CanonicalIngredientResolver? = null
    ): RecipeShoppingPlan {
        val match = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipe),
            recipeIngredientsMap = mapOf(recipe.id to recipeIngredients),
            pantryIngredients = pantryIngredients,
            canonicalResolver = canonicalResolver
        ).first()

        val alreadyInRestockList = pantryIngredients.filter { isOutOfStockPermanent(it) }

        val candidates = match.missingRecipeIngredients.map { req ->
            val beautifiedReq = RecipeShoppingBeautifier.beautifyRecipeIngredient(req)
            val alreadyInList = alreadyInRestockList.any { pantry ->
                MatchRecipeInventoryEngine.matchesIngredientName(
                    pantryName = pantry.name,
                    recipeIngredientName = beautifiedReq.ingredientName,
                    canonicalResolver = canonicalResolver
                )
            }
            MissingShoppingCandidate(
                recipeIngredient = beautifiedReq,
                displayLabel = MatchRecipeInventoryEngine.formatMissingIngredient(beautifiedReq),
                alreadyInStockShoppingList = alreadyInList,
                preselected = !alreadyInList
            )
        }

        return RecipeShoppingPlan(
            recipe = recipe,
            totalRequired = match.totalRequired,
            totalInStock = match.totalInStock,
            candidates = candidates
        )
    }

    fun buildItemsToInsert(
        recipe: Recipe,
        selectedIngredients: List<RecipeIngredient>,
        existingForRecipe: List<RecipeShoppingItem>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<RecipeShoppingItem> {
        val existingActiveKeys = existingForRecipe
            .filter { !it.isBought }
            .map { normalizeKey(RecipeShoppingBeautifier.beautify(it).ingredientName) }
            .toMutableSet()

        val result = mutableListOf<RecipeShoppingItem>()
        for (req in selectedIngredients) {
            val cleaned = RecipeShoppingBeautifier.beautifyRecipeIngredient(req)
            val cleanName = cleaned.ingredientName
            if (cleanName.isEmpty()) continue
            val key = normalizeKey(cleanName)
            if (existingActiveKeys.add(key)) {
                result.add(
                    RecipeShoppingItem(
                        recipeId = recipe.id,
                        recipeTitle = recipe.title,
                        ingredientName = cleanName,
                        quantity = cleaned.quantityRequired,
                        unit = cleaned.unit,
                        supplementalInfo = cleaned.supplementalInfo,
                        isBought = false,
                        createdAt = nowMillis
                    )
                )
            }
        }
        return result
    }

    internal fun isOutOfStockPermanent(ingredient: Ingredient): Boolean {
        if (!StockPolicy.requiresRestockPolicy(ingredient.stockPolicy)) {
            return false
        }
        val qty = ingredient.quantity
        return qty == null || qty <= ingredient.effectiveMinThreshold || ingredient.effectiveQuantity == 0.0
    }

    private fun normalizeKey(name: String): String {
        return name.trim().lowercase(Locale.ROOT)
    }
}
