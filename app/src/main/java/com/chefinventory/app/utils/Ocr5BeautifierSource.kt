package com.chefinventory.app.utils

import com.parabd.lib.traceability.utils.LogManager

/**
 * Assistant de l'Étape 5 (Embellissement) dédié à la beautification et à la présentation finale des sources et établissements.
 *
 * Responsabilités :
 * - Normaliser la majusculation initiale des noms de restaurants, hôtels et enseignes (ex: "hôtel hilton" -> "Hôtel hilton").
 * - Nettoyer les ponctuations orphelines et préfixes téléphoniques parasites.
 * - Supprimer les doublons de coordonnées ou de sources identiques de manière déterministe.
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object Ocr5BeautifierSource {
    private const val TAG = "RecipeOCR"

    /**
     * Effectue la beautification et le dé-doublonnage des sources et coordonnées d'établissements.
     *
     * @param sources La liste des sources et coordonnées brutes.
     * @return La liste nettoyée, majusculée et sans doublons des sources d'origine.
     */
    fun beautifySources(sources: List<String>, vocabulary: OcrVocabulary? = null): List<String> {
        if (sources.isEmpty()) return emptyList()

        val vocab = vocabulary ?: OcrVocabularyLoader.loadFromProjectResources()
        val standaloneTrashWords = (vocab.standaloneArticles + vocab.hangingConnectors).map { it.lowercase().trim() }.toSet()
        val beautifiedList = mutableListOf<String>()

        for (source in sources) {
            val trimmedSource = source.trim()
            val isUppercaseBrandWord = trimmedSource.length in 2..4 && trimmedSource.all { it.isUpperCase() || it.isDigit() }
            val matchesKnownBrand = vocab.knownSourceBrands.any { brand -> brand.isNotBlank() && source.contains(brand, ignoreCase = true) }
            val matchesSourceKeyword = vocab.sourceKeywords.any { kw -> kw.isNotBlank() && source.contains(kw, ignoreCase = true) }
            val isKnownSourceBrand = isUppercaseBrandWord || matchesKnownBrand || matchesSourceKeyword

            var cleaned = Ocr5Beautifier.sanitizeLine(
                line = source,
                spellingRepairs = vocab.ocrSpellingRepairs,
                prefixPatterns = listOf(OcrRegexes.Sources.LEADING_PUNCTUATION),
                vocab = vocab,
                standaloneTrashWords = standaloneTrashWords,
                hasActionVerb = isKnownSourceBrand
            ) ?: continue

            // Nettoyage des ponctuations orphelines en fin de ligne
            cleaned = cleaned.replace(OcrRegexes.Normalizer.TRAILING_PUNCTUATION, "").trim()

            // Purge des lettres alpha isolées en début et fin de source ("A Maxi GB" -> "Maxi GB", "Maxi GB O" -> "Maxi GB")
            cleaned = Ocr5BeautifierSourceNoiseHelper.cleanIsolatedAlphaNoiseFromSource(cleaned)

            // Purge du bruit de lettres alpha isolées (ex: "A. O", "O B", "A.", "O.") via Ocr5BeautifierSourceNoiseHelper
            if (Ocr5BeautifierSourceNoiseHelper.isIsolatedAlphaNoise(cleaned)) continue

            // Purge des ersatz de bruit OCR corrompus (ex: "2 go 1923 eu)", "2go1923eu)")
            if (Ocr5BeautifierSourceNoiseHelper.isGarbledSourceNoise(cleaned, isKnownSourceBrand)) continue

            // Majusculation initiale
            val first = cleaned[0]
            if (first.isLowerCase()) {
                cleaned = first.titlecase() + cleaned.substring(1)
            }

            if (cleaned !in beautifiedList) {
                beautifiedList.add(cleaned)
                LogManager.d(TAG, String.format(vocab.logOcr5BeautifierSourceFormatted, source, cleaned))
            }
        }

        return beautifiedList
    }
}
