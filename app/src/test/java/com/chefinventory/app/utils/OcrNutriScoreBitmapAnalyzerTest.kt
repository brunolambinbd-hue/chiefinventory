package com.chefinventory.app.utils

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Test unitaire TDD d'isolation de niveau vision par ordinateur ([OcrNutriScoreBitmapAnalyzer])
 * vérifiant la détection automatique du Nutri-Score actif (A, B, C, D, E) par analyse de sous-image Bitmap.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OcrNutriScoreBitmapAnalyzerTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAnalyzeNutriScoreFromBitmap_MultiLetterACD_ClassifiesGradeC() {
        // Crée une image Bitmap synthétique de 150x30 pixels avec 5 créneaux de 30x30 pixels (A, B, C, D, E)
        val bitmap = Bitmap.createBitmap(150, 30, Bitmap.Config.ARGB_8888)
        val bounds = Rect(0, 0, 150, 30)

        // Remplissage du 3ème créneau (Grade C, x de 60 à 90) avec des pixels noirs (fond saturé de couleur)
        for (y in 0 until 30) {
            for (x in 0 until 60) {
                bitmap.setPixel(x, y, Color.WHITE)
            }
            for (x in 60 until 90) {
                bitmap.setPixel(x, y, Color.BLACK)
            }
            for (x in 90 until 150) {
                bitmap.setPixel(x, y, Color.WHITE)
            }
        }

        val grade = OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(bitmap, bounds, "ACD")

        assertWithMessage("Le 3ème créneau foncé (Grade C) doit retourner le Nutri-Score 'C'")
            .that(grade)
            .isEqualTo("C")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAnalyzeNutriScoreFromBitmap_SingleLetter_ReturnsLetter() {
        val grade = OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(null, null, "B")
        assertWithMessage("Une seule lettre 'B' doit retourner 'B'")
            .that(grade)
            .isEqualTo("B")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAnalyzeNutriScoreFromBitmap_NullBitmap_ReturnsNull() {
        val grade = OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(null, null, "ACD")
        assertWithMessage("Si le Bitmap est null sur un multi-lettres, doit retourner null")
            .that(grade)
            .isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAnalyzeNutriScoreFromBitmap_ExhaustiveInvalidBoundsAndCropLimits() {
        val bitmap = Bitmap.createBitmap(100, 50, Bitmap.Config.ARGB_8888)

        // Invalid bounds (width <= 0 or height <= 0)
        assertWithMessage("Bounds width 0 returns null").that(OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(bitmap, Rect(0, 0, 0, 50), "ABCDE")).isNull()
        assertWithMessage("Bounds height 0 returns null").that(OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(bitmap, Rect(0, 0, 50, 0), "ABCDE")).isNull()

        // Small crop limits (cropWidth < 15 or cropHeight < 5)
        assertWithMessage("Small cropWidth < 15 returns null").that(OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(bitmap, Rect(0, 0, 10, 20), "ABCDE")).isNull()
        assertWithMessage("Small cropHeight < 5 returns null").that(OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(bitmap, Rect(0, 0, 30, 3), "ABCDE")).isNull()

        // Non-null bitmap with null bounds (Line 31: bounds == null)
        assertWithMessage("Non-null bitmap with null bounds returns null").that(OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(bitmap, null, "ABCDE")).isNull()

        // Mock bitmap exception catch (Lines 44-46)
        val mockBitmap = org.mockito.Mockito.mock(Bitmap::class.java)
        org.mockito.Mockito.`when`(mockBitmap.width).thenReturn(100)
        org.mockito.Mockito.`when`(mockBitmap.height).thenReturn(100)
        assertWithMessage("Mock bitmap exception returns null").that(OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(mockBitmap, Rect(0, 0, 50, 50), "ABCDE")).isNull()
    }
}
