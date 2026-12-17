package com.chefinventory.app.ui.actvity

import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * Tests unitaires vérifiant la résolution de l'emplacement pré-rempli lors de l'ajout
 * d'un ingrédient depuis un onglet filtré de [IngredientListActivity].
 */
class IngredientListLocationPrefillTest {

    private val defaultLocations = listOf(
        Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT),
        Location(id = 2L, name = "Placard", parentId = null, type = LocationType.INGREDIENT),
        Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT),
        Location(id = 4L, name = "Cave", parentId = null, type = LocationType.INGREDIENT),
        Location(id = 10L, name = "Tiroir Viandes (Surgélateur)", parentId = 3L, type = LocationType.INGREDIENT),
        Location(id = 20L, name = "Surgélateur", parentId = null, type = LocationType.RECIPE)
    )

    @Test
    fun testResolveDefaultLocationIdForFilter_FilterAll_ReturnsNull() {
        val result = IngredientListActivity.resolveDefaultLocationIdForFilter(
            IngredientListActivity.FILTER_ALL,
            defaultLocations
        )
        assertWithMessage("L'onglet TOUT ne doit pas pré-sélectionner d'emplacement")
            .that(result)
            .isNull()
    }

    @Test
    fun testResolveDefaultLocationIdForFilter_EachTabResolvesRootIngredientLocation() {
        assertWithMessage("L'onglet Frigo doit pré-sélectionner l'id 1")
            .that(IngredientListActivity.resolveDefaultLocationIdForFilter(IngredientListActivity.FILTER_FRIGO, defaultLocations))
            .isEqualTo(1L)

        assertWithMessage("L'onglet Placard doit pré-sélectionner l'id 2")
            .that(IngredientListActivity.resolveDefaultLocationIdForFilter(IngredientListActivity.FILTER_PLACARD, defaultLocations))
            .isEqualTo(2L)

        assertWithMessage("L'onglet Surgélateur doit pré-sélectionner l'emplacement racine id 3 et non un tiroir ni une catégorie recette")
            .that(IngredientListActivity.resolveDefaultLocationIdForFilter(IngredientListActivity.FILTER_SURGELE, defaultLocations))
            .isEqualTo(3L)

        assertWithMessage("L'onglet Cave doit pré-sélectionner l'id 4")
            .that(IngredientListActivity.resolveDefaultLocationIdForFilter(IngredientListActivity.FILTER_CAVE, defaultLocations))
            .isEqualTo(4L)
    }

    @Test
    fun testResolveDefaultLocationIdForFilter_RenamedCongelateurOrChildFallback_AndIgnoresRecipeLocations() {
        val renamedLocations = listOf(
            Location(id = 50L, name = "Congélateur garage", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 99L, name = "Surgélateur", parentId = null, type = LocationType.RECIPE)
        )
        assertWithMessage("Un emplacement racine renommé 'Congélateur garage' doit être résolu pour l'onglet Surgélateur")
            .that(IngredientListActivity.resolveDefaultLocationIdForFilter(IngredientListActivity.FILTER_SURGELE, renamedLocations))
            .isEqualTo(50L)

        val childOnlyLocations = listOf(
            Location(id = 60L, name = "Tiroir surgelés", parentId = 999L, type = LocationType.INGREDIENT)
        )
        assertWithMessage("En l'absence d'emplacement racine, le sous-emplacement correspondant doit être résolu")
            .that(IngredientListActivity.resolveDefaultLocationIdForFilter(IngredientListActivity.FILTER_SURGELE, childOnlyLocations))
            .isEqualTo(60L)

        val recipeOnlyLocations = listOf(
            Location(id = 99L, name = "Surgélateur", parentId = null, type = LocationType.RECIPE)
        )
        assertWithMessage("Une localisation de type RECIPE ne doit jamais être pré-sélectionnée pour un ingrédient")
            .that(IngredientListActivity.resolveDefaultLocationIdForFilter(IngredientListActivity.FILTER_SURGELE, recipeOnlyLocations))
            .isNull()
    }

    @Test
    fun testResolveDefaultStockPolicyForFilter_SurgeleDefaultsToGarden_OthersReturnNull() {
        assertWithMessage("L'onglet Surgélateur doit pré-sélectionner la politique GARDEN")
            .that(IngredientListActivity.resolveDefaultStockPolicyForFilter(IngredientListActivity.FILTER_SURGELE))
            .isEqualTo(com.chefinventory.app.model.StockPolicy.GARDEN)

        assertWithMessage("Les autres onglets ne doivent pas forcer de politique explicite")
            .that(IngredientListActivity.resolveDefaultStockPolicyForFilter(IngredientListActivity.FILTER_FRIGO))
            .isNull()
        assertWithMessage("L'onglet TOUT ne doit pas forcer de politique explicite")
            .that(IngredientListActivity.resolveDefaultStockPolicyForFilter(IngredientListActivity.FILTER_ALL))
            .isNull()
    }
}
