package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.model.StockPolicy
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

/**
 * Tests de logique pure (`companion object`) de [FullScreenImageActivity] :
 * builders d'Intent produit/ingrédient/OFF, formatage des quantités, seuils, packs,
 * dates de péremption et libellés de politique de stock.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class FullScreenImageActivityLogicTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun formatQuantityValueAndText_handleIntegersDecimalsNullAndUnits() {
        assertThat(FullScreenImageActivity.formatQuantityValue(2.0)).isEqualTo("2")
        assertThat(FullScreenImageActivity.formatQuantityValue(1.5)).isEqualTo("1.5")

        assertThat(FullScreenImageActivity.formatQuantityText(null, "g")).isNull()
        assertThat(FullScreenImageActivity.formatQuantityText(3.0, null)).isEqualTo("3")
        assertThat(FullScreenImageActivity.formatQuantityText(3.0, "  ")).isEqualTo("3")
        assertThat(FullScreenImageActivity.formatQuantityText(250.0, " g ")).isEqualTo("250 g")
    }

    @Test
    fun formatThresholdPackText_handlesCombinationsWithAndWithoutUnit() {
        assertThat(FullScreenImageActivity.formatThresholdPackText(context, null, 1.0, "L")).isNull()
        assertThat(FullScreenImageActivity.formatThresholdPackText(context, 0.0, 1.0, "L")).isNull()

        assertThat(FullScreenImageActivity.formatThresholdPackText(context, 2.0, 1.0, "L"))
            .isEqualTo("Seuil : 2 L")
        assertThat(FullScreenImageActivity.formatThresholdPackText(context, 2.0, 1.0, null))
            .isEqualTo("Seuil : 2")
        assertThat(FullScreenImageActivity.formatThresholdPackText(context, null, 6.0, "L"))
            .isEqualTo("Pack : 6 L")
        assertThat(FullScreenImageActivity.formatThresholdPackText(context, null, 6.0, ""))
            .isEqualTo("Pack : 6")
        assertThat(FullScreenImageActivity.formatThresholdPackText(context, 2.0, 6.0, "L"))
            .isEqualTo("Seuil : 2 L • Pack : 6 L")
    }

    @Test
    fun formatExpirationTimestamp_handlesNullZeroAndValidDate() {
        assertThat(FullScreenImageActivity.formatExpirationTimestamp(null)).isNull()
        assertThat(FullScreenImageActivity.formatExpirationTimestamp(0L)).isNull()
        assertThat(FullScreenImageActivity.formatExpirationTimestamp(-100L)).isNull()

        val cal = Calendar.getInstance().apply {
            set(2027, Calendar.JUNE, 15, 12, 0, 0)
        }
        assertThat(FullScreenImageActivity.formatExpirationTimestamp(cal.timeInMillis))
            .isEqualTo("15/06/2027")
    }

    @Test
    fun resolveStockPolicyLabel_coversAllPoliciesAndUnknown() {
        assertThat(FullScreenImageActivity.resolveStockPolicyLabel(context, StockPolicy.PERMANENT))
            .isEqualTo(context.getString(R.string.stock_policy_permanent_label))
        assertThat(FullScreenImageActivity.resolveStockPolicyLabel(context, StockPolicy.ON_DEMAND))
            .isEqualTo(context.getString(R.string.stock_policy_on_demand_label))
        assertThat(FullScreenImageActivity.resolveStockPolicyLabel(context, StockPolicy.GARDEN))
            .isEqualTo(context.getString(R.string.stock_policy_garden_label))
        assertThat(FullScreenImageActivity.resolveStockPolicyLabel(context, "UNKNOWN")).isNull()
        assertThat(FullScreenImageActivity.resolveStockPolicyLabel(context, null)).isNull()
    }

    @Test
    fun createIngredientIntent_populatesAllAvailableProductExtras() {
        val cal = Calendar.getInstance().apply {
            set(2027, Calendar.MAY, 10, 12, 0, 0)
        }
        val ingredient = Ingredient(
            id = 42L,
            name = "Lait Bio",
            quantity = 4.0,
            unit = "L",
            category = "Crémerie",
            expirationDate = cal.timeInMillis,
            description = "Lait demi-écrémé",
            supplementalInfo = "Brique 1 L",
            imageUri = "content://photos/lait.jpg",
            stockPolicy = StockPolicy.PERMANENT,
            minThreshold = 2.0,
            packSize = 6.0,
            isOrganic = true
        )

        val intent = FullScreenImageActivity.createIngredientIntent(
            context = context,
            ingredient = ingredient,
            locationName = "Frigo"
        )

        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_IMAGE_URI))
            .isEqualTo("content://photos/lait.jpg")
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_TITLE)).isEqualTo("Lait Bio")
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_QUANTITY)).isEqualTo("4 L")
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_LOCATION)).isEqualTo("Frigo")
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_CATEGORY)).isEqualTo("Crémerie")
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_STOCK_POLICY))
            .isEqualTo(context.getString(R.string.stock_policy_permanent_label))
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_THRESHOLD_PACK))
            .isEqualTo("Seuil : 2 L • Pack : 6 L")
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_EXPIRATION)).isEqualTo("10/05/2027")
        assertThat(intent.getBooleanExtra(FullScreenImageActivity.EXTRA_IS_ORGANIC, false)).isTrue()
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_SUPPLEMENTAL_INFO))
            .isEqualTo("Brique 1 L")
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_DESCRIPTION))
            .isEqualTo("Lait demi-écrémé")
    }

    @Test
    fun createOpenFoodFactsIntent_populatesProductMetadataAndFallbackTitle() {
        val product = OpenFoodFactsProduct(
            barcode = "3596200056116",
            productName = "Biscuits Cacao",
            brand = "Maison Bio",
            quantityStr = "200 g",
            nutriScore = "b",
            imageUrl = "https://example.org/biscuits.jpg",
            ingredientsText = "Farine, cacao, sucre",
            isOrganic = true
        )

        val intent = FullScreenImageActivity.createOpenFoodFactsIntent(context, product, "Fallback")
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_IMAGE_URI))
            .isEqualTo("https://example.org/biscuits.jpg")
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_TITLE)).isEqualTo("Biscuits Cacao")
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_BRAND)).isEqualTo("Maison Bio")
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_QUANTITY)).isEqualTo("200 g")
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_BARCODE)).isEqualTo("3596200056116")
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_NUTRI_SCORE)).isEqualTo("b")
        assertThat(intent.getBooleanExtra(FullScreenImageActivity.EXTRA_IS_ORGANIC, false)).isTrue()
        assertThat(intent.getStringExtra(FullScreenImageActivity.EXTRA_DESCRIPTION))
            .isEqualTo("Farine, cacao, sucre")

        // Fallback titre lorsque productName est vide/null et imageUrl null
        val minimalProduct = OpenFoodFactsProduct(barcode = "123", productName = "  ", imageUrl = null)
        val fallbackIntent = FullScreenImageActivity.createOpenFoodFactsIntent(context, minimalProduct, "Produit OFF")
        assertThat(fallbackIntent.getStringExtra(FullScreenImageActivity.EXTRA_TITLE)).isEqualTo("Produit OFF")
        assertThat(fallbackIntent.getStringExtra(FullScreenImageActivity.EXTRA_IMAGE_URI)).isEmpty()
        assertThat(fallbackIntent.getBooleanExtra(FullScreenImageActivity.EXTRA_IS_ORGANIC, false)).isFalse()

        val nullNameProduct = OpenFoodFactsProduct(barcode = "456", productName = null, imageUrl = null)
        val nullNameIntent = FullScreenImageActivity.createOpenFoodFactsIntent(context, nullNameProduct, "Sans nom")
        assertThat(nullNameIntent.getStringExtra(FullScreenImageActivity.EXTRA_TITLE)).isEqualTo("Sans nom")
    }

    @Test
    fun createProductIntentAndPolicyLabels_coverBlankStringsAndAllPolicies() {
        val blankFieldsIntent = FullScreenImageActivity.createProductIntent(
            context = context,
            imageUri = "content://img",
            title = "   ",
            brand = "  ",
            quantity = "",
            location = "   ",
            category = " ",
            stockPolicy = " ",
            thresholdPack = "",
            expiration = " ",
            barcode = " ",
            nutriScore = " ",
            isOrganic = false,
            supplementalInfo = " ",
            description = " "
        )
        assertThat(blankFieldsIntent.hasExtra(FullScreenImageActivity.EXTRA_TITLE)).isFalse()
        assertThat(blankFieldsIntent.hasExtra(FullScreenImageActivity.EXTRA_BRAND)).isFalse()
        assertThat(blankFieldsIntent.hasExtra(FullScreenImageActivity.EXTRA_DESCRIPTION)).isFalse()

        val defaultIngredient = Ingredient(id = 1L, name = "Sel", imageUri = null, stockPolicy = StockPolicy.ON_DEMAND)
        val defaultIngIntent = FullScreenImageActivity.createIngredientIntent(context, defaultIngredient)
        assertThat(defaultIngIntent.getStringExtra(FullScreenImageActivity.EXTRA_IMAGE_URI)).isEmpty()
        assertThat(defaultIngIntent.getStringExtra(FullScreenImageActivity.EXTRA_STOCK_POLICY))
            .isEqualTo(context.getString(R.string.stock_policy_on_demand_label))

        assertThat(FullScreenImageActivity.resolveStockPolicyLabel(context, StockPolicy.GARDEN))
            .isEqualTo(context.getString(R.string.stock_policy_garden_label))
        assertThat(FullScreenImageActivity.resolveStockPolicyLabel(context, "UNKNOWN")).isNull()
        assertThat(FullScreenImageActivity.resolveStockPolicyLabel(context, null)).isNull()
    }
}
