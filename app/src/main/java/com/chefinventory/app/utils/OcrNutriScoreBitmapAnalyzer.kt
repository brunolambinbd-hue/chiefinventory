package com.chefinventory.app.utils

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import androidx.core.graphics.get
import com.parabd.lib.traceability.utils.LogManager

/**
 * Assistant de vision par ordinateur dédié à l'analyse de sous-image Bitmap et de détection par delta
 * de taille et de contraste du Nutri-Score réel (A, B, C, D, E) sur un pavé multi-lettres (ex : "ACD", "ABCDE").
 */
object OcrNutriScoreBitmapAnalyzer {

    /**
     * Analyse l'image Bitmap rognée aux coordonnées 2D [bounds] et identifie la lettre de grade Nutri-Score active.
     *
     * @param bitmap L'image Bitmap source complète scannée.
     * @param bounds Les coordonnées BoundingBox 2D du pavé de Nutri-Score.
     * @param rawOcrText Le texte brut scanné par ML Kit (ex : "ACD", "ABCDE", "B").
     * @return La lettre de grade Nutri-Score retenue ("A", "B", "C", "D", "E"), ou null si indéterminable.
     */
    fun analyzeNutriScoreFromBitmap(bitmap: Bitmap?, bounds: Rect?, rawOcrText: String): String? {
        val textWithoutHeader = rawOcrText
            .replace(OcrRegexes.Metadata.NUTRI_SCORE_HEADER_STRIP, "")
            .trim()
        val cleanText = textWithoutHeader
            .replace(OcrRegexes.Metadata.NUTRI_SCORE_NON_GRADE_CHARS, "")
            .uppercase()

        if (cleanText.length == 1) {
            return cleanText
        }

        if (bitmap == null || bounds == null) return null
        if (bounds.width() <= 0 || bounds.height() <= 0) return null

        val cropLeft = bounds.left.coerceIn(0, bitmap.width - 1)
        val cropTop = bounds.top.coerceIn(0, bitmap.height - 1)
        val cropRight = bounds.right.coerceIn(cropLeft + 1, bitmap.width)
        val cropBottom = bounds.bottom.coerceIn(cropTop + 1, bitmap.height)

        val cropWidth = cropRight - cropLeft
        val cropHeight = cropBottom - cropTop
        if (cropWidth < 15 || cropHeight < 5) return null

        val croppedBitmap = try {
            Bitmap.createBitmap(bitmap, cropLeft, cropTop, cropWidth, cropHeight)
        } catch (_: Exception) {
            return null
        }

        val gradeLetters = listOf("A", "B", "C", "D", "E")
        val minMap = mutableMapOf<String, Int>()
        val maxMap = mutableMapOf<String, Int>()
        val hsv = FloatArray(3)

        for (y in 0 until cropHeight) {
            for (x in 0 until cropWidth) {
                val pixel = croppedBitmap[x, y]
                Color.colorToHSV(pixel, hsv)
                val colorGrade = getGradeFromHue(hsv[0], hsv[1], hsv[2])

                if (colorGrade != null) {
                    val currentMin = minMap[colorGrade] ?: cropHeight
                    if (y < currentMin) minMap[colorGrade] = y

                    val currentMax = maxMap[colorGrade] ?: -1
                    if (y > currentMax) maxMap[colorGrade] = y
                }
            }
        }

        var bestGrade: String? = null
        var maxBadgeHeight = -1

        for (grade in gradeLetters) {
            val minY = minMap[grade]
            if (minY != null) {
                val maxY = maxMap.getValue(grade)
                val height = maxY - minY + 1
                if (height > maxBadgeHeight && height >= (cropHeight * 0.20).toInt()) {
                    maxBadgeHeight = height
                    bestGrade = grade
                }
            }
        }

        LogManager.d("NutriScoreBitmap", "📊 [BITMAP ANALYZER] Grade détecté depuis l'image Bitmap : '$bestGrade' (Hauteur macaron max : ${maxBadgeHeight}px sur crop ${cropWidth}x${cropHeight}px)")
        return bestGrade
    }

