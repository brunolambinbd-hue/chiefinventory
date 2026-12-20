package com.chefinventory.app.ui.actvity

import com.chefinventory.app.model.StockPolicy
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test

/**
 * Tests unitaires vérifiant les valeurs par défaut de politique de stock et de seuil minimum
 * lors de la création/sauvegarde d'un ingrédient dans [EditIngredientActivity].
 */
class EditIngredientDefaultsTest {

    @Test
    fun testResolveDefaultStockPolicy_FreeAddDefaultsToOnDemand_CatalogDefaultsToPermanent() {
        assertWithMessage("Un ajout libre doit utiliser ON_DEMAND par défaut pour éviter de polluer la liste de courses")
            .that(EditIngredientActivity.resolveDefaultStockPolicy(hasCatalogExtras = false))
            .isEqualTo(StockPolicy.ON_DEMAND)

        assertWithMessage("Un ingrédient pré-rempli depuis le catalogue doit utiliser PERMANENT par défaut")
            .that(EditIngredientActivity.resolveDefaultStockPolicy(hasCatalogExtras = true))
            .isEqualTo(StockPolicy.PERMANENT)

        assertWithMessage("Une politique explicite valide doit toujours primer")
            .that(EditIngredientActivity.resolveDefaultStockPolicy(hasCatalogExtras = true, explicitStockPolicy = "on_demand"))
            .isEqualTo(StockPolicy.ON_DEMAND)

        assertWithMessage("Une politique explicite GARDEN doit être respectée")
            .that(EditIngredientActivity.resolveDefaultStockPolicy(hasCatalogExtras = false, explicitStockPolicy = "garden"))
            .isEqualTo(StockPolicy.GARDEN)

        assertWithMessage("Une politique explicite invalide doit retomber sur la valeur par défaut")
            .that(EditIngredientActivity.resolveDefaultStockPolicy(hasCatalogExtras = false, explicitStockPolicy = "UNKNOWN"))
            .isEqualTo(StockPolicy.ON_DEMAND)
    }

    @Test
    fun testResolveEffectiveMinThreshold_BlankReturnsZero_SupportsCommaAndClampsNegative() {
        assertWithMessage("Un seuil vide doit valoir 0.0 pour éviter un faux positif 'Stock bas' dès la création")
            .that(EditIngredientActivity.resolveEffectiveMinThreshold(""))
            .isEqualTo(0.0)

        assertWithMessage("Un seuil null ou espaces doit valoir 0.0")
            .that(EditIngredientActivity.resolveEffectiveMinThreshold("   "))
            .isEqualTo(0.0)

        assertWithMessage("Un seuil explicite entier doit être conservé")
            .that(EditIngredientActivity.resolveEffectiveMinThreshold("2"))
            .isEqualTo(2.0)

        assertWithMessage("Un seuil décimal avec virgule française ('0,5') doit être parsé en 0.5")
            .that(EditIngredientActivity.resolveEffectiveMinThreshold("0,5"))
            .isEqualTo(0.5)

        assertWithMessage("Un seuil négatif doit être ramené à 0.0")
            .that(EditIngredientActivity.resolveEffectiveMinThreshold("-3"))
            .isEqualTo(0.0)
    }

    @Test
    fun testExpirationDateFormattingAndConversion() {
        assertWithMessage("Une date nulle doit retourner une chaîne vide")
            .that(EditIngredientActivity.formatExpirationDate(null))
            .isEmpty()

        val ts = EditIngredientActivity.toStartOfDayMillis(2026, 6, 15) // 15 juillet 2026 (mois 0-indexé)
        assertWithMessage("La date doit être formatée en dd/MM/yyyy")
            .that(EditIngredientActivity.formatExpirationDate(ts))
            .isEqualTo("15/07/2026")
    }

