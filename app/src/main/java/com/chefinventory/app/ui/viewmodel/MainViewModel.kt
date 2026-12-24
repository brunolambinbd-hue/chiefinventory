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
 * ViewModel du tableau de bord principal agrégeant les flux LiveData du garde-manger,
 * de la liste de courses (stock + recettes), des emplacements et des recettes.
 *
 * @property ingredientRepository Dépôt fournissant les ingrédients du garde-manger et les ruptures.
 * @property recipeRepository Dépôt optionnel fournissant les recettes enregistrées.
 * @property locationRepository Dépôt optionnel fournissant les emplacements de stockage.
 * @property recipeShoppingItemDao DAO optionnel exposant les articles de courses issus des recettes.
 */
class MainViewModel(
    private val ingredientRepository: IngredientRepository,
    private val recipeRepository: RecipeRepository? = null,
    private val locationRepository: LocationRepository? = null,
    private val recipeShoppingItemDao: RecipeShoppingItemDao? = null
) : ViewModel() {

    /** Liste complète des ingrédients du garde-manger (statistiques et indicateurs de stock). */
    val allIngredients: LiveData<List<Ingredient>> = ingredientRepository.getAll()

    /** Ingrédients en rupture ou sous le seuil d'alerte à réapprovisionner. */
    val outOfStockIngredients: LiveData<List<Ingredient>> = ingredientRepository.getOutOfStockIngredients()

    /** Articles de la liste de courses ajoutés depuis les recettes planifiées. */
    val recipeShoppingItems: LiveData<List<RecipeShoppingItem>>? = recipeShoppingItemDao?.getAll()

    /** Emplacements et tiroirs de stockage de type ingrédient. */
    val ingredientLocations: LiveData<List<Location>>? =
        locationRepository?.getAllByType(LocationType.INGREDIENT)

    /** Liste complète des recettes enregistrées (compteur du tableau de bord). */
    val allRecipes: LiveData<List<Recipe>>? = recipeRepository?.allRecipes
}
