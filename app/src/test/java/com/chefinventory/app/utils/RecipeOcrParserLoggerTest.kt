package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test

/**
 * Tests unitaires TDD dédiés à [RecipeOcrParserLogger].
 */
class RecipeOcrParserLoggerTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFormatTddField_DirectIsolationCoverage() {
        // 1. Non-null value -> wraps in quotes
        assertThat(RecipeOcrParserLogger.formatTddField("Tarte aux pommes")).isEqualTo("\"Tarte aux pommes\"")

        // 2. Null value -> returns 'null'
        assertThat(RecipeOcrParserLogger.formatTddField(null)).isEqualTo("null")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFormatTddList_DirectIsolationCoverage() {
        // 1. null text -> emptyList()
        assertThat(RecipeOcrParserLogger.formatTddList(null)).isEmpty()

        // 2. empty text -> emptyList()
        assertThat(RecipeOcrParserLogger.formatTddList("")).isEmpty()

        // 3. blank whitespace text -> emptyList()
        assertThat(RecipeOcrParserLogger.formatTddList("   ")).isEmpty()

        // 4. text with blank lines -> filters out blank lines and trims
        val result = RecipeOcrParserLogger.formatTddList(" 200 g de farine \n   \n 10 cl de lait ")
        assertThat(result).containsExactly("200 g de farine", "10 cl de lait")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLogTddTestCodeGenerator_FullAndNullCoverage() {
        val line2D1 = OcrTextLine("Tarte aux pommes", top = 10, left = 10, bottom = 30, right = 200)
        val line2D2 = OcrTextLine("200 g de farine", top = 50, left = 10, bottom = 70, right = 200)

        // 1. Complete result with non-null fields
        val completeResult = RecipeOcrResult(
            title = "Tarte aux pommes",
            category = "Dessert",
            ingredients = "200 g de farine\n100 g de sucre",
            instructions = "Mélanger la farine.\nCuire au four.",
            wine = "Bordeaux Graves 1995",
            source = "Marmiton",
            servings = "4",
            prepTime = "15",
            cookTime = "20",
            restingTime = "10",
            kcalPerServing = "250",
            difficulty = "facile",
            priceRating = "bon marché",
            nutritionInfo = "Protéines: 5g",
            nutriScore = "A"
        )
        RecipeOcrParserLogger.logTddTestCodeGenerator(completeResult, listOf(line2D1, line2D2))

        // 2. Result with null/empty fields
        val nullFieldsResult = RecipeOcrResult(
            title = null,
            ingredients = null,
            instructions = null,
            wine = null,
            source = null
        )
        RecipeOcrParserLogger.logTddTestCodeGenerator(nullFieldsResult, listOf(line2D1, line2D2))

        val emptyResult = RecipeOcrResult()
        RecipeOcrParserLogger.logTddTestCodeGenerator(emptyResult, emptyList())
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLogKotlinList_DirectIsolationCoverage() {
        // Logs lines list for ML Kit scan tracing
        RecipeOcrParserLogger.logKotlinList("[0] RAW SCAN TEST", listOf("Tarte aux pommes", "200 g de \"farine\""))
        RecipeOcrParserLogger.logKotlinList("[0] EMPTY SCAN TEST", emptyList())
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLogFinalExtractedMetadata_DirectIsolationCoverage() {
        // 1. Complete result with non-null metadata fields
        val completeResult = RecipeOcrResult(
            servings = "4",
            kcalPerServing = "250",
            difficulty = "facile",
            priceRating = "bon marché",
            prepTime = "15",
            cookTime = "20",
            restingTime = "10",
            wine = "Bordeaux Graves 1995",
            source = "Marmiton"
        )
        RecipeOcrParserLogger.logFinalExtractedMetadata(completeResult)

        // 2. Empty result with null metadata fields -> logs 'N/A' fallback
        val emptyResult = RecipeOcrResult()
        RecipeOcrParserLogger.logFinalExtractedMetadata(emptyResult)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testStepLoggers_DirectIsolationCoverage() {
        val lines = listOf("Tarte aux pommes", "200 g de farine")
        RecipeOcrParserLogger.logStep0RawScan(120, lines)
        RecipeOcrParserLogger.logStep1Normalized(lines)
        RecipeOcrParserLogger.logStep2Cleaned(lines)
        RecipeOcrParserLogger.logStep3Categorized("Tarte aux pommes", lines, lines)
        RecipeOcrParserLogger.logStep3Categorized(null, lines, lines)
        RecipeOcrParserLogger.logStep4Merged(120, lines, lines)
        RecipeOcrParserLogger.logStep5Beautified(120, "Tarte aux pommes", lines, lines)
        RecipeOcrParserLogger.logStep5Beautified(120, null, lines, lines)
    }
}