    @Test
    fun testBuildBarcodePrefill_ExtractsNameQuantityUnitBrandAndPhotoUrl() {
        val product = com.chefinventory.app.model.OpenFoodFactsProduct(
            barcode = "3017620422003",
            productName = "Petits pois extra fins",
            brand = "Bonduelle",
            quantityStr = "500 g",
            imageUrl = "https://images.openfoodfacts.org/images/products/301/762/042/2003/front_fr.400.jpg"
        )
        val prefill = EditIngredientActivity.buildBarcodePrefill(product)
        assertWithMessage("Le produit scanné doit générer un pré-remplissage valide")
            .that(prefill)
            .isNotNull()
        assertWithMessage("Le nom du produit doit être extrait")
            .that(prefill!!.name)
            .isEqualTo("Petits pois extra fins")
        assertWithMessage("Un produit scanné démarre à quantité 1 (le poids net '500 g' va en info complémentaire)")
            .that(prefill.quantity)
            .isEqualTo(1.0)
        assertWithMessage("La marque et le poids net doivent figurer en information complémentaire")
            .that(prefill.supplementalInfo)
            .isEqualTo("Bonduelle • 500 g")
        assertWithMessage("L'URL de photo packaging Open Food Facts doit être transmise")
            .that(prefill.imageUrl)
            .isEqualTo("https://images.openfoodfacts.org/images/products/301/762/042/2003/front_fr.400.jpg")

        val brandInName = product.copy(productName = "Bonduelle petits pois", quantityStr = null, imageUrl = null)
        val prefillSameBrand = EditIngredientActivity.buildBarcodePrefill(brandInName)
        assertWithMessage("La marque déjà présente dans le nom ne doit pas être dupliquée")
            .that(prefillSameBrand!!.supplementalInfo)
            .isNull()
        assertWithMessage("Une image absente doit rester null")
            .that(prefillSameBrand.imageUrl)
            .isNull()

        val emptyProduct = com.chefinventory.app.model.OpenFoodFactsProduct(barcode = "0000000000000")
        assertWithMessage("Un produit sans nom ni marque doit retourner null")
            .that(EditIngredientActivity.buildBarcodePrefill(emptyProduct))
            .isNull()
    }

    @Test
    fun testResolveDatePickerMaxDateMillis_GardenCapsAtToday_DlcAllowsFuture() {
        val now = 1_797_590_000_000L

        assertWithMessage("Pour GARDEN (date de congélation), la date max doit être bornée à aujourd'hui")
            .that(EditIngredientActivity.resolveDatePickerMaxDateMillis(StockPolicy.GARDEN, now))
            .isEqualTo(now)

        assertWithMessage("Pour PERMANENT (DLC), les dates futures doivent rester autorisées (null)")
            .that(EditIngredientActivity.resolveDatePickerMaxDateMillis(StockPolicy.PERMANENT, now))
            .isNull()

        assertWithMessage("Pour ON_DEMAND (DLC), les dates futures doivent rester autorisées (null)")
            .that(EditIngredientActivity.resolveDatePickerMaxDateMillis(StockPolicy.ON_DEMAND, now))
            .isNull()
    }

    @Test
    fun testExtractBrandHint_ExtractsBrandAndIgnoresPureWeights() {
        assertWithMessage("Marque suivie d'un poids séparé par '•' doit extraire uniquement la marque")
            .that(EditIngredientActivity.extractBrandHint("La Bio Idea • 250 g"))
            .isEqualTo("La Bio Idea")

        assertWithMessage("Une marque seule doit être conservée")
            .that(EditIngredientActivity.extractBrandHint("Delhaize"))
            .isEqualTo("Delhaize")

        assertWithMessage("Une pure contenance ('500 g', '1,5 L') ne doit pas être prise pour une marque")
            .that(EditIngredientActivity.extractBrandHint("500 g"))
            .isEmpty()
        assertWithMessage("Une contenance en litres ne doit pas être prise pour une marque")
            .that(EditIngredientActivity.extractBrandHint("1,5 L"))
            .isEmpty()
        assertWithMessage("Une valeur vide ou nulle doit retourner une chaîne vide")
            .that(EditIngredientActivity.extractBrandHint(null))
            .isEmpty()
    }
}
