package com.chefinventory.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.chefinventory.app.dao.IngredientDao
import com.chefinventory.app.dao.OpenFoodFactsDao
import com.chefinventory.app.dao.RecipeDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.utils.CanonicalIngredientResolver
import com.chefinventory.app.utils.MatchRecipeInventoryEngine
import com.chefinventory.app.utils.RecipeMatchResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MatchRecipeViewModel(
    application: Application,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val recipeDao: RecipeDao = AppDatabase.getDatabase(application).recipeDao(),
    private val ingredientDao: IngredientDao = AppDatabase.getDatabase(application).ingredientDao(),
    private val openFoodFactsDao: OpenFoodFactsDao? = null,
    private val ensureTaxonomySeeded: (suspend () -> Unit)? = null
) : AndroidViewModel(application) {

    private val _matchedRecipes = MutableLiveData<List<RecipeMatchResult>>()
    val matchedRecipes: LiveData<List<RecipeMatchResult>> = _matchedRecipes

    @Volatile
    private var cachedResolver: CanonicalIngredientResolver? = null

    fun calculateMatches(): Job = viewModelScope.launch(ioDispatcher) {
        val recipesWithIngredients = recipeDao.getAllRecipesWithIngredients()
        val pantryIngredients = ingredientDao.getAllSync()
        val resolver = resolveCanonicalResolver()

        val recipes = recipesWithIngredients.map { it.recipe }
        val recipeIngredientsMap = recipesWithIngredients.associate { it.recipe.id to it.ingredients }

        val matches = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = recipes,
            recipeIngredientsMap = recipeIngredientsMap,
            pantryIngredients = pantryIngredients,
            canonicalResolver = resolver
        )
        _matchedRecipes.postValue(matches)
    }

    private suspend fun resolveCanonicalResolver(): CanonicalIngredientResolver? {
        cachedResolver?.let { return it }
        val dao = openFoodFactsDao ?: return null
        val taxonomies = try {
            ensureTaxonomySeeded?.invoke()
            dao.getAllTaxonomyItems()
        } catch (_: Exception) {
            emptyList()
        }
        if (taxonomies.isEmpty()) return null
        return CanonicalIngredientResolver(taxonomies).also { cachedResolver = it }
    }
}
