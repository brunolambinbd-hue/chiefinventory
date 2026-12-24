package com.chefinventory.app.ui.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chefinventory.app.dao.RecipeWithIngredients
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.RecipeRepository
import kotlinx.coroutines.launch

/**
 * ViewModel permettant de rechercher des recettes à partir d'un ensemble d'ingrédients sélectionnés.
 *
 * @property recipeRepository Dépôt Room des recettes.
 * @property ingredientRepository Dépôt Room des ingrédients du garde-manger.
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
class SearchRecipeViewModel(
    private val recipeRepository: RecipeRepository,
    private val ingredientRepository: IngredientRepository
) : ViewModel() {

    private val _searchResults = MutableLiveData<List<Pair<Recipe, Int>>>(emptyList())

    /** Liste des recettes correspondantes associées à leur nombre d'ingrédients en commun. */
    val searchResults: LiveData<List<Pair<Recipe, Int>>> = _searchResults

    private val _selectedIngredients = MutableLiveData<MutableSet<String>>(mutableSetOf())

    /** Ensemble des noms d'ingrédients actuellement sélectionnés par l'utilisateur. */
    val selectedIngredients: LiveData<MutableSet<String>> = _selectedIngredients

    /** Flux LiveData de l'ensemble des recettes accompagnées de leurs ingrédients. */
    val recipesWithIngredients: LiveData<List<RecipeWithIngredients>> = recipeRepository.getAllRecipesWithIngredientsLiveData()

    /** Flux LiveData de tous les ingrédients disponibles dans le garde-manger. */
    val allIngredients: LiveData<List<Ingredient>> = ingredientRepository.getAll()

    /**
     * Ajoute ou retire [name] de la sélection d'ingrédients puis relance la recherche.
     *
     * @param name Nom de l'ingrédient à basculer dans la sélection.
     */
    fun toggleIngredient(name: String) {
        val current = toggleIngredientSet(_selectedIngredients.value, name)
        _selectedIngredients.value = current
        performSearch()
    }

    /**
     * Réinitialise la sélection d'ingrédients et vide les résultats de recherche.
     */
    fun clearSelection() {
        _selectedIngredients.value = mutableSetOf()
        _searchResults.value = emptyList()
    }

    /**
     * Exécute la recherche de recettes correspondant aux ingrédients actuellement sélectionnés.
     */
    @androidx.annotation.VisibleForTesting
    internal fun performSearch() {
        val set = _selectedIngredients.value
        val selected = if (set != null) {
            set.toList()
        } else {
            emptyList()
        }

        if (selected.isEmpty()) {
            _searchResults.value = emptyList()
            return
        }

        viewModelScope.launch {
            val results = recipeRepository.searchRecipesByIngredients(selected)
            _searchResults.value = results
        }
    }

    companion object {
        /**
         * Bascule la présence de [name] dans [currentSet] (crée un nouvel ensemble si [currentSet] est nul).
         *
         * @param currentSet Ensemble courant d'ingrédients sélectionnés, ou `null`.
         * @param name Nom de l'ingrédient à ajouter ou retirer.
         * @return L'ensemble mis à jour après bascule.
         */
        fun toggleIngredientSet(currentSet: MutableSet<String>?, name: String): MutableSet<String> {
            val set = if (currentSet != null) {
                currentSet
            } else {
                mutableSetOf()
            }

            if (set.contains(name)) {
                set.remove(name)
            } else {
                set.add(name)
            }

            return set
        }
    }
}
