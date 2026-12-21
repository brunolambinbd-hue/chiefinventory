package com.chefinventory.app.ui.actvity

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.MutableLiveData
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.LocationRepository
import com.chefinventory.app.repo.RecipeRepository
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Tests unitaires vérifiant la cohérence, l'ordre et la localisation FR/EN des cartes sur [MainActivity].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class MainActivitySummaryTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_ChefInventory)
    }

    @Test
    fun testFormatShoppingSummary_FrenchResources_AllStates() {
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
    fun testFormatShoppingSummary_EnglishResources_AllStates() {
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
    fun testFormatLocationsSummary_FrenchResources_EmptyRootsOnlyAndWithSubLocations() {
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
    fun testFormatLocationsSummary_EnglishResources_Pluralization() {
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
    fun testMainLayout_LocationsCardIsPlacedInThirdPosition() {
        val root = LayoutInflater.from(context).inflate(R.layout.activity_main, null, false)
        val cardIngredients = root.findViewById<View>(R.id.card_ingredients)
        val cardShopping = root.findViewById<View>(R.id.card_shopping_list)
        val cardLocations = root.findViewById<View>(R.id.card_locations)
        val cardRecipes = root.findViewById<View>(R.id.card_recipes)

        assertWithMessage("La carte card_locations doit exister dans activity_main.xml")
            .that(cardLocations)
            .isNotNull()

        val container = cardIngredients.parent as LinearLayout
        assertWithMessage("Ordre attendu : Stock (0), Courses (1), Emplacements (2), Recettes (3)")
            .that(
                listOf(
                    container.indexOfChild(cardIngredients),
                    container.indexOfChild(cardShopping),
                    container.indexOfChild(cardLocations),
                    container.indexOfChild(cardRecipes)
                )
            )
            .containsExactly(0, 1, 2, 3)
            .inOrder()
    }

    @Test
    fun testMainActivity_ObservesLocationsAndLaunchesLocationManagementOnCardClick() {
        val app = ApplicationProvider.getApplicationContext<ChefInventoryApplication>()
        val mockIngrRepo = mock<IngredientRepository>()
        val mockLocRepo = mock<LocationRepository>()
        val mockRecipeRepo = mock<RecipeRepository>()

        val locations = listOf(
            Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 2L, name = "Placard", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 4L, name = "Cave", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 10L, name = "Tiroir 1", parentId = 3L, type = LocationType.INGREDIENT),
            Location(id = 11L, name = "Tiroir 2", parentId = 3L, type = LocationType.INGREDIENT)
        )

        whenever(mockIngrRepo.getAll()).thenReturn(MutableLiveData(emptyList()))
        whenever(mockIngrRepo.getOutOfStockIngredients()).thenReturn(MutableLiveData(emptyList()))
        whenever(mockLocRepo.getAllByType(LocationType.INGREDIENT)).thenReturn(MutableLiveData(locations))
        whenever(mockRecipeRepo.allRecipes).thenReturn(MutableLiveData(emptyList()))

        app.ingredientRepository = mockIngrRepo
        app.locationRepository = mockLocRepo
        app.recipeRepository = mockRecipeRepo

        try {
            val activity = Robolectric.buildActivity(MainActivity::class.java)
                .create()
                .start()
                .resume()
                .get()

            val tvLocations = activity.findViewById<TextView>(R.id.total_locations_text)
            assertWithMessage("La carte Emplacements doit refléter en direct les 4 emplacements et 2 sous-emplacements")
                .that(tvLocations.text.toString())
                .isEqualTo("4 emplacements • 2 sous-emplacements")

            val tvShopping = activity.findViewById<TextView>(R.id.total_shopping_items_text)
            assertWithMessage("Avec 0 ingrédient, la carte Courses doit indiquer un stock vide")
                .that(tvShopping.text.toString())
                .isEqualTo("📋 Stock vide — aucun article à acheter")

            activity.findViewById<View>(R.id.card_locations).performClick()

            val startedIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertWithMessage("Le clic sur card_locations doit ouvrir LocationManagementActivity")
                .that(startedIntent?.component?.className)
                .isEqualTo(LocationManagementActivity::class.java.name)
            assertWithMessage("Le type d'emplacement transmis doit être INGREDIENT")
                .that(startedIntent?.getIntExtra(LocationManagementActivity.EXTRA_LOCATION_TYPE, -1))
                .isEqualTo(LocationType.INGREDIENT.ordinal)
        } finally {
            app.resetRepositories()
        }
    }

    /**
     * Vérifie que les lignes d'aperçu de la carte Liste de courses sur l'écran d'accueil
     * incluent la quantité et l'unité pour les ruptures stock et les manquants de recettes.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testFormatShoppingPreviewLines_IncludesQuantityAndUnitForStockAndRecipes() {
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

    /**
     * Vérifie que la carte Liste de courses de [MainActivity] affiche bien les quantités et unités
     * des articles en rupture dans `shopping_preview_text`.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testMainActivity_ShoppingPreviewCard_DisplaysQuantityAndUnit() {
        val app = ApplicationProvider.getApplicationContext<ChefInventoryApplication>()
        val mockIngrRepo = mock<IngredientRepository>()
        val mockLocRepo = mock<LocationRepository>()
        val mockRecipeRepo = mock<RecipeRepository>()

        val milk = Ingredient(
            id = 1L,
            name = "Lait",
            quantity = 0.0,
            unit = "L",
            minThreshold = 6.0,
            packSize = 6.0
        )

        whenever(mockIngrRepo.getAll()).thenReturn(MutableLiveData(listOf(milk)))
        whenever(mockIngrRepo.getOutOfStockIngredients()).thenReturn(MutableLiveData(listOf(milk)))
        whenever(mockLocRepo.getAllByType(LocationType.INGREDIENT)).thenReturn(MutableLiveData(emptyList()))
        whenever(mockRecipeRepo.allRecipes).thenReturn(MutableLiveData(emptyList()))

        app.ingredientRepository = mockIngrRepo
        app.locationRepository = mockLocRepo
        app.recipeRepository = mockRecipeRepo

        try {
            val activity = Robolectric.buildActivity(MainActivity::class.java)
                .create()
                .start()
                .resume()
                .get()

            val tvPreview = activity.findViewById<TextView>(R.id.shopping_preview_text)
            assertWithMessage("L'aperçu de la carte Courses doit être visible")
                .that(tvPreview.visibility)
                .isEqualTo(View.VISIBLE)
            assertWithMessage("L'aperçu doit afficher la quantité à acheter et l'unité")
                .that(tvPreview.text.toString())
                .contains("• 6 L — Lait")
        } finally {
            app.resetRepositories()
        }
    }
}