    /**
     * Détermine la lettre de Nutri-Score (A, B, C, D, E) correspondant à une teinte HSV (Hue) en degrés.
     *
     * - A : Vert foncé (Hue 100° à 150°)
     * - B : Vert clair / Lime (Hue 70° à 99°)
     * - C : Jaune / Orange clair (Hue 40° à 69°)
     * - D : Orange / Orange-Rouge (Hue 15° à 39°)
     * - E : Rouge (Hue 0° à 14° ou 345° à 360°)
     */
    internal fun getGradeFromHue(hue: Float, saturation: Float, value: Float): String? {
        if (saturation < 0.15f || value < 0.15f) return null
        return when (hue) {
            in 100.0f..150.0f -> "A"
            in 65.0f..99.9f -> "B"
            in 30.0f..64.9f -> "C"
            in 12.0f..29.9f -> "D"
            else -> if (hue in 0.0f..11.9f || hue in 340.0f..360.0f) "E" else null
        }
    }

    /**
     * Sauvegarde la sous-image Bitmap du Nutri-Score vers un fichier PNG sur le disque.
     *
     * @param bitmap L'image Bitmap source.
     * @param bounds La zone BoundingBox du Nutri-Score.
     * @param outputFile Le fichier de destination PNG.
     * @return `true` si la sauvegarde PNG a réussi, `false` sinon.
     */
    @Suppress("RedundantIf")
    fun saveNutriScoreCropToFile(bitmap: Bitmap?, bounds: Rect?, outputFile: java.io.File): Boolean {
        if (bitmap == null || bounds == null) return false
        val cropLeft = bounds.left.coerceIn(0, bitmap.width - 1)
        val cropTop = bounds.top.coerceIn(0, bitmap.height - 1)
        val cropRight = bounds.right.coerceIn(cropLeft + 1, bitmap.width)
        val cropBottom = bounds.bottom.coerceIn(cropTop + 1, bitmap.height)

        val cropWidth = cropRight - cropLeft
        val cropHeight = cropBottom - cropTop
        if (cropWidth < 5 || cropHeight < 5) return false

        return try {
            val cropped = Bitmap.createBitmap(bitmap, cropLeft, cropTop, cropWidth, cropHeight)
            outputFile.parentFile?.mkdirs()
            val out = java.io.FileOutputStream(outputFile)
            try {
                cropped.compress(Bitmap.CompressFormat.PNG, 100, out)
            } finally {
                out.close()
            }
            LogManager.d("NutriScoreBitmap", "Bitmap Nutri-Score sauvegardé PNG : ${outputFile.absolutePath}")
            true
        } catch (e: Exception) {
            LogManager.e("NutriScoreBitmap", "Erreur sauvegarde PNG Nutri-Score", e)
            false
        }
    }

    /**
     * Sauvegarde la sous-image Bitmap du Nutri-Score identifiée par le nom explicite de la recette.
     *
     * @param bitmap L'image Bitmap source.
     * @param bounds La zone BoundingBox du Nutri-Score.
     * @param recipeTitle Le nom ou titre complet de la recette (ex: "Bûchettes de melon au jambon italien et au porto").
     * @param outputDir Le dossier de destination de sauvegarde.
     * @return `true` si la sauvegarde a réussi, `false` sinon.
     */
    fun saveNutriScoreCropForRecipe(bitmap: Bitmap?, bounds: Rect?, recipeTitle: String, outputDir: java.io.File): Boolean {
        val normalizedTitle = OcrLevenshteinUtils.stripAccents(recipeTitle).lowercase()
        val cleanSlug = normalizedTitle
            .replace(OcrRegexes.Metadata.FILENAME_SLUG_SEPARATOR, "_")
            .trim('_')
        val fileName = "nutriscore_${cleanSlug}.png"
        val outputFile = java.io.File(outputDir, fileName)
        return saveNutriScoreCropToFile(bitmap, bounds, outputFile)
    }
}
