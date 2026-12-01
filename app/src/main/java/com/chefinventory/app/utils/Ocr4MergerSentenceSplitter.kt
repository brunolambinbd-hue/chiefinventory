package com.chefinventory.app.utils

/**
 * Assistant de l'Étape 4 (Merger) dédié au découpage des blocs d'instructions narratives en phrases individuelles
 * en préservant les points d'abréviations culinaires ("th.", "c.", "temp.", "t.").
 */
object Ocr4MergerSentenceSplitter {

    /**
     * Évalue si le dernier mot d'un segment se termine par une abréviation culinaire.
     */
    internal fun isAbbreviationWord(lastWord: String, abbrevs: List<String>): Boolean {
        if (lastWord.isBlank()) return false
        val cleanLast = lastWord.removeSuffix(".").removeSuffix(",")
        return abbrevs.any { abbrev ->
            val cleanAbbrev = abbrev.removeSuffix(".")
            cleanLast == cleanAbbrev
        }
    }

    /**
     * Évalue si un mot nettoyé est un verbe transitif ou d'action.
     */
    internal fun isTransitiveActionVerb(lastWordClean: String, actionVerbs: List<String>): Boolean {
        if (lastWordClean.isBlank()) return false
        if (lastWordClean.endsWith("ez")) return true
        return actionVerbs.any { verb -> verb == lastWordClean }
    }

    /**
     * Évalue si un segment suivant commence par une continuation (minuscule ou article/connecteur).
     */
    internal fun isNextSegmentContinuation(nextS: String, articlesAndConnectors: List<String>): Boolean {
        val trimmed = nextS.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed[0].isLowerCase()) return true
        val nextFirstWord = trimmed.split(Regex("\\s+"))[0].lowercase()
        return articlesAndConnectors.any { it.equals(nextFirstWord, ignoreCase = true) }
    }

    /**
     * Découpe un bloc de texte d'instructions narratives en phrases individuelles d'après les ponctuations fortes (`.`, `!`, `?`),
     * sans jamais couper après une abréviation culinaire se terminant par un point.
     *
     * @param text Le bloc de texte d'instructions narratives.
     * @param vocabulary Le vocabulaire métier OCR.
     * @return La liste des phrases isolées et nettoyées.
     */
    fun splitIntoSentences(
        text: String,
        vocabulary: OcrVocabulary = OcrVocabularyLoader.loadFromProjectResources()
    ): List<String> {
        val trimmed = text.trim()
        if (trimmed.isBlank()) return emptyList()

        val abbrevs = vocabulary.culinaryMeasurementUnits
            .filter { it.endsWith(".") }
            .map { it.lowercase().trim() }
            .distinct()

        val actionVerbs = vocabulary.stepActionKeywords
            .map { it.replace(OcrRegexes.Beautifier.BRACKET_COMMENT, "").trim().lowercase() }
            .filter { it.length >= 3 }
            .distinct()

        val articlesAndConnectors = (vocabulary.standaloneArticles + vocabulary.hangingConnectors + vocabulary.ingredientConnectors + listOf("le", "la", "les", "du", "de", "d'", "un", "une", "des", "en", "y")).map { it.lowercase().trim() }.distinct()

        val splits = trimmed.split(Regex("(?<=[.帖!?])\\s+"))
        val rawSplits = ArrayList<String>(splits.size)
        for (s in splits) {
            rawSplits.add(s.trim())
        }

        val merged = mutableListOf<String>()
        var i = 0
        while (i < rawSplits.size) {
            var curr = rawSplits[i]
            while (i + 1 < rawSplits.size) {
                val nextS = rawSplits[i + 1]
                val words = curr.split(Regex("\\s+"))
                val lastWord = words.last().lowercase().trim()
                val endsWithAbbrev = isAbbreviationWord(lastWord, abbrevs)

                val lastWordClean = lastWord.removeSuffix(".").removeSuffix(",")
                val isTransitiveVerb = isTransitiveActionVerb(lastWordClean, actionVerbs)
                val nextStartsWithContinuation = isNextSegmentContinuation(nextS, articlesAndConnectors)

                val isParasiteVerbDot = curr.endsWith(".") && isTransitiveVerb && nextStartsWithContinuation

                if (endsWithAbbrev || isParasiteVerbDot) {
                    val cleanCurr = if (isParasiteVerbDot) curr.dropLast(1).trimEnd() else curr
                    curr = "$cleanCurr $nextS"
                    i++
                } else {
                    break
                }
            }
            merged.add(curr)
            i++
        }

        return merged
    }
}
