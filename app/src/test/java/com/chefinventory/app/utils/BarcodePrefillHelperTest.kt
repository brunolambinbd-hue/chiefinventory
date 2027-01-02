package com.chefinventory.app.utils

import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.kotlin.whenever

/**
 * Tests unitaires purs de [BarcodePrefillHelper] :
 * pré-remplissage Open Food Facts, traduction canonique, déduplication libellé/contenance,
 * fusion non destructive, extraction d'indice de marque, fiche locale et mise à jour `EAN:`.
 */
class BarcodePrefillHelperTest {

    @Test
    fun barcodePrefillMergeAndLocalProductHelpers_coverEdgeCases() {
        // 1. buildBarcodePrefill : vide -> null, marque seule, langue étrangère vs non-fr, unité lt/grs/e
        assertThat(BarcodePrefillHelper.buildBarcodePrefill(OpenFoodFactsProduct(barcode = "123"))).isNull()
        val brandOnly = BarcodePrefillHelper.buildBarcodePrefill(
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
        val foreignFr = BarcodePrefillHelper.buildBarcodePrefill(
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

        val foreignEn = BarcodePrefillHelper.buildBarcodePrefill(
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

        // 2. deduplicateLabelAndQuantity : unités gr/kg/ml/lt/grs / sans contenance / non-mesure
        assertThat(BarcodePrefillHelper.deduplicateLabelAndQuantity("Farine 500 gr", "500 g").first)
            .isEqualTo("Farine")
        assertThat(BarcodePrefillHelper.deduplicateLabelAndQuantity("Riz 1 kg", "1 kg").first)
            .isEqualTo("Riz")
        assertThat(BarcodePrefillHelper.deduplicateLabelAndQuantity("Huile 750 ml", "750 ml").first)
            .isEqualTo("Huile")
        val (lblLt, qtyLt) = BarcodePrefillHelper.deduplicateLabelAndQuantity("Lait 1 lt", "1 l")
        assertThat(lblLt).isEqualTo("Lait")
        assertThat(qtyLt).isEqualTo("1 l")
        val (lblNoQty, qtyNull) = BarcodePrefillHelper.deduplicateLabelAndQuantity("Lait 1 l", null)
        assertThat(lblNoQty).isEqualTo("Lait 1 l")
        assertThat(qtyNull).isNull()
        val (lblNonMeasure, qtyNonMeasure) = BarcodePrefillHelper.deduplicateLabelAndQuantity("Riz complet", "sachet")
        assertThat(lblNonMeasure).isEqualTo("Riz complet")
        assertThat(qtyNonMeasure).isEqualTo("sachet")

        // 3. mergeBarcodePrefill : champs déjà remplis vs vides + quantité entière/décimale/nulle
        val prefill = BarcodePrefill(
            name = "Café",
            quantity = null,
            unit = "g",
            supplementalInfo = "500 g",
            imageUrl = null,
            isOrganic = false
        )
        val mergedBlank = BarcodePrefillHelper.mergeBarcodePrefill(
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

        val mergedDecimal = BarcodePrefillHelper.mergeBarcodePrefill(
            currentName = "",
            currentQuantity = "",
            currentUnit = "",
            currentSupplementalInfo = "",
            prefill = prefill.copy(quantity = 1.5, unit = null)
        )
        assertThat(mergedDecimal.quantity).isEqualTo("1.5")
        assertThat(mergedDecimal.unit).isEmpty()

        val mergedExisting = BarcodePrefillHelper.mergeBarcodePrefill(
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
        assertThat(BarcodePrefillHelper.mergeSupplementalInfo("Bio", null)).isEqualTo("Bio")
        assertThat(BarcodePrefillHelper.mergeSupplementalInfo("Bio • 500 g", "500 g")).isEqualTo("Bio • 500 g")
        assertThat(BarcodePrefillHelper.extractBrandHint(null)).isEmpty()
        assertThat(BarcodePrefillHelper.extractBrandHint("500 g")).isEmpty()
        assertThat(BarcodePrefillHelper.extractBrandHint("Lactel • 1 L")).isEqualTo("Lactel")

        // 5. buildLocalBarcodeProduct & mergeBarcodeIntoDescription
        assertThat(BarcodePrefillHelper.buildLocalBarcodeProduct(null, "Lait", null, null, false)).isNull()
        assertThat(BarcodePrefillHelper.buildLocalBarcodeProduct("3596200056116", "   ", null, null, false)).isNull()
        val onlyQtyProduct = BarcodePrefillHelper.buildLocalBarcodeProduct(
            barcode = "3596200056116",
            name = "Farine",
            supplementalInfo = "500 g",
            imageUri = "  ",
            isOrganic = false
        )
        assertThat(onlyQtyProduct?.brand).isNull()
        assertThat(onlyQtyProduct?.quantityStr).isEqualTo("500 g")
        assertThat(onlyQtyProduct?.imageUrl).isNull()

        val onlyBrandProduct = BarcodePrefillHelper.buildLocalBarcodeProduct(
            barcode = "3596200056116",
            name = "Farine",
            supplementalInfo = "Francine",
            imageUri = "https://example.org/farine.jpg",
            isOrganic = true
        )
        assertThat(onlyBrandProduct?.brand).isEqualTo("Francine")
        assertThat(onlyBrandProduct?.quantityStr).isNull()

        val multiSegProduct = BarcodePrefillHelper.buildLocalBarcodeProduct(
            barcode = "3596200056116",
            name = "Farine",
            supplementalInfo = "T55 • Francine • 1 kg",
            imageUri = null,
            isOrganic = false
        )
        assertThat(multiSegProduct?.brand).isEqualTo("T55 • Francine")
        assertThat(multiSegProduct?.quantityStr).isEqualTo("1 kg")

        assertThat(BarcodePrefillHelper.mergeBarcodeIntoDescription("Note", null)).isEqualTo("Note")
        assertThat(BarcodePrefillHelper.mergeBarcodeIntoDescription("Note", "---")).isEqualTo("Note")
        assertThat(BarcodePrefillHelper.mergeBarcodeIntoDescription("", "3596200056116"))
            .isEqualTo("EAN: 3596200056116")
        assertThat(BarcodePrefillHelper.mergeBarcodeIntoDescription("Note\nEAN: 111\n", "3596200056116"))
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

        // 1. Nom en majuscule déjà + foreignMatch dont frenchCanonicalName commence par une majuscule
        val capitalizedForeign = BarcodePrefillHelper.buildBarcodePrefill(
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
        val lowercaseForeign = BarcodePrefillHelper.buildBarcodePrefill(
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

        // 3. deduplicateLabelAndQuantity : unités gr / grs / lt, quantité non parsable, unité différente et mesure au milieu
        assertThat(BarcodePrefillHelper.deduplicateLabelAndQuantity("500 g", "500 g"))
            .isEqualTo("" to "500 g")
        assertThat(BarcodePrefillHelper.deduplicateLabelAndQuantity("Farine 500GR", "500 g"))
            .isEqualTo("Farine" to "500 g")
        assertThat(BarcodePrefillHelper.deduplicateLabelAndQuantity("Farine 500GRS", "500 g"))
            .isEqualTo("Farine" to "500 g")
        assertThat(BarcodePrefillHelper.deduplicateLabelAndQuantity("Eau 1LT", "1 l"))
            .isEqualTo("Eau" to "1 l")
        assertThat(BarcodePrefillHelper.deduplicateLabelAndQuantity("Eau 500 ml", "500 g"))
            .isEqualTo("Eau 500 ml" to "500 g")
        assertThat(BarcodePrefillHelper.deduplicateLabelAndQuantity("Yaourts", "lot de 4"))
            .isEqualTo("Yaourts" to "lot de 4")
        assertThat(BarcodePrefillHelper.deduplicateLabelAndQuantity("Boîte 250 g", "500 g"))
            .isEqualTo("Boîte 250 g" to "500 g")
        assertThat(BarcodePrefillHelper.deduplicateLabelAndQuantity("Pack 500 g Bio", "500 g"))
            .isEqualTo("Pack 500 g Bio" to null)

        // 4. buildBarcodePrefill : foreignMatch avec même nom (originalLabelNote==null) et label vidé après déduplication
        val mockResolver = mock(CanonicalIngredientResolver::class.java)
        whenever(mockResolver.resolveForeignNameToFrench("Koffie")).thenReturn(
            CanonicalMatch(
                canonicalId = "en:coffee",
                frenchCanonicalName = "Koffie",
                parentIds = emptySet()
            )
        )
        whenever(mockResolver.resolveForeignNameToFrench("500 g")).thenReturn(
            CanonicalMatch(
                canonicalId = "en:flour",
                frenchCanonicalName = "Farine",
                parentIds = emptySet()
            )
        )
        val sameForeign = BarcodePrefillHelper.buildBarcodePrefill(
            product = OpenFoodFactsProduct(barcode = "10", productName = "Koffie"),
            canonicalResolver = mockResolver,
            targetLanguage = "fr"
        )
        assertThat(sameForeign?.name).isEqualTo("Koffie")
        assertThat(sameForeign?.supplementalInfo).isNull()

        val blankDedupForeign = BarcodePrefillHelper.buildBarcodePrefill(
            product = OpenFoodFactsProduct(barcode = "11", productName = "500 g", quantityStr = "500 g"),
            canonicalResolver = mockResolver,
            targetLanguage = "fr"
        )
        assertThat(blankDedupForeign?.name).isEqualTo("Farine")
        assertThat(blankDedupForeign?.supplementalInfo).isEqualTo("500 g")

        // 5. mergeSupplementalInfo : même longueur et prefill sans mesure
        assertThat(BarcodePrefillHelper.mergeSupplementalInfo("Bio", "Bio")).isEqualTo("Bio")
        assertThat(BarcodePrefillHelper.mergeSupplementalInfo("Bio", "Local")).isEqualTo("Bio")
        assertThat(BarcodePrefillHelper.mergeSupplementalInfo("Bio", "Local • 500 g"))
            .isEqualTo("Bio • 500 g")

        // 6. capitalizeFirstChar : chaîne vide, minuscule, majuscule
        assertThat(BarcodePrefillHelper.capitalizeFirstChar("")).isEmpty()
        assertThat(BarcodePrefillHelper.capitalizeFirstChar("café")).isEqualTo("Café")
        assertThat(BarcodePrefillHelper.capitalizeFirstChar("Café")).isEqualTo("Café")
    }
}
