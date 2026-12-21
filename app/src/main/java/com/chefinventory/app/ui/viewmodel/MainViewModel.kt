package com.chefinventory.app.ui.viewmodel

import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import com.chefinventory.app.dao.RecipeShoppingItemDao
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.LocationRepository
import com.chefinventory.app.repo.RecipeRepository

/**
 * ViewModel for the main dashboard (Stock, Ingredients, Pantry, Locations, Recipes, Shopping List).
 */
class MainViewModel(
    private val ingredientRepository: IngredientRepository,
    private val recipeRepository: RecipeRepository? = null,
    private val locationRepository: LocationRepository? = null,
    private val recipeShoppingItemDao: RecipeShoppingItemDao? = null
) : ViewModel() {

    /** Ingredient stats */
    val allIngredients: LiveData<List<Ingredient>> = ingredientRepository.getAll()

    /** Shopping list / out of stock ingredients */
    val outOfStockIngredients: LiveData<List<Ingredient>> = ingredientRepository.getOutOfStockIngredients()

    /** Shopping list items added from planned recipes */
    val recipeShoppingItems: LiveData<List<RecipeShoppingItem>>? = recipeShoppingItemDao?.getAll()

    /** Ingredient storage locations & drawers */
    val ingredientLocations: LiveData<List<Location>>? =
        locationRepository?.getAllByType(LocationType.INGREDIENT)

    /** Recipe stats */
    val allRecipes: LiveData<List<Recipe>>? = recipeRepository?.allRecipes
}
