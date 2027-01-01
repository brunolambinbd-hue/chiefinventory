package com.chefinventory.app.utils

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyString
import org.mockito.MockedStatic
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeOcrParserTest {

    private lateinit var mockedLog: MockedStatic<Log>
    private lateinit var vocabulary: OcrVocabulary
    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        mockedLog = Mockito.mockStatic(Log::class.java)
        mockedLog.`when`<Int> { Log.d(anyString(), anyString()) }.thenAnswer { invocation ->
            println("LOG D [${invocation.getArgument<String>(0)}]: ${invocation.getArgument<String>(1)}")
            0
        }

        vocabulary = OcrVocabularyLoader.loadFromProjectResources()
    }

    @After
    fun tearDown() {
        mockedLog.close()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParse_EmptyAndBlankText_ReturnsEmptyResult() {
        val emptyResult = RecipeOcrParser.parse("", vocabulary)
        assertThat(emptyResult.title).isNull()
        assertThat(emptyResult.ingredients.orEmpty()).isEmpty()

        val blankResult = RecipeOcrParser.parse("   \n\t  ", vocabulary)
        assertThat(blankResult.title).isNull()
        assertThat(blankResult.ingredients.orEmpty()).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParse_ResourcesOverloadAndDegradedNoiseOcr() {
        val rawOcr = """
            !!! ??? ### 12345
            Tarte aux Fraises
            Ingrédients pour 4 personnes : 250g de fraises, 100g de sucre, 1 pâte sablée. 450 kcal
            Préparation : Faire cuire la pâte à blanc pendant 15 minutes. Garnir avec les fraises.
            Difficulté : facile. Prix : bon marché
        """.trimIndent()

        // Test Resources overload
        val resultFromRes = RecipeOcrParser.parse(rawOcr, context.resources)
        assertThat(resultFromRes.title).isNotNull()
        assertThat(resultFromRes.servings).isEqualTo("4")
        assertThat(resultFromRes.kcalPerServing).isEqualTo("450")
        assertThat(resultFromRes.difficulty).isEqualTo("facile")
        assertThat(resultFromRes.priceRating).isEqualTo(RecipeMetadataParser2_BlockB_Price.PRICE_LOW)

        // Test severely corrupted noise line
        val noiseOnlyOcr = "12345 !@#\$%^&*() ___ --"
        val noiseResult = RecipeOcrParser.parse(noiseOnlyOcr, vocabulary)
        assertThat(noiseResult.title).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParse_ScenarioAubergineConrad() {
        val ocrText = """
            CONRAD
            Nahit YILMAZ
            HôConrad International, avenue Louise 71, 1050 BRUXELLES
            : 02/542.42.42
            175 alade d'aubergines
            Plongez les aubergines dans l'eau bouillante et retirez la peau, Hachez la chair et faites-la suer dans un peu de beurre avec l'ail haché et le piment émincé fin. Assaisonnez. Ajoutez le jus de citron et le persil haché. Servez frais, décorez de tomates et accompagnez de tranches de pain grillé.
            Ingrédients pour 4 personnes
            23 20 6 aubergines moyennes (t l kg) 1 ou 2 citrons 150 g de beurre 1 piment rouge persil haché 2 gousses d'ail sel, poivre M.O.
            Rousse Région Merlot (vin rouge de Bulgarie)
            pour 4 personnes
        """.trimIndent()

        val result = RecipeOcrParser.parse(ocrText, vocabulary)

        val wine = result.wine ?: ""
        val containsMerlotOrBulgarie = wine.contains("Merlot", ignoreCase = true) || wine.contains("Bulgarie", ignoreCase = true)
        assertWithMessage("Vin contient Merlot ou Bulgarie").that(containsMerlotOrBulgarie).isTrue()

        assertThat(result.servings).isEqualTo("4")

        val source = result.source ?: ""
        assertThat(source).contains("Nahit YILMAZ")

        val ing = result.ingredients ?: ""
        assertThat(ing).ignoringCase().contains("aubergines moyennes")
        assertThat(ing).contains("1 ou")
        assertThat(ing).contains("2 citrons")
        assertThat(ing).contains("150 g de beurre")
        assertThat(ing).ignoringCase().contains("persil haché")
        assertThat(ing).contains("2 gousses d'ail")

        val inst = result.instructions ?: ""
        assertThat(inst).contains("Plongez les aubergines")
        assertThat(inst).contains("Servez frais")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParse_ScenarioAvocatHilton() {
        val ocrText = """
            INGRÉDIENTS
            | avocat
            200 g de haricots princesses
            200 g de saumon cru
            aneth
            6 c. à soupe d'huile d'olive
            le jus de 1/2 citron
            lc. à café de miel
            lc. à soupe de vinaigre
            sel et poivre alade d'avocat et princesses
            Faites cuire les haricots princesses 10 à 15 minutes jusqu'à ce que vous puissiez y piquer facilement une fourchette. Retirez le jus de cuisson et passez
            les haricots sous un jet d'eau froide.
            •Coupez les haricots en deux.
            •Préparez une vinaigrette avec
            T'huile d'olive, le jus de citron, le miel, le vinaigre, du sel et du poivre.
            • Répartissez la salade sur 4 assiettes.
            Chardonnay Domaine des Roches
            Hôtel Hilton, Place Rogier 20, 1000 BRUXELLES
        """.trimIndent()

        val result = RecipeOcrParser.parse(ocrText, vocabulary)

        val wine = result.wine ?: ""
        assertThat(wine).ignoringCase().contains("Chardonnay")

        val source = result.source ?: ""
        assertThat(source).ignoringCase().contains("Hilton")

        val ingLower = (result.ingredients ?: "").lowercase()
        assertThat(ingLower).contains("avocat")
        assertThat(ingLower).contains("haricots princesses")
        assertThat(ingLower).contains("saumon cru")

        val inst = result.instructions ?: ""
        assertThat(inst).contains("Faites cuire")
        assertThat(inst).contains("Coupez")
        assertThat(inst).contains("Répartissez")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParse_NarrativeStyleRecipe() {
        val ocrText = """
            Gâteau au Chocolat Express
            Mélangez 200 g de chocolat noir fondu avec 100 g de beurre et 3 œufs. 
            Ajoutez 80 g de farine et 100 g de sucre.
            Faites cuire au four pendant 20 minutes à 180°C.
        """.trimIndent()

        val result = RecipeOcrParser.parse(ocrText, vocabulary)

        assertThat(result.title).contains("Gâteau")
        assertThat(result.instructions).contains("cuire au four")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParse_MLKitVisionText_And_LogTddTestCodeGenerator_ExhaustiveCoverage() {
        // 1. Mock ML Kit Vision Text
        val mockVisionText = Mockito.mock(com.google.mlkit.vision.text.Text::class.java)
        val mockBlock = Mockito.mock(com.google.mlkit.vision.text.Text.TextBlock::class.java)
        val mockLine1 = Mockito.mock(com.google.mlkit.vision.text.Text.Line::class.java)
        val mockLine2 = Mockito.mock(com.google.mlkit.vision.text.Text.Line::class.java)

        Mockito.`when`(mockVisionText.textBlocks).thenReturn(listOf(mockBlock))
        Mockito.`when`(mockBlock.lines).thenReturn(listOf(mockLine1, mockLine2))
        Mockito.`when`(mockLine1.text).thenReturn("15 min")
        Mockito.`when`(mockLine1.boundingBox).thenReturn(android.graphics.Rect(10, 10, 100, 30))
        Mockito.`when`(mockLine2.text).thenReturn("200 g de farine")
        Mockito.`when`(mockLine2.boundingBox).thenReturn(null)

        val mockBitmap = Mockito.mock(android.graphics.Bitmap::class.java)
        val visionResult = RecipeOcrParser.parse(
            visionText = mockVisionText,
            vocabulary = vocabulary,
            bitmap = mockBitmap,
            offTaxonomyList = listOf("farine")
        )
        assertThat(visionResult).isNotNull()

        val visionResResult = RecipeOcrParser.parse(
            visionText = mockVisionText,
            res = context.resources,
            offTaxonomyList = listOf("farine")
        )
        assertThat(visionResResult).isNotNull()

        // 2. parse(rawLines, vocabulary, offTaxonomyList)
        val rawLinesResult = RecipeOcrParser.parse(
            rawLines = listOf("Tarte aux pommes", "200 g de farine"),
            vocabulary = vocabulary,
            offTaxonomyList = listOf("farine")
        )
        assertThat(rawLinesResult.title).contains("Tarte")

        // 3. parse(lines2D, vocabulary, offTaxonomyList)
        val line2D1 = OcrTextLine("Tarte aux pommes", top = 10, left = 10, bottom = 30, right = 200)
        val line2D2 = OcrTextLine("200 g de farine", top = 50, left = 10, bottom = 70, right = 200)
        val lines2DResult = RecipeOcrParser.parse(
            lines2D = listOf(line2D1, line2D2),
            vocabulary = vocabulary,
            offTaxonomyList = listOf("farine")
        )
        assertThat(lines2DResult.title).contains("Tarte")

        // 4. parse(fullText, res, offTaxonomyList)
        val fullTextResult = RecipeOcrParser.parse(
            fullText = "Tarte aux pommes\n200 g de farine\nNutri-Score A\nBordeaux 1995\nMarmiton",
            res = context.resources,
            offTaxonomyList = listOf("farine")
        )
        assertThat(fullTextResult.nutriScore).isEqualTo("A")

        // 5. logTddTestCodeGenerator with complete result and empty/null result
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

        // 6. Standalone prep time badge & NutriScore invalid
        val standaloneResult = RecipeOcrParser.parse(
            fullText = "15 min\n200 g de farine\nNutri-Score Z\nSource: Marmiton",
            vocabulary = vocabulary
        )
        assertThat(standaloneResult.nutriScore).isNull()

        // 7. Resting time metadata log coverage & blank lines filter coverage (Line 135)
        val restingTimeResult = RecipeOcrParser.parse(
            fullText = "Tarte aux pommes\n   \n15 min de repos\n200 g de farine\nFaites cuire la pâte",
            vocabulary = vocabulary
        )
        assertThat(restingTimeResult.restingTime).isEqualTo("15")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtractEarlyPrepTime_DirectIsolationCoverage() {
        // 1. Valid 2D time badge ("20 min" at top=850, left=1282)
        val line2D = OcrTextLine("20 min", top = 850, left = 1282, bottom = 870, right = 1350)
        val prepTime = RecipeOcrParser.extractEarlyPrepTime(listOf(line2D))
        assertThat(prepTime).isEqualTo("20")

        // 2. Empty 2D lines list -> returns null
        assertThat(RecipeOcrParser.extractEarlyPrepTime(emptyList())).isNull()

        // 3. Non-time 2D line -> returns null
        val lineNoTime = OcrTextLine("200 g de farine", top = 10, left = 10, bottom = 30, right = 200)
        assertThat(RecipeOcrParser.extractEarlyPrepTime(listOf(lineNoTime))).isNull()

        // 4. Number < 5 min (e.g. "2 min") -> evaluates num < 5 to true
        val lineSmallNum = OcrTextLine("2 min", top = 10, left = 10, bottom = 30, right = 200)
        assertThat(RecipeOcrParser.extractEarlyPrepTime(listOf(lineSmallNum))).isNull()

        // 5. Number > 180 min (e.g. "200 min") -> evaluates num > 180 to true
        val lineBigNum = OcrTextLine("200 min", top = 10, left = 10, bottom = 30, right = 200)
        assertThat(RecipeOcrParser.extractEarlyPrepTime(listOf(lineBigNum))).isNull()

        // 6. Number in 5..180 in key set (e.g. "12 min") -> returns "12"
        val lineKeyNum = OcrTextLine("12 min", top = 10, left = 10, bottom = 30, right = 200)
        assertThat(RecipeOcrParser.extractEarlyPrepTime(listOf(lineKeyNum))).isEqualTo("12")

        // 7. Number in 5..180 not multiple of 5 and not in key set (e.g. "13 min") -> returns null
        val lineOddNum = OcrTextLine("13 min", top = 10, left = 10, bottom = 30, right = 200)
        assertThat(RecipeOcrParser.extractEarlyPrepTime(listOf(lineOddNum))).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testNormalizeLines_DirectIsolationCoverage() {
        val rawLines = listOf("Tarte aux pommes", "200 g de farine")
        val normalized = RecipeOcrParser.normalizeLines(rawLines, vocabulary.ocrSpellingRepairs)
        assertThat(normalized).hasSize(2)
        assertThat(normalized[0]).contains("Tarte aux pommes")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCleanLines_DirectIsolationCoverage() {
        val normalizedLines = listOf("Tarte aux pommes", "200 g de farine", "Source: Marmiton")
        val cleaningResult = RecipeOcrParser.cleanLines(normalizedLines, vocabulary)
        assertThat(cleaningResult.cleanedLines).isNotEmpty()
        assertThat(cleaningResult.earlyDetectedSources).contains("Marmiton")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtractTitleAndCategorize_DirectIsolationCoverage() {
        // 1. With detectable title
        val cleanedLines = listOf("Tarte aux pommes", "200 g de farine", "Faites cuire la pâte")
        val sections = RecipeOcrParser.extractTitleAndCategorize(
            cleanedLines, emptyList(), vocabulary, emptyList(), "15", listOf("Marmiton")
        )
        assertThat(sections.detectedTitle).contains("Tarte aux pommes")
        assertThat(sections.detectedPrepTime).isEqualTo("15")
        assertThat(sections.detectedSourceList).contains("Marmiton")

        // 2. Ingredients only without title -> evaluates !isNullOrBlank() to false
        val sectionsNoTitle = RecipeOcrParser.extractTitleAndCategorize(
            listOf("200 g de farine", "100 g de sucre"), emptyList(), vocabulary, emptyList(), null, emptyList()
        )
        assertThat(sectionsNoTitle.detectedTitle).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMergeSections_DirectIsolationCoverage() {
        val sections = RawSections().apply {
            rawIngredientsList.addAll(listOf("200 g de farine", "100 g de sucre"))
            rawInstructionsList.addAll(listOf("Mélanger la farine.", "Cuire au four."))
        }
        val (ingredients, instructions) = RecipeOcrParser.mergeSections(sections, vocabulary, emptyList())
        assertThat(ingredients).contains("200 g de farine")
        assertThat(instructions).contains("Mélanger la farine.")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifySections_DirectIsolationCoverage() {
        val sections = RawSections().apply {
            detectedTitle = "Tarte aux pommes"
            detectedSourceList.add("Marmiton")
            detectedWineList.add("Bordeaux 1995")
        }
        val mergedIngredients = listOf("200 g de farine", "100 g de sucre")
        val mergedInstructions = listOf("Mélanger la farine.", "Cuire au four.")

        val beautified = RecipeOcrParser.beautifySections(mergedIngredients, mergedInstructions, sections, vocabulary, emptyList())
        assertThat(beautified.finalIngredients).contains("200 g de farine")
        assertThat(beautified.finalInstructions).contains("Mélanger la farine.")
        assertThat(beautified.finalWines).contains("Bordeaux 1995")
        assertThat(beautified.finalSources).contains("Marmiton")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBuildFinalResult_DirectIsolationCoverage() {
        val beautified = BeautifiedSections(
            finalIngredients = listOf("200 g de farine"),
            finalInstructions = listOf("Cuire au four."),
            finalWines = listOf("Bordeaux 1995"),
            finalSources = listOf("Marmiton")
        )
        val sections = RawSections().apply {
            detectedTitle = "tarte aux pommes"
            detectedServings = "4"
            detectedPrepTime = "15"
            detectedCookTime = "20"
            detectedNutriScore = "a"
        }
        val result = RecipeOcrParser.buildFinalResult(beautified, sections, "Dessert")

        assertThat(result.title).isEqualTo("Tarte aux pommes")
        assertThat(result.category).isEqualTo("Dessert")
        assertThat(result.nutriScore).isEqualTo("A")
        assertThat(result.wine).isEqualTo("Bordeaux 1995")
        assertThat(result.source).isEqualTo("Marmiton")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testRecipeOcrParser_ConvenienceOverloadsCoverage() {
        val mockVisionText = Mockito.mock(com.google.mlkit.vision.text.Text::class.java)
        Mockito.`when`(mockVisionText.textBlocks).thenReturn(emptyList())
        Mockito.`when`(mockVisionText.text).thenReturn("")

        // 1. Line 35: parse(visionText: Text, res: Resources)
        val res1 = RecipeOcrParser.parse(mockVisionText, context.resources)
        assertThat(res1).isNotNull()

        // 2. Line 52: parse(visionText: Text, vocabulary: OcrVocabulary)
        val res2 = RecipeOcrParser.parse(mockVisionText, vocabulary)
        assertThat(res2).isNotNull()

        // 3. Line 58: parse(visionText: Text, vocabulary: OcrVocabulary, bitmap: Bitmap?)
        val res3 = RecipeOcrParser.parse(mockVisionText, vocabulary, bitmap = null)
        assertThat(res3).isNotNull()

        // 4. Line 55: parse(visionText: Text, res: Resources, bitmap: Bitmap?, offTaxonomyList: List<String>)
        val res4 = RecipeOcrParser.parse(mockVisionText, context.resources, bitmap = null, offTaxonomyList = emptyList())
        assertThat(res4).isNotNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testRenameNutriScoreDebugFile_AbsentPresentAndExceptionBranches() {
        val tempDir = java.nio.file.Files.createTempDirectory("nutriscore_rename_test").toFile()
        try {
            // 1. Fichier absent -> aucune création ni exception (exists() == false)
            RecipeOcrParser.renameNutriScoreDebugFile("Tarte à l'oignon") { tempDir }
            assertThat(tempDir.listFiles()).isEmpty()

            // 2. Fichier présent -> renommé avec slug normalisé (exists() == true)
            val oldFile = java.io.File(tempDir, "nutriscore_scanned_recipe.png")
            oldFile.writeText("png-stub")
            RecipeOcrParser.renameNutriScoreDebugFile("Tarte à l'oignon") { tempDir }
            assertThat(oldFile.exists()).isFalse()
            assertThat(java.io.File(tempDir, "nutriscore_tarte_a_l_oignon.png").exists()).isTrue()

            // 3. Erreur d'accès disque -> attrapée sans propager d'exception (catch)
            RecipeOcrParser.renameNutriScoreDebugFile("Tarte aux pommes") {
                throw SecurityException("Storage permission denied")
            }
        } finally {
            tempDir.deleteRecursively()
        }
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
    fun testParseWithAndroidResources_ScenarioAubergineConrad() {
        val ocrText = """
            CONRAD
            BR
            LS
            Nahit YILMAZ
            Hôtel Conrad International
            avenue Louise 71
            1050 BRUXELLES
            Tél. : 02/542.42.42
            e
            175
            saveur de
            alade d'aubergines
            Plongez les aubergines dans l'eau bouillante et retirez la peau, Hachez la chair et faites-la suer dans
            un peu de beurre avec l'ail haché et le piment émincé fin. Assaisonnez. Ajoutez le jus de citron et
            le persil haché. Servez frais, décorez de tomates et accompagnez de tranches de pain grillé.
            23
            20
            Ingrédients pour 4 personnes
            6 aubergines moyennes (t l kg)
            1 ou 2 citrons
            150 g de beurre
            I piment rouge
            persil haché
            2 gousses d'ail
            sel, poivre
            Pour la décoration: tomates
            Notre vin conseillé
            Rousse Région Merlot
            (vin rouge de Bulgarie)
            M.O.
        """.trimIndent()

        val result = RecipeOcrParser.parse(ocrText, context.resources)

        assertThat(result.title).isEqualTo("Salade d'aubergines")
        val ing = (result.ingredients ?: "").replace(Regex("\\s+"), " ")
        assertThat(ing).contains("6 aubergines moyennes")
        assertThat(ing).contains("150 g de beurre")
        assertThat(ing).ignoringCase().contains("sel")
        assertThat(ing).ignoringCase().contains("poivre")

        val source = result.source ?: ""
        assertThat(source).ignoringCase().contains("Hôtel")
        assertThat(source).contains("02/542.42.42")
        assertThat(result.servings).isEqualTo("4")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseWithAndroidResources_ScenarioAvocatPrincesses() {
        val ocrText = """
            INGRÉDIENTS
            | avocat
            200 g de haricots princesses
            200 g de saumon cru
            aneth
            6 c. à soupe d'huile d'olive
            le jus de 1/2 citron
            lc. à café de miel
            lc. à soupe de vinaigre
            sel et poivre alade d'avocat et princesses
            Faites cuire les haricots princesses 10 à 15 minutes jusqu'à ce que vous puissiez y piquer facilement une fourchette. Retirez le jus de cuisson et passez
            les haricots sous un jet d'eau froide.
            •Coupez les haricots en deux.
            •Préparez une vinaigrette avec
            T'huile d'olive, le jus de citron, le miel, le vinaigre, du sel et du poivre.
            •Répartissez la salade sur 4 assiettes.
            Chardonnay Domaine des Roches
            Hôtel Hilton, Place Rogier 20, 1000 BRUXELLES
            pour 4 personnes
        """.trimIndent()

        val result = RecipeOcrParser.parse(ocrText, context.resources)

        val ing = (result.ingredients ?: "").replace(Regex("\\s+"), " ")
        assertThat(ing).contains("1 avocat")
        assertThat(ing).ignoringCase().contains("sel et poivre")
        assertThat(ing).contains("200 g de haricots")

        val inst = result.instructions ?: ""
        assertThat(inst).contains("Préparez une vinaigrette avec l'huile d'olive")
        assertThat(inst).contains("les haricots sous un jet d'eau froide")

        assertThat(result.wine ?: "").ignoringCase().contains("Chardonnay")
        assertThat(result.servings).isEqualTo("4")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseWithAndroidResources_ScenarioSaladeOceane() {
        val ocrText = """
            INGRÉDIENTS
            POUR
            4 PERSONNES
            250 g de crevettes
            grises décortiquées
            4 petites tomates
            (ou 2 grosses)
            l beau chicon
            I2 salade frisée
            l orange
            250 g de yaourt nature
            2 c. à soupe de
            mayonnaise
            2 c. à soupe de ketchup
            lc.à soupe de
            ciboulette hachée
            Tabasco
            sel et poivre
            Salade océane
            • Prélevez finement le zeste de
            l'orange, taillez-le en fins bâton-
            nets que vous plongez 1 minute
            dans un fond d'eau bouillante.
            Rafraîchissez à l'eau froide et lais-
            sez bien égoutter.
            • Mélangez le yaourt, le ketchup,
            la mayonnaise et la ciboulette.
            Ajoutez du Tabasco selon vos
            goûts, salez et poivrez. Réservez.
            • Lavez et essorez la salade, ajou-
            tez-y le chicon nettoyé et émincé.
            Disposez sur de grandes assiettes
            et saupoudrez de zeste d'orange.
            •Coupez les tomates en huit,
            répartissez-les sur les assiettes et
            garnissez le centre de crevettes
            grises.
            • Servez frais (ne laissez pas trop
            longtemps en attente); présentez la
            sauce à part.
            VIN CONSEILLĖ
            Touraine,
            Sauvignon blanc, 1995, 75 cl
            TOCRAINE
            SAETICsox
        """.trimIndent()

        val result = RecipeOcrParser.parse(ocrText, context.resources)

        val title = result.title ?: ""
        val ing = result.ingredients ?: ""
        val inst = result.instructions ?: ""
        val wine = result.wine ?: ""

        assertThat(title).ignoringCase().contains("Salade océane")
        assertThat(ing).ignoringCase().doesNotContain("Salade océane")
        assertThat(wine).ignoringCase().doesNotContain("Salade océane")

        val expectedIngredientsWithQty = listOf(
            "250 g de crevettes grises décortiquées",
            "4 petites tomates (ou 2 grosses)",
            "1 beau chicon",
            "1/2 salade frisée",
            "1 orange",
            "250 g de yaourt nature",
            "2 c. à soupe de mayonnaise",
            "2 c. à soupe de ketchup",
            "1 c. à soupe de ciboulette hachée"
        )
        for (item in expectedIngredientsWithQty) {
            assertThat(ing).ignoringCase().contains(item)
            assertThat(inst).ignoringCase().doesNotContain(item)
            assertThat(title).ignoringCase().doesNotContain(item)
            assertThat(wine).ignoringCase().doesNotContain(item)
        }
        assertThat(ing).ignoringCase().contains("Tabasco")
        assertThat(ing).ignoringCase().contains("sel et poivre")

        val expectedInstructions = listOf(
            "Prélevez finement le zeste de l'orange, taillez-le en fins bâtonnets que vous plongez 1 minute dans un fond d'eau bouillante.",
            "Rafraîchissez à l'eau froide et laissez bien égoutter.",
            "Mélangez le yaourt, le ketchup",
            "la mayonnaise et la ciboulette.",
            "Ajoutez du Tabasco selon vos goûts, salez et poivrez.",
            "Réservez.",
            "Lavez et essorez la salade, ajoutez-y le chicon nettoyé et émincé.",
            "Disposez sur de grandes assiettes et saupoudrez de zeste d'orange.",
            "Coupez les tomates en huit.",
            "Garnissez le centre de crevettes grises.",
            "Servez frais (ne laissez pas trop longtemps en attente); présentez la sauce à part."
        )
        for (line in expectedInstructions) {
            assertThat(inst).ignoringCase().contains(line)
            assertThat(ing).ignoringCase().doesNotContain(line)
        }

        assertThat(result.servings).isEqualTo("4")
        assertThat(wine).ignoringCase().contains("Touraine")
        assertThat(wine).ignoringCase().contains("Sauvignon blanc")
        assertThat(ing).ignoringCase().doesNotContain("Touraine")
        assertThat(inst).ignoringCase().doesNotContain("Touraine")
    }
}
