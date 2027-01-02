package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.utils.CanonicalIngredientResolver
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

        // normalizeMeasureUnit : gr, kg, ml, cl, dl
        assertThat(EditIngredientActivity.deduplicateLabelAndQuantity("Farine 500 gr", "500 g").first)
            .isEqualTo("Farine")
        assertThat(EditIngredientActivity.deduplicateLabelAndQuantity("Riz 1 kg", "1 kg").first)
            .isEqualTo("Riz")
        assertThat(EditIngredientActivity.deduplicateLabelAndQuantity("Huile 750 ml", "750 ml").first)
            .isEqualTo("Huile")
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
    fun barcodePrefillMergeAndLocalProductHelpers_coverEdgeCases() {
        // 1. buildBarcodePrefill : vide -> null, marque seule, langue étrangère vs non-fr, unité lt/grs/e
        assertThat(EditIngredientActivity.buildBarcodePrefill(OpenFoodFactsProduct(barcode = "123"))).isNull()
        val brandOnly = EditIngredientActivity.buildBarcodePrefill(
            OpenFoodFactsProduct(
                barcode = "123",
                productName = "   ",
                brand = " , Danone , Autre",
                quantityStr = "1 lt e",
                imageUrl = "   "
            )
        )
        assertThat(brandOnly?.name).isEqualTo("Danone")
        assertThat(brandOnly?.supplementalInfo).isEqualTo("1 lt")
        assertThat(brandOnly?.imageUrl).isNull()

        val resolver = CanonicalIngredientResolver(
            listOf(
                OpenFoodFactsTaxonomy(
                    id = 1L,
                    cleanName = "café",
                    multilingualNames = "koffie, coffee",
                    canonicalId = "en:coffee"
                )
            )
        )
        val foreignFr = EditIngredientActivity.buildBarcodePrefill(
            product = OpenFoodFactsProduct(
                barcode = "5410000000001",
                productName = "jacqmotte koffie 500grs",
                brand = "Jacqmotte",
                quantityStr = "500 g ℮",
                imageUrl = "https://example.org/cafe.jpg",
                isOrganic = true
            ),
            canonicalResolver = resolver,
            targetLanguage = "fr"
        )
        assertThat(foreignFr?.name).isEqualTo("Café")
        assertThat(foreignFr?.supplementalInfo).isEqualTo("Jacqmotte koffie • 500 g")
        assertThat(foreignFr?.imageUrl).isEqualTo("https://example.org/cafe.jpg")

        val foreignEn = EditIngredientActivity.buildBarcodePrefill(
            product = OpenFoodFactsProduct(
                barcode = "5410000000002",
                productName = "Koffie",
                brand = "BrandX",
                quantityStr = "250 gr"
            ),
            canonicalResolver = resolver,
            targetLanguage = "en"
        )
        assertThat(foreignEn?.name).isEqualTo("Koffie")
        assertThat(foreignEn?.supplementalInfo).isEqualTo("BrandX • 250 gr")

        // 2. deduplicateLabelAndQuantity : unités lt / grs / sans contenance / non-mesure
        val (lblLt, qtyLt) = EditIngredientActivity.deduplicateLabelAndQuantity("Lait 1 lt", "1 l")
        assertThat(lblLt).isEqualTo("Lait")
        assertThat(qtyLt).isEqualTo("1 l")
        val (lblNoQty, qtyNull) = EditIngredientActivity.deduplicateLabelAndQuantity("Lait 1 l", null)
        assertThat(lblNoQty).isEqualTo("Lait 1 l")
        assertThat(qtyNull).isNull()
        val (lblNonMeasure, qtyNonMeasure) = EditIngredientActivity.deduplicateLabelAndQuantity("Riz complet", "sachet")
        assertThat(lblNonMeasure).isEqualTo("Riz complet")
        assertThat(qtyNonMeasure).isEqualTo("sachet")

        // 3. mergeBarcodePrefill : champs déjà remplis vs vides
        val prefill = EditIngredientActivity.Companion.BarcodePrefill(
            name = "Café",
            quantity = null,
            unit = "g",
            supplementalInfo = "500 g",
            imageUrl = null,
            isOrganic = false
        )
        val mergedBlank = EditIngredientActivity.mergeBarcodePrefill(
            currentName = "",
            currentQuantity = "",
            currentUnit = "",
            currentSupplementalInfo = "",
            currentIsOrganic = true,
            prefill = prefill
        )
        assertThat(mergedBlank.name).isEqualTo("Café")
        assertThat(mergedBlank.quantity).isEmpty()
        assertThat(mergedBlank.unit).isEqualTo("g")
        assertThat(mergedBlank.isOrganic).isTrue()

        val mergedExisting = EditIngredientActivity.mergeBarcodePrefill(
            currentName = "Mon Café",
            currentQuantity = "2",
            currentUnit = "paquets",
            currentSupplementalInfo = "Bio",
            currentIsOrganic = false,
            prefill = prefill.copy(quantity = 1.0, unit = null)
        )
        assertThat(mergedExisting.name).isEqualTo("Mon Café")
        assertThat(mergedExisting.quantity).isEqualTo("2")
        assertThat(mergedExisting.unit).isEqualTo("paquets")

        // 4. mergeSupplementalInfo & extractBrandHint
        assertThat(EditIngredientActivity.mergeSupplementalInfo("Bio", null)).isEqualTo("Bio")
        assertThat(EditIngredientActivity.mergeSupplementalInfo("Bio • 500 g", "500 g")).isEqualTo("Bio • 500 g")
        assertThat(EditIngredientActivity.extractBrandHint(null)).isEmpty()
        assertThat(EditIngredientActivity.extractBrandHint("500 g")).isEmpty()
        assertThat(EditIngredientActivity.extractBrandHint("Lactel • 1 L")).isEqualTo("Lactel")

        // 5. resolveDefaultStockPolicy, resolveEffectiveMinThreshold, shouldShowToBuyOption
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

        // 6. buildLocalBarcodeProduct & mergeBarcodeIntoDescription
        assertThat(EditIngredientActivity.buildLocalBarcodeProduct(null, "Lait", null, null, false)).isNull()
        assertThat(EditIngredientActivity.buildLocalBarcodeProduct("3596200056116", "   ", null, null, false)).isNull()
        val onlyQtyProduct = EditIngredientActivity.buildLocalBarcodeProduct(
            barcode = "3596200056116",
            name = "Farine",
            supplementalInfo = "500 g",
            imageUri = "  ",
            isOrganic = false
        )
        assertThat(onlyQtyProduct?.brand).isNull()
        assertThat(onlyQtyProduct?.quantityStr).isEqualTo("500 g")
        assertThat(onlyQtyProduct?.imageUrl).isNull()

        val onlyBrandProduct = EditIngredientActivity.buildLocalBarcodeProduct(
            barcode = "3596200056116",
            name = "Farine",
            supplementalInfo = "Francine",
            imageUri = "https://example.org/farine.jpg",
            isOrganic = true
        )
        assertThat(onlyBrandProduct?.brand).isEqualTo("Francine")
        assertThat(onlyBrandProduct?.quantityStr).isNull()

        val multiSegProduct = EditIngredientActivity.buildLocalBarcodeProduct(
            barcode = "3596200056116",
            name = "Farine",
            supplementalInfo = "T55 • Francine • 1 kg",
            imageUri = null,
            isOrganic = false
        )
        assertThat(multiSegProduct?.brand).isEqualTo("T55 • Francine")
        assertThat(multiSegProduct?.quantityStr).isEqualTo("1 kg")

        assertThat(EditIngredientActivity.mergeBarcodeIntoDescription("Note", null)).isEqualTo("Note")
        assertThat(EditIngredientActivity.mergeBarcodeIntoDescription("Note", "---")).isEqualTo("Note")
        assertThat(EditIngredientActivity.mergeBarcodeIntoDescription("", "3596200056116"))
            .isEqualTo("EAN: 3596200056116")
        assertThat(EditIngredientActivity.mergeBarcodeIntoDescription("Note\nEAN: 111\n", "3596200056116"))
            .isEqualTo("Note\nEAN: 3596200056116")
    }

    @Test
    fun buildBarcodePrefillDeduplicateAndSupplemental_coverRemainingBranchCombinations() {
        val resolver = CanonicalIngredientResolver(
            listOf(
                OpenFoodFactsTaxonomy(
                    id = 1L,
                    cleanName = "café",
                    multilingualNames = "koffie, coffee"
                ),
                OpenFoodFactsTaxonomy(
                    id = 2L,
                    cleanName = "Lait",
                    multilingualNames = "melk"
                )
            )
        )

        // 1. Nom en majuscule déjà + foreignMatch dont frenchCanonicalName commence par une majuscule + marque déjà dans originalLabelNote
        val capitalizedForeign = EditIngredientActivity.buildBarcodePrefill(
            product = OpenFoodFactsProduct(
                barcode = "1",
                productName = "Campina Melk 1LT",
                brand = "Campina",
                quantityStr = "1 l"
            ),
            canonicalResolver = resolver,
            targetLanguage = "fr"
        )
        assertThat(capitalizedForeign?.name).isEqualTo("Lait")
        assertThat(capitalizedForeign?.supplementalInfo).isEqualTo("Campina Melk • 1 l")

        // 2. foreignMatch avec frenchCanonicalName en minuscule ("café" -> "Café")
        val lowercaseForeign = EditIngredientActivity.buildBarcodePrefill(
            product = OpenFoodFactsProduct(
                barcode = "2",
                productName = "koffie",
                brand = "L'Or",
                quantityStr = "250 grs"
            ),
            canonicalResolver = resolver,
            targetLanguage = "fr"
        )
        assertThat(lowercaseForeign?.name).isEqualTo("Café")
        assertThat(lowercaseForeign?.supplementalInfo).contains("L'Or")

        // 3. foreignMatch où deduplicateLabelAndQuantity vide complètement originalLabelNote
        val qtyOnlyLabel = EditIngredientActivity.deduplicateLabelAndQuantity("500 g", "500 g")
        assertThat(qtyOnlyLabel.first).isEmpty()
        assertThat(qtyOnlyLabel.second).isEqualTo("500 g")

        // 4. deduplicateLabelAndQuantity : unités gr / grs / lt, quantité non parsable, unité différente et mesure au milieu
        assertThat(EditIngredientActivity.deduplicateLabelAndQuantity("Farine 500GR", "500 g"))
            .isEqualTo("Farine" to "500 g")
        assertThat(EditIngredientActivity.deduplicateLabelAndQuantity("Farine 500GRS", "500 g"))
            .isEqualTo("Farine" to "500 g")
        assertThat(EditIngredientActivity.deduplicateLabelAndQuantity("Eau 1LT", "1 l"))
            .isEqualTo("Eau" to "1 l")
        assertThat(EditIngredientActivity.deduplicateLabelAndQuantity("Eau 500 ml", "500 g"))
            .isEqualTo("Eau 500 ml" to "500 g")
        assertThat(EditIngredientActivity.deduplicateLabelAndQuantity("Yaourts", "lot de 4"))
            .isEqualTo("Yaourts" to "lot de 4")
        assertThat(EditIngredientActivity.deduplicateLabelAndQuantity("Boîte 250 g", "500 g"))
            .isEqualTo("Boîte 250 g" to "500 g")
        assertThat(EditIngredientActivity.deduplicateLabelAndQuantity("Pack 500 g Bio", "500 g"))
            .isEqualTo("Pack 500 g Bio" to null)

        // 5. buildBarcodePrefill : foreignMatch avec même nom (originalLabelNote==null) et label vidé après déduplication
        val mockResolver = org.mockito.Mockito.mock(CanonicalIngredientResolver::class.java)
        org.mockito.kotlin.whenever(mockResolver.resolveForeignNameToFrench("Koffie")).thenReturn(
            com.chefinventory.app.utils.CanonicalMatch(
                canonicalId = "en:coffee",
                frenchCanonicalName = "Koffie",
                parentIds = emptySet()
            )
        )
        org.mockito.kotlin.whenever(mockResolver.resolveForeignNameToFrench("500 g")).thenReturn(
            com.chefinventory.app.utils.CanonicalMatch(
                canonicalId = "en:flour",
                frenchCanonicalName = "Farine",
                parentIds = emptySet()
            )
        )
        val sameForeign = EditIngredientActivity.buildBarcodePrefill(
            product = OpenFoodFactsProduct(barcode = "10", productName = "Koffie"),
            canonicalResolver = mockResolver,
            targetLanguage = "fr"
        )
        assertThat(sameForeign?.name).isEqualTo("Koffie")
        assertThat(sameForeign?.supplementalInfo).isNull()

        val blankDedupForeign = EditIngredientActivity.buildBarcodePrefill(
            product = OpenFoodFactsProduct(barcode = "11", productName = "500 g", quantityStr = "500 g"),
            canonicalResolver = mockResolver,
            targetLanguage = "fr"
        )
        assertThat(blankDedupForeign?.name).isEqualTo("Farine")
        assertThat(blankDedupForeign?.supplementalInfo).isEqualTo("500 g")

        // 6. mergeSupplementalInfo : même longueur et prefill sans mesure
        assertThat(EditIngredientActivity.mergeSupplementalInfo("Bio", "Bio")).isEqualTo("Bio")
        assertThat(EditIngredientActivity.mergeSupplementalInfo("Bio", "Local")).isEqualTo("Bio")
        assertThat(EditIngredientActivity.mergeSupplementalInfo("Bio", "Local • 500 g"))
            .isEqualTo("Bio • 500 g")
    }
}
