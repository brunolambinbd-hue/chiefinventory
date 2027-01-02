package com.chefinventory.app.ui.actvity

import android.app.Activity
import android.app.DatePickerDialog
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import android.view.MenuItem
import android.view.View
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.textfield.TextInputLayout
import java.io.File
import java.io.FileOutputStream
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
        EditIngredientActivity.resetTestHooks()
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

    @Test
    fun onCreate_prefillsCatalogExtrasAndNonCatalogExtrasAndHandlesMissingIngredient() {
        // 1. Mode création avec extras catalogue complets (via createCatalogIntent)
        val catalogIntent = EditIngredientActivity.createCatalogIntent(
            context = app,
            name = "Lait entier",
            quantity = 6.0,
            unit = "L",
            minThreshold = 2.0,
            packSize = 6.0,
            supplementalInfo = "Lactel • 1 L",
            isOrganic = true,
            imageUri = "https://example.org/lait.jpg",
            barcode = "3596200056116"
        )
        val catalogController = Robolectric.buildActivity(EditIngredientActivity::class.java, catalogIntent)
            .create()
            .start()
            .resume()
        try {
            val activity = catalogController.get()
            assertThat(activity.findViewById<EditText>(R.id.et_name).text.toString()).isEqualTo("Lait entier")
            assertThat(activity.findViewById<EditText>(R.id.et_quantity).text.toString()).isEqualTo("6")
            assertThat(activity.findViewById<EditText>(R.id.et_unit).text.toString()).isEqualTo("L")
            assertThat(activity.findViewById<EditText>(R.id.et_min_threshold).text.toString()).isEqualTo("2")
            assertThat(activity.findViewById<EditText>(R.id.et_pack_size).text.toString()).isEqualTo("6")
            assertThat(activity.findViewById<EditText>(R.id.et_supplemental_info).text.toString())
                .isEqualTo("Lactel • 1 L")
            assertThat(activity.findViewById<EditText>(R.id.et_description).text.toString())
                .contains("3596200056116")
            assertThat(activity.findViewById<CheckBox>(R.id.cb_is_organic).isChecked).isTrue()
            assertThat(activity.findViewById<ImageView>(R.id.iv_ingredient).visibility).isEqualTo(View.VISIBLE)
        } finally {
            catalogController.destroy()
        }

        // 2. Mode création SANS EXTRA_NAME mais avec EXTRA_PREFILLED_NAME, EXTRA_QTY > 0, EXTRA_UNIT
        val prefillIntent = Intent(app, EditIngredientActivity::class.java).apply {
            putExtra(EditIngredientActivity.EXTRA_PREFILLED_NAME, "Tomates")
            putExtra(EditIngredientActivity.EXTRA_QTY, 500.0)
            putExtra(EditIngredientActivity.EXTRA_UNIT, "g")
        }
        val prefillController = Robolectric.buildActivity(EditIngredientActivity::class.java, prefillIntent)
            .create()
            .start()
            .resume()
        try {
            val activity = prefillController.get()
            assertThat(activity.findViewById<EditText>(R.id.et_name).text.toString()).isEqualTo("Tomates")
            assertThat(activity.findViewById<EditText>(R.id.et_quantity).text.toString()).isEqualTo("500")
            assertThat(activity.findViewById<EditText>(R.id.et_unit).text.toString()).isEqualTo("g")
        } finally {
            prefillController.destroy()
        }

        // 3. Mode édition avec ID introuvable -> viewModel.ingredient émet null
        runBlocking {
            whenever(mockIngredientDao.getById(999L)).thenReturn(null)
        }
        val missingController = Robolectric.buildActivity(
            EditIngredientActivity::class.java,
            EditIngredientActivity.createIntent(app, ingredientId = 999L)
        ).create().start().resume()
        try {
            val activity = missingController.get()
            Thread.sleep(60)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(activity.currentIngredient).isNull()
        } finally {
            missingController.destroy()
        }
    }

    @Test
    fun dropdownsDatePickerScannerPackagingAndCaptureHandlers_coverRemainingUiFlows() {
        val knownProductWithImage = OpenFoodFactsProduct(
            barcode = "5410000000099",
            productName = "Crème fraîche",
            brand = "Président",
            quantityStr = "20 cl",
            imageUrl = "https://example.org/creme.jpg",
            isOrganic = false
        )
        runBlocking {
            whenever(mockOffDao.getProductByBarcode("5410000000099")).thenReturn(knownProductWithImage)
            whenever(mockOffDao.getProductByBarcode("2720150")).thenReturn(
                knownProductWithImage.copy(barcode = "2720150", productName = "Poulet vrac")
            )
            whenever(mockOffDao.getProductByBarcode("0000000000000")).thenReturn(
                OpenFoodFactsProduct(barcode = "0000000000000")
            )
        }

        val controller = Robolectric.buildActivity(EditIngredientActivity::class.java)
            .create()
            .start()
            .resume()
        val tempPhoto = File(app.cacheDir, "edit_ingredient_capture_test.jpg")
        try {
            val activity = controller.get()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            // 1. Dropdown emplacement : clic sur item valide + fallback position
            val locationView = activity.findViewById<AutoCompleteTextView>(R.id.actv_ingredient_location)
            locationView.onItemClickListener?.onItemClick(
                mock(android.widget.AdapterView::class.java).also {
                    whenever(it.getItemAtPosition(1)).thenReturn("Placard")
                },
                null,
                1,
                1L
            )
            locationView.onItemClickListener?.onItemClick(
                mock(android.widget.AdapterView::class.java).also {
                    whenever(it.getItemAtPosition(0)).thenReturn("Inconnu")
                },
                null,
                0,
                0L
            )

            // 2. Dropdown politique de stock : PERMANENT (0), ON_DEMAND (1), GARDEN (2)
            val stockPolicyView = activity.findViewById<AutoCompleteTextView>(R.id.actv_stock_policy)
            val tilThreshold = activity.findViewById<TextInputLayout>(R.id.til_min_threshold)
            val tilExpiration = activity.findViewById<TextInputLayout>(R.id.til_expiration_date)
            val cbToBuy = activity.findViewById<CheckBox>(R.id.cb_to_buy)

            stockPolicyView.onItemClickListener?.onItemClick(null, null, 0, 0L)
            assertThat(tilThreshold.visibility).isEqualTo(View.VISIBLE)
            assertThat(cbToBuy.visibility).isEqualTo(View.GONE)

            stockPolicyView.onItemClickListener?.onItemClick(null, null, 1, 1L)
            assertThat(tilThreshold.visibility).isEqualTo(View.GONE)
            assertThat(tilExpiration.hint.toString())
                .isEqualTo(activity.getString(R.string.edit_ingredient_expiration_hint_dlc))

            stockPolicyView.onItemClickListener?.onItemClick(null, null, 2, 2L)
            assertThat(tilExpiration.hint.toString())
                .isEqualTo(activity.getString(R.string.edit_ingredient_expiration_hint_frozen))

            // 3. DatePickerDialog : ouverture en politique GARDEN (maxDate défini) + validation date
            val etExpiration = activity.findViewById<EditText>(R.id.et_expiration_date)
            etExpiration.performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val dateDialog = ShadowAlertDialog.getLatestDialog() as DatePickerDialog
            dateDialog.updateDate(2025, 4, 10)
            dateDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(activity.selectedExpirationDate).isNotNull()
            assertThat(etExpiration.text.toString()).isNotEmpty()

            // Réouverture avec selectedExpirationDate != null
            etExpiration.performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            (ShadowAlertDialog.getLatestDialog() as? DatePickerDialog)?.dismiss()

            // 4. launchBarcodeScanner succès + exception
            val launchedScannerIntents = mutableListOf<Intent>()
            activity.launchBarcodeScanner { launchedScannerIntents.add(it) }
            assertThat(launchedScannerIntents).hasSize(1)

            ShadowToast.reset()
            activity.launchBarcodeScanner { throw IllegalStateException("Camera unavailable") }
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditIngredient.BARCODE_SCANNER_LAUNCH_FAILED)
            assertThat(ShadowToast.getTextOfLatestToast()).contains("Camera unavailable")

            // Exception sans message (e.message == null)
            ShadowToast.reset()
            activity.launchBarcodeScanner { throw IllegalStateException() }
            assertThat(ShadowToast.getTextOfLatestToast()).isNotNull()

            // 5. handleBarcodeScannerResult : CANCELED, OK null, OK blanc, OK valide
            activity.handleBarcodeScannerResult(Activity.RESULT_CANCELED, null)
            activity.handleBarcodeScannerResult(Activity.RESULT_OK, null)
            activity.handleBarcodeScannerResult(
                Activity.RESULT_OK,
                Intent().putExtra(BarcodeScannerActivity.EXTRA_SCANNED_BARCODE, "   ")
            )
            activity.handleBarcodeScannerResult(
                Activity.RESULT_OK,
                Intent().putExtra(BarcodeScannerActivity.EXTRA_SCANNED_BARCODE, "5410000000099")
            )
            awaitCondition { activity.findViewById<EditText>(R.id.et_name).text.toString() == "Crème fraîche" }
            assertThat(activity.findViewById<ImageView>(R.id.iv_ingredient).visibility).isEqualTo(View.VISIBLE)

            // 6. Lookup produit OFF vide (buildBarcodePrefill == null) + lookup vrac connu avec poids scanné
            activity.lookupBarcodeAndPrefill("   ")
            activity.lookupBarcodeAndPrefill("0000000000000")
            awaitCondition { activity.pendingUnknownBarcode == "0000000000000" }

            activity.findViewById<EditText>(R.id.et_name).setText("")
            activity.findViewById<EditText>(R.id.et_quantity).setText("")
            activity.findViewById<EditText>(R.id.et_unit).setText("")
            activity.lookupBarcodeAndPrefill("2720150004506")
            awaitCondition { activity.findViewById<EditText>(R.id.et_name).text.toString() == "Poulet vrac" }

            // 7. openPackagingSearchDialog + onPackagingProductSelected (succès + erreur cache local ignorée)
            activity.findViewById<Button>(R.id.btn_search_packaging).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            (ShadowAlertDialog.getLatestDialog() as? AlertDialog)?.dismiss()

            val offRepo = OpenFoodFactsRepository(mockOffDao)
            runBlocking {
                whenever(mockOffDao.insertProduct(any())).thenThrow(RuntimeException("Cache error"))
            }
            activity.findViewById<EditText>(R.id.et_name).setText("")
            activity.onPackagingProductSelected(knownProductWithImage, offRepo)
            awaitCondition { activity.findViewById<EditText>(R.id.et_name).text.toString() == "Crème fraîche" }

            // 8. Dialogue code-barres : bouton neutre Caméra + saisie valide
            activity.findViewById<Button>(R.id.btn_scan_barcode).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val scanDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            scanDialog.getButton(DialogInterface.BUTTON_NEUTRAL).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            // 9. handleCapturedImageUri (null + fichier réel) + runOcr avec champs déjà remplis & texte vide
            activity.handleCapturedImageUri(null)
            val sampleBitmap = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
            FileOutputStream(tempPhoto).use { fos ->
                sampleBitmap.compress(Bitmap.CompressFormat.JPEG, 80, fos)
            }
            val ocrMock = mock(TextRecognitionHelper::class.java)
            runBlocking { whenever(ocrMock.recognizeText(any())).thenReturn("   ") }
            activity.textRecognitionHelper = ocrMock
            activity.handleCapturedImageUri(Uri.fromFile(tempPhoto))
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            // 10. Clics boutons restants (stepper sur vide, remove photo, openFullScreen sans photo, takePicture)
            activity.findViewById<EditText>(R.id.et_quantity).setText("")
            activity.findViewById<ImageButton>(R.id.btnEditIncrement).performClick()
            activity.findViewById<EditText>(R.id.et_quantity).setText("")
            activity.findViewById<ImageButton>(R.id.btnEditDecrement).performClick()
            activity.findViewById<Button>(R.id.btn_remove_photo).performClick()
            Shadows.shadowOf(activity).clearNextStartedActivities()
            activity.findViewById<ImageView>(R.id.iv_ingredient).performClick()
            assertThat(Shadows.shadowOf(activity).nextStartedActivity).isNull()
            activity.findViewById<Button>(R.id.btn_take_picture).performClick()

            // 11. updateUI complet (photo, date, GARDEN, threshold/pack) et minimal (champs null)
            activity.updateUI(
                Ingredient(
                    id = 5L,
                    name = "Haricots",
                    quantity = 0.0,
                    unit = "kg",
                    minThreshold = 1.0,
                    packSize = 2.0,
                    stockPolicy = StockPolicy.GARDEN,
                    toBuy = true,
                    expirationDate = EditIngredientActivity.toStartOfDayMillis(2025, 8, 1),
                    imageUri = "https://example.org/haricots.jpg"
                )
            )
            assertThat(activity.findViewById<ImageView>(R.id.iv_ingredient).visibility).isEqualTo(View.VISIBLE)
            activity.updateUI(Ingredient(id = 6L, name = "Sel", quantity = null, unit = null, packSize = 0.0))
            assertThat(activity.findViewById<EditText>(R.id.et_quantity).text.toString()).isEmpty()

            // 12. Sauvegarde en politique ON_DEMAND + échec apprentissage code-barres (BARCODE_LEARN_FAILED)
            activity.currentIngredient = Ingredient(id = 6L, name = "Sel", stockPolicy = StockPolicy.ON_DEMAND)
            activity.selectedStockPolicy = StockPolicy.ON_DEMAND
            activity.pendingUnknownBarcode = "5407007650477"
            activity.findViewById<EditText>(R.id.et_name).setText("Sel marin")
            activity.findViewById<Button>(R.id.btn_save).performClick()
            awaitCondition { activity.isFinishing }
            assertThat(updatedIngredients).hasSize(1)
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.EditIngredient.BARCODE_LEARN_FAILED)
        } finally {
            tempPhoto.delete()
            controller.destroy()
        }
    }

    @Test
    fun branchEdgeCases_ocrPrefilledFieldsBarcodeDialogValidEntryAndExistingPhotoFallback() {
        val existingWithPhoto = Ingredient(
            id = 55L,
            name = "Huile d'olive",
            quantity = 2.0,
            unit = "L",
            stockPolicy = StockPolicy.PERMANENT,
            imageUri = "https://example.org/huile.jpg",
            ocrText = "ancien ocr"
        )
        runBlocking {
            whenever(mockIngredientDao.getById(55L)).thenReturn(existingWithPhoto)
            whenever(mockOffDao.getProductByBarcode("3596200056116")).thenReturn(
                OpenFoodFactsProduct(
                    barcode = "3596200056116",
                    productName = "Huile vierge",
                    brand = "Puget",
                    quantityStr = "1 L"
                )
            )
        }

        // 1. Mode édition avec photo déjà présente + EXTRA_IMAGE_URI (ne remplace pas la photo) + EXTRA_QTY = 0
        val editIntent = Intent(app, EditIngredientActivity::class.java).apply {
            putExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, 55L)
            putExtra(EditIngredientActivity.EXTRA_IMAGE_URI, "https://example.org/other.jpg")
            putExtra(EditIngredientActivity.EXTRA_QTY, 0.0)
        }
        val controller = Robolectric.buildActivity(EditIngredientActivity::class.java, editIntent)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            awaitCondition { activity.currentIngredient?.id == 55L }

            // openFullScreenPhoto utilise currentIngredient.imageUri (viewModel.imageUri est null) + packSize vide
            activity.findViewById<EditText>(R.id.et_pack_size).setText("")
            activity.openFullScreenPhoto()
            val fullIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(fullIntent.getStringExtra(FullScreenImageActivity.EXTRA_IMAGE_URI))
                .isEqualTo("https://example.org/huile.jpg")

            // 2. runOcr lorsque tous les champs sont déjà remplis (ne les écrase pas)
            val bitmap = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
            val ocrMock = mock(TextRecognitionHelper::class.java)
            runBlocking {
                whenever(ocrMock.recognizeText(bitmap)).thenReturn("250 g de beurre (demi-sel)")
            }
            activity.textRecognitionHelper = ocrMock
            activity.findViewById<EditText>(R.id.et_supplemental_info).setText("Origine Espagne")
            ShadowToast.reset()
            activity.runOcr(bitmap)
            awaitCondition { ShadowToast.getTextOfLatestToast() == activity.getString(R.string.toast_ingredient_detected) }
            assertThat(activity.findViewById<EditText>(R.id.et_name).text.toString()).isEqualTo("Huile d'olive")

            // runOcr sur champs vides avec texte sans quantité ni unité (branches quantity==null / unit==null)
            activity.findViewById<EditText>(R.id.et_name).setText("")
            activity.findViewById<EditText>(R.id.et_quantity).setText("")
            activity.findViewById<EditText>(R.id.et_unit).setText("")
            activity.findViewById<EditText>(R.id.et_supplemental_info).setText("")
            runBlocking {
                whenever(ocrMock.recognizeText(bitmap)).thenReturn("Beurre doux")
            }
            ShadowToast.reset()
            activity.runOcr(bitmap)
            awaitCondition { ShadowToast.getTextOfLatestToast() == activity.getString(R.string.toast_ingredient_detected) }
            assertThat(activity.findViewById<EditText>(R.id.et_name).text.toString()).isEqualTo("Beurre doux")

            // 3. Dialogue code-barres avec saisie valide -> lance lookupBarcodeAndPrefill
            activity.findViewById<EditText>(R.id.et_name).setText("")
            activity.showBarcodeInputOrScanDialog()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val dialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            val input = findFirstEditText(dialog.window!!.decorView)!!
            input.setText("3596200056116")
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            awaitCondition { activity.findViewById<EditText>(R.id.et_name).text.toString() == "Huile vierge" }

            // 4. Sauvegarde PERMANENT avec packSize vide (fallback 1.0)
            activity.findViewById<EditText>(R.id.et_pack_size).setText("")
            activity.findViewById<Button>(R.id.btn_save).performClick()
            awaitCondition { activity.isFinishing }
            assertThat(updatedIngredients.last().packSize).isEqualTo(1.0)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun remainingBranches_zeroExtrasInvalidCaptureUnknownBulkAndDeleteGuard() {
        val originalBaseUrlProvider = com.chefinventory.app.network.OpenFoodFactsApiClient.baseUrlProvider
        com.chefinventory.app.network.OpenFoodFactsApiClient.baseUrlProvider = { "http://127.0.0.1:1" }
        try {
            // 1. Mode création catalogue avec threshold == 0.0 et locationId absent de pathById
            val catalogZeroIntent = Intent(app, EditIngredientActivity::class.java).apply {
                putExtra(EditIngredientActivity.EXTRA_NAME, "Poivre")
                putExtra(EditIngredientActivity.EXTRA_THRESHOLD, 0.0)
                putExtra(EditIngredientActivity.EXTRA_LOCATION_ID, 999L)
            }
            val c1 = Robolectric.buildActivity(EditIngredientActivity::class.java, catalogZeroIntent)
                .create().start().resume()
            try {
                val act1 = c1.get()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                assertThat(act1.findViewById<EditText>(R.id.et_min_threshold).text.toString()).isEmpty()
            } finally {
                c1.destroy()
            }

            // 2. Mode création sans EXTRA_NAME avec EXTRA_QTY == 0.0
            val zeroQtyIntent = Intent(app, EditIngredientActivity::class.java).apply {
                putExtra(EditIngredientActivity.EXTRA_QTY, 0.0)
            }
            val c2 = Robolectric.buildActivity(EditIngredientActivity::class.java, zeroQtyIntent)
                .create().start().resume()
            try {
                val activity = c2.get()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                assertThat(activity.findViewById<EditText>(R.id.et_quantity).text.toString()).isEmpty()

                // Dropdown location avec item null et position hors bornes (L227 / L229)
                val locView = activity.findViewById<AutoCompleteTextView>(R.id.actv_ingredient_location)
                locView.onItemClickListener?.onItemClick(
                    mock(android.widget.AdapterView::class.java).also {
                        whenever(it.getItemAtPosition(99)).thenReturn(null)
                    },
                    null,
                    99,
                    99L
                )

                // URI content non enregistré -> BitmapUtils.getBitmapFromUri retourne null (L251)
                activity.handleCapturedImageUri(Uri.parse("content://com.chefinventory.test/unregistered_missing_photo"))
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                // Code-barres vrac GS1 inconnu avec poids 350g -> applique poids sur champ quantité vide
                ShadowToast.reset()
                activity.lookupBarcodeAndPrefill("2720150003505")
                awaitCondition { ShadowToast.getTextOfLatestToast() != null }
                assertThat(activity.findViewById<EditText>(R.id.et_quantity).text.toString()).isEqualTo("350")
                assertThat(activity.findViewById<EditText>(R.id.et_unit).text.toString()).isEqualTo("g")

                // Suppression lorsque currentIngredient == null (garde défensive)
                activity.currentIngredient = null
                activity.findViewById<Button>(R.id.btn_delete).performClick()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                val delDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
                delDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                assertThat(activity.isFinishing).isFalse()

                // Sauvegarde avec pendingUnknownBarcode invalide ("---") -> buildLocalBarcodeProduct == null
                activity.findViewById<EditText>(R.id.et_name).setText("Cannelle")
                activity.pendingUnknownBarcode = "---"
                activity.findViewById<Button>(R.id.btn_save).performClick()
                awaitCondition { activity.isFinishing }
            } finally {
                c2.destroy()
            }

            // 3. Couverture des branches UI résiduelles : RESULT_OK sans extra, DatePicker GARDEN,
            //    openFullScreenPhoto sur nouvel ingrédient, runOcr avec supplementalInfo non vide,
            //    updateUI avec supplementalInfo/description non nuls, handleCapturedImageUri décodable,
            //    et sauvegarde PERMANENT avec packSize valide
            val c3 = Robolectric.buildActivity(
                EditIngredientActivity::class.java,
                EditIngredientActivity.createCatalogIntent(
                    context = app,
                    name = "Basilic",
                    quantity = 1.0,
                    packSize = 6.0,
                    imageUri = "https://example.org/basilic.jpg",
                    stockPolicy = StockPolicy.PERMANENT
                )
            ).create().start().resume()
            try {
                val act3 = c3.get()
                Shadows.shadowOf(Looper.getMainLooper()).idle()

                // RESULT_OK avec Intent vide (extra null)
                act3.handleBarcodeScannerResult(android.app.Activity.RESULT_OK, Intent())

                // openFullScreenPhoto avec currentIngredient == null (nouvel ingrédient avec photo)
                act3.openFullScreenPhoto()
                assertThat(Shadows.shadowOf(act3).nextStartedActivity?.component?.className)
                    .isEqualTo(FullScreenImageActivity::class.java.name)

                // openFullScreenPhoto quand viewModel.imageUri == null et currentIngredient.imageUri == "   "
                act3.clearCurrentPhoto()
                act3.currentIngredient = Ingredient(id = 88L, name = "Basilic", imageUri = "   ")
                act3.openFullScreenPhoto()
                assertThat(Shadows.shadowOf(act3).nextStartedActivity).isNull()

                // updateUI avec supplementalInfo et description non nuls
                act3.updateUI(
                    Ingredient(
                        id = 88L,
                        name = "Basilic",
                        supplementalInfo = "Bio",
                        description = "Frais du jardin",
                        stockPolicy = StockPolicy.GARDEN
                    )
                )
                assertThat(act3.findViewById<EditText>(R.id.et_supplemental_info).text.toString()).isEqualTo("Bio")
                assertThat(act3.findViewById<EditText>(R.id.et_description).text.toString()).isEqualTo("Frais du jardin")

                // DatePicker en politique GARDEN (maxDate != null) puis PERMANENT (maxDate == null)
                act3.findViewById<EditText>(R.id.et_expiration_date).performClick()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                (ShadowAlertDialog.getLatestDialog() as? android.app.DatePickerDialog)?.dismiss()

                act3.selectedStockPolicy = StockPolicy.PERMANENT
                act3.findViewById<EditText>(R.id.et_expiration_date).performClick()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                (ShadowAlertDialog.getLatestDialog() as? android.app.DatePickerDialog)?.dismiss()

                // handleCapturedImageUri avec flux décodable via ContentResolver -> déclenche runOcr
                val ocrMock = mock(TextRecognitionHelper::class.java)
                runBlocking {
                    whenever(ocrMock.recognizeText(any())).thenReturn("250 g de beurre (demi-sel)")
                }
                act3.textRecognitionHelper = ocrMock
                act3.findViewById<EditText>(R.id.et_name).setText("")
                act3.findViewById<EditText>(R.id.et_quantity).setText("")
                act3.findViewById<EditText>(R.id.et_unit).setText("")
                act3.findViewById<EditText>(R.id.et_supplemental_info).setText("")
                val pngBytes = java.io.ByteArrayOutputStream().also { out ->
                    Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
                        .compress(Bitmap.CompressFormat.PNG, 100, out)
                }.toByteArray()
                val contentUri = Uri.parse("content://com.chefinventory.test/captured_b10.png")
                Shadows.shadowOf(act3.contentResolver).registerInputStream(
                    contentUri,
                    java.io.ByteArrayInputStream(pngBytes)
                )
                ShadowToast.reset()
                act3.handleCapturedImageUri(contentUri)
                awaitCondition { ShadowToast.getTextOfLatestToast() == act3.getString(R.string.toast_ingredient_detected) }
                assertThat(act3.findViewById<EditText>(R.id.et_supplemental_info).text.toString()).isNotEmpty()

                // Sauvegarde en politique PERMANENT avec packSize valide ("6")
                act3.currentIngredient = null
                act3.selectedStockPolicy = StockPolicy.PERMANENT
                act3.findViewById<EditText>(R.id.et_name).setText("Basilic bio")
                act3.findViewById<EditText>(R.id.et_pack_size).setText("6")
                act3.findViewById<Button>(R.id.btn_save).performClick()
                awaitCondition { act3.isFinishing }
            } finally {
                c3.destroy()
            }

            // 4. resolveActiveImageUri sans photoRemovedByUser (currentIngredient null / imageUri null / imageUri blank)
            val c4 = Robolectric.buildActivity(EditIngredientActivity::class.java)
                .create().start().resume()
            try {
                val act4 = c4.get()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                act4.currentIngredient = null
                act4.openFullScreenPhoto()
                assertThat(Shadows.shadowOf(act4).nextStartedActivity).isNull()

                act4.currentIngredient = Ingredient(id = 89L, name = "Poivre", imageUri = null)
                act4.openFullScreenPhoto()
                assertThat(Shadows.shadowOf(act4).nextStartedActivity).isNull()

                act4.currentIngredient = Ingredient(id = 89L, name = "Poivre", imageUri = "   ")
                act4.openFullScreenPhoto()
                assertThat(Shadows.shadowOf(act4).nextStartedActivity).isNull()

                // currentIngredient.imageUri non vide alors que viewModel.imageUri est null (L303)
                act4.currentIngredient = Ingredient(id = 89L, name = "Poivre", imageUri = "https://example.org/poivre.jpg")
                act4.openFullScreenPhoto()
                assertThat(Shadows.shadowOf(act4).nextStartedActivity?.getStringExtra(FullScreenImageActivity.EXTRA_IMAGE_URI))
                    .isEqualTo("https://example.org/poivre.jpg")
            } finally {
                c4.destroy()
            }

            // 5. Mode édition sur ingrédient SANS photo ni quantité + EXTRA_IMAGE_URI + EXTRA_QTY > 0
            //    + garde idempotente applyLinkExtrasToExistingIngredientOnce + sauvegarde ocrText préservé
            val existingWithoutPhoto = Ingredient(
                id = 56L,
                name = "Farine T55",
                quantity = 0.0,
                unit = "g",
                stockPolicy = StockPolicy.ON_DEMAND,
                imageUri = null,
                ocrText = "texte ocr existant"
            )
            runBlocking {
                whenever(mockIngredientDao.getById(56L)).thenReturn(existingWithoutPhoto)
            }
            val linkWithoutPhotoIntent = EditIngredientActivity.createBarcodeLinkIntent(
                context = app,
                ingredientId = 56L,
                barcode = "5400141000001",
                supplementalInfo = "Bio • 1 kg",
                isOrganic = true,
                imageUri = "https://example.org/farine_linked.jpg",
                quantity = 350.0
            )
            val c5 = Robolectric.buildActivity(EditIngredientActivity::class.java, linkWithoutPhotoIntent)
                .create().start().resume()
            try {
                val act5 = c5.get()
                awaitCondition { act5.currentIngredient?.id == 56L }
                assertThat(act5.findViewById<ImageView>(R.id.iv_ingredient).visibility).isEqualTo(View.VISIBLE)
                assertThat(act5.findViewById<EditText>(R.id.et_quantity).text.toString()).isEqualTo("350")

                // Second appel -> ignoré par la garde linkExtrasApplied
                act5.applyLinkExtrasToExistingIngredientOnce("9999999999999")
                assertThat(act5.findViewById<EditText>(R.id.et_description).text.toString())
                    .doesNotContain("9999999999999")

                // Sauvegarde sans runOcr -> préserve currentIngredient.ocrText
                act5.findViewById<Button>(R.id.btn_save).performClick()
                awaitCondition { act5.isFinishing }
                assertThat(updatedIngredients.last().ocrText).isEqualTo("texte ocr existant")
            } finally {
                c5.destroy()
            }

            // 6. Mode édition simple sans EXTRA_IMAGE_URI ni EXTRA_QTY (L640 / L648)
            //    + chemin synchrone Unconfined pour onPackagingProductSelected & lookupBarcodeAndPrefill
            val plainEditIntent = EditIngredientActivity.createIntent(app, ingredientId = 56L)
            val c6 = Robolectric.buildActivity(EditIngredientActivity::class.java, plainEditIntent)
                .create().start().resume()
            try {
                val act6 = c6.get()
                awaitCondition { act6.currentIngredient?.id == 56L }
                assertThat(act6.findViewById<EditText>(R.id.et_name).text.toString()).isEqualTo("Farine T55")

                EditIngredientActivity.ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
                EditIngredientActivity.mainDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
                val syncProduct = OpenFoodFactsProduct(
                    barcode = "5410000000077",
                    productName = "Sucre fin",
                    brand = "Tirlemont"
                )
                act6.onPackagingProductSelected(syncProduct, OpenFoodFactsRepository(mockOffDao))
                act6.lookupBarcodeAndPrefill("5410000000077")
            } finally {
                c6.destroy()
            }
        } finally {
            com.chefinventory.app.network.OpenFoodFactsApiClient.baseUrlProvider = originalBaseUrlProvider
        }
    }

    private fun findFirstEditText(root: View): EditText? {
        if (root is EditText) return root
        if (root is android.view.ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findFirstEditText(root.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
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
