package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.model.StockPolicy
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires purs des helpers du companion object de [OpenFoodFactsProductDetailActivity] :
 * constructeurs d'Intents, pré-remplissage / association vers [EditIngredientActivity] (y compris vrac),
 * classement & filtrage du sélecteur d'ingrédients, formatage taxonomie.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenFoodFactsProductDetailActivityLogicTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun createIntents_populateExpectedExtras() {
        val barcodeIntent = OpenFoodFactsProductDetailActivity.createIntentForBarcode(
            context,
            "3596200056116",
            "Weleda"
        )
        assertThat(barcodeIntent.component?.className)
            .isEqualTo(OpenFoodFactsProductDetailActivity::class.java.name)
        assertThat(barcodeIntent.getStringExtra(OpenFoodFactsProductDetailActivity.EXTRA_BARCODE))
            .isEqualTo("3596200056116")
        assertThat(barcodeIntent.getStringExtra(OpenFoodFactsProductDetailActivity.EXTRA_CLEAN_NAME))
            .isEqualTo("Weleda")

        val barcodeOnlyIntent = OpenFoodFactsProductDetailActivity.createIntentForBarcode(context, "12345")
        assertThat(barcodeOnlyIntent.hasExtra(OpenFoodFactsProductDetailActivity.EXTRA_CLEAN_NAME)).isFalse()

        val taxoIntent = OpenFoodFactsProductDetailActivity.createIntentForTaxonomy(
            context,
            12L,
            "tomates",
            "Fruits & Légumes"
        )
        assertThat(taxoIntent.getLongExtra(OpenFoodFactsProductDetailActivity.EXTRA_TAXONOMY_ID, -1L))
            .isEqualTo(12L)
        assertThat(taxoIntent.getStringExtra(OpenFoodFactsProductDetailActivity.EXTRA_CLEAN_NAME))
            .isEqualTo("tomates")
        assertThat(taxoIntent.getStringExtra(OpenFoodFactsProductDetailActivity.EXTRA_CATEGORY))
            .isEqualTo("Fruits & Légumes")

        val taxoNoCatIntent = OpenFoodFactsProductDetailActivity.createIntentForTaxonomy(
            context,
            13L,
            "poivre"
        )
        assertThat(taxoNoCatIntent.getStringExtra(OpenFoodFactsProductDetailActivity.EXTRA_CATEGORY)).isNull()
    }

    @Test
    fun taxonomyFormattingAndPickerFilterHelpers_handleAllCases() {
        assertThat(OpenFoodFactsProductDetailActivity.formatTaxonomyDisplayName("courgettes"))
            .isEqualTo("Courgettes")
        assertThat(OpenFoodFactsProductDetailActivity.formatTaxonomyDisplayName("Beurre"))
            .isEqualTo("Beurre")
        assertThat(OpenFoodFactsProductDetailActivity.formatTaxonomyDisplayName("")).isEmpty()

        assertThat(
            OpenFoodFactsProductDetailActivity.resolveTaxonomyCategoryDisplay(
                OpenFoodFactsTaxonomy(cleanName = "a", ecobalyseCategory = "Légumes", category = "Alimentation"),
                "Défaut"
            )
        ).isEqualTo("Légumes")
        assertThat(
            OpenFoodFactsProductDetailActivity.resolveTaxonomyCategoryDisplay(
                OpenFoodFactsTaxonomy(cleanName = "a", ecobalyseCategory = "   ", category = "   "),
                "Défaut"
            )
        ).isEqualTo("Défaut")
        assertThat(
            OpenFoodFactsProductDetailActivity.resolveTaxonomyCategoryDisplay(
                OpenFoodFactsTaxonomy(cleanName = "a", ecobalyseCategory = null, category = "Crémerie"),
                "Défaut"
            )
        ).isEqualTo("Crémerie")
        assertThat(
            OpenFoodFactsProductDetailActivity.resolveTaxonomyCategoryDisplay(
                OpenFoodFactsTaxonomy(cleanName = "a", ecobalyseCategory = "", category = "Alimentation"),
                "Défaut"
            )
        ).isEqualTo("Défaut")
        assertThat(
            OpenFoodFactsProductDetailActivity.resolveTaxonomyCategoryDisplay(
                OpenFoodFactsTaxonomy(cleanName = "a", ecobalyseCategory = null, category = null),
                "Défaut"
            )
        ).isEqualTo("Défaut")

        val items = listOf(
            Ingredient(id = 1L, name = "Skyr", supplementalInfo = "Bio Danone"),
            Ingredient(id = 2L, name = "Beurre doux", supplementalInfo = "Ferme")
        )
        assertThat(OpenFoodFactsProductDetailActivity.filterPickerIngredients(items, "")).hasSize(2)
        assertThat(OpenFoodFactsProductDetailActivity.filterPickerIngredients(items, "danone").map { it.id })
            .containsExactly(1L)
        assertThat(OpenFoodFactsProductDetailActivity.filterPickerIngredients(items, "beurre").map { it.id })
            .containsExactly(2L)
    }

    @Test
    fun buildPrefilledEditIngredientIntent_coversProductTaxonomyManualAndVrac() {
        val weleda = OpenFoodFactsProduct(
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
        assertThat(productIntent.getDoubleExtra(EditIngredientActivity.EXTRA_QTY, 0.0)).isEqualTo(1.0)
        assertThat(productIntent.getStringExtra(EditIngredientActivity.EXTRA_SUPPLEMENTAL_INFO))
            .isEqualTo("30ml")
        assertThat(productIntent.getStringExtra(EditIngredientActivity.EXTRA_IMAGE_URI))
            .isEqualTo("https://images.openbeautyfacts.org/weleda.jpg")
        assertThat(productIntent.getBooleanExtra(EditIngredientActivity.EXTRA_IS_ORGANIC, false)).isTrue()
        assertThat(productIntent.getStringExtra(EditIngredientActivity.EXTRA_BARCODE))
            .isEqualTo("3596200056116")
        assertThat(productIntent.getBooleanExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, true)).isFalse()
        assertThat(productIntent.getStringExtra(EditIngredientActivity.EXTRA_STOCK_POLICY))
            .isEqualTo(StockPolicy.ON_DEMAND)

        // Taxonomie
        val taxoIntent = OpenFoodFactsProductDetailActivity.buildPrefilledEditIngredientIntent(
            context = context,
            product = null,
            taxonomy = OpenFoodFactsTaxonomy(cleanName = "courgettes")
        )
        assertThat(taxoIntent.getStringExtra(EditIngredientActivity.EXTRA_PREFILLED_NAME))
            .isEqualTo("Courgettes")
        assertThat(taxoIntent.getStringExtra(EditIngredientActivity.EXTRA_STOCK_POLICY))
            .isEqualTo(StockPolicy.ON_DEMAND)

        // Produit introuvable -> création manuelle + apprentissage
        val manualIntent = OpenFoodFactsProductDetailActivity.buildPrefilledEditIngredientIntent(
            context = context,
            product = null,
            taxonomy = null,
            unmatchedBarcode = "540 7007 650477"
        )
        assertThat(manualIntent.getStringExtra(EditIngredientActivity.EXTRA_NAME)).isNull()
        assertThat(manualIntent.getStringExtra(EditIngredientActivity.EXTRA_BARCODE))
            .isEqualTo("5407007650477")
        assertThat(manualIntent.getBooleanExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, false)).isTrue()

        // Vrac inconnu (2720150006308 = 630 g)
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

        // Vrac déjà appris rescanné à 480 g
        val learnedVrac = OpenFoodFactsProduct(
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
        assertThat(vracKnownIntent.getStringExtra(EditIngredientActivity.EXTRA_NAME))
            .isEqualTo("Pommes bio vrac")
        assertThat(vracKnownIntent.getStringExtra(EditIngredientActivity.EXTRA_BARCODE)).isEqualTo("2720150")
        assertThat(vracKnownIntent.getBooleanExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, true)).isFalse()
        assertThat(vracKnownIntent.getDoubleExtra(EditIngredientActivity.EXTRA_QTY, 0.0)).isEqualTo(480.0)
        assertThat(vracKnownIntent.getStringExtra(EditIngredientActivity.EXTRA_UNIT)).isEqualTo("g")
    }

    @Test
    fun buildLinkExistingIngredientIntent_andRankingHelpers_coverAllBranches() {
        val weleda = OpenFoodFactsProduct(
            barcode = "3596200056116",
            productName = "Weleda Skin Food Super Serum",
            brand = "Weleda",
            quantityStr = "30ml",
            imageUrl = "https://images.openbeautyfacts.org/weleda.jpg",
            isOrganic = true
        )

        val linkUnknown = OpenFoodFactsProductDetailActivity.buildLinkExistingIngredientIntent(
            context = context,
            existingIngredientId = 77L,
            product = null,
            scannedBarcode = "543 0002 484518"
        )
        assertThat(linkUnknown.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L)).isEqualTo(77L)
        assertThat(linkUnknown.getStringExtra(EditIngredientActivity.EXTRA_BARCODE))
            .isEqualTo("5430002484518")
        assertThat(linkUnknown.getBooleanExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, false)).isTrue()

        val linkKnown = OpenFoodFactsProductDetailActivity.buildLinkExistingIngredientIntent(
            context = context,
            existingIngredientId = 88L,
            product = weleda,
            scannedBarcode = "3596200056116"
        )
        assertThat(linkKnown.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L)).isEqualTo(88L)
        assertThat(linkKnown.getStringExtra(EditIngredientActivity.EXTRA_BARCODE)).isEqualTo("3596200056116")
        assertThat(linkKnown.getBooleanExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, true)).isFalse()
        assertThat(linkKnown.getStringExtra(EditIngredientActivity.EXTRA_IMAGE_URI))
            .isEqualTo("https://images.openbeautyfacts.org/weleda.jpg")
        assertThat(linkKnown.getBooleanExtra(EditIngredientActivity.EXTRA_IS_ORGANIC, false)).isTrue()

        val linkVrac = OpenFoodFactsProductDetailActivity.buildLinkExistingIngredientIntent(
            context = context,
            existingIngredientId = 99L,
            product = null,
            scannedBarcode = "2720150006308"
        )
        assertThat(linkVrac.getStringExtra(EditIngredientActivity.EXTRA_BARCODE)).isEqualTo("2720150")
        assertThat(linkVrac.getDoubleExtra(EditIngredientActivity.EXTRA_QTY, 0.0)).isEqualTo(630.0)
        assertThat(linkVrac.getStringExtra(EditIngredientActivity.EXTRA_UNIT)).isEqualTo("g")

        val skyr = Ingredient(id = 1L, name = "Skyr", quantity = 1.0, supplementalInfo = "Bio")
        val skyrNature = Ingredient(id = 3L, name = "Skyr nature", quantity = 2.0)
        val nature = Ingredient(id = 4L, name = "Yaourt nature", quantity = 4.0)
        val beurre = Ingredient(id = 2L, name = "Beurre", quantity = 250.0, unit = "g")

        val ranked = OpenFoodFactsProductDetailActivity.rankExistingIngredientsForProduct(
            ingredients = listOf(beurre, nature, skyr, skyrNature),
            product = OpenFoodFactsProduct(barcode = "123", productName = "Skyr nature"),
            taxonomy = null
        )
        assertThat(ranked.map { it.id }).containsExactly(3L, 1L, 4L, 2L).inOrder()

        val rankedNoHint = OpenFoodFactsProductDetailActivity.rankExistingIngredientsForProduct(
            ingredients = listOf(skyr, beurre),
            product = null,
            taxonomy = null
        )
        assertThat(rankedNoHint.map { it.id }).containsExactly(2L, 1L).inOrder()

        assertThat(OpenFoodFactsProductDetailActivity.formatExistingIngredientChoiceLabel(skyr))
            .isEqualTo("Skyr (1) • Bio")
        assertThat(OpenFoodFactsProductDetailActivity.formatExistingIngredientChoiceLabel(beurre))
            .isEqualTo("Beurre (250 g)")

        // Cas limites buildPrefilledEditIngredientIntent & buildLinkExistingIngredientIntent
        val emptyProductIntent = OpenFoodFactsProductDetailActivity.buildPrefilledEditIngredientIntent(
            context = context,
            product = OpenFoodFactsProduct(barcode = "   "),
            taxonomy = null
        )
        assertThat(emptyProductIntent.hasExtra(EditIngredientActivity.EXTRA_NAME)).isFalse()
        assertThat(emptyProductIntent.hasExtra(EditIngredientActivity.EXTRA_BARCODE)).isFalse()

        val blankTaxoIntent = OpenFoodFactsProductDetailActivity.buildPrefilledEditIngredientIntent(
            context = context,
            product = null,
            taxonomy = OpenFoodFactsTaxonomy(cleanName = "   "),
            unmatchedBarcode = "   "
        )
        assertThat(blankTaxoIntent.hasExtra(EditIngredientActivity.EXTRA_PREFILLED_NAME)).isFalse()
        assertThat(blankTaxoIntent.hasExtra(EditIngredientActivity.EXTRA_BARCODE)).isFalse()

        val linkEmptyIntent = OpenFoodFactsProductDetailActivity.buildLinkExistingIngredientIntent(
            context = context,
            existingIngredientId = 50L,
            product = OpenFoodFactsProduct(barcode = "   "),
            scannedBarcode = null
        )
        assertThat(linkEmptyIntent.hasExtra(EditIngredientActivity.EXTRA_BARCODE)).isFalse()

        val rankedByTaxonomy = OpenFoodFactsProductDetailActivity.rankExistingIngredientsForProduct(
            ingredients = listOf(beurre, skyr),
            product = null,
            taxonomy = OpenFoodFactsTaxonomy(cleanName = "beurre")
        )
        assertThat(rankedByTaxonomy.first().id).isEqualTo(2L)

        val rankedWithNullProductName = OpenFoodFactsProductDetailActivity.rankExistingIngredientsForProduct(
            ingredients = listOf(beurre, skyr),
            product = OpenFoodFactsProduct(barcode = "1", productName = null, brand = "Skyr"),
            taxonomy = null
        )
        assertThat(rankedWithNullProductName.map { it.id }).containsExactly(2L, 1L).inOrder()

        // Short hint (< 3 chars -> hintTokens empty) + ingredient with blank name
        val rankedShortHint = OpenFoodFactsProductDetailActivity.rankExistingIngredientsForProduct(
            ingredients = listOf(Ingredient(id = 10L, name = "   "), beurre),
            product = OpenFoodFactsProduct(barcode = "2", productName = "ab"),
            taxonomy = null
        )
        assertThat(rankedShortHint).hasSize(2)

        // Link intent with hyphen-only barcode -> resolveBarcodeLookupKey returns ""
        val linkNonDigit = OpenFoodFactsProductDetailActivity.buildLinkExistingIngredientIntent(
            context = context,
            existingIngredientId = 51L,
            product = OpenFoodFactsProduct(barcode = "---", productName = "Nom", isOrganic = false),
            scannedBarcode = null
        )
        assertThat(linkNonDigit.hasExtra(EditIngredientActivity.EXTRA_BARCODE)).isFalse()
    }
}
