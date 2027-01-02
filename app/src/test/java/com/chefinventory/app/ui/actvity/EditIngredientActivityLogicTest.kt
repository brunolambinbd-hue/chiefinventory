package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.utils.IngredientParser
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires purs des helpers de [EditIngredientActivity] :
 * constructeurs d'Intents, sélection de ligne OCR, chemin d'emplacement avec garde anti-cycle,
 * stepper hybride (`REQ-4.4.1.1`) et préservation des caractères accentués.
 *
 * Complète [EditIngredientDefaultsTest] et [EditIngredientBarcode20CasesTest].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EditIngredientActivityLogicTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun createIntentBuilders_setExpectedTypedExtras() {
        val newIntent = EditIngredientActivity.createIntent(context)
        assertThat(newIntent.component?.className).isEqualTo(EditIngredientActivity::class.java.name)
        assertThat(newIntent.hasExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID)).isFalse()
        assertThat(newIntent.hasExtra(EditIngredientActivity.EXTRA_LOCATION_ID)).isFalse()
        assertThat(newIntent.hasExtra(EditIngredientActivity.EXTRA_STOCK_POLICY)).isFalse()

        val editIntent = EditIngredientActivity.createIntent(
            context = context,
            ingredientId = 12L,
            locationId = 3L,
            stockPolicy = StockPolicy.GARDEN
        )
        assertThat(editIntent.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L)).isEqualTo(12L)
        assertThat(editIntent.getLongExtra(EditIngredientActivity.EXTRA_LOCATION_ID, -1L)).isEqualTo(3L)
        assertThat(editIntent.getStringExtra(EditIngredientActivity.EXTRA_STOCK_POLICY)).isEqualTo(StockPolicy.GARDEN)

        val prefilled = EditIngredientActivity.createPrefilledIntent(
            context = context,
            prefilledName = "Tomates",
            stockPolicy = StockPolicy.ON_DEMAND,
            quantity = 450.0,
            unit = " g ",
            barcode = "2720150",
            learnBarcode = true
        )
        assertThat(prefilled.getStringExtra(EditIngredientActivity.EXTRA_PREFILLED_NAME)).isEqualTo("Tomates")
        assertThat(prefilled.getDoubleExtra(EditIngredientActivity.EXTRA_QTY, -1.0)).isEqualTo(450.0)
        assertThat(prefilled.getStringExtra(EditIngredientActivity.EXTRA_UNIT)).isEqualTo("g")
        assertThat(prefilled.getStringExtra(EditIngredientActivity.EXTRA_BARCODE)).isEqualTo("2720150")
        assertThat(prefilled.getBooleanExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, false)).isTrue()

        val prefilledMinimal = EditIngredientActivity.createPrefilledIntent(context, quantity = 0.0)
        assertThat(prefilledMinimal.hasExtra(EditIngredientActivity.EXTRA_QTY)).isFalse()
        assertThat(prefilledMinimal.hasExtra(EditIngredientActivity.EXTRA_BARCODE)).isFalse()

        val catalog = EditIngredientActivity.createCatalogIntent(
            context = context,
            name = "Lait",
            quantity = 2.0,
            unit = " L ",
            minThreshold = 1.0,
            packSize = 6.0,
            stockPolicy = StockPolicy.PERMANENT,
            locationId = 2L,
            supplementalInfo = "Lactel • 1 L",
            imageUri = "https://example.org/lait.jpg",
            isOrganic = true,
            barcode = "3596200056116",
            learnBarcode = false
        )
        assertThat(catalog.getStringExtra(EditIngredientActivity.EXTRA_NAME)).isEqualTo("Lait")
        assertThat(catalog.getDoubleExtra(EditIngredientActivity.EXTRA_THRESHOLD, -1.0)).isEqualTo(1.0)
        assertThat(catalog.getDoubleExtra(EditIngredientActivity.EXTRA_PACK_SIZE, -1.0)).isEqualTo(6.0)
        assertThat(catalog.getBooleanExtra(EditIngredientActivity.EXTRA_IS_ORGANIC, false)).isTrue()
        assertThat(catalog.getStringExtra(EditIngredientActivity.EXTRA_BARCODE)).isEqualTo("3596200056116")

        val catalogMinimal = EditIngredientActivity.createCatalogIntent(context = context, name = "Sel")
        assertThat(catalogMinimal.hasExtra(EditIngredientActivity.EXTRA_QTY)).isFalse()
        assertThat(catalogMinimal.hasExtra(EditIngredientActivity.EXTRA_IS_ORGANIC)).isFalse()

        val linked = EditIngredientActivity.createBarcodeLinkIntent(
            context = context,
            ingredientId = 42L,
            barcode = "5430002484518",
            learnBarcode = true,
            supplementalInfo = "450 g",
            imageUri = "https://example.org/skyr.jpg",
            isOrganic = true,
            quantity = 450.0,
            unit = "g"
        )
        assertThat(linked.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L)).isEqualTo(42L)
        assertThat(linked.getStringExtra(EditIngredientActivity.EXTRA_BARCODE)).isEqualTo("5430002484518")
        assertThat(linked.getBooleanExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, false)).isTrue()
        assertThat(linked.getBooleanExtra(EditIngredientActivity.EXTRA_IS_ORGANIC, false)).isTrue()
        assertThat(linked.getDoubleExtra(EditIngredientActivity.EXTRA_QTY, -1.0)).isEqualTo(450.0)

        val linkedMinimal = EditIngredientActivity.createBarcodeLinkIntent(context = context, ingredientId = 42L, quantity = 0.0)
        assertThat(linkedMinimal.hasExtra(EditIngredientActivity.EXTRA_BARCODE)).isFalse()
        assertThat(linkedMinimal.hasExtra(EditIngredientActivity.EXTRA_QTY)).isFalse()

        val blankStringsIntent = EditIngredientActivity.createCatalogIntent(
            context = context,
            name = "Eau",
            unit = "   ",
            stockPolicy = " ",
            supplementalInfo = " ",
            imageUri = " ",
            barcode = "   "
        )
        assertThat(blankStringsIntent.hasExtra(EditIngredientActivity.EXTRA_UNIT)).isFalse()
        assertThat(blankStringsIntent.hasExtra(EditIngredientActivity.EXTRA_BARCODE)).isFalse()
    }

    @Test
    fun selectBestOcrIngredientLine_prefersQuantityLettersLineAndIgnoresBarcodes() {
        assertThat(EditIngredientActivity.selectBestOcrIngredientLine(null)).isNull()
        assertThat(EditIngredientActivity.selectBestOcrIngredientLine("   ")).isNull()
        assertThat(EditIngredientActivity.selectBestOcrIngredientLine("3596200056116\nOK")).isNull()

        val withQty = "3596200056116\nBeurre doux\n250 g de beurre"
        assertThat(EditIngredientActivity.selectBestOcrIngredientLine(withQty))
            .isEqualTo("250 g de beurre")

        val withAccentedQty = "Épicerie\n2 œ"
        assertThat(EditIngredientActivity.selectBestOcrIngredientLine(withAccentedQty))
            .isEqualTo("2 œ")

        val textOnly = "AB\nLait entier bio"
        assertThat(EditIngredientActivity.selectBestOcrIngredientLine(textOnly))
            .isEqualTo("Lait entier bio")
    }

    @Test
    fun buildLocationPath_buildsHierarchyAndGuardsAgainstCycles() {
        val frigo = Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT)
        val bac = Location(id = 2L, name = "Bac légumes", parentId = 1L, type = LocationType.INGREDIENT)
        val sousBac = Location(id = 3L, name = "Carottes", parentId = 2L, type = LocationType.INGREDIENT)
        val all = listOf(frigo, bac, sousBac)

        assertThat(EditIngredientActivity.buildLocationPath(frigo, all)).isEqualTo("Frigo")
        assertThat(EditIngredientActivity.buildLocationPath(sousBac, all))
            .isEqualTo("Frigo > Bac légumes > Carottes")

        val cycleA = Location(id = 10L, name = "A", parentId = 11L, type = LocationType.INGREDIENT)
        val cycleB = Location(id = 11L, name = "B", parentId = 10L, type = LocationType.INGREDIENT)
        assertThat(EditIngredientActivity.buildLocationPath(cycleA, listOf(cycleA, cycleB)))
            .isEqualTo("B > A")
    }

    @Test
    fun stepperHybrid_calculatesStepsFormatsAndClampsAtZero() {
        assertThat(EditIngredientActivity.calculateQuantityStep("g")).isEqualTo(50.0)
        assertThat(EditIngredientActivity.calculateQuantityStep("ml")).isEqualTo(50.0)
        assertThat(EditIngredientActivity.calculateQuantityStep("cl")).isEqualTo(50.0)
        assertThat(EditIngredientActivity.calculateQuantityStep("pièce")).isEqualTo(1.0)
        assertThat(EditIngredientActivity.calculateQuantityStep("")).isEqualTo(1.0)

        assertThat(EditIngredientActivity.formatQuantity(1.0)).isEqualTo("1")
        assertThat(EditIngredientActivity.formatQuantity(250.0)).isEqualTo("250")
        assertThat(EditIngredientActivity.formatQuantity(1.5)).isEqualTo("1.5")
        assertThat(EditIngredientActivity.formatQuantity(0.25)).isEqualTo("0.25")
    }

    @Test
    fun accentedCharacters_preservedInIngredientAndParser() {
        val accentedIngredient = Ingredient(
            name = "Échalotes & Chicons à l'ail",
            quantity = 2.0,
            unit = "boîte (500 g)",
            supplementalInfo = "égréné & haché fin",
            description = "Acheté à l'épicerie fine de la côte d'Opale"
        )
        assertThat(accentedIngredient.name).isEqualTo("Échalotes & Chicons à l'ail")
        assertThat(accentedIngredient.unit).isEqualTo("boîte (500 g)")
        assertThat(accentedIngredient.supplementalInfo).isEqualTo("égréné & haché fin")
        assertThat(accentedIngredient.description).isEqualTo("Acheté à l'épicerie fine de la côte d'Opale")

        val parsed = IngredientParser.parse(
            "2 boîtes d'échalotes hachées (500 g)",
            customUnits = listOf("boîte", "boîtes")
        )
        assertThat(parsed.name).contains("échalotes")
        assertThat(parsed.unit).isEqualTo("boîtes")
    }

    @Test
    fun stockPolicyThresholdAndToBuyHelpers_coverEdgeCases() {
        assertThat(EditIngredientActivity.resolveDefaultStockPolicy(true, StockPolicy.GARDEN))
            .isEqualTo(StockPolicy.GARDEN)
        assertThat(EditIngredientActivity.resolveDefaultStockPolicy(true, "INVALID"))
            .isEqualTo(StockPolicy.PERMANENT)
        assertThat(EditIngredientActivity.resolveEffectiveMinThreshold(null)).isEqualTo(0.0)
        assertThat(EditIngredientActivity.resolveEffectiveMinThreshold("  ")).isEqualTo(0.0)
        assertThat(EditIngredientActivity.resolveEffectiveMinThreshold("-2")).isEqualTo(0.0)
        assertThat(EditIngredientActivity.resolveEffectiveMinThreshold("1,5")).isEqualTo(1.5)
        assertThat(EditIngredientActivity.shouldShowToBuyOption(null, StockPolicy.ON_DEMAND)).isTrue()
        assertThat(EditIngredientActivity.shouldShowToBuyOption("0", StockPolicy.GARDEN)).isTrue()
        assertThat(EditIngredientActivity.shouldShowToBuyOption("2,5", StockPolicy.ON_DEMAND)).isFalse()
        assertThat(EditIngredientActivity.shouldShowToBuyOption("0", StockPolicy.PERMANENT)).isFalse()
        assertThat(EditIngredientActivity.resolveDatePickerMaxDateMillis(StockPolicy.GARDEN)).isNotNull()
    }
}
