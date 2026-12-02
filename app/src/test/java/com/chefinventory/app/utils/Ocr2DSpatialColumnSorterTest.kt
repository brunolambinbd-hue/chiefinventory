package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test

/**
 * Suite de tests unitaires dédiée 1-à-1 pour [Ocr2DSpatialColumnSorter].
 */
class Ocr2DSpatialColumnSorterTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSortColumn1Spatially_EmptyInputsReturnsCleanedLines() {
        val emptyCleaned = Ocr2DSpatialColumnSorter.sortColumn1Spatially(emptyList(), listOf(OcrTextLine("Test")))
        assertWithMessage("Cleaned lines vides retourne vide").that(emptyCleaned).isEmpty()

        val emptyLines2D = Ocr2DSpatialColumnSorter.sortColumn1Spatially(listOf("Test"), emptyList())
        assertWithMessage("Lines2D vide retourne cleanedLines").that(emptyLines2D).containsExactly("Test")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSortColumn1Spatially_NormalizedLinesEmptyReturnsCleanedLines() {
        val cleanedLines = listOf("Farine")
        val lines2D = listOf(OcrTextLine("Sucre", top = 100, left = 50))

        val result = Ocr2DSpatialColumnSorter.sortColumn1Spatially(cleanedLines, lines2D)
        assertWithMessage("Si aucune ligne 2D ne matche les cleanedLines, retourne cleanedLines")
            .that(result)
            .containsExactly("Farine")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSortColumn1Spatially_MultiColumnAndInstructionStartDetection() {
        // Line 1: Col1 ingredient (left < 450, top = 100)
        val lineCol1Ingr = OcrTextLine("200 g de farine", top = 100, left = 100)

        // Line 2: Col1 instruction start (left < 450, top = 300) with bullet in originalText
        val lineCol1Inst = OcrTextLine("• Couper les pommes", top = 300, left = 100)

        // Line 3: Col2 line (left = 600, top = 150)
        val lineCol2 = OcrTextLine("100 g de sucre", top = 150, left = 600)

        // Line 4: Col3 line (left = 1300, top = 150)
        val lineCol3 = OcrTextLine("Vin : Merlot 1995", top = 150, left = 1300)

        val cleanedLines = listOf(
            "200 g de farine",
            "• Couper les pommes",
            "100 g de sucre",
            "Vin : Merlot 1995"
        )
        val lines2D = listOf(lineCol1Inst, lineCol1Ingr, lineCol3, lineCol2)

        val result = Ocr2DSpatialColumnSorter.sortColumn1Spatially(cleanedLines, lines2D)
        assertWithMessage("Re-ordonnancement spatial trie la colonne 1 puis col2 et col3")
            .that(result)
            .containsExactly(
                "200 g de farine",
                "• Couper les pommes",
                "100 g de sucre",
                "Vin : Merlot 1995"
            )
            .inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSortColumn1Spatially_StepDigitsAndProtectedHeadersInstructionStart() {
        val lineIngr = OcrTextLine("200 g de farine", top = 100, left = 100)
        val lineDigitInst = OcrTextLine("1. Mélanger le tout", top = 200, left = 100)
        val lineHeaderInst = OcrTextLine("PRÉPARATION", top = 300, left = 100)

        val cleanedLines = listOf("200 g de farine", "1. Mélanger le tout", "PRÉPARATION")
        val lines2D = listOf(lineHeaderInst, lineDigitInst, lineIngr)

        val result = Ocr2DSpatialColumnSorter.sortColumn1Spatially(cleanedLines, lines2D)
        assertWithMessage("Le tri spatial détecte les chiffres d'étapes et en-têtes d'instructions")
            .that(result)
            .containsExactly("200 g de farine", "1. Mélanger le tout", "PRÉPARATION")
            .inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSortColumn1Spatially_ExhaustiveBranchCoverage() {
        val lineEmptyText = OcrTextLine("", top = 10, left = 100)
        val lineIngr = OcrTextLine("200 g de farine", top = 100, left = 100)
        val lineActionInst = OcrTextLine("Mélanger le tout", top = 200, left = 100)
        val lineProtectedHeader = OcrTextLine("CONSIGNES", top = 300, left = 100)

        val cleanedLines = listOf("200 g de farine", "Mélanger le tout", "CONSIGNES")
        val lines2D = listOf(lineEmptyText, lineIngr, lineActionInst, lineProtectedHeader)

        val result = Ocr2DSpatialColumnSorter.sortColumn1Spatially(cleanedLines, lines2D)
        assertWithMessage("Tri spatial avec lignes d'action et en-tête de consignes")
            .that(result)
            .containsExactly("200 g de farine", "Mélanger le tout", "CONSIGNES")
            .inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSortColumn1Spatially_CorrectedBulletInText_Coverage() {
        val lineIngr = OcrTextLine("200 g de farine", top = 100, left = 100)
        // originalText = "Couper les légumes" (starts with 'C', NOT in BULLET_CHARS)
        val lineBulletInst = OcrTextLine("Couper les légumes", top = 200, left = 100)

        // cleanedLines contains "Couper les légumes"
        val cleanedLines = listOf("200 g de farine", "Couper les légumes")
        val lines2D = listOf(lineIngr, lineBulletInst)

        val result = Ocr2DSpatialColumnSorter.sortColumn1Spatially(cleanedLines, lines2D)
        assertWithMessage("Puce ou action détectée dans la colonne 1")
            .that(result)
            .containsExactly("200 g de farine", "Couper les légumes")
            .inOrder()
    }
}
