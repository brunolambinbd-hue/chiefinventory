package com.chefinventory.app.repo

import android.util.Log
import androidx.lifecycle.LiveData
import com.chefinventory.app.dao.RecipeCategoryInfo
import com.chefinventory.app.dao.RecipeDao
import com.chefinventory.app.dao.RecipeWithIngredients
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.utils.TextNormalizer
import java.text.Normalizer

class RecipeRepository(
    private val recipeDao: RecipeDao
) {

    val allRecipes: LiveData<List<Recipe>> = recipeDao.getAllRecipes()

    fun getAllRecipesWithIngredientsLiveData(): LiveData<List<RecipeWithIngredients>> = 
        recipeDao.getAllRecipesWithIngredientsLiveData()

    fun getRecipesByCategory(categoryId: Long): LiveData<List<Recipe>> = 
        recipeDao.getRecipesByCategory(categoryId)

    suspend fun getRecipeById(id: Long): Recipe? = recipeDao.getRecipeById(id)

    suspend fun insertRecipe(recipe: Recipe): Long = recipeDao.insertRecipe(recipe)

    suspend fun updateRecipe(recipe: Recipe): Unit = recipeDao.updateRecipe(recipe)

    suspend fun deleteRecipe(recipe: Recipe): Unit = recipeDao.deleteRecipe(recipe)

    /**
     * Recherche des recettes contenant les ingrédients fournis.
     */
    suspend fun searchRecipesByIngredients(availableIngredients: List<String>): List<Pair<Recipe, Int>> {
        val allWithIngredients = recipeDao.getAllRecipesWithIngredients()
        val normalizedAvailable = availableIngredients.map { normalize(it) }

        return allWithIngredients.map { item ->
            val recipeIngredients = item.ingredients.map { normalize(it.ingredientName) }
            val matchCount = calculateRecipeMatchCount(recipeIngredients, normalizedAvailable)
            Pair(item.recipe, matchCount)
        }
        .filter { it.second > 0 }
        .sortedByDescending { it.second }
    }

    suspend fun insertRecipeIngredients(ingredients: List<RecipeIngredient>) {
        if (ingredients.isEmpty()) return
        
        Log.d("RecipeRepository", "Insertion de ${ingredients.size} ingrédients pour la recette")
        
        recipeDao.insertRecipeIngredients(ingredients)
    }

    fun getIngredientsForRecipe(recipeId: Long): LiveData<List<RecipeIngredient>> = 
        recipeDao.getIngredientsForRecipe(recipeId)

    suspend fun deleteIngredientsByRecipeId(recipeId: Long): Unit = 
        recipeDao.deleteIngredientsByRecipeId(recipeId)

    fun getRecipeCategoriesWithCount(): LiveData<List<RecipeCategoryInfo>> = 
        recipeDao.getRecipeCategoriesWithCount()

    companion object {
        fun normalize(input: String): String {
            val temp = Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
            return temp.replace(TextNormalizer.DIACRITICS, "")
                       .replace(" ", "")
                       .replace("-", "")
        }

        fun isIngredientMatching(recipeIng: String, availIng: String): Boolean {
            if (recipeIng.contains(availIng)) {
                return true
            } else {
                return availIng.contains(recipeIng)
            }
        }

        fun calculateRecipeMatchCount(recipeIngredients: List<String>, normalizedAvailable: List<String>): Int {
            return recipeIngredients.count { recipeIng ->
                normalizedAvailable.any { availIng -> isIngredientMatching(recipeIng, availIng) }
            }
        }
    }
}
