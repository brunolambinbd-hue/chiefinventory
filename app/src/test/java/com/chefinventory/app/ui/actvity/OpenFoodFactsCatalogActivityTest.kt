package com.chefinventory.app.ui.actvity

import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit tests for [OpenFoodFactsCatalogActivity] and [OpenFoodFactsProductDetailActivity]:
 * Edge-to-Edge system bar insets (top and bottom) and toolbar setup.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenFoodFactsCatalogActivityTest {

    /**
     * Disables asynchronous SQLite auto-loading before each UI test.
     */
    @Before
    fun setUp() {
        OpenFoodFactsCatalogActivity.skipAutoLoadForTests = true
        OpenFoodFactsProductDetailActivity.skipAutoLoadForTests = true
    }

    /**
     * Restores default auto-loading flags after each test.
     */
    @After
    fun tearDown() {
        OpenFoodFactsCatalogActivity.skipAutoLoadForTests = false
        OpenFoodFactsProductDetailActivity.skipAutoLoadForTests = false
    }

    /**
     * Verifies that [OpenFoodFactsCatalogActivity] enables fitsSystemWindows and applies system bar insets.
     */
    @Test
    fun testCatalogActivityAppliesFitsSystemWindowsAndSystemBarInsets() {
        val controller = Robolectric.buildActivity(OpenFoodFactsCatalogActivity::class.java).create()
        try {
            val activity = controller.get()

            val rootView = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            assertThat(rootView.fitsSystemWindows).isTrue()

            val simulatedInsets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(8, 96, 12, 128))
                .build()
            ViewCompat.dispatchApplyWindowInsets(rootView, simulatedInsets)

            assertThat(rootView.paddingLeft).isEqualTo(8)
            assertThat(rootView.paddingTop).isEqualTo(96)
            assertThat(rootView.paddingRight).isEqualTo(12)
            assertThat(rootView.paddingBottom).isEqualTo(128)
            assertThat(activity.supportActionBar).isNotNull()
        } finally {
            controller.destroy()
        }
    }

    /**
     * Verifies that [OpenFoodFactsProductDetailActivity] enables fitsSystemWindows and applies system bar insets.
     */
    @Test
    fun testProductDetailActivityAppliesFitsSystemWindowsAndSystemBarInsets() {
        val controller = Robolectric.buildActivity(OpenFoodFactsProductDetailActivity::class.java).create()
        try {
            val activity = controller.get()

            val rootView = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            assertThat(rootView.fitsSystemWindows).isTrue()

            val simulatedInsets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(8, 96, 12, 128))
                .build()
            ViewCompat.dispatchApplyWindowInsets(rootView, simulatedInsets)

            assertThat(rootView.paddingLeft).isEqualTo(8)
            assertThat(rootView.paddingTop).isEqualTo(96)
            assertThat(rootView.paddingRight).isEqualTo(12)
            assertThat(rootView.paddingBottom).isEqualTo(128)
            assertThat(activity.supportActionBar).isNotNull()
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(qualifiers = "night")
    fun testProductDetailLayout_DarkModeContrastWrappingAndPrefillIntent() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val themedContext = android.view.ContextThemeWrapper(context, com.chefinventory.app.R.style.Theme_ChefInventory)
        val binding = com.chefinventory.app.databinding.ActivityOpenFoodFactsProductDetailBinding.inflate(
            android.view.LayoutInflater.from(themedContext)
        )

        // 1. Bouton WRAP_CONTENT sans MAJUSCULES forcées, photo fitCenter, catégorie lisible en mode sombre
        assertThat(binding.btnImportToPantry.layoutParams.height).isEqualTo(ViewGroup.LayoutParams.WRAP_CONTENT)
        assertThat(binding.btnImportToPantry.isAllCaps).isFalse()
        assertThat(binding.ivProductImage.scaleType).isEqualTo(android.widget.ImageView.ScaleType.FIT_CENTER)
        assertThat(androidx.core.graphics.ColorUtils.calculateLuminance(binding.tvCategory.currentTextColor))
            .isGreaterThan(0.5)

        // 2. Option A : pré-remplissage complet d'EditIngredientActivity depuis un produit scanné (ex. Weleda)
        val weleda = com.chefinventory.app.model.OpenFoodFactsProduct(
            barcode = "3596200056116",
            productName = "Weleda Skin Food Super Serum",
            brand = "Weleda",
            quantityStr = "30ml",
            imageUrl = "https://images.openbeautyfacts.org/weleda.jpg",
            isOrganic = true
        )
        val productIntent = OpenFoodFactsProductDetailActivity.buildPrefilledEditIngredientIntent(
            context = context,
            product = weleda,
            taxonomy = null
        )
        assertThat(productIntent.getStringExtra(EditIngredientActivity.EXTRA_NAME))
            .isEqualTo("Weleda Skin Food Super Serum")
        assertThat(productIntent.getDoubleExtra(EditIngredientActivity.EXTRA_QTY, 0.0))
            .isEqualTo(1.0)
        assertThat(productIntent.getStringExtra(EditIngredientActivity.EXTRA_SUPPLEMENTAL_INFO))
            .isEqualTo("30ml")
        assertThat(productIntent.getStringExtra(EditIngredientActivity.EXTRA_IMAGE_URI))
            .isEqualTo("https://images.openbeautyfacts.org/weleda.jpg")
        assertThat(productIntent.getBooleanExtra(EditIngredientActivity.EXTRA_IS_ORGANIC, false))
            .isTrue()
        assertThat(productIntent.getStringExtra(EditIngredientActivity.EXTRA_BARCODE))
            .isEqualTo("3596200056116")
        assertThat(productIntent.getBooleanExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, true))
            .isFalse()
        assertThat(productIntent.getStringExtra(EditIngredientActivity.EXTRA_STOCK_POLICY))
            .isEqualTo(com.chefinventory.app.model.StockPolicy.ON_DEMAND)

        // 3. Depuis une entrée taxonomie
        val taxoIntent = OpenFoodFactsProductDetailActivity.buildPrefilledEditIngredientIntent(
            context = context,
            product = null,
            taxonomy = com.chefinventory.app.model.OpenFoodFactsTaxonomy(cleanName = "courgettes")
        )
        assertThat(taxoIntent.getStringExtra(EditIngredientActivity.EXTRA_PREFILLED_NAME))
            .isEqualTo("Courgettes")
        assertThat(taxoIntent.getStringExtra(EditIngredientActivity.EXTRA_STOCK_POLICY))
            .isEqualTo(com.chefinventory.app.model.StockPolicy.ON_DEMAND)

        // 4. Produit introuvable -> création manuelle vierge avec transmission du code-barres normalisé pour apprentissage local
        val manualIntent = OpenFoodFactsProductDetailActivity.buildPrefilledEditIngredientIntent(
            context = context,
            product = null,
            taxonomy = null,
            unmatchedBarcode = "540 7007 650477"
        )
        assertThat(manualIntent.getStringExtra(EditIngredientActivity.EXTRA_NAME)).isNull()
        assertThat(manualIntent.getStringExtra(EditIngredientActivity.EXTRA_BARCODE)).isEqualTo("5407007650477")
        assertThat(manualIntent.getBooleanExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, false)).isTrue()
        assertThat(manualIntent.getStringExtra(EditIngredientActivity.EXTRA_STOCK_POLICY))
            .isEqualTo(com.chefinventory.app.model.StockPolicy.ON_DEMAND)

        // 5. Vrac inconnu (2720150006308 = 630 g) -> préfixe 7 chiffres + apprentissage + 630 g pré-remplis
        val vracNewIntent = OpenFoodFactsProductDetailActivity.buildPrefilledEditIngredientIntent(
            context = context,
            product = null,
            taxonomy = null,
            unmatchedBarcode = "2720150006308"
        )
        assertThat(vracNewIntent.getStringExtra(EditIngredientActivity.EXTRA_BARCODE)).isEqualTo("2720150")
        assertThat(vracNewIntent.getBooleanExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, false)).isTrue()
        assertThat(vracNewIntent.getDoubleExtra(EditIngredientActivity.EXTRA_QTY, 0.0)).isEqualTo(630.0)
        assertThat(vracNewIntent.getStringExtra(EditIngredientActivity.EXTRA_UNIT)).isEqualTo("g")

        // 6. Vrac déjà appris (clé 2720150) rescanné à 480 g (2720150004809) -> nom restauré + 480 g pré-remplis
        val learnedVrac = com.chefinventory.app.model.OpenFoodFactsProduct(
            barcode = "2720150",
            productName = "Pommes bio vrac",
            isOrganic = true
        )
        val vracKnownIntent = OpenFoodFactsProductDetailActivity.buildPrefilledEditIngredientIntent(
            context = context,
            product = learnedVrac,
            taxonomy = null,
            unmatchedBarcode = "2720150004809"
        )
        assertThat(vracKnownIntent.getStringExtra(EditIngredientActivity.EXTRA_NAME)).isEqualTo("Pommes bio vrac")
        assertThat(vracKnownIntent.getStringExtra(EditIngredientActivity.EXTRA_BARCODE)).isEqualTo("2720150")
        assertThat(vracKnownIntent.getBooleanExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, true)).isFalse()
        assertThat(vracKnownIntent.getDoubleExtra(EditIngredientActivity.EXTRA_QTY, 0.0)).isEqualTo(480.0)
        assertThat(vracKnownIntent.getStringExtra(EditIngredientActivity.EXTRA_UNIT)).isEqualTo("g")
    }
}
