package com.chefinventory.app.ui.actvity

import android.content.Context
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires de non-régression pour :
 * 1. La résolution sécurisée d'emplacement dans [IngredientListActivity] (y compris map vide / catégorie libre "Potager").
 * 2. La désactivation du chargement automatique du catalogue standard au démarrage de [SetupInventoryActivity].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IngredientListAndSetupRegressionTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_ChefInventory)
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
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSetupInventoryActivity_DoesNotAutoLoadBuiltInCatalogAndShowsXmlImportOnly() {
        val activity = Robolectric.buildActivity(SetupInventoryActivity::class.java)
            .create()
            .start()
            .resume()
            .get()

        assertWithMessage("Le bouton d'import XML externe doit être visible")
            .that(activity.findViewById<View>(R.id.btnImportXml).visibility)
            .isEqualTo(View.VISIBLE)

        assertWithMessage("Le texte explicatif d'import XML doit être visible")
            .that(activity.findViewById<View>(R.id.tvImportXmlHint).visibility)
            .isEqualTo(View.VISIBLE)

        assertWithMessage("La grille du catalogue standard ne doit pas être affichée au démarrage")
            .that(activity.findViewById<View>(R.id.rvCatalog).visibility)
            .isEqualTo(View.GONE)

        assertWithMessage("Les onglets du catalogue standard doivent être masqués")
            .that(activity.findViewById<View>(R.id.tabLocations).visibility)
            .isEqualTo(View.GONE)

        assertWithMessage("Le bouton Valider Tout mon Garde-Manger doit être masqué pour éviter tout import involontaire")
            .that(activity.findViewById<View>(R.id.llBottomAction).visibility)
            .isEqualTo(View.GONE)
    }
}
