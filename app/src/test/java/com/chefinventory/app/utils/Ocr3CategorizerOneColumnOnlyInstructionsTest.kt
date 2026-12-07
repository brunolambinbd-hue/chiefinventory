package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Test unitaire TDD d'isolation de [Ocr3CategorizerOneColumnOnlyInstructions] (Lecteur 3 : 1 colonne, instructions seules).
 */
class Ocr3CategorizerOneColumnOnlyInstructionsTest {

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
    fun testOneColumnOnlyInstructions_ExtractsImpliedIngredientsForPantry() {
        val lines = listOf(
            "Faites revenir 200 g de poulet dans 2 c. à soupe d'huile d'olive pendant 10 min.",
            "Servez bien chaud."
        )

        val isNarrative = Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(lines, vocabulary)
        assertThat(isNarrative).isTrue()

        val sections = Ocr3CategorizerOneColumnOnlyInstructions.categorizeNarrativeRecipe(lines, vocabulary)
        assertThat(sections.rawInstructionsList).hasSize(2)
        assertThat(sections.rawIngredientsList).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsNarrativeInstructionOnlyRecipe_ExhaustiveBranchCoverage() {
        assertWithMessage("Ocr3CategorizerOneColumnOnlyInstructions doit générer une représentation textuelle valide")
            .that(Ocr3CategorizerOneColumnOnlyInstructions.toString())
            .contains("Ocr3CategorizerOneColumnOnlyInstructions")

        // 1. Empty lines -> false
        assertWithMessage("Une liste de lignes vide ne doit pas être qualifiée de recette narrative")
            .that(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(emptyList(), vocabulary))
            .isFalse()

        // 2. Explicit ingredients header -> false
        val linesWithIngrHeader = listOf("INGRÉDIENTS", "200 g de poulet", "Faites revenir le poulet")
        assertWithMessage("Une fiche avec en-tête d'ingrédients explicite ne doit pas être narrative")
            .that(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesWithIngrHeader, vocabulary))
            .isFalse()

        // 3. Instruction header with quantified ingredient -> false (Type 1)
        val linesWithInstAndIngr = listOf("INSTRUCTIONS", "200 g de poulet", "Faites revenir le poulet")
        assertWithMessage("Une fiche avec en-tête d'instructions et ingrédient quantifié doit retourner faux")
            .that(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesWithInstAndIngr, vocabulary))
            .isFalse()

