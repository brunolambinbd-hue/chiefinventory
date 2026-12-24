package com.chefinventory.app.utils

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.google.common.truth.Truth.assertThat
import com.google.mlkit.vision.text.Text
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Tests unitaires ciblés améliorant la couverture en branches des utilitaires centraux de
 * `com.chefinventory.app.utils` (`StandardCatalogLoader`, `OcrNutriScoreBitmapAnalyzer`,
 * `CanonicalIngredientResolver`, `OcrVocabularyLoader`, `RecipeShoppingPlanner`, `OcrRegexes`,
 * `OcrRegexesDynamicHelpers`, `RecipeMetadataParser0_Nutrition`, `RecipeMetadataParser1_BlockA_ServingsDiff`,
 * `RecipeMetadataParser3_BlockC_Times`, `RecipeOcrParser`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UtilsCoreBranchCoverageTest {

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(System.getProperty("java.io.tmpdir"), "ci_utils_cov_${System.nanoTime()}")
        tempDir.mkdirs()
    }

    @After
    fun tearDown() {
        OcrVocabularyLoader.clearCache()
        tempDir.deleteRecursively()
    }

    /**
     * Couvre les branches diagnostiques et de repli de [StandardCatalogLoader] :
     * tableau inconnu (`Placard`), balise non-`<item>` dans `<string-array>`, `<string-array>` vide,
     * XML avec commentaires `<!--` et `<?xml`, syntaxe invalide en fin de ligne / ligne vide, et `IOException`.
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testStandardCatalogLoader_DiagnosticAndFallbackBranches() {
        // 1. Tableau inconnu -> fallback "Placard" + enfant non-<item> ignoré + commentaire XML
        val xmlUnknownArray = """
            <?xml version="1.0" encoding="utf-8"?>
            <!-- Commentaire d'en-tête -->
            <resources>
                <string-array name="catalog_custom_zone">
                    <other>ignore me</other>
                    <item>   </item>
                    <item>Pâtes|500|g|Épicerie|PERMANENT|100|1</item>
                </string-array>
            </resources>
        """.trimIndent()
        val (unknownItems, unknownErr) = StandardCatalogLoader.loadFromInputStreamWithDiagnostics(
            xmlUnknownArray.byteInputStream(Charsets.UTF_8),
        )
        assertThat(unknownErr).isNull()
        assertThat(unknownItems).hasSize(1)
        assertThat(unknownItems[0].defaultLocationName).isEqualTo("Placard")

        // 1b. XML malformé avec erreur sur ligne vide finale -> fallback lastNonBlankIdx
        val (_, brokenTailErr) = StandardCatalogLoader.loadFromInputStreamWithDiagnostics(
            "<resources>\n<item>test</item>\n\n".byteInputStream(Charsets.UTF_8),
        )
        assertThat(brokenTailErr).contains("Erreur de syntaxe XML")

        // 2. <string-array> sans aucun <item> -> diagnostic pointant sur <string-array>
        val xmlEmptyArray = """
            <?xml version="1.0" encoding="utf-8"?>
            <!-- Commentaire -->
            <resources>
                <string-array name="catalog_cave">
                </string-array>
            </resources>
        """.trimIndent()
        val resEmptyArray = StandardCatalogLoader.loadFromInputStreamWithDiagnostics(
            xmlEmptyArray.byteInputStream(Charsets.UTF_8)
        )
        assertThat(resEmptyArray.items).isEmpty()
        assertThat(resEmptyArray.errorMessage).contains("<string-array")

        // 3. XML invalide dont la dernière ligne non vide sert de repli (EOF après lignes vides)
        val xmlEof = "<?xml version=\"1.0\"?>\n<resources>\n  <string-array name=\"catalog_cave\">\n\n\n"
        val resEof = StandardCatalogLoader.loadFromInputStreamWithDiagnostics(
            xmlEof.byteInputStream(Charsets.UTF_8)
        )
        assertThat(resEof.items).isEmpty()
        assertThat(resEof.errorMessage).isNotNull()

        // 4. XML vide uniquement avec commentaires/header -> pas de <item> ni <string-array>
        val xmlOnlyComment = "<?xml version=\"1.0\"?>\n<!-- seulement un commentaire -->\n<resources/>"
        val resOnlyComment = StandardCatalogLoader.loadFromInputStreamWithDiagnostics(
            xmlOnlyComment.byteInputStream(Charsets.UTF_8)
        )
        assertThat(resOnlyComment.items).isEmpty()
        assertThat(resOnlyComment.errorMessage).isNotNull()

        // 5. loadFromInputStream sur flux en erreur propage IOException + loadFromResources attrape Exception (ligne 77)
        val failingStream = object : java.io.InputStream() {
            override fun read(): Int = throw java.io.IOException("stream read boom")
        }
        var caughtIo = false
        try {
            StandardCatalogLoader.loadFromInputStream(failingStream)
        } catch (_: java.io.IOException) {
            caughtIo = true
        }
        assertThat(caughtIo).isTrue()

        val mockFailingRes = mock<Resources>()
        whenever(mockFailingRes.getStringArray(any())).thenThrow(RuntimeException("Res error"))
        assertThat(StandardCatalogLoader.loadFromResources(mockFailingRes)).isEmpty()
    }

    /**
     * Couvre toutes les plages HSV (A, B, C, D, E bas/haut, gris/noir/bleu -> `null`),
     * la détection de hauteur de badge et les échecs de sauvegarde dans [OcrNutriScoreBitmapAnalyzer].
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testOcrNutriScoreBitmapAnalyzer_AllHueRangesAndSaveErrorBranches() {
        val gradeColors = listOf(
            Color.HSVToColor(floatArrayOf(125f, 0.9f, 0.8f)) to "A",
            Color.HSVToColor(floatArrayOf(80f, 0.9f, 0.8f)) to "B",
            Color.HSVToColor(floatArrayOf(45f, 0.9f, 0.9f)) to "C",
            Color.HSVToColor(floatArrayOf(20f, 0.9f, 0.9f)) to "D",
            Color.HSVToColor(floatArrayOf(5f, 0.9f, 0.8f)) to "E",
            Color.HSVToColor(floatArrayOf(350f, 0.9f, 0.8f)) to "E"
        )
        for ((color, expectedGrade) in gradeColors) {
            val bmp = Bitmap.createBitmap(100, 50, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.WHITE)
            // Dessine une bande colorée haute de 35 px (> 20% de 50) dans la tranche centrale
            for (x in 30 until 70) {
                for (y in 5 until 40) {
                    bmp.setPixel(x, y, color)
                }
            }
            val detected = OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(
                bitmap = bmp,
                bounds = Rect(0, 0, 100, 50),
                rawOcrText = "ABCDE"
            )
            assertThat(detected).isEqualTo(expectedGrade)
            bmp.recycle()
        }

        // Couleurs neutres/hors Nutri-Score : gris (sat < 0.15), noir (val < 0.15), bleu (hue ~220°) -> null
        val nonGradeColors = listOf(
            Color.HSVToColor(floatArrayOf(120f, 0.05f, 0.8f)),
            Color.HSVToColor(floatArrayOf(120f, 0.9f, 0.05f)),
            Color.HSVToColor(floatArrayOf(220f, 0.9f, 0.8f))
        )
        for (color in nonGradeColors) {
            val bmp = Bitmap.createBitmap(100, 50, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(color)
            val detected = OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(
                bitmap = bmp,
                bounds = Rect(0, 0, 100, 50),
                rawOcrText = "ABCDE"
            )
            assertThat(detected).isNull()
            bmp.recycle()
        }

        // Hauteur colorée trop petite (< 20% de cropHeight) -> rejetée (null)
        val tinyBandBmp = Bitmap.createBitmap(100, 50, Bitmap.Config.ARGB_8888)
        tinyBandBmp.eraseColor(Color.WHITE)
        val greenA = Color.HSVToColor(floatArrayOf(125f, 0.9f, 0.8f))
        for (x in 20 until 80) {
            for (y in 20 until 23) {
                tinyBandBmp.setPixel(x, y, greenA)
            }
        }
        assertThat(
            OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(tinyBandBmp, Rect(0, 0, 100, 50), "ABCDE")
        ).isNull()

        // saveNutriScoreCropToFile : cropWidth < 5, cropHeight < 5 et fichier cible étant un répertoire -> false
        assertThat(
            OcrNutriScoreBitmapAnalyzer.saveNutriScoreCropToFile(tinyBandBmp, Rect(0, 0, 3, 40), File(tempDir, "w.png"))
        ).isFalse()
        assertThat(
            OcrNutriScoreBitmapAnalyzer.saveNutriScoreCropToFile(tinyBandBmp, Rect(0, 0, 40, 3), File(tempDir, "h.png"))
        ).isFalse()
        assertThat(
            OcrNutriScoreBitmapAnalyzer.saveNutriScoreCropToFile(tinyBandBmp, Rect(0, 0, 40, 40), tempDir)
        ).isFalse()
        tinyBandBmp.recycle()
    }

    /**
     * Couvre les branches limites de [CanonicalIngredientResolver] :
     * `canonicalId` vide/null, `parentsStr` vide/cycles/parents génériques, tokens courts/ignorés,
     * résolution langue étrangère `strippedBest` sans `rawBest`, et recherche n-grammes.
     */
    @Test
    @CoveredRequirement("4.6.1.1")
    fun testCanonicalIngredientResolver_EdgeAndHierarchyBranches() {
        val items = listOf(
            OpenFoodFactsTaxonomy(cleanName = "no", canonicalId = "   ", parentsStr = " , "),
            OpenFoodFactsTaxonomy(cleanName = "de", canonicalId = "en:short"),
            OpenFoodFactsTaxonomy(cleanName = "haricot vert", canonicalId = "en:green-bean", parentsStr = "en:food"),
            OpenFoodFactsTaxonomy(cleanName = "chain0", canonicalId = "en:c0", parentsStr = "en:c1"),
            OpenFoodFactsTaxonomy(cleanName = "chain1", canonicalId = "en:c1", parentsStr = "en:c2"),
            OpenFoodFactsTaxonomy(cleanName = "chain2", canonicalId = "en:c2", parentsStr = "en:c3"),
            OpenFoodFactsTaxonomy(cleanName = "chain3", canonicalId = "en:c3", parentsStr = "en:c4"),
            OpenFoodFactsTaxonomy(cleanName = "chain4", canonicalId = "en:c4", parentsStr = "en:c5"),
            OpenFoodFactsTaxonomy(cleanName = "chain5", canonicalId = "en:c5", parentsStr = "en:c6"),
            OpenFoodFactsTaxonomy(cleanName = "chain6", canonicalId = "en:c6", parentsStr = "en:c7"),
            OpenFoodFactsTaxonomy(cleanName = "sel", synonyms = "de, os, sel fin, sels", canonicalId = "en:salt", parentsStr = "en:food, en:seasoning"),
            OpenFoodFactsTaxonomy(cleanName = "lasagnes", synonyms = "lasaña, lasagne", canonicalId = "en:lasagne", parentsStr = "en:custom-pasta"),
            OpenFoodFactsTaxonomy(cleanName = "pâtes fraîches", synonyms = "pasta fresca", canonicalId = "en:custom-pasta", parentsStr = "en:lasagne"),
            OpenFoodFactsTaxonomy(
                cleanName = "huile d'olive",
                synonyms = "olive oil",
                canonicalId = "en:olive-oil",
                parentsStr = "en:plant-based-foods",
                multilingualNames = "olive oil, olio d'oliva"
            )
        )
        val resolver = CanonicalIngredientResolver(items)

        // Chaîne vide / espaces / mots très courts / pluriel composé
        assertThat(resolver.resolve("   ")).isNull()
        assertThat(resolver.resolve("a b")).isNull()
        assertThat(resolver.resolve("haricots verts")?.canonicalId).isEqualTo("en:green-bean")

        // Résolution avec préfixe/bruit commercial -> strippedBest != null alors que rawBest == null
        assertThat(resolver.resolve("500g lasaña integral 100%")?.canonicalId).isEqualTo("en:lasagne")

        // Résolution en langue étrangère sur nom composé multi-mots
        val foreign = resolver.resolveForeignNameToFrench("Organic olive oil extra")
        assertThat(foreign?.frenchCanonicalName).isEqualTo("huile d'olive")

        // Cycle de parents, profondeur > MAX_ANCESTOR_DEPTH, parent générique ignoré et recette non résolue
        assertThat(resolver.areEquivalent("lasagnes", "pâtes fraîches")).isTrue()
        assertThat(resolver.areEquivalent("sel", "huile d'olive")).isFalse()
        assertThat(resolver.areEquivalent("sel", "inconnu_xyz")).isFalse()
        assertThat(resolver.areEquivalent("inconnu_xyz", "sel")).isFalse()
        assertThat(resolver.areEquivalent("chain0", "chain6")).isFalse()
    }

    /**
     * Couvre les branches de repli de [OcrVocabularyLoader] (`loadFromContext` avec ressources vides
     * ou en erreur, `loadFromProjectResources` avec dossier temporaire XML contenant noms vides et `d'`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testOcrVocabularyLoader_FallbackAndCustomDirectoryBranches() {
        OcrVocabularyLoader.clearCache()

        // 1. Context mocké dont les ressources renvoient des tableaux vides -> fallback loadFromProjectResources()
        val mockCtxEmpty = mock<Context>()
        val mockResEmpty = mock<Resources>()
        whenever(mockCtxEmpty.resources).thenReturn(mockResEmpty)
        whenever(mockResEmpty.getStringArray(any())).thenReturn(emptyArray())
        val vocabFallbackEmpty = OcrVocabularyLoader.loadFromContext(mockCtxEmpty)
        assertThat(vocabFallbackEmpty).isNotNull()

        // 2. Context mocké qui lève une exception -> catch + fallback loadFromProjectResources()
        OcrVocabularyLoader.clearCache()
        val mockCtxFail = mock<Context>()
        whenever(mockCtxFail.resources).thenThrow(RuntimeException("Resources unavailable"))
        val vocabFallbackErr = OcrVocabularyLoader.loadFromContext(mockCtxFail)
        assertThat(vocabFallbackErr).isNotNull()

        // 3. loadFromProjectResources sur un répertoire temporaire contenant un XML minimal
        val resValuesDir = File(tempDir, "app/src/main/res/values").apply { mkdirs() }
        File(resValuesDir, "custom_ocr.xml").writeText(
            """
            <?xml version="1.0" encoding="utf-8"?>
            <resources>
                <string name="">ignored_empty</string>
                <string name="valid_key">val</string>
                <string-array name="">
                    <item>ignored</item>
                </string-array>
                <string-array name="pepper_de_origin_items">
                    <item>d'espelette</item>
                    <item>d’alep</item>
                    <item>   </item>
                </string-array>
                <string-array name="salt_variety_origins">
                    <item>d'himalaya</item>
                    <item>d’aveiro</item>
                </string-array>
            </resources>
            """.trimIndent(),
            Charsets.UTF_8
        )
        val customVocab = OcrVocabularyLoader.loadFromProjectResources(tempDir)
        assertThat(customVocab.pepperDeOriginItems).isNotEmpty()
        assertThat(customVocab.saltVarietyOrigins).isNotEmpty()

        // 4. Appel avec contexte réel Android -> met en cache puis réutilise le cache (ligne 57)
        OcrVocabularyLoader.clearCache()
        val v1 = OcrVocabularyLoader.loadFromContext(context)
        val v2 = OcrVocabularyLoader.loadFromContext(context)
        assertThat(v2).isSameInstanceAs(v1)
    }

    /**
     * Couvre les branches restantes de [RecipeShoppingPlanner.isOutOfStockPermanent], [OcrRegexes.Matching.buildUnitPrefixPattern],
     * [OcrRegexesDynamicHelpers], [RecipeMetadataParser0_Nutrition], [RecipeMetadataParser1_BlockA_ServingsDiff],
     * [RecipeMetadataParser3_BlockC_Times] et [RecipeOcrParser].
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSmallUtilsBranches_PlannerRegexesMetadataAndRecipeOcrParser() {
        // 1. RecipeShoppingPlanner.isOutOfStockPermanent : qty == null, qty <= threshold, qty > threshold & effectiveQty > 0
        assertThat(
            RecipeShoppingPlanner.isOutOfStockPermanent(
                Ingredient(name = "Sel", minThreshold = 1.0)
            )
        ).isTrue()
        assertThat(
            RecipeShoppingPlanner.isOutOfStockPermanent(
                Ingredient(name = "Lait", quantity = 1.0, minThreshold = 2.0)
            )
        ).isTrue()
        assertThat(
            RecipeShoppingPlanner.isOutOfStockPermanent(
                Ingredient(name = "Beurre", quantity = 3.0, minThreshold = 1.0)
            )
        ).isFalse()

        // 2. OcrRegexes.Matching.buildUnitPrefixPattern : unités vides + connecteurs non vides
        val connectorsOnlyVocab = OcrVocabulary(
            culinaryMeasurementUnits = emptyList(),
            ingredientConnectors = listOf("avec")
        )
        val builtPattern = OcrRegexes.Matching.buildUnitPrefixPattern(connectorsOnlyVocab)
        assertThat(builtPattern.containsMatchIn("avec tomates")).isTrue()

        // 3. OcrRegexesDynamicHelpers : verbes vides / < 3 caractères / valides
        val qPattern = OcrRegexesDynamicHelpers.getAFractionToQuarterPattern(listOf("", "ab", "cuire"))
        val tPattern = OcrRegexesDynamicHelpers.getThirdFractionPattern(listOf("", "ab", "cuire"))
        assertThat(qPattern.pattern).contains("cuire")
        assertThat(tPattern.pattern).contains("cuire")

        // 4. RecipeMetadataParser0_Nutrition : bounds == bitmap size, bounds partiel, bounds == null, pastille contrastée, déjà résolu, kcal = 000
        val bmp = Bitmap.createBitmap(100, 120, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        val rawSec1 = RawSections()
        RecipeMetadataParser0_Nutrition.processNutritionBlock(
            workingLine = "NUTRI-SCORE",
            lower = "nutri-score",
            results = rawSec1,
            bitmap = bmp,
            bounds = Rect(0, 0, 100, 120)
        )
        assertThat(rawSec1.detectedNutriScore).isEqualTo("PENDING")

        // Bounds partiels + déjà résolu ("A") avec bitmap uniforme -> conserve "A"
        val rawSecPartial = RawSections(detectedTitle = "Tarte", detectedNutriScore = "A")
        RecipeMetadataParser0_Nutrition.processNutritionBlock(
            workingLine = "NUTRI-SCORE",
            lower = "nutri-score",
            results = rawSecPartial,
            bitmap = bmp,
            bounds = Rect(15, 10, 80, 25)
        )
        assertThat(rawSecPartial.detectedNutriScore).isEqualTo("A")

        // Bitmap null + déjà résolu ("B") -> conserve "B"
        val rawSecNoBmp = RawSections(detectedNutriScore = "B")
        RecipeMetadataParser0_Nutrition.processNutritionBlock(
            workingLine = "NUTRI-SCORE",
            lower = "nutri-score",
            results = rawSecNoBmp
        )
        assertThat(rawSecNoBmp.detectedNutriScore).isEqualTo("B")

        // Pastille contrastée (grade "A" dominant) sur NUTRI-SCORE et sur multi-lettres "ABCDE"
        val pillBmp = Bitmap.createBitmap(100, 40, Bitmap.Config.ARGB_8888)
        pillBmp.eraseColor(Color.WHITE)
        for (x in 0 until 20) {
            for (y in 0 until 40) {
                pillBmp.setPixel(x, y, Color.rgb(0, 130, 60))
            }
        }
        val rawSecPillHeader = RawSections(detectedTitle = "Salade")
        RecipeMetadataParser0_Nutrition.processNutritionBlock(
            workingLine = "NUTRI-SCORE",
            lower = "nutri-score",
            results = rawSecPillHeader,
            bitmap = pillBmp
        )
        val rawSecPillMulti = RawSections(detectedTitle = "Salade")
        RecipeMetadataParser0_Nutrition.processNutritionBlock(
            workingLine = "ABCDE",
            lower = "abcde",
            results = rawSecPillMulti,
            bitmap = pillBmp,
            bounds = Rect(0, 0, 100, 40)
        )
        assertThat(rawSecPillMulti.detectedNutriScore).isEqualTo("A")

        val rawSec2 = RawSections(detectedTitle = "Tarte", detectedNutriScore = "A")
        RecipeMetadataParser0_Nutrition.processNutritionBlock(
            workingLine = "NUTRI-SCORE ABCDE",
            lower = "nutri-score abcde",
            results = rawSec2,
            bitmap = bmp
        )
        assertThat(rawSec2.detectedNutriScore).isEqualTo("A")

        val rawSecKcal = RawSections()
        RecipeMetadataParser0_Nutrition.processNutritionBlock(
            workingLine = "Energie 000 kcal Glucides 10 g",
            lower = "energie 000 kcal glucides 10 g",
            results = rawSecKcal
        )
        assertThat(rawSecKcal.detectedKcal).isEqualTo("0")
        bmp.recycle()
        pillBmp.recycle()

        // 5. RecipeMetadataParser1_BlockA_ServingsDiff : 000 kcal, portions hors 1..24, narrative verbs courts
        val secServ = RawSections()
        val shortVerbVocab = OcrVocabulary(stepActionKeywords = listOf("a", "mélanger"))
        RecipeMetadataParser1_BlockA_ServingsDiff.processServingsAndDifficulty(
            rawWorkingLine = "000 kcal Pour 99 personnes facile",
            line = "000 kcal Pour 99 personnes facile",
            results = secServ,
            vocabulary = shortVerbVocab
        )
        assertThat(secServ.detectedKcal).isEqualTo("0")
        assertThat(secServ.detectedServings).isNull()

        // 6. RecipeMetadataParser3_BlockC_Times : format combiné "15 min + 30 min" avec temps déjà détectés (lignes 154-155)
        val secTimes = RawSections(detectedPrepTime = "10", detectedCookTime = "20")
        RecipeMetadataParser3_BlockC_Times.processTimesBlock(
            rawWorkingLine = "15 min + 30 min",
            line = "15 min + 30 min",
            vocabulary = null,
            results = secTimes
        )
        assertThat(secTimes.detectedPrepTime).isEqualTo("10")
        assertThat(secTimes.detectedCookTime).isEqualTo("20")

        // 7. RecipeOcrParser surcharge parse(Text, Resources, Bitmap?, List<String>) (ligne 55)
        val mockVisionText = mock<Text>()
        whenever(mockVisionText.textBlocks).thenReturn(emptyList())
        val parsedEmpty = RecipeOcrParser.parse(mockVisionText, context.resources, offTaxonomyList = emptyList())
        assertThat(parsedEmpty.ingredients.orEmpty()).isEmpty()
    }
}
