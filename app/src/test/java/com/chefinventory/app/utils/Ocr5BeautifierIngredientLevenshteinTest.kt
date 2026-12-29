package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Test unitaire TDD d'isolation vérifiant la beautification des ingrédients par Levenshtein à l'Étape 5 ([Ocr5BeautifierIngredient]).
 */
class Ocr5BeautifierIngredientLevenshteinTest {

    private lateinit var vocabulary: OcrVocabulary

    @Before
    fun setUp() {
        OcrVocabularyLoader.clearCache()
        vocabulary = OcrVocabularyLoader.loadFromProjectResources()
    }

    @After
    fun tearDown() {
        OcrVocabularyLoader.clearCache()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyIngredients_FixesTypoedIngredientNamesWithLevenshteinAtStep5() {
        val input = listOf(
            "100 g de parmnesan",
            "200 g de courjete",
            "1 poireau",
            "Sel"
        )

        val offTaxonomy = listOf("courgette", "parmesan")
        val result = Ocr5BeautifierIngredient.beautifyIngredients(input, offTaxonomyList = offTaxonomy)

        assertWithMessage("La typo 'parmnesan' doit être corrigée en 'parmesan' à l'Étape 5")
            .that(result.any { it.contains("parmesan", ignoreCase = true) })
            .isTrue()

        assertWithMessage("La typo 'courjete' doit être corrigée en 'courgette' à l'Étape 5")
            .that(result.any { it.contains("courgette", ignoreCase = true) })
            .isTrue()

        assertWithMessage("Le mot valide 'poireau' doit rester inchangé")
            .that(result.any { it.contains("poireau", ignoreCase = true) })
            .isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyIngredients_MatchesTypoedWordAgainstOffTaxonomyList() {
        val input = listOf("1 petit pimnent")
        val offTaxonomy = listOf("piment", "piment d'Espelette", "piment doux")

        val result = Ocr5BeautifierIngredient.beautifyIngredients(input, offTaxonomyList = offTaxonomy)

        assertWithMessage("La typo 'pimnent' doit être corrigée en 'piment' depuis la liste de taxonomie OFF")
            .that(result)
            .containsExactly("1 petit piment")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyIngredients_ProtectsMorceauxFromLevenshteinOrmeauxSubstitution() {
        val input = listOf("200 g de poivrons rouges en conserve en gros morceaux")
        val offTaxonomy = listOf("ormeaux", "poivrons", "poivrons rouges")

        val result = Ocr5BeautifierIngredient.beautifyIngredients(input, offTaxonomyList = offTaxonomy)

        assertWithMessage("Le mot 'morceaux' doit être protégé contre la substitution Levenshtein vers 'ormeaux'")
            .that(result)
            .containsExactly("200 g de poivrons rouges en conserve en gros morceaux")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyIngredients_ProtectsPeauFromLevenshteinVeauSubstitution() {
        val input = listOf("400 g de filets de saumon sans peau")
        val offTaxonomy = listOf("veau", "saumon", "filet de saumon")

        val result = Ocr5BeautifierIngredient.beautifyIngredients(input, offTaxonomyList = offTaxonomy)

        assertWithMessage("Le mot 'peau' dans 'saumon sans peau' doit être protégé contre la substitution Levenshtein vers 'veau'")
            .that(result)
            .containsExactly("400 g de filets de saumon sans peau")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyIngredients_ProtectsCampagneFromLevenshteinChampagneSubstitution() {
        val input = listOf("200 g de pain de campagne")
        val offTaxonomy = listOf("champagne", "pain", "pain de campagne")

        val result = Ocr5BeautifierIngredient.beautifyIngredients(input, offTaxonomyList = offTaxonomy)

        assertWithMessage("Le mot 'campagne' dans 'pain de campagne' doit être protégé contre la substitution Levenshtein vers 'champagne'")
            .that(result)
            .containsExactly("200 g de pain de campagne")
    }

    /**
     * Vérifie que [Ocr5BeautifierIngredient.correctWordWithLevenshtein] protège un modificateur
     * au pluriel lorsque seul son singulier figure dans `allAdjectivesAndModifiers` (ligne 177).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCorrectWordWithLevenshtein_ProtectsPluralModifierViaSingularLookup() {
        val line = "200 g de tomates haches"
        val result = Ocr5BeautifierIngredient.correctWordWithLevenshtein(
            cleanedLine = line,
            word = "haches",
            fullDictionary = listOf("vaches", "tomates"),
            dictHashSet = setOf("VACHES", "TOMATES"),
            standaloneTrashWords = emptySet(),
            allAdjectivesAndModifiers = setOf("HACHE")
        )
        assertWithMessage("Le pluriel 'haches' doit être protégé via le singulier 'HACHE'")
            .that(result)
            .isEqualTo(line)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyIngredients_PreservesMidLineParentheticalCommentaryWithoutLevenshteinCorruption() {
        val input = listOf("120 g de surimi (poisson au goût de crabe) ou de véritable crabe")
        val offTaxonomy = listOf("surimi", "poisson", "moût", "crabe", "crabes")

        val result = Ocr5BeautifierIngredient.beautifyIngredients(input, offTaxonomyList = offTaxonomy)

        assertWithMessage("Le commentaire médian entre parenthèses doit rester intact (sans perte de parenthèses ni mutation goût -> moût)")
            .that(result)
            .containsExactly("120 g de surimi (poisson au goût de crabe) ou de véritable crabe")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyIngredients_ProtectsNonIngredientExclusionGoutFromMoutSubstitution() {
        val input = listOf("100 g de poisson au goût fumé")
        val offTaxonomy = listOf("poisson", "moût")

        val result = Ocr5BeautifierIngredient.beautifyIngredients(input, offTaxonomyList = offTaxonomy)

        assertWithMessage("Le mot 'goût' (non-ingrédient) ne doit pas être corrompu en 'moût' hors parenthèses")
            .that(result)
            .containsExactly("100 g de poisson au goût fumé")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCorrectWordWithLevenshtein_TrimsUnbalancedParenthesisBeforeDictionaryLookup() {
        val line = "120 g de (poisson frais"
        val result = Ocr5BeautifierIngredient.correctWordWithLevenshtein(
            cleanedLine = line,
            word = "(poisson",
            fullDictionary = listOf("poisson"),
            dictHashSet = setOf("POISSON"),
            standaloneTrashWords = emptySet(),
            allAdjectivesAndModifiers = emptySet()
        )

        assertWithMessage("Une parenthèse collée à un mot déjà connu du dictionnaire ne doit pas être mangée par Levenshtein")
            .that(result)
            .isEqualTo(line)
    }
}
