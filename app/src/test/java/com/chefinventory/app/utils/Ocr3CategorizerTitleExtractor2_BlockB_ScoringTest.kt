package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite de tests unitaires dédiée 1-à-1 pour [Ocr3CategorizerTitleExtractor2_BlockB_Scoring].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Ocr3CategorizerTitleExtractor2_BlockB_ScoringTest {

    private lateinit var vocabulary: OcrVocabulary

    @Before
    fun setUp() {
        vocabulary = OcrVocabularyLoader.loadFromProjectResources()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsBaseCandidate_ValidAndDisqualifiedCases() {
        // Valid candidate
        assertWithMessage("La ligne 'Salade de tomates' doit être qualifiée comme candidat titre valide")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Salade de tomates", vocabulary, null))
            .isTrue()

        // Disqualified by length/single-word without title keyword (< 2 words)
        assertWithMessage("Le mot unique 'Petit' (< 2 mots) doit être disqualifié")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Petit", vocabulary, null))
            .isFalse()

        // Disqualified by ending punctuation (., !, ?)
        assertWithMessage("Une ligne se terminant par un point '.' doit être disqualifiée")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Salade de tomates.", vocabulary, null))
            .isFalse()

        assertWithMessage("Une ligne se terminant par un point d'exclamation '!' doit être disqualifiée")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Salade de tomates!", vocabulary, null))
            .isFalse()

        assertWithMessage("Une ligne se terminant par un point d'interrogation '?' doit être disqualifiée")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Salade de tomates?", vocabulary, null))
            .isFalse()

        // Disqualified by invalid characters "("
        assertWithMessage("Une ligne contenant une parenthèse '(' doit être disqualifiée")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Salade (de tomates)", vocabulary, null))
            .isFalse()

        // Disqualified by quantity
        assertWithMessage("Une ligne contenant une quantité '200 g de tomates' doit être disqualifiée")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("200 g de tomates", vocabulary, null))
            .isFalse()

        // Disqualified by excluded keywords (length >= 5 and >= 2 words so not caught by length/single-word check)
        val customVocab = vocabulary.copy(excludedOcrKeywords = listOf("publicité commerciale"))
        assertWithMessage("Une ligne contenant le mot d'exclusion 'publicité commerciale' doit être disqualifiée")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Publicité commerciale", customVocab, null))
            .isFalse()

        // Empty excluded keywords
        val emptyExcludedVocab = vocabulary.copy(excludedOcrKeywords = emptyList())
        assertWithMessage("Un candidat valide sans mots d'exclusion doit être conservé")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Salade de tomates", emptyExcludedVocab, null))
            .isTrue()

        // Disqualified by personnes/portions (not starting with "pour ")
        assertWithMessage("La mention 'Recette 4 personnes' doit être disqualifiée des candidats titres")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Recette 4 personnes", vocabulary, null))
            .isFalse()

        assertWithMessage("La mention 'Recette 4 portions' doit être disqualifiée des candidats titres")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Recette 4 portions", vocabulary, null))
            .isFalse()

        // Disqualified by letter/digit counts
        assertWithMessage("Une ligne 'Ab 12' avec trop peu de lettres doit être disqualifiée")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Ab 12", vocabulary, null))
            .isFalse()

        assertWithMessage("Une ligne 'Salade 123' avec des nombres parasites doit être disqualifiée")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Salade 123", vocabulary, null))
            .isFalse()

        // Disqualified by sesame without accent and category header without connectors
        assertWithMessage("Le mot 'sesame' sans accent doit être disqualifié")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("sesame", vocabulary, null))
            .isFalse()

        val categoryVocab = vocabulary.copy(recipeCategoryHeaders = listOf("entrée | 1"))
        assertWithMessage("L'en-tête de catégorie sans connecteur 'Entrée froide' doit être disqualifié")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Entrée froide", categoryVocab, null))
            .isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testEvaluateScore_FullCriteriaCalculation() {
        val (score, details) = Ocr3CategorizerTitleExtractor2_BlockB_Scoring.evaluateScore(
            candidate = "Salade de tomates aux crevettes",
            vocabulary = vocabulary,
            recipeIngredientWords = setOf("tomates", "crevettes"),
            firstIngredientWord = "tomates"
        )

        assertWithMessage("Le score d'un candidat titre complet doit être supérieur à 50")
            .that(score)
            .isGreaterThan(50)

        assertWithMessage("Le détail explicatif du score doit mentionner les mots-clés de titre")
            .that(details)
            .contains("mots_clés_titre")

        assertWithMessage("Le détail explicatif du score doit mentionner les connecteurs de titre")
            .that(details)
            .contains("connecteurs_titre")

        assertWithMessage("Le détail explicatif du score doit mentionner le bonus de premier ingrédient")
            .that(details)
            .contains("premier_ingrédient")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testEvaluateScore_2DFontHeightBranchesAndFuzzyTitleKeywords() {
        val line2DLarge = OcrTextLine("Salade de tomates", top = 100, bottom = 250, left = 50, right = 400)
        val (_, detailsLarge) = Ocr3CategorizerTitleExtractor2_BlockB_Scoring.evaluateScore(
            candidate = "Salade de tomates",
            vocabulary = vocabulary,
            recipeIngredientWords = setOf("tomates"),
            firstIngredientWord = "tomates",
            lines2D = listOf(line2DLarge)
        )
        assertWithMessage("Large font 2D line (150px) gives +60 pts").that(detailsLarge).contains("hauteur_police_titre_2d")

        val line2DSmall = OcrTextLine("Salade de tomates", top = 100, bottom = 150, left = 50, right = 400)
        val (_, detailsSmall) = Ocr3CategorizerTitleExtractor2_BlockB_Scoring.evaluateScore(
            candidate = "Salade de tomates",
            vocabulary = vocabulary,
            recipeIngredientWords = setOf("tomates"),
            firstIngredientWord = "tomates",
            lines2D = listOf(line2DSmall)
        )
        assertWithMessage("Small font 2D line (50px) does not give font height bonus").that(detailsSmall).doesNotContain("hauteur_police_titre_2d")

        val line2DUnmatched = OcrTextLine("Unrelated 2D Line", top = 100, bottom = 250, left = 50, right = 400)
        val (_, detailsUnmatched) = Ocr3CategorizerTitleExtractor2_BlockB_Scoring.evaluateScore(
            candidate = "Salade de tomates",
            vocabulary = vocabulary,
            recipeIngredientWords = setOf("tomates"),
            firstIngredientWord = "tomates",
            lines2D = listOf(line2DUnmatched)
        )
        assertWithMessage("Unmatched 2D line does not give 2D bonus").that(detailsUnmatched).doesNotContain("hauteur_police_titre_2d")

        val customVocab = vocabulary.copy(titleKeywords = listOf("tarte"))
        val (_, detailsFuzzy) = Ocr3CategorizerTitleExtractor2_BlockB_Scoring.evaluateScore(
            candidate = "Tartes aux pommes",
            vocabulary = customVocab,
            recipeIngredientWords = setOf("pommes"),
            firstIngredientWord = "pommes"
        )
        assertWithMessage("Fuzzy title keyword 'tartes' -> 'tarte' gives +20 pts").that(detailsFuzzy).contains("mots_clés_titre_flou_lettrine")

        // Line 62: Category header without connectors with <= 3 words vs > 3 words
        val categoryVocab = vocabulary.copy(recipeCategoryHeaders = listOf("entrée | 1"), ingredientPreparationModifiers = listOf("haché"))
        assertWithMessage("Category header <= 3 words is disqualified").that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Entrée froide", categoryVocab, null)).isFalse()
        assertWithMessage("Category header > 3 words is not disqualified").that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Entrée froide pour toute la famille", categoryVocab, null)).isTrue()

        // Line 80: Modifier only & sesame without title keyword
        assertWithMessage("Modifier only 'Haché' without title keyword is disqualified").that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Haché finement", categoryVocab, null)).isFalse()
        assertWithMessage("Sesame without title keyword is disqualified").that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Graines de sesame", categoryVocab, null)).isFalse()

        // Line 209: title connectors with startsWith vs contains
        val (_, detailsStartsWith) = Ocr3CategorizerTitleExtractor2_BlockB_Scoring.evaluateScore("Aux crevettes et au poulet", vocabulary, setOf("crevettes", "poulet"), "crevettes")
        assertWithMessage("Title connector starting with 'Aux ' gives connector bonus").that(detailsStartsWith).contains("connecteurs_titre")

        // Lines 61, 63, 65: Disqualifying endings (!, ?, .), number start, and parentheses/brackets
        assertWithMessage("Ending with ! is disqualified").that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Tarte aux pommes !", vocabulary, null)).isFalse()
        assertWithMessage("Ending with ? is disqualified").that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Tarte aux pommes ?", vocabulary, null)).isFalse()
        assertWithMessage("Ending with . is disqualified").that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Tarte aux pommes.", vocabulary, null)).isFalse()
        assertWithMessage("Number start is disqualified").that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("1 Tarte aux pommes", vocabulary, null)).isFalse()
        assertWithMessage("Parentheses are disqualified").that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Tarte (aux pommes)", vocabulary, null)).isFalse()
        assertWithMessage("Brackets are disqualified").that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Tarte [maison]", vocabulary, null)).isFalse()

        // Line 32: Fuzzy keyword dist > 2 with long keyword
        val longKwVocab = vocabulary.copy(titleKeywords = listOf("artichautxxxx"))
        val (_, detailsLongKw) = Ocr3CategorizerTitleExtractor2_BlockB_Scoring.evaluateScore("Artichautyyyy aux pommes", longKwVocab, setOf("pommes"), "pommes")
        assertWithMessage("Fuzzy dist > 2 does not give bonus").that(detailsLongKw).doesNotContain("mots_clés_titre_flou_lettrine")
    }

    /**
     * Vérifie que les mots-clés de prix accentués ou non ("Bon marché", "Budget raisonnable", "Très cher")
     * sont effectivement disqualifiés par [Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate]
     * et que les mots-clés de titre au pluriel ("Tartes", "Gâteaux") reconnaissent leur singulier.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testPriceDisqualificationAndPluralTitleKeywordNormalization() {
        val priceVocab = vocabulary.copy(
            priceCategoriesLow = listOf("bon marché", "très économique"),
            priceCategoriesMedium = listOf("budget raisonnable"),
            priceCategoriesHigh = listOf("très cher"),
            priceTitleKeywords = listOf("coût", "   "),
            titleScoringConnectors = listOf("de", "d'", "d’")
        )
        assertWithMessage("Exact accented price label must be disqualified")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Bon marché", priceVocab, null)).isFalse()
        assertWithMessage("Unaccented uppercase price prefix must be disqualified")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("TRES ECONOMIQUE rapide", priceVocab, null)).isFalse()
        assertWithMessage("Price suffix must be disqualified")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Menu très cher", priceVocab, null)).isFalse()
        assertWithMessage("Medium price label must be disqualified")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Budget raisonnable", priceVocab, null)).isFalse()
        assertWithMessage("Regular recipe title must remain a valid candidate")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Tarte aux pommes", priceVocab, null)).isTrue()
        assertWithMessage("Title with typographic apostrophe connector must remain a valid candidate")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Tarte d’automne aux pommes", priceVocab, null)).isTrue()

        val pluralKwVocab = vocabulary.copy(
            titleKeywords = listOf("Tartes", "Gâteaux"),
            ingredientPreparationModifiers = listOf("doré")
        )
        assertWithMessage("Plural keyword 'Tartes' must match singular 'Tarte' even with sesame")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Tarte au sésame", pluralKwVocab, null)).isTrue()
        assertWithMessage("Plural keyword 'Gâteaux' must match singular 'Gâteau' even with modifier")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Gâteau doré au miel", pluralKwVocab, null)).isTrue()
        val singularKwVocab = vocabulary.copy(
            titleKeywords = listOf("Gâteau"),
            ingredientPreparationModifiers = listOf("doré")
        )
        assertWithMessage("Singular keyword 'Gâteau' must match plural 'Gâteaux' even with modifier")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Gâteaux dorés au miel", singularKwVocab, null)).isTrue()

        val (_, detailsPlural) = Ocr3CategorizerTitleExtractor2_BlockB_Scoring.evaluateScore(
            candidate = "Gâteau au miel",
            vocabulary = pluralKwVocab,
            recipeIngredientWords = setOf("miel"),
            firstIngredientWord = "miel",
            candidateLineIndex = 0
        )
        assertWithMessage("Top-of-card bonus (+30) must apply when plural keyword matches singular title")
            .that(detailsPlural).contains("position_initiale_haut_fiche")
    }

    /**
     * Teste unitairement [Ocr3CategorizerTitleExtractor2_BlockB_Scoring.containsTitleKeyword] :
     * correspondance exacte insensible à la casse/accents, pluriels `S`/`X` dans les deux sens,
     * mots composés avec trait d'union, élision avec apostrophe, protection contre les faux positifs
     * en sous-chaîne et entrées vides.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testContainsTitleKeyword_ExactPluralsHyphensAndNoSubstringFalsePositives() {
        assertWithMessage("Exact match ignoring case and accents")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.containsTitleKeyword("Velouté de potiron", listOf("veloute")))
            .isTrue()
        assertWithMessage("Plural keyword (-s) matches singular candidate")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.containsTitleKeyword("Tarte au citron", listOf("Tartes")))
            .isTrue()
        assertWithMessage("Plural keyword (-x) matches singular candidate")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.containsTitleKeyword("Gâteau au chocolat", listOf("Gâteaux")))
            .isTrue()
        assertWithMessage("Singular keyword matches plural (-s) candidate")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.containsTitleKeyword("Tartes aux pommes", listOf("tarte")))
            .isTrue()
        assertWithMessage("Singular keyword matches plural (-x) candidate")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.containsTitleKeyword("Gâteaux au miel", listOf("gâteau")))
            .isTrue()
        assertWithMessage("Hyphenated keyword 'saint-jacques' stays a single token")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.containsTitleKeyword("Noix de Saint-Jacques poêlées", listOf("saint-jacques")))
            .isTrue()
        assertWithMessage("Apostrophe splits 'd'artichauts' so 'artichaut' matches")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.containsTitleKeyword("Salade d'artichauts", listOf("artichaut")))
            .isTrue()
        assertWithMessage("Keyword 'nems' must NOT match inside 'finement'")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.containsTitleKeyword("Haché finement", listOf("nems")))
            .isFalse()
        assertWithMessage("Keyword 'blé' must NOT match inside 'raisonnable'")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.containsTitleKeyword("Budget raisonnable", listOf("blé")))
            .isFalse()
        assertWithMessage("Blank candidate returns false")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.containsTitleKeyword("   ", listOf("tarte")))
            .isFalse()
        assertWithMessage("Empty keywords list returns false")
            .that(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.containsTitleKeyword("Tarte aux pommes", emptyList()))
            .isFalse()
    }
}
