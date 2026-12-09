package com.chefinventory.app.utils

import android.util.Log

/**
 * Sous-composant du Bloc A de l'Étape 2.5 : Extraction des Kcal, Difficulté et Portions pour [RecipeMetadataParser].
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object RecipeMetadataParser1_BlockA_ServingsDiff {
    private const val TAG = "RecipeMetadataParser1_BlockA"

    /**
     * Extraie les métadonnées de Kcal, Difficulté et Portions de la ligne [rawWorkingLine].
     *
     * @return La ligne nettoyée de ces éléments.
     */
    internal fun processServingsAndDifficulty(rawWorkingLine: String, line: String, results: RawSections, vocabulary: OcrVocabulary? = null): String {
        var workingLine = rawWorkingLine

        val kcalMatch = OcrRegexes.Metadata.KCAL.find(workingLine)
        if (kcalMatch != null) {
            if (results.detectedKcal == null) {
                val cleanedKcal = kcalMatch.groupValues[1].trimStart('0').ifEmpty { "0" }
                results.detectedKcal = cleanedKcal
            } else {
                Log.d(TAG, "  [INFO] Kcal déjà détecté (${results.detectedKcal})")
            }
            workingLine = workingLine.replace(kcalMatch.value, "").trim()
        }

        val actionKeywords = if (vocabulary != null) vocabulary.stepActionKeywords else emptyList()
        val hasVerb = OcrInstructionUtils.hasActionVerb(line, actionKeywords)
        val startsBullet = line.trim().startsWith("•")
        val startsNumber = Regex("^\\s*\\d{1,2}\\s*[.)\\-]").containsMatchIn(line)
        val isSentenceStructure = isNarrativeSentenceContext(line, vocabulary)
        val isInstructionSentence = hasVerb || startsBullet || startsNumber || isSentenceStructure

        val diffMatch = OcrRegexes.Metadata.DIFFICULTY.find(workingLine)
        if (diffMatch != null) {
            if (results.detectedDifficulty == null) {
                results.detectedDifficulty = normalizeDifficulty(diffMatch.value)
            } else {
                Log.d(TAG, "  [INFO] Difficulté déjà détectée (${results.detectedDifficulty})")
            }
            if (!isInstructionSentence) {
                workingLine = workingLine.replace(diffMatch.value, "").trim()
            }
        }

        val sMatch = OcrRegexes.Metadata.SERVINGS.find(workingLine)
        if (sMatch != null) {
            val matchedNum = sMatch.groupValues.drop(1).firstOrNull { it.isNotEmpty() }?.toIntOrNull()
            if (matchedNum != null && matchedNum in 1..24) {
                if (results.detectedServings == null) {
                    results.detectedServings = matchedNum.toString()
                } else {
                    Log.d(TAG, "  [INFO] Portions déjà détectées (${results.detectedServings})")
                }
                workingLine = workingLine.replace(sMatch.value, "").trim()

                val lowerLine = line.lowercase()
                val hasIngrAcc = lowerLine.contains("ingrédients")
                val hasIngrNoAcc = lowerLine.contains("ingredients")
                val hasIngrHeader = if (hasIngrAcc) true else hasIngrNoAcc

                val hasPrepAcc = lowerLine.contains("préparation")
                val hasInstrWord = lowerLine.contains("instructions")
                val hasInstrHeader = if (hasPrepAcc) true else hasInstrWord

                if (workingLine.isBlank()) {
                    if (hasIngrHeader) {
                        workingLine = "ingrédients"
                    } else if (hasInstrHeader) {
                        workingLine = "préparation"
                    } else {
                        Log.d(TAG, "  [INFO] Portions seules sans en-tête")
                    }
                }
            }
        }

        return workingLine
    }

    /**
     * Normalise le niveau de difficulté extrait vers les 3 valeurs standardisées de l'application ("facile", "moyen", "difficile").
     */
    internal fun normalizeDifficulty(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val lower = raw.trim().lowercase()
        return when {
            lower.contains("facile") -> "facile"
            lower.contains("moyen") -> "moyen"
            lower.contains("difficile") || lower.contains("diffcile") -> "difficile"
            else -> lower
        }
    }

    /**
     * Détermine si la ligne [line] s'insère dans un contexte de phrase narrative à l'aide des listes XML
     * de conjonctions, prépositions, clitiques et mots de contexte.
     */
    internal fun isNarrativeSentenceContext(line: String, vocabulary: OcrVocabulary?): Boolean {
        if (vocabulary == null || line.isBlank()) return false
        val lower = line.lowercase().trim()
        val narrativeSentenceMarkers = (vocabulary.ocrSentenceConjunctions + vocabulary.stepContextWords + listOf("c'est", "relativement", "très", "tres", "assez", "plus", "moins", "particulièrement"))
            .map { it.lowercase().trim() }
            .filter { it.length >= 2 }
        return narrativeSentenceMarkers.any { marker ->
            Regex("(?iu)\\b${Regex.escape(marker)}\\b").containsMatchIn(lower)
        }
    }
}
