package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite de tests unitaires dédiée 1-à-1 pour [RecipeMetadataParser1_BlockA_ServingsDiff].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeMetadataParser1_BlockA_ServingsDiffTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessServingsAndDifficulty_KcalDiffAndServings() {
        val results = RawSections()
        val rawLine = "250 kcal Facile Pour 4 personnes"
        val remaining = RecipeMetadataParser1_BlockA_ServingsDiff.processServingsAndDifficulty(rawLine, rawLine, results)

        assertWithMessage("Les kilocalories '250' doivent être extraites dans detectedKcal")
            .that(results.detectedKcal)
            .isEqualTo("250")

        assertWithMessage("La difficulté 'facile' doit être extraite dans detectedDifficulty")
            .that(results.detectedDifficulty)
            .isEqualTo("facile")

        assertWithMessage("Le nombre de portions '4' doit être extrait dans detectedServings")
            .that(results.detectedServings)
            .isEqualTo("4")

        assertWithMessage("La chaîne restante nettoyée doit être vide après extraction")
            .that(remaining)
            .isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessServingsAndDifficulty_StripsLeadingZerosFromKcal() {
        val results = RawSections()
        val rawLine = "0745 KCAL/POR."
        RecipeMetadataParser1_BlockA_ServingsDiff.processServingsAndDifficulty(rawLine, rawLine, results)

        assertWithMessage("Les zéros inutiles en début de valeur Kcal '0745' doivent être nettoyés en '745'")
            .that(results.detectedKcal)
            .isEqualTo("745")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessServingsAndDifficulty_PreservesDifficultyWordInInstructionSentences() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val results = RawSections()
        val continuationLine = "couteau bien aiguisé, c'est relativement facile mais il faut de la patience !"

        val remainingLine = RecipeMetadataParser1_BlockA_ServingsDiff.processServingsAndDifficulty(continuationLine, continuationLine, results, vocab)

        assertWithMessage("La difficulté 'facile' doit être extraite dans detectedDifficulty")
            .that(results.detectedDifficulty)
            .isEqualTo("facile")

        assertWithMessage("Le mot 'facile' ne doit PAS être supprimé de la ligne de continuation d'instruction")
            .that(remainingLine)
            .contains("facile")

        val resultsStandalone = RawSections()
        val metadataLine = "O 20 MIN + 30 MIN DE CUISSON FACILE O EEE"
        val remainingMetadataLine = RecipeMetadataParser1_BlockA_ServingsDiff.processServingsAndDifficulty(metadataLine, metadataLine, resultsStandalone, vocab)

        assertWithMessage("Sur un badge méta autonome, le mot 'FACILE' doit être supprimé de la ligne")
            .that(remainingMetadataLine)
            .doesNotContain("FACILE")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessServingsAndDifficulty_BlankWorkingLineWithIngrOrInstrHeaderInLine() {
        val resultsIngr = RawSections()
        val remainingIngr = RecipeMetadataParser1_BlockA_ServingsDiff.processServingsAndDifficulty(
            rawWorkingLine = "Pour 4 personnes",
            line = "Pour 4 personnes - Ingrédients",
            results = resultsIngr
        )
        assertWithMessage("Le nombre de portions '4' doit être extrait")
            .that(resultsIngr.detectedServings)
            .isEqualTo("4")

        assertWithMessage("Le reste de la ligne doit conserver l'en-tête 'ingrédients'")
            .that(remainingIngr)
            .isEqualTo("ingrédients")

        val resultsInstr = RawSections()
        val remainingInstr = RecipeMetadataParser1_BlockA_ServingsDiff.processServingsAndDifficulty(
            rawWorkingLine = "Pour 4 personnes",
            line = "Pour 4 personnes - Préparation",
            results = resultsInstr
        )
        assertWithMessage("Le nombre de portions '4' doit être extrait")
            .that(resultsInstr.detectedServings)
            .isEqualTo("4")

        assertWithMessage("Le reste de la ligne doit conserver l'en-tête 'préparation'")
            .that(remainingInstr)
            .isEqualTo("préparation")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessServingsAndDifficulty_AlreadySetAndUnaccentedHeaders() {
        val results = RawSections()
        results.detectedKcal = "300"
        results.detectedDifficulty = "moyen"
        results.detectedServings = "2"

        val line = "250 kcal Facile Pour 4 personnes"
        RecipeMetadataParser1_BlockA_ServingsDiff.processServingsAndDifficulty(line, line, results)

        assertWithMessage("Des kilocalories déjà renseignées '300' doivent être conservées")
            .that(results.detectedKcal)
            .isEqualTo("300")

        assertWithMessage("Une difficulté déjà renseignée 'moyen' doit être conservée")
            .that(results.detectedDifficulty)
            .isEqualTo("moyen")

        assertWithMessage("Un nombre de portions déjà renseigné '2' doit être conservé")
            .that(results.detectedServings)
            .isEqualTo("2")

        // Unaccented "ingredients" and "instructions"
        val resultsIngr = RawSections()
        val remainingIngr = RecipeMetadataParser1_BlockA_ServingsDiff.processServingsAndDifficulty(
            rawWorkingLine = "pour 4 personnes",
            line = "ingredients pour 4 personnes",
            results = resultsIngr
        )
        assertWithMessage("L'en-tête sans accent 'ingredients' doit être normalisé en 'ingrédients'")
            .that(remainingIngr)
            .isEqualTo("ingrédients")

        val resultsInstr = RawSections()
        val remainingInstr = RecipeMetadataParser1_BlockA_ServingsDiff.processServingsAndDifficulty(
            rawWorkingLine = "pour 4 personnes",
            line = "instructions pour 4 personnes",
            results = resultsInstr
        )
        assertWithMessage("L'en-tête 'instructions' doit être normalisé en 'préparation'")
            .that(remainingInstr)
            .isEqualTo("préparation")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testNormalizeDifficulty_ExhaustiveBranchCoverage() {
        val parser = RecipeMetadataParser1_BlockA_ServingsDiff

        assertWithMessage("null input returns null").that(parser.normalizeDifficulty(null)).isNull()
        assertWithMessage("blank input returns null").that(parser.normalizeDifficulty("   ")).isNull()
        assertWithMessage("'facile' returns 'facile'").that(parser.normalizeDifficulty("Très Facile")).isEqualTo("facile")
        assertWithMessage("'moyen' returns 'moyen'").that(parser.normalizeDifficulty("Moyen")).isEqualTo("moyen")
        assertWithMessage("'moyenne' returns 'moyen'").that(parser.normalizeDifficulty("Difficulté Moyenne")).isEqualTo("moyen")
        assertWithMessage("'difficile' returns 'difficile'").that(parser.normalizeDifficulty("Difficile")).isEqualTo("difficile")
        assertWithMessage("'diffcile' returns 'difficile'").that(parser.normalizeDifficulty("Diffcile")).isEqualTo("difficile")
        assertWithMessage("'expert' (unknown) returns 'expert'").that(parser.normalizeDifficulty("Expert")).isEqualTo("expert")
    }

    /**
     * Couvre le débordement `Int` sur un nombre de portions (`matchedNum == null`, ligne 53)
     * ainsi que le filtrage des marqueurs narratifs de moins de 2 caractères (`it.length >= 2 == false`, ligne 108).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testServingsOverflowAndShortNarrativeMarkerBranches() {
        val overflowResults = RawSections()
        val remaining = RecipeMetadataParser1_BlockA_ServingsDiff.processServingsAndDifficulty(
            rawWorkingLine = "Pour 99999999999999999999",
            line = "Pour 99999999999999999999",
            results = overflowResults
        )
        assertWithMessage("Un entier hors capacité Int ne doit pas être retenu comme nombre de portions")
            .that(overflowResults.detectedServings)
            .isNull()
        assertWithMessage("La ligne doit rester intacte lorsque le nombre de portions déborde Int")
            .that(remaining)
            .isEqualTo("Pour 99999999999999999999")

        val shortMarkerVocab = OcrVocabulary(ocrSentenceConjunctions = listOf("a"))
        assertWithMessage("Les marqueurs de < 2 caractères doivent être ignorés dans isNarrativeSentenceContext")
            .that(RecipeMetadataParser1_BlockA_ServingsDiff.isNarrativeSentenceContext("C'est facile", shortMarkerVocab))
            .isTrue()
    }
}
