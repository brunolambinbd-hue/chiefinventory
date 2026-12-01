package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test

/**
 * Suite de tests unitaires dédiée 1-à-1 pour [Ocr4MergerIngredientSplitter].
 */
class Ocr4MergerIngredientSplitterTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitCombinedIngredients_DefaultArgumentsOverloadsAndBlankLine() {
        val result1 = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de farine", listOf("farine"))
        assertWithMessage("Un ingrédient unique '200 g de farine' ne doit pas être scindé")
            .that(result1)
            .containsExactly("200 g de farine")

        val result2 = Ocr4MergerIngredientSplitter.splitCombinedIngredients("   ", emptyList())
        assertWithMessage("Une ligne d'ingrédients vide doit retourner une liste vide")
            .that(result2)
            .isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitCombinedIngredients_ParenthesisAndPrefixNumbers() {
        val result = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de beurre (doux) 100 g de sucre", listOf("beurre", "sucre"))
        assertWithMessage("Les deux ingrédients combinés avec parenthèses doivent être scindés proprement")
            .that(result)
            .containsExactly("200 g de beurre (doux)", "100 g de sucre")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun `splitCombinedIngredients should use data driven modifiers and not split size adjectives`() {
        val result = Ocr4MergerIngredientSplitter.splitCombinedIngredients(
            "1 petite salade frisée",
            listOf("salade"),
            preparationModifiers = listOf("petite", "frisée")
        )
        assertWithMessage("L'adjectif de taille 'petite' ne doit pas séparer le nom de l'ingrédient")
            .that(result)
            .containsExactly("1 petite salade frisée")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitCombinedIngredients_ExhaustiveBranchCoverage() {
        val common = listOf("farine", "sucre", "beurre", "haché", "sel de Guérande", "poivre d'Espelette")

        // 1. Bullet symbol splits ('•', ' * ', ' - ')
        val bulletDot = Ocr4MergerIngredientSplitter.splitCombinedIngredients("• 200 g de farine • 100 g de sucre", common)
        assertWithMessage("Bullet • split").that(bulletDot).containsExactly("200 g de farine", "100 g de sucre").inOrder()

        val bulletStar = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de farine * 100 g de sucre", common)
        assertWithMessage("Bullet * split").that(bulletStar).containsExactly("200 g de farine", "100 g de sucre").inOrder()

        val bulletHyphen = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de farine - Votre Marché - 100 g de sucre", common)
        assertWithMessage("Bullet - split with votre marché noise filter").that(bulletHyphen).containsExactly("200 g de farine", "100 g de sucre").inOrder()

        // 2. Hyphen in parenthesis (not split as bullet)
        val hyphenParen = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de farine (type 55 - T55)", common)
        assertWithMessage("Hyphen in paren not split").that(hyphenParen).containsExactly("200 g de farine (type 55 - T55)")

        // 3. Seasoning phrases & Compound food names
        val seasoning = Ocr4MergerIngredientSplitter.splitCombinedIngredients("sel de Guérande", common)
        assertWithMessage("Seasoning phrase protected").that(seasoning).containsExactly("sel de Guérande")

        val seasoningPoivre = Ocr4MergerIngredientSplitter.splitCombinedIngredients("poivre d'Espelette", common)
        assertWithMessage("Seasoning poivre d' protected").that(seasoningPoivre).containsExactly("poivre d'Espelette")

        val seasoningPoivreDu = Ocr4MergerIngredientSplitter.splitCombinedIngredients("poivre du Sichuan", common)
        assertWithMessage("Seasoning poivre du protected").that(seasoningPoivreDu).containsExactly("poivre du Sichuan")

        val compoundFromage = Ocr4MergerIngredientSplitter.splitCombinedIngredients("fromage blanc 200g", common)
        assertWithMessage("Compound fromage protected").that(compoundFromage).containsExactly("fromage blanc 200g")

        val compoundHuile = Ocr4MergerIngredientSplitter.splitCombinedIngredients("huile de tournesol 2 c. à s.", common)
        assertWithMessage("Compound huile protected").that(compoundHuile).containsExactly("huile de tournesol 2 c. à s.")

        val compoundSauce = Ocr4MergerIngredientSplitter.splitCombinedIngredients("sauce tomate 100g", common)
        assertWithMessage("Compound sauce protected").that(compoundSauce).containsExactly("sauce tomate 100g")

        // 4. Prefix numbers stripping leaving blank line
        val prefixOnlyBlank = Ocr4MergerIngredientSplitter.splitCombinedIngredients("1 2 3 ", common)
        assertWithMessage("Prefix only blank line returns empty").that(prefixOnlyBlank).isEmpty()

        // 5. OffTaxonomyList & empty common keywords fallback
        val emptyKeywordsResult = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de farine", emptyList())
        assertWithMessage("Empty keywords returns line").that(emptyKeywordsResult).containsExactly("200 g de farine")

        val offTaxonomyResult = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de farine 100 g de sucre", emptyList(), offTaxonomyList = listOf("farine", "sucre"))
        assertWithMessage("OffTaxonomy ingredients split").that(offTaxonomyResult).containsExactly("200 g de farine", "100 g de sucre")

        // 6. Hache variants fallback (empty ingredientPreparationSuffixModifiers)
        val hacheSplit = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de boeuf haché 100 g de sucre", listOf("boeuf", "sucre"))
        assertWithMessage("Haché modifier split").that(hacheSplit).containsExactly("200 g de boeuf haché", "100 g de sucre")

        // 7. Inside parentheses match
        val insideParenSplit = Ocr4MergerIngredientSplitter.splitCombinedIngredients("200 g de beurre (fondu) 100 g de sucre", listOf("beurre", "sucre"))
        assertWithMessage("Inside paren split").that(insideParenSplit).containsExactly("200 g de beurre (fondu)", "100 g de sucre")
    }
}
