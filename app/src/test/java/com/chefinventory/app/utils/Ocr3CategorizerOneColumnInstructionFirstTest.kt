package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Test unitaire TDD d'isolation de [Ocr3CategorizerOneColumnInstructionFirst] (Lecteur 4 : 1 colonne, instructions en premier).
 */
class Ocr3CategorizerOneColumnInstructionFirstTest {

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
    fun testOneColumnInstructionFirst_SeparatesTopInstructionsAndBottomIngredients() {
        val lines = listOf(
            "Faites revenir le poulet à feu doux pendant 10 min.",
            "Servez chaud.",
            "POUR 4 PERSONNES",
            "200 g de poulet",
            "2 c. à soupe d'huile"
        )

        val isInverted = Ocr3CategorizerOneColumnInstructionFirst.isInvertedRecipe(lines, vocabulary)
        assertThat(isInverted).isTrue()

        val sections = Ocr3CategorizerOneColumnInstructionFirst.categorizeInvertedRecipe(lines, vocabulary)
        assertThat(sections.rawInstructionsList).contains("Faites revenir le poulet à feu doux pendant 10 min.")
        assertThat(sections.rawIngredientsList).contains("200 g de poulet")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsInvertedRecipe_ExhaustiveBranchCoverage() {
        // 1. Empty lines -> false
        assertThat(Ocr3CategorizerOneColumnInstructionFirst.isInvertedRecipe(emptyList(), vocabulary)).isFalse()

        // 2. Explicit ingredient header -> false
        val explicitIngrHeaderLines = listOf(
            "INGRÉDIENTS",
            "1) Couper les pommes",
            "200 g de farine"
        )
        assertThat(Ocr3CategorizerOneColumnInstructionFirst.isInvertedRecipe(explicitIngrHeaderLines, vocabulary)).isFalse()

        // 3. No instruction start -> false
        val noInstLines = listOf(
            "Gâteau au chocolat",
            "Recette facile",
            "200 g de farine"
        )
        assertThat(Ocr3CategorizerOneColumnInstructionFirst.isInvertedRecipe(noInstLines, vocabulary)).isFalse()

        // 4. Starts with instruction via step digit regex (e.g. "1)")
        val digitInstLines = listOf(
            "1) Pelez les pommes",
            "2) Cuire au four",
            "POUR 4 PERSONNES",
            "200 g de farine"
        )
        assertThat(Ocr3CategorizerOneColumnInstructionFirst.isInvertedRecipe(digitInstLines, vocabulary)).isTrue()

        // 5. Starts with instruction but no bottom ingredient block -> false
        val noBottomBlockLines = listOf(
            "1) Pelez les pommes",
            "2) Cuire au four"
        )
        assertThat(Ocr3CategorizerOneColumnInstructionFirst.isInvertedRecipe(noBottomBlockLines, vocabulary)).isFalse()

        // 6. Bottom lines are nutrition table lines -> false
        val nutritionBottomLines = listOf(
            "1) Pelez les pommes",
            "2) Cuire au four",
            "Valeurs nutritionnelles",
            "Protéines 10g",
            "Glucides 20g"
        )
        assertThat(Ocr3CategorizerOneColumnInstructionFirst.isInvertedRecipe(nutritionBottomLines, vocabulary)).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCategorizeInvertedRecipe_ExhaustiveBranchCoverage() {
        val lines = listOf(
            "   ",
            "Tarte aux pommes",
            "Faites cuire les pommes pendant 15 min.",
            "450 kcal",
            "Hôtel Hilton, Place Rogier 20, 1000 BRUXELLES",
            "Vinaigrette au citron",
            "POUR 4 PERSONNES",
            "200 g de pommes (bio)",
            "200 x 300 mm",
            "Notre vin conseillé : Bordeaux Graves 1995 75 cl"
        )

        val originalLines = listOf(
            "Tarte aux pommes",
            "Faites cuire les pommes pendant 15 min.",
            "POUR 4 PERSONNES",
            "200 g de pommes (bio)"
        )

        val sections = Ocr3CategorizerOneColumnInstructionFirst.categorizeInvertedRecipe(
            lines = lines,
            vocabulary = vocabulary,
            originalCleanedLines = originalLines
        )

        assertThat(sections.detectedTitle).isEqualTo("Tarte aux pommes")
        assertThat(sections.detectedKcal).isEqualTo("450")
        assertThat(sections.detectedSourceList).isNotEmpty()
        assertThat(sections.rawIngredientsList).contains("200 g de pommes (bio)")
        assertThat(sections.detectedWineList).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCategorizeInvertedRecipe_DuplicateSourcesAndHyphenEnding_Coverage() {
        val lines = listOf(
            "Faites cuire pendant 15 min -",
            "jusqu'à doré.",
            "POUR 4 PERSONNES",
            "Hôtel Hilton, Place Rogier 20, 1000 BRUXELLES",
            "Hôtel Hilton, Place Rogier 20, 1000 BRUXELLES",
            "200 g de pommes (bio)"
        )

        val sections = Ocr3CategorizerOneColumnInstructionFirst.categorizeInvertedRecipe(
            lines = lines,
            vocabulary = vocabulary
        )

        assertThat(sections.detectedSourceList).hasSize(1)
        assertThat(sections.rawIngredientsList).contains("200 g de pommes (bio)")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCategorizeInvertedRecipe_PortionsAndIngrHeader_Coverage() {
        // 1. Bottom section with "4 personnes" (without "pour")
        val lines1 = listOf(
            "Mélanger et cuire 10 min.",
            "4 personnes",
            "200 g de farine"
        )
        val sec1 = Ocr3CategorizerOneColumnInstructionFirst.categorizeInvertedRecipe(lines1, vocabulary)
        assertThat(sec1.rawIngredientsList).contains("200 g de farine")

        // 2. Bottom section with "portions"
        val lines2 = listOf(
            "Mélanger et cuire 10 min.",
            "POUR 4 PORTIONS",
            "200 g de farine"
        )
        val sec2 = Ocr3CategorizerOneColumnInstructionFirst.categorizeInvertedRecipe(lines2, vocabulary)
        assertThat(sec2.rawIngredientsList).contains("200 g de farine")

        // 3. Bottom section with "INGRÉDIENTS" (isIngrHeader)
        val lines3 = listOf(
            "Mélanger et cuire 10 min.",
            "INGRÉDIENTS",
            "200 g de farine"
        )
        val sec3 = Ocr3CategorizerOneColumnInstructionFirst.categorizeInvertedRecipe(lines3, vocabulary)
        assertThat(sec3.rawIngredientsList).contains("200 g de farine")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCategorizeInvertedRecipe_BulletOnlyInstructionAndInfoCoverage() {
        val lines = listOf(
            "• ",
            "Cuire 15 min.",
            "POUR 4 PERSONNES",
            "200 g de pommes",
            "200 g de pommes (bio)"
        )

        val sections = Ocr3CategorizerOneColumnInstructionFirst.categorizeInvertedRecipe(lines, vocabulary)
        assertThat(sections.rawIngredientsList).hasSize(2)
        assertThat(sections.rawInstructionsList).contains("Cuire 15 min.")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExhaustiveBranchCoverage_Lines40_53_57_102_122_135_184() {
        // 1. Line 40: step number without action verb ("1) Étape initiale")
        val linesStepNoAction = listOf(
            "1) Étape initiale",
            "Suite de la recette",
            "POUR 4 PERSONNES",
            "200 g de farine"
        )
        assertThat(Ocr3CategorizerOneColumnInstructionFirst.isInvertedRecipe(linesStepNoAction, vocabulary)).isTrue()

        // 2. Line 53: parsed quantity != null with action verb or blank name
        val linesQtyWithAction = listOf(
            "Préchauffer le four 200°C",
            "Cuire 20 min",
            "200 g coupez les oignons"
        )
        assertThat(Ocr3CategorizerOneColumnInstructionFirst.isInvertedRecipe(linesQtyWithAction, vocabulary)).isFalse()

        val linesNoIngrBottom = listOf(
            "Préchauffer le four 200°C",
            "Cuire 20 min",
            "Étape finale"
        )
        assertThat(Ocr3CategorizerOneColumnInstructionFirst.isInvertedRecipe(linesNoIngrBottom, vocabulary)).isFalse()

        val linesQtyOnlyNumber = listOf(
            "Préchauffer le four 200°C",
            "Cuire 20 min",
            "200"
        )
        assertThat(Ocr3CategorizerOneColumnInstructionFirst.isInvertedRecipe(linesQtyOnlyNumber, vocabulary)).isFalse()

        // 3. Line 102: "vinaigre de vin" (contains "vin" AND "vinaigre") & "vinaigrette au vin"
        val linesVinaigre = listOf(
            "Mélanger les ingrédients.",
            "POUR 4 PERSONNES",
            "2 c. à s. de vinaigre de vin",
            "vinaigrette au vin",
            "200 g de farine"
        )
        val secVinaigre = Ocr3CategorizerOneColumnInstructionFirst.categorizeInvertedRecipe(linesVinaigre, vocabulary)
        assertThat(secVinaigre.rawIngredientsList).contains("2 c. à s. de vinaigre de vin")

        // 4. Line 105: Wine header preceded by hyphen
        val linesWineHyphen = listOf(
            "Conserver au frais -",
            "Notre vin : Bordeaux Graves 1995 75 cl",
            "POUR 4 PERSONNES",
            "200 g de farine"
        )
        val secWineHyphen = Ocr3CategorizerOneColumnInstructionFirst.categorizeInvertedRecipe(linesWineHyphen, vocabulary)
        assertThat(secWineHyphen.rawInstructionsList).isNotEmpty()

        // 5. Duplicate sources (Line 140)
        val linesDupSources = listOf(
            "Mélanger et cuire 15 min.",
            "POUR 4 PERSONNES",
            "Hôtel Hilton, Place Rogier 20, 1000 BRUXELLES",
            "Hôtel Hilton, Place Rogier 20, 1000 BRUXELLES",
            "200 g de farine (bio)"
        )
        val secDupSources = Ocr3CategorizerOneColumnInstructionFirst.categorizeInvertedRecipe(linesDupSources, vocabulary)
        assertThat(secDupSources.detectedSourceList).hasSize(1)
        assertThat(secDupSources.ingredientKeywords).contains("bio")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtractKeywordsFromText_AllBranches() {
        // 1. info is null
        val keywordsNull = Ocr3CategorizerOneColumnInstructionFirst.extractKeywordsFromText("farine", null)
        assertThat(keywordsNull).containsExactly("farine")

        // 2. info is blank string
        val keywordsBlank = Ocr3CategorizerOneColumnInstructionFirst.extractKeywordsFromText("farine", "   ")
        assertThat(keywordsBlank).containsExactly("farine")

        // 3. info is non-blank string
        val keywordsInfo = Ocr3CategorizerOneColumnInstructionFirst.extractKeywordsFromText("farine", "bio")
        assertThat(keywordsInfo).containsExactly("farine", "bio")
    }
}
