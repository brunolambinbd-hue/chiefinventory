package com.chefinventory.app.ui.viewmodel

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.MutableLiveData
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.LocationRepository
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
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IngredientViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private lateinit var mockIngrRepo: IngredientRepository
    private lateinit var mockLocRepo: LocationRepository
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockIngrRepo = mock()
        mockLocRepo = mock()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIngredientViewModel_SettersDeleteAndLiveData() = runTest {
        val ingrList = listOf(Ingredient(id = 1L, name = "Beurre"))
        whenever(mockIngrRepo.getAll()).thenReturn(MutableLiveData(ingrList))

        val viewModel = IngredientViewModel(mockIngrRepo, mockLocRepo)
        viewModel.setLocation(5L)
        viewModel.setSearchQuery("Beurre")

        assertThat(viewModel.ingredients.value).isEqualTo(ingrList)

        val ingrToDelete = Ingredient(id = 10L, name = "Lait")
        viewModel.delete(ingrToDelete).join()
        verify(mockIngrRepo).delete(ingrToDelete)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAdjustQuantity_IncrementsDecrementsByUnitStepAndClampsAtZero() = runTest {
        whenever(mockIngrRepo.getAll()).thenReturn(MutableLiveData(emptyList()))
        val viewModel = IngredientViewModel(mockIngrRepo, mockLocRepo)

        // 1. Incrément sur pièces (+1)
        val steaks = Ingredient(id = 1L, name = "Steaks hachés", quantity = 4.0, unit = "pièce")
        viewModel.adjustQuantity(steaks, +1).join()
        val captor = argumentCaptor<Ingredient>()
        verify(mockIngrRepo).update(captor.capture())
        assertThat(captor.lastValue.quantity).isEqualTo(5.0)

        // 2. Décrément sur grammes (-50) borné à 0.0
        val petitsPois = Ingredient(id = 2L, name = "Petits pois surgelés", quantity = 30.0, unit = "g")
        viewModel.adjustQuantity(petitsPois, -1).join()
        verify(mockIngrRepo, org.mockito.kotlin.times(2)).update(captor.capture())
        assertThat(captor.lastValue.quantity).isEqualTo(0.0)

        // 3. Décrément déjà à 0.0 -> pas de mise à jour inutile
        val emptyItem = Ingredient(id = 3L, name = "Frites", quantity = 0.0, unit = "g")
        viewModel.adjustQuantity(emptyItem, -1).join()
        verify(mockIngrRepo, never()).update(emptyItem)
    }

    /**
     * Vérifie que [IngredientViewModel.adjustQuantity] gère `quantity == null` et `unit == null`
     * en initialisant la quantité à `0.0` lors d'un décrément (au lieu d'ignorer la mise à jour).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAdjustQuantity_NullQuantityAndNullUnit_PersistsZeroOnDecrement() = runTest {
        whenever(mockIngrRepo.getAll()).thenReturn(MutableLiveData(emptyList()))
        val viewModel = IngredientViewModel(mockIngrRepo, mockLocRepo)

        val uninitialized = Ingredient(id = 4L, name = "Sel", quantity = null, unit = null)
        viewModel.adjustQuantity(uninitialized, -1).join()

        val captor = argumentCaptor<Ingredient>()
        verify(mockIngrRepo).update(captor.capture())
        assertThat(captor.lastValue.quantity).isEqualTo(0.0)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAdjustQuantity_ClearsToBuyWhenIncrementedAboveZero() = runTest {
        whenever(mockIngrRepo.getAll()).thenReturn(MutableLiveData(emptyList()))
        val viewModel = IngredientViewModel(mockIngrRepo, mockLocRepo)

        val milkToBuy = Ingredient(
            id = 5L,
            name = "Lait demi-écrémé",
            quantity = 0.0,
            unit = "L",
            stockPolicy = com.chefinventory.app.model.StockPolicy.ON_DEMAND,
            toBuy = true
        )
        viewModel.adjustQuantity(milkToBuy, +1).join()

        val captor = argumentCaptor<Ingredient>()
        verify(mockIngrRepo).update(captor.capture())
        assertThat(captor.lastValue.quantity).isEqualTo(1.0)
        assertThat(captor.lastValue.toBuy).isFalse()

        // Décrément vers 0.0 d'un article déjà marqué toBuy = true -> préserve toBuy = true
        val flaggedNullQty = Ingredient(
            id = 6L,
            name = "Crème fraîche",
            quantity = null,
            unit = "pot",
            stockPolicy = com.chefinventory.app.model.StockPolicy.ON_DEMAND,
            toBuy = true
        )
        viewModel.adjustQuantity(flaggedNullQty, -1).join()
        verify(mockIngrRepo, org.mockito.kotlin.times(2)).update(captor.capture())
        assertThat(captor.lastValue.quantity).isEqualTo(0.0)
        assertThat(captor.lastValue.toBuy).isTrue()
    }
}
