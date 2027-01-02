package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.ui.model.DisplayLocation
import com.chefinventory.app.utils.TraceMessages
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.utils.BreadcrumbManager
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires purs des helpers `internal` / `companion object` de [LocationManagementActivity] :
 * constructeurs d'Intents, résolution sécurisée d'ordinal [LocationType], détection de descendants,
 * filtrage des parents possibles, formatage hiérarchique et reconstruction de chemin avec garde anti-cycle.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocationManagementActivityLogicTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
    }

    @After
    fun tearDown() {
        BreadcrumbManager.clear()
    }

    @Test
    fun createIntent_setsExpectedLocationTypeOrdinal() {
        val defaultIntent = LocationManagementActivity.createIntent(context)
        assertThat(defaultIntent.component?.className)
            .isEqualTo(LocationManagementActivity::class.java.name)
        assertThat(defaultIntent.getIntExtra(LocationManagementActivity.EXTRA_LOCATION_TYPE, -1))
            .isEqualTo(LocationType.INGREDIENT.ordinal)

        val recipeIntent = LocationManagementActivity.createIntent(context, LocationType.RECIPE)
        assertThat(recipeIntent.getIntExtra(LocationManagementActivity.EXTRA_LOCATION_TYPE, -1))
            .isEqualTo(LocationType.RECIPE.ordinal)
    }

    @Test
    fun createIngredientListIntent_populatesLocationExtras() {
        val intent = LocationManagementActivity.createIngredientListIntent(context, 7L, "Frigo > Bac légumes")
        assertThat(intent.component?.className).isEqualTo(IngredientListActivity::class.java.name)
        assertThat(intent.getLongExtra(IngredientListActivity.EXTRA_LOCATION_ID, -1L)).isEqualTo(7L)
        assertThat(intent.getStringExtra(IngredientListActivity.EXTRA_LOCATION_NAME))
            .isEqualTo("Frigo > Bac légumes")
    }

    @Test
    fun resolveLocationType_resolvesValidOrdinalsAndFallsBackOnInvalid() {
        assertThat(LocationManagementActivity.resolveLocationType(LocationType.INGREDIENT.ordinal))
            .isEqualTo(LocationType.INGREDIENT)
        assertThat(LocationManagementActivity.resolveLocationType(LocationType.RECIPE.ordinal))
            .isEqualTo(LocationType.RECIPE)

        assertThat(LocationManagementActivity.resolveLocationType(-1)).isEqualTo(LocationType.INGREDIENT)
        assertThat(LocationManagementActivity.resolveLocationType(99)).isEqualTo(LocationType.INGREDIENT)
        assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
            .contains(TraceMessages.LocationManagement.invalidLocationTypeOrdinal(99))
    }

    @Test
    fun isDescendantAndFilterPossibleParents_excludeSelfDescendantsAndProtectAgainstCycles() {
        val frigo = Location(id = 1L, name = "Frigo", parentId = null)
        val etagere = Location(id = 2L, name = "Étagère haute", parentId = 1L)
        val bac = Location(id = 3L, name = "Bac", parentId = 2L)
        val placard = Location(id = 4L, name = "Placard", parentId = null)

        val displayList = listOf(
            DisplayLocation(frigo, 0),
            DisplayLocation(etagere, 1),
            DisplayLocation(bac, 2),
            DisplayLocation(placard, 0)
        )
        val map = displayList.associateBy { it.location.id }

        assertThat(LocationManagementActivity.isDescendant(etagere, frigo, map)).isTrue()
        assertThat(LocationManagementActivity.isDescendant(bac, frigo, map)).isTrue()
        assertThat(LocationManagementActivity.isDescendant(placard, frigo, map)).isFalse()
        assertThat(LocationManagementActivity.isDescendant(frigo, bac, map)).isFalse()

        val possible = LocationManagementActivity.filterPossibleParents(frigo, displayList)
        assertThat(possible.map { it.location.id }).containsExactly(4L)

        // Protection contre un cycle parent -> enfant corrompu
        val cycleA = Location(id = 10L, name = "A", parentId = 11L)
        val cycleB = Location(id = 11L, name = "B", parentId = 10L)
        val cycleMap = mapOf(
            10L to DisplayLocation(cycleA, 0),
            11L to DisplayLocation(cycleB, 0)
        )
        assertThat(LocationManagementActivity.isDescendant(cycleA, placard, cycleMap)).isFalse()
    }

    @Test
    fun formatParentChoiceLabels_prependsRootAndIndentsByDepth() {
        val parents = listOf(
            DisplayLocation(Location(id = 1L, name = "Frigo", parentId = null), 0),
            DisplayLocation(Location(id = 2L, name = "Bac", parentId = 1L), 1),
            DisplayLocation(Location(id = 3L, name = "Sous-bac", parentId = 2L), 2)
        )

        val labels = LocationManagementActivity.formatParentChoiceLabels(parents, "À la racine")
        assertThat(labels).containsExactly(
            "À la racine",
            "Frigo",
            "    Bac",
            "        Sous-bac"
        ).inOrder()
    }

    @Test
    fun getFullPath_buildsHierarchyHandlesUnknownAndGuardsAgainstCycles() {
        val frigo = DisplayLocation(Location(id = 1L, name = "Frigo", parentId = null), 0)
        val bac = DisplayLocation(Location(id = 2L, name = "Bac légumes", parentId = 1L), 1)
        val all = listOf(frigo, bac)

        assertThat(LocationManagementActivity.getFullPath(1L, all, "Inconnu")).isEqualTo("Frigo")
        assertThat(LocationManagementActivity.getFullPath(2L, all, "Inconnu"))
            .isEqualTo("Frigo > Bac légumes")
        assertThat(LocationManagementActivity.getFullPath(999L, all, "Inconnu"))
            .isEqualTo("Inconnu")

        // Cycle corrompu -> s'arrête proprement sans boucle infinie
        val cycleA = DisplayLocation(Location(id = 10L, name = "A", parentId = 11L), 0)
        val cycleB = DisplayLocation(Location(id = 11L, name = "B", parentId = 10L), 0)
        assertThat(LocationManagementActivity.getFullPath(10L, listOf(cycleA, cycleB), "Inconnu"))
            .isEqualTo("B > A")

        // Paramètre par défaut unknownLabel et parent orphelin (parentId absent de la map)
        assertThat(LocationManagementActivity.getFullPath(999L, all)).isEqualTo("Unknown")
        val orphanChild = Location(id = 30L, name = "Orphelin", parentId = 888L)
        val orphanMap = mapOf(30L to DisplayLocation(orphanChild, 0))
        assertThat(LocationManagementActivity.isDescendant(orphanChild, frigo.location, orphanMap)).isFalse()
        assertThat(LocationManagementActivity.getFullPath(30L, listOf(DisplayLocation(orphanChild, 0))))
            .isEqualTo("Unknown > Orphelin")
    }
}
