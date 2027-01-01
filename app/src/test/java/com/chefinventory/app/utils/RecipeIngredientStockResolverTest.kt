package com.chefinventory.app.utils

import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.model.StockPolicy
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Tests unitaires de [RecipeIngredientStockResolver] couvrant les 3 états de stock
 * (`InStock`, `OutOfStockExisting`, `Missing`), la cohérence avec [CanonicalIngredientResolver]
 * et [MatchRecipeInventoryEngine], le garde-fou plats préparés et le départage multi-articles.
 */
class RecipeIngredientStockResolverTest {

    private fun buildSampleTaxonomy(): List<OpenFoodFactsTaxonomy> = listOf(
        OpenFoodFactsTaxonomy(
            cleanName = "lait",
            synonyms = "lait frais",
            multilingualNames = "milk, melk",
            canonicalId = "en:milk",
            parentsStr = "en:dairy"
        ),
        OpenFoodFactsTaxonomy(
            cleanName = "lait entier",
            canonicalId = "en:whole-milk",
            parentsStr = "en:milk"
        ),
        OpenFoodFactsTaxonomy(
            cleanName = "lait demi-écrémé",
            canonicalId = "en:semi-skimmed-milk",
            parentsStr = "en:milk"
        ),
        OpenFoodFactsTaxonomy(
            cleanName = "lasagnes",
            multilingualNames = "lasaña, lasagna",
            canonicalId = "en:lasagne",
            parentsStr = "en:pasta"
        ),
        OpenFoodFactsTaxonomy(
            cleanName = "spaghetti",
            canonicalId = "en:spaghetti",
            parentsStr = "en:pasta"
        ),
        OpenFoodFactsTaxonomy(
            cleanName = "mozzarella",
            canonicalId = "en:mozzarella",
            parentsStr = "en:cheese"
        ),
        OpenFoodFactsTaxonomy(
            cleanName = "oignon",
            synonyms = "oignons",
            canonicalId = "en:onion",
            parentsStr = "en:vegetable"
        ),
        OpenFoodFactsTaxonomy(
            cleanName = "beurre",
            canonicalId = "en:butter",
            parentsStr = "en:dairy"
        ),
        OpenFoodFactsTaxonomy(
            cleanName = "beurre de cacahuète",
            canonicalId = "en:peanut-butter",
            parentsStr = "en:nut"
        ),
        OpenFoodFactsTaxonomy(
            cleanName = "sel",
            synonyms = "sel fin",
            canonicalId = "en:salt"
        ),
        OpenFoodFactsTaxonomy(
            cleanName = "poivre",
            synonyms = "poivre noir",
            canonicalId = "en:pepper"
        )
    )

    @Test
    fun testResolve_ExactSynonymMultilingualParentAndDoubleLetterInStock() {
        val canonicalResolver = CanonicalIngredientResolver(buildSampleTaxonomy())
        val pantry = listOf(
            Ingredient(id = 1L, name = "Lasaña integral", quantity = 1.0, unit = "paquet"),
            Ingredient(id = 2L, name = "Lait entier", quantity = 2.0, unit = "L"),
            Ingredient(id = 3L, name = "Mozarella", quantity = 1.0, unit = "boule"),
            Ingredient(id = 4L, name = "Sel fin", quantity = 500.0, unit = "g")
        )
        val stockResolver = RecipeIngredientStockResolver(pantry, canonicalResolver)

        // Multilingue OFF : "lasagnes" couvert par "Lasaña integral"
        val lasagne = stockResolver.resolve("lasagnes")
        assertThat(lasagne).isInstanceOf(IngredientStockMatch.InStock::class.java)
        assertThat((lasagne as IngredientStockMatch.InStock).ingredient.id).isEqualTo(1L)

        // Hiérarchie parent sûr : "lait" couvert par "Lait entier"
        val lait = stockResolver.resolve("lait")
        assertThat(lait).isInstanceOf(IngredientStockMatch.InStock::class.java)
        assertThat((lait as IngredientStockMatch.InStock).ingredient.id).isEqualTo(2L)

        // Tolérance consonnes doublées : "mozzarella" couvert par "Mozarella"
        val mozza = stockResolver.resolve("mozzarella")
        assertThat(mozza).isInstanceOf(IngredientStockMatch.InStock::class.java)
        assertThat((mozza as IngredientStockMatch.InStock).ingredient.id).isEqualTo(3L)

        // Synonyme : "sel" couvert par "Sel fin"
        val sel = stockResolver.resolve("sel")
        assertThat(sel).isInstanceOf(IngredientStockMatch.InStock::class.java)
        assertThat((sel as IngredientStockMatch.InStock).ingredient.id).isEqualTo(4L)

        // Cache par libellé : second appel retourne la même instance
        assertThat(stockResolver.resolve("lasagnes")).isSameInstanceAs(lasagne)
    }

