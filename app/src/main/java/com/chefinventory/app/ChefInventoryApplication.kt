package com.chefinventory.app

import android.app.Application
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.LocationRepository
import com.chefinventory.app.repo.RecipeRepository
import com.chefinventory.app.utils.GlobalExceptionHandler
import com.parabd.lib.traceability.utils.LogManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Application class providing repository singletons.
 */
open class ChefInventoryApplication : Application() {
    val database: AppDatabase
        get() = AppDatabase.getDatabase(this)

    private var _locationRepository: LocationRepository? = null
    open var locationRepository: LocationRepository
        get() = _locationRepository ?: LocationRepository(database.locationDao()).also { _locationRepository = it }
        set(value) { _locationRepository = value }

    private var _ingredientRepository: IngredientRepository? = null
    open var ingredientRepository: IngredientRepository
        get() = _ingredientRepository ?: IngredientRepository(database.ingredientDao()).also { _ingredientRepository = it }
        set(value) { _ingredientRepository = value }

    private var _recipeRepository: RecipeRepository? = null
    open var recipeRepository: RecipeRepository
        get() = _recipeRepository ?: RecipeRepository(database.recipeDao()).also { _recipeRepository = it }
        set(value) { _recipeRepository = value }

    private var globalExceptionHandler: GlobalExceptionHandler? = null

    /**
     * Réinitialise les références de dépôts après une fermeture/restauration de la base de données
     * afin qu'aucun DAO ne pointe vers une instance [AppDatabase] fermée.
     */
    fun resetRepositories() {
        _locationRepository = null
        _ingredientRepository = null
        _recipeRepository = null
    }

    override fun onCreate() {
        super.onCreate()
        // Rétablissement du gestionnaire d'exceptions global
        val handler = GlobalExceptionHandler(this)
        globalExceptionHandler = handler
        Thread.setDefaultUncaughtExceptionHandler(handler)
    }

    override fun onTerminate() {
        globalExceptionHandler?.uninstallIfCurrent()
        globalExceptionHandler = null
        super.onTerminate()
    }
}
