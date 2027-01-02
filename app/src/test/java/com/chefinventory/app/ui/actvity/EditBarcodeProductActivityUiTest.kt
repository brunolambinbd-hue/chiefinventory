package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.LayoutInflater
import android.widget.Button
import android.widget.ImageButton
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.dao.OpenFoodFactsDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.network.OpenFoodFactsApiClient
import com.chefinventory.app.utils.TraceMessages
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import com.parabd.lib.traceability.utils.BreadcrumbManager
import com.parabd.lib.traceability.utils.LogManager
import com.parabd.lib.traceability.utils.TdoAssertions
import com.parabd.lib.traceability.utils.TraceConstants
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * Tests UI locaux (Robolectric) de [EditBarcodeProductActivity] :
 * localisation FR/EN, `fitsSystemWindows`, pré-remplissage depuis `EXTRA_BARCODE`,
 * validation/sauvegarde (succès et erreur), navigation retour toolbar et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class EditBarcodeProductActivityUiTest {

    private lateinit var context: Context
    private lateinit var mockOffDao: OpenFoodFactsDao

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = false
        OpenFoodFactsApiClient.baseUrlProvider = { "http://127.0.0.1:1" }
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_ChefInventory)

        mockOffDao = mock()
        val mockDb = mock<AppDatabase>()
        whenever(mockDb.openFoodFactsDao()).thenReturn(mockOffDao)
        AppDatabase.setInstanceForTesting(mockDb)
    }

    @After
    fun tearDown() {
        OpenFoodFactsApiClient.resetBaseUrlProvider()
        BreadcrumbManager.clear()
        LogManager.forceLoggable = null
        AppDatabase.closeInstance()
    }

    @Test
    fun layout_frenchAndFitsSystemWindows() {
        val root = LayoutInflater.from(context).inflate(R.layout.activity_edit_barcode_product, null, false)
        assertThat(root.fitsSystemWindows).isTrue()
        assertThat(root.findViewById<MaterialToolbar>(R.id.toolbar).title.toString())
            .isEqualTo("Édition Produit Code-Barres")
        assertThat(root.findViewById<Button>(R.id.btn_save_product).text.toString())
            .contains("Enregistrer")
    }

    @Test
    @Config(qualifiers = "en")
    fun layout_englishLocalizationNotHardcoded() {
        val enContext = ApplicationProvider.getApplicationContext<Context>()
        enContext.setTheme(R.style.Theme_ChefInventory)
        val root = LayoutInflater.from(enContext).inflate(R.layout.activity_edit_barcode_product, null, false)

        assertThat(root.findViewById<MaterialToolbar>(R.id.toolbar).title.toString())
            .isEqualTo("Edit Barcode Product")
        assertThat(root.findViewById<TextInputLayout>(R.id.til_brand).hint.toString())
            .isEqualTo("Brand")
        assertThat(root.findViewById<Button>(R.id.btn_save_product).text.toString())
            .contains("Save Barcode Product")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun createMode_rejectsBlankBarcodeThenSavesValidProductAndFinishes() {
        val controller = Robolectric.buildActivity(
            EditBarcodeProductActivity::class.java,
            EditBarcodeProductActivity.createIntent(context)
        ).create().start().resume()
        val activity = controller.get()

        try {
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.EditBarcodeProduct.screenOpened(hasBarcodeExtra = false)
            )

            // 1. Sauvegarde avec code-barres vide -> Toast d'erreur, activité reste ouverte, [BRANCH_ALT]
            BreadcrumbManager.clear()
            activity.findViewById<Button>(R.id.btn_save_product).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertThat(activity.isFinishing).isFalse()
            assertThat(ShadowToast.getTextOfLatestToast()).contains("obligatoire")
            TdoAssertions.assertBreadcrumbEmitted(TraceConstants.BRANCH_ALT, "Barcode product save rejected")

            // 2. Sauvegarde valide -> insère en base, Toast succès, [EXPECTED], puis finish()
            activity.findViewById<TextInputEditText>(R.id.et_barcode).setText("3596200056116")
            activity.findViewById<TextInputEditText>(R.id.et_product_name).setText("Lait Bio")
            activity.findViewById<TextInputEditText>(R.id.et_brand).setText("Lactel")
            activity.findViewById<TextInputEditText>(R.id.et_quantity).setText("1 L")
            activity.findViewById<TextInputEditText>(R.id.et_nutriscore).setText("b")
            activity.findViewById<TextInputEditText>(R.id.et_image_url).setText("https://example.org/lait.jpg")
            activity.findViewById<TextInputEditText>(R.id.et_ingredients_text).setText("Lait")

            BreadcrumbManager.clear()
            activity.findViewById<Button>(R.id.btn_save_product).performClick()
            awaitCondition { activity.isFinishing }

            runBlocking { verify(mockOffDao).insertProduct(any()) }
            assertThat(ShadowToast.getTextOfLatestToast()).contains("succès")
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.EditBarcodeProduct.SAVE_SUCCEEDED
            )
        } finally {
            controller.destroy()
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun editMode_loadsFullAndSparseProductAndHandlesToolbarBackNavigation() {
        val fullProduct = OpenFoodFactsProduct(
            barcode = "5407007650477",
            productName = "Beurre doux",
            brand = "Ferme",
            quantityStr = "250 g",
            nutriScore = "D",
            imageUrl = "https://example.org/beurre.jpg",
            ingredientsText = "Crème pasteurisée"
        )
        runBlocking {
            whenever(mockOffDao.getProductByBarcode("5407007650477")).thenReturn(fullProduct)
            whenever(mockOffDao.getProductByBarcode("1111111111111")).thenReturn(
                OpenFoodFactsProduct(barcode = "1111111111111")
            )
        }

        // 1. Produit complet
        val controller = Robolectric.buildActivity(
            EditBarcodeProductActivity::class.java,
            EditBarcodeProductActivity.createIntent(context, "5407007650477")
        ).create().start().resume()
        val activity = controller.get()
        try {
            awaitCondition {
                activity.findViewById<TextInputEditText>(R.id.et_product_name).text.toString() == "Beurre doux"
            }
            assertThat(activity.findViewById<TextInputEditText>(R.id.et_brand).text.toString()).isEqualTo("Ferme")
            assertThat(activity.findViewById<TextInputEditText>(R.id.et_quantity).text.toString()).isEqualTo("250 g")
            assertThat(activity.findViewById<TextInputEditText>(R.id.et_nutriscore).text.toString()).isEqualTo("D")
            assertThat(activity.findViewById<TextInputEditText>(R.id.et_image_url).text.toString())
                .isEqualTo("https://example.org/beurre.jpg")
            assertThat(activity.findViewById<TextInputEditText>(R.id.et_ingredients_text).text.toString())
                .isEqualTo("Crème pasteurisée")
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.EditBarcodeProduct.screenOpened(hasBarcodeExtra = true)
            )

            // Retour via bouton navigation toolbar
            val toolbar = activity.findViewById<MaterialToolbar>(R.id.toolbar)
            for (i in 0 until toolbar.childCount) {
                val child = toolbar.getChildAt(i)
                if (child is ImageButton) {
                    child.performClick()
                    break
                }
            }
            assertThat(activity.isFinishing).isTrue()
        } finally {
            controller.destroy()
        }

        // 2. Produit minimal (champs optionnels null -> chaînes vides)
        val sparseController = Robolectric.buildActivity(
            EditBarcodeProductActivity::class.java,
            EditBarcodeProductActivity.createIntent(context, "1111111111111")
        ).create().start().resume()
        val sparseActivity = sparseController.get()
        try {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(sparseActivity.findViewById<TextInputEditText>(R.id.et_barcode).text.toString())
                .isEqualTo("1111111111111")
            assertThat(sparseActivity.findViewById<TextInputEditText>(R.id.et_product_name).text.toString())
                .isEmpty()
        } finally {
            sparseController.destroy()
        }
    }

    @Test
    fun edgeCases_blankExtraUnknownBarcodeAndBlankSaveStatusAreIgnoredSafely() {
        // 1. Intent brut avec EXTRA_BARCODE composé uniquement d'espaces -> traité comme création sans chargement
        val rawBlankIntent = Intent(context, EditBarcodeProductActivity::class.java).apply {
            putExtra(EditBarcodeProductActivity.EXTRA_BARCODE, "   ")
        }
        val blankController = Robolectric.buildActivity(
            EditBarcodeProductActivity::class.java,
            rawBlankIntent
        ).create().start().resume()
        try {
            val blankActivity = blankController.get()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(blankActivity.findViewById<TextInputEditText>(R.id.et_barcode).text.toString()).isEmpty()
            runBlocking { verify(mockOffDao, never()).getProductByBarcode(any()) }
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.EditBarcodeProduct.screenOpened(hasBarcodeExtra = false)
            )

            // 2. Statut de sauvegarde blanc -> ignoré (pas de Toast, pas de finish)
            ShadowToast.reset()
            blankActivity.handleSaveStatus("   ")
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(ShadowToast.getLatestToast()).isNull()
            assertThat(blankActivity.isFinishing).isFalse()
        } finally {
            blankController.destroy()
        }

        // 3. Code-barres vrac inconnu en BDD (retour immédiat null sans appel réseau) -> branche product == null
        runBlocking {
            whenever(mockOffDao.getProductByBarcode(any())).thenReturn(null)
        }
        val unknownController = Robolectric.buildActivity(
            EditBarcodeProductActivity::class.java,
            EditBarcodeProductActivity.createIntent(context, "2001234567890")
        ).create().start().resume()
        try {
            val unknownActivity = unknownController.get()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(unknownActivity.findViewById<TextInputEditText>(R.id.et_barcode).text.toString())
                .isEqualTo("2001234567890")
            assertThat(unknownActivity.findViewById<TextInputEditText>(R.id.et_product_name).text.toString())
                .isEmpty()
            runBlocking { verify(mockOffDao).getProductByBarcode("2001234567890") }
        } finally {
            unknownController.destroy()
        }
    }

    private fun awaitCondition(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 2_000L
        while (!condition() && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertThat(condition()).isTrue()
    }
}
