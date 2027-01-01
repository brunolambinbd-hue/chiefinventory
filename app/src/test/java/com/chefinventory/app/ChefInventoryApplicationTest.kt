package com.chefinventory.app

import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.LocationRepository
import com.chefinventory.app.repo.RecipeRepository
import com.chefinventory.app.utils.GlobalExceptionHandler
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import kotlinx.coroutines.async
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite de tests unitaires de Type B vérifiant l'initialisation et les singletons de [ChefInventoryApplication].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChefInventoryApplicationTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testChefInventoryApplication_SingletonsAndRepositories() {
        val app = ApplicationProvider.getApplicationContext<ChefInventoryApplication>()
        app.onCreate()

        // 1. Database lazy property
        assertThat(app.database).isNotNull()

        // 2. Default LocationRepository getter and custom setter
        val defaultLocRepo = app.locationRepository
        assertThat(defaultLocRepo).isNotNull()

        val mockLocRepo = mock<LocationRepository>()
        app.locationRepository = mockLocRepo
        assertThat(app.locationRepository).isEqualTo(mockLocRepo)

        // 3. Default IngredientRepository getter and custom setter
        val defaultIngrRepo = app.ingredientRepository
        assertThat(defaultIngrRepo).isNotNull()

        val mockIngrRepo = mock<IngredientRepository>()
        app.ingredientRepository = mockIngrRepo
        assertThat(app.ingredientRepository).isEqualTo(mockIngrRepo)

        // 4. Default RecipeRepository getter and custom setter
        val defaultRecipeRepo = app.recipeRepository
        assertThat(defaultRecipeRepo).isNotNull()

        val mockRecipeRepo = mock<RecipeRepository>()
        app.recipeRepository = mockRecipeRepo
        assertThat(app.recipeRepository).isEqualTo(mockRecipeRepo)

        // 5. Uncaught exception handler
        val handler = Thread.getDefaultUncaughtExceptionHandler()
        assertThat(handler).isInstanceOf(GlobalExceptionHandler::class.java)
    }

    /**
     * Verifies that [ChefInventoryApplication.getOrLoadCanonicalResolver] caches the resolver
     * across calls, returns null on empty/failing taxonomy, and invalidates on [ChefInventoryApplication.resetRepositories].
     */
    @Test
    @CoveredRequirement("4.6.1.1")
    fun testCanonicalResolverCache_LoadsOnceReusesAndInvalidatesOnReset() = kotlinx.coroutines.test.runTest {
        val app = ApplicationProvider.getApplicationContext<ChefInventoryApplication>()
        app.clearCanonicalResolverCache()

        val mockDao = mock<com.chefinventory.app.dao.OpenFoodFactsDao>()
        var seedCalls = 0
        var daoCalls = 0
        val sampleTaxonomy = listOf(
            com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                cleanName = "lasagnes",
                canonicalId = "en:lasagne"
            )
        )

        // 1. Empty taxonomy returns null and does not cache null permanently
        org.mockito.kotlin.whenever(mockDao.getAllTaxonomyItems()).thenReturn(emptyList())
        assertThat(app.getOrLoadCanonicalResolver(mockDao) { seedCalls++ }).isNull()
        assertThat(seedCalls).isEqualTo(1)

        // 2. Failing DAO returns null cleanly
        val failingDao = mock<com.chefinventory.app.dao.OpenFoodFactsDao>()
        org.mockito.kotlin.whenever(failingDao.getAllTaxonomyItems()).thenThrow(RuntimeException("db error"))
        assertThat(app.getOrLoadCanonicalResolver(failingDao) { seedCalls++ }).isNull()

        // 3. Valid taxonomy is loaded once and reused on subsequent calls
        org.mockito.kotlin.whenever(mockDao.getAllTaxonomyItems()).thenAnswer {
            daoCalls++
            sampleTaxonomy
        }
        val first = app.getOrLoadCanonicalResolver(mockDao) { seedCalls++ }
        val second = app.getOrLoadCanonicalResolver(mockDao) { seedCalls++ }
        assertThat(first).isNotNull()
        assertThat(second).isSameInstanceAs(first)
        assertThat(daoCalls).isEqualTo(1)

        // 4. resetRepositories() clears the resolver cache so next call reloads
        app.resetRepositories()
        val third = app.getOrLoadCanonicalResolver(mockDao) { seedCalls++ }
        assertThat(third).isNotNull()
        assertThat(third).isNotSameInstanceAs(first)
        assertThat(daoCalls).isEqualTo(2)

        app.clearCanonicalResolverCache()
    }

    /**
     * Couvre les branches restantes de [ChefInventoryApplication] :
     * - double-checked locking sous `canonicalResolverMutex.withLock` lors d'appels concurrents (lignes 64–65),
     * - appel avec `ensureTaxonomySeeded == null` (ligne 68),
     * - [ChefInventoryApplication.onTerminate] lorsque `globalExceptionHandler == null` (ligne 113).
     */
    @Test
    @CoveredRequirement("4.6.1.1")
    fun testCanonicalResolverConcurrencyNullSeederAndRepeatedOnTerminate() = kotlinx.coroutines.test.runTest {
        val app = ApplicationProvider.getApplicationContext<ChefInventoryApplication>()
        app.clearCanonicalResolverCache()

        val mockDao = mock<com.chefinventory.app.dao.OpenFoodFactsDao>()
        var daoCalls = 0
        val sampleTaxonomy = listOf(
            com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                cleanName = "tomates",
                canonicalId = "en:tomato"
            )
        )
        org.mockito.kotlin.whenever(mockDao.getAllTaxonomyItems()).thenAnswer {
            daoCalls++
            sampleTaxonomy
        }

        // 1. Concurrence sur canonicalResolverMutex.withLock -> 2e coroutine prend return@withLock cached (L64-L65)
        val enteredLock = kotlinx.coroutines.CompletableDeferred<Unit>()
        val releaseFirst = kotlinx.coroutines.CompletableDeferred<Unit>()

        val firstDeferred = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            app.getOrLoadCanonicalResolver(mockDao) {
                enteredLock.complete(Unit)
                releaseFirst.await()
            }
        }
        enteredLock.await()

        val secondDeferred = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            app.getOrLoadCanonicalResolver(mockDao, ensureTaxonomySeeded = null)
        }

        releaseFirst.complete(Unit)
        val firstResult = firstDeferred.await()
        val secondResult = secondDeferred.await()

        assertThat(firstResult).isNotNull()
        assertThat(secondResult).isSameInstanceAs(firstResult)
        assertThat(daoCalls).isEqualTo(1)

        // 2. Appel avec ensureTaxonomySeeded == null sur cache vidé (L68)
        app.clearCanonicalResolverCache()
        val loadedWithoutSeeder = app.getOrLoadCanonicalResolver(mockDao, ensureTaxonomySeeded = null)
        assertThat(loadedWithoutSeeder).isNotNull()
        assertThat(daoCalls).isEqualTo(2)

        // 3. onTerminate() après onCreate() puis second appel avec globalExceptionHandler == null (L113)
        app.onCreate()
        app.onTerminate()
        app.onTerminate()

        app.clearTaxonomyCaches()
    }

    /**
     * Verifies that [ChefInventoryApplication.getOrLoadTaxonomyCleanNames] caches French taxonomy
     * names across calls (skipping repeated seeding and Room queries), handles empty/failing DAO,
     * and invalidates cleanly on [ChefInventoryApplication.clearTaxonomyCaches] / [ChefInventoryApplication.resetRepositories].
     */
    @Test
    @CoveredRequirement("4.6.1.1")
    fun testTaxonomyCleanNamesCache_LoadsOnceReusesAndInvalidatesOnReset() = kotlinx.coroutines.test.runTest {
        val app = ApplicationProvider.getApplicationContext<ChefInventoryApplication>()
        app.clearTaxonomyCaches()

        val mockDao = mock<com.chefinventory.app.dao.OpenFoodFactsDao>()
        var seedCalls = 0
        var daoCalls = 0
        val sampleTaxonomy = listOf(
            com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                cleanName = "tomates",
                synonyms = "tomate fraîche, tomates rondes",
                canonicalId = "en:tomato"
            )
        )

        // 1. Empty DAO returns empty list and does not permanently cache emptiness
        org.mockito.kotlin.whenever(mockDao.getAllCleanNames()).thenReturn(emptyList())
        org.mockito.kotlin.whenever(mockDao.getAllTaxonomyItems()).thenReturn(emptyList())
        assertThat(app.getOrLoadTaxonomyCleanNames(mockDao) { seedCalls++ }).isEmpty()
        assertThat(seedCalls).isEqualTo(1)

        // 2. Seeder exception returns empty list cleanly
        val failingSeedNames = app.getOrLoadTaxonomyCleanNames(mockDao) {
            throw IllegalStateException("seed failed")
        }
        assertThat(failingSeedNames).isEmpty()

        // 3. Populated DAO loads once and subsequent calls skip both seeder and DAO
        org.mockito.kotlin.whenever(mockDao.getAllCleanNames()).thenReturn(listOf("tomates"))
        org.mockito.kotlin.whenever(mockDao.getAllTaxonomyItems()).thenAnswer {
            daoCalls++
            sampleTaxonomy
        }
        val first = app.getOrLoadTaxonomyCleanNames(mockDao) { seedCalls++ }
        val second = app.getOrLoadTaxonomyCleanNames(mockDao) { seedCalls++ }
        assertThat(first).containsAtLeast("tomates", "tomate fraîche", "tomates rondes")
        assertThat(second).isSameInstanceAs(first)
        assertThat(seedCalls).isEqualTo(2)
        assertThat(daoCalls).isEqualTo(1)

        // 4. resetRepositories() clears all taxonomy caches so next call reloads cleanly
        app.resetRepositories()
        val third = app.getOrLoadTaxonomyCleanNames(mockDao) { seedCalls++ }
        assertThat(third).containsAtLeast("tomates", "tomate fraîche")
        assertThat(seedCalls).isEqualTo(3)
        assertThat(daoCalls).isEqualTo(2)

        app.clearTaxonomyCaches()
    }

    @Test
    @CoveredRequirement("4.6.1.1")
    fun testTaxonomyCleanNamesConcurrencyNullSeederAndDefaultArgs() = kotlinx.coroutines.test.runTest {
        val app = ApplicationProvider.getApplicationContext<ChefInventoryApplication>()
        app.clearTaxonomyCaches()

        val mockDao = mock<com.chefinventory.app.dao.OpenFoodFactsDao>()
        var daoCalls = 0
        val sampleTaxonomy = listOf(
            com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                cleanName = "tomates",
                synonyms = "tomate fraîche",
                canonicalId = "en:tomato"
            )
        )
        org.mockito.kotlin.whenever(mockDao.getAllCleanNames()).thenReturn(listOf("tomates"))
        org.mockito.kotlin.whenever(mockDao.getAllTaxonomyItems()).thenAnswer {
            daoCalls++
            sampleTaxonomy
        }

        // 1. Concurrence sur taxonomyCleanNamesMutex.withLock -> 2e coroutine prend return@withLock cached (L111-112)
        val enteredLock = kotlinx.coroutines.CompletableDeferred<Unit>()
        val releaseFirst = kotlinx.coroutines.CompletableDeferred<Unit>()

        val firstDeferred = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            app.getOrLoadTaxonomyCleanNames(mockDao) {
                enteredLock.complete(Unit)
                releaseFirst.await()
            }
        }
        enteredLock.await()

        val secondDeferred = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            app.getOrLoadTaxonomyCleanNames(mockDao, ensureTaxonomySeeded = null)
        }

        releaseFirst.complete(Unit)
        val firstResult = firstDeferred.await()
        val secondResult = secondDeferred.await()

        assertThat(firstResult).containsAtLeast("tomates", "tomate fraîche")
        assertThat(secondResult).isSameInstanceAs(firstResult)
        assertThat(daoCalls).isEqualTo(1)

        // 2. Appel avec ensureTaxonomySeeded == null sur cache vidé (L115)
        app.clearTaxonomyCaches()
        val loadedWithoutSeeder = app.getOrLoadTaxonomyCleanNames(mockDao, ensureTaxonomySeeded = null)
        assertThat(loadedWithoutSeeder).contains("tomates")
        assertThat(daoCalls).isEqualTo(2)

        // 3. Appel avec les paramètres par défaut (database + OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty, L99-103)
        app.clearTaxonomyCaches()
        try {
            val defaultNames = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                app.getOrLoadTaxonomyCleanNames()
            }
            assertThat(defaultNames).isNotEmpty()
        } finally {
            app.clearTaxonomyCaches()
            com.chefinventory.app.data.AppDatabase.closeInstance()
        }
    }
}
