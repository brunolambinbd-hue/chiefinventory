package com.chefinventory.app

import android.app.Application
import com.chefinventory.app.dao.OpenFoodFactsDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.LocationRepository
import com.chefinventory.app.repo.RecipeRepository
import com.chefinventory.app.utils.CanonicalIngredientResolver
import com.chefinventory.app.utils.GlobalExceptionHandler
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Application class providing repository singletons and shared offline taxonomy caches.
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

    private val canonicalResolverMutex = Mutex()

    @Volatile
    private var _canonicalIngredientResolver: CanonicalIngredientResolver? = null

    private var globalExceptionHandler: GlobalExceptionHandler? = null

    /**
     * Returns the application-wide cached [CanonicalIngredientResolver], loading and indexing
     * the offline Open Food Facts taxonomy at most once across all activities and dialogs.
     *
     * @param openFoodFactsDao DAO used to fetch taxonomy entries (defaults to [database] DAO).
     * @param ensureTaxonomySeeded Optional seeding callback invoked once before loading.
     * @return Cached [CanonicalIngredientResolver], or `null` if the taxonomy is empty or unreadable.
     */
    suspend fun getOrLoadCanonicalResolver(
        openFoodFactsDao: OpenFoodFactsDao = database.openFoodFactsDao(),
        ensureTaxonomySeeded: (suspend () -> Unit)? = {
            OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(this, database)
        }
    ): CanonicalIngredientResolver? {
        val existing = _canonicalIngredientResolver
        if (existing != null) {
            return existing
        }
        return canonicalResolverMutex.withLock {
            val cached = _canonicalIngredientResolver
            if (cached != null) {
                return@withLock cached
            }
            val taxonomies = try {
                ensureTaxonomySeeded?.invoke()
                openFoodFactsDao.getAllTaxonomyItems()
            } catch (_: Exception) {
                emptyList()
            }
            if (taxonomies.isEmpty()) {
                null
            } else {
                CanonicalIngredientResolver(taxonomies).also { _canonicalIngredientResolver = it }
            }
        }
    }

    /**
     * Clears the cached [CanonicalIngredientResolver] (e.g., after database restore or in tests).
     */
    fun clearCanonicalResolverCache() {
        _canonicalIngredientResolver = null
    }

    /**
     * Réinitialise les références de dépôts et caches applicatifs après une fermeture/restauration
     * de la base de données afin qu'aucun DAO ne pointe vers une instance [AppDatabase] fermée.
     */
    fun resetRepositories() {
        _locationRepository = null
        _ingredientRepository = null
        _recipeRepository = null
        clearCanonicalResolverCache()
    }

    /**
     * Installs the global uncaught exception handler on application startup.
     */
    override fun onCreate() {
        super.onCreate()
        val handler = GlobalExceptionHandler(this)
        globalExceptionHandler = handler
        Thread.setDefaultUncaughtExceptionHandler(handler)
    }

    /**
     * Uninstalls the global uncaught exception handler on application termination.
     */
    override fun onTerminate() {
        globalExceptionHandler?.uninstallIfCurrent()
        globalExceptionHandler = null
        super.onTerminate()
    }
}
