package com.chefinventory.app.ui.actvity

import android.os.Looper
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.dao.IngredientDao
import com.chefinventory.app.dao.LocationDao
import com.chefinventory.app.dao.OpenFoodFactsDao
import com.chefinventory.app.dao.RecipeDao
import com.chefinventory.app.dao.RecipeWithIngredients
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.ui.adapter.MatchRecipeAdapter
import com.chefinventory.app.utils.TraceMessages
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.utils.BreadcrumbManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

/**
 * Tests UI Robolectric de [MatchRecipeInventoryActivity] :
 * insets clair/sombre, toolbar Up, chaînes externalisées, chargement initial, filtrage par texte
 * et onglets de type de plat, rafraîchissement différé des catégories d'emplacements,
 * callbacks d'ouverture de recette / dialogue d'achats manquants et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MatchRecipeInventoryActivityUiTest {

    private lateinit var app: ChefInventoryApplication
    private lateinit var mockDb: AppDatabase
    private lateinit var mockRecipeDao: RecipeDao
    private lateinit var mockIngredientDao: IngredientDao
    private lateinit var mockLocationDao: LocationDao
    private lateinit var mockOffDao: OpenFoodFactsDao

    private val omeletteRecipe = Recipe(
        id = 1L,
        title = "Omelette nature",
        category = "Plat principal",
        instructions = "Battre et cuire"
    )
    private val velouteRecipe = Recipe(
        id = 2L,
        title = "Velouté de saison",
        category = null,
        locationId = 10L,
        instructions = "Mixer"
    )

    private val sampleRecipesWithIngredients = listOf(
        RecipeWithIngredients(
            recipe = omeletteRecipe,
            ingredients = listOf(
                RecipeIngredient(
                    id = 101L,
                    recipeId = 1L,
                    ingredientName = "oeufs",
                    quantityRequired = 3.0,
                    unit = "pièce"
                )
            )
        ),
        RecipeWithIngredients(
            recipe = velouteRecipe,
            ingredients = listOf(
                RecipeIngredient(
                    id = 102L,
                    recipeId = 2L,
                    ingredientName = "potiron",
                    quantityRequired = 500.0,
                    unit = "g"
                ),
                RecipeIngredient(
                    id = 103L,
                    recipeId = 2L,
                    ingredientName = "crème fraîche",
                    quantityRequired = 10.0,
                    unit = "cl"
                )
            )
        )
    )

    private val samplePantry = listOf(
        Ingredient(id = 1L, name = "Oeufs", quantity = 6.0, unit = "pièce")
    )

    private val sampleLocations = listOf(
        Location(id = 10L, name = "Entrée", parentId = null, type = LocationType.RECIPE)
    )

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        ShadowAlertDialog.reset()
        app = ApplicationProvider.getApplicationContext()
        OpenFoodFactsTaxonomyLoader.saveStoredSeedVersion(
            app,
            OpenFoodFactsTaxonomyLoader.CURRENT_TAXONOMY_SEED_VERSION
        )

        mockDb = mock(AppDatabase::class.java)
        mockRecipeDao = mock(RecipeDao::class.java)
        mockIngredientDao = mock(IngredientDao::class.java)
        mockLocationDao = mock(LocationDao::class.java)
        mockOffDao = mock(OpenFoodFactsDao::class.java)

        whenever(mockDb.recipeDao()).thenReturn(mockRecipeDao)
        whenever(mockDb.ingredientDao()).thenReturn(mockIngredientDao)
        whenever(mockDb.locationDao()).thenReturn(mockLocationDao)
        whenever(mockDb.openFoodFactsDao()).thenReturn(mockOffDao)

        runBlocking {
            whenever(mockRecipeDao.getAllRecipesWithIngredients()).thenReturn(sampleRecipesWithIngredients)
            whenever(mockRecipeDao.getIngredientsForRecipeSync(1L))
                .thenReturn(sampleRecipesWithIngredients[0].ingredients)
            whenever(mockRecipeDao.getIngredientsForRecipeSync(2L))
                .thenReturn(sampleRecipesWithIngredients[1].ingredients)
            whenever(mockIngredientDao.getAllSync()).thenReturn(samplePantry)
            whenever(mockLocationDao.getAllSync()).thenReturn(sampleLocations)
            whenever(mockOffDao.getTaxonomyCount()).thenReturn(200)
            whenever(mockOffDao.getSynonymsCount()).thenReturn(200)
            whenever(mockOffDao.getCanonicalIdCount()).thenReturn(200)
            whenever(mockOffDao.getAllTaxonomyItems()).thenReturn(emptyList())
        }

        AppDatabase.setInstanceForTesting(mockDb)
        app.resetRepositories()
    }

    @After
    fun tearDown() {
        MatchRecipeInventoryActivity.resetTestHooks()
        app.resetRepositories()
        AppDatabase.closeInstance()
        BreadcrumbManager.clear()
    }

    @Test
    fun onCreate_lightModeAppliesInsetsExternalizedUiAndLoadsMatches() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()

            val rootView = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            assertThat(rootView.fitsSystemWindows).isTrue()

            val simulatedInsets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 96, 0, 128))
                .build()
            ViewCompat.dispatchApplyWindowInsets(rootView, simulatedInsets)
            assertThat(rootView.paddingTop).isEqualTo(96)
            assertThat(rootView.paddingBottom).isEqualTo(128)
            assertThat(activity.supportActionBar).isNotNull()

            val searchLayout = activity.findViewById<TextInputLayout>(R.id.tilMatchSearch)
            assertThat(searchLayout.hint.toString())
                .isEqualTo(activity.getString(R.string.match_recipes_search_hint))

            val tabLayout = activity.findViewById<TabLayout>(R.id.tabCourseFilter)
            assertThat(tabLayout.tabCount).isEqualTo(6)
            assertThat(tabLayout.getTabAt(0)?.text.toString())
                .isEqualTo(activity.getString(R.string.match_recipes_tab_all))
            assertThat(tabLayout.getTabAt(5)?.text.toString())
                .isEqualTo(activity.getString(R.string.match_recipes_tab_accompagnements))

            val cuisineId = activity.resources.getIdentifier(
                "actvCuisineFilter",
                "id",
                activity.packageName
            )
            assertThat(cuisineId).isEqualTo(0)

            val recyclerView = activity.findViewById<RecyclerView>(R.id.rvMatchRecipes)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }

            assertThat(activity.findViewById<View>(R.id.layoutMatchLoading).visibility)
                .isEqualTo(View.GONE)
            assertThat(activity.findViewById<View>(R.id.tvEmptyState).visibility)
                .isEqualTo(View.GONE)
            assertThat(recyclerView.visibility).isEqualTo(View.VISIBLE)
            assertThat(activity.findViewById<TextView>(R.id.tvMatchCountHeader).text.toString())
                .isEqualTo(activity.getString(R.string.match_count_header_format, 2, 1))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.MatchRecipeInventory.SCREEN_OPENED)
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(qualifiers = "night")
    fun onCreate_darkModeConfiguresWindowAndLoadsMatches() {
        MatchRecipeInventoryActivity.ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        MatchRecipeInventoryActivity.mainDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val recyclerView = activity.findViewById<RecyclerView>(R.id.rvMatchRecipes)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }
            assertThat(activity.supportActionBar).isNotNull()
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun onOptionsItemSelected_homeFinishesAndOtherDelegates() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()

            val otherItem = mock(MenuItem::class.java)
            whenever(otherItem.itemId).thenReturn(9999)
            assertThat(activity.onOptionsItemSelected(otherItem)).isFalse()
            assertThat(activity.isFinishing).isFalse()

            val homeItem = mock(MenuItem::class.java)
            whenever(homeItem.itemId).thenReturn(android.R.id.home)
            assertThat(activity.onOptionsItemSelected(homeItem)).isTrue()
            assertThat(activity.isFinishing).isTrue()
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun searchAndCourseTabs_filterMatchesAndDisplayEmptyState() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val recyclerView = activity.findViewById<RecyclerView>(R.id.rvMatchRecipes)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }

            // Filtrage par texte sans correspondance -> état vide
            val searchInput = activity.findViewById<TextInputEditText>(R.id.etMatchSearch)
            searchInput.setText("aucunresultatpossible")
            awaitCondition { (recyclerView.adapter?.itemCount ?: -1) == 0 }

            assertThat(activity.findViewById<TextView>(R.id.tvMatchCountHeader).text.toString())
                .isEqualTo(activity.getString(R.string.search_no_results))
            assertThat(activity.findViewById<View>(R.id.tvEmptyState).visibility)
                .isEqualTo(View.VISIBLE)
            assertThat(recyclerView.visibility).isEqualTo(View.GONE)

            // Réinitialisation du texte puis sélection des 6 onglets
            searchInput.setText("")
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }

            val tabLayout = activity.findViewById<TabLayout>(R.id.tabCourseFilter)
            tabLayout.getTabAt(1)?.select() // Entrée -> Velouté de saison (locationId = 10)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 1 }

            tabLayout.getTabAt(2)?.select() // Plat -> Omelette nature
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 1 }

            tabLayout.getTabAt(3)?.select() // Dessert -> 0
            awaitCondition { (recyclerView.adapter?.itemCount ?: -1) == 0 }

            tabLayout.getTabAt(4)?.select() // Boisson -> 0
            tabLayout.getTabAt(5)?.select() // Accompagnement -> 0
            tabLayout.getTabAt(0)?.select() // Tout -> 2
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun delayedLocationsLoad_refreshesActiveNonAllCourseTab() {
        val locationsGate = CompletableDeferred<List<Location>>()
        runBlocking {
            whenever(mockLocationDao.getAllSync()).thenAnswer {
                runBlocking { locationsGate.await() }
            }
        }

        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val recyclerView = activity.findViewById<RecyclerView>(R.id.rvMatchRecipes)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }

            // Sélectionne l'onglet Entrée avant l'arrivée des emplacements Room
            val tabLayout = activity.findViewById<TabLayout>(R.id.tabCourseFilter)
            tabLayout.getTabAt(1)?.select()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            // Débloque les emplacements : la coroutine IO met à jour locationNamesMap et ré-applique le filtre
            locationsGate.complete(sampleLocations)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 1 }
        } finally {
            if (!locationsGate.isCompleted) {
                locationsGate.complete(emptyList())
            }
            controller.destroy()
        }
    }

    @Test
    fun delayedMatchesLoad_ignoresFilterAndLocationRefreshBeforeInitialLoad() {
        val recipesGate = CompletableDeferred<List<RecipeWithIngredients>>()
        runBlocking {
            whenever(mockRecipeDao.getAllRecipesWithIngredients()).thenAnswer {
                runBlocking { recipesGate.await() }
            }
        }

        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            // Avant l'arrivée des matches, la recherche et le chargement des emplacements doivent être ignorés sans crash
            activity.findViewById<TextInputEditText>(R.id.etMatchSearch).setText("omelette")
            Thread.sleep(50)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(activity.findViewById<View>(R.id.layoutMatchLoading).visibility)
                .isEqualTo(View.VISIBLE)

            // Déblocage final des recettes -> filtre "omelette" appliqué
            recipesGate.complete(sampleRecipesWithIngredients)
            val recyclerView = activity.findViewById<RecyclerView>(R.id.rvMatchRecipes)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 1 }
        } finally {
            if (!recipesGate.isCompleted) {
                recipesGate.complete(emptyList())
            }
            controller.destroy()
        }
    }

    @Test
    fun adapterCallbacks_openRecipeAndAddMissingShoppingDialogWithBreadcrumbs() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val recyclerView = activity.findViewById<RecyclerView>(R.id.rvMatchRecipes)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }

            layoutRecyclerView(recyclerView)

            // Position 0 = Omelette nature (100%), Position 1 = Velouté de saison (0% avec manquants)
            val readyHolder = recyclerView.findViewHolderForAdapterPosition(0)
                as MatchRecipeAdapter.ViewHolder
            readyHolder.itemView.performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val startedIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(startedIntent).isNotNull()
            assertThat(startedIntent.component?.className).isEqualTo(EditRecipeActivity::class.java.name)
            assertThat(startedIntent.getLongExtra(EditRecipeActivity.EXTRA_RECIPE_ID, -1L)).isEqualTo(1L)
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.MatchRecipeInventory.openingRecipe(1L))

            val partialHolder = recyclerView.findViewHolderForAdapterPosition(1)
                as MatchRecipeAdapter.ViewHolder
            assertThat(partialHolder.binding.btnAddMissingToShopping.visibility)
                .isEqualTo(View.VISIBLE)
            partialHolder.binding.btnAddMissingToShopping.performClick()
            awaitCondition { ShadowAlertDialog.getLatestDialog() != null }

            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.MatchRecipeInventory.openingAddMissingDialog(2L, 2))
        } finally {
            controller.destroy()
        }
    }

    private fun layoutRecyclerView(recyclerView: RecyclerView) {
        recyclerView.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        recyclerView.layout(0, 0, 1080, 1920)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun awaitCondition(timeoutMs: Long = 3_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertThat(condition()).isTrue()
    }
}
