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

    @Test
    fun testBuildBarcodePrefill_WithCanonicalResolver_TranslatesForeignNamesAndPreservesOriginalInSupplemental() {
        val resolver = com.chefinventory.app.utils.CanonicalIngredientResolver(
            listOf(
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                    cleanName = "lasagnes",
                    multilingualNames = "lasagne, lasaña",
                    canonicalId = "en:lasagne"
                ),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                    cleanName = "café",
                    multilingualNames = "koffie, coffee",
                    canonicalId = "en:coffee"
                )
            )
        )

        // 1. Produit étranger avec marque absente du titre -> nom français + libellé original + marque + poids
        val lasagnaEs = com.chefinventory.app.model.OpenFoodFactsProduct(
            barcode = "8015602000466",
            productName = "Lasaña integral",
            brand = "A. Barbagallo Di Mauro srl",
            quantityStr = "250 g",
            imageUrl = "https://img/lasagna.jpg",
            isOrganic = true
        )
        val lasagnaPrefill = EditIngredientActivity.buildBarcodePrefill(lasagnaEs, resolver)!!
        assertWithMessage("Le nom espagnol doit être traduit en français canonique")
            .that(lasagnaPrefill.name)
            .isEqualTo("Lasagnes")
        assertWithMessage("Le libellé d'origine, la marque et la contenance doivent être conservés en info supplémentaire")
            .that(lasagnaPrefill.supplementalInfo)
            .isEqualTo("Lasaña integral • A. Barbagallo Di Mauro srl • 250 g")
        assertWithMessage("Le statut Bio doit être préservé")
            .that(lasagnaPrefill.isOrganic)
            .isTrue()

        // 2. Produit étranger dont la marque figure déjà dans le titre original -> ne duplique pas la marque
        val coffeeNl = com.chefinventory.app.model.OpenFoodFactsProduct(
            barcode = "5410138004866",
            productName = "Jacqmotte Koffie Moka 500GR",
            brand = "Jacqmotte",
            quantityStr = "500 g",
            imageUrl = "https://img/coffee.jpg"
        )
        val coffeePrefill = EditIngredientActivity.buildBarcodePrefill(coffeeNl, resolver)!!
        assertWithMessage("Le nom néerlandais doit être traduit en français canonique")
            .that(coffeePrefill.name)
            .isEqualTo("Café")
        assertWithMessage("La marque et le grammage redondant (500GR / 500 g) doivent être dédupliqués proprement (Variante A)")
            .that(coffeePrefill.supplementalInfo)
            .isEqualTo("Jacqmotte Koffie Moka • 500 g")

        // 3. Produit déjà en français avec resolver -> strictement inchangé
        val frenchProduct = com.chefinventory.app.model.OpenFoodFactsProduct(
            barcode = "5410013100003",
            productName = "Spa reine",
            brand = "spa",
            quantityStr = "1,5 l"
        )
        val frenchPrefill = EditIngredientActivity.buildBarcodePrefill(frenchProduct, resolver)!!
        assertWithMessage("Un produit déjà en français ne doit pas être modifié")
            .that(frenchPrefill.name)
            .isEqualTo("Spa reine")
        assertWithMessage("L'info supplémentaire d'un produit français reste inchangée")
            .that(frenchPrefill.supplementalInfo)
            .isEqualTo("1,5 l")

        // 4. Produit sans nom mais avec marque seule + resolver -> conserve la marque
        val brandOnly = com.chefinventory.app.model.OpenFoodFactsProduct(
            barcode = "12345678",
            productName = null,
            brand = "Delhaize"
        )
        val brandPrefill = EditIngredientActivity.buildBarcodePrefill(brandOnly, resolver)!!
        assertWithMessage("Un produit avec marque seule doit utiliser la marque comme nom")
            .that(brandPrefill.name)
            .isEqualTo("Delhaize")
        assertWithMessage("Aucune info supplémentaire dupliquée pour marque seule")
            .that(brandPrefill.supplementalInfo)
            .isNull()
    }

    @Test
    fun testDeduplicateLabelAndQuantity_CoversAllVarianteABranches() {
        // 1. Suffixe équivalent ("500GR" vs "500 g") -> retire suffixe, conserve "500 g" propre à droite
        assertWithMessage("500GR en suffixe doit être retiré au profit de 500 g")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("Jacqmotte Koffie Moka 500GR", "500 g"))
            .isEqualTo("Jacqmotte Koffie Moka" to "500 g")

        // 2. Variantes d'unités (grs, kg, ml, cl, dl, lt, virgule décimale)
        assertWithMessage("730grs en suffixe doit être retiré au profit de 730 g")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("Pain Complet - 730grs", "730 g"))
            .isEqualTo("Pain Complet" to "730 g")
        assertWithMessage("1,5LT en suffixe doit matcher 1.5 l")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("Eau Spa 1,5LT", "1.5 l"))
            .isEqualTo("Eau Spa" to "1.5 l")
        assertWithMessage("2kg en suffixe doit matcher 2 kg")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("Farine 2kg", "2 kg"))
            .isEqualTo("Farine" to "2 kg")
        assertWithMessage("330ml et 25cl et 5dl doivent être reconnus")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("Jus 330ml", "330 ml"))
            .isEqualTo("Jus" to "330 ml")
        assertWithMessage("cl normalisé")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("Soda 25CL", "25 cl"))
            .isEqualTo("Soda" to "25 cl")
        assertWithMessage("dl normalisé")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("Crème 5DL", "5 dl"))
            .isEqualTo("Crème" to "5 dl")

        // 3. Quantité équivalente au MILIEU du libellé -> omet qtyStr pour éviter toute répétition
        assertWithMessage("Quantité au milieu du titre doit omettre la répétition")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("Pack 500GR Moka", "500 g"))
            .isEqualTo("Pack 500GR Moka" to null)

        // 4. Quantité différente ou unité différente -> aucune suppression (anti-faux-positif)
        assertWithMessage("Valeur différente (250 g vs 500 g) ne doit pas être dédupliquée")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("Koffie 250GR", "500 g"))
            .isEqualTo("Koffie 250GR" to "500 g")
        assertWithMessage("Unité différente (500 ml vs 500 g) ne doit pas être dédupliquée")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("Lait 500ml", "500 g"))
            .isEqualTo("Lait 500ml" to "500 g")
        assertWithMessage("Aucune quantité dans le libellé -> inchangé")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("Lasaña integral", "250 g"))
            .isEqualTo("Lasaña integral" to "250 g")

        // 5. Cas limites : quantityStr null/vide, non-numérique, ou libellé constitué uniquement de la quantité
        assertWithMessage("quantityStr null retourne label et null")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("Koffie", null))
            .isEqualTo("Koffie" to null)
        assertWithMessage("quantityStr vide retourne label et null")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("Koffie", "   "))
            .isEqualTo("Koffie" to null)
        assertWithMessage("quantityStr non mesurable ('12 tranches') reste inchangé")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("Pain 12 tranches", "12 tranches"))
            .isEqualTo("Pain 12 tranches" to "12 tranches")
        assertWithMessage("Libellé uniquement égal à la quantité est vidé proprement")
            .that(EditIngredientActivity.deduplicateLabelAndQuantity("500GR", "500 g"))
            .isEqualTo("" to "500 g")
    }

    @Test
    fun testMergeSupplementalInfo_EnrichesBrandWithPackagingCapacityWithoutOverwritingUserData() {
        // 1. Champ vide -> prend le pré-remplissage complet
        assertWithMessage("Champ vide doit être rempli par le pré-remplissage OFF")
            .that(EditIngredientActivity.mergeSupplementalInfo("", "Campina • 500 ml"))
            .isEqualTo("Campina • 500 ml")

        // 2. Marque seule déjà saisie ("Campina") -> enrichie par "Campina • 500 ml"
        assertWithMessage("Une marque seule déjà saisie doit être enrichie par la contenance OFF")
            .that(EditIngredientActivity.mergeSupplementalInfo("Campina", "Campina • 500 ml"))
            .isEqualTo("Campina • 500 ml")

        // 3. Marque saisie + OFF ne fournit que la contenance ("500 ml") -> concatène " • 500 ml"
        assertWithMessage("Une contenance OFF seule doit compléter la marque déjà saisie")
            .that(EditIngredientActivity.mergeSupplementalInfo("Campina", "500 ml"))
            .isEqualTo("Campina • 500 ml")

        // 4. Note manuelle sans contenance -> préservée et enrichie uniquement de la contenance
        assertWithMessage("Une note manuelle sans contenance doit être préservée et complétée par la contenance")
            .that(EditIngredientActivity.mergeSupplementalInfo("Mon lait préféré", "Campina • 500 ml"))
            .isEqualTo("Mon lait préféré • 500 ml")

        // 5. Contenance déjà présente -> jamais écrasée
        assertWithMessage("Une contenance déjà renseignée par l'utilisateur ne doit jamais être écrasée")
            .that(EditIngredientActivity.mergeSupplementalInfo("Campina • 1 L", "Campina • 500 ml"))
            .isEqualTo("Campina • 1 L")

        // 6. Pré-remplissage vide ou identique -> inchangé
        assertWithMessage("Pré-remplissage vide conserve le texte existant")
            .that(EditIngredientActivity.mergeSupplementalInfo("Campina", null))
            .isEqualTo("Campina")
        assertWithMessage("Texte identique ne crée aucun doublon")
            .that(EditIngredientActivity.mergeSupplementalInfo("Campina", "Campina"))
            .isEqualTo("Campina")
    }

    @Test
    fun testToBuyOptionVisibilityAndResolution_OnlyForNonPermanentZeroOrBlankQuantity() {
        // Visibilité : ON_DEMAND et GARDEN à 0 ou vide -> visible
        assertWithMessage("ON_DEMAND à 0 doit afficher l'option 'À acheter'")
            .that(EditIngredientActivity.shouldShowToBuyOption("0", StockPolicy.ON_DEMAND))
            .isTrue()
        assertWithMessage("ON_DEMAND vide doit afficher l'option 'À acheter'")
            .that(EditIngredientActivity.shouldShowToBuyOption("", StockPolicy.ON_DEMAND))
            .isTrue()
        assertWithMessage("GARDEN à 0,0 doit afficher l'option 'À acheter'")
            .that(EditIngredientActivity.shouldShowToBuyOption("0,0", StockPolicy.GARDEN))
            .isTrue()

        // Visibilité : quantité > 0 ou PERMANENT -> masquée
        assertWithMessage("ON_DEMAND avec quantité > 0 ne doit pas afficher 'À acheter'")
            .that(EditIngredientActivity.shouldShowToBuyOption("1", StockPolicy.ON_DEMAND))
            .isFalse()
        assertWithMessage("PERMANENT à 0 est déjà en liste de courses -> case masquée")
            .that(EditIngredientActivity.shouldShowToBuyOption("0", StockPolicy.PERMANENT))
            .isFalse()

        // Persistance effective de toBuy
        assertWithMessage("Coché + ON_DEMAND + 0 -> toBuy = true")
            .that(EditIngredientActivity.resolveEffectiveToBuy(isChecked = true, quantity = 0.0, stockPolicy = StockPolicy.ON_DEMAND))
            .isTrue()
        assertWithMessage("Coché + ON_DEMAND + null -> toBuy = true")
            .that(EditIngredientActivity.resolveEffectiveToBuy(isChecked = true, quantity = null, stockPolicy = StockPolicy.ON_DEMAND))
            .isTrue()
        assertWithMessage("Coché + ON_DEMAND + quantité > 0 -> forcé à false")
            .that(EditIngredientActivity.resolveEffectiveToBuy(isChecked = true, quantity = 2.0, stockPolicy = StockPolicy.ON_DEMAND))
            .isFalse()
        assertWithMessage("Coché + PERMANENT + 0 -> forcé à false")
            .that(EditIngredientActivity.resolveEffectiveToBuy(isChecked = true, quantity = 0.0, stockPolicy = StockPolicy.PERMANENT))
            .isFalse()
        assertWithMessage("Décoché + ON_DEMAND + 0 -> false")
            .that(EditIngredientActivity.resolveEffectiveToBuy(isChecked = false, quantity = 0.0, stockPolicy = StockPolicy.ON_DEMAND))
            .isFalse()
    }

    @Test
    fun testBuildLocalBarcodeProduct_RoundTripsLosslesslyWithBuildBarcodePrefill() {
        // 1. Cas réel Bambaw (marque + contenance + photo + espaces dans le code-barres)
        val local = EditIngredientActivity.buildLocalBarcodeProduct(
            barcode = "540 7007 650477",
            name = "Lame De Rasoir",
            supplementalInfo = "Bambaw • 5 lames",
            imageUri = "content://photos/bambaw.jpg",
            isOrganic = false
        )
        assertWithMessage("Un code-barres valide doit produire une fiche locale")
            .that(local)
            .isNotNull()
        assertWithMessage("Le code-barres appris doit être normalisé sans espaces")
            .that(local!!.barcode)
            .isEqualTo("5407007650477")
        assertWithMessage("La marque et la contenance doivent être extraites proprement")
            .that(local.brand)
            .isEqualTo("Bambaw")
        assertWithMessage("La contenance doit être extraite")
            .that(local.quantityStr)
            .isEqualTo("5 lames")

        // Round-trip vers buildBarcodePrefill au scan suivant
        val prefill = EditIngredientActivity.buildBarcodePrefill(local)!!
        assertWithMessage("Le scan suivant doit restaurer le nom exact")
            .that(prefill.name)
            .isEqualTo("Lame De Rasoir")
        assertWithMessage("Le scan suivant doit restaurer marque • contenance sans perte ni doublon")
            .that(prefill.supplementalInfo)
            .isEqualTo("Bambaw • 5 lames")
        assertWithMessage("Le scan suivant doit restaurer la photo locale")
            .that(prefill.imageUrl)
            .isEqualTo("content://photos/bambaw.jpg")

        // 2. Info supplémentaire contenant uniquement une contenance ("250 g") ou uniquement une marque ("Bambaw")
        val qtyOnly = EditIngredientActivity.buildLocalBarcodeProduct("5407007650477", "Miel local", "250 g", null, true)!!
        assertWithMessage("Une pure contenance va dans quantityStr et pas dans brand")
            .that(qtyOnly.brand)
            .isNull()
        assertWithMessage("La contenance pure est conservée")
            .that(qtyOnly.quantityStr)
            .isEqualTo("250 g")
        assertWithMessage("Le drapeau Bio est préservé")
            .that(qtyOnly.isOrganic)
            .isTrue()

        val brandOnly = EditIngredientActivity.buildLocalBarcodeProduct("5407007650477", "Miel local", "Ferme Dupont", null, false)!!
        assertWithMessage("Une marque seule va dans brand")
            .that(brandOnly.brand)
            .isEqualTo("Ferme Dupont")
        assertWithMessage("quantityStr reste null si seule la marque est fournie")
            .that(brandOnly.quantityStr)
            .isNull()

        // 3. Garde-fous : code-barres vide ou nom vide -> null
        assertWithMessage("Code-barres vide -> null")
            .that(EditIngredientActivity.buildLocalBarcodeProduct("   ", "Miel", null, null, false))
            .isNull()
        assertWithMessage("Nom vide -> null")
            .that(EditIngredientActivity.buildLocalBarcodeProduct("5407007650477", "   ", null, null, false))
            .isNull()
    }

    @Test
    fun testMergeBarcodeIntoDescription_AppendsIdempotentlyWithoutDuplicating() {
        // 1. Description vide -> "EAN: 5407007650477" (espaces nettoyés)
        assertWithMessage("Une description vide doit recevoir la ligne EAN nettoyée")
            .that(EditIngredientActivity.mergeBarcodeIntoDescription("", "540 7007 650477"))
            .isEqualTo("EAN: 5407007650477")

        // 2. Description existante sans EAN -> ajoute sur une nouvelle ligne sans écraser les notes
        assertWithMessage("Les notes existantes doivent être préservées avant la ligne EAN")
            .that(EditIngredientActivity.mergeBarcodeIntoDescription("Acheté en magasin bio", "5407007650477"))
            .isEqualTo("Acheté en magasin bio\nEAN: 5407007650477")

        // 3. Déjà présent -> idempotent (aucun doublon)
        assertWithMessage("Un code-barres déjà présent ne doit pas être dupliqué")
            .that(EditIngredientActivity.mergeBarcodeIntoDescription("Acheté en magasin bio\nEAN: 5407007650477", "5407007650477"))
            .isEqualTo("Acheté en magasin bio\nEAN: 5407007650477")

        // 4. Code-barres vide ou null -> inchangé
        assertWithMessage("Un code-barres vide conserve la description telle quelle")
            .that(EditIngredientActivity.mergeBarcodeIntoDescription("Note libre", "   "))
            .isEqualTo("Note libre")

        // 5. Code vrac GS1 13 chiffres -> stocke le préfixe stable de 7 chiffres (2720150) dans Description et fiche locale
        assertWithMessage("Un code vrac 2720150006308 doit enregistrer le préfixe 7 chiffres dans Description")
            .that(EditIngredientActivity.mergeBarcodeIntoDescription("", "2720150006308"))
            .isEqualTo("EAN: 2720150")
        val vracLocal = EditIngredientActivity.buildLocalBarcodeProduct("2720150006308", "Pommes bio vrac", null, null, true)!!
        assertWithMessage("La fiche locale d'un produit vrac doit utiliser la clé 7 chiffres")
            .that(vracLocal.barcode)
            .isEqualTo("2720150")

        // 6. Rescan d'un nouveau code-barres -> remplace l'ancienne ligne EAN (et déduplique d'éventuelles multiples lignes EAN) en gardant les notes
        assertWithMessage("Un rescan doit remplacer l'ancienne ligne EAN et ne garder que la dernière")
            .that(
                EditIngredientActivity.mergeBarcodeIntoDescription(
                    "Acheté en magasin bio\nEAN: 1111111111111\nEAN: 2222222222222",
                    "5430002484518"
                )
            )
            .isEqualTo("Acheté en magasin bio\nEAN: 5430002484518")
        assertWithMessage("Sans note libre, un rescan remplace directement l'ancienne ligne EAN")
            .that(EditIngredientActivity.mergeBarcodeIntoDescription("EAN: 1111111111111", "5430002484518"))
            .isEqualTo("EAN: 5430002484518")
    }

    @Test
    fun testBuildBarcodePrefill_RespectsUserLanguagePriorityAndAvoidsEmmentalRapeToNavetBug() {
        val resolver = com.chefinventory.app.utils.CanonicalIngredientResolver(
            listOf(
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                    cleanName = "emmental",
                    canonicalId = "en:emmental",
                    multilingualNames = "Emmentaler"
                ),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                    cleanName = "navet",
                    canonicalId = "en:turnip",
                    multilingualNames = "meiraap, turnip, Rübe, naba, rape"
                ),
                com.chefinventory.app.model.OpenFoodFactsTaxonomy(
                    cleanName = "lasagnes",
                    canonicalId = "en:lasagne",
                    multilingualNames = "lasaña"
                )
            )
        )

        // 1. Utilisateur FR scannant "Emmental Râpé" (Bonneterre • 400 g) -> reste "Emmental Râpé" (jamais "Navet")
        val emmentalFr = com.chefinventory.app.model.OpenFoodFactsProduct(
            barcode = "3396410012345",
            productName = "Emmental Râpé",
            brand = "Bonneterre",
            quantityStr = "400 g"
        )
        val emmentalPrefill = EditIngredientActivity.buildBarcodePrefill(emmentalFr, resolver, targetLanguage = "fr")!!
        assertWithMessage("Emmental Râpé ne doit jamais être traduit en Navet via le faux ami italien 'rape'")
            .that(emmentalPrefill.name)
            .isEqualTo("Emmental Râpé")
        assertWithMessage("La marque et le poids doivent rester en info supplémentaire")
            .that(emmentalPrefill.supplementalInfo)
            .isEqualTo("Bonneterre • 400 g")

        // 2. Utilisateur IT scannant "Rape fresche" -> priorité à l'italien (pas de traduction forcée vers le français)
        val turnipsIt = com.chefinventory.app.model.OpenFoodFactsProduct(
            barcode = "8001234567890",
            productName = "Rape fresche",
            brand = "OrtoBio",
            quantityStr = "500 g"
        )
        val itPrefill = EditIngredientActivity.buildBarcodePrefill(turnipsIt, resolver, targetLanguage = "it")!!
        assertWithMessage("Un utilisateur italien doit conserver le nom italien sans traduction forcée en français")
            .that(itPrefill.name)
            .isEqualTo("Rape fresche")

        // 3. Utilisateur FR scannant "Lasaña integral" -> traduit en français "Lasagnes"
        val lasagnaEs = com.chefinventory.app.model.OpenFoodFactsProduct(
            barcode = "8015602000466",
            productName = "Lasaña integral",
            brand = "Barbagallo",
            quantityStr = "250 g"
        )
        val frPrefill = EditIngredientActivity.buildBarcodePrefill(lasagnaEs, resolver, targetLanguage = "fr")!!
        assertWithMessage("Un utilisateur français bénéficie toujours de la traduction canonique FR des produits étrangers")
            .that(frPrefill.name)
            .isEqualTo("Lasagnes")
    }
}
