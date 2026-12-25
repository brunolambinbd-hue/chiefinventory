package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test

/**
 * Test unitaire TDD d'isolation vérifiant le tri spatial 2D [Ocr2DSpatialLayoutSorter]
 * sur des BoundingBoxes mélangées (Haut en Bas, Gauche à Droite).
 */
class Ocr2DSpatialLayoutSorterTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSortSpatially_ReordersMixed2DBoundingBoxLinesInHumanReadingOrder() {
        val lineBottom = OcrTextLine("Mélangez le tout.", top = 400, left = 50, bottom = 430, right = 300)
        val lineMiddleRight = OcrTextLine("50 g de beurre", top = 200, left = 300, bottom = 230, right = 500)
        val lineTop = OcrTextLine("Tarte aux pommes", top = 100, left = 50, bottom = 130, right = 400)
        val lineMiddleLeft = OcrTextLine("200 g de farine", top = 200, left = 50, bottom = 230, right = 250)

        val outOfOrderInput = listOf(
            lineBottom,
            lineMiddleRight,
            lineTop,
            lineMiddleLeft
        )

        val sorted = Ocr2DSpatialLayoutSorter.sortSpatially(outOfOrderInput)

        val sortedTexts = sorted.map { it.text }

        assertWithMessage("Le tri spatial 2D doit réordonner les lignes du haut vers le bas et de gauche à droite")
            .that(sortedTexts)
            .containsExactly(
                "Tarte aux pommes",
                "200 g de farine",
                "50 g de beurre",
                "Mélangez le tout."
            )
            .inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSortSpatially_HandlesSingleOrEmptyList() {
        assertWithMessage("Une liste vide doit retourner une liste vide")
            .that(Ocr2DSpatialLayoutSorter.sortSpatially(emptyList()))
            .isEmpty()

        val singleLine = listOf(OcrTextLine("Titre seul", top = 10, left = 10, bottom = 30, right = 100))
        assertWithMessage("Une liste à un seul élément doit être retournée inchangée")
            .that(Ocr2DSpatialLayoutSorter.sortSpatially(singleLine))
            .containsExactlyElementsIn(singleLine)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAnalyzeSpatialDensity_AllColumnLayoutsAndEmptyInput() {
        val emptyResult = Ocr2DSpatialLayoutSorter.analyzeSpatialDensity(emptyList())
        assertWithMessage("Empty input returns columnCount 1").that(emptyResult.columnCount).isEqualTo(1)

        val blankResult = Ocr2DSpatialLayoutSorter.analyzeSpatialDensity(listOf(OcrTextLine("   ")))
        assertWithMessage("Blank lines return columnCount 1").that(blankResult.columnCount).isEqualTo(1)

        val lines3Col = listOf(
            OcrTextLine("Col 1 line", top = 100, left = 50, right = 200),
            OcrTextLine("Col 2 line A", top = 100, left = 700, right = 900),
            OcrTextLine("Col 2 line B", top = 150, left = 700, right = 900),
            OcrTextLine("Col 3 line", top = 100, left = 1400, right = 1800)
        )
        val result3Col = Ocr2DSpatialLayoutSorter.analyzeSpatialDensity(lines3Col)
        assertWithMessage("3-column layout detected").that(result3Col.columnCount).isEqualTo(3)

        val lines2Col = listOf(
            OcrTextLine("Col 2 line A", top = 100, left = 700, right = 900),
            OcrTextLine("Col 2 line B", top = 150, left = 700, right = 900),
            OcrTextLine("Col 2 line C", top = 200, left = 700, right = 900)
        )
        val result2Col = Ocr2DSpatialLayoutSorter.analyzeSpatialDensity(lines2Col)
        assertWithMessage("2-column layout detected").that(result2Col.columnCount).isEqualTo(2)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtractTitleBanners_ExhaustiveFilterAndBanners() {
        val (b1, p1) = Ocr2DSpatialLayoutSorter.extractTitleBanners(emptyList())
        assertWithMessage("Empty extractTitleBanners").that(b1).isEmpty()
        assertWithMessage("Empty extractTitleBanners body").that(p1).isEmpty()

        val lines = listOf(
            OcrTextLine("Superbe Gâteau au Chocolat et aux Noisettes", top = 50, left = 50, right = 600),
            OcrTextLine("• Bullet line", top = 100, left = 50, right = 600),
            OcrTextLine("1. Step line", top = 150, left = 50, right = 600),
            OcrTextLine("Mélanger la farine", top = 200, left = 50, right = 600),
            OcrTextLine("Ingrédients de la recette", top = 250, left = 50, right = 600),
            OcrTextLine("Pour 4 personnes", top = 300, left = 50, right = 600),
            OcrTextLine("200 g de farine avec 2 c. à soupe de sucre", top = 350, left = 50, right = 600)
        )

        val (banners, body) = Ocr2DSpatialLayoutSorter.extractTitleBanners(lines)
        assertWithMessage("Banners extracted").that(banners.map { it.text }).containsExactly("Superbe Gâteau au Chocolat et aux Noisettes")
        assertWithMessage("Body lines count").that(body.size).isEqualTo(6)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSortSpatially_2And3ColumnLayoutsAndTitleBannersOnly() {
        val banner1 = OcrTextLine("Superbe Gâteau au Chocolat et aux Noisettes", top = 50, left = 50, right = 600)
        val banner2 = OcrTextLine("Délicieux Moelleux aux Amandes Glacé", top = 90, left = 50, right = 600)

        val sortedBannersOnly = Ocr2DSpatialLayoutSorter.sortSpatially(listOf(banner2, banner1))
        assertWithMessage("Banners only sorted by Y").that(sortedBannersOnly.map { it.text }).containsExactly("Superbe Gâteau au Chocolat et aux Noisettes", "Délicieux Moelleux aux Amandes Glacé").inOrder()

        val line3Col1 = OcrTextLine("200 g de farine", top = 200, left = 50, right = 200)
        val line3Col2 = OcrTextLine("50 g de beurre", top = 200, left = 700, right = 900)
        val line3Col2B = OcrTextLine("100 g de sucre", top = 250, left = 700, right = 900)
        val line3Col3 = OcrTextLine("2 œufs frais", top = 200, left = 1400, right = 1800)

        val sorted3Col = Ocr2DSpatialLayoutSorter.sortSpatially(listOf(line3Col3, line3Col2B, line3Col1, line3Col2))
        assertWithMessage("3-column sort order").that(sorted3Col.map { it.text }).containsExactly("200 g de farine", "50 g de beurre", "100 g de sucre", "2 œufs frais").inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSortSingleColumn_UnitPrefixes_StandaloneTime_Gaps() {
        assertWithMessage("Empty sortSingleColumn").that(Ocr2DSpatialLayoutSorter.sortSingleColumn(emptyList())).isEmpty()

        val line1 = OcrTextLine("1", top = 100, left = 50, right = 60)
        val line2 = OcrTextLine("c.", top = 100, left = 70, right = 90)
        val line3 = OcrTextLine("a", top = 100, left = 100, right = 110)
        val line4 = OcrTextLine("soupe", top = 100, left = 120, right = 160)

        val mergedUnit = Ocr2DSpatialLayoutSorter.sortSingleColumn(listOf(line1, line2, line3, line4))
        assertWithMessage("Unit prefix fragments merged").that(mergedUnit.first().text).isEqualTo("1 c. a soupe")

        val lineTime1 = OcrTextLine("15", top = 200, left = 50, right = 70)
        val lineTime2 = OcrTextLine("min", top = 200, left = 80, right = 110)
        val unmergedTime = Ocr2DSpatialLayoutSorter.sortSingleColumn(listOf(lineTime1, lineTime2))
        assertWithMessage("Standalone time number is not merged with min").that(unmergedTime.map { it.text }).containsExactly("15", "min").inOrder()

        val lineGap1 = OcrTextLine("Farine", top = 300, left = 50, right = 100)
        val lineGap2 = OcrTextLine("Sucre", top = 300, left = 160, right = 200)
        val unmergedGap = Ocr2DSpatialLayoutSorter.sortSingleColumn(listOf(lineGap1, lineGap2))
        assertWithMessage("Large gap > 40 px not merged").that(unmergedGap).hasSize(2)

        // Single valid line returns validLines immediately
        val singleLineSort = Ocr2DSpatialLayoutSorter.sortSpatially(listOf(OcrTextLine("Une seule ligne")))
        assertWithMessage("Single line sort").that(singleLineSort).hasSize(1)

        val validLinesOneSort = Ocr2DSpatialLayoutSorter.sortSpatially(listOf(OcrTextLine("Une seule ligne"), OcrTextLine("   ")))
        assertWithMessage("Valid lines size 1 sort").that(validLinesOneSort).hasSize(1)

        // Null vocabulary in extractTitleBanners
        val (_, nullVocabBody) = Ocr2DSpatialLayoutSorter.extractTitleBanners(listOf(OcrTextLine("• farine", left = 50, right = 200)), null)
        assertWithMessage("Null vocab extractTitleBanners").that(nullVocabBody).hasSize(1)

        // Unit prefix ending with 'à'
        val lineA1 = OcrTextLine("2", top = 100, left = 50, right = 60)
        val lineA2 = OcrTextLine("c.", top = 100, left = 70, right = 85)
        val lineA3 = OcrTextLine("à", top = 100, left = 95, right = 110)
        val lineA4 = OcrTextLine("soupe", top = 100, left = 120, right = 160)
        val mergedA = Ocr2DSpatialLayoutSorter.sortSingleColumn(listOf(lineA1, lineA2, lineA3, lineA4))
        assertWithMessage("Unit prefix with à merged").that(mergedA.first().text).isEqualTo("2 c. à soupe")

        // Ingredient context 'forme de' and 'assiette'
        val linesContext = listOf(
            OcrTextLine("En forme de fleur dans une assiette", top = 50, left = 50, right = 600)
        )
        val (bannerContext, bodyContext) = Ocr2DSpatialLayoutSorter.extractTitleBanners(linesContext)
        assertWithMessage("Ingredient context is not title banner").that(bannerContext).isEmpty()
        assertWithMessage("Ingredient context added to body").that(bodyContext).hasSize(1)

        // 2-column sort spatially
        val line2Col1 = OcrTextLine("200 g de farine", top = 100, left = 50, right = 200)
        val line2Col2 = OcrTextLine("Vin : Merlot 1995", top = 100, left = 1300, right = 1700)
        val sorted2Col = Ocr2DSpatialLayoutSorter.sortSpatially(listOf(line2Col2, line2Col1))
        assertWithMessage("2-column sort spatially").that(sorted2Col.map { it.text }).containsExactly("200 g de farine", "Vin : Merlot 1995").inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAnalyzeSpatialDensity_Col3Only_Returns2Cols() {
        // Col1 (left < 330) = 1, Col2 (330..660) = 0, Col3 (>= 660) = 1 -> col2Count < 2 && col3Count >= 1 -> returns 2
        val linesCol3Only = listOf(
            OcrTextLine("Col 1 line", top = 100, left = 50, right = 200),
            OcrTextLine("Col 3 line", top = 100, left = 750, right = 950)
        )
        val density = Ocr2DSpatialLayoutSorter.analyzeSpatialDensity(linesCol3Only)
        assertWithMessage("Col 3 only layout returns 2 cols").that(density.columnCount).isEqualTo(2)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtractTitleBanners_VinHeader_Coverage() {
        // Wide line starting with 'vin' (width >= 500) -> isNotBodyHeader is false -> added to body
        val linesVin = listOf(
            OcrTextLine("Vin conseillé : Merlot 2018 avec des notes de fruits rouges", top = 50, left = 50, right = 600)
        )
        val (bannersVin, bodyVin) = Ocr2DSpatialLayoutSorter.extractTitleBanners(linesVin)
        assertWithMessage("'vin' header is not title banner").that(bannersVin).isEmpty()
        assertWithMessage("'vin' header added to body").that(bodyVin).hasSize(1)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtractTitleBanners_FormeDeAndAssiette_Coverage() {
        val linesFormeDe = listOf(OcrTextLine("Présentation en forme de fleur", top = 50, left = 50, right = 600))
        val (bannersFormeDe, bodyFormeDe) = Ocr2DSpatialLayoutSorter.extractTitleBanners(linesFormeDe)
        assertWithMessage("'forme de' is not title banner").that(bannersFormeDe).isEmpty()
        assertWithMessage("'forme de' added to body").that(bodyFormeDe).hasSize(1)

        val linesAssiette = listOf(OcrTextLine("Servir chaud sur assiette", top = 50, left = 50, right = 600))
        val (bannersAssiette, bodyAssiette) = Ocr2DSpatialLayoutSorter.extractTitleBanners(linesAssiette)
        assertWithMessage("'assiette' is not title banner").that(bannersAssiette).isEmpty()
        assertWithMessage("'assiette' added to body").that(bodyAssiette).hasSize(1)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testOcr2DSpatialLayoutSorter_ExhaustiveBranchCoverage() {
        val customVocab = OcrVocabularyLoader.loadFromProjectResources()

        // 1. L42: maxX < 1000 and maxX >= 1000 (plus multi-element fold comparisons)
        val linesSmallMax = listOf(
            OcrTextLine("L1", top = 10, left = 10, right = 400),
            OcrTextLine("L2", top = 20, left = 10, right = 300)
        )
        val densitySmall = Ocr2DSpatialLayoutSorter.analyzeSpatialDensity(linesSmallMax)
        assertWithMessage("s1 threshold for width 1000").that(densitySmall.thresholdS1).isEqualTo(330)

        val linesLargeMax = listOf(OcrTextLine("L3", top = 10, left = 10, right = 2000))
        val densityLarge = Ocr2DSpatialLayoutSorter.analyzeSpatialDensity(linesLargeMax)
        assertWithMessage("s1 threshold for width 2000").that(densityLarge.thresholdS1).isEqualTo(660)

        // 2. L81: blank line in extractTitleBanners
        val linesWithBlank = listOf(OcrTextLine("   "), OcrTextLine("Recette du Gâteau au Chocolat", top = 10, left = 10, right = 600))
        val (bannersBlank, _) = Ocr2DSpatialLayoutSorter.extractTitleBanners(linesWithBlank, customVocab)
        assertWithMessage("Banners extracted ignoring blank line").that(bannersBlank).hasSize(1)

        // 3. L86: vocabulary non-null and vocabulary null in extractTitleBanners
        val (bannersNonNull, _) = Ocr2DSpatialLayoutSorter.extractTitleBanners(linesWithBlank, customVocab)
        assertWithMessage("NonNull vocab").that(bannersNonNull).hasSize(1)
        val (bannersNull, _) = Ocr2DSpatialLayoutSorter.extractTitleBanners(linesWithBlank, null)
        assertWithMessage("Null vocab").that(bannersNull).hasSize(1)

        // 4. L99: startsWithDigit true, false, bullet true
        val linesDigitAndBullet = listOf(
            OcrTextLine("1. Etape de préparation de la pâte", top = 10, left = 10, right = 600),
            OcrTextLine("• Puce d'ingrédient principal", top = 50, left = 10, right = 600),
            OcrTextLine("Superbe Titre de la Recette Culinaires", top = 90, left = 10, right = 600)
        )
        val (bannersDigits, _) = Ocr2DSpatialLayoutSorter.extractTitleBanners(linesDigitAndBullet, customVocab)
        assertWithMessage("Only title banner matched").that(bannersDigits.map { it.text }).containsExactly("Superbe Titre de la Recette Culinaires")

        // 5. L196 & L203 & L206: sortSingleColumn with digit, letter, blank line, time numbers, and unit prefixes
        val lineA = OcrTextLine("15", top = 100, left = 10, right = 30)
        val lineB = OcrTextLine("min", top = 100, left = 40, right = 70)
        val lineC = OcrTextLine("2", top = 200, left = 10, right = 20)
        val lineD = OcrTextLine("00 g", top = 200, left = 25, right = 60)
        val lineE = OcrTextLine("   ", top = 200, left = 70, right = 80)
        val lineF = OcrTextLine("500", top = 300, left = 10, right = 40)
        val lineG = OcrTextLine("g", top = 300, left = 45, right = 60)
        val lineH = OcrTextLine("00015", top = 400, left = 10, right = 50) // len = 5 > 4 (isNumMatch = true, len <= 4 = false)
        val lineI = OcrTextLine("min", top = 400, left = 55, right = 80)
        val lineJ = OcrTextLine("9999999999999999999999", top = 500, left = 10, right = 100) // toIntOrNull() == null branch
        val lineK = OcrTextLine("min", top = 500, left = 105, right = 130)

        val merged = Ocr2DSpatialLayoutSorter.sortSingleColumn(listOf(lineA, lineB, lineC, lineD, lineE, lineF, lineG, lineH, lineI, lineJ, lineK))
        assertWithMessage("Merged single column results").that(merged).isNotEmpty()

        // 6. L196 : couverture complète des 4 préfixes d'unité ('1', '2', 'c.', 'c') suivis d'un fragment numérique
        val prefixLines = listOf(
            OcrTextLine("1", top = 100, left = 10, right = 20),
            OcrTextLine("2 c. à café", top = 100, left = 25, right = 80),
            OcrTextLine("2", top = 200, left = 10, right = 20),
            OcrTextLine("3 tomates", top = 200, left = 25, right = 80),
            OcrTextLine("1 c.", top = 300, left = 10, right = 35),
            OcrTextLine("2 soupe", top = 300, left = 40, right = 90),
            OcrTextLine("1 c", top = 400, left = 10, right = 30),
            OcrTextLine("2 café", top = 400, left = 35, right = 80)
        )
        val mergedPrefixes = Ocr2DSpatialLayoutSorter.sortSingleColumn(prefixLines)
        assertWithMessage("Chaque préfixe d'unité ('1', '2', 'c.', 'c') doit fusionner avec son fragment suivant")
            .that(mergedPrefixes.map { it.text })
            .containsExactly("1 2 c. à café", "2 3 tomates", "1 c. 2 soupe", "1 c 2 café")
            .inOrder()
    }
}
