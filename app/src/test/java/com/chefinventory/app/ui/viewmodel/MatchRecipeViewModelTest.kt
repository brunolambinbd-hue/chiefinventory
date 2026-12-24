package com.chefinventory.app.ui.viewmodel

import android.app.Application
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.dao.IngredientDao
import com.chefinventory.app.dao.RecipeDao
import com.chefinventory.app.dao.RecipeWithIngredients
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MatchRecipeViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private lateinit var app: Application
    private lateinit var mockRecipeDao: RecipeDao
    private lateinit var mockIngrDao: IngredientDao
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        app = ApplicationProvider.getApplicationContext()
        mockRecipeDao = mock()
        mockIngrDao = mock()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCalculateMatches_ExecutesEngineAndUpdatesLiveData() = runTest {
        whenever(mockRecipeDao.getAllRecipesWithIngredients()).thenReturn(emptyList())
        whenever(mockIngrDao.getAllSync()).thenReturn(emptyList())

        val viewModel = MatchRecipeViewModel(
            application = app,
            ioDispatcher = testDispatcher,
            recipeDao = mockRecipeDao,
            ingredientDao = mockIngrDao
        )

        val job = viewModel.calculateMatches()
        job.join()

        assertThat(viewModel.matchedRecipes.value).isEqualTo(emptyList<Any>())
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCalculateMatches_WithRecipesAndIngredients_EvaluatesMatches() = runTest {
        val recipe = Recipe(id = 1L, title = "Tarte aux pommes")
        val ingredient = RecipeIngredient(id = 10L, recipeId = 1L, ingredientName = "Pommes", quantityRequired = 2.0, unit = "kg")
        val recipeWithIngr = RecipeWithIngredients(recipe = recipe, ingredients = listOf(ingredient))
        val pantryIngr = Ingredient(id = 100L, name = "Pommes", quantity = 3.0, unit = "kg")

        whenever(mockRecipeDao.getAllRecipesWithIngredients()).thenReturn(listOf(recipeWithIngr))
        whenever(mockIngrDao.getAllSync()).thenReturn(listOf(pantryIngr))

        val viewModel = MatchRecipeViewModel(app, testDispatcher, mockRecipeDao, mockIngrDao)
        viewModel.calculateMatches().join()

        assertThat(viewModel.matchedRecipes.value).isNotNull()
        assertThat(viewModel.matchedRecipes.value).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCalculateMatches_UsesTaxonomyCanonicalResolverForMultilingualPantry() = runTest {
        val mockOffDao = mock<com.chefinventory.app.dao.OpenFoodFactsDao>()
        whenever(mockOffDao.getAllTaxonomyItems()).thenReturn(
            listOf(
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                    cleanName = "lasagnes",
                    synonyms = "lasagne, lasaña",
                    parentsStr = "en:pasta",
                    canonicalId = "en:lasagne"
                )
            )
        )

        val recipe = Recipe(id = 2L, title = "Lasagnes aux légumes")
        val req = RecipeIngredient(id = 20L, recipeId = 2L, ingredientName = "Feuilles de lasagnes", quantityRequired = 250.0, unit = "g")
        val pantry = Ingredient(id = 200L, name = "Lasaña integral", quantity = 1.0)

        whenever(mockRecipeDao.getAllRecipesWithIngredients()).thenReturn(listOf(RecipeWithIngredients(recipe, listOf(req))))
        whenever(mockIngrDao.getAllSync()).thenReturn(listOf(pantry))

        var seedCalls = 0
        val viewModel = MatchRecipeViewModel(
            application = app,
            ioDispatcher = testDispatcher,
            recipeDao = mockRecipeDao,
            ingredientDao = mockIngrDao,
            openFoodFactsDao = mockOffDao,
            ensureTaxonomySeeded = { seedCalls++ }
        )
        viewModel.calculateMatches().join()

        val result = viewModel.matchedRecipes.value?.firstOrNull()
        assertThat(result).isNotNull()
        assertThat(result!!.totalInStock).isEqualTo(1)
        assertThat(result.matchPercentage).isEqualTo(100.0)
        assertThat(seedCalls).isEqualTo(1)
    }

    @Test
    @CoveredRequirement("4.6.1.1")
    fun testCalculateMatches_PreloadsAndroidVocabularyAndCachesUnitPattern() = runTest {
        com.chefinventory.app.utils.OcrVocabularyLoader.clearCache()
        whenever(mockRecipeDao.getAllRecipesWithIngredients()).thenReturn(emptyList())
        whenever(mockIngrDao.getAllSync()).thenReturn(emptyList())

        val viewModel = MatchRecipeViewModel(app, testDispatcher, mockRecipeDao, mockIngrDao)
        viewModel.calculateMatches().join()

        val loadedVocab = com.chefinventory.app.utils.OcrVocabularyLoader.loadFromContext(app)
        val pattern1 = com.chefinventory.app.utils.MatchRecipeInventoryEngine.resolveUnitPrefixPattern(loadedVocab)
        val pattern2 = com.chefinventory.app.utils.MatchRecipeInventoryEngine.resolveUnitPrefixPattern(loadedVocab)
        assertThat(pattern2).isSameInstanceAs(pattern1)

        val customVocab = com.chefinventory.app.utils.OcrVocabulary(
            culinaryMeasurementUnits = listOf("louche")
        )
        val customPattern = com.chefinventory.app.utils.MatchRecipeInventoryEngine.resolveUnitPrefixPattern(customVocab)
        assertThat(customPattern).isNotSameInstanceAs(pattern1)
    }

    /**
     * Verifies that [MatchRecipeViewModel] delegates taxonomy resolution to [canonicalResolverProvider]
     * when supplied (sharing the application-level cache across multiple ViewModel instances).
     */
    @Test
    @CoveredRequirement("4.6.1.1")
    fun testCalculateMatches_UsesSharedCanonicalResolverProviderAcrossViewModels() = runTest {
        val sharedResolver = com.chefinventory.app.utils.CanonicalIngredientResolver(
            listOf(
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                    cleanName = "lasagnes",
                    synonyms = "lasaña",
                    canonicalId = "en:lasagne"
                )
            )
        )
        val recipe = Recipe(id = 3L, title = "Lasagnes")
        val req = RecipeIngredient(id = 30L, recipeId = 3L, ingredientName = "lasagnes")
        val pantry = Ingredient(id = 300L, name = "Lasaña", quantity = 1.0)
        whenever(mockRecipeDao.getAllRecipesWithIngredients()).thenReturn(listOf(RecipeWithIngredients(recipe, listOf(req))))
        whenever(mockIngrDao.getAllSync()).thenReturn(listOf(pantry))

        var providerCalls = 0
        val provider: suspend () -> com.chefinventory.app.utils.CanonicalIngredientResolver? = {
            providerCalls++
            sharedResolver
        }

        val vm1 = MatchRecipeViewModel(
            application = app,
            ioDispatcher = testDispatcher,
            recipeDao = mockRecipeDao,
            ingredientDao = mockIngrDao,
            canonicalResolverProvider = provider
        )
        val vm2 = MatchRecipeViewModel(
            application = app,
            ioDispatcher = testDispatcher,
            recipeDao = mockRecipeDao,
            ingredientDao = mockIngrDao,
            canonicalResolverProvider = provider
        )

        vm1.calculateMatches().join()
        vm2.calculateMatches().join()

        assertThat(providerCalls).isEqualTo(2)
        assertThat(vm1.matchedRecipes.value?.firstOrNull()?.matchPercentage).isEqualTo(100.0)
        assertThat(vm2.matchedRecipes.value?.firstOrNull()?.matchPercentage).isEqualTo(100.0)
    }

    /**
     * Vérifie le cache local `cachedResolver` lors d'un second appel à `calculateMatches()`,
     * le repli gracieux vers `null` quand `openFoodFactsDao.getAllTaxonomyItems()` lève une exception
     * (avec `ensureTaxonomySeeded == null`), ainsi que le constructeur utilisant le `ioDispatcher` par défaut.
     */
    @Test
    @CoveredRequirement("4.6.1.1")
    fun testCalculateMatches_ReusesLocalCachedResolverHandlesDaoFailureAndDefaultIoDispatcher() = runTest {
        whenever(mockRecipeDao.getAllRecipesWithIngredients()).thenReturn(emptyList())
        whenever(mockIngrDao.getAllSync()).thenReturn(emptyList())

        // 1. Cache local réutilisé sur un 2e appel sans canonicalResolverProvider (lignes 83-84)
        val mockOffDaoSuccess = mock<com.chefinventory.app.dao.OpenFoodFactsDao>()
        whenever(mockOffDaoSuccess.getAllTaxonomyItems()).thenReturn(
            listOf(
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                    cleanName = "tomate",
                    canonicalId = "en:tomato"
                )
            )
        )
        var seedCount = 0
        val cachedVm = MatchRecipeViewModel(
            application = app,
            ioDispatcher = testDispatcher,
            recipeDao = mockRecipeDao,
            ingredientDao = mockIngrDao,
            openFoodFactsDao = mockOffDaoSuccess,
            ensureTaxonomySeeded = { seedCount++ }
        )
        cachedVm.calculateMatches().join()
        cachedVm.calculateMatches().join()
        assertThat(seedCount).isEqualTo(1)

        // 2. Échec DAO + ensureTaxonomySeeded == null -> catch + taxonomies.isEmpty() -> null (lignes 88, 90-94)
        val mockOffDaoFailure = mock<com.chefinventory.app.dao.OpenFoodFactsDao>()
        whenever(mockOffDaoFailure.getAllTaxonomyItems()).thenThrow(IllegalStateException("Taxonomy load failed"))
        val failingVm = MatchRecipeViewModel(
            application = app,
            ioDispatcher = testDispatcher,
            recipeDao = mockRecipeDao,
            ingredientDao = mockIngrDao,
            openFoodFactsDao = mockOffDaoFailure
        )
        failingVm.calculateMatches().join()
        assertThat(failingVm.matchedRecipes.value).isEmpty()

        // 3. Constructeur avec ioDispatcher par défaut (ligne 34)
        val defaultDispatcherVm = MatchRecipeViewModel(
            application = app,
            recipeDao = mockRecipeDao,
            ingredientDao = mockIngrDao
        )
        assertThat(defaultDispatcherVm.matchedRecipes.value).isNull()
    }
}
