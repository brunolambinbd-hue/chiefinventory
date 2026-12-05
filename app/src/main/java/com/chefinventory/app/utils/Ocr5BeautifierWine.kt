package com.chefinventory.app.utils

import com.parabd.lib.traceability.utils.LogManager

/**
 * Assistant de l'Étape 5 (Embellissement) dédié à la beautification, au nettoyage et au dé-doublonnage des recommandations de vins.
 *
 * `Ocr5BeautifierWine` prend en charge :
 * - Le nettoyage des ponctuations orphelines et des caractères parasites issus du scan OCR.
 * - La normalisation de la majusculation initiale des appellations et châteaux (ex: "bordeaux 1996" ➔ "Bordeaux 1996").
 * - La déduplication intelligente basée sur la distance Levenshtein et l'inclusion de mots-clés du dictionnaire
 *   (`wine_appellations`, `wine_producers`).
 * - Le replacement déterministe d'un doublon corrompu par la forme exacte du dictionnaire ou la forme la plus complète.
 * - Le ré-agencement des millésimes orphelins (ex: "1996" placé en tête de liste).
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object Ocr5BeautifierWine {

    /** Tag de journalisation Logcat pour l'Étape 5 (Wine Beautifier). */
    private const val TAG = "RecipeOCR"

    /**
     * Évalue si deux mots individuels de vins correspondent par distance Levenshtein ou par inclusion de sous-chaîne.
     *
     * @param wineWord Le mot issu de la recommandation de vin candidate.
     * @param existingWord Le mot issu d'une recommandation de vin déjà enregistrée.
     * @return `true` si la distance est inférieure ou égale au seuil de tolérance [OcrLevenshteinUtils.getMaxAllowedErrors]
     *         ou si l'un des mots contient l'autre, `false` sinon.
     */
    internal fun isWordMatch(wineWord: String, existingWord: String): Boolean {
        val dist = OcrLevenshteinUtils.distance(wineWord, existingWord)
        val maxErr = OcrLevenshteinUtils.getMaxAllowedErrors(existingWord.length)
        if (dist <= maxErr) return true
        val hasWordInExisting = existingWord.contains(wineWord)
        val hasExistingInWord = wineWord.contains(existingWord)
        return hasWordInExisting || hasExistingInWord
    }

    /**
     * Compare deux recommandations de vins en évaluant la correspondance mot-à-mot, l'inclusion de sous-chaînes ou le chevauchement de termes.
     *
     * @param lowerWine La chaîne nettoyée en minuscules du vin candidat.
     * @param wordsWine La liste des mots significatifs (longueur >= 4) du vin candidat.
     * @param lowerExisting La chaîne nettoyée en minuscules du vin existant.
     * @param wordsExisting La liste des mots significatifs (longueur >= 4) du vin existant.
     * @return `true` si les deux chaînes sont identifiées comme des variantes du même vin, `false` sinon.
     */
    internal fun isWineMatch(
        lowerWine: String,
        wordsWine: List<String>,
        lowerExisting: String,
        wordsExisting: List<String>
    ): Boolean {
        if (wordsWine.isEmpty()) return false
        if (wordsExisting.isEmpty()) return false

        val isWordByWordMatch = wordsWine.all { wineWord ->
            wordsExisting.any { existingWord -> isWordMatch(wineWord, existingWord) }
        }
        if (isWordByWordMatch) return true

        if (lowerWine.length >= 4 && lowerExisting.length >= 4 && lowerWine.contains(lowerExisting)) {
            return true
        }

        return wordsWine.any { w ->
            wordsExisting.any { e -> isWordMatch(w, e) }
        }
    }

    /**
     * Recherche l'indice d'un vin déjà dé-doublonné dans [deduplicatedWines] correspondant au vin candidat [lowerWine].
     *
     * @param lowerWine La chaîne nettoyée en minuscules du vin candidat.
     * @param deduplicatedWines La liste courante des vins dé-doublonnés.
     * @param genericWineDescriptors L'ensemble des descripteurs génériques de vins à ignorer lors de la décomposition.
     * @return L'index du vin correspondant dans [deduplicatedWines], ou `-1` si aucun doublon n'a été trouvé.
     */
    internal fun findMatchingDeduplicatedWineIndex(
        lowerWine: String,
        deduplicatedWines: List<String>,
        genericWineDescriptors: Set<String>
    ): Int {
        val wordsWine = lowerWine.replace(Regex("[^\\p{L}\\p{N}\\s]"), " ").split(Regex("\\s+")).filter { it.length >= 4 && it !in genericWineDescriptors }

        for ((idx, existing) in deduplicatedWines.withIndex()) {
            val lowerExisting = OcrLevenshteinUtils.stripAccents(existing.lowercase().trim().removeSuffix(","))
            val wordsExisting = lowerExisting.replace(Regex("[^\\p{L}\\p{N}\\s]"), " ").split(Regex("\\s+")).filter { it.length >= 4 && it !in genericWineDescriptors }

            if (isWineMatch(lowerWine, wordsWine, lowerExisting, wordsExisting)) {
                return idx
            }
        }
        return -1
    }

    /**
     * S'assure que la première lettre du texte [cleaned] est en majuscule (Sentence case).
     *
     * @param cleaned La chaîne de caractères à traiter.
     * @return La chaîne avec une majuscule initiale si le premier caractère était en minuscule, ou la chaîne inchangée.
     */
    internal fun ensureInitialCapital(cleaned: String): String {
        if (cleaned.isBlank()) return cleaned
        val first = cleaned[0]
        return if (first.isLowerCase()) {
            first.titlecase() + cleaned.substring(1)
        } else {
            cleaned
        }
    }

    /**
     * Re-place un millésime orphelin (ex: "1996") en tête de liste si d'autres vins sont présents et ne contiennent pas déjà cette année.
     *
     * @param finalDeduplicated La liste dé-doublonnée des recommandations de vins.
     * @return La liste avec l'année isolée positionnée en tête si applicable, ou la liste inchangée.
     */
    internal fun prependStandaloneYear(finalDeduplicated: List<String>): List<String> {
        val standaloneYear = finalDeduplicated.firstOrNull { it.trim().matches(Regex("^(19\\d\\d|20\\d\\d)$")) }
            ?: return finalDeduplicated

        val otherWines = finalDeduplicated.filter { it != standaloneYear }
        if (otherWines.isEmpty()) return finalDeduplicated

        val yearAlreadyInText = otherWines.any { it.contains(standaloneYear) }
        if (yearAlreadyInText) return finalDeduplicated

        return listOf(standaloneYear) + otherWines
    }

    /**
     * Effectue la beautification, le nettoyage, la majusculation et la déduplication complète des recommandations de vins.
     *
     * Filtre les bruits de ponctuation, harmonise la casse initiale, consulte les dictionnaires métier
     * (`wineAppellations`, `wineProducers`) pour corriger ou remplacer les étiquettes de bouteilles corrompues,
     * et ré-agences les millésimes isolés.
     *
     * @param wines La liste brute des recommandations de vins extraites lors des étapes précédentes.
     * @param vocabulary Le vocabulaire métier OCR facultatif (si non fourni, chargé depuis les ressources).
     * @return La liste finale nettoyée, majusculée et sans doublons des vins recommandés.
     */
    fun beautifyWines(wines: List<String>, vocabulary: OcrVocabulary? = null): List<String> {
        if (wines.isEmpty()) return emptyList()

        val vocab = vocabulary ?: OcrVocabularyLoader.loadFromProjectResources()
        val standaloneTrashWords = (vocab.standaloneArticles + vocab.hangingConnectors).map { it.lowercase().trim() }.toSet()
        val beautifiedList = mutableListOf<String>()

        for (wine in wines) {
            var cleaned = Ocr5Beautifier.sanitizeLine(
                line = wine,
                spellingRepairs = vocab.ocrSpellingRepairs,
                prefixPatterns = listOf(OcrRegexes.Wines.LEADING_PUNCTUATION),
                vocab = vocab,
                standaloneTrashWords = standaloneTrashWords
            ) ?: continue

            // Nettoyage des ponctuations orphelines en fin de ligne et majusculation initiale
            cleaned = ensureInitialCapital(cleaned.replace(OcrRegexes.Normalizer.TRAILING_PUNCTUATION, "").trim())
            if (cleaned.length == 1 && cleaned[0].isLetter()) continue

            if (cleaned !in beautifiedList) {
                beautifiedList.add(cleaned)
                LogManager.d(TAG, String.format(vocab.logOcr5BeautifierWineFormatted, wine, cleaned))
            }
        }

        // Purge et substitution intelligente des doublons corrompus issus du scan d'étiquette de bouteille
        val deduplicatedWines = mutableListOf<String>()
        val knownDictWines = (vocab.wineAppellations + vocab.wineProducers).map { OcrLevenshteinUtils.stripAccents(it.lowercase().trim()) }.toSet()
        val genericWineDescriptors = setOf("VIN", "ROUGE", "BLANC", "ROSE", "SEC", "BRUT", "DOUX", "DEMI", "MOELLEUX", "MOUSSEUX")

        for (wine in beautifiedList) {
            val lowerWine = OcrLevenshteinUtils.stripAccents(wine.lowercase().trim().removeSuffix(","))

            val matchedExistingIdx = findMatchingDeduplicatedWineIndex(lowerWine, deduplicatedWines, genericWineDescriptors)

            if (matchedExistingIdx == -1) {
                deduplicatedWines.add(wine)
            } else {
                val existing = deduplicatedWines[matchedExistingIdx]
                val lowerExisting = OcrLevenshteinUtils.stripAccents(existing.lowercase().trim().removeSuffix(","))
                val hasDictAppellationWine = knownDictWines.any { app -> lowerWine.contains(app) }
                val hasDictAppellationExisting = knownDictWines.any { app -> lowerExisting.contains(app) }

                val isWineLonger = wine.length > existing.length
                if (hasDictAppellationWine && !hasDictAppellationExisting) {
                    LogManager.d(TAG, "[5] REPLACEMENT DU VIN CORROMPU PAR MOT DU DICTIONNAIRE: '$existing' -> '$wine'")
                    deduplicatedWines[matchedExistingIdx] = wine
                } else if (!hasDictAppellationWine && hasDictAppellationExisting) {
                    LogManager.d(TAG, "[5] CONSERVATION DU VIN DU DICTIONNAIRE EXISTANT: '$existing' (IGNORÉ: '$wine')")
                } else if (isWineLonger && !hasDictAppellationExisting) {
                    LogManager.d(TAG, "[5] REMPLACEMENT PAR LA PHRASE DE VIN PLUS COMPLÈTE: '$existing' -> '$wine'")
                    deduplicatedWines[matchedExistingIdx] = wine
                } else {
                    LogManager.d(TAG, "[5] PURGE DOUBLON ÉTIQUETTE BOUTEILLE VIN: '$wine'")
                }
            }
        }

        return prependStandaloneYear(deduplicatedWines)
    }
}