    @Test
    fun testResolve_DistinguishesOutOfStockExistingFromMissing() {
        val canonicalResolver = CanonicalIngredientResolver(buildSampleTaxonomy())
        val pantry = listOf(
            Ingredient(id = 10L, name = "Beurre", quantity = 0.0, unit = "g"),
            Ingredient(id = 11L, name = "Poivre noir", quantity = null, unit = "g"),
            Ingredient(id = 12L, name = "Spaghetti", quantity = 500.0, unit = "g")
        )
        val stockResolver = RecipeIngredientStockResolver(pantry, canonicalResolver)

        // Quantité 0 -> OutOfStockExisting pointe vers la fiche existante
        val beurre = stockResolver.resolve("beurre")
        assertThat(beurre).isInstanceOf(IngredientStockMatch.OutOfStockExisting::class.java)
        assertThat((beurre as IngredientStockMatch.OutOfStockExisting).ingredient.id).isEqualTo(10L)

        // Quantité null -> OutOfStockExisting pointe vers la fiche existante
        val poivre = stockResolver.resolve("poivre")
        assertThat(poivre).isInstanceOf(IngredientStockMatch.OutOfStockExisting::class.java)
        assertThat((poivre as IngredientStockMatch.OutOfStockExisting).ingredient.id).isEqualTo(11L)

        // Parent trop générique (en:pasta) bloqué -> "lasagnes" est Missing même avec "Spaghetti" en stock
        val lasagnes = stockResolver.resolve("lasagnes")
        assertThat(lasagnes).isEqualTo(IngredientStockMatch.Missing("Lasagnes"))

        // Terme étranger absent du garde-manger -> propose le nom canonique français capitalisé
        val melk = stockResolver.resolve("melk")
        assertThat(melk).isEqualTo(IngredientStockMatch.Missing("Lait"))

        // Libellé précis hors taxonomie -> conserve le libellé nettoyé et capitalisé
        val custom = stockResolver.resolve("  farine   de pois chiches ")
        assertThat(custom).isEqualTo(IngredientStockMatch.Missing("Farine de pois chiches"))

        // Entrée vide -> Missing("")
        assertThat(stockResolver.resolve("   ")).isEqualTo(IngredientStockMatch.Missing(""))
    }

    @Test
    fun testResolve_RejectsPreparedDishAndUnrelatedCompoundFalsePositives() {
        val canonicalResolver = CanonicalIngredientResolver(buildSampleTaxonomy())
        val pantry = listOf(
            Ingredient(id = 20L, name = "Soupe d'oignons maison", quantity = 2.0, unit = "bocal"),
            Ingredient(id = 21L, name = "Beurre de cacahuète", quantity = 1.0, unit = "pot")
        )
        val stockResolver = RecipeIngredientStockResolver(pantry, canonicalResolver)

        // "Soupe d'oignons maison" ne doit pas satisfaire "oignons"
        assertThat(stockResolver.resolve("oignons"))
            .isEqualTo(IngredientStockMatch.Missing("Oignons"))

        // "Beurre de cacahuète" (en:peanut-butter) ne doit pas satisfaire "beurre" (en:butter)
        assertThat(stockResolver.resolve("beurre"))
            .isEqualTo(IngredientStockMatch.Missing("Beurre"))
    }

    @Test
    fun testResolve_RanksInStockBeforeOutOfStockAndExactBeforeParent() {
        val canonicalResolver = CanonicalIngredientResolver(buildSampleTaxonomy())
        val pantry = listOf(
            Ingredient(id = 30L, name = "Lait", quantity = 0.0, unit = "L"),
            Ingredient(id = 31L, name = "Lait demi-écrémé", quantity = 3.0, unit = "L"),
            Ingredient(id = 32L, name = "Lait entier", quantity = 1.0, unit = "L"),
            Ingredient(id = 33L, name = "Lait frais", quantity = 1.0, unit = "L")
        )
        val stockResolver = RecipeIngredientStockResolver(pantry, canonicalResolver)

        val match = stockResolver.resolve("lait")
        assertThat(match).isInstanceOf(IngredientStockMatch.InStock::class.java)
        val inStock = match as IngredientStockMatch.InStock

        // "Lait frais" (qty > 0 + match canonique EXACT en:milk) passe avant les enfants en stock
        // ("Lait entier", "Lait demi-écrémé") et avant "Lait" à quantité 0
        assertThat(inStock.ingredient.id).isEqualTo(33L)
        assertThat(inStock.allMatches.map { it.id }).containsExactly(33L, 32L, 31L, 30L).inOrder()
    }

