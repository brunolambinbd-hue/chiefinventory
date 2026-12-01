package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Test unitaire TDD d'isolation vérifiant le découpage de phrases par [Ocr4MergerSentenceSplitter]
 * sans jamais couper après une abréviation culinaire se terminant par un point ("th.", "c.", "temp.").
 */
class Ocr4MergerSentenceSplitterTest {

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
    fun testSplitIntoSentences_DoesNotSplitOnThermostatAbbreviationDot() {
        val block = "Préchauffer le four sur th. 7. Cuire 20 min."

        val sentences = Ocr4MergerSentenceSplitter.splitIntoSentences(block, vocabulary)

        assertWithMessage("Le découpage de phrases ne doit pas couper après 'th.' et doit produire 2 phrases")
            .that(sentences)
            .containsExactly(
                "Préchauffer le four sur th. 7.",
                "Cuire 20 min."
            )
            .inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitIntoSentences_DoesNotSplitOnSpoonAbbreviationDot() {
        val block = "Ajouter 2 c. à soupe de farine. Mélanger."

        val sentences = Ocr4MergerSentenceSplitter.splitIntoSentences(block, vocabulary)

        assertWithMessage("Le découpage de phrases ne doit pas couper après 'c.' et doit produire 2 phrases")
            .that(sentences)
            .containsExactly(
                "Ajouter 2 c. à soupe de farine.",
                "Mélanger."
            )
            .inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitIntoSentences_DoesNotSplitOnTemperatureAbbreviationDot() {
        val block = "Cuire à temp. 180°C. Servir chaud."

        val sentences = Ocr4MergerSentenceSplitter.splitIntoSentences(block, vocabulary)

        assertWithMessage("Le découpage de phrases ne doit pas couper après 'temp.' et doit produire 2 phrases")
            .that(sentences)
            .containsExactly(
                "Cuire à temp. 180°C.",
                "Servir chaud."
            )
            .inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitIntoSentences_PreservesFullThermostatNemsSentence() {
        val block = "Vous pouvez faire dorer les nems dans la friteuse (180) ou alors au four (préchauffé sur th. 7 - 210). Laissez reposer."

        val sentences = Ocr4MergerSentenceSplitter.splitIntoSentences(block, vocabulary)

        assertWithMessage("La consigne des nems au thermostat 'th. 7 - 210' ne doit pas être coupée après 'th.'")
            .that(sentences)
            .containsExactly(
                "Vous pouvez faire dorer les nems dans la friteuse (180) ou alors au four (préchauffé sur th. 7 - 210).",
                "Laissez reposer."
            )
            .inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSplitIntoSentences_HandlesEmptyAndBlankText() {
        assertWithMessage("Une chaîne vide doit retourner une liste vide")
            .that(Ocr4MergerSentenceSplitter.splitIntoSentences("", vocabulary))
            .isEmpty()

        assertWithMessage("Une chaîne d'espaces doit retourner une liste vide")
            .that(Ocr4MergerSentenceSplitter.splitIntoSentences("   ", vocabulary))
            .isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAtomicHelpers_Abbreviation_TransitiveVerb_NextContinuation_ParasiteVerbDot() {
        assertWithMessage("blank lastWord").that(Ocr4MergerSentenceSplitter.isAbbreviationWord("", listOf("c."))).isFalse()
        assertWithMessage("valid abbrev").that(Ocr4MergerSentenceSplitter.isAbbreviationWord("c.", listOf("c."))).isTrue()

        assertWithMessage("blank lastWordClean").that(Ocr4MergerSentenceSplitter.isTransitiveActionVerb("", listOf("couper"))).isFalse()
        assertWithMessage("ends with ez").that(Ocr4MergerSentenceSplitter.isTransitiveActionVerb("coupez", listOf("couper"))).isTrue()
        assertWithMessage("action verb match").that(Ocr4MergerSentenceSplitter.isTransitiveActionVerb("mélanger", listOf("mélanger"))).isTrue()

        assertWithMessage("blank nextS").that(Ocr4MergerSentenceSplitter.isNextSegmentContinuation("", listOf("le"))).isFalse()
        assertWithMessage("lowercase first char").that(Ocr4MergerSentenceSplitter.isNextSegmentContinuation("les oignons", listOf("les"))).isTrue()
        assertWithMessage("article connector match").that(Ocr4MergerSentenceSplitter.isNextSegmentContinuation("Les oignons", listOf("les"))).isTrue()
        assertWithMessage("uppercase non-connector is false").that(Ocr4MergerSentenceSplitter.isNextSegmentContinuation("Plongez les oignons", listOf("les"))).isFalse()

        assertWithMessage("transitive verb matches action verb").that(Ocr4MergerSentenceSplitter.isTransitiveActionVerb("couper", listOf("couper"))).isTrue()
        assertWithMessage("transitive verb no match").that(Ocr4MergerSentenceSplitter.isTransitiveActionVerb("couper", listOf("mélanger"))).isFalse()

        val parasiteBlock = "Mélangez. les ingrédients dans un bol."
        val sentences = Ocr4MergerSentenceSplitter.splitIntoSentences(parasiteBlock, vocabulary)
        assertWithMessage("Le point parasite après verbe transitif 'Mélangez.' suivi de 'les' doit être recollé")
            .that(sentences)
            .containsExactly("Mélangez les ingrédients dans un bol.")

        val noDotBlock = "Ajouter 2 c. à soupe de farine sans cuire"
        val noDotSentences = Ocr4MergerSentenceSplitter.splitIntoSentences(noDotBlock, vocabulary)
        assertWithMessage("no dot block").that(noDotSentences).containsExactly("Ajouter 2 c. à soupe de farine sans cuire")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExhaustiveSentenceSplitterBranchCoverage() {
        // 1. Line 63: stepActionKeywords filter length < 3
        val customVocab = vocabulary.copy(stepActionKeywords = listOf("a", "y", "mélanger"))

        // 2. Line 70: rawSplits with empty split from trailing space after dot
        val textWithEmptySplits = "Cuire.  . Servir.   "
        val resSplits = Ocr4MergerSentenceSplitter.splitIntoSentences(textWithEmptySplits, customVocab)
        assertThat(resSplits).containsAtLeast("Cuire.", "Servir.")

        // 3. Line 86: Parasite verb dot branch combinations
        val resNonTransitive = Ocr4MergerSentenceSplitter.splitIntoSentences("Recette facile. les oignons.", customVocab)
        assertThat(resNonTransitive).containsExactly("Recette facile.", "les oignons.").inOrder()

        val resNoContinuation = Ocr4MergerSentenceSplitter.splitIntoSentences("Mélangez. Servir chaud.", customVocab)
        assertThat(resNoContinuation).containsExactly("Mélangez.", "Servir chaud.").inOrder()

        val resContinuation = Ocr4MergerSentenceSplitter.splitIntoSentences("Mélangez. les ingrédients.", customVocab)
        assertThat(resContinuation).containsExactly("Mélangez les ingrédients.").inOrder()

        val resExclamationMark = Ocr4MergerSentenceSplitter.splitIntoSentences("Mélangez! les ingrédients.", customVocab)
        assertThat(resExclamationMark).containsExactly("Mélangez!", "les ingrédients.").inOrder()
    }
}
