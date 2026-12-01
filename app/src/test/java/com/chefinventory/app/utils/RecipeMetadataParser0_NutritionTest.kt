package com.chefinventory.app.utils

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
}