    @Test
    fun testResolve_TextFallbackWithoutCanonicalResolver() {
        val pantry = listOf(
            Ingredient(id = 40L, name = "Kalamansi frais", quantity = 4.0, unit = "pcs"),
            Ingredient(id = 41L, name = "Soupe de potiron", quantity = 1.0, unit = "L")
        )
        val stockResolver = RecipeIngredientStockResolver(pantry, canonicalResolver = null)

        val kalamansi = stockResolver.resolve("kalamansi")
        assertThat(kalamansi).isInstanceOf(IngredientStockMatch.InStock::class.java)
        assertThat((kalamansi as IngredientStockMatch.InStock).ingredient.id).isEqualTo(40L)

        // Garde-fou plats préparés actif même sans CanonicalIngredientResolver
        assertThat(stockResolver.resolve("potiron"))
            .isEqualTo(IngredientStockMatch.Missing("Potiron"))
    }

    @Test
    fun testResolve_HonorsGardenPermanentAndOnDemandPoliciesAndVisualStates() {
        val taxonomy = listOf(
            OpenFoodFactsTaxonomy(cleanName = "basilic", canonicalId = "en:basil"),
            OpenFoodFactsTaxonomy(cleanName = "courgette", synonyms = "courgettes", canonicalId = "en:courgette"),
            OpenFoodFactsTaxonomy(cleanName = "beurre", canonicalId = "en:butter"),
            OpenFoodFactsTaxonomy(cleanName = "lait", canonicalId = "en:milk")
        )
        val canonicalResolver = CanonicalIngredientResolver(taxonomy)
        val pantry = listOf(
            // En stock : GARDEN doit passer avant ON_DEMAND et PERMANENT -> AVAILABLE_GARDEN
            Ingredient(id = 50L, name = "Basilic", quantity = 1.0, stockPolicy = StockPolicy.ON_DEMAND),
            Ingredient(id = 51L, name = "Basilic", quantity = 2.0, stockPolicy = StockPolicy.PERMANENT),
            Ingredient(id = 52L, name = "Basilic", quantity = 1.0, stockPolicy = StockPolicy.GARDEN),
            // En stock non-jardin -> IN_STOCK
            Ingredient(id = 53L, name = "Lait", quantity = 1.0, stockPolicy = StockPolicy.PERMANENT),
            // Épuisé (qty == 0) : ON_DEMAND doit passer avant GARDEN -> DEPLETED_NO_RESTOCK
            Ingredient(id = 54L, name = "Courgettes", quantity = 0.0, stockPolicy = StockPolicy.GARDEN),
            Ingredient(id = 55L, name = "Courgettes", quantity = 0.0, stockPolicy = StockPolicy.ON_DEMAND),
            // Épuisé (qty == 0) PERMANENT -> MISSING_OR_OUT_OF_STOCK (prioritaire sur ON_DEMAND/GARDEN)
            Ingredient(id = 56L, name = "Beurre", quantity = 0.0, stockPolicy = StockPolicy.ON_DEMAND),
            Ingredient(id = 57L, name = "Beurre", quantity = 0.0, stockPolicy = StockPolicy.PERMANENT)
        )
        val stockResolver = RecipeIngredientStockResolver(pantry, canonicalResolver)

        // 1. Basilic : GARDEN > PERMANENT > ON_DEMAND + état AVAILABLE
        val basilic = stockResolver.resolve("basilic") as IngredientStockMatch.InStock
        assertThat(basilic.ingredient.id).isEqualTo(52L)
        assertThat(basilic.allMatches.map { it.id }).containsExactly(52L, 51L, 50L).inOrder()
        assertThat(basilic.visualState).isEqualTo(IngredientStockVisualState.AVAILABLE)

        // 2. Lait : PERMANENT en stock -> AVAILABLE
        val lait = stockResolver.resolve("lait") as IngredientStockMatch.InStock
        assertThat(lait.visualState).isEqualTo(IngredientStockVisualState.AVAILABLE)

        // 3. Courgettes : ON_DEMAND (0) > GARDEN (0) -> TO_BUY
        val courgettes = stockResolver.resolve("courgettes") as IngredientStockMatch.OutOfStockExisting
        assertThat(courgettes.ingredient.id).isEqualTo(55L)
        assertThat(courgettes.allMatches.map { it.id }).containsExactly(55L, 54L).inOrder()
        assertThat(courgettes.visualState).isEqualTo(IngredientStockVisualState.TO_BUY)

        // 4. Beurre : PERMANENT (0) > ON_DEMAND (0) -> TO_BUY
        val beurre = stockResolver.resolve("beurre") as IngredientStockMatch.OutOfStockExisting
        assertThat(beurre.ingredient.id).isEqualTo(57L)
        assertThat(beurre.allMatches.map { it.id }).containsExactly(57L, 56L).inOrder()
        assertThat(beurre.visualState).isEqualTo(IngredientStockVisualState.TO_BUY)

        // 5. Absent du garde-manger -> TO_BUY
        val safran = stockResolver.resolve("safran")
        assertThat(safran.visualState).isEqualTo(IngredientStockVisualState.TO_BUY)
    }

