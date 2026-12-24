package com.chefinventory.app.ui.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import com.chefinventory.app.dao.RecipeCategoryInfo
import com.chefinventory.app.repo.RecipeRepository

/**
 * ViewModel exposant les catégories de recettes accompagnées de leur nombre de recettes associées.
 *
 * @property repository Dépôt des recettes permettant de charger les catégories et leurs compteurs.
 */
class RecipeCategoryViewModel(private val repository: RecipeRepository) : ViewModel() {
    /** Flux LiveData des catégories de recettes avec le nombre de recettes par catégorie. */
    val recipeCategories: LiveData<List<RecipeCategoryInfo>> = repository.getRecipeCategoriesWithCount()
}
