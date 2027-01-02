package com.chefinventory.app.ui.actvity

import android.content.DialogInterface
import android.content.Intent
import android.graphics.Bitmap
import android.os.Looper
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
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
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.network.OpenFoodFactsApiClient
import com.chefinventory.app.repository.OpenFoodFactsRepository
import com.chefinventory.app.utils.TextRecognitionHelper
import com.chefinventory.app.utils.TraceMessages
import com.google.common.truth.Truth.assertThat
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
 * Tests UI Robolectric de [EditIngredientActivity] :
 * création avec pré-remplissage / validation nom vide / stepper `+/-` / politiques de stock /
 * sauvegarde + apprentissage code-barres local, édition + fusion link extras + photo plein écran
 * + suppression photo + suppression confirmée, dialogue code-barres & lookup trouvé/introuvable/vrac,
 * OCR détecté & erreur, date d'expiration, toolbar Up et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EditIngredientActivityUiTest {

    private lateinit var app: ChefInventoryApplication
    private lateinit var mockDb: AppDatabase
    private lateinit var mockIngredientDao: IngredientDao
    private lateinit var mockLocationDao: LocationDao
    private lateinit var mockRecipeDao: RecipeDao
    private lateinit var mockOffDao: OpenFoodFactsDao

    private val insertedIngredients = mutableListOf<Ingredient>()
    private val updatedIngredients = mutableListOf<Ingredient>()
    private val deletedIngredients = mutableListOf<Ingredient>()
    private val learnedProducts = mutableListOf<OpenFoodFactsProduct>()

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        ShadowToast.reset()
        ShadowAlertDialog.reset()
        insertedIngredients.clear()
        updatedIngredients.clear()
        deletedIngredients.clear()
        learnedProducts.clear()
        OpenFoodFactsApiClient.baseUrlProvider = { "http://127.0.0.1:1" }

        app = ApplicationProvider.getApplicationContext()
        OpenFoodFactsTaxonomyLoader.saveStoredSeedVersion(
            app,
            OpenFoodFactsTaxonomyLoader.CURRENT_TAXONOMY_SEED_VERSION
        )

        mockDb = mock(AppDatabase::class.java)
        mockIngredientDao = mock(IngredientDao::class.java)
        mockLocationDao = mock(LocationDao::class.java)
        mockRecipeDao = mock(RecipeDao::class.java)
        mockOffDao = mock(OpenFoodFactsDao::class.java)

        whenever(mockDb.ingredientDao()).thenReturn(mockIngredientDao)
        whenever(mockDb.locationDao()).thenReturn(mockLocationDao)
        whenever(mockDb.recipeDao()).thenReturn(mockRecipeDao)
        whenever(mockDb.openFoodFactsDao()).thenReturn(mockOffDao)

        whenever(mockLocationDao.getAllByType(LocationType.INGREDIENT)).thenReturn(
            MutableLiveData(
                listOf(
                    Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT),
                    Location(id = 2L, name = "Placard", parentId = null, type = LocationType.INGREDIENT),
                    Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT)
                )
            )
        )

        runBlocking {
            whenever(mockIngredientDao.insert(any())).thenAnswer { invocation ->
                insertedIngredients.add(invocation.getArgument(0))
                10L
            }
            whenever(mockIngredientDao.update(any())).thenAnswer { invocation ->
                updatedIngredients.add(invocation.getArgument(0))
                Unit
            }
            whenever(mockIngredientDao.delete(any())).thenAnswer { invocation ->
                deletedIngredients.add(invocation.getArgument(0))
                Unit
            }
            whenever(mockOffDao.getTaxonomyCount()).thenReturn(200)
            whenever(mockOffDao.getSynonymsCount()).thenReturn(200)
            whenever(mockOffDao.getCanonicalIdCount()).thenReturn(200)
            whenever(mockOffDao.getAllTaxonomyItems()).thenReturn(emptyList())
            whenever(mockOffDao.getProductByBarcode(any())).thenReturn(null)
            whenever(mockOffDao.insertProduct(any())).thenAnswer { invocation ->
                learnedProducts.add(invocation.getArgument(0))
                Unit
            }
        }

        AppDatabase.setInstanceForTesting(mockDb)
        app.resetRepositories()
    }

    @After
    fun tearDown() {
        OpenFoodFactsApiClient.resetBaseUrlProvider()
        OpenFoodFactsRepository.clearStaticCache()
        Coil.imageLoader(app).shutdown()
        Coil.reset()
        app.resetRepositories()
        AppDatabase.closeInstance()
        BreadcrumbManager.clear()
    }

    @Test
    fun createMode_rejectsBlankNameUsesStepperSavesAndLearnsUnknownBarcode() {
        val intent = Intent(app, EditIngredientActivity::class.java).apply {
            putExtra(EditIngredientActivity.EXTRA_LOCATION_ID, 1L)
            putExtra(EditIngredientActivity.EXTRA_BARCODE, "5407007650477")
            putExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, true)
            putExtra(EditIngredientActivity.EXTRA_STOCK_POLICY, StockPolicy.PERMANENT)
        }
        val controller = Robolectric.buildActivity(EditIngredientActivity::class.java, intent)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo(activity.getString(R.string.edit_ingredient_title_new))

            // 1. Nom vide -> rejeté + Toast + trace
            activity.findViewById<Button>(R.id.btn_save).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_ingredient_name_required))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditIngredient.SAVE_NAME_BLANK)

            // 2. Saisie + stepper +/- (g -> pas de 50)
            activity.findViewById<EditText>(R.id.et_name).setText("Beurre doux")
            activity.findViewById<EditText>(R.id.et_unit).setText("g")
            activity.findViewById<EditText>(R.id.et_quantity).setText("200")
            activity.findViewById<ImageButton>(R.id.btnEditIncrement).performClick()
            assertThat(activity.findViewById<EditText>(R.id.et_quantity).text.toString()).isEqualTo("250")
            activity.findViewById<ImageButton>(R.id.btnEditDecrement).performClick()
            assertThat(activity.findViewById<EditText>(R.id.et_quantity).text.toString()).isEqualTo("200")

            // Date d'expiration + clear
            activity.selectedExpirationDate = EditIngredientActivity.toStartOfDayMillis(2026, 6, 15)
            activity.findViewById<View>(R.id.btn_clear_expiration_date).performClick()
            assertThat(activity.selectedExpirationDate).isNull()

            // 3. Sauvegarde -> insertion BDD + apprentissage local code-barres + finish()
            activity.findViewById<Button>(R.id.btn_save).performClick()
            awaitCondition { activity.isFinishing }

            assertThat(insertedIngredients).hasSize(1)
            assertThat(insertedIngredients.single().name).isEqualTo("Beurre doux")
            assertThat(insertedIngredients.single().quantity).isEqualTo(200.0)
            assertThat(learnedProducts.map { it.barcode }).containsExactly("5407007650477")
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_ingredient_saved))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditIngredient.ingredientSaved(true, StockPolicy.PERMANENT, true))
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun editMode_appliesLinkExtrasOpensFullscreenPhotoClearsPhotoDeletesAndHandlesUp() {
        val existing = Ingredient(
            id = 42L,
            name = "Skyr",
            quantity = 0.0,
            unit = "pot",
            stockPolicy = StockPolicy.ON_DEMAND,
            locationId = 1L
        )
        runBlocking {
            whenever(mockIngredientDao.getById(42L)).thenReturn(existing)
        }

        val intent = Intent(app, EditIngredientActivity::class.java).apply {
            putExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, 42L)
            putExtra(EditIngredientActivity.EXTRA_BARCODE, "5430002484518")
            putExtra(EditIngredientActivity.EXTRA_SUPPLEMENTAL_INFO, "450 g")
            putExtra(EditIngredientActivity.EXTRA_IS_ORGANIC, true)
            putExtra(EditIngredientActivity.EXTRA_IMAGE_URI, "https://example.org/skyr.jpg")
            putExtra(EditIngredientActivity.EXTRA_QTY, 450.0)
        }
        val controller = Robolectric.buildActivity(EditIngredientActivity::class.java, intent)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            awaitCondition { activity.currentIngredient?.id == 42L }

            assertThat(activity.findViewById<EditText>(R.id.et_name).text.toString()).isEqualTo("Skyr")
            assertThat(activity.findViewById<EditText>(R.id.et_supplemental_info).text.toString())
                .contains("450 g")
            assertThat(activity.findViewById<CheckBox>(R.id.cb_is_organic).isChecked).isTrue()
            assertThat(activity.findViewById<EditText>(R.id.et_description).text.toString())
                .contains("5430002484518")

            // Photo plein écran -> FullScreenImageActivity
            activity.openFullScreenPhoto()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val fullIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(fullIntent.component?.className).isEqualTo(FullScreenImageActivity::class.java.name)
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditIngredient.OPENING_FULLSCREEN_PHOTO)

            // Suppression photo
            activity.clearCurrentPhoto()
            assertThat(activity.findViewById<View>(R.id.iv_ingredient).visibility).isEqualTo(View.GONE)
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditIngredient.PHOTO_CLEARED)

            // Suppression ingrédient confirmée -> delete + finish()
            activity.findViewById<Button>(R.id.btn_delete).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val deleteDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            deleteDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            awaitCondition { activity.isFinishing }

            assertThat(deletedIngredients.map { it.id }).containsExactly(42L)
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditIngredient.ingredientDeleted(42L))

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
    fun barcodeLookupDialogAndOcr_coverFoundNotFoundVracAndOcrError() {
        val knownProduct = OpenFoodFactsProduct(
            barcode = "3596200056116",
            productName = "Lait Bio",
            brand = "Lactel",
            quantityStr = "1 L",
            isOrganic = true
        )
        runBlocking {
            whenever(mockOffDao.getProductByBarcode("3596200056116")).thenReturn(knownProduct)
        }

        val controller = Robolectric.buildActivity(EditIngredientActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()

            // 1. Dialogue code-barres : saisie vide -> Toast
            activity.showBarcodeInputOrScanDialog()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val barcodeDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            barcodeDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_please_enter_barcode))

            // 2. Lookup produit connu -> pré-remplit nom + Bio + Toast trouvé
            ShadowToast.reset()
            activity.lookupBarcodeAndPrefill("3596200056116")
            awaitCondition { activity.findViewById<EditText>(R.id.et_name).text.toString() == "Lait Bio" }
            assertThat(activity.findViewById<CheckBox>(R.id.cb_is_organic).isChecked).isTrue()
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditIngredient.barcodeLookupResult(true, 13))

            // 3. Lookup vrac inconnu (2720150006308 = 630 g) -> stocke pendingUnknownBarcode + poids
            ShadowToast.reset()
            activity.findViewById<EditText>(R.id.et_quantity).setText("")
            activity.lookupBarcodeAndPrefill("2720150006308")
            awaitCondition { activity.pendingUnknownBarcode == "2720150" }
            assertThat(activity.findViewById<EditText>(R.id.et_quantity).text.toString()).isEqualTo("630")
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditIngredient.barcodeLookupResult(false, 13))

            // 4. OCR détection réussie puis exception capturée
            ShadowToast.reset()
            activity.findViewById<EditText>(R.id.et_name).setText("")
            activity.findViewById<EditText>(R.id.et_quantity).setText("")
            activity.findViewById<EditText>(R.id.et_unit).setText("")
            val ocrHelper = mock(TextRecognitionHelper::class.java)
            val bitmap = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
            runBlocking {
                whenever(ocrHelper.recognizeText(bitmap)).thenReturn("3596200056116\n250 g de farine")
            }
            activity.textRecognitionHelper = ocrHelper
            activity.runOcr(bitmap)
            awaitCondition { ShadowToast.getTextOfLatestToast() == activity.getString(R.string.toast_ingredient_detected) }
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditIngredient.OCR_DETECTED)

            val failingOcrHelper = mock(TextRecognitionHelper::class.java)
            runBlocking {
                whenever(failingOcrHelper.recognizeText(bitmap)).thenThrow(RuntimeException("ML Kit error"))
            }
            activity.textRecognitionHelper = failingOcrHelper
            activity.runOcr(bitmap)
            awaitCondition {
                BreadcrumbManager.getBreadcrumbs().joinToString("\n")
                    .contains(TraceMessages.EditIngredient.OCR_FAILED)
            }
            runBlocking {
                verify(failingOcrHelper).recognizeText(bitmap)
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