    @Test
    fun testEdgeCases_DefaultArgsBlankNamesBroadAncestorRejectionNonCanonicalFallbackAndForeignSuggestion() {
        // 1. Constructeur avec valeurs par défaut (L83) + ingrédient garde-manger au nom vidé par nettoyage (L125-126)
        val defaultResolver = RecipeIngredientStockResolver(
            listOf(
                Ingredient(id = 60L, name = "200 g", quantity = 1.0),
                Ingredient(id = 61L, name = "Farine", quantity = 1.0)
            )
        )
        assertThat(defaultResolver.resolve("farine")).isInstanceOf(IngredientStockMatch.InStock::class.java)
        // Requête non vide dont le nom nettoyé est vide (L180-181)
        assertThat(defaultResolver.computeMatch("200 g")).isEqualTo(IngredientStockMatch.Missing("200 g"))
        assertThat(defaultResolver.resolve("---")).isEqualTo(IngredientStockMatch.Missing("---"))

        // 2. Ancêtre générique rejeté (areMatchesEquivalent == false, L202) + repli nonCanonicalItems (L207-208) + traduction étrangère (L274, L276, L279)
        val taxonomy = listOf(
            OpenFoodFactsTaxonomy(cleanName = "huile végétale", canonicalId = "en:vegetable-oil"),
            OpenFoodFactsTaxonomy(cleanName = "huile d'olive", canonicalId = "en:olive-oil", parentsStr = "en:vegetable-oil"),
            OpenFoodFactsTaxonomy(cleanName = "kalamansi", canonicalId = "en:kalamansi"),
            OpenFoodFactsTaxonomy(cleanName = "lasagnes", canonicalId = "en:lasagne", multilingualNames = "lasaña")
        )
        val canonicalResolver = CanonicalIngredientResolver(taxonomy)
        val pantry = listOf(
            Ingredient(id = 70L, name = "Huile d'olive", quantity = 1.0),
            // Non résolu canoniquement (double 's' + mot non filtré "maison"), mais matché par repli texte replié
            Ingredient(id = 71L, name = "Kalamanssi maison", quantity = 2.0)
        )
        val stockResolver = RecipeIngredientStockResolver(pantry, canonicalResolver)

        // Ancêtre en:vegetable-oil présent dans byAncestorId mais non substituable -> Missing (L202 false)
        assertThat(stockResolver.resolve("huile végétale"))
            .isEqualTo(IngredientStockMatch.Missing("Huile végétale"))

        // Ingrédient requis canonique satisfait par nonCanonicalItems via TEXT_FALLBACK (L207-208)
        val kalamansiMatch = stockResolver.resolve("kalamansi")
        assertThat(kalamansiMatch).isInstanceOf(IngredientStockMatch.InStock::class.java)
        assertThat((kalamansiMatch as IngredientStockMatch.InStock).ingredient.id).isEqualTo(71L)

        // buildSuggestedName : nom étranger traduit (L274), raw blanc avec/sans canonicalMatch (L276, L279)
        assertThat(stockResolver.buildSuggestedName("lasaña", null)).isEqualTo("Lasagnes")
        assertThat(
            stockResolver.buildSuggestedName("   ", CanonicalMatch("en:lasagne", "lasagnes", emptySet()))
        ).isEqualTo("Lasagnes")
        assertThat(stockResolver.buildSuggestedName("   ", null)).isEmpty()
    }
}
