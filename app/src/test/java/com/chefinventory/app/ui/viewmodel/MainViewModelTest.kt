package com.chefinventory.app.ui.viewmodel

import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.lifecycle.MutableLiveData
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.LocationRepository
import com.chefinventory.app.repo.RecipeRepository
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Rule
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class MainViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMainViewModel_WithNonNullAndNullRecipeRepository() {
        val mockIngrRepo = mock<IngredientRepository>()
        val mockRecipeRepo = mock<RecipeRepository>()

        val ingrList = listOf(Ingredient(id = 1L, name = "Lait"))
        val recipeList = listOf(Recipe(id = 10L, title = "Crêpes"))

        whenever(mockIngrRepo.getAll()).thenReturn(MutableLiveData(ingrList))
        whenever(mockIngrRepo.getOutOfStockIngredients()).thenReturn(MutableLiveData(emptyList()))
        whenever(mockRecipeRepo.allRecipes).thenReturn(MutableLiveData(recipeList))

        // Non-null recipeRepository
        val vmWithRecipes = MainViewModel(mockIngrRepo, mockRecipeRepo)
        assertThat(vmWithRecipes.allIngredients.value).isEqualTo(ingrList)
        assertThat(vmWithRecipes.outOfStockIngredients.value).isEmpty()
        assertThat(vmWithRecipes.allRecipes?.value).isEqualTo(recipeList)
        assertThat(vmWithRecipes.ingredientLocations).isNull()

        // Null recipeRepository passed explicitly
        val vmNullRecipes = MainViewModel(mockIngrRepo, null)
        assertThat(vmNullRecipes.allRecipes).isNull()

        // Default constructor parameter (recipeRepository omitted)
        val vmDefault = MainViewModel(mockIngrRepo)
        assertThat(vmDefault.allRecipes).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMainViewModel_WithLocationRepository_ExposesIngredientLocations() {
        val mockIngrRepo = mock<IngredientRepository>()
        val mockLocRepo = mock<LocationRepository>()

        val locations = listOf(
            Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 10L, name = "Tiroir 1", parentId = 3L, type = LocationType.INGREDIENT)
        )

        whenever(mockIngrRepo.getAll()).thenReturn(MutableLiveData(emptyList()))
        whenever(mockIngrRepo.getOutOfStockIngredients()).thenReturn(MutableLiveData(emptyList()))
        whenever(mockLocRepo.getAllByType(LocationType.INGREDIENT)).thenReturn(MutableLiveData(locations))

        val vm = MainViewModel(mockIngrRepo, null, mockLocRepo)

        assertThat(vm.ingredientLocations).isNotNull()
        assertThat(vm.ingredientLocations?.value).containsExactlyElementsIn(locations)
    }
}
