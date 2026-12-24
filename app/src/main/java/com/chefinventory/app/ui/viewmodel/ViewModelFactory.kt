package com.chefinventory.app.ui.viewmodel

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.LocationRepository
import com.chefinventory.app.repo.RecipeRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/**
 * Fabrique centrale de [ViewModelProvider.Factory] instanciant l'ensemble des ViewModels de l'application
 * avec leurs dépôts Room, le dispatcher I/O et les fournisseurs de cache partagés.
 *
 * @property application Instance [Application] hôte.
 * @property locationRepository Dépôt Room des emplacements.
 * @property ingredientRepository Dépôt Room des ingrédients.
 * @property recipeRepository Dépôt Room optionnel des recettes (requis pour les ViewModels Recettes).
 * @property ioDispatcher Dispatcher coroutine utilisé pour les traitements I/O asynchrones.
 */
class ViewModelFactory(
    private val application: Application,
    private val locationRepository: LocationRepository,
    private val ingredientRepository: IngredientRepository,
    private val recipeRepository: RecipeRepository? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ViewModelProvider.Factory {

    /**
     * Instancie le [ViewModel] correspondant à [modelClass] en injectant ses dépendances requises.
     *
     * @param modelClass Classe Java du ViewModel demandé.
     * @return Instance nouvellement créée du ViewModel demandé.
     * @throws IllegalArgumentException Si un dépôt requis est absent ou si [modelClass] n'est pas reconnu.
     */
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        return when {
            modelClass.isAssignableFrom(MainViewModel::class.java) -> MainViewModel(
                ingredientRepository,
                recipeRepository,
                locationRepository,
                com.chefinventory.app.data.AppDatabase.getDatabase(application).recipeShoppingItemDao()
            ) as T
            modelClass.isAssignableFrom(LocationViewModel::class.java) -> LocationViewModel(locationRepository) as T
            modelClass.isAssignableFrom(InventoryViewModel::class.java) -> InventoryViewModel(application) as T
            modelClass.isAssignableFrom(BackupViewModel::class.java) -> BackupViewModel(application) as T
            modelClass.isAssignableFrom(IngredientViewModel::class.java) -> IngredientViewModel(ingredientRepository, locationRepository) as T
            modelClass.isAssignableFrom(EditIngredientViewModel::class.java) -> EditIngredientViewModel(application, ingredientRepository, locationRepository) as T
            modelClass.isAssignableFrom(MatchRecipeViewModel::class.java) -> {
                if (application is com.chefinventory.app.ChefInventoryApplication) {
                    MatchRecipeViewModel(
                        application = application,
                        ioDispatcher = ioDispatcher,
                        canonicalResolverProvider = { application.getOrLoadCanonicalResolver() }
                    ) as T
                } else {
                    val db = com.chefinventory.app.data.AppDatabase.getDatabase(application)
                    MatchRecipeViewModel(
                        application = application,
                        ioDispatcher = ioDispatcher,
                        openFoodFactsDao = db.openFoodFactsDao(),
                        ensureTaxonomySeeded = {
                            com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(application, db)
                        }
                    ) as T
                }
            }
            modelClass.isAssignableFrom(SetupInventoryViewModel::class.java) -> SetupInventoryViewModel(application, ioDispatcher = ioDispatcher) as T
            modelClass.isAssignableFrom(ShoppingListViewModel::class.java) -> ShoppingListViewModel(application, ioDispatcher = ioDispatcher) as T
            modelClass.isAssignableFrom(SearchRecipeViewModel::class.java) -> {
                val repo = if (recipeRepository != null) {
                    recipeRepository
                } else {
                    throw IllegalArgumentException("RecipeRepository required")
                }
                SearchRecipeViewModel(repo, ingredientRepository) as T
            }
            modelClass.isAssignableFrom(EditRecipeViewModel::class.java) -> {
                val repo = if (recipeRepository != null) {
                    recipeRepository
                } else {
                    throw IllegalArgumentException("RecipeRepository required")
                }
                EditRecipeViewModel(repo, locationRepository) as T
            }
            modelClass.isAssignableFrom(RecipeViewModel::class.java) -> {
                val repo = if (recipeRepository != null) {
                    recipeRepository
                } else {
                    throw IllegalArgumentException("RecipeRepository required")
                }
                RecipeViewModel(repo) as T
            }
            modelClass.isAssignableFrom(RecipeCategoryViewModel::class.java) -> {
                val repo = if (recipeRepository != null) {
                    recipeRepository
                } else {
                    throw IllegalArgumentException("RecipeRepository required")
                }
                RecipeCategoryViewModel(repo) as T
            }
            else -> throw IllegalArgumentException("Unknown ViewModel: ${modelClass.name}")
        }
    }
}
