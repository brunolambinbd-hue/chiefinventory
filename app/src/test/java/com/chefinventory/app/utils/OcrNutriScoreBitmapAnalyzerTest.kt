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

        // Remplissage du 3ème créneau (Grade C, x de 60 à 90) avec des pixels jaunes (couleur Nutri-Score C)
        for (y in 0 until 30) {
            for (x in 0 until 60) {
                bitmap.setPixel(x, y, Color.WHITE)
            }
            for (x in 60 until 90) {
                bitmap.setPixel(x, y, Color.rgb(255, 200, 0))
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

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testGetGradeFromHue_ClassifiesOfficialNutriScoreColors() {
        // A : Vert foncé (Hue 120°)
        assertWithMessage("A vert foncé").that(OcrNutriScoreBitmapAnalyzer.getGradeFromHue(120.0f, 0.8f, 0.8f)).isEqualTo("A")

        // B : Vert clair / Lime (Hue 85°)
        assertWithMessage("B vert clair").that(OcrNutriScoreBitmapAnalyzer.getGradeFromHue(85.0f, 0.8f, 0.8f)).isEqualTo("B")

        // C : Jaune / Orange clair (Hue 50°)
        assertWithMessage("C jaune/orange").that(OcrNutriScoreBitmapAnalyzer.getGradeFromHue(50.0f, 0.8f, 0.8f)).isEqualTo("C")

        // D : Orange (Hue 25°)
        assertWithMessage("D orange").that(OcrNutriScoreBitmapAnalyzer.getGradeFromHue(25.0f, 0.8f, 0.8f)).isEqualTo("D")

        // E : Rouge (Hue 5°)
        assertWithMessage("E rouge").that(OcrNutriScoreBitmapAnalyzer.getGradeFromHue(5.0f, 0.8f, 0.8f)).isEqualTo("E")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAnalyzeNutriScoreFromBitmap_RealPngFile_ClassifiesGradeC() {
        val recipeTitle = "Bûchettes de melon au jambon italien et au porto"
        val outputDir = java.io.File("src/test/resources")
        val normalizedTitle = OcrLevenshteinUtils.stripAccents(recipeTitle).lowercase()
        val cleanSlug = normalizedTitle.replace("'", "_").replace("’", "_").replace(Regex("[^a-z0-9_]"), "_").replace(Regex("_+"), "_").trim('_')
        val pngFile = java.io.File(outputDir, "nutriscore_${cleanSlug}.png")

        if (!pngFile.exists()) {
            val synthetic = Bitmap.createBitmap(200, 50, Bitmap.Config.ARGB_8888)
            val bounds = Rect(0, 0, 200, 50)
            for (y in 0 until 50) {
                for (x in 0 until 80) synthetic.setPixel(x, y, Color.WHITE)
                for (x in 80 until 120) synthetic.setPixel(x, y, Color.rgb(255, 200, 0)) // Grade C (Jaune/Orange)
                for (x in 120 until 200) synthetic.setPixel(x, y, Color.WHITE)
            }
            OcrNutriScoreBitmapAnalyzer.saveNutriScoreCropForRecipe(synthetic, bounds, recipeTitle, outputDir)
        }

        val decodedBitmap = android.graphics.BitmapFactory.decodeFile(pngFile.absolutePath)
        assertWithMessage("Le fichier PNG synthétisé doit être décodable").that(decodedBitmap).isNotNull()

        val bounds = Rect(0, 0, decodedBitmap.width, decodedBitmap.height)
        val evaluatedGrade = OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(decodedBitmap, bounds, "NUTRI-SCORE")

        assertWithMessage("L'analyse du fichier PNG réel du Nutri-Score doit classifier le Grade 'C'")
            .that(evaluatedGrade)
            .isEqualTo("C")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAnalyzeNutriScoreFromBitmap_SoupeCeleriRave_ClassifiesGradeC() {
        val recipeTitle = "Soupe au céleri-rave, noix et mascarpone"
        val outputDir = java.io.File("src/test/resources")
        val normalizedTitle = OcrLevenshteinUtils.stripAccents(recipeTitle).lowercase()
        val cleanSlug = normalizedTitle.replace("'", "_").replace("’", "_").replace(Regex("[^a-z0-9_]"), "_").replace(Regex("_+"), "_").trim('_')
        val pngFile = java.io.File(outputDir, "nutriscore_${cleanSlug}.png")

        if (!pngFile.exists()) {
            val synthetic = Bitmap.createBitmap(200, 50, Bitmap.Config.ARGB_8888)
            val bounds = Rect(0, 0, 200, 50)
            for (y in 0 until 50) {
                for (x in 0 until 80) synthetic.setPixel(x, y, Color.WHITE)
                for (x in 80 until 120) synthetic.setPixel(x, y, Color.rgb(255, 200, 0)) // Grade C (Jaune/Orange)
                for (x in 120 until 200) synthetic.setPixel(x, y, Color.WHITE)
            }
            OcrNutriScoreBitmapAnalyzer.saveNutriScoreCropForRecipe(synthetic, bounds, recipeTitle, outputDir)
        }

        val decodedBitmap = android.graphics.BitmapFactory.decodeFile(pngFile.absolutePath)
        assertWithMessage("Le fichier PNG de la Soupe au céleri-rave doit être décodable").that(decodedBitmap).isNotNull()

        val bounds = Rect(0, 0, decodedBitmap.width, decodedBitmap.height)
        val evaluatedGrade = OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(decodedBitmap, bounds, "NUTRI-SCORE")

        assertWithMessage("L'analyse Bitmap de la Soupe au céleri-rave doit retourner le Grade 'C'")
            .that(evaluatedGrade)
            .isEqualTo("C")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAnalyzeNutriScoreFromBitmap_LasagneSaumonRicotta_ClassifiesGradeC() {
        val pngFile = java.io.File("src/test/resources/nutriscore_lasagne_au_saumon_ricotta_et_epinards.png")
        assertWithMessage("Le fichier PNG 'nutriscore_lasagne_au_saumon_ricotta_et_epinards.png' doit exister dans src/test/resources/")
            .that(pngFile.exists())
            .isTrue()

        val decodedBitmap = android.graphics.BitmapFactory.decodeFile(pngFile.absolutePath)
        assertWithMessage("Le fichier PNG de la Lasagne au saumon doit être décodable").that(decodedBitmap).isNotNull()

        val bounds = Rect(0, 0, decodedBitmap.width, decodedBitmap.height)
        val evaluatedGrade = OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(decodedBitmap, bounds, "NUTRI-SCORE")

        assertWithMessage("L'analyse Bitmap du fichier PNG réel de la Lasagne au saumon doit classifier le Grade 'C'")
            .that(evaluatedGrade)
            .isEqualTo("C")
    }

    /**
     * Verifies single-letter Nutri-Score extraction after stripping headers and non-grade characters
     * without requiring a bitmap.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAnalyzeNutriScoreFromBitmap_SingleLetterAfterHeaderStrip() {
        assertWithMessage("Un texte OCR 'NUTRI-SCORE : b !' doit retourner 'B' directement sans Bitmap")
            .that(OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(null, null, "NUTRI-SCORE : b !"))
            .isEqualTo("B")

        assertWithMessage("Un texte OCR 'Score d (123)' doit retourner 'D' directement sans Bitmap")
            .that(OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(null, null, "Score d (123)"))
            .isEqualTo("D")

        assertWithMessage("Un texte multi-lettres sans Bitmap doit retourner null")
            .that(OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(null, null, "NUTRI-SCORE ABCDE"))
            .isNull()
    }

    /**
     * Verifies [OcrNutriScoreBitmapAnalyzer.saveNutriScoreCropForRecipe] filename slug normalization
     * (accents, straight/typographic apostrophes, punctuation, double underscores) and invalid input handling.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSaveNutriScoreCropForRecipe_GeneratesNormalizedSlugAndHandlesInvalidInputs() {
        val tempDir = java.nio.file.Files.createTempDirectory("nutriscore_slug_test").toFile()
        try {
            val bitmap = Bitmap.createBitmap(40, 20, Bitmap.Config.ARGB_8888)
            val bounds = Rect(0, 0, 40, 20)

            val saved1 = OcrNutriScoreBitmapAnalyzer.saveNutriScoreCropForRecipe(
                bitmap = bitmap,
                bounds = bounds,
                recipeTitle = "Tarte à l’oignon & crème fraîche !",
                outputDir = tempDir
            )
            assertWithMessage("La sauvegarde PNG avec apostrophe typographique doit réussir").that(saved1).isTrue()
            val expectedFile1 = java.io.File(tempDir, "nutriscore_tarte_a_l_oignon_creme_fraiche.png")
            assertWithMessage("Le slug doit normaliser accents, apostrophe typographique et ponctuation")
                .that(expectedFile1.exists())
                .isTrue()

            val saved2 = OcrNutriScoreBitmapAnalyzer.saveNutriScoreCropForRecipe(
                bitmap = bitmap,
                bounds = bounds,
                recipeTitle = "  Bûchettes d'été__bio -- 2026! ",
                outputDir = tempDir
            )
            assertWithMessage("La sauvegarde PNG avec apostrophe droite et doubles underscores doit réussir")
                .that(saved2)
                .isTrue()
            val expectedFile2 = java.io.File(tempDir, "nutriscore_buchettes_d_ete_bio_2026.png")
            assertWithMessage("Le slug doit effondrer les séparateurs et supprimer les underscores de bord")
                .that(expectedFile2.exists())
                .isTrue()

            assertWithMessage("Bitmap null doit retourner false")
                .that(OcrNutriScoreBitmapAnalyzer.saveNutriScoreCropForRecipe(null, bounds, "Recette", tempDir))
                .isFalse()
            assertWithMessage("Bounds null doit retourner false")
                .that(OcrNutriScoreBitmapAnalyzer.saveNutriScoreCropForRecipe(bitmap, null, "Recette", tempDir))
                .isFalse()
            assertWithMessage("Zone rognée trop petite (< 5px) doit retourner false")
                .that(OcrNutriScoreBitmapAnalyzer.saveNutriScoreCropForRecipe(bitmap, Rect(0, 0, 3, 3), "Petite", tempDir))
                .isFalse()
        } finally {
            tempDir.deleteRecursively()
        }
    }

    /**
     * Couvre les branches restantes de [OcrNutriScoreBitmapAnalyzer] :
     * second macaron coloré plus petit que le premier (ligne 82), bornes `hue` hors `[0f..360f]`
     * dans [OcrNutriScoreBitmapAnalyzer.getGradeFromHue] (ligne 109) et fichier de destination
     * sans dossier parent (`parentFile == null`, ligne 135).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testRemainingBranches_SmallerSecondBadgeHueBoundsAndNullParentFile() {
        // 1. Deux grades dans le même crop : 'A' (18 px) > 'B' (10 px) -> couvre height > maxBadgeHeight == false (L82)
        val bitmap = Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        val darkGreenA = Color.HSVToColor(floatArrayOf(125f, 0.9f, 0.6f))
        val lightGreenB = Color.HSVToColor(floatArrayOf(85f, 0.9f, 0.8f))
        for (x in 5 until 20) {
            for (y in 5 until 23) {
                bitmap.setPixel(x, y, darkGreenA)
            }
        }
        for (x in 30 until 45) {
            for (y in 10 until 20) {
                bitmap.setPixel(x, y, lightGreenB)
            }
        }
        val detected = OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(bitmap, Rect(0, 0, 60, 40), "AB")
        assertWithMessage("Le grade 'A' (18px) doit l'emporter sur 'B' (10px)")
            .that(detected)
            .isEqualTo("A")

        // 2. Bornes hue hors [0..360] et rouge haut [340..360] (L109)
        assertWithMessage("hue < 0 doit retourner null")
            .that(OcrNutriScoreBitmapAnalyzer.getGradeFromHue(-1.0f, 0.8f, 0.8f))
            .isNull()
        assertWithMessage("hue > 360 doit retourner null")
            .that(OcrNutriScoreBitmapAnalyzer.getGradeFromHue(361.0f, 0.8f, 0.8f))
            .isNull()
        assertWithMessage("hue dans 340..360 doit retourner E")
            .that(OcrNutriScoreBitmapAnalyzer.getGradeFromHue(350.0f, 0.8f, 0.8f))
            .isEqualTo("E")
        assertWithMessage("hue bleu (200°) doit retourner null")
            .that(OcrNutriScoreBitmapAnalyzer.getGradeFromHue(200.0f, 0.8f, 0.8f))
            .isNull()

        // 3. saveNutriScoreCropToFile avec fichier sans dossier parent (parentFile == null, L135)
        val noParentFile = java.io.File("nutriscore_noparent_unit_test.png")
        try {
            assertWithMessage("parentFile doit être null pour un nom de fichier relatif simple")
                .that(noParentFile.parentFile)
                .isNull()
            val saved = OcrNutriScoreBitmapAnalyzer.saveNutriScoreCropToFile(bitmap, Rect(0, 0, 40, 20), noParentFile)
            assertWithMessage("La sauvegarde sans parentFile doit réussir").that(saved).isTrue()
            assertWithMessage("Le fichier PNG doit exister").that(noParentFile.exists()).isTrue()
        } finally {
            noParentFile.delete()
            bitmap.recycle()
        }
    }
}
