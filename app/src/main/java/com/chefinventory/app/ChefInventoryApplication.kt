package com.chefinventory.app

import android.app.Application
import com.chefinventory.app.dao.OpenFoodFactsDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.LocationRepository
import com.chefinventory.app.repo.RecipeRepository
import com.chefinventory.app.repository.OpenFoodFactsRepository
import com.chefinventory.app.utils.CanonicalIngredientResolver
import com.chefinventory.app.utils.GlobalExceptionHandler
import com.chefinventory.app.utils.IngredientParser
import com.chefinventory.app.utils.OcrVocabularyLoader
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
    private val taxonomyCleanNamesMutex = Mutex()

    @Volatile
    private var _canonicalIngredientResolver: CanonicalIngredientResolver? = null

    @Volatile
    private var _taxonomyCleanNames: List<String>? = null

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
                val vocabulary = OcrVocabularyLoader.loadFromContext(this@ChefInventoryApplication)
                CanonicalIngredientResolver(taxonomies, vocabulary)
                    .also { _canonicalIngredientResolver = it }
            }
        }
    }

    /**
     * Returns the application-wide cached list of French taxonomy names and synonyms
     * used for clickable ingredient linking and OCR parsing, ensuring seeding and Room
     * loading run at most once across all activities.
     *
     * @param openFoodFactsDao DAO used to fetch taxonomy entries (defaults to [database] DAO).
     * @param ensureTaxonomySeeded Optional seeding callback invoked once before loading.
     * @return Cached list of searchable taxonomy names, or an empty list if unavailable.
     */
    suspend fun getOrLoadTaxonomyCleanNames(
        openFoodFactsDao: OpenFoodFactsDao = database.openFoodFactsDao(),
        ensureTaxonomySeeded: (suspend () -> Unit)? = {
            OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(this, database)
        }
    ): List<String> {
        val existing = _taxonomyCleanNames
        if (existing != null) {
            return existing
        }
        return taxonomyCleanNamesMutex.withLock {
            val cached = _taxonomyCleanNames
            if (cached != null) {
                return@withLock cached
            }
            val names = try {
                ensureTaxonomySeeded?.invoke()
                OpenFoodFactsRepository(openFoodFactsDao).getAllCleanNames()
            } catch (_: Exception) {
                emptyList()
            }
            if (names.isNotEmpty()) {
                _taxonomyCleanNames = names
            }
            names
        }
    }

    /**
     * Clears the cached [CanonicalIngredientResolver] (e.g., after database restore or in tests).
     */
    fun clearCanonicalResolverCache() {
        _canonicalIngredientResolver = null
    }

    /**
     * Clears all in-memory taxonomy caches across the application:
     * - [CanonicalIngredientResolver] singleton,
     * - cached French taxonomy names/synonyms list,
     * - [OpenFoodFactsRepository] static RAM cache,
     * - [IngredientParser] core span index cache.
     */
    fun clearTaxonomyCaches() {
        _canonicalIngredientResolver = null
        _taxonomyCleanNames = null
        OpenFoodFactsRepository.clearStaticCache()
        IngredientParser.clearCoreSpanIndexCache()
    }

    /**
     * Réinitialise les références de dépôts et caches applicatifs après une fermeture/restauration
     * de la base de données afin qu'aucun DAO ne pointe vers une instance [AppDatabase] fermée.
     */
    fun resetRepositories() {
        _locationRepository = null
        _ingredientRepository = null
        _recipeRepository = null
        clearTaxonomyCaches()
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