        // 4. Bottom ingredient list ("POUR 4 PERSONNES") -> false (Type 4)
        val linesWithBottomList = listOf("Soupe de légumes", "Faites cuire les légumes", "POUR 4 PERSONNES", "200 g de carottes")
        assertWithMessage("Une fiche avec liste d'ingrédients du bas ne doit pas être narrative")
            .that(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesWithBottomList, vocabulary))
            .isFalse()

        // 4b. Bottom ingredient list separated ("pour" + "4 personnes") -> false
        val linesWithBottomListSeparated = listOf("Soupe de légumes", "Faites cuire les légumes", "pour", "4 personnes", "200 g de carottes")
        assertWithMessage("Une fiche avec 'pour' puis 'personnes' en bas ne doit pas être narrative")
            .that(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesWithBottomListSeparated, vocabulary))
            .isFalse()

        // 5. Standalone ingredient line before instructions -> false
        val linesWithStandaloneIngr = listOf("200 g de poulet", "Faites revenir le poulet")
        assertWithMessage("Une fiche avec ingrédient autonome avant les instructions ne doit pas être narrative")
            .that(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesWithStandaloneIngr, vocabulary))
            .isFalse()

        // 6. Nutrition table line ignored
        val linesWithNutrition = listOf("valeurs nutritionnelles", "protéines 20g", "1. Faites revenir 200 g de poulet", "2) Servez chaud")
        assertWithMessage("Une ligne de tableau nutritionnel ne doit pas bloquer la détection narrative")
            .that(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesWithNutrition, vocabulary))
            .isTrue()

        // 7. Bullet / step number instructions -> true
        val linesWithBullets = listOf("• Pelez le melon", "- Coupez en tranches", "3) Servez frais")
        assertWithMessage("Une fiche avec puces et numéros d'étape doit être qualifiée de narrative")
            .that(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesWithBullets, vocabulary))
            .isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCategorizeNarrativeRecipe_ExhaustiveBranchCoverage() {
        val lines = listOf(
            "   ",
            "Préparation : 15 min",
            "Faites revenir 200 g de poulet dans 2 c. à soupe d'huile.",
            "Par le chef Yilmaz",
            "Notre vin conseillé : Bordeaux 1996 75 cl",
            "Servez bien chaud."
        )

        val sections = Ocr3CategorizerOneColumnOnlyInstructions.categorizeNarrativeRecipe(lines, vocabulary)

        assertWithMessage("Le temps de préparation '15' doit être extrait des méta-données")
            .that(sections.detectedPrepTime)
            .isEqualTo("15")

        assertWithMessage("La recommandation de vin 'Bordeaux 1996 75 cl' doit être capturée")
            .that(sections.detectedWineList)
            .contains("Bordeaux 1996 75 cl")

        assertWithMessage("La source 'Par le chef Yilmaz' doit être capturée")
            .that(sections.detectedSourceList)
            .contains("Par le chef Yilmaz")

        assertWithMessage("Les consignes fluides 'Faites revenir...' et 'Servez...' doivent figurer dans rawInstructionsList")
            .that(sections.rawInstructionsList)
            .containsAtLeast(
                "Faites revenir 200 g de poulet dans 2 c. à soupe d'huile.",
                "Servez bien chaud."
            )
            .inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsNarrativeAndCategorize_ExhaustiveBranchCoverage() {
        val customVocab = vocabulary.copy(
            timeHeaderKeywords = listOf("min"),
            excludedOcrKeywords = listOf("Bruit")
        )

        // 1. Instruction header with quantified ingredient -> returns false (Type 1 recipe)
        val linesType1 = listOf("INSTRUCTIONS", "200 g de farine", "Faites un puit et mélanger")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesType1, customVocab)).isFalse()

        // 2. Nutrition table line in bottom list check
        val linesNutritionBottom = listOf("Ligne 1", "Ligne 2", "Valeurs nutritionnelles", "pour 4 personnes")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesNutritionBottom, customVocab)).isFalse()

        // 3. Excluded keyword in instruction line check
        val linesExcluded = listOf("pour", "Bruit", "Mélanger")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesExcluded, customVocab)).isTrue()

        // 4. Duplicate source & noise line after wine section closed in categorizeNarrativeRecipe
        val linesCat = listOf("Notre vin conseillé : Bordeaux 1996 75 cl", "Bruit", "Par le chef Yilmaz", "Par le chef Yilmaz", "Mélanger")
        val result = Ocr3CategorizerOneColumnOnlyInstructions.categorizeNarrativeRecipe(linesCat, customVocab)
        assertThat(result.detectedSourceList).containsExactly("Par le chef Yilmaz")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsNarrativeMetaLine_Coverage() {
        val metaPrefixes = listOf("durée")
        // 1. TIME_COMBINED
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeMetaLine("15 min + 45 min de cuisson", "15 min + 45 min de cuisson", metaPrefixes)).isTrue()
        // 2. TIME_PREFIX
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeMetaLine("Repos : 15 min", "repos : 15 min", metaPrefixes)).isTrue()
        // 3. TIME_SUFFIX
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeMetaLine("15 min de repos", "15 min de repos", metaPrefixes)).isTrue()
        // 4. cuisson
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeMetaLine("Sans cuisson", "sans cuisson", metaPrefixes)).isTrue()
        // 5. préparation
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeMetaLine("Mode de préparation", "mode de préparation", metaPrefixes)).isTrue()
        // 6. preparation
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeMetaLine("Mode de preparation", "mode de preparation", metaPrefixes)).isTrue()
        // 7. DIFFICULTY
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeMetaLine("Facile", "facile", metaPrefixes)).isTrue()
        // 8. SERVINGS
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeMetaLine("4 personnes", "4 personnes", metaPrefixes)).isTrue()
        // 9. KCAL
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeMetaLine("350 kcal", "350 kcal", metaPrefixes)).isTrue()
        // 10. NUTRI_SCORE
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeMetaLine("Nutri-Score A", "nutri-score a", metaPrefixes)).isTrue()
        // 11. metaPrefixes.any
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeMetaLine("Durée : 10 min", "durée : 10 min", metaPrefixes)).isTrue()
        // 12. pour
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeMetaLine("pour la famille", "pour la famille", metaPrefixes)).isTrue()
        // 13. None
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeMetaLine("Mélanger la pâte", "mélanger la pâte", metaPrefixes)).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsNarrativeInstructionOnlyRecipe_StandaloneAndBottomList_Coverage() {
        // Meta header lines before instructions -> return@any false in step 2 -> detected as narrative
        val linesWithMetaHeaders = listOf("Préparation : 15 min", "Cuisson : 20 min", "Faites revenir les légumes")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesWithMetaHeaders, vocabulary)).isTrue()

        // Line with quantity, short name < 3, but valid unit (e.g. "2 cl a") -> triggers standalone ingredient -> returns false
        val linesShortNameWithUnit = listOf("2 cl a", "Faites revenir les légumes")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesShortNameWithUnit, vocabulary)).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCategorizeNarrativeRecipe_NoiseAfterWineClosed_Coverage() {
        // Line without action verb after wine section closed -> rejected as noise
        val linesWineNoise = listOf(
            "Notre vin conseillé : Bordeaux 1996 75 cl",
            "Mélanger le vin avec la viande",
            "12% vol 75cl",
            "Servez chaud."
        )
        val result = Ocr3CategorizerOneColumnOnlyInstructions.categorizeNarrativeRecipe(linesWineNoise, vocabulary)
        assertThat(result.rawInstructionsList).containsExactly("Mélanger le vin avec la viande", "Servez chaud.")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testOcr3CategorizerOneColumnOnlyInstructions_ExhaustiveBranchCoverage_JaCoCo() {
        // 1. L55: isFirstInstructionCandidate with '-' and empty string
        val metaPrefixes = listOf("durée")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isFirstInstructionCandidate("- consigne sans verbe", "- consigne sans verbe", metaPrefixes, vocabulary)).isTrue()
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isFirstInstructionCandidate("", "", metaPrefixes, vocabulary)).isFalse()

        // 2. L86 & L98: Instruction header with duration unit ("Préparation : 15 min") & duration unit line ("15 min")
        val linesDurationHeader = listOf("Préparation : 15 min", "Faites cuire la pâte")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesDurationHeader, vocabulary)).isTrue()

        // 3. L111: Separated bottom list ("pour" on line i, "4 personnes" on line i+1)
        val linesSeparatedPour = listOf("Gâteau", "Consigne 1", "Consigne 2", "pour", "4 personnes", "200 g de farine")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesSeparatedPour, vocabulary)).isFalse()

        // 4. L122: Standalone ingredient line with short name < 3 but valid unit ("2 cl ab") and short name < 3 without unit ("2 ab")
        val linesShortUnit = listOf("2 cl ab", "Faites cuire la pâte")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesShortUnit, vocabulary)).isFalse()

        val linesShortNoUnit = listOf("2 ab", "Faites cuire la pâte")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.isNarrativeInstructionOnlyRecipe(linesShortNoUnit, vocabulary)).isTrue()

        // 5. L158, L168: Duplicate source line & instruction line after wine closed
        val linesWineInstruction = listOf(
            "Notre vin conseillé : Bordeaux 1996 75 cl",
            "Par le chef Yilmaz",
            "Par le chef Yilmaz",
            "12% vol 75cl",
            "Faites cuire la pâte."
        )
        val result = Ocr3CategorizerOneColumnOnlyInstructions.categorizeNarrativeRecipe(linesWineInstruction, vocabulary)
        assertThat(result.detectedSourceList).containsExactly("Par le chef Yilmaz")
        assertThat(result.rawInstructionsList).contains("Faites cuire la pâte.")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testHasExplicitIngredientOrInstructionConflicts_DirectIsolationCoverage() {
        // 1. Explicit ingredients header -> true
        val lines1 = listOf("INGRÉDIENTS", "200 g de poulet")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasExplicitIngredientOrInstructionConflicts(lines1, vocabulary)).isTrue()

        // 2. Instruction header + quantified ingredient -> true
        val lines2 = listOf("INSTRUCTIONS", "200 g de poulet")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasExplicitIngredientOrInstructionConflicts(lines2, vocabulary)).isTrue()

        // 2b. Instruction header without quantified ingredient -> false
        val lines2b = listOf("INSTRUCTIONS", "Faites cuire la pâte")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasExplicitIngredientOrInstructionConflicts(lines2b, vocabulary)).isFalse()

        // 2c. Instruction header + line with duration ending ("15 minutes") then quantified ingredient -> true
        val lines2c = listOf("INSTRUCTIONS", "15 minutes", "200 g de poulet")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasExplicitIngredientOrInstructionConflicts(lines2c, vocabulary)).isTrue()

        // 3. Bottom ingredient list -> true
        val lines3 = listOf("L1", "L2", "POUR 4 PERSONNES", "200 g de poulet")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasExplicitIngredientOrInstructionConflicts(lines3, vocabulary)).isTrue()

        // 3b. "pour" as last line in list -> i + 1 < lines.size is false
        val linesPourLast = listOf("L1", "L2", "L3", "pour")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasExplicitIngredientOrInstructionConflicts(linesPourLast, vocabulary)).isFalse()

        // 4. No explicit conflict -> false
        val lines4 = listOf("Mélanger la farine", "Faites cuire")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasExplicitIngredientOrInstructionConflicts(lines4, vocabulary)).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testHasExplicitIngredientHeader_DirectIsolationCoverage() {
        val linesExplicit = listOf("INGRÉDIENTS", "200 g de poulet")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasExplicitIngredientHeader(linesExplicit, vocabulary)).isTrue()

        val linesNone = listOf("Faites cuire la pâte")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasExplicitIngredientHeader(linesNone, vocabulary)).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testHasType1InstructionHeaderConflict_DirectIsolationCoverage() {
        val linesConflict = listOf("INSTRUCTIONS", "200 g de poulet")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasType1InstructionHeaderConflict(linesConflict, vocabulary)).isTrue()

        val linesNoConflict = listOf("INSTRUCTIONS", "Faites cuire la pâte")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasType1InstructionHeaderConflict(linesNoConflict, vocabulary)).isFalse()

        val linesNoHeader = listOf("200 g de poulet", "Faites cuire la pâte")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasType1InstructionHeaderConflict(linesNoHeader, vocabulary)).isFalse()

        val linesDurationEnding = listOf("INSTRUCTIONS", "15 min de cuisson")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasType1InstructionHeaderConflict(linesDurationEnding, vocabulary)).isFalse()

        // 2d. Instruction header + pure number line ("200") -> parsed.name.isNotEmpty() is false
        val linesPureNumber = listOf("INSTRUCTIONS", "200")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasType1InstructionHeaderConflict(linesPureNumber, vocabulary)).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testHasType1InstructionHeaderConflict_ExhaustiveBranchCoverage() {
        val vocabWithMin = vocabulary.copy(culinaryMeasurementUnits = vocabulary.culinaryMeasurementUnits + "min")

        // 1. Line with duration by unit ("15 min de repos") -> isDurationByUnit is true (Line 101 false branch)
        val linesDurationUnit = listOf("INSTRUCTIONS", "15 min de repos", "200 g de poulet")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasType1InstructionHeaderConflict(linesDurationUnit, vocabWithMin)).isTrue()

        // 2. Line with duration by ending ("15 min de préparation") -> isDurationByEnding is true (Line 103 false branch)
        val linesDurationEnding = listOf("INSTRUCTIONS", "15 min de préparation", "200 g de poulet")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasType1InstructionHeaderConflict(linesDurationEnding, vocabulary)).isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessNonActionNarrativeLine_DirectIsolationCoverage() {
        val results = RawSections()
        val wineState = Ocr3CategorizerWine.WineState()

        // 1. Source line -> returns true and populates detectedSourceList
        val isSource = Ocr3CategorizerOneColumnOnlyInstructions.processNonActionNarrativeLine("Par le chef Yilmaz", results, wineState, vocabulary)
        assertThat(isSource).isTrue()
        assertThat(results.detectedSourceList).contains("Par le chef Yilmaz")

        // 1b. Duplicate source line -> returns true without duplicating
        val isSourceDup = Ocr3CategorizerOneColumnOnlyInstructions.processNonActionNarrativeLine("Par le chef Yilmaz", results, wineState, vocabulary)
        assertThat(isSourceDup).isTrue()

        // 2. Post-wine noise line -> returns true
        wineState.isWineSectionClosed = true
        val isNoise = Ocr3CategorizerOneColumnOnlyInstructions.processNonActionNarrativeLine("12% vol 75cl", results, wineState, vocabulary)
        assertThat(isNoise).isTrue()

        // 3. Regular non-action line before wine section closed -> returns false
        wineState.isWineSectionClosed = false
        val isRegular = Ocr3CategorizerOneColumnOnlyInstructions.processNonActionNarrativeLine("Puis la farine", results, wineState, vocabulary)
        assertThat(isRegular).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessNonActionNarrativeLineIfNeeded_DirectIsolationCoverage() {
        val results = RawSections()
        val wineState = Ocr3CategorizerWine.WineState()

        // 1. Line with action verb -> returns false immediately
        val isAction = Ocr3CategorizerOneColumnOnlyInstructions.processNonActionNarrativeLineIfNeeded("Faites cuire la pâte", results, wineState, vocabulary)
        assertThat(isAction).isFalse()

        // 2. Line without action verb + source line -> returns true
        val isSource = Ocr3CategorizerOneColumnOnlyInstructions.processNonActionNarrativeLineIfNeeded("Par le chef Yilmaz", results, wineState, vocabulary)
        assertThat(isSource).isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessNarrativeLine_DirectIsolationCoverage() {
        val results = RawSections()
        val wineState = Ocr3CategorizerWine.WineState()

        // 1. Blank line -> null
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.processNarrativeLine("   ", results, wineState, vocabulary)).isNull()

        // 2. Pure metadata line -> null
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.processNarrativeLine("Préparation : 15 min", results, wineState, vocabulary)).isNull()

        // 3. Wine line -> null
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.processNarrativeLine("Notre vin conseillé : Bordeaux 1996 75 cl", results, wineState, vocabulary)).isNull()

        // 4. Source line -> null
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.processNarrativeLine("Par le chef Yilmaz", results, wineState, vocabulary)).isNull()

        // 5. Instruction line with bullet -> returns cleaned instruction
        val cleanInst = Ocr3CategorizerOneColumnOnlyInstructions.processNarrativeLine("• Faites cuire la pâte", results, wineState, vocabulary)
        assertThat(cleanInst).isEqualTo("Faites cuire la pâte")

        // 6. Non-action instruction line before wine section closed -> returns instruction
        wineState.isWineSectionClosed = false
        val cleanNonAction = Ocr3CategorizerOneColumnOnlyInstructions.processNarrativeLine("Puis la farine", results, wineState, vocabulary)
        assertThat(cleanNonAction).isEqualTo("Puis la farine")

        // 7. Line with bullet only -> cleanInstruction is blank -> returns null
        val bulletOnly = Ocr3CategorizerOneColumnOnlyInstructions.processNarrativeLine("• ", results, wineState, vocabulary)
        assertThat(bulletOnly).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFinalizeNarrativeResults_DirectIsolationCoverage() {
        val results = RawSections()
        val wineState = Ocr3CategorizerWine.WineState().apply {
            detectedWineList.add("Bordeaux 1996")
            detectedWineList.add("Bordeaux 1996")
        }
        val instructionLines = listOf("Faites revenir 200 g de poulet dans 2 c. à soupe d'huile.")

        Ocr3CategorizerOneColumnOnlyInstructions.finalizeNarrativeResults(instructionLines, wineState, vocabulary, results)

        assertThat(results.rawInstructionsList).containsExactly("Faites revenir 200 g de poulet dans 2 c. à soupe d'huile.")
        assertThat(results.detectedWineList).containsExactly("Bordeaux 1996")
        assertThat(results.rawIngredientsList).isNotEmpty()

        // Finalize with empty wine list
        val resultsEmptyWine = RawSections()
        val emptyWineState = Ocr3CategorizerWine.WineState()
        Ocr3CategorizerOneColumnOnlyInstructions.finalizeNarrativeResults(instructionLines, emptyWineState, vocabulary, resultsEmptyWine)
        assertThat(resultsEmptyWine.detectedWineList).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testHasBottomIngredientListConflict_DirectIsolationCoverage() {
        val linesBottom1 = listOf("L1", "L2", "POUR 4 PERSONNES", "200 g de poulet")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasBottomIngredientListConflict(linesBottom1)).isTrue()

        val linesBottom2 = listOf("L1", "L2", "pour", "4 personnes", "200 g de poulet")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasBottomIngredientListConflict(linesBottom2)).isTrue()

        val linesNoBottom = listOf("L1", "L2", "Faites cuire la pâte")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasBottomIngredientListConflict(linesNoBottom)).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testHasStandaloneIngredientLineBeforeInstructions_DirectIsolationCoverage() {
        val metaPrefixes = listOf("durée")

        // 1. Standalone ingredient line before instructions -> true
        val lines1 = listOf("200 g de farine", "Mélanger avec les oeufs")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasStandaloneIngredientLineBeforeInstructions(lines1, metaPrefixes, vocabulary)).isTrue()

        // 2. Ingredient after instruction started -> false
        val lines2 = listOf("Mélanger la farine", "200 g de sucre")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasStandaloneIngredientLineBeforeInstructions(lines2, metaPrefixes, vocabulary)).isFalse()

        // 3. L124: Line starting with protected ingredient header ("votre marché : 200 g de farine") -> isMetaHeader is false, protected header is true -> isHeader is true -> returns false
        val lines3 = listOf("votre marché : 200 g de farine", "Mélanger la farine")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasStandaloneIngredientLineBeforeInstructions(lines3, metaPrefixes, vocabulary)).isFalse()

        // 4. L136: Line with quantity, short name < 3, and null unit ("2 ab") -> hasValidName is false, hasValidUnit is false -> returns false
        val lines4 = listOf("2 ab", "Mélanger la farine")
        assertThat(Ocr3CategorizerOneColumnOnlyInstructions.hasStandaloneIngredientLineBeforeInstructions(lines4, metaPrefixes, vocabulary)).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindFirstInstructionLine_DirectIsolationCoverage() {
        val metaPrefixes = listOf("durée")
        val lines = listOf("Préparation : 15 min", "1. Couper les légumes", "2. Cuire la viande")
        val firstLine = Ocr3CategorizerOneColumnOnlyInstructions.findFirstInstructionLine(lines, metaPrefixes, vocabulary)
        assertThat(firstLine).isEqualTo("1. Couper les légumes")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCategorizeNarrativeRecipe_PureMetadataAndBlankRemainingLine_DirectIsolationCoverage() {
        val lines = listOf(
            "15 min",
            "Pour 4 personnes",
            "350 kcal",
            "Faites cuire la pâte."
        )
        val result = Ocr3CategorizerOneColumnOnlyInstructions.categorizeNarrativeRecipe(lines, vocabulary)
        assertThat(result.rawInstructionsList).containsExactly("Faites cuire la pâte.")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCategorizeNarrativeRecipe_SoupeGlaceePoivrons_PreservesProtectedModifiers() {
        val lines2D = listOf(
            OcrTextLine("Soupe glacée de poivrons", top = 74, left = 56, bottom = 191, right = 1137),
            OcrTextLine("Bon mardhé", top = 232, left = 56, bottom = 275, right = 252),
            OcrTextLine("Préparation: 10 mn", top = 287, left = 72, bottom = 337, right = 383),
            OcrTextLine("Cuisson: 15 mn", top = 343, left = 56, bottom = 394, right = 313),
            OcrTextLine("Repos: 3 h", top = 404, left = 58, bottom = 460, right = 226),
            OcrTextLine("1 Egouttez et taillez 200 g de poivrons rouges", top = 209, left = 438, bottom = 265, right = 1276),
            OcrTextLine("en conserve en gros morceaux.", top = 270, left = 431, bottom = 327, right = 997),
            OcrTextLine("2 Faites-les revenir avec 1 oignon rouge haché", top = 322, left = 468, bottom = 377, right = 1290),
            OcrTextLine("dans 1 cà sd'huile d'olive, 5 mn à feu moyen,", top = 380, left = 434, bottom = 434, right = 1268),
            OcrTextLine("le temps quil devienne transparent.", top = 440, left = 436, bottom = 497, right = 1074),
            OcrTextLine("3 Ajoutez-y 50 cl de bouillon, portez à ébullition", top = 493, left = 473, bottom = 555, right = 1328),
            OcrTextLine("et laissez mijoter, 5 mn, à feu moyen. Mixez en", top = 551, left = 436, bottom = 611, right = 1278),
            OcrTextLine("velouté fin. Laissez refroidir puis réservez, 3 h,", top = 610, left = 447, bottom = 667, right = 1274),
            OcrTextLine("au frigo. Servez avec des pistaches rôties.", top = 671, left = 438, bottom = 729, right = 1182)
        )

        val result = RecipeOcrParser.parse(lines2D, vocabulary)

        val ingredientsList = result.ingredients?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()

        assertWithMessage("L'ingrédient poivrons rouges ne doit pas contenir la substitution Levenshtein 'ormeaux' ou 'rougets'")
            .that(ingredientsList.any { it.contains("ormeaux") || it.contains("rougets") })
            .isFalse()

        assertWithMessage("L'ingrédient poivrons rouges doit conserver 'poivrons' et 'morceaux'")
            .that(ingredientsList.any { it.contains("poivrons") && it.contains("morceaux") })
            .isTrue()

        assertWithMessage("L'ingrédient huile d'olive ne doit pas contenir 'saupe'")
            .that(ingredientsList.any { it.contains("saupe") })
            .isFalse()

        assertWithMessage("L'ingrédient oignon rouge ne doit pas contenir 'mâche'")
            .that(ingredientsList.any { it.contains("mâche") })
            .isFalse()
    }
}
