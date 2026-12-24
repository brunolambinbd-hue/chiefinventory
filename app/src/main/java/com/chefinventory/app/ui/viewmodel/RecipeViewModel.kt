package com.chefinventory.app.ui.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.MediatorLiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.switchMap
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.repo.RecipeRepository

/**
 * ViewModel de la liste des recettes gérant le filtrage dynamique par catégorie et par recherche textuelle.
 *
 * @property repository Dépôt Room des recettes.
 */
class RecipeViewModel(private val repository: RecipeRepository) : ViewModel() {

    private val _searchQuery = MutableLiveData("")
    private val _categoryId = MutableLiveData<Long>(-1L)

    // Par défaut on affiche TOUT (categoryId = -1)
    private val _baseRecipes = _categoryId.switchMap { catId ->
        resolveBaseRecipes(catId, repository)
    }

    /** Flux LiveData des recettes filtrées selon la catégorie active et la requête de recherche. */
    val recipes: LiveData<List<Recipe>> = MediatorLiveData<List<Recipe>>().apply {
        fun update() {
            val query = _searchQuery.value
            val baseList = _baseRecipes.value
            val list = if (baseList != null) {
                baseList
            } else {
                emptyList()
            }

            value = filterRecipes(list, query)
        }

        addSource(_baseRecipes) { update() }
        addSource(_searchQuery) { update() }
    }

    /**
     * Met à jour le texte de recherche appliqué sur les titres et instructions des recettes.
     *
     * @param query Terme de recherche saisi par l'utilisateur.
     */
    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    /**
     * Sélectionne la catégorie de recettes à afficher (`-1L` pour toutes les catégories).
     *
     * @param id Identifiant de la catégorie cible, ou `-1L` pour désactiver le filtre de catégorie.
     */
    fun setCategoryId(id: Long) {
        _categoryId.value = id
    }

    companion object {
        /**
         * Résout la source LiveData des recettes de base selon [catId] (toutes les recettes si nul ou `-1L`).
         *
         * @param catId Identifiant de catégorie filtrée, ou `null`/`-1L` pour tout afficher.
         * @param repository Dépôt des recettes à interroger.
         * @return LiveData contenant la liste de recettes de base.
         */
        fun resolveBaseRecipes(catId: Long?, repository: RecipeRepository): LiveData<List<Recipe>> {
            if (catId == null || catId == -1L) {
                return repository.allRecipes
            } else {
                return repository.getRecipesByCategory(catId)
            }
        }

        /**
         * Filtre [recipes] de manière insensible à la casse sur le titre et les instructions selon [query].
         *
         * @param recipes Liste des recettes candidates.
         * @param query Requête de recherche optionnelle.
         * @return Liste filtrée, ou [recipes] intacte si [query] est nulle ou blanche.
         */
        fun filterRecipes(recipes: List<Recipe>, query: String?): List<Recipe> {
            val cleanQuery = if (!query.isNullOrBlank()) {
                query.trim()
            } else {
                ""
            }

            if (cleanQuery.isBlank()) {
                return recipes
            }

            return recipes.filter { recipe ->
                val titleMatches = recipe.title.contains(cleanQuery, ignoreCase = true)
                val instructions = recipe.instructions
                val instructionsMatches = if (instructions != null) {
                    instructions.contains(cleanQuery, ignoreCase = true)
                } else {
                    false
                }

                titleMatches || instructionsMatches
            }
        }
    }
}
