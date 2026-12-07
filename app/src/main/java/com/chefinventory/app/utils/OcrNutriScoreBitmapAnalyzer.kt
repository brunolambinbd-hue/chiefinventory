package com.chefinventory.app.utils

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import com.parabd.lib.traceability.utils.LogManager

/**
 * Assistant de vision par ordinateur dédié à l'analyse de sous-image Bitmap et de détection par delta
 * de taille et de contraste du Nutri-Score réel (A, B, C, D, E) sur un pavé multi-lettres (ex: "ACD", "ABCDE").
 */
object OcrNutriScoreBitmapAnalyzer {

    private const val DARK_LUMINANCE_THRESHOLD = 180

    /**
     * Analyse l'image Bitmap rognée aux coordonnées 2D [bounds] et identifie la lettre de grade Nutri-Score active.
     *
     * @param bitmap L'image Bitmap source complète scannée.
     * @param bounds Les coordonnées BoundingBox 2D du pavé de Nutri-Score.
     * @param rawOcrText Le texte brut scanné par ML Kit (ex: "ACD", "ABCDE", "B").
     * @return La lettre de grade Nutri-Score retenue ("A", "B", "C", "D", "E"), ou null si indéterminable.
     */
    fun analyzeNutriScoreFromBitmap(bitmap: Bitmap?, bounds: Rect?, rawOcrText: String): String? {
        val textWithoutHeader = rawOcrText.replace(Regex("(?i)\\bnutri[-_\\s]*sc[o0]re\\b|\\bscore\\b|\\bnutri\\b"), "").trim()
        val cleanText = textWithoutHeader.replace(Regex("[^a-eA-E]"), "").uppercase()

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

        val slotWidth = cropWidth / 5
        val gradeLetters = listOf("A", "B", "C", "D", "E")
        var bestGrade: String? = null
        var maxDarkRatio = -1.0
        val hsv = FloatArray(3)

        for (slotIdx in 0..4) {
            val slotStart = slotIdx * slotWidth
            val slotEnd = if (slotIdx == 4) cropWidth else (slotIdx + 1) * slotWidth

            var totalPixels = 0
            var darkPixels = 0

            for (y in 0 until cropHeight) {
                for (x in slotStart until slotEnd) {
                    val pixel = croppedBitmap.getPixel(x, y)
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)

                    val luminance = (0.299 * r + 0.587 * g + 0.114 * b)
                    if (luminance < DARK_LUMINANCE_THRESHOLD) {
                        darkPixels++
                    } else {
                        Color.colorToHSV(pixel, hsv)
                        val colorGrade = getGradeFromHue(hsv[0], hsv[1], hsv[2])
                        if (colorGrade == gradeLetters[slotIdx]) {
                            darkPixels++
                        }
                    }
                    totalPixels++
                }
            }

            val darkRatio = darkPixels.toDouble() / totalPixels
            if (darkRatio > maxDarkRatio && darkRatio > 0.05) {
                maxDarkRatio = darkRatio
                bestGrade = gradeLetters[slotIdx]
            }
        }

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
            in 70.0f..99.9f -> "B"
            in 40.0f..69.9f -> "C"
            in 15.0f..39.9f -> "D"
            else -> if (hue in 0.0f..14.9f || hue in 345.0f..360.0f) "E" else null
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
            java.io.FileOutputStream(outputFile).use { out ->
                cropped.compress(Bitmap.CompressFormat.PNG, 100, out)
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
        val cleanSlug = normalizedTitle.replace("'", "_").replace("’", "_").replace(Regex("[^a-z0-9_]"), "_").replace(Regex("_+"), "_").trim('_')
        val fileName = "nutriscore_${cleanSlug}.png"
        val outputFile = java.io.File(outputDir, fileName)
        return saveNutriScoreCropToFile(bitmap, bounds, outputFile)
    }
}
