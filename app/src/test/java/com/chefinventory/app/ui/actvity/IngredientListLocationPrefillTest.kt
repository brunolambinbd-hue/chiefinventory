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

    @Test
    fun testBuildLocationPathMap_BuildsFullHierarchyAndHandlesCycles() {
        val nested = listOf(
            Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 10L, name = "Tiroir 1 - Légumes", parentId = 3L, type = LocationType.INGREDIENT),
            Location(id = 11L, name = "Bac Haricots", parentId = 10L, type = LocationType.INGREDIENT),
            // Cycle artificiel pour vérifier la protection contre boucle infinie
            Location(id = 90L, name = "A", parentId = 91L, type = LocationType.INGREDIENT),
            Location(id = 91L, name = "B", parentId = 90L, type = LocationType.INGREDIENT)
        )

        val map = IngredientListActivity.buildLocationPathMap(nested)

        assertWithMessage("Chemin racine").that(map[3L]).isEqualTo("Surgélateur")
        assertWithMessage("Chemin tiroir").that(map[10L]).isEqualTo("Surgélateur > Tiroir 1 - Légumes")
        assertWithMessage("Chemin niveau 3").that(map[11L]).isEqualTo("Surgélateur > Tiroir 1 - Légumes > Bac Haricots")
        assertWithMessage("Protection cycle doit terminer").that(map[90L]).isNotEmpty()
    }

    @Test
    fun testCollectDescendantLocationIds_IncludesRootAndNestedChildren() {
        val nested = listOf(
            Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 10L, name = "Tiroir 1", parentId = 3L, type = LocationType.INGREDIENT),
            Location(id = 11L, name = "Tiroir 2", parentId = 3L, type = LocationType.INGREDIENT),
            Location(id = 12L, name = "Sous-bac", parentId = 10L, type = LocationType.INGREDIENT),
            Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT)
        )

        assertWithMessage("Surgélateur doit inclure tous ses tiroirs et sous-bacs")
            .that(IngredientListActivity.collectDescendantLocationIds(3L, nested))
            .containsExactly(3L, 10L, 11L, 12L)

        assertWithMessage("Tiroir 2 (feuille) ne doit contenir que son propre ID")
            .that(IngredientListActivity.collectDescendantLocationIds(11L, nested))
            .containsExactly(11L)
    }

    @Test
    fun testResolveLocationBucket_SubLocationsStayInParentTabAndNeverLeakToCave() {
        val freezerDrawerVeg = "Surgélateur > Tiroir 1 - Légumes"
        assertWithMessage("Un tiroir 'Légumes' du Surgélateur doit rester dans l'onglet Surgélateur")
            .that(IngredientListActivity.resolveLocationBucket(freezerDrawerVeg))
            .isEqualTo(IngredientListActivity.FILTER_SURGELE)
        assertWithMessage("Un tiroir 'Légumes' du Surgélateur ne doit PAS apparaître dans Cave")
            .that(IngredientListActivity.matchesLocationFilter(freezerDrawerVeg, IngredientListActivity.FILTER_CAVE))
            .isFalse()

        val fridgeDrawerVeg = "Frigo > Bac à légumes"
        assertWithMessage("Un 'Bac à légumes' du Frigo doit rester dans l'onglet Frigo")
            .that(IngredientListActivity.resolveLocationBucket(fridgeDrawerVeg))
            .isEqualTo(IngredientListActivity.FILTER_FRIGO)
        assertWithMessage("Un 'Bac à légumes' du Frigo ne doit PAS apparaître dans Cave")
            .that(IngredientListActivity.matchesLocationFilter(fridgeDrawerVeg, IngredientListActivity.FILTER_CAVE))
            .isFalse()

        val cellarShelf = "Cave > Étagère Bocaux"
        assertWithMessage("Une étagère de la Cave doit rester dans l'onglet Cave")
            .that(IngredientListActivity.resolveLocationBucket(cellarShelf))
            .isEqualTo(IngredientListActivity.FILTER_CAVE)
    }

    @Test
    fun testResolveSubLocationsForFilter_ReturnsOnlyDrawersOfActiveTabSorted() {
        val locations = listOf(
            Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 11L, name = "Tiroir 2 - Viandes", parentId = 3L, type = LocationType.INGREDIENT),
            Location(id = 10L, name = "Tiroir 1 - Légumes", parentId = 3L, type = LocationType.INGREDIENT),
            Location(id = 4L, name = "Cave", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 20L, name = "Étagère Bocaux", parentId = 4L, type = LocationType.INGREDIENT)
        )
        val pathMap = IngredientListActivity.buildLocationPathMap(locations)

        val freezerDrawers = IngredientListActivity.resolveSubLocationsForFilter(
            IngredientListActivity.FILTER_SURGELE,
            locations,
            pathMap
        )
        assertWithMessage("L'onglet Surgélateur doit proposer ses 2 tiroirs triés")
            .that(freezerDrawers.map { it.name })
            .containsExactly("Tiroir 1 - Légumes", "Tiroir 2 - Viandes")
            .inOrder()

        val caveDrawers = IngredientListActivity.resolveSubLocationsForFilter(
            IngredientListActivity.FILTER_CAVE,
            locations,
            pathMap
        )
        assertWithMessage("L'onglet Cave ne doit contenir que ses propres étagères (pas Tiroir 1 - Légumes)")
            .that(caveDrawers.map { it.name })
            .containsExactly("Étagère Bocaux")

        assertWithMessage("Un onglet sans sous-emplacement doit retourner une liste vide")
            .that(IngredientListActivity.resolveSubLocationsForFilter(IngredientListActivity.FILTER_FRIGO, locations, pathMap))
            .isEmpty()

        assertWithMessage("L'onglet TOUT ne doit pas afficher de barre de sous-emplacements")
            .that(IngredientListActivity.resolveSubLocationsForFilter(IngredientListActivity.FILTER_ALL, locations, pathMap))
            .isEmpty()
    }
}
