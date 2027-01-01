package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.RecipeShoppingItem
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests de logique pure (`companion object`) de [MainActivity] :
 * formatage des synthèses FR/EN et lignes d'aperçu de la liste de courses.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class MainActivityLogicTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_ChefInventory)
    }

    @Test
    fun formatShoppingSummary_frenchResources_coversAllStates() {
        assertWithMessage("Avec 0 ingrédient en base, le texte ne doit pas annoncer 'Garde-manger au complet'")
            .that(MainActivity.formatShoppingSummary(context, totalIngredientsCount = 0, outOfStockCount = 0))
            .isEqualTo("📋 Stock vide — aucun article à acheter")

        assertWithMessage("Avec un stock renseigné et 0 article en rupture, le garde-manger est au complet")
            .that(MainActivity.formatShoppingSummary(context, totalIngredientsCount = 5, outOfStockCount = 0))
            .isEqualTo("🟢 Garde-manger au complet")

        assertWithMessage("Avec des articles en rupture, le nombre d'articles à acheter doit être affiché")
            .that(MainActivity.formatShoppingSummary(context, totalIngredientsCount = 5, outOfStockCount = 3))
            .isEqualTo("🛒 3 article(s) à acheter")
    }

    @Test
    @Config(qualifiers = "en")
    fun formatShoppingSummary_englishResources_coversAllStates() {
        val enContext = ApplicationProvider.getApplicationContext<Context>()
        assertWithMessage("En anglais, stock vide doit utiliser la ressource EN")
            .that(MainActivity.formatShoppingSummary(enContext, totalIngredientsCount = 0, outOfStockCount = 0))
            .isEqualTo("📋 Empty stock — no items to buy")

        assertWithMessage("En anglais, stock complet doit utiliser la ressource EN")
            .that(MainActivity.formatShoppingSummary(enContext, totalIngredientsCount = 5, outOfStockCount = 0))
            .isEqualTo("🟢 Pantry is full")

        assertWithMessage("En anglais, articles manquants doit utiliser la ressource EN")
            .that(MainActivity.formatShoppingSummary(enContext, totalIngredientsCount = 5, outOfStockCount = 3))
            .isEqualTo("🛒 3 item(s) to buy")
    }

    @Test
    fun formatLocationsSummary_frenchResources_handlesEmptyRootsAndSubLocations() {
        assertWithMessage("Liste vide")
            .that(MainActivity.formatLocationsSummary(context, emptyList()))
            .isEqualTo("Aucun emplacement configuré")

        val rootsOnly = listOf(
            Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 2L, name = "Placard", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 4L, name = "Cave", parentId = null, type = LocationType.INGREDIENT)
        )
        assertWithMessage("4 emplacements sans sous-emplacements")
            .that(MainActivity.formatLocationsSummary(context, rootsOnly))
            .isEqualTo("4 emplacements")

        val withOneSub = rootsOnly + Location(
            id = 10L, name = "Tiroir 1", parentId = 3L, type = LocationType.INGREDIENT
        )
        assertWithMessage("4 emplacements + 1 sous-emplacement")
            .that(MainActivity.formatLocationsSummary(context, withOneSub))
            .isEqualTo("4 emplacements • 1 sous-emplacement")

        val withTwoSubs = withOneSub + Location(
            id = 11L, name = "Tiroir 2", parentId = 3L, type = LocationType.INGREDIENT
        )
        assertWithMessage("4 emplacements + 2 sous-emplacements")
            .that(MainActivity.formatLocationsSummary(context, withTwoSubs))
            .isEqualTo("4 emplacements • 2 sous-emplacements")
    }

    @Test
    @Config(qualifiers = "en")
    fun formatLocationsSummary_englishResources_handlesPluralization() {
        val enContext = ApplicationProvider.getApplicationContext<Context>()
        assertWithMessage("En anglais, liste vide")
            .that(MainActivity.formatLocationsSummary(enContext, emptyList()))
            .isEqualTo("No locations configured")

        val locations = listOf(
            Location(id = 1L, name = "Fridge", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 3L, name = "Freezer", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 10L, name = "Drawer 1", parentId = 3L, type = LocationType.INGREDIENT),
            Location(id = 11L, name = "Drawer 2", parentId = 3L, type = LocationType.INGREDIENT)
        )
        assertWithMessage("En anglais, 2 locations + 2 sub-locations")
            .that(MainActivity.formatLocationsSummary(enContext, locations))
            .isEqualTo("2 locations • 2 sub-locations")
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun formatShoppingPreviewLines_withStockAndRecipeItems_includesQuantityAndUnit() {
        val stockItems = listOf(
            Ingredient(
                id = 1L,
                name = "Lait demi-écrémé",
                quantity = 2.0,
                unit = "L",
                minThreshold = 6.0,
                packSize = 6.0
            ),
            Ingredient(
                id = 2L,
                name = "Nutella",
                quantity = 0.0,
                unit = null,
                minThreshold = 1.0,
                packSize = 1.0
            ),
            Ingredient(
                id = 3L,
                name = "Farine",
                quantity = 0.5,
                unit = " kg ",
                minThreshold = 2.0,
                packSize = 1.0
            )
        )
        val recipeItems = listOf(
            RecipeShoppingItem(
                id = 10L,
                recipeId = 100L,
                recipeTitle = "Lasagnes",
                ingredientName = "Ricotta",
                quantity = 250.0,
                unit = "g"
            ),
            RecipeShoppingItem(
                id = 11L,
                recipeId = 100L,
                recipeTitle = "Lasagnes",
                ingredientName = "Oignon",
                quantity = 2.0,
                unit = "   "
            ),
            RecipeShoppingItem(
                id = 12L,
                recipeId = 101L,
                recipeTitle = "Quiche",
                ingredientName = "Muscade",
                quantity = null,
                unit = "pincée"
            ),
            RecipeShoppingItem(
                id = 13L,
                recipeId = 101L,
                recipeTitle = "Quiche",
                ingredientName = "Poivre",
                quantity = null,
                unit = null
            ),
            RecipeShoppingItem(
                id = 14L,
                recipeId = 102L,
                recipeTitle = "Lasagnes faciles",
                ingredientName = "boule de mozzarella",
                quantity = null,
                unit = null,
                supplementalInfo = "Une"
            )
        )

        val lines = MainActivity.formatShoppingPreviewLines(context, stockItems, recipeItems)

        assertWithMessage("Chaque ligne d'aperçu doit refléter la quantité et l'unité")
            .that(lines)
            .containsExactly(
                "• 6 L — Lait demi-écrémé",
                "• 1 — Nutella",
                "• 2 kg — Farine",
                "• 250 g — Ricotta (Lasagnes)",
                "• 2 — Oignon (Lasagnes)",
                "• pincée — Muscade (Quiche)",
                "• Poivre (Quiche)",
                "• 1 boule — mozzarella (Lasagnes faciles)"
            )
            .inOrder()
    }
}
