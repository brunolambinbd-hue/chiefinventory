package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite de tests unitaires dédiée 1-à-1 pour [RecipeMetadataParser0_Nutrition].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeMetadataParser0_NutritionTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testNormalizeNoisyNutritionalValue_AllCases() {
        assertWithMessage("Le bruit OCR 'LO0' doit être normalisé en '1.0'")
            .that(RecipeMetadataParser0_Nutrition.normalizeNoisyNutritionalValue("LO0"))
            .isEqualTo("1.0")

        assertWithMessage("La valeur '880' sans point doit être normalisée en '8.8'")
            .that(RecipeMetadataParser0_Nutrition.normalizeNoisyNutritionalValue("880"))
            .isEqualTo("8.8")

        assertWithMessage("La valeur '110' doit être normalisée en '11.0'")
            .that(RecipeMetadataParser0_Nutrition.normalizeNoisyNutritionalValue("110"))
            .isEqualTo("11.0")

        assertWithMessage("La valeur '120' doit être normalisée en '12.0'")
            .that(RecipeMetadataParser0_Nutrition.normalizeNoisyNutritionalValue("120"))
            .isEqualTo("12.0")

        assertWithMessage("La valeur '107' doit être normalisée en '10.7'")
            .that(RecipeMetadataParser0_Nutrition.normalizeNoisyNutritionalValue("107"))
            .isEqualTo("10.7")

        assertWithMessage("La valeur '970' doit être normalisée en '9.7'")
            .that(RecipeMetadataParser0_Nutrition.normalizeNoisyNutritionalValue("970"))
            .isEqualTo("9.7")

        assertWithMessage("La valeur '97' doit être normalisée en '9.7'")
            .that(RecipeMetadataParser0_Nutrition.normalizeNoisyNutritionalValue("97"))
            .isEqualTo("9.7")

        assertWithMessage("La valeur '12' doit être conservée")
            .that(RecipeMetadataParser0_Nutrition.normalizeNoisyNutritionalValue("12"))
            .isEqualTo("12")

        assertWithMessage("La valeur '10' doit être conservée")
            .that(RecipeMetadataParser0_Nutrition.normalizeNoisyNutritionalValue("10"))
            .isEqualTo("10")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessNutritionBlock_MultiLetterBanner_KeepsPendingStateForSingleLetterFallback() {
        val results = RawSections()

        // Ligne 1 : En-tête Nutri-Score
        val line1 = "NUTRI-SCORE"
        RecipeMetadataParser0_Nutrition.processNutritionBlock(line1, line1.lowercase(), results)

        assertWithMessage("Après la ligne 1 'NUTRI-SCORE', le Nutri-Score doit être PENDING")
            .that(results.detectedNutriScore)
            .isEqualTo("PENDING")

        // Ligne 2 : Bannière multi-lettres "ABCDE" (Bitmap absent en test unitaire)
        val line2 = "ABCDE"
        val res2 = RecipeMetadataParser0_Nutrition.processNutritionBlock(line2, line2.lowercase(), results)

        assertWithMessage("La ligne multi-lettres 'ABCDE' doit être consommée comme méta-donnée pure")
            .that(res2?.isPureMetadata)
            .isTrue()

        assertWithMessage("La ligne multi-lettres 'ABCDE' ne doit JAMAIS être stockée comme valeur de Nutri-Score et doit conserver l'état PENDING")
            .that(results.detectedNutriScore)
            .isEqualTo("PENDING")

        // Ligne 3 : Fallback Lettre Unique "B"
        val line3 = "B"
        val res3 = RecipeMetadataParser0_Nutrition.processNutritionBlock(line3, line3.lowercase(), results)

        assertWithMessage("La lettre unique 'B' de fallback doit consommer la ligne")
            .that(res3?.isPureMetadata)
            .isTrue()

        assertWithMessage("Le Nutri-Score final de fallback doit valoir 'B'")
            .that(results.detectedNutriScore)
            .isEqualTo("B")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessNutritionBlock_WhenNutriScoreAlreadyResolved_MultiLetterLineIsStillConsumedAsPureMetadata() {
        val results = RawSections()
        results.detectedNutriScore = "C"

        val line = "ABC"
        val res = RecipeMetadataParser0_Nutrition.processNutritionBlock(line, line.lowercase(), results)

        assertWithMessage("La ligne multi-lettres 'ABC' doit être consommée comme méta-donnée pure même si Nutri-Score est déjà résolu")
            .that(res?.isPureMetadata)
            .isTrue()

        assertWithMessage("Le Nutri-Score 'C' déjà résolu doit être conservé intact")
            .that(results.detectedNutriScore)
            .isEqualTo("C")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessNutritionBlock_WithFatSatCarbsSugarProteinsAndPer100g() {
        val results = RawSections()
        val line = "Valeurs nutritionnelles pour 100g : Lipides 12g dont saturés 3g Glucides 45g dont sucres 10g Protéines 8g Sel 1g Fibres 2g 250 kcal"
        val lower = line.lowercase()

        val res = RecipeMetadataParser0_Nutrition.processNutritionBlock(line, lower, results)

        assertWithMessage("Le résultat du traitement du bloc nutritionnel ne doit pas être null")
            .that(res)
            .isNotNull()

        assertWithMessage("Le bloc nutritionnel complet doit être qualifié de méta-données pures")
            .that(res!!.isPureMetadata)
            .isTrue()

        assertWithMessage("Les kilocalories '250' doivent être extraites dans detectedKcal")
            .that(results.detectedKcal)
            .isEqualTo("250")

        assertWithMessage("L'information nutritionnelle extraite doit contenir Lipides et saturés")
            .that(results.detectedNutritionInfo)
            .contains("Lipides: 12g (dont saturés: 3g)")

        assertWithMessage("L'information nutritionnelle extraite doit contenir Glucides et sucres")
            .that(results.detectedNutritionInfo)
            .contains("Glucides: 4.5g (dont sucres: 10g)")

        assertWithMessage("L'information nutritionnelle extraite doit contenir Protéines: 8g")
            .that(results.detectedNutritionInfo)
            .contains("Protéines: 8g")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessNutritionBlock_SaturatesAndSugarsStandaloneInExistingInfo() {
        // 1. With existing Lipides and Glucides
        val results = RawSections()
        results.detectedNutritionInfo = "Valeurs : Lipides: 10g, Glucides: 20g"

        val lineSat = "250 kcal dont saturés 2g dont sucres 5g"
        val lowerSat = lineSat.lowercase()

        val res = RecipeMetadataParser0_Nutrition.processNutritionBlock(lineSat, lowerSat, results)

        assertWithMessage("Le traitement des saturés/sucres autonomes ne doit pas être null")
            .that(res)
            .isNotNull()

        assertWithMessage("Les acides gras saturés doivent être ajoutés à l'information existante")
            .that(results.detectedNutritionInfo)
            .contains("dont saturés: 2g")

        assertWithMessage("Les sucres doivent être ajoutés à l'information existante")
            .that(results.detectedNutritionInfo)
            .contains("dont sucres: 5g")

        // 2. Already contains saturates and sugars in existing info
        val resultsAlreadySat = RawSections()
        resultsAlreadySat.detectedNutritionInfo = "Valeurs : Lipides: 10g (dont saturés: 2g), Glucides: 20g (dont sucres: 5g)"
        RecipeMetadataParser0_Nutrition.processNutritionBlock("dont saturés 2g dont sucres 5g", "dont saturés 2g dont sucres 5g", resultsAlreadySat)
        assertWithMessage("L'information nutritionnelle déjà présente doit conserver les saturés")
            .that(resultsAlreadySat.detectedNutritionInfo)
            .contains("dont saturés: 2g")

        // 3. Standalone saturates without existing Lipides and per 1000 reference
        val resultsSatOnly = RawSections()
        RecipeMetadataParser0_Nutrition.processNutritionBlock("dont saturés 2g pour 1000", "dont saturés 2g pour 1000", resultsSatOnly)
        assertWithMessage("Les saturés autonomes doivent être nommés 'Acides gras saturés: 2g'")
            .that(resultsSatOnly.detectedNutritionInfo)
            .contains("Acides gras saturés: 2g")

        assertWithMessage("La référence pour 1000 doit être convertie en /100g")
            .that(resultsSatOnly.detectedNutritionInfo)
            .contains("/100g")

        // 4. Standalone sugars without existing Glucides
        val resultsSugarOnly = RawSections()
        RecipeMetadataParser0_Nutrition.processNutritionBlock("dont sucres 5g", "dont sucres 5g", resultsSugarOnly)
        assertWithMessage("Les sucres autonomes doivent être nommés 'Sucres: 5g'")
            .that(resultsSugarOnly.detectedNutritionInfo)
            .contains("Sucres: 5g")

        // 5. Carbs without sugars
        val resultsCarbsOnly = RawSections()
        RecipeMetadataParser0_Nutrition.processNutritionBlock("Glucides 45g", "glucides 45g", resultsCarbsOnly)
        assertWithMessage("Les glucides autonomes '45g' doivent être normalisés en '4.5g'")
            .that(resultsCarbsOnly.detectedNutritionInfo)
            .contains("Glucides: 4.5g")

        // 6. Already has detectedKcal
        val resultsAlreadyKcal = RawSections()
        resultsAlreadyKcal.detectedKcal = "300"
        RecipeMetadataParser0_Nutrition.processNutritionBlock("250 kcal Lipides 10g", "250 kcal lipides 10g", resultsAlreadyKcal)
        assertWithMessage("Des kilocalories déjà détectées '300' doivent être conservées")
            .that(resultsAlreadyKcal.detectedKcal)
            .isEqualTo("300")

        // 7. Reference "100 g" (with space)
        val results100gSpace = RawSections()
        RecipeMetadataParser0_Nutrition.processNutritionBlock("Lipides 10g pour 100 g", "lipides 10g pour 100 g", results100gSpace)
        assertWithMessage("La référence 'pour 100 g' avec espace doit être normalisée en /100g")
            .that(results100gSpace.detectedNutritionInfo)
            .contains("/100g")

        // 8. Salt only without fat, carbs or protein
        val resultsSaltOnly = RawSections()
        RecipeMetadataParser0_Nutrition.processNutritionBlock("Sel 1g", "sel 1g", resultsSaltOnly)
        assertWithMessage("Le sel seul doit être extrait comme 'Sel: 1g'")
            .that(resultsSaltOnly.detectedNutritionInfo)
            .contains("Sel: 1g")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessMultiLetterNutriScoreCandidate_And_NutritionBlockScenarios() {
        // 1. processMultiLetterNutriScoreCandidate with null bitmap
        val resultsNullBitmap = RawSections()
        val resCandidate = RecipeMetadataParser0_Nutrition.processMultiLetterNutriScoreCandidate(
            workingLine = "NUTRI-SCORE ABCDE",
            textWithoutHeader = "ABCDE",
            results = resultsNullBitmap,
            bitmap = null,
            bounds = null
        )
        assertWithMessage("MultiLetter candidate with null bitmap returns PENDING").that(resultsNullBitmap.detectedNutriScore).isEqualTo("PENDING")
        assertWithMessage("Returns metadata result true").that(resCandidate.isPureMetadata).isTrue()

        // 2. processMultiLetterNutriScoreCandidate with empty textWithoutHeader
        val resultsEmptyHeader = RawSections()
        RecipeMetadataParser0_Nutrition.processMultiLetterNutriScoreCandidate(
            workingLine = "ABCDE",
            textWithoutHeader = "",
            results = resultsEmptyHeader,
            bitmap = null,
            bounds = null
        )
        assertWithMessage("Empty textWithoutHeader uses workingLine").that(resultsEmptyHeader.detectedNutriScore).isEqualTo("PENDING")

        // 3. processMultiLetterNutriScoreCandidate with valid Bitmap returning grade
        val mockBitmap = android.graphics.Bitmap.createBitmap(100, 50, android.graphics.Bitmap.Config.ARGB_8888)
        val resultsValidBitmap = RawSections()
        RecipeMetadataParser0_Nutrition.processMultiLetterNutriScoreCandidate(
            workingLine = "A",
            textWithoutHeader = "A",
            results = resultsValidBitmap,
            bitmap = mockBitmap,
            bounds = android.graphics.Rect(0, 0, 100, 50)
        )
        assertWithMessage("Valid bitmap single letter returns grade A").that(resultsValidBitmap.detectedNutriScore).isEqualTo("A")

        // 4. processNutritionBlock with isMultiLetterCandidate and valid Bitmap
        val resultsMultiCandidate = RawSections()
        val lineMulti = "ABCDE"
        val resMulti = RecipeMetadataParser0_Nutrition.processNutritionBlock(
            workingLine = lineMulti,
            lower = "nutri-score abcde",
            results = resultsMultiCandidate,
            bitmap = mockBitmap,
            bounds = android.graphics.Rect(0, 0, 100, 50)
        )
        assertWithMessage("Multi letter candidate processed with bitmap").that(resMulti).isNotNull()

        // 3. processNutritionBlock NutriScore header without grade letter
        val resultsHeaderOnly = RawSections()
        val resHeaderOnly = RecipeMetadataParser0_Nutrition.processNutritionBlock("NUTRI-SCORE", "nutri-score", resultsHeaderOnly)
        assertWithMessage("NutriScore header only sets PENDING").that(resultsHeaderOnly.detectedNutriScore).isEqualTo("PENDING")
        assertWithMessage("Returns pure metadata").that(resHeaderOnly!!.isPureMetadata).isTrue()

        // 4. Single letter under PENDING
        val resultsPending = RawSections()
        resultsPending.detectedNutriScore = "PENDING"
        val resSingleLetter = RecipeMetadataParser0_Nutrition.processNutritionBlock("B", "b", resultsPending)
        assertWithMessage("Single letter B resolves PENDING to B").that(resultsPending.detectedNutriScore).isEqualTo("B")
        assertWithMessage("Returns pure metadata").that(resSingleLetter!!.isPureMetadata).isTrue()

        // 5. Non-nutrition line returns null
        val resultsNonNut = RawSections()
        val resNonNut = RecipeMetadataParser0_Nutrition.processNutritionBlock("Couper les pommes", "couper les pommes", resultsNonNut)
        assertWithMessage("Non nutrition line returns null").that(resNonNut).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessNutritionBlock_ExplicitNutriScoreVariations_Coverage() {
        // 1. Motif 1 with grade letter: "NUTRI-SCORE B" (group1 = "B", group2 = "")
        val resultsB = RawSections()
        val resB = RecipeMetadataParser0_Nutrition.processNutritionBlock("NUTRI-SCORE B", "nutri-score b", resultsB)
        assertWithMessage("NUTRI-SCORE B sets grade B").that(resultsB.detectedNutriScore).isEqualTo("B")
        assertWithMessage("Pure metadata").that(resB!!.isPureMetadata).isTrue()

        // 2. Motif 2 with grade letter: "NUTR-SCORE A" (group1 = "", group2 = "A")
        val resultsA = RawSections()
        val resA = RecipeMetadataParser0_Nutrition.processNutritionBlock("NUTR-SCORE A", "nutr-score a", resultsA)
        assertWithMessage("NUTR-SCORE A sets grade A").that(resultsA.detectedNutriScore).isEqualTo("A")
        assertWithMessage("Pure metadata").that(resA!!.isPureMetadata).isTrue()

        // 3. Motif 1 with invalid grade letter: "NUTRI-SCORE Z" (not in validNutriGrades)
        val resultsZ = RawSections()
        val resZ = RecipeMetadataParser0_Nutrition.processNutritionBlock("NUTRI-SCORE Z", "nutri-score z", resultsZ)
        assertWithMessage("NUTRI-SCORE Z sets PENDING").that(resultsZ.detectedNutriScore).isEqualTo("PENDING")
        assertWithMessage("Pure metadata").that(resZ!!.isPureMetadata).isTrue()

        // 4. Motif 2 without grade letter: "NUTR-SCORE" (group1 = "", group2 = "")
        val resultsHeader2 = RawSections()
        val resHeader2 = RecipeMetadataParser0_Nutrition.processNutritionBlock("NUTR-SCORE", "nutr-score", resultsHeader2)
        assertWithMessage("NUTR-SCORE header only sets PENDING").that(resultsHeader2.detectedNutriScore).isEqualTo("PENDING")
        assertWithMessage("Pure metadata").that(resHeader2!!.isPureMetadata).isTrue()

        // 5. Line with "score" keyword without "nutri": "SCORE ABCDE"
        val resultsScore = RawSections()
        val resScore = RecipeMetadataParser0_Nutrition.processNutritionBlock("SCORE ABCDE", "score abcde", resultsScore)
        assertWithMessage("SCORE ABCDE sets PENDING").that(resultsScore.detectedNutriScore).isEqualTo("PENDING")
        assertWithMessage("Pure metadata").that(resScore!!.isPureMetadata).isTrue()

        // 6. Line with cleanLetters.length > 5: "SCORE ABCDEABCDE"
        val resultsLongLetters = RawSections()
        val resLongLetters = RecipeMetadataParser0_Nutrition.processNutritionBlock("SCORE ABCDEABCDE", "score abcdeabcde", resultsLongLetters)
        assertWithMessage("Long letters > 5 returns null").that(resLongLetters).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessNutritionBlock_SimpleMacrosDeduplication_Coverage() {
        val results = RawSections()
        results.detectedNutritionInfo = "Valeurs : Protéines: 10g, Fibres: 5g, Sel: 1g"

        // Line with already present Protéines, Fibres, and Sel
        val duplicateLine = "Protéines 10g, Fibres 5g, Sel 1g"
        RecipeMetadataParser0_Nutrition.processNutritionBlock(duplicateLine, duplicateLine.lowercase(), results)

        assertWithMessage("Protéines, Fibres et Sel ne doivent pas être dupliqués")
            .that(results.detectedNutritionInfo)
            .isEqualTo("Valeurs : Protéines: 10g, Fibres: 5g, Sel: 1g")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessMacroPair_DirectIsolationCoverage() {
        val parentMatch = OcrRegexes.Metadata.NUTRITION_FAT.find("Lipides 12g")
        val subMatch = OcrRegexes.Metadata.NUTRITION_SAT_FAT.find("dont saturés 3g")

        // 1. Parent match != null with subMatch
        val nutParts1 = mutableListOf<String>()
        val results1 = RawSections()
        RecipeMetadataParser0_Nutrition.processMacroPair(parentMatch, subMatch, "Lipides", "saturés", "Acides gras saturés", results1, nutParts1)
        assertThat(nutParts1).containsExactly("Lipides: 12g (dont saturés: 3g)")

        // 2. Parent match == null with subMatch and parent already in detectedNutritionInfo
        val nutParts2 = mutableListOf<String>()
        val results2 = RawSections()
        results2.detectedNutritionInfo = "Lipides: 12g"
        RecipeMetadataParser0_Nutrition.processMacroPair(null, subMatch, "Lipides", "saturés", "Acides gras saturés", results2, nutParts2)
        assertThat(results2.detectedNutritionInfo).contains("dont saturés: 3g")

        // 3. Parent match == null with subMatch, parent AND sub already in detectedNutritionInfo
        val nutParts3 = mutableListOf<String>()
        val results3 = RawSections()
        results3.detectedNutritionInfo = "Lipides: 12g (dont saturés: 3g)"
        RecipeMetadataParser0_Nutrition.processMacroPair(null, subMatch, "Lipides", "saturés", "Acides gras saturés", results3, nutParts3)
        assertThat(nutParts3).isEmpty()

        // 4. Parent match == null with subMatch, parent NOT in detectedNutritionInfo
        val nutParts4 = mutableListOf<String>()
        val results4 = RawSections()
        RecipeMetadataParser0_Nutrition.processMacroPair(null, subMatch, "Lipides", "saturés", "Acides gras saturés", results4, nutParts4)
        assertThat(nutParts4).containsExactly("Acides gras saturés: 3g")

        // 5. Parent match == null with subMatch, detectedNutritionInfo non-null BUT parent absent
        val nutParts5 = mutableListOf<String>()
        val results5 = RawSections()
        results5.detectedNutritionInfo = "Glucides: 20g"
        RecipeMetadataParser0_Nutrition.processMacroPair(null, subMatch, "Lipides", "saturés", "Acides gras saturés", results5, nutParts5)
        assertThat(nutParts5).containsExactly("Acides gras saturés: 3g")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessSimpleMacro_DirectIsolationCoverage() {
        val match = OcrRegexes.Metadata.NUTRITION_PROTEIN.find("Protéines 10g")

        // 1. Macro not in detectedNutritionInfo
        val nutParts1 = mutableListOf<String>()
        val results1 = RawSections()
        RecipeMetadataParser0_Nutrition.processSimpleMacro(match, "Protéines", results1, nutParts1)
        assertThat(nutParts1).containsExactly("Protéines: 10g")

        // 2. Macro already in detectedNutritionInfo
        val nutParts2 = mutableListOf<String>()
        val results2 = RawSections()
        results2.detectedNutritionInfo = "Protéines: 10g"
        RecipeMetadataParser0_Nutrition.processSimpleMacro(match, "Protéines", results2, nutParts2)
        assertThat(nutParts2).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessNutritionBlock_Scenario1_WithProteinsSaltAndFiber() {
        val results = RawSections()
        val mixedLine = "NUTRI-SCORE B Protéines 10g Fibres 5g Sel 1g"
        val lower = mixedLine.lowercase()

        // Pass 1: Scenario 1 extracts NutriScore grade B and strips "NUTRI-SCORE B"
        val res1 = RecipeMetadataParser0_Nutrition.processNutritionBlock(mixedLine, lower, results)

        assertThat(res1).isNotNull()
        assertThat(results.detectedNutriScore).isEqualTo("B")
        assertThat(res1!!.remainingLine).isEqualTo("Protéines 10g Fibres 5g Sel 1g")

        // Pass 2: Remaining line "Protéines 10g Fibres 5g Sel 1g" extracts proteins, fibers, and salt
        val remainingLine = res1.remainingLine
        val res2 = RecipeMetadataParser0_Nutrition.processNutritionBlock(remainingLine, remainingLine.lowercase(), results)

        assertThat(res2).isNotNull()
        assertThat(res2!!.isPureMetadata).isTrue()
        assertThat(results.detectedNutritionInfo).contains("Protéines: 10g")
        assertThat(results.detectedNutritionInfo).contains("Fibres: 5g")
        assertThat(results.detectedNutritionInfo).contains("Sel: 1g")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessNutritionBlock_FiberMacroOnly_And_PureABCDE_Coverage() {
        // 1. Line with ONLY Fiber macro (triggers NUTRITION_FIBER in hasNutritionMacros)
        val resultsFiber = RawSections()
        val resFiber = RecipeMetadataParser0_Nutrition.processNutritionBlock("Fibres 5g ABCDE", "fibres 5g abcde", resultsFiber)
        assertThat(resFiber).isNotNull()
        assertThat(resultsFiber.detectedNutritionInfo).contains("Fibres: 5g")

        // 2. Pure "ABCDE" multi-letter banner is consumed as pure metadata to prevent leaking
        val resultsPure = RawSections()
        val resPure = RecipeMetadataParser0_Nutrition.processNutritionBlock("ABCDE", "abcde", resultsPure)
        assertThat(resPure?.isPureMetadata).isTrue()
    }

    /**
     * Couvre la branche `bitmap.width == bounds.width() && bitmap.height != bounds.height()`
     * lors de l'évaluation bitmap d'un en-tête `"NUTRI-SCORE"`.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testProcessNutritionBlock_SameWidthDifferentHeightBoundsBranch() {
        val bitmap = android.graphics.Bitmap.createBitmap(100, 120, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(android.graphics.Color.WHITE)
            val results = RawSections(detectedTitle = "Gratin")
            val res = RecipeMetadataParser0_Nutrition.processNutritionBlock(
                workingLine = "NUTRI-SCORE",
                lower = "nutri-score",
                results = results,
                bitmap = bitmap,
                bounds = android.graphics.Rect(0, 10, 100, 30)
            )
            assertThat(res?.isPureMetadata).isTrue()
            assertThat(results.detectedNutriScore).isEqualTo("PENDING")
        } finally {
            bitmap.recycle()
        }
    }
}
