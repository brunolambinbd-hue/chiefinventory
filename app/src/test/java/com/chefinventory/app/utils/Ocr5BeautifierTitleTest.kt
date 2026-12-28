package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test

/**
 * Test unitaire TDD d'isolation de niveau Étape 5 ([Ocr5BeautifierTitle]) vérifiant l'harmonisation
 * et la majusculation initiale en Sentence case des titres de recettes.
 */
class Ocr5BeautifierTitleTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyTitle_VariousTitleFormats_HarmonizesToSentenceCase() {
        val title1 = "SOUPE VERTE aux LÉGUMES D'HIVER ET AU ROQUEFORT"
        val title2 = "TARTE AUX POMMES ET AU MIEL"
        val title3 = "CANAPÉS GRECS AU PARMESAN"

        assertWithMessage("'SOUPE VERTE...' doit être harmonisé en Sentence case")
            .that(Ocr5BeautifierTitle.beautifyTitle(title1))
            .isEqualTo("Soupe verte aux légumes d'hiver et au roquefort")

        assertWithMessage("'TARTE AUX POMMES...' doit être harmonisé en Sentence case")
            .that(Ocr5BeautifierTitle.beautifyTitle(title2))
            .isEqualTo("Tarte aux pommes et au miel")

        assertWithMessage("'CANAPÉS GRECS...' doit être harmonisé en Sentence case")
            .that(Ocr5BeautifierTitle.beautifyTitle(title3))
            .isEqualTo("Canapés grecs au parmesan")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyTitle_NullEmptyAndPunctuationOnly_ReturnsOriginal() {
        assertWithMessage("Un titre null doit retourner null")
            .that(Ocr5BeautifierTitle.beautifyTitle(null))
            .isNull()

        assertWithMessage("Un titre vide doit retourner la chaîne vide")
            .that(Ocr5BeautifierTitle.beautifyTitle(""))
            .isEmpty()

        assertWithMessage("Un titre d'espaces doit retourner les espaces")
            .that(Ocr5BeautifierTitle.beautifyTitle("   "))
            .isEqualTo("   ")

        assertWithMessage("Un titre de ponctuation seule doit retourner la ponctuation")
            .that(Ocr5BeautifierTitle.beautifyTitle(":"))
            .isEqualTo(":")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyTitle_LevenshteinCorrectionAndPluralDiffOnly() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            titleKeywords = listOf("princesses", "pommes")
        )
        // 1. Single letter typo 'fprincesses' -> 'princesses'
        val repaired = Ocr5BeautifierTitle.beautifyTitle("Haricots fprincesses", vocab)
        assertWithMessage("Fautes d'impression de l'OCR 'fprincesses' -> 'princesses'").that(repaired).isEqualTo("Haricots princesses")

        // 2. Plural diff only 'pomme' vs 'pommes' -> 'pomme'
        val plural = Ocr5BeautifierTitle.beautifyTitle("Tarte aux pomme", vocab)
        assertWithMessage("Seule différence de pluriel -> conservé").that(plural).isEqualTo("Tarte aux pomme")

        // 3. Null vocabulary parameter call
        val autoVocab = Ocr5BeautifierTitle.beautifyTitle("haricots princesses", null)
        assertWithMessage("Appel avec vocabulaire null").that(autoVocab).isEqualTo("Haricots princesses")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyTitle_ExhaustivePatternAndWordMatchBranches() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            titleKeywords = listOf("princesses", "pommes")
        )

        // 1. Word with surrounding punctuation matching pattern
        val repairedPunct = Ocr5BeautifierTitle.beautifyTitle("Haricots -fprincesses-", vocab)
        assertWithMessage("Repaired with punctuation").that(repairedPunct).isEqualTo("Haricots -princesses-")

        // 2. Word with digits attached where word boundary Regex fails match
        val repairedNoMatch = Ocr5BeautifierTitle.beautifyTitle("Haricots fprincesses123", vocab)
        assertWithMessage("Unmatched word boundary pattern returns original word").that(repairedNoMatch).isEqualTo("Haricots fprincesses123")

        // 3. Word with dist = 0 (exact match)
        val exactMatch = Ocr5BeautifierTitle.beautifyTitle("Haricots princesses", vocab)
        assertWithMessage("Exact match dist = 0 returns word").that(exactMatch).isEqualTo("Haricots princesses")

        // 4. Word with dist > maxAllowed (completely different word)
        val diffWord = Ocr5BeautifierTitle.beautifyTitle("Haricots xzwyq", vocab)
        assertWithMessage("Different word dist > max returns word").that(diffWord).isEqualTo("Haricots xzwyq")

        // 5. Elided prefix (d') is stripped for Levenshtein lookup while preserved in output
        val elidedPrefixRepair = Ocr5BeautifierTitle.beautifyTitle("Haricots d'fprincesses", vocab)
        assertWithMessage("Elided prefix repair").that(elidedPrefixRepair).isEqualTo("Haricots d'princesses")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyTitle_PluralDifferenceOnly_DoesNotReplace() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            titleKeywords = listOf("pomme")
        )
        // Title has 'pommes' (plural), dictionary has 'pomme' (singular).
        // dist = 1 <= maxAllowed, but isPluralDiffOnly is true -> !isPluralDiffOnly is false (isRepairable = false).
        val pluralResult = Ocr5BeautifierTitle.beautifyTitle("Salade de pommes", vocab)
        assertWithMessage("Plural difference only does not replace").that(pluralResult).isEqualTo("Salade de pommes")
    }
}
