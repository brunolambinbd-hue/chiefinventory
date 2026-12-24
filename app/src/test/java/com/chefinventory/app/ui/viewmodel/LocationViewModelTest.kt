package com.chefinventory.app.ui.viewmodel

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.MutableLiveData
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.repo.LocationRepository
import com.chefinventory.app.ui.model.DisplayLocation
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
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocationViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private lateinit var mockLocRepo: LocationRepository
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockLocRepo = mock()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLocationViewModel_OperationsAndLiveData() = runTest {
        val rootLoc = Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT)
        val childLoc = Location(id = 2L, name = "Bac Légumes", parentId = 1L, type = LocationType.INGREDIENT)
        whenever(mockLocRepo.getAllByType(LocationType.INGREDIENT)).thenReturn(MutableLiveData(listOf(rootLoc, childLoc)))

        val viewModel = LocationViewModel(mockLocRepo)

        viewModel.allLocations.observeForever {}
        viewModel.displayLocations.observeForever {}
        viewModel.visibleLocations.observeForever {}

        viewModel.setLocationType(LocationType.INGREDIENT)
        viewModel.toggleExpansion(1L)
        viewModel.expandAll()

        assertThat(viewModel.currentType.value).isEqualTo(LocationType.INGREDIENT)
        assertThat(viewModel.allLocations.value).hasSize(2)
        assertThat(viewModel.displayLocations.value).hasSize(2)
        assertThat(viewModel.visibleLocations.value).hasSize(2)

        // Switch location type to RECIPE
        val recipeLoc = Location(id = 3L, name = "Boissons", parentId = null, type = LocationType.RECIPE)
        whenever(mockLocRepo.getAllByType(LocationType.RECIPE)).thenReturn(MutableLiveData(listOf(recipeLoc)))
        viewModel.setLocationType(LocationType.RECIPE)

        assertThat(viewModel.currentType.value).isEqualTo(LocationType.RECIPE)
        assertThat(viewModel.allLocations.value).containsExactly(recipeLoc)

        // Expand all when displayLocations value is null
        whenever(mockLocRepo.getAllByType(LocationType.RECIPE)).thenReturn(MutableLiveData())
        val vmEmpty = LocationViewModel(mockLocRepo)
        vmEmpty.expandAll()

        viewModel.insert("Cave", null).join()
        verify(mockLocRepo).insert(any())

        viewModel.update(rootLoc).join()
        verify(mockLocRepo).update(rootLoc)

        viewModel.delete(rootLoc).join()
        verify(mockLocRepo).delete(rootLoc)

        viewModel.updateLocationParent(2L, 1L).join()
        verify(mockLocRepo).updateLocationParent(2L, 1L)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCompanionHelpers_ToggleExpandedExtractParentsBuildDisplayList() {
        // toggleLocationExpandedState null vs non-null set
        val toggledFromNull = LocationViewModel.toggleLocationExpandedState(null, 10L)
        assertThat(toggledFromNull).contains(10L)

        val toggledRemove = LocationViewModel.toggleLocationExpandedState(setOf(10L, 20L), 10L)
        assertThat(toggledRemove).doesNotContain(10L)

        // extractParentIds
        val loc1 = DisplayLocation(Location(id = 1L, name = "A", parentId = null, type = LocationType.INGREDIENT), 0)
        val loc2 = DisplayLocation(Location(id = 2L, name = "B", parentId = 1L, type = LocationType.INGREDIENT), 1)
        val parentIds = LocationViewModel.extractParentIds(listOf(loc1, loc2))
        assertThat(parentIds).containsExactly(1L)

        // buildDisplayList
        val locList = listOf(
            Location(id = 10L, name = "Root", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 20L, name = "Child", parentId = 10L, type = LocationType.INGREDIENT)
        )
        val displayList = LocationViewModel.buildDisplayList(locList)
        assertThat(displayList).hasSize(2)
        assertThat(displayList[0].location.id).isEqualTo(10L)
        assertThat(displayList[1].location.id).isEqualTo(20L)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testComputeRecursiveItemCounts_SumsDirectAndDescendantIngredients() {
        val locations = listOf(
            Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 10L, name = "Tiroir 1 - Légumes", parentId = 3L, type = LocationType.INGREDIENT),
            Location(id = 11L, name = "Tiroir 2 - Viandes", parentId = 3L, type = LocationType.INGREDIENT),
            Location(id = 12L, name = "Bac Haricots", parentId = 10L, type = LocationType.INGREDIENT),
            Location(id = 4L, name = "Cave", parentId = null, type = LocationType.INGREDIENT)
        )
        val ingredientLocationIds = listOf(3L, 10L, 10L, 12L, 11L, null)

        val counts = LocationViewModel.computeRecursiveItemCounts(locations, ingredientLocationIds)

        assertThat(counts[12L]).isEqualTo(1)
        assertThat(counts[10L]).isEqualTo(3) // 2 directs + 1 dans Bac Haricots
        assertThat(counts[11L]).isEqualTo(1)
        assertThat(counts[3L]).isEqualTo(5)  // 1 direct + 3 (Tiroir 1) + 1 (Tiroir 2)
        assertThat(counts[4L]).isEqualTo(0)  // Vide
    }

    /**
     * Vérifie que [LocationViewModel.computeRecursiveItemCounts] stoppe la récursion sans boucle
     * infinie lorsqu'une hiérarchie d'emplacements contient un cycle (`A -> B -> A`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testComputeRecursiveItemCounts_HandlesCyclicHierarchyWithoutInfiniteRecursion() {
        val locations = listOf(
            Location(id = 1L, name = "Zone A", parentId = 2L, type = LocationType.INGREDIENT),
            Location(id = 2L, name = "Zone B", parentId = 1L, type = LocationType.INGREDIENT)
        )
        val counts = LocationViewModel.computeRecursiveItemCounts(locations, listOf(1L, 2L))

        assertThat(counts[1L]).isEqualTo(2)
        assertThat(counts[2L]).isEqualTo(1)
    }
}
