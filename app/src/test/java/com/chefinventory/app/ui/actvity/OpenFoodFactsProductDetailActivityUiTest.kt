package com.chefinventory.app.ui.actvity

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.dao.IngredientDao
import com.chefinventory.app.dao.OpenFoodFactsDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.network.OpenFoodFactsApiClient
import com.chefinventory.app.repository.OpenFoodFactsRepository
import com.chefinventory.app.utils.TraceMessages
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.utils.BreadcrumbManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowToast

/**
 * Tests UI Robolectric de [OpenFoodFactsProductDetailActivity] :
 * insets Edge-to-Edge, contraste mode sombre, rendu produit (bio, vrac, photo plein écran),
 * rendu taxonomie (complet & défauts), état introuvable (EAN / vrac / générique),
 * création pré-remplie, sélecteur d'association filtrable (vide & rempli), toolbar Up et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenFoodFactsProductDetailActivityUiTest {

    private lateinit var app: ChefInventoryApplication
    private lateinit var mockDb: AppDatabase
    private lateinit var mockOffDao: OpenFoodFactsDao
    private lateinit var mockIngredientDao: IngredientDao

    private val pantryIngredients = mutableListOf<Ingredient>()

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        ShadowAlertDialog.reset()
        ShadowToast.reset()
        pantryIngredients.clear()
        OpenFoodFactsApiClient.baseUrlProvider = { "http://127.0.0.1:1" }

        app = ApplicationProvider.getApplicationContext()
        OpenFoodFactsTaxonomyLoader.saveStoredSeedVersion(
            app,
            OpenFoodFactsTaxonomyLoader.CURRENT_TAXONOMY_SEED_VERSION
        )

        mockDb = mock(AppDatabase::class.java)
        mockOffDao = mock(OpenFoodFactsDao::class.java)
        mockIngredientDao = mock(IngredientDao::class.java)
        whenever(mockDb.openFoodFactsDao()).thenReturn(mockOffDao)
        whenever(mockDb.ingredientDao()).thenReturn(mockIngredientDao)

        runBlocking {
            whenever(mockOffDao.getTaxonomyCount()).thenReturn(200)
            whenever(mockOffDao.getSynonymsCount()).thenReturn(200)
            whenever(mockOffDao.getCanonicalIdCount()).thenReturn(200)
            whenever(mockOffDao.getAllTaxonomyItems()).thenReturn(emptyList())
            whenever(mockOffDao.getProductByBarcode(any())).thenReturn(null)
            whenever(mockOffDao.getTaxonomyById(any())).thenReturn(null)
            whenever(mockOffDao.getTaxonomyByExactName(any())).thenReturn(null)
            whenever(mockOffDao.searchTaxonomy(any())).thenReturn(emptyList())
            whenever(mockIngredientDao.getAllSync()).thenAnswer { pantryIngredients.toList() }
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
    fun renderProduct_displaysAllFieldsOpensFullscreenPhotoAndPrefilledEdit() {
        val weleda = OpenFoodFactsProduct(
            barcode = "3596200056116",
            productName = "Weleda Skin Food",
            brand = "Weleda",
            quantityStr = "30 ml",
            nutriScore = "A",
            ingredientsText = "Eau, huile de tournesol",
            imageUrl = "https://images.openbeautyfacts.org/weleda.jpg",
            isOrganic = true
        )
        runBlocking {
            whenever(mockOffDao.getProductByBarcode("3596200056116")).thenReturn(weleda)
        }

        val intent = OpenFoodFactsProductDetailActivity.createIntentForBarcode(app, "3596200056116")
        val controller = Robolectric.buildActivity(OpenFoodFactsProductDetailActivity::class.java, intent)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()

            // Insets & toolbar
            val rootView = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            assertThat(rootView.fitsSystemWindows).isTrue()
            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(8, 96, 12, 128))
                .build()
            ViewCompat.dispatchApplyWindowInsets(rootView, insets)
            assertThat(rootView.paddingTop).isEqualTo(96)
            assertThat(rootView.paddingBottom).isEqualTo(128)
            assertThat(activity.supportActionBar).isNotNull()

            val tvName = activity.findViewById<TextView>(R.id.tv_product_name)
            awaitCondition { tvName.visibility == View.VISIBLE && tvName.text.toString() == "Weleda Skin Food" }

            assertThat(activity.findViewById<TextView>(R.id.tv_category).text.toString())
                .contains("Weleda")
            assertThat(activity.findViewById<TextView>(R.id.tv_category).text.toString())
                .contains(activity.getString(R.string.badge_organic))
            assertThat(activity.findViewById<TextView>(R.id.tv_season).text.toString()).contains("A")
            assertThat(activity.findViewById<TextView>(R.id.tv_ecobalyse_category).text.toString())
                .contains("Eau, huile de tournesol")

            // Clic photo -> FullScreenImageActivity
            val imageView = activity.findViewById<ImageView>(R.id.iv_product_image)
            assertThat(imageView.visibility).isEqualTo(View.VISIBLE)
            imageView.performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val fullscreenIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(fullscreenIntent.component?.className)
                .isEqualTo(FullScreenImageActivity::class.java.name)

            // Clic "Ajouter à mon Garde-Manger" -> EditIngredientActivity pré-rempli + finish()
            activity.findViewById<MaterialButton>(R.id.btn_import_to_pantry).performClick()
            awaitCondition { activity.isFinishing }
            val editIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(editIntent.component?.className).isEqualTo(EditIngredientActivity::class.java.name)
            assertThat(editIntent.getStringExtra(EditIngredientActivity.EXTRA_NAME))
                .isEqualTo("Weleda Skin Food")

            val history = BreadcrumbManager.getBreadcrumbs().joinToString("\n")
            assertThat(history).contains(TraceMessages.OpenFoodFactsProductDetail.productRendered("3596200056116"))
            assertThat(history).contains(TraceMessages.OpenFoodFactsProductDetail.openingFullscreenPhoto("3596200056116"))
            assertThat(history).contains(TraceMessages.OpenFoodFactsProductDetail.openingPrefilledEdit(true, false))
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(qualifiers = "night")
    fun renderTaxonomy_darkModeContrastPopulatedAndFallbackFieldsAndLinkPicker() {
        val fullTaxo = OpenFoodFactsTaxonomy(
            id = 42L,
            cleanName = "tomates cerises",
            category = "Fruits & Légumes",
            synonyms = "tomate cerise, cherry tomato",
            averageWeightStr = "15 g",
            seasonStr = "Été",
            carbonFootprintStr = "0.5 kg CO2",
            ciqualName = "Tomate cerise, crue",
            ecobalyseCategory = "Légumes",
            parentsStr = "en:tomatoes",
            childrenStr = "en:yellow-cherry-tomatoes"
        )
        runBlocking {
            whenever(mockOffDao.getTaxonomyById(42L)).thenReturn(fullTaxo)
        }

        val intent = OpenFoodFactsProductDetailActivity.createIntentForTaxonomy(
            app,
            42L,
            "tomates cerises",
            "Fruits & Légumes"
        )
        val controller = Robolectric.buildActivity(OpenFoodFactsProductDetailActivity::class.java, intent)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val tvName = activity.findViewById<TextView>(R.id.tv_product_name)
            awaitCondition { tvName.visibility == View.VISIBLE && tvName.text.toString() == "Tomates cerises" }

            // Vérifications contraste & layout dark mode conservées de l'ancien test
            val btnImport = activity.findViewById<MaterialButton>(R.id.btn_import_to_pantry)
            val btnLink = activity.findViewById<MaterialButton>(R.id.btn_link_existing_ingredient)
            val tvCat = activity.findViewById<TextView>(R.id.tv_category)
            assertThat(btnImport.layoutParams.height).isEqualTo(ViewGroup.LayoutParams.WRAP_CONTENT)
            assertThat(btnImport.isAllCaps).isFalse()
            assertThat(btnLink.layoutParams.height).isEqualTo(ViewGroup.LayoutParams.WRAP_CONTENT)
            assertThat(btnLink.isAllCaps).isFalse()
            assertThat(ColorUtils.calculateLuminance(tvCat.currentTextColor)).isGreaterThan(0.5)
            assertThat(ColorUtils.calculateLuminance(btnLink.currentTextColor)).isGreaterThan(0.5)
            assertThat(activity.findViewById<ImageView>(R.id.iv_product_image).scaleType)
                .isEqualTo(ImageView.ScaleType.FIT_CENTER)

            assertThat(activity.findViewById<TextView>(R.id.tv_synonyms_text).text.toString())
                .isEqualTo("tomate cerise, cherry tomato")
            assertThat(activity.findViewById<TextView>(R.id.tv_ciqual_name).text.toString())
                .contains("Tomate cerise, crue")

            // 1. Associer avec garde-manger vide -> Toast
            btnLink.performClick()
            awaitCondition { ShadowToast.getTextOfLatestToast() != null }
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.off_detail_link_empty_pantry))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.OpenFoodFactsProductDetail.LINK_PICKER_EMPTY_PANTRY)

            // 2. Associer avec ingrédients -> dialogue filtrable + clic sélection -> EditIngredientActivity
            pantryIngredients.addAll(
                listOf(
                    Ingredient(id = 11L, name = "Beurre doux", quantity = 250.0, unit = "g"),
                    Ingredient(id = 12L, name = "Tomates cerises bio", quantity = 1.0, supplementalInfo = "Bio")
                )
            )
            btnLink.performClick()
            awaitCondition { ShadowAlertDialog.getLatestDialog() != null }

            val pickerDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            val searchEt = findViewOfType<EditText>(pickerDialog.window!!.decorView)!!
            val listView = findViewOfType<ListView>(pickerDialog.window!!.decorView)!!
            searchEt.setText("tomates")
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(listView.adapter.count).isEqualTo(1)

            // Index hors bornes ignoré en sécurité avant le clic sur l'élément valide (index 0)
            listView.onItemClickListener?.onItemClick(listView, null, 99, 99L)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(activity.isFinishing).isFalse()

            listView.performItemClick(listView.adapter.getView(0, null, listView), 0, 0L)
            awaitCondition { activity.isFinishing }

            val linkIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(linkIntent.component?.className).isEqualTo(EditIngredientActivity::class.java.name)
            assertThat(linkIntent.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L))
                .isEqualTo(12L)
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.OpenFoodFactsProductDetail.linkingToExistingIngredient(12L))
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun renderNotFound_coversVracWithWeightStandardBarcodeGenericAndToolbarBack() {
        // 1. Vrac inconnu avec poids (2720150006308 = 630 g)
        val vracIntent = OpenFoodFactsProductDetailActivity.createIntentForBarcode(app, "2720150006308")
        val vracController = Robolectric.buildActivity(OpenFoodFactsProductDetailActivity::class.java, vracIntent)
            .create()
            .start()
            .resume()
        try {
            val activity = vracController.get()
            val tvMsg = activity.findViewById<TextView>(R.id.tv_not_found_message)
            awaitCondition { tvMsg.visibility == View.VISIBLE }
            assertThat(tvMsg.text.toString()).contains("2720150")
            assertThat(tvMsg.text.toString()).contains("630")
            assertThat(activity.findViewById<MaterialButton>(R.id.btn_import_to_pantry).text.toString())
                .isEqualTo(activity.getString(R.string.off_detail_create_manual))

            // Bouton retour toolbar -> finish()
            val toolbar = activity.findViewById<MaterialToolbar>(R.id.toolbar)
            val navBtn = findViewOfType<ImageButton>(toolbar)
            assertThat(navBtn).isNotNull()
            navBtn!!.performClick()
            assertThat(activity.isFinishing).isTrue()
        } finally {
            vracController.destroy()
        }

        // 2. Sans extra -> message générique introuvable
        val emptyController = Robolectric.buildActivity(OpenFoodFactsProductDetailActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = emptyController.get()
            val tvMsg = activity.findViewById<TextView>(R.id.tv_not_found_message)
            awaitCondition { tvMsg.visibility == View.VISIBLE }
            assertThat(tvMsg.text.toString())
                .isEqualTo(activity.getString(R.string.off_detail_not_found_generic))
        } finally {
            emptyController.destroy()
        }

        // 3. EAN standard inconnu -> message EAN introuvable
        val eanIntent = OpenFoodFactsProductDetailActivity.createIntentForBarcode(app, "5407007650477")
        val eanController = Robolectric.buildActivity(OpenFoodFactsProductDetailActivity::class.java, eanIntent)
            .create()
            .start()
            .resume()
        try {
            val activity = eanController.get()
            val tvMsg = activity.findViewById<TextView>(R.id.tv_not_found_message)
            awaitCondition { tvMsg.visibility == View.VISIBLE }
            assertThat(tvMsg.text.toString()).contains("5407007650477")
        } finally {
            eanController.destroy()
        }

        // 4. Vrac inconnu sans poids (2001234000002 -> poids 0 ignoré) -> off_detail_vrac_not_found
        val vracNoWeightIntent = OpenFoodFactsProductDetailActivity.createIntentForBarcode(app, "2001234000002")
        val vracNoWeightController = Robolectric.buildActivity(
            OpenFoodFactsProductDetailActivity::class.java,
            vracNoWeightIntent
        ).create().start().resume()
        try {
            val activity = vracNoWeightController.get()
            val tvMsg = activity.findViewById<TextView>(R.id.tv_not_found_message)
            awaitCondition { tvMsg.visibility == View.VISIBLE }
            assertThat(tvMsg.text.toString())
                .isEqualTo(activity.getString(R.string.off_detail_vrac_not_found, "2001234"))
        } finally {
            vracNoWeightController.destroy()
        }
    }

    @Test
    fun renderSparseProductVracProductImportStatusAndSparseTaxonomy_coverRemainingBranches() {
        // 1. Produit minimal avec chaînes blanches (couvre isNullOrBlank sur "" / "   ")
        val sparseProduct = OpenFoodFactsProduct(
            barcode = "3000000000001",
            productName = null,
            brand = null,
            quantityStr = null,
            nutriScore = "   ",
            ingredientsText = "   ",
            imageUrl = "   ",
            isOrganic = false
        )
        runBlocking {
            whenever(mockOffDao.getProductByBarcode("3000000000001")).thenReturn(sparseProduct)
            whenever(mockIngredientDao.insert(any())).thenReturn(1L)
        }
        val sparseProdController = Robolectric.buildActivity(
            OpenFoodFactsProductDetailActivity::class.java,
            OpenFoodFactsProductDetailActivity.createIntentForBarcode(app, "3000000000001")
        ).create().start().resume()
        try {
            val activity = sparseProdController.get()
            awaitCondition {
                activity.findViewById<TextView>(R.id.tv_product_name).text.toString() ==
                    activity.getString(R.string.off_detail_default_product_name)
            }
            assertThat(activity.findViewById<View>(R.id.tv_season).visibility).isEqualTo(View.GONE)
            assertThat(activity.findViewById<View>(R.id.tv_ecobalyse_category).visibility).isEqualTo(View.GONE)
            assertThat(activity.findViewById<ImageView>(R.id.iv_product_image).visibility).isEqualTo(View.GONE)
        } finally {
            sparseProdController.destroy()
        }

        // 2. Produit vrac connu (poids scanné affiché) + importStatus observer + picker avec currentProduct != null
        val vracProduct = OpenFoodFactsProduct(
            barcode = "2720150",
            productName = "Pommes vrac",
            brand = "Verger",
            isOrganic = true
        )
        runBlocking {
            whenever(mockOffDao.getProductByBarcode("2720150")).thenReturn(vracProduct)
        }
        pantryIngredients.add(Ingredient(id = 44L, name = "Pommes", quantity = 2.0))
        val vracProdController = Robolectric.buildActivity(
            OpenFoodFactsProductDetailActivity::class.java,
            OpenFoodFactsProductDetailActivity.createIntentForBarcode(app, "2720150004506")
        ).create().start().resume()
        try {
            val activity = vracProdController.get()
            awaitCondition {
                activity.findViewById<TextView>(R.id.tv_product_name).text.toString() == "Pommes vrac"
            }
            assertThat(activity.findViewById<TextView>(R.id.tv_average_weight).text.toString()).contains("450")

            // Déclenche viewModel.importStatus -> Toast + clearImportStatus()
            ShadowToast.reset()
            activity.viewModel.importToPantry()
            awaitCondition { ShadowToast.getTextOfLatestToast() != null }
            assertThat(ShadowToast.getTextOfLatestToast()).contains("Garde-Manger")

            activity.findViewById<MaterialButton>(R.id.btn_link_existing_ingredient).performClick()
            awaitCondition { ShadowAlertDialog.getLatestDialog() != null }
            val dialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            val listView = findViewOfType<ListView>(dialog.window!!.decorView)!!
            listView.performItemClick(listView.adapter.getView(0, null, listView), 0, 0L)
            awaitCondition { activity.isFinishing }
            val linkIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(linkIntent.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L)).isEqualTo(44L)
        } finally {
            vracProdController.destroy()
        }

        // 3. Taxonomie minimale (tous champs optionnels null/vides) + bouton "Ajouter au garde-manger" sans product
        val sparseTaxo = OpenFoodFactsTaxonomy(
            id = 99L,
            cleanName = "poivre",
            category = "",
            ciqualName = null,
            parentsStr = null,
            childrenStr = null,
            averageWeightStr = null,
            seasonStr = null,
            ecobalyseCategory = null,
            carbonFootprintStr = null,
            synonyms = null
        )
        runBlocking {
            whenever(mockOffDao.getTaxonomyById(99L)).thenReturn(sparseTaxo)
        }
        val sparseTaxoController = Robolectric.buildActivity(
            OpenFoodFactsProductDetailActivity::class.java,
            OpenFoodFactsProductDetailActivity.createIntentForTaxonomy(app, 99L, "poivre")
        ).create().start().resume()
        try {
            val activity = sparseTaxoController.get()
            awaitCondition {
                activity.findViewById<TextView>(R.id.tv_product_name).text.toString() == "Poivre"
            }
            assertThat(activity.findViewById<TextView>(R.id.tv_ciqual_name).text.toString())
                .isEqualTo(activity.getString(R.string.off_detail_ciqual_unknown))
            assertThat(activity.findViewById<View>(R.id.tv_synonyms_text).visibility).isEqualTo(View.GONE)

            activity.findViewById<MaterialButton>(R.id.btn_import_to_pantry).performClick()
            awaitCondition { activity.isFinishing }
            val editIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(editIntent.getStringExtra(EditIngredientActivity.EXTRA_PREFILLED_NAME)).isEqualTo("Poivre")
        } finally {
            sparseTaxoController.destroy()
        }
    }

    private inline fun <reified T : View> findViewOfType(root: View): T? =
        findViewByClass(root, T::class.java)

    private fun <T : View> findViewByClass(root: View, clazz: Class<T>): T? {
        if (clazz.isInstance(root)) return clazz.cast(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findViewByClass(root.getChildAt(i), clazz)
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
