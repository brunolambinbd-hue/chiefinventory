package com.chefinventory.app

import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.LocationRepository
import com.chefinventory.app.repo.RecipeRepository
import com.chefinventory.app.utils.GlobalExceptionHandler
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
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
}
