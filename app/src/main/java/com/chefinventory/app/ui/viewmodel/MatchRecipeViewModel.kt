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
import com.chefinventory.app.utils.OcrVocabularyLoader
import com.chefinventory.app.utils.RecipeMatchResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * ViewModel evaluating recipe feasibility against the user's pantry inventory.
 *
 * @param application Host Android application.
 * @param ioDispatcher Coroutine dispatcher used for database and matching computation.
 * @param recipeDao DAO providing recipes with their ingredients.
 * @param ingredientDao DAO providing current pantry ingredients.
 * @param openFoodFactsDao Optional taxonomy DAO fallback when [canonicalResolverProvider] is not supplied.
 * @param ensureTaxonomySeeded Optional taxonomy seeding callback used with [openFoodFactsDao].
 * @param canonicalResolverProvider Optional shared provider returning an application-cached [CanonicalIngredientResolver].
 */
class MatchRecipeViewModel(
    application: Application,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val recipeDao: RecipeDao = AppDatabase.getDatabase(application).recipeDao(),
    private val ingredientDao: IngredientDao = AppDatabase.getDatabase(application).ingredientDao(),
    private val openFoodFactsDao: OpenFoodFactsDao? = null,
    private val ensureTaxonomySeeded: (suspend () -> Unit)? = null,
    private val canonicalResolverProvider: (suspend () -> CanonicalIngredientResolver?)? = null
) : AndroidViewModel(application) {

    private val _matchedRecipes = MutableLiveData<List<RecipeMatchResult>>()

    /** Liste ordonnée des recettes évaluées par faisabilité par rapport au garde-manger. */
    val matchedRecipes: LiveData<List<RecipeMatchResult>> = _matchedRecipes

    @Volatile
    private var cachedResolver: CanonicalIngredientResolver? = null

    /**
     * Loads pantry stock, recipes, OCR culinary vocabulary, and canonical taxonomy resolver
     * on [ioDispatcher], then posts ranked [RecipeMatchResult] entries to [matchedRecipes].
     *
     * @return The launched coroutine [Job].
     */
    fun calculateMatches(): Job = viewModelScope.launch(ioDispatcher) {
        OcrVocabularyLoader.loadFromContext(getApplication())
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

    /**
     * Resolves the offline [CanonicalIngredientResolver], preferring the shared application cache
     * via [canonicalResolverProvider] before falling back to local [openFoodFactsDao] loading.
     *
     * @return Ready [CanonicalIngredientResolver] or `null` if unavailable.
     */
    private suspend fun resolveCanonicalResolver(): CanonicalIngredientResolver? {
        if (canonicalResolverProvider != null) {
            return canonicalResolverProvider.invoke()
        }
        val existing = cachedResolver
        if (existing != null) {
            return existing
        }
        val dao = openFoodFactsDao ?: return null
        val taxonomies = try {
            ensureTaxonomySeeded?.invoke()
            dao.getAllTaxonomyItems()
        } catch (_: Exception) {
            emptyList()
        }
        if (taxonomies.isEmpty()) {
            return null
        }
        val vocabulary = OcrVocabularyLoader.loadFromContext(getApplication())
        return CanonicalIngredientResolver(taxonomies, vocabulary).also { cachedResolver = it }
    }
}
