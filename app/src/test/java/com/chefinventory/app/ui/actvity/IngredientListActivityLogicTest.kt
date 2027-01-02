package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.StockPolicy
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires purs des helpers du companion object de [IngredientListActivity] :
 * constructeurs d'Intents, pré-remplissage FAB, filtrage texte/emplacement/sous-emplacement,
 * compteurs d'onglets, détection des zones de stockage et non-régression emplacements.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IngredientListActivityLogicTest {

    private lateinit var context: Context

    private val defaultLocations = listOf(
        Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT),
        Location(id = 2L, name = "Placard", parentId = null, type = LocationType.INGREDIENT),
        Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT),
        Location(id = 4L, name = "Cave", parentId = null, type = LocationType.INGREDIENT),
        Location(id = 10L, name = "Tiroir Viandes (Surgélateur)", parentId = 3L, type = LocationType.INGREDIENT),
        Location(id = 20L, name = "Surgélateur", parentId = null, type = LocationType.RECIPE)
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_ChefInventory)
    }

    @Test
    fun createIntent_andCreateEditIngredientIntent_setExpectedExtras() {
        val globalIntent = IngredientListActivity.createIntent(context)
        assertThat(globalIntent.component?.className).isEqualTo(IngredientListActivity::class.java.name)
        assertThat(globalIntent.hasExtra(IngredientListActivity.EXTRA_LOCATION_ID)).isFalse()
        assertThat(globalIntent.hasExtra(IngredientListActivity.EXTRA_LOCATION_NAME)).isFalse()

        val focusedIntent = IngredientListActivity.createIntent(context, 3L, "Surgélateur")
        assertThat(focusedIntent.getLongExtra(IngredientListActivity.EXTRA_LOCATION_ID, -1L)).isEqualTo(3L)
        assertThat(focusedIntent.getStringExtra(IngredientListActivity.EXTRA_LOCATION_NAME))
            .isEqualTo("Surgélateur")

        val editIntent = IngredientListActivity.createEditIngredientIntent(context, 42L)
        assertThat(editIntent.component?.className).isEqualTo(EditIngredientActivity::class.java.name)
        assertThat(editIntent.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L)).isEqualTo(42L)
    }

    @Test
    fun createAddIngredientIntent_prefillsTargetLocationAndGardenPolicyAppropriately() {
        val pathMap = IngredientListActivity.buildLocationPathMap(defaultLocations)

        // 1. Mode focalisé sur tiroir du Surgélateur -> locationId=10 et GARDEN
        val focusedSurgele = IngredientListActivity.createAddIngredientIntent(
            context = context,
            focusedLocationId = 10L,
            focusedLocationName = null,
            selectedLocationFilter = IngredientListActivity.FILTER_ALL,
            selectedSubLocationId = null,
            selectedSubLocationExactOnly = false,
            ingredientLocations = defaultLocations,
            locationNamesMap = pathMap
        )
        assertThat(focusedSurgele.getLongExtra(EditIngredientActivity.EXTRA_LOCATION_ID, -1L)).isEqualTo(10L)
        assertThat(focusedSurgele.getStringExtra(EditIngredientActivity.EXTRA_STOCK_POLICY))
            .isEqualTo(StockPolicy.GARDEN)

        // 2. Mode focalisé sans entrée dans pathMap -> repli sur focusedLocationName (et null)
        val focusedFallbackName = IngredientListActivity.createAddIngredientIntent(
            context = context,
            focusedLocationId = 99L,
            focusedLocationName = "Congélateur garage",
            selectedLocationFilter = IngredientListActivity.FILTER_ALL,
            selectedSubLocationId = null,
            selectedSubLocationExactOnly = false,
            ingredientLocations = defaultLocations,
            locationNamesMap = emptyMap()
        )
        assertThat(focusedFallbackName.getStringExtra(EditIngredientActivity.EXTRA_STOCK_POLICY))
            .isEqualTo(StockPolicy.GARDEN)

        val focusedFallbackNullName = IngredientListActivity.createAddIngredientIntent(
            context = context,
            focusedLocationId = 99L,
            focusedLocationName = null,
            selectedLocationFilter = IngredientListActivity.FILTER_ALL,
            selectedSubLocationId = null,
            selectedSubLocationExactOnly = false,
            ingredientLocations = defaultLocations,
            locationNamesMap = emptyMap()
        )
        assertThat(focusedFallbackNullName.getLongExtra(EditIngredientActivity.EXTRA_LOCATION_ID, -1L)).isEqualTo(99L)
        assertThat(focusedFallbackNullName.hasExtra(EditIngredientActivity.EXTRA_STOCK_POLICY)).isFalse()

        // 3. Mode onglet Surgélateur avec tiroir sélectionné -> tiroir 10 + GARDEN
        val drawerSelected = IngredientListActivity.createAddIngredientIntent(
            context = context,
            focusedLocationId = null,
            focusedLocationName = null,
            selectedLocationFilter = IngredientListActivity.FILTER_SURGELE,
            selectedSubLocationId = 10L,
            selectedSubLocationExactOnly = false,
            ingredientLocations = defaultLocations,
            locationNamesMap = pathMap
        )
        assertThat(drawerSelected.getLongExtra(EditIngredientActivity.EXTRA_LOCATION_ID, -1L)).isEqualTo(10L)
        assertThat(drawerSelected.getStringExtra(EditIngredientActivity.EXTRA_STOCK_POLICY))
            .isEqualTo(StockPolicy.GARDEN)

        // 4. Mode "À ranger" (exactOnly=true) -> retombe sur la racine de l'onglet Frigo (1L), pas de policy forcée
        val exactOnlyRoot = IngredientListActivity.createAddIngredientIntent(
            context = context,
            focusedLocationId = null,
            focusedLocationName = null,
            selectedLocationFilter = IngredientListActivity.FILTER_FRIGO,
            selectedSubLocationId = 1L,
            selectedSubLocationExactOnly = true,
            ingredientLocations = defaultLocations,
            locationNamesMap = pathMap
        )
        assertThat(exactOnlyRoot.getLongExtra(EditIngredientActivity.EXTRA_LOCATION_ID, -1L)).isEqualTo(1L)
        assertThat(exactOnlyRoot.hasExtra(EditIngredientActivity.EXTRA_STOCK_POLICY)).isFalse()

        // 5. Mode onglet TOUT -> aucun emplacement ni politique forcés
        val allTab = IngredientListActivity.createAddIngredientIntent(
            context = context,
            focusedLocationId = null,
            focusedLocationName = null,
            selectedLocationFilter = IngredientListActivity.FILTER_ALL,
            selectedSubLocationId = null,
            selectedSubLocationExactOnly = false,
            ingredientLocations = defaultLocations,
            locationNamesMap = pathMap
        )
        assertThat(allTab.hasExtra(EditIngredientActivity.EXTRA_LOCATION_ID)).isFalse()
        assertThat(allTab.hasExtra(EditIngredientActivity.EXTRA_STOCK_POLICY)).isFalse()
    }

    @Test
    fun resolveLocationFilterForTabPosition_mapsAllFiveTabsAndFallbacks() {
        assertThat(IngredientListActivity.resolveLocationFilterForTabPosition(0))
            .isEqualTo(IngredientListActivity.FILTER_ALL)
        assertThat(IngredientListActivity.resolveLocationFilterForTabPosition(1))
            .isEqualTo(IngredientListActivity.FILTER_FRIGO)
        assertThat(IngredientListActivity.resolveLocationFilterForTabPosition(2))
            .isEqualTo(IngredientListActivity.FILTER_PLACARD)
        assertThat(IngredientListActivity.resolveLocationFilterForTabPosition(3))
            .isEqualTo(IngredientListActivity.FILTER_SURGELE)
        assertThat(IngredientListActivity.resolveLocationFilterForTabPosition(4))
            .isEqualTo(IngredientListActivity.FILTER_CAVE)
        assertThat(IngredientListActivity.resolveLocationFilterForTabPosition(null))
            .isEqualTo(IngredientListActivity.FILTER_ALL)
    }

    @Test
    fun computeTabBucketCounts_countsEachStorageBucket() {
        val counts = IngredientListActivity.computeTabBucketCounts(
            listOf("Frigo", "Frigo > Bac", "Placard", "Surgélateur > Tiroir 1", "Cave", "Armoire")
        )
        assertThat(counts).isEqualTo(
            TabBucketCounts(total = 6, frigo = 2, placard = 2, surgele = 1, cave = 1)
        )
    }

    @Test
    fun filterIngredients_supportsTextQueryFocusedSubLocationAndTabModes() {
        val beurre = Ingredient(id = 1L, name = "Beurre doux", category = "Crémerie", description = "Ferme", locationId = 1L)
        val haricots = Ingredient(id = 2L, name = "Haricots verts", category = "Potager", description = "Bio", locationId = 10L)
        val farine = Ingredient(id = 3L, name = "Farine T55", category = "Épicerie", locationId = 2L)
        val sansLoc = Ingredient(id = 4L, name = "Sel", category = "Épices", locationId = null)
        val all = listOf(beurre, haricots, farine, sansLoc)
        val resolver: (Ingredient) -> String = { ing ->
            when (ing.locationId) {
                1L -> "Frigo"
                10L -> "Surgélateur > Tiroir 1"
                2L -> "Placard"
                else -> "Placard"
            }
        }

        // Recherche par description/catégorie/nom/emplacement
        assertThat(
            IngredientListActivity.filterIngredients(
                all, "ferme", null, emptySet(), IngredientListActivity.FILTER_ALL, null, resolver
            ).map { it.id }
        ).containsExactly(1L)
        assertThat(
            IngredientListActivity.filterIngredients(
                all, "potager", null, emptySet(), IngredientListActivity.FILTER_ALL, null, resolver
            ).map { it.id }
        ).containsExactly(2L)
        assertThat(
            IngredientListActivity.filterIngredients(
                all, "tiroir", null, emptySet(), IngredientListActivity.FILTER_ALL, null, resolver
            ).map { it.id }
        ).containsExactly(2L)

        // Mode focalisé
        assertThat(
            IngredientListActivity.filterIngredients(
                all, "", 3L, setOf(3L, 10L), IngredientListActivity.FILTER_ALL, null, resolver
            ).map { it.id }
        ).containsExactly(2L)

        // Mode sous-emplacement actif
        assertThat(
            IngredientListActivity.filterIngredients(
                all, "", null, emptySet(), IngredientListActivity.FILTER_SURGELE, setOf(10L), resolver
            ).map { it.id }
        ).containsExactly(2L)

        // Mode onglet Frigo
        assertThat(
            IngredientListActivity.filterIngredients(
                all, null, null, emptySet(), IngredientListActivity.FILTER_FRIGO, null, resolver
            ).map { it.id }
        ).containsExactly(1L)
    }

    @Test
    fun testResolveDefaultLocationIdForFilter_FilterAllAndEmpty_ReturnsNull() {
        assertThat(
            IngredientListActivity.resolveDefaultLocationIdForFilter(
                IngredientListActivity.FILTER_ALL,
                defaultLocations
            )
        ).isNull()
        assertThat(
            IngredientListActivity.resolveDefaultLocationIdForFilter(
                IngredientListActivity.FILTER_FRIGO,
                emptyList()
            )
        ).isNull()
    }

    @Test
    fun testResolveDefaultLocationIdForFilter_EachTabResolvesRootIngredientLocation() {
        assertThat(IngredientListActivity.resolveDefaultLocationIdForFilter(IngredientListActivity.FILTER_FRIGO, defaultLocations))
            .isEqualTo(1L)
        assertThat(IngredientListActivity.resolveDefaultLocationIdForFilter(IngredientListActivity.FILTER_PLACARD, defaultLocations))
            .isEqualTo(2L)
        assertThat(IngredientListActivity.resolveDefaultLocationIdForFilter(IngredientListActivity.FILTER_SURGELE, defaultLocations))
            .isEqualTo(3L)
        assertThat(IngredientListActivity.resolveDefaultLocationIdForFilter(IngredientListActivity.FILTER_CAVE, defaultLocations))
            .isEqualTo(4L)
    }

    @Test
    fun testResolveDefaultLocationIdForFilter_RenamedCongelateurOrChildFallback_AndIgnoresRecipeLocations() {
        val renamedLocations = listOf(
            Location(id = 50L, name = "Congélateur garage", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 99L, name = "Surgélateur", parentId = null, type = LocationType.RECIPE)
        )
        assertThat(IngredientListActivity.resolveDefaultLocationIdForFilter(IngredientListActivity.FILTER_SURGELE, renamedLocations))
            .isEqualTo(50L)

        val childOnlyLocations = listOf(
            Location(id = 60L, name = "Tiroir surgelés", parentId = 999L, type = LocationType.INGREDIENT)
        )
        assertThat(IngredientListActivity.resolveDefaultLocationIdForFilter(IngredientListActivity.FILTER_SURGELE, childOnlyLocations))
            .isEqualTo(60L)

        val recipeOnlyLocations = listOf(
            Location(id = 99L, name = "Surgélateur", parentId = null, type = LocationType.RECIPE)
        )
        assertThat(IngredientListActivity.resolveDefaultLocationIdForFilter(IngredientListActivity.FILTER_SURGELE, recipeOnlyLocations))
            .isNull()
    }

    @Test
    fun testResolveDefaultStockPolicyForFilter_SurgeleDefaultsToGarden_OthersReturnNull() {
        assertThat(IngredientListActivity.resolveDefaultStockPolicyForFilter(IngredientListActivity.FILTER_SURGELE))
            .isEqualTo(StockPolicy.GARDEN)
        assertThat(IngredientListActivity.resolveDefaultStockPolicyForFilter(IngredientListActivity.FILTER_FRIGO))
            .isNull()
        assertThat(IngredientListActivity.resolveDefaultStockPolicyForFilter(IngredientListActivity.FILTER_ALL))
            .isNull()
    }

    @Test
    fun testBuildLocationPathMap_AndCollectDescendantLocationIds_HandleHierarchyAndCycles() {
        val nested = listOf(
            Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 10L, name = "Tiroir 1 - Légumes", parentId = 3L, type = LocationType.INGREDIENT),
            Location(id = 11L, name = "Bac Haricots", parentId = 10L, type = LocationType.INGREDIENT),
            Location(id = 90L, name = "Cycle A", parentId = 91L, type = LocationType.INGREDIENT),
            Location(id = 91L, name = "Cycle B", parentId = 90L, type = LocationType.INGREDIENT)
        )
        val map = IngredientListActivity.buildLocationPathMap(nested)
        assertThat(map[3L]).isEqualTo("Surgélateur")
        assertThat(map[10L]).isEqualTo("Surgélateur > Tiroir 1 - Légumes")
        assertThat(map[11L]).isEqualTo("Surgélateur > Tiroir 1 - Légumes > Bac Haricots")
        assertThat(map[90L]).isNotEmpty()

        assertThat(IngredientListActivity.collectDescendantLocationIds(3L, nested))
            .containsExactly(3L, 10L, 11L)
        assertThat(IngredientListActivity.collectDescendantLocationIds(11L, nested))
            .containsExactly(11L)
        // Cycle parent/enfant -> la garde `result.add(id)` évite toute boucle infinie
        assertThat(IngredientListActivity.collectDescendantLocationIds(90L, nested))
            .containsExactly(90L, 91L)
    }

    @Test
    fun testResolveLocationBucket_CoversAllBucketsAndPreventsLeakageToCave() {
        assertThat(IngredientListActivity.resolveLocationBucket("Surgélateur > Tiroir 1 - Légumes"))
            .isEqualTo(IngredientListActivity.FILTER_SURGELE)
        assertThat(IngredientListActivity.matchesLocationFilter("Surgélateur > Tiroir 1 - Légumes", IngredientListActivity.FILTER_CAVE))
            .isFalse()
        assertThat(IngredientListActivity.resolveLocationBucket("Frigo > Bac à légumes"))
            .isEqualTo(IngredientListActivity.FILTER_FRIGO)
        assertThat(IngredientListActivity.resolveLocationBucket("Cave > Étagère Bocaux"))
            .isEqualTo(IngredientListActivity.FILTER_CAVE)
        assertThat(IngredientListActivity.resolveLocationBucket("Pantry > Shelf"))
            .isEqualTo(IngredientListActivity.FILTER_PLACARD)
        assertThat(IngredientListActivity.resolveLocationBucket("Garage > Fridge"))
            .isEqualTo(IngredientListActivity.FILTER_FRIGO)
        assertThat(IngredientListActivity.resolveLocationBucket("Garage > Freezer"))
            .isEqualTo(IngredientListActivity.FILTER_SURGELE)
        assertThat(IngredientListActivity.resolveLocationBucket("Boissons et vins"))
            .isEqualTo(IngredientListActivity.FILTER_CAVE)
        assertThat(IngredientListActivity.resolveLocationBucket("Cuisine"))
            .isEqualTo(IngredientListActivity.FILTER_PLACARD)
        assertThat(IngredientListActivity.matchesLocationFilter("Cuisine", IngredientListActivity.FILTER_ALL))
            .isTrue()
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

        assertThat(
            IngredientListActivity.resolveSubLocationsForFilter(IngredientListActivity.FILTER_SURGELE, locations, pathMap)
                .map { it.name }
        ).containsExactly("Tiroir 1 - Légumes", "Tiroir 2 - Viandes").inOrder()

        assertThat(
            IngredientListActivity.resolveSubLocationsForFilter(IngredientListActivity.FILTER_CAVE, locations, pathMap)
                .map { it.name }
        ).containsExactly("Étagère Bocaux")

        assertThat(IngredientListActivity.resolveSubLocationsForFilter(IngredientListActivity.FILTER_FRIGO, locations, pathMap))
            .isEmpty()
        assertThat(IngredientListActivity.resolveSubLocationsForFilter(IngredientListActivity.FILTER_ALL, locations, pathMap))
            .isEmpty()
        assertThat(IngredientListActivity.resolveSubLocationsForFilter(IngredientListActivity.FILTER_SURGELE, emptyList(), emptyMap()))
            .isEmpty()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testResolveIngredientLocationNameOrFallback_EmptyMapWithCustomCategory_DoesNotThrow() {
        val resolved = IngredientListActivity.resolveIngredientLocationNameOrFallback(
            locationId = 3L,
            locationNamesMap = emptyMap(),
            category = "Potager",
            context = context
        )
        assertWithMessage("Avec une map vide et une catégorie libre 'Potager', la résolution doit retomber sur Placard sans lever d'exception")
            .that(resolved)
            .isEqualTo(context.getString(R.string.location_default_placard))
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testResolveIngredientLocationNameOrFallback_PopulatedMap_ReturnsFullHierarchicalPath() {
        val resolved = IngredientListActivity.resolveIngredientLocationNameOrFallback(
            locationId = 10L,
            locationNamesMap = mapOf(10L to "Surgélateur > Tiroir 1 - Légumes"),
            category = "Potager",
            context = context
        )
        assertWithMessage("Quand locationNamesMap contient l'ID, le chemin hiérarchique complet doit être retourné")
            .that(resolved)
            .isEqualTo("Surgélateur > Tiroir 1 - Légumes")

        // Entrée blanche dans locationNamesMap -> repli sur la résolution par défaut
        val blankEntryResolved = IngredientListActivity.resolveIngredientLocationNameOrFallback(
            locationId = 10L,
            locationNamesMap = mapOf(10L to "   "),
            category = "Potager",
            context = context
        )
        assertThat(blankEntryResolved).isEqualTo(context.getString(R.string.location_default_placard))
    }

    @Test
    fun testLocationKeywordMatchers_CoverAllFrigoSurgeleCaveAndFallbackBranches() {
        // isFrigoLocation : 4 mots-clés + false
        listOf("frigo", "fridge", "réfrigérateur", "refrigerateur").forEach { kw ->
            assertThat(IngredientListActivity.isFrigoLocation("mon $kw")).isTrue()
        }
        assertThat(IngredientListActivity.isFrigoLocation("placard")).isFalse()

        // isSurgeleLocation : 7 mots-clés + false
        listOf("surgélateur", "surgelateur", "congélateur", "congelateur", "freezer", "surgelés", "surgeles").forEach { kw ->
            assertThat(IngredientListActivity.isSurgeleLocation("mon $kw")).isTrue()
        }
        assertThat(IngredientListActivity.isSurgeleLocation("placard")).isFalse()

        // isCaveLocation : tous les 20 mots-clés + false
        listOf(
            "cave", "cellar", "boisson", "boissons", "drink", "vin", "bière", "biere", "bieres",
            "légume", "legume", "vegetable", "potato", "pomme de terre", "oignon", "onion",
            "ail", "garlic", "échalote", "echalote"
        ).forEach { kw ->
            assertThat(IngredientListActivity.isCaveLocation("zone $kw")).isTrue()
        }
        assertThat(IngredientListActivity.isCaveLocation("épicerie")).isFalse()

        // resolveLocationBucket : cellar / armoire / placard
        assertThat(IngredientListActivity.resolveLocationBucket("Cellar > Rack")).isEqualTo(IngredientListActivity.FILTER_CAVE)
        assertThat(IngredientListActivity.resolveLocationBucket("Armoire > Haut")).isEqualTo(IngredientListActivity.FILTER_PLACARD)

        // resolveDefaultLocationIdForFilter : aucun emplacement ne correspond -> null
        assertThat(
            IngredientListActivity.resolveDefaultLocationIdForFilter(
                IngredientListActivity.FILTER_CAVE,
                listOf(Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT))
            )
        ).isNull()

        // resolveSubLocationsForFilter : map vide (fallback loc.name) + ignore LocationType.RECIPE
        val mixedLocs = listOf(
            Location(id = 10L, name = "Tiroir surgelés", parentId = 3L, type = LocationType.INGREDIENT),
            Location(id = 11L, name = "Sous-recette", parentId = 3L, type = LocationType.RECIPE)
        )
        assertThat(
            IngredientListActivity.resolveSubLocationsForFilter(IngredientListActivity.FILTER_SURGELE, mixedLocs, emptyMap())
                .map { it.id }
        ).containsExactly(10L)

        // computeTabBucketCounts : avec les 4 buckets
        val counts = IngredientListActivity.computeTabBucketCounts(
            listOf("Frigo", "Placard", "Surgélateur", "Cave")
        )
        assertThat(counts.total).isEqualTo(4)
        assertThat(counts.frigo).isEqualTo(1)
        assertThat(counts.placard).isEqualTo(1)
        assertThat(counts.surgele).isEqualTo(1)
        assertThat(counts.cave).isEqualTo(1)

        // resolveIngredientLocationNameOrFallback : locationId null + map avec blanc -> fallback
        assertThat(
            IngredientListActivity.resolveIngredientLocationNameOrFallback(
                locationId = null,
                locationNamesMap = mapOf(1L to "   "),
                category = null,
                context = context
            )
        ).isNotEmpty()
    }
}
