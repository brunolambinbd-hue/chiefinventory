package com.chefinventory.app.ui.actvity

import android.content.ActivityNotFoundException
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Looper
import android.text.Spanned
import android.text.style.ClickableSpan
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
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.model.StockPolicy
import com.google.mlkit.vision.text.Text
import java.io.File
import java.io.FileOutputStream
import com.chefinventory.app.utils.OcrIngredientSpannableFormatter
import com.chefinventory.app.utils.OcrVocabularyLoader
import com.chefinventory.app.utils.RecipeOcrResult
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
        EditRecipeActivity.resetTestHooks()
        val imagesEntry = File(app.filesDir, "recipe_images")
        if (imagesEntry.exists()) {
            imagesEntry.deleteRecursively()
        }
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

    @Test
    fun runOcr_handlesNullBitmapNullVisionFullMatchedCategoryPendingAndUnknownCategoryEmptyIngredients() {
        val controller = Robolectric.buildActivity(EditRecipeActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()

            // 1. newBitmap == null -> retour anticipé immédiat
            activity.newBitmap = null
            ShadowToast.reset()
            activity.runOcr()
            assertThat(activity.isOcrScanning).isFalse()
            assertThat(ShadowToast.getLatestToast()).isNull()

            // 2. recognizeVisionText renvoie null -> réinitialise isOcrScanning via finally
            val mockHelper = mock(TextRecognitionHelper::class.java)
            runBlocking {
                whenever(mockHelper.recognizeVisionText(any())).thenReturn(null)
            }
            activity.textRecognitionHelper = mockHelper
            activity.newBitmap = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888)
            activity.runOcr()
            awaitCondition { !activity.isOcrScanning }
            assertThat(activity.isOcrScanning).isFalse()

            // 3. Scan OCR complet : catégorie connue ("Dessert"), ingrédients, Nutri-Score PENDING,
            //    lignes avec et sans boundingBox, lien source web
            val fullVisionText = buildMockVisionText(
                listOf(
                    "Dessert" to Rect(10, 10, 150, 35),
                    "Tarte aux pommes" to Rect(10, 45, 300, 80),
                    "Préparation : 15 min" to Rect(10, 95, 240, 120),
                    "Cuisson : 30 min" to Rect(10, 130, 220, 155),
                    "Repos : 10 min" to Rect(10, 165, 220, 190),
                    "4 personnes" to Rect(10, 200, 200, 225),
                    "320 kcal" to Rect(10, 235, 200, 260),
                    "Nutri-Score" to Rect(10, 270, 220, 295),
                    "Facile" to Rect(10, 305, 150, 330),
                    "Bon marché" to Rect(10, 340, 180, 365),
                    "Vin : Cidre brut" to Rect(10, 375, 220, 400),
                    "Source : https://example.org/tarte" to Rect(10, 410, 350, 435),
                    "Ingrédients" to Rect(10, 450, 200, 475),
                    "25 cl de lait" to Rect(10, 485, 220, 510),
                    "10 feuilles de basilic" to null,
                    "Préparation" to Rect(10, 540, 200, 565),
                    "Mélanger et cuire 30 minutes." to Rect(10, 575, 350, 600)
                )
            )
            runBlocking {
                whenever(mockHelper.recognizeVisionText(any())).thenReturn(fullVisionText)
            }
            ShadowToast.reset()
            activity.runOcr()
            awaitCondition {
                !activity.isOcrScanning &&
                    BreadcrumbManager.getBreadcrumbs().any { it.contains(TraceMessages.EditRecipe.OCR_COMPLETED) }
            }

            assertThat(activity.findViewById<EditText>(R.id.et_title).text.toString()).isNotEmpty()
            assertThat(activity.findViewById<AutoCompleteTextView>(R.id.actv_recipe_category).text.toString())
                .isEqualTo("Dessert")

            // 4. applyOcrResult complet : catégorie connue, tous champs remplis, Nutri-Score PENDING -> Toast
            ShadowToast.reset()
            activity.applyOcrResult(
                result = RecipeOcrResult(
                    title = "Tarte Tatin",
                    category = "Dessert",
                    ingredients = "25 cl de lait",
                    instructions = "Caraméliser",
                    wine = "Cidre",
                    source = "https://example.org/tatin",
                    servings = "6",
                    prepTime = "20",
                    cookTime = "40",
                    restingTime = "10",
                    kcalPerServing = "310",
                    difficulty = "Facile",
                    priceRating = "1",
                    nutritionInfo = "310 kcal / part",
                    nutriScore = "PENDING"
                ),
                offTaxonomyNames = listOf("lait")
            )
            assertThat(activity.findViewById<EditText>(R.id.et_title).text.toString()).isEqualTo("Tarte Tatin")
            assertThat(activity.findViewById<AutoCompleteTextView>(R.id.actv_recipe_category).text.toString())
                .isEqualTo("Dessert")
            assertThat(activity.findViewById<TextInputLayout>(R.id.til_source).isEndIconVisible).isTrue()
            assertThat(activity.findViewById<EditText>(R.id.et_nutriscore).text.toString()).isEmpty()
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_nutriscore_pending))

            // 5. applyOcrResult catégorie inconnue + nutriScore "A" + aucun ingrédient + champs nuls
            activity.applyOcrResult(
                result = RecipeOcrResult(
                    title = null,
                    category = "Entrée froide",
                    ingredients = null,
                    nutriScore = "A"
                ),
                offTaxonomyNames = emptyList()
            )
            assertThat(activity.findViewById<AutoCompleteTextView>(R.id.actv_recipe_category).text.toString())
                .isEqualTo("Entrée froide")
            assertThat(activity.findViewById<EditText>(R.id.et_nutriscore).text.toString()).isEqualTo("A")
            assertThat(activity.findViewById<TextView>(R.id.tv_ingredient_stock_legend).visibility)
                .isEqualTo(View.GONE)

            // 6. applyOcrResult catégorie blanche / null + nutriScore null
            activity.applyOcrResult(
                result = RecipeOcrResult(category = "   ", nutriScore = null),
                offTaxonomyNames = emptyList()
            )
            assertThat(activity.findViewById<AutoCompleteTextView>(R.id.actv_recipe_category).text.toString())
                .isEmpty()
            assertThat(activity.findViewById<EditText>(R.id.et_nutriscore).text.toString()).isEmpty()

            activity.applyOcrResult(
                result = RecipeOcrResult(category = null, nutriScore = null),
                offTaxonomyNames = emptyList()
            )
            assertThat(activity.findViewById<AutoCompleteTextView>(R.id.actv_recipe_category).text.toString())
                .isEmpty()
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun refreshIngredientHyperlinks_formatsSpansHandlesClicksDaoFailureAndScanningGuard() {
        val recipe = Recipe(id = 60L, title = "Velouté basilic")
        val recipeIngredients = listOf(
            RecipeIngredient(recipeId = 60L, ingredientName = "lait", quantityRequired = 25.0, unit = "cl"),
            RecipeIngredient(recipeId = 60L, ingredientName = "basilic", quantityRequired = 10.0, unit = "feuilles")
        )
        runBlocking {
            whenever(mockRecipeDao.getRecipeById(60L)).thenReturn(recipe)
            whenever(mockIngredientDao.getAllSync()).thenReturn(
                listOf(Ingredient(id = 1L, name = "Lait", quantity = 1.0, unit = "L"))
            )
        }
        whenever(mockRecipeDao.getIngredientsForRecipe(60L)).thenReturn(MutableLiveData(recipeIngredients))

        val controller = Robolectric.buildActivity(
            EditRecipeActivity::class.java,
            EditRecipeActivity.createIntent(app, recipeId = 60L)
        ).create().start().resume()
        try {
            val activity = controller.get()
            val etIngredients = activity.findViewById<EditText>(R.id.et_ingredients)
            val tvLegend = activity.findViewById<TextView>(R.id.tv_ingredient_stock_legend)

            // L'observer d'updateUI charge les ingrédients et lance refreshIngredientHyperlinks
            awaitCondition {
                tvLegend.visibility == View.VISIBLE &&
                    (etIngredients.text as? Spanned)?.getSpans(
                        0,
                        etIngredients.text.length,
                        ClickableSpan::class.java
                    )?.isNotEmpty() == true
            }

            // 1. Clic sur un ClickableSpan avec currentRecipe != null
            val spans = (etIngredients.text as Spanned).getSpans(
                0,
                etIngredients.text.length,
                ClickableSpan::class.java
            )
            spans.first().onClick(etIngredients)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            (ShadowAlertDialog.getLatestDialog() as? AlertDialog)?.dismiss()

            // 2. Clic sur un ClickableSpan avec currentRecipe == null (onAddCallback == null)
            activity.currentRecipe = null
            spans.last().onClick(etIngredients)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            (ShadowAlertDialog.getLatestDialog() as? AlertDialog)?.dismiss()

            // 3. Garde requireNotScanning=true puis requireNotScanning=false pendant isOcrScanning=true + texte modifié
            activity.isOcrScanning = true
            activity.refreshIngredientHyperlinks(
                text = etIngredients.text.toString(),
                preloadedTaxonomyNames = listOf("lait", "basilic"),
                requireNotScanning = true
            )
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            tvLegend.visibility = View.GONE
            activity.refreshIngredientHyperlinks(
                text = etIngredients.text.toString(),
                preloadedTaxonomyNames = listOf("lait", "basilic"),
                requireNotScanning = false
            )
            awaitCondition { tvLegend.visibility == View.VISIBLE }
            activity.isOcrScanning = false

            activity.refreshIngredientHyperlinks(
                text = "texte obsolete different du champ",
                preloadedTaxonomyNames = listOf("lait"),
                requireNotScanning = false
            )
            Thread.sleep(80)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            // 4. Erreur getAllSync() -> fallback emptyList() sans crash
            runBlocking {
                whenever(mockIngredientDao.getAllSync()).thenThrow(RuntimeException("DB read error"))
            }
            etIngredients.setText("25 cl de lait")
            activity.refreshIngredientHyperlinks(
                text = "25 cl de lait",
                preloadedTaxonomyNames = null,
                requireNotScanning = false
            )
            awaitCondition {
                (etIngredients.text as? Spanned)?.getSpans(
                    0,
                    etIngredients.text.length,
                    ClickableSpan::class.java
                )?.isNotEmpty() == true
            }

            // 5. applyFormattedIngredientsToUi : sans sélection (-1), sélection hors bornes, puis texte vide
            android.text.Selection.removeSelection(etIngredients.text)
            activity.applyFormattedIngredientsToUi("12")
            assertThat(etIngredients.text.toString()).isEqualTo("12")

            etIngredients.setText("1234567890")
            etIngredients.setSelection(0, 10)
            activity.applyFormattedIngredientsToUi("12")
            assertThat(etIngredients.text.toString()).isEqualTo("12")

            activity.applyFormattedIngredientsToUi("")
            assertThat(tvLegend.visibility).isEqualTo(View.GONE)

            // 6. handlePickedImageUri(null) et handlePickedImageUri(uri) + observer ignoré pendant isOcrScanning=true
            activity.handlePickedImageUri(null)
            activity.isOcrScanning = true
            val scanRecipe = Recipe(id = 61L, title = "Recette en scan")
            whenever(mockRecipeDao.getIngredientsForRecipe(61L)).thenReturn(MutableLiveData(recipeIngredients))
            activity.updateUI(scanRecipe)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(etIngredients.text.toString()).isEmpty()
            activity.isOcrScanning = false
            activity.handlePickedImageUri(Uri.parse("file:///nonexistent_recipe_b7.jpg"))
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun saveRecipe_coversBitmapSaveUpdateFallbackOnImageErrorAndDbFailure() {
        val existingRecipe = Recipe(id = 70L, title = "Gratin")
        runBlocking {
            whenever(mockRecipeDao.getRecipeById(70L)).thenReturn(existingRecipe)
        }

        // 1. Mode édition + newBitmap != null + tous les champs optionnels -> updateRecipe + URI interne
        val editController = Robolectric.buildActivity(
            EditRecipeActivity::class.java,
            EditRecipeActivity.createIntent(app, recipeId = 70L)
        ).create().start().resume()
        try {
            val activity = editController.get()
            awaitCondition { activity.currentRecipe?.id == 70L }
            activity.newBitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
            activity.findViewById<EditText>(R.id.et_title).setText("Gratin dauphinois")
            activity.findViewById<AutoCompleteTextView>(R.id.actv_difficulty).setText("Facile", false)
            activity.findViewById<EditText>(R.id.et_nutrition_info).setText("350 kcal / 100g")
            activity.findViewById<EditText>(R.id.et_nutriscore).setText("C")
            activity.findViewById<EditText>(R.id.et_resting_time).setText("20")
            activity.findViewById<EditText>(R.id.et_kcal).setText("400")

            activity.findViewById<Button>(R.id.btn_save).performClick()
            awaitCondition { activity.isFinishing }

            assertThat(updatedRecipes).hasSize(1)
            assertThat(updatedRecipes.single().imageUri).startsWith("file://")
            assertThat(updatedRecipes.single().difficulty).isEqualTo("Facile")
            assertThat(updatedRecipes.single().nutritionInfo).isEqualTo("350 kcal / 100g")
            assertThat(updatedRecipes.single().nutriScore).isEqualTo("C")
        } finally {
            editController.destroy()
        }

        // 2. Échec sauvegarde bitmap (recipe_images bloqué par un fichier) -> fallback lastImageUri
        val imagesEntry = File(app.filesDir, "recipe_images")
        if (imagesEntry.exists()) imagesEntry.deleteRecursively()
        imagesEntry.writeText("blocker")

        val fallbackController = Robolectric.buildActivity(EditRecipeActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = fallbackController.get()
            activity.newBitmap = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888)
            activity.lastImageUri = Uri.parse("https://example.org/fallback.jpg")
            activity.findViewById<EditText>(R.id.et_title).setText("Soupe fallback")

            activity.findViewById<Button>(R.id.btn_save).performClick()
            awaitCondition { activity.isFinishing }

            assertThat(insertedRecipes.last().imageUri).isEqualTo("https://example.org/fallback.jpg")
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditRecipe.IMAGE_SAVE_FAILED)
        } finally {
            fallbackController.destroy()
            imagesEntry.delete()
        }

        // 3. Échec persistance -> Toast d'erreur + réactivation btn_save + pas de finish()
        val errorController = Robolectric.buildActivity(EditRecipeActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = errorController.get()
            ShadowToast.reset()
            activity.findViewById<EditText>(R.id.et_title).setText("Recette échec")
            val saveButton = activity.findViewById<Button>(R.id.btn_save)
            activity.saveRecipe { _, _, _ -> throw RuntimeException("Disk full") }

            awaitCondition {
                saveButton.isEnabled &&
                    ShadowToast.getTextOfLatestToast() == activity.getString(R.string.toast_recipe_save_failed)
            }
            assertThat(activity.isFinishing).isFalse()
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditRecipe.SAVE_FAILED)
        } finally {
            errorController.destroy()
        }

        // 4. Chemin synchrone Unconfined : couvre les fast-paths withContext de updateUI, runOcr, refreshIngredientHyperlinks et saveRecipe
        EditRecipeActivity.ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        EditRecipeActivity.defaultDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        EditRecipeActivity.mainDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        val syncController = Robolectric.buildActivity(EditRecipeActivity::class.java)
            .create().start().resume()
        try {
            val activity = syncController.get()
            val mockHelper = mock(TextRecognitionHelper::class.java)
            runBlocking { whenever(mockHelper.recognizeVisionText(any())).thenReturn(null) }
            activity.textRecognitionHelper = mockHelper
            activity.newBitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            activity.runOcr()

            activity.updateUI(Recipe(id = 71L, title = "Sync", imageUri = "https://example.org/sync.jpg"))
            activity.findViewById<EditText>(R.id.et_ingredients).setText("25 cl de lait")
            activity.refreshIngredientHyperlinks("25 cl de lait", preloadedTaxonomyNames = listOf("lait"))

            activity.findViewById<EditText>(R.id.et_title).setText("Recette sync")
            activity.saveRecipe()
            assertThat(activity.isFinishing).isTrue()
        } finally {
            syncController.destroy()
        }
    }

    @Test
    fun photoHandlersButtonsDropdownBrowserFallbacksAndSparseUi_coverRemainingBranches() {
        // 1. Mode édition avec recipeId introuvable (null) + locationId inconnu (777L)
        runBlocking {
            whenever(mockRecipeDao.getRecipeById(999L)).thenReturn(null)
        }
        val controller = Robolectric.buildActivity(
            EditRecipeActivity::class.java,
            EditRecipeActivity.createIntent(app, recipeId = 999L, locationId = 777L)
        ).create().start().resume()
        val tempImageFile = File(app.cacheDir, "edit_recipe_test_photo.jpg")
        try {
            val activity = controller.get()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            // Sélection d'une catégorie via dropdown onItemClickListener
            val categoryView = activity.findViewById<AutoCompleteTextView>(R.id.actv_recipe_category)
            categoryView.onItemClickListener?.onItemClick(null, null, 1, 1L)

            // Fallback openWebUrlInBrowser : Chrome absent -> navigateur générique
            val launchedIntents = mutableListOf<Intent>()
            activity.openWebUrlInBrowser("https://example.org/fallback") { intent ->
                if (intent.`package` == "com.android.chrome") {
                    throw ActivityNotFoundException("No Chrome")
                }
                launchedIntents.add(intent)
            }
            assertThat(launchedIntents).hasSize(1)
            assertThat(launchedIntents.single().`package`).isNull()

            // Fallback openWebUrlInBrowser : aucun navigateur -> Toast + trace
            ShadowToast.reset()
            activity.openWebUrlInBrowser("https://example.org/none") {
                throw ActivityNotFoundException("No browser")
            }
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_cannot_open_web_browser))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditRecipe.WEB_BROWSER_UNAVAILABLE)

            // TextWatcher sur et_source + clic endIcon + remise à vide
            val etSource = activity.findViewById<EditText>(R.id.et_source)
            val tilSource = activity.findViewById<TextInputLayout>(R.id.til_source)
            etSource.setText("Voir https://example.org/click")
            assertThat(tilSource.isEndIconVisible).isTrue()
            tilSource.findViewById<View>(com.google.android.material.R.id.text_input_end_icon)?.performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            etSource.setText("Livre papier")
            assertThat(tilSource.isEndIconVisible).isFalse()

            // Clic photo sans URI -> aucun Intent lancé
            Shadows.shadowOf(activity).clearNextStartedActivities()
            activity.lastImageUri = null
            activity.currentRecipe = null
            activity.findViewById<ImageView>(R.id.iv_recipe).performClick()
            assertThat(Shadows.shadowOf(activity).nextStartedActivity).isNull()

            // Clic photo avec champs vides + currentRecipe renseigné -> fallback sur currentRecipe
            activity.currentRecipe = Recipe(
                id = 88L,
                title = "Titre fallback",
                instructions = "Instructions fallback",
                nutriScore = "A",
                imageUri = "https://example.org/r.jpg"
            )
            activity.findViewById<EditText>(R.id.et_title).setText("")
            activity.findViewById<EditText>(R.id.et_instructions).setText("")
            activity.findViewById<EditText>(R.id.et_nutriscore).setText("")
            activity.findViewById<ImageView>(R.id.iv_recipe).performClick()
            val fullIntentFromRecipe = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(fullIntentFromRecipe.component?.className).isEqualTo(FullScreenImageActivity::class.java.name)

            // Clic photo avec lastImageUri et currentRecipe == null
            activity.currentRecipe = null
            activity.lastImageUri = Uri.parse("https://example.org/only-last.jpg")
            activity.findViewById<ImageView>(R.id.iv_recipe).performClick()
            assertThat(Shadows.shadowOf(activity).nextStartedActivity.component?.className)
                .isEqualTo(FullScreenImageActivity::class.java.name)

            // Bouton "Ajouter aux courses" avec currentRecipe == null puis != null
            activity.findViewById<Button>(R.id.btn_add_missing_to_shopping).performClick()
            activity.currentRecipe = Recipe(id = 88L, title = "Titre fallback")
            activity.findViewById<Button>(R.id.btn_add_missing_to_shopping).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            (ShadowAlertDialog.getLatestDialog() as? AlertDialog)?.dismiss()

            // Bouton suppression confirmé lorsque currentRecipe == null -> pas de crash
            activity.currentRecipe = null
            activity.findViewById<Button>(R.id.btn_delete).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            (ShadowAlertDialog.getLatestDialog() as? AlertDialog)
                ?.getButton(DialogInterface.BUTTON_POSITIVE)
                ?.performClick()
            assertThat(activity.isFinishing).isFalse()

            // Boutons galerie & caméra + handleNewImage avec fichier image réel
            val sampleBitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            FileOutputStream(tempImageFile).use { fos ->
                sampleBitmap.compress(Bitmap.CompressFormat.JPEG, 80, fos)
            }
            val mockHelper = mock(TextRecognitionHelper::class.java)
            runBlocking { whenever(mockHelper.recognizeVisionText(any())).thenReturn(null) }
            activity.textRecognitionHelper = mockHelper
            activity.handleNewImage(Uri.fromFile(tempImageFile))
            awaitCondition { !activity.isOcrScanning }
            assertThat(activity.findViewById<ImageView>(R.id.iv_recipe).visibility).isEqualTo(View.VISIBLE)

            activity.findViewById<Button>(R.id.btn_pick_file).performClick()
            activity.findViewById<Button>(R.id.btn_take_picture).performClick()

            // updateUI sur recette minimale (tous champs optionnels null) puis complète (tous champs non nuls)
            activity.updateUI(Recipe(id = 12L, title = "Recette minimale"))
            assertThat(activity.findViewById<EditText>(R.id.et_prep_time).text.toString()).isEmpty()
            assertThat(activity.findViewById<EditText>(R.id.et_wine).text.toString()).isEmpty()

            activity.updateUI(
                Recipe(
                    id = 13L,
                    title = "Recette complète",
                    instructions = "Étapes",
                    preparationTimeMinutes = 15,
                    cookingTimeMinutes = 30,
                    restingTimeMinutes = 20,
                    servings = 6,
                    kcalPerServing = 420,
                    difficulty = "Moyen",
                    priceRating = "2",
                    wineRecommendation = "Chablis",
                    source = "https://example.org/complete",
                    nutritionInfo = "420 kcal / part",
                    nutriScore = "B"
                )
            )
            assertThat(activity.findViewById<EditText>(R.id.et_resting_time).text.toString()).isEqualTo("20")
            assertThat(activity.findViewById<EditText>(R.id.et_wine).text.toString()).isEqualTo("Chablis")
            assertThat(activity.findViewById<EditText>(R.id.et_nutrition_info).text.toString())
                .isEqualTo("420 kcal / part")

            // onReturnFromIngredientEditor : texte vide puis non vide
            val etIngredients = activity.findViewById<EditText>(R.id.et_ingredients)
            etIngredients.setText("   ")
            activity.onReturnFromIngredientEditor()
            etIngredients.setText("25 cl de lait")
            activity.onReturnFromIngredientEditor()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            // applyFormattedIngredientsToUi avec sélection curseur dépassant la nouvelle longueur
            etIngredients.setText("200 g de farine complète bio")
            etIngredients.setSelection(10, 20)
            activity.applyFormattedIngredientsToUi("sel")
            assertThat(etIngredients.text.toString()).isEqualTo("sel")

            etIngredients.setText("200 g de farine complète bio")
            etIngredients.setSelection(1, 15)
            activity.applyFormattedIngredientsToUi("sucre")
            assertThat(etIngredients.text.toString()).isEqualTo("sucre")
        } finally {
            tempImageFile.delete()
            controller.destroy()
        }
    }

    private fun buildMockVisionText(linesSpec: List<Pair<String, Rect?>>): Text {
        val mockLines = linesSpec.map { (text, box) ->
            mock(Text.Line::class.java).also { line ->
                whenever(line.text).thenReturn(text)
                whenever(line.boundingBox).thenReturn(box)
            }
        }
        val mockBlock = mock(Text.TextBlock::class.java).also { block ->
            whenever(block.lines).thenReturn(mockLines)
        }
        return mock(Text::class.java).also { visionText ->
            whenever(visionText.textBlocks).thenReturn(listOf(mockBlock))
            whenever(visionText.text).thenReturn(linesSpec.joinToString("\n") { it.first })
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
