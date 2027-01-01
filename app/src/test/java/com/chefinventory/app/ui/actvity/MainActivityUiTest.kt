package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.DialogInterface
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.MutableLiveData
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.dao.RecipeShoppingItemDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.LocationRepository
import com.chefinventory.app.repo.RecipeRepository
import com.chefinventory.app.utils.DiagnosticReport
import com.chefinventory.app.utils.ResourceIssue
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import com.parabd.lib.traceability.utils.BreadcrumbManager
import com.parabd.lib.traceability.utils.LogManager
import com.parabd.lib.traceability.utils.TdoAssertions
import com.parabd.lib.traceability.utils.TraceConstants
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.fakes.RoboMenu
import org.robolectric.fakes.RoboMenuItem
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

/**
 * Tests UI locaux (Robolectric) de [MainActivity] :
 * ordre des cartes, observers LiveData, navigation (cartes, FAB, tiroir), menu d'options
 * et dialogue d'alerte ressources incomplètes.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class MainActivityUiTest {

    private lateinit var app: ChefInventoryApplication
    private lateinit var context: Context
    private lateinit var allIngredientsLive: MutableLiveData<List<Ingredient>>
    private lateinit var outOfStockLive: MutableLiveData<List<Ingredient>>
    private lateinit var recipeShoppingLive: MutableLiveData<List<RecipeShoppingItem>>
    private lateinit var locationsLive: MutableLiveData<List<Location>>
    private lateinit var recipesLive: MutableLiveData<List<Recipe>>

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = false
        app = ApplicationProvider.getApplicationContext()
        context = app
        context.setTheme(R.style.Theme_ChefInventory)

        allIngredientsLive = MutableLiveData(emptyList())
        outOfStockLive = MutableLiveData(emptyList())
        recipeShoppingLive = MutableLiveData(emptyList())
        locationsLive = MutableLiveData(emptyList())
        recipesLive = MutableLiveData(emptyList())

        val mockIngrRepo = mock<IngredientRepository>()
        val mockLocRepo = mock<LocationRepository>()
        val mockRecipeRepo = mock<RecipeRepository>()
        val mockDb = mock<AppDatabase>()
        val mockRecipeShoppingDao = mock<RecipeShoppingItemDao>()

        whenever(mockIngrRepo.getAll()).thenReturn(allIngredientsLive)
        whenever(mockIngrRepo.getOutOfStockIngredients()).thenReturn(outOfStockLive)
        whenever(mockLocRepo.getAllByType(LocationType.INGREDIENT)).thenReturn(locationsLive)
        whenever(mockRecipeRepo.allRecipes).thenReturn(recipesLive)
        whenever(mockRecipeShoppingDao.getAll()).thenReturn(recipeShoppingLive)
        whenever(mockDb.recipeShoppingItemDao()).thenReturn(mockRecipeShoppingDao)

        AppDatabase.setInstanceForTesting(mockDb)
        app.ingredientRepository = mockIngrRepo
        app.locationRepository = mockLocRepo
        app.recipeRepository = mockRecipeRepo
    }

    @After
    fun tearDown() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = null
        app.resetRepositories()
        AppDatabase.closeInstance()
    }

    private fun buildResumedActivity(): MainActivity =
        Robolectric.buildActivity(MainActivity::class.java)
            .create()
            .start()
            .resume()
            .get()

    @Test
    fun mainLayout_locationsCard_isPlacedInThirdPosition() {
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
    @CoveredRequirement("4.5.1.2")
    fun observers_whenLiveDataUpdates_displayCountersPreviewAndHandleNullValues() {
        val milk = Ingredient(
            id = 1L,
            name = "Lait",
            quantity = 0.0,
            unit = "L",
            minThreshold = 6.0,
            packSize = 6.0
        )
        val locations = listOf(
            Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 2L, name = "Placard", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 4L, name = "Cave", parentId = null, type = LocationType.INGREDIENT),
            Location(id = 10L, name = "Tiroir 1", parentId = 3L, type = LocationType.INGREDIENT),
            Location(id = 11L, name = "Tiroir 2", parentId = 3L, type = LocationType.INGREDIENT)
        )
        val activeRecipeItem = RecipeShoppingItem(
            id = 20L,
            recipeId = 10L,
            recipeTitle = "Crêpes",
            ingredientName = "Farine",
            quantity = 250.0,
            unit = "g",
            isBought = false
        )
        val boughtRecipeItem = RecipeShoppingItem(
            id = 21L,
            recipeId = 10L,
            recipeTitle = "Crêpes",
            ingredientName = "Oeufs",
            quantity = 3.0,
            isBought = true
        )

        locationsLive.value = locations
        allIngredientsLive.value = listOf(milk)
        outOfStockLive.value = listOf(milk)
        recipeShoppingLive.value = listOf(activeRecipeItem, boughtRecipeItem)
        recipesLive.value = listOf(Recipe(id = 10L, title = "Crêpes"))

        val activity = buildResumedActivity()

        assertThat(activity.findViewById<TextView>(R.id.total_locations_text).text.toString())
            .isEqualTo("4 emplacements • 2 sous-emplacements")
        assertThat(activity.findViewById<TextView>(R.id.total_ingredients_text).text.toString())
            .isEqualTo(context.getString(R.string.main_card_stock_count, 1))
        assertThat(activity.findViewById<TextView>(R.id.total_recipes_text).text.toString())
            .isEqualTo(context.getString(R.string.main_card_recipes_count, 1))
        assertThat(activity.findViewById<TextView>(R.id.total_shopping_items_text).text.toString())
            .isEqualTo(context.getString(R.string.main_card_shopping_count, 2))

        val tvPreview = activity.findViewById<TextView>(R.id.shopping_preview_text)
        assertThat(tvPreview.visibility).isEqualTo(View.VISIBLE)
        assertThat(tvPreview.text.toString()).contains("• 6 L — Lait")
        assertThat(tvPreview.text.toString()).contains("• 250 g — Farine (Crêpes)")
        assertThat(tvPreview.text.toString()).doesNotContain("Oeufs")

        // Vérification de la tolérance aux émissions nulles des LiveData
        allIngredientsLive.value = null
        outOfStockLive.value = null
        recipeShoppingLive.value = null
        locationsLive.value = null
        recipesLive.value = null

        assertThat(activity.findViewById<TextView>(R.id.total_shopping_items_text).text.toString())
            .isEqualTo("📋 Stock vide — aucun article à acheter")
        assertThat(tvPreview.visibility).isEqualTo(View.GONE)
        assertThat(activity.findViewById<TextView>(R.id.total_locations_text).text.toString())
            .isEqualTo("Aucun emplacement configuré")
    }

    @Test
    fun clickingDashboardCardsAndFab_launchesExpectedActivities() {
        val activity = buildResumedActivity()
        val shadow = Shadows.shadowOf(activity)

        val cardTargets = listOf(
            R.id.fab_add to EditIngredientActivity::class.java.name,
            R.id.card_ingredients to IngredientListActivity::class.java.name,
            R.id.card_shopping_list to ShoppingListActivity::class.java.name,
            R.id.card_locations to LocationManagementActivity::class.java.name,
            R.id.card_recipes to MatchRecipeInventoryActivity::class.java.name
        )

        for ((viewId, expectedClassName) in cardTargets) {
            ShadowSystemClock.advanceBy(Duration.ofSeconds(2))
            activity.findViewById<View>(viewId).performClick()
            val intent = shadow.nextStartedActivity
            assertWithMessage("Clic sur vue $viewId doit lancer $expectedClassName")
                .that(intent?.component?.className)
                .isEqualTo(expectedClassName)
            if (viewId == R.id.card_locations) {
                assertThat(intent?.getIntExtra(LocationManagementActivity.EXTRA_LOCATION_TYPE, -1))
                    .isEqualTo(LocationType.INGREDIENT.ordinal)
            }
        }
    }

    @Test
    fun navigationDrawer_allMenuItems_launchExpectedActivities() {
        val activity = buildResumedActivity()
        val shadow = Shadows.shadowOf(activity)

        // nav_home ne lance pas d'activité
        assertThat(activity.onNavigationItemSelected(RoboMenuItem(R.id.nav_home))).isTrue()
        assertThat(shadow.nextStartedActivity).isNull()

        val simpleRoutes = listOf(
            R.id.nav_setup_inventory to SetupInventoryActivity::class.java.name,
            R.id.nav_shopping_list to ShoppingListActivity::class.java.name,
            R.id.nav_match_pantry_recipe to MatchRecipeInventoryActivity::class.java.name,
            R.id.nav_all_ingredients to IngredientListActivity::class.java.name,
            R.id.nav_search_recipe to SearchRecipeActivity::class.java.name,
            R.id.nav_off_catalog to OpenFoodFactsCatalogActivity::class.java.name,
            R.id.nav_all_recipes to RecipeListActivity::class.java.name,
            R.id.nav_recipe_categories to RecipeCategoryListActivity::class.java.name,
            R.id.nav_add_recipe to EditRecipeActivity::class.java.name,
            R.id.nav_import_web_recipe to ImportWebRecipeActivity::class.java.name,
            R.id.nav_import_recipe_packs to ImportRecipePacksActivity::class.java.name,
            R.id.nav_backup to BackupActivity::class.java.name,
            R.id.nav_recipe_audit to RecipeAuditActivity::class.java.name
        )

        for ((itemId, expectedClassName) in simpleRoutes) {
            assertThat(activity.onNavigationItemSelected(RoboMenuItem(itemId))).isTrue()
            val intent = shadow.nextStartedActivity
            assertWithMessage("Item drawer $itemId doit lancer $expectedClassName")
                .that(intent?.component?.className)
                .isEqualTo(expectedClassName)
        }

        // nav_update_inventory transmet EXTRA_MODE = UPDATE
        assertThat(activity.onNavigationItemSelected(RoboMenuItem(R.id.nav_update_inventory))).isTrue()
        val updateIntent = shadow.nextStartedActivity
        assertThat(updateIntent?.component?.className).isEqualTo(SetupInventoryActivity::class.java.name)
        assertThat(updateIntent?.getStringExtra("EXTRA_MODE")).isEqualTo("UPDATE")

        // nav_ingredients_locations transmet EXTRA_LOCATION_TYPE = INGREDIENT
        assertThat(activity.onNavigationItemSelected(RoboMenuItem(R.id.nav_ingredients_locations))).isTrue()
        val locIntent = shadow.nextStartedActivity
        assertThat(locIntent?.component?.className).isEqualTo(LocationManagementActivity::class.java.name)
        assertThat(locIntent?.getIntExtra(LocationManagementActivity.EXTRA_LOCATION_TYPE, -1))
            .isEqualTo(LocationType.INGREDIENT.ordinal)

        // Item inconnu ne lance rien mais retourne true
        assertThat(activity.onNavigationItemSelected(RoboMenuItem(-1))).isTrue()
        assertThat(shadow.nextStartedActivity).isNull()
    }

    @Test
    fun optionsMenu_inflatesAndHandlesDrawerToggleScanBarcodeAndUnknownItem() {
        val activity = buildResumedActivity()
        val menu = RoboMenu(activity)

        assertThat(activity.onCreateOptionsMenu(menu)).isTrue()
        assertThat(menu.findItem(R.id.action_scan_barcode)).isNotNull()

        // Toggle drawer (android.R.id.home)
        assertThat(activity.onOptionsItemSelected(RoboMenuItem(android.R.id.home))).isTrue()

        // Bouton scanner code-barres ouvre BarcodeScannerDialog
        assertThat(activity.onOptionsItemSelected(RoboMenuItem(R.id.action_scan_barcode))).isTrue()
        val scannerDialog = ShadowAlertDialog.getLatestDialog()
        assertThat(scannerDialog).isNotNull()
        scannerDialog?.dismiss()

        // Item inconnu délégué à super
        assertThat(activity.onOptionsItemSelected(RoboMenuItem(-999))).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun checkResourcesOnStartup_whenHealthy_emitsExpectedBreadcrumbWithoutDialog() {
        val activity = buildResumedActivity()
        BreadcrumbManager.clear()

        activity.checkResourcesOnStartup {
            DiagnosticReport(isHealthy = true, issues = emptyList(), checkedCount = 12)
        }

        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, "Startup resource check OK (12 checks)")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun checkResourcesOnStartup_whenUnhealthy_emitsUnexpectedAndOpensDiagnosticOrContinuesInDegradedMode() {
        val activity = buildResumedActivity()
        val unhealthyReport = DiagnosticReport(
            isHealthy = false,
            issues = listOf(ResourceIssue("OCR", "step_start_verbs", "Missing")),
            checkedCount = 12
        )

        // 1. Bouton positif : ouvre ResourceDiagnosticActivity et trace [UNEXPECTED] puis [EXPECTED]
        BreadcrumbManager.clear()
        activity.checkResourcesOnStartup { unhealthyReport }
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.UNEXPECTED,
            "Startup resource check failed (1/12): step_start_verbs"
        )

        val dialog = ShadowAlertDialog.getLatestDialog() as? androidx.appcompat.app.AlertDialog
        assertThat(dialog).isNotNull()
        assertThat(dialog!!.isShowing).isTrue()

        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, "Opening ResourceDiagnosticActivity")
        val startedIntent = Shadows.shadowOf(activity).nextStartedActivity
        assertThat(startedIntent?.component?.className)
            .isEqualTo(ResourceDiagnosticActivity::class.java.name)

        // 2. Bouton négatif (Continuer sans OCR) : ferme le dialogue, trace [BRANCH_ALT], sans lancer d'activité
        BreadcrumbManager.clear()
        activity.checkResourcesOnStartup { unhealthyReport }
        val secondDialog = ShadowAlertDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        secondDialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()

        assertThat(secondDialog.isShowing).isFalse()
        assertThat(Shadows.shadowOf(activity).nextStartedActivity).isNull()
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.BRANCH_ALT, "User continued in degraded mode")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun checkResourcesOnStartup_whenCheckThrows_emitsUnexpectedBreadcrumbAndThrowsIllegalStateException() {
        val activity = buildResumedActivity()
        BreadcrumbManager.clear()
        val rootCause = RuntimeException("Corrupted resources table")

        val thrown = org.junit.Assert.assertThrows(IllegalStateException::class.java) {
            activity.checkResourcesOnStartup {
                throw rootCause
            }
        }

        assertThat(thrown.message).isEqualTo("Startup resource check failed unexpectedly")
        assertThat(thrown.cause).isSameInstanceAs(rootCause)
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.UNEXPECTED,
            "Startup resource check failed unexpectedly"
        )
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun observeViewModel_whenOptionalLiveDatasAreNull_startsWithoutCrashing() {
        // Mocks non stubbés -> Mockito retourne null pour les 3 LiveData optionnelles de MainViewModel
        val mockLocRepo = mock<LocationRepository>()
        val mockRecipeRepo = mock<RecipeRepository>()
        val mockDb = mock<AppDatabase>()
        val mockRecipeShoppingDao = mock<RecipeShoppingItemDao>()
        whenever(mockDb.recipeShoppingItemDao()).thenReturn(mockRecipeShoppingDao)

        AppDatabase.setInstanceForTesting(mockDb)
        app.locationRepository = mockLocRepo
        app.recipeRepository = mockRecipeRepo

        val activity = buildResumedActivity()

        assertThat(activity.findViewById<TextView>(R.id.total_ingredients_text).text.toString())
            .isEqualTo(context.getString(R.string.main_card_stock_count, 0))
    }
}
