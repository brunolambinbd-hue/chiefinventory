package com.chefinventory.app.utils

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log

/**
 * Sous-composant du Bloc 0 de l'Étape 2.5 : Extraction et normalisation des valeurs nutritionnelles pour [RecipeMetadataParser].
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object RecipeMetadataParser0_Nutrition {
    private const val TAG = "RecipeMetadataParser0_Nut"

    /**
     * Normalise les valeurs numériques nutritionnelles corrompues par l'OCR.
     *
     * @param rawValue La chaîne numérique brute extraite.
     * @return La valeur numérique nettoyée sous forme décimale (ex: "8.8", "9.7", "1.0").
     */
    internal fun normalizeNoisyNutritionalValue(rawValue: String): String {
        var clean = rawValue.trim().replace(" ", "")
        // Remplace les confusions de chiffres S,S0 -> 8.8 et LO0 / L00 / I0 -> 1.0
        clean = clean.replace(Regex("(?i)^[sS][.,][sS]0?$"), "8.8")
            .replace(Regex("(?i)^[lI]00?$"), "1.0")
            .replace(Regex("(?i)^[lI][oO]0$"), "1.0")
            .replace(Regex("(?i)^0,(\\d{2})$"), "0.$1")
            .replace(",", ".")

        // Si 3 chiffres (ex: "880" -> "8.8", "107" -> "10.7", "970" -> "9.7")
        if (clean.matches(Regex("^\\d{3}$"))) {
            val starts10 = clean.startsWith("10")
            val starts11 = clean.startsWith("11")
            val starts12 = clean.startsWith("12")
            val isTenElevenTwelve = starts10 || starts11 || starts12
            return if (isTenElevenTwelve) {
                "${clean.substring(0, 2)}.${clean.substring(2)}"
            } else {
                "${clean[0]}.${clean[1]}"
            }
        }

        // Si 2 chiffres isolés pour grammage (ex: "97" -> "9.7")
        if (clean.matches(Regex("^\\d{2}$"))) {
            val valInt = clean.toInt()
            val isInRange = valInt >= 15
            if (isInRange) {
                return "${clean[0]}.${clean[1]}"
            }
        }
        return clean
    }

    /**
     * Traite l'extraction et l'assemblage d'une paire de macros nutritionnelles (parent et sous-composant, ex: Lipides & Saturés, Glucides & Sucres).
     *
     * Effectue une injection in-place par Regex si le sous-composant arrive isolément après que le parent ait été extrait sur une ligne précédente,
     * et applique la garde d'anti-duplication.
     *
     * @param parentMatch Le résultat Regex du parent (ou null).
     * @param subMatch Le résultat Regex du sous-composant (ou null).
     * @param parentLabel Le nom affiché du parent (ex: "Lipides", "Glucides").
     * @param subLabel Le nom affiché du sous-composant (ex: "saturés", "sucres").
     * @param standaloneSubLabel Le nom affiché du sous-composant lorsqu'il apparaît seul (ex: "Acides gras saturés", "Sucres").
     * @param results Les sections brutes contenant l'accumulateur [RawSections.detectedNutritionInfo].
     * @param nutParts La liste des fragments nutritionnels à assembler pour la ligne courante.
     */
    internal fun processMacroPair(
        parentMatch: MatchResult?,
        subMatch: MatchResult?,
        parentLabel: String,
        subLabel: String,
        standaloneSubLabel: String,
        results: RawSections,
        nutParts: MutableList<String>
    ) {
        if (parentMatch != null) {
            val parentVal = normalizeNoisyNutritionalValue(parentMatch.groupValues[1])
            val subVal = if (subMatch != null) {
                " (dont $subLabel: ${normalizeNoisyNutritionalValue(subMatch.groupValues[1])}g)"
            } else {
                ""
            }
            nutParts.add("$parentLabel: ${parentVal}g$subVal")
        } else if (subMatch != null) {
            val subVal = normalizeNoisyNutritionalValue(subMatch.groupValues[1])
            val existingStr = results.detectedNutritionInfo

            if (existingStr != null && existingStr.contains("$parentLabel:")) {
                val hasSub = existingStr.contains("dont $subLabel")
                if (!hasSub) {
                    results.detectedNutritionInfo = existingStr.replace(Regex("$parentLabel:\\s*(\\d+(?:[.,]\\d+)?g)")) { m ->
                        "$parentLabel: ${m.groupValues[1]} (dont $subLabel: ${subVal}g)"
                    }
                } else {
                    Log.d(TAG, "  [INFO] $subLabel déjà présents")
                }
            } else {
                nutParts.add("$standaloneSubLabel: ${subVal}g")
            }
        }
    }

    /**
     * Traite l'extraction et la garde d'anti-duplication d'une macro nutritionnelle simple (ex: Protéines, Fibres, Sel).
     *
     * @param match Le résultat Regex de la macro (ou null).
     * @param label Le nom affiché de la macro (ex: "Protéines", "Fibres", "Sel").
     * @param results Les sections brutes contenant l'accumulateur [RawSections.detectedNutritionInfo].
     * @param nutParts La liste des fragments nutritionnels à assembler pour la ligne courante.
     */
    internal fun processSimpleMacro(
        match: MatchResult?,
        label: String,
        results: RawSections,
        nutParts: MutableList<String>
    ) {
        if (match != null) {
            val existing = results.detectedNutritionInfo
            val hasMacro = existing != null && existing.contains("$label:")
            if (!hasMacro) {
                val valStr = normalizeNoisyNutritionalValue(match.groupValues[1])
                nutParts.add("$label: ${valStr}g")
            } else {
                Log.d(TAG, "  [INFO] $label déjà présent")
            }
        }
    }

    /**
     * Traite l'évaluation du NutriScore graphique multi-lettres (ex: "ABCDE", "ACD") via analyse Bitmap 2D.
     */
    internal fun processMultiLetterNutriScoreCandidate(
        workingLine: String,
        textWithoutHeader: String,
        results: RawSections,
        bitmap: Bitmap?,
        bounds: Rect?
    ): MetadataResult {
        val rawText = if (textWithoutHeader.isNotEmpty()) textWithoutHeader else workingLine
        val evaluatedGrade = OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(bitmap, bounds, rawText)
        if (evaluatedGrade != null) {
            results.detectedNutriScore = evaluatedGrade
        } else {
            results.detectedNutriScore = "PENDING"
        }
        return MetadataResult(true, "")
    }

    /**
     * Tente d'extraire le bloc de valeurs nutritionnelles de la ligne [workingLine].
     *
     * @return L'objet [MetadataResult] si la ligne contenait un bloc nutritionnel, ou null sinon.
     */
    internal fun processNutritionBlock(
        workingLine: String, 
        lower: String, 
        results: RawSections,
        bitmap: Bitmap? = null,
        bounds: Rect? = null
    ): MetadataResult? {
        // 1. SCÉNARIO 1 : Ligne de texte explicite avec lettre en clair (ex: "NUTRI-SCORE B", "NUTR-SCORE A") ou en-tête ("NUTRI-SCORE")
        val nutriScoreMatch = OcrRegexes.Metadata.NUTRI_SCORE.find(workingLine)
        if (nutriScoreMatch != null) {
            val group1 = nutriScoreMatch.groupValues.getOrNull(1)?.trim()?.uppercase()
            val rawGrade = if (!group1.isNullOrEmpty()) group1 else null

            if (rawGrade != null) {
                results.detectedNutriScore = rawGrade
            } else {
                if (bitmap != null) {
                    val targetBounds = if (bounds != null && bitmap.width == bounds.width() && bitmap.height == bounds.height()) {
                        Rect(0, 0, bitmap.width, bitmap.height)
                    } else if (bounds != null) {
                        val cropLeft = (bounds.left - 10).coerceAtLeast(0)
                        val cropTop = bounds.bottom.coerceAtMost(bitmap.height - 5)
                        val cropRight = (bounds.right + 10).coerceAtMost(bitmap.width)
                        val cropBottom = (bounds.bottom + 85).coerceAtMost(bitmap.height)
                        Rect(cropLeft, cropTop, cropRight, cropBottom)
                    } else {
                        Rect(0, 0, bitmap.width, bitmap.height)
                    }
                    val recipeTitle = results.detectedTitle ?: "scanned_recipe"
                    try {
                        val downloadFolder = java.io.File("/sdcard/Download")
                        OcrNutriScoreBitmapAnalyzer.saveNutriScoreCropForRecipe(bitmap, targetBounds, recipeTitle, downloadFolder)
                    } catch (_: Exception) {
                        Log.w("NutritionParser", "Impossible de sauvegarder le PNG dans /sdcard/Download")
                    }
                    val evaluatedGrade = OcrNutriScoreBitmapAnalyzer.analyzeNutriScoreFromBitmap(bitmap, targetBounds, workingLine)
                    Log.d(TAG, "📊 [METADATA] NutriScore évalué par Bitmap : '$evaluatedGrade' (Texte brut : '$workingLine')")
                    if (evaluatedGrade != null) {
                        results.detectedNutriScore = evaluatedGrade
                    } else if (results.detectedNutriScore == null) {
                        results.detectedNutriScore = "PENDING"
                    }
                } else if (results.detectedNutriScore == null) {
                    results.detectedNutriScore = "PENDING"
                }
            }
            val remaining = workingLine.replace(nutriScoreMatch.value, "").trim()
            return MetadataResult(true, remaining)
        }

        // 2. SCÉNARIO 2 : Analyse de sous-image Bitmap 2D sur pavé graphique multi-lettres ("ACD", "ABCDE")
        val isNutriScoreResolved = results.detectedNutriScore != null && results.detectedNutriScore != "PENDING"
        val hasNutritionMacros = OcrRegexes.Metadata.NUTRITION_KCAL.containsMatchIn(workingLine) ||
                OcrRegexes.Metadata.NUTRITION_FAT.containsMatchIn(workingLine) ||
                OcrRegexes.Metadata.NUTRITION_SAT_FAT.containsMatchIn(workingLine) ||
                OcrRegexes.Metadata.NUTRITION_CARBS.containsMatchIn(workingLine) ||
                OcrRegexes.Metadata.NUTRITION_SUGAR.containsMatchIn(workingLine) ||
                OcrRegexes.Metadata.NUTRITION_PROTEIN.containsMatchIn(workingLine) ||
                OcrRegexes.Metadata.NUTRITION_SALT.containsMatchIn(workingLine) ||
                OcrRegexes.Metadata.NUTRITION_FIBER.containsMatchIn(workingLine)

        val textWithoutHeader = workingLine.replace(OcrRegexes.Metadata.NUTRI_SCORE_HEADER_STRIP, "").trim()
        val cleanLetters = textWithoutHeader.replace(Regex("[^a-eA-E]"), "")
        val isOnlyNutriGradeLetters = OcrRegexes.Metadata.NUTRI_SCORE_GRADE_LETTERS_ONLY.matches(textWithoutHeader.trim())
        val hasNutri = lower.contains("nutri")
        val hasScore = lower.contains("score")
        val hasNutriKeyword = if (hasNutri) true else hasScore
        val isPendingOrKeyword = results.detectedNutriScore == "PENDING" || hasNutriKeyword

        val isLengthValid = cleanLetters.length in 2..5
        val isMultiLetterCandidate = !isNutriScoreResolved &&
                !hasNutritionMacros &&
                isOnlyNutriGradeLetters &&
                isLengthValid &&
                isPendingOrKeyword

        if (isMultiLetterCandidate) {
            return processMultiLetterNutriScoreCandidate(workingLine, textWithoutHeader, results, bitmap, bounds)
        }

        // Ligne d'attente à lettre unique sous l'en-tête (ex: "B", "A" après "PENDING" ou estimation Bitmap)
        val isSingleGradeLetter = Regex("(?i)^[a-e]$").matches(workingLine.trim())
        val isNutriContextActive = results.detectedNutriScore != null
        if (isSingleGradeLetter && isNutriContextActive) {
            val explicitGrade = workingLine.trim().uppercase()
            Log.d(TAG, "  [NUTRI-SCORE] La lettre OCR explicite '$explicitGrade' remplace l'évaluation précédente (${results.detectedNutriScore})")
            results.detectedNutriScore = explicitGrade
            return MetadataResult(true, "")
        }
        val isNutritionHeader = OcrRegexes.Metadata.NUTRITION_HEADER.containsMatchIn(workingLine)
        val fatMatch = OcrRegexes.Metadata.NUTRITION_FAT.find(workingLine)
        val satFatMatch = OcrRegexes.Metadata.NUTRITION_SAT_FAT.find(workingLine)
        val carbsMatch = OcrRegexes.Metadata.NUTRITION_CARBS.find(workingLine)
        val sugarMatch = OcrRegexes.Metadata.NUTRITION_SUGAR.find(workingLine)
        val proteinMatch = OcrRegexes.Metadata.NUTRITION_PROTEIN.find(workingLine)
        val saltMatch = OcrRegexes.Metadata.NUTRITION_SALT.find(workingLine)
        val fiberMatch = OcrRegexes.Metadata.NUTRITION_FIBER.find(workingLine)

        val hasFatOrSat = if (fatMatch != null) true else satFatMatch != null
        val hasCarbsOrSugar = if (carbsMatch != null) true else sugarMatch != null
        val hasProt = proteinMatch != null
        val hasSalt = saltMatch != null
        val hasFiber = fiberMatch != null
        val hasOtherNut = if (hasProt) {
            true
        } else if (hasSalt) {
            true
        } else {
            hasFiber
        }

        val hasAnyNutMatch = if (isNutritionHeader) {
            true
        } else if (hasFatOrSat) {
            true
        } else if (hasCarbsOrSugar) {
            true
        } else {
            hasOtherNut
        }

        if (hasAnyNutMatch) {
            val kcalMatchInNut = OcrRegexes.Metadata.NUTRITION_KCAL.find(workingLine)
                ?: OcrRegexes.Metadata.NUTRITION_KJ.find(workingLine)
            if (kcalMatchInNut != null) {
                if (results.detectedKcal == null) {
                    val cleanedKcal = kcalMatchInNut.groupValues[1].trimStart('0').ifEmpty { "0" }
                    results.detectedKcal = cleanedKcal
                } else {
                    Log.d(TAG, "  [INFO] Kcal déjà détecté")
                }
            }

            val nutParts = mutableListOf<String>()
            val hasKcal = results.detectedKcal != null
            val existingInfo = results.detectedNutritionInfo
            val hasKcalInInfo = if (existingInfo != null) existingInfo.contains("kcal") else false

            if (hasKcal && !hasKcalInInfo) {
                nutParts.add("${results.detectedKcal} kcal")
            }

            processMacroPair(fatMatch, satFatMatch, "Lipides", "saturés", "Acides gras saturés", results, nutParts)
            processMacroPair(carbsMatch, sugarMatch, "Glucides", "sucres", "Sucres", results, nutParts)

            processSimpleMacro(proteinMatch, "Protéines", results, nutParts)
            processSimpleMacro(fiberMatch, "Fibres", results, nutParts)
            processSimpleMacro(saltMatch, "Sel", results, nutParts)

            if (nutParts.isNotEmpty()) {
                val has100gNoSpace = lower.contains("100g")
                val has100gSpace = lower.contains("100 g")
                val has1000 = lower.contains("1000")
                val has100g = if (has100gNoSpace) {
                    true
                } else if (has100gSpace) {
                    true
                } else {
                    has1000
                }
                val refStr = if (has100g) "/100g" else ""
                val newSummary = nutParts.joinToString(", ")
                val existing = results.detectedNutritionInfo
                results.detectedNutritionInfo = if (existing == null) {
                    "Valeurs$refStr : $newSummary"
                } else {
                    "$existing, $newSummary"
                }
            }
            return MetadataResult(true, "")
        }
        return null
    }
}
