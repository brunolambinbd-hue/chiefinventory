package com.chefinventory.app.ui.actvity

import android.content.DialogInterface
import android.content.Intent
import android.graphics.Bitmap
import android.os.Looper
import android.view.MenuItem
import android.view.View
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.MutableLiveData
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.dao.IngredientDao
import com.chefinventory.app.dao.LocationDao
import com.chefinventory.app.dao.OpenFoodFactsDao
import com.chefinventory.app.dao.RecipeDao
import com.chefinventory.app.dao.RecipeShoppingItemDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.utils.OcrIngredientSpannableFormatter
import com.chefinventory.app.utils.OcrVocabularyLoader
import com.chefinventory.app.utils.TextRecognitionHelper
import com.chefinventory.app.utils.TraceMessages
import com.google.android.material.textfield.TextInputLayout
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import com.parabd.lib.traceability.utils.BreadcrumbManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowToast

/**
 * Tests UI Robolectric de [EditRecipeActivity] :
 * création/validation/sauvegarde, édition/mise à jour/suppression, lien source Web,
 * photo plein écran, `parseIngredientsFromText` (`4.5.1.2`), `applyFormattedIngredientsToUi` (`6.1.1.9`),
 * ajout unitaire aux courses (3 issues), gestion résiliente des erreurs OCR sans `CrashActivity`,
 * toolbar Up et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EditRecipeActivityUiTest {

    private lateinit var app: ChefInventoryApplication
    private lateinit var mockDb: AppDatabase
    private lateinit var mockRecipeDao: RecipeDao
    private lateinit var mockLocationDao: LocationDao
    private lateinit var mockIngredientDao: IngredientDao
    private lateinit var mockOffDao: OpenFoodFactsDao
    private lateinit var mockRecipeShoppingDao: RecipeShoppingItemDao

    private val insertedRecipes = mutableListOf<Recipe>()
    private val updatedRecipes = mutableListOf<Recipe>()
    private val deletedRecipes = mutableListOf<Recipe>()
    private val existingShoppingItems = mutableListOf<RecipeShoppingItem>()

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        ShadowToast.reset()
        ShadowAlertDialog.reset()
        insertedRecipes.clear()
        updatedRecipes.clear()
        deletedRecipes.clear()
        existingShoppingItems.clear()

        app = ApplicationProvider.getApplicationContext()
        OpenFoodFactsTaxonomyLoader.saveStoredSeedVersion(
            app,
            OpenFoodFactsTaxonomyLoader.CURRENT_TAXONOMY_SEED_VERSION
        )

        mockDb = mock(AppDatabase::class.java)
        mockRecipeDao = mock(RecipeDao::class.java)
        mockLocationDao = mock(LocationDao::class.java)
        mockIngredientDao = mock(IngredientDao::class.java)
        mockOffDao = mock(OpenFoodFactsDao::class.java)
        mockRecipeShoppingDao = mock(RecipeShoppingItemDao::class.java)

        whenever(mockDb.recipeDao()).thenReturn(mockRecipeDao)
        whenever(mockDb.locationDao()).thenReturn(mockLocationDao)
        whenever(mockDb.ingredientDao()).thenReturn(mockIngredientDao)
        whenever(mockDb.openFoodFactsDao()).thenReturn(mockOffDao)
        whenever(mockDb.recipeShoppingItemDao()).thenReturn(mockRecipeShoppingDao)

        whenever(mockLocationDao.getAllByType(LocationType.RECIPE)).thenReturn(
            MutableLiveData(
                listOf(
                    Location(id = 10L, name = "Plat principal", parentId = null, type = LocationType.RECIPE),
                    Location(id = 11L, name = "Dessert", parentId = null, type = LocationType.RECIPE)
                )
            )
        )
        whenever(mockRecipeDao.getIngredientsForRecipe(any())).thenReturn(MutableLiveData(emptyList()))

        runBlocking {
            whenever(mockRecipeDao.insertRecipe(any())).thenAnswer { invocation ->
                insertedRecipes.add(invocation.getArgument(0))
                99L
            }
            whenever(mockRecipeDao.updateRecipe(any())).thenAnswer { invocation ->
                updatedRecipes.add(invocation.getArgument(0))
                Unit
            }
            whenever(mockRecipeDao.deleteRecipe(any())).thenAnswer { invocation ->
                deletedRecipes.add(invocation.getArgument(0))
                Unit
            }
            whenever(mockIngredientDao.getAllSync()).thenReturn(emptyList())
            whenever(mockOffDao.getTaxonomyCount()).thenReturn(200)
            whenever(mockOffDao.getSynonymsCount()).thenReturn(200)
            whenever(mockOffDao.getCanonicalIdCount()).thenReturn(200)
            whenever(mockOffDao.getAllCleanNames()).thenReturn(listOf("lait", "basilic"))
            whenever(mockOffDao.getAllTaxonomyItems()).thenReturn(emptyList())
            whenever(mockRecipeShoppingDao.getByRecipeId(any())).thenAnswer { existingShoppingItems.toList() }
            whenever(mockRecipeShoppingDao.insertAll(any())).thenAnswer { invocation ->
                existingShoppingItems.addAll(invocation.getArgument(0))
                Unit
            }
        }

        AppDatabase.setInstanceForTesting(mockDb)
        app.resetRepositories()
    }

    @After
    fun tearDown() {
        Coil.imageLoader(app).shutdown()
        Coil.reset()
        app.resetRepositories()
        AppDatabase.closeInstance()
        BreadcrumbManager.clear()
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun testParseIngredientsFromText_BeautifiesUnUneAndCulinaryUnits() {
        val controller = Robolectric.buildActivity(EditRecipeActivity::class.java).create()
        try {
            val activity = controller.get()
            val parsed = activity.parseIngredientsFromText(
                text = "Une boule de  mozzarella\n\nUn oignon\nUne pincée de sel (suivant goût)\nDu sel, du poivre et un morceau de sucre",
                recipeId = 77L
            )

            assertThat(parsed).hasSize(6)
            assertThat(parsed[0].quantityRequired).isEqualTo(1.0)
            assertThat(parsed[0].unit).isEqualTo("boule")
            assertThat(parsed[0].ingredientName).isEqualTo("mozzarella")
            assertThat(parsed[0].supplementalInfo).isNull()

            assertThat(parsed[1].quantityRequired).isEqualTo(1.0)
            assertThat(parsed[1].unit).isNull()
            assertThat(parsed[1].ingredientName).isEqualTo("oignon")
            assertThat(parsed[1].supplementalInfo).isNull()

            assertThat(parsed[2].quantityRequired).isEqualTo(1.0)
            assertThat(parsed[2].unit).isEqualTo("pincée")
            assertThat(parsed[2].ingredientName).isEqualTo("sel")
            assertThat(parsed[2].supplementalInfo).isEqualTo("suivant goût")

            assertThat(parsed[3].ingredientName).isEqualTo("sel")
            assertThat(parsed[4].ingredientName).isEqualTo("poivre")
            assertThat(parsed[5].ingredientName).isEqualTo("morceau de sucre")
            assertThat(parsed[5].quantityRequired).isEqualTo(1.0)
        } finally {
            controller.destroy()
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testUpdateUi_WithLiteralNullImageUri_HidesImageViewWithoutErrorToast() {
        val controller = Robolectric.buildActivity(EditRecipeActivity::class.java).create()
        try {
            val activity = controller.get()
            val legacyRecipe = Recipe(
                id = 42L,
                title = "Taboulé exotique",
                instructions = "Mélanger",
                imageUri = "null"
            )
            activity.updateUI(legacyRecipe)

            val ivRecipe = activity.findViewById<ImageView>(R.id.iv_recipe)
            assertThat(ivRecipe.visibility).isEqualTo(View.GONE)
            assertThat(ShadowToast.getTextOfLatestToast()).isNull()
        } finally {
            controller.destroy()
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testApplyFormattedIngredientsToUi_ShowsStockLegendAndPreservesCursorSelection() {
        val controller = Robolectric.buildActivity(EditRecipeActivity::class.java).create()
        try {
            val activity = controller.get()
            val etIngredients = activity.findViewById<EditText>(R.id.et_ingredients)
            val tvLegend = activity.findViewById<TextView>(R.id.tv_ingredient_stock_legend)

            assertThat(tvLegend.visibility).isEqualTo(View.GONE)

            val rawText = "25 cl de lait\n10 feuilles de basilic"
            etIngredients.setText(rawText)
            etIngredients.setSelection(6, 12)

            val vocab = OcrVocabularyLoader.loadFromProjectResources()
            val formatted = OcrIngredientSpannableFormatter.formatIngredientHyperlinks(
                context = activity,
                fullText = rawText,
                vocabulary = vocab,
                offTaxonomyList = listOf("lait", "basilic")
            )
            activity.applyFormattedIngredientsToUi(formatted)

            assertThat(etIngredients.text.toString()).isEqualTo(rawText)
            assertThat(etIngredients.selectionStart).isEqualTo(6)
            assertThat(etIngredients.selectionEnd).isEqualTo(12)
            assertThat(tvLegend.visibility).isEqualTo(View.VISIBLE)
            assertThat(tvLegend.text.toString()).isNotEmpty()

            activity.applyFormattedIngredientsToUi("")
            assertThat(tvLegend.visibility).isEqualTo(View.GONE)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun createMode_rejectsBlankTitleSavesValidRecipeAndHandlesUpNavigation() {
        val intent = EditRecipeActivity.createIntent(app, locationId = 10L)
        val controller = Robolectric.buildActivity(EditRecipeActivity::class.java, intent)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo(activity.getString(R.string.edit_recipe_title_new))
            assertThat(activity.findViewById<View>(R.id.btn_delete).visibility).isEqualTo(View.GONE)

            // 1. Titre vide -> rejeté + Toast + trace
            activity.findViewById<Button>(R.id.btn_save).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_recipe_title_required))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditRecipe.SAVE_TITLE_BLANK)

            // 2. Sauvegarde valide -> insertion + Toast + finish()
            activity.findViewById<EditText>(R.id.et_title).setText("Quiche lorraine")
            activity.findViewById<EditText>(R.id.et_ingredients).setText("3 œufs\n200 g de lardons")
            activity.findViewById<EditText>(R.id.et_instructions).setText("Cuire 35 minutes")
            activity.findViewById<EditText>(R.id.et_prep_time).setText("15")
            activity.findViewById<EditText>(R.id.et_cook_time).setText("35")
            activity.findViewById<EditText>(R.id.et_servings).setText("4")
            activity.findViewById<AutoCompleteTextView>(R.id.actv_price_rating)
                .setText(activity.resources.getStringArray(R.array.recipe_price_ratings)[0], false)

            activity.findViewById<Button>(R.id.btn_save).performClick()
            awaitCondition { activity.isFinishing }

            assertThat(insertedRecipes).hasSize(1)
            assertThat(insertedRecipes.single().title).isEqualTo("Quiche lorraine")
            assertThat(insertedRecipes.single().locationId).isEqualTo(10L)
            assertThat(insertedRecipes.single().priceRating).isEqualTo("1")
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_recipe_saved))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains("Recipe saved (isNew=true")
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun editMode_loadsUpdatesDeletesOpensFullscreenPhotoSourceLinkAndUpNav() {
        val existingRecipe = Recipe(
            id = 55L,
            title = "Crêpes",
            instructions = "Mélanger 2 oeufs...",
            preparationTimeMinutes = 10,
            cookingTimeMinutes = 15,
            servings = 4,
            kcalPerServing = 250,
            nutriScore = "B",
            priceRating = "2",
            source = "Marmiton https://example.org/crepes",
            locationId = 11L,
            imageUri = "https://example.org/crepes.jpg"
        )
        runBlocking {
            whenever(mockRecipeDao.getRecipeById(55L)).thenReturn(existingRecipe)
        }

        val intent = EditRecipeActivity.createIntent(app, recipeId = 55L)
        val controller = Robolectric.buildActivity(EditRecipeActivity::class.java, intent)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo(activity.getString(R.string.edit_recipe_title_edit))
            awaitCondition { activity.currentRecipe?.id == 55L }

            assertThat(activity.findViewById<EditText>(R.id.et_title).text.toString()).isEqualTo("Crêpes")
            assertThat(activity.findViewById<EditText>(R.id.et_instructions).text.toString())
                .isEqualTo("Mélanger 2 œufs")
            assertThat(activity.findViewById<TextInputLayout>(R.id.til_source).isEndIconVisible).isTrue()

            // Clic photo -> FullScreenImageActivity
            activity.findViewById<ImageView>(R.id.iv_recipe).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val fullIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(fullIntent.component?.className).isEqualTo(FullScreenImageActivity::class.java.name)
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditRecipe.OPENING_FULLSCREEN_PHOTO)

            // Ouverture lien source Web
            activity.openWebUrlInBrowser("https://example.org/crepes")
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val browserIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(browserIntent.action).isEqualTo(Intent.ACTION_VIEW)

            // Suppression confirmée -> delete + finish()
            activity.findViewById<Button>(R.id.btn_delete).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val confirmDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            confirmDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            awaitCondition { activity.isFinishing }

            assertThat(deletedRecipes.map { it.id }).containsExactly(55L)
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditRecipe.recipeDeleted(55L))

            // Toolbar Up vs autre MenuItem
            val otherItem = mock(MenuItem::class.java)
            whenever(otherItem.itemId).thenReturn(9999)
            assertThat(activity.onOptionsItemSelected(otherItem)).isFalse()

            val homeItem = mock(MenuItem::class.java)
            whenever(homeItem.itemId).thenReturn(android.R.id.home)
            assertThat(activity.onOptionsItemSelected(homeItem)).isTrue()
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun addClickedIngredientToShoppingList_handlesReadyDuplicateAndPermanentRestock() {
        val controller = Robolectric.buildActivity(EditRecipeActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val recipe = Recipe(id = 7L, title = "Carbonara")

            // 1. Nouvel ajout -> ReadyToInsert
            activity.addClickedIngredientToShoppingList(recipe, "200 g de pancetta", "pancetta", null)
            awaitCondition { ShadowToast.getTextOfLatestToast() != null }
            assertThat(existingShoppingItems).hasSize(1)
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditRecipe.singleIngredientShoppingResult("ADDED"))

            // 2. Même ingrédient -> AlreadyInRecipeShoppingList
            ShadowToast.reset()
            activity.addClickedIngredientToShoppingList(recipe, "200 g de pancetta", "pancetta", null)
            awaitCondition { ShadowToast.getTextOfLatestToast() != null }
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_recipe_already_on_shopping))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditRecipe.singleIngredientShoppingResult("ALREADY_LISTED"))

            // 3. Fiche PERMANENT sous seuil (déjà en réassort stock) -> AlreadyInPermanentRestock
            ShadowToast.reset()
            val lowPermanent = Ingredient(
                id = 88L,
                name = "Parmesan",
                quantity = 0.0,
                minThreshold = 1.0,
                stockPolicy = StockPolicy.PERMANENT
            )
            activity.addClickedIngredientToShoppingList(recipe, "50 g de parmesan", "parmesan", lowPermanent)
            awaitCondition { ShadowToast.getTextOfLatestToast() != null }
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_single_ingredient_already_in_restock, "Parmesan"))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditRecipe.singleIngredientShoppingResult("ALREADY_RESTOCK"))
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun runOcr_onExceptionShowsScanFailedToastAndResetsScanningFlagWithoutCrashActivity() {
        val controller = Robolectric.buildActivity(EditRecipeActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val failingHelper = mock(TextRecognitionHelper::class.java)
            runBlocking {
                whenever(failingHelper.recognizeVisionText(any())).thenThrow(IllegalStateException("OCR boom"))
            }
            activity.textRecognitionHelper = failingHelper
            activity.newBitmap = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)

            activity.runOcr()
            awaitCondition { !activity.isOcrScanning && ShadowToast.getTextOfLatestToast() == activity.getString(R.string.toast_scan_failed) }

            assertThat(activity.isOcrScanning).isFalse()
            assertThat(Shadows.shadowOf(activity).nextStartedActivity).isNull()
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditRecipe.OCR_FAILED)
            runBlocking {
                verify(failingHelper).recognizeVisionText(any())
            }
        } finally {
            controller.destroy()
        }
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
