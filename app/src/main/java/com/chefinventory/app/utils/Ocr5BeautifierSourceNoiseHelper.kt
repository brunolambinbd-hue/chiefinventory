package com.chefinventory.app.utils

/**
 * Assistant de l'Étape 5 (Beautifier Source) dédié à la détection et au filtrage des bruits de lettres alpha
 * isolées dans les sources (ex: "A. O", "O B", "A.", "O.").
 */
object Ocr5BeautifierSourceNoiseHelper {

    /**
     * Nettoie et purge les lettres alphabétiques uniques isolées en début ou fin de nom de source.
     *
     * @param sourceText Le texte de source brut à nettoyer (ex: "A Maxi GB" -> "Maxi GB", "Maxi GB O" -> "Maxi GB").
     * @return Le nom de source purgé des lettres isolées de bordure.
     */
    fun cleanIsolatedAlphaNoiseFromSource(sourceText: String): String {
        var cleaned = sourceText.trim()
        cleaned = cleaned.replace(Regex("(?i)^[a-zA-Z]\\s+(?=\\p{L}{2,})"), "").trim()
        cleaned = cleaned.replace(Regex("(?i)(?<=\\b\\p{L}{2,20})\\s+[a-zA-Z]$"), "").trim()
        return cleaned
    }

    /**
     * Détermine si une chaîne de source représente un bruit de lettres alpha isolées.
     *
     * @param sourceText Le texte de source à évaluer (ex: "A. O", "O B", "A.").
     * @return `true` s'il s'agit d'un bruit de lettres isolées, `false` sinon.
     */
    fun isIsolatedAlphaNoise(sourceText: String): Boolean {
        if (sourceText.isBlank()) return true
        val clean = sourceText.trim().removeSuffix(".").removeSuffix(",")
        val isSingleLetterNoise = Regex("(?i)^[a-z]\\s*[.,;:]?$").matches(clean)
        val isPairSingleLetterNoise = Regex("(?i)^[a-z]\\s*[.,;:]?\\s*[a-z]\\s*[.,;:]?$").matches(clean)
        return isSingleLetterNoise || isPairSingleLetterNoise
    }

    /**
     * Détermine si une chaîne de source est un ersatz de bruit OCR (ex: crédit photo vertical lu de travers
     * `"2 go 1923 eu)"`, `"2go1923eu)"`) caractérisé par des parenthèses non appariées ou la présence de
     * micro-fragments de lettres sans aucun mot alphabétique d'au moins 3 lettres (hors marques/sigles connus
     * et numéros de téléphone purs).
     *
     * @param sourceText Le texte de source à évaluer.
     * @param isKnownSourceBrand `true` si la ligne correspond à une marque, un sigle ou un mot-clé de source connu.
     * @return `true` s'il s'agit d'un bruit OCR corrompu à rejeter, `false` sinon.
     */
    fun isGarbledSourceNoise(sourceText: String, isKnownSourceBrand: Boolean = false): Boolean {
        if (sourceText.isBlank()) return true
        if (isKnownSourceBrand) return false

        val hasUnbalancedParentheses = sourceText.count { it == '(' } != sourceText.count { it == ')' }
        if (hasUnbalancedParentheses) return true

        val hasLetters = sourceText.any { it.isLetter() }
        if (hasLetters) {
            val hasMeaningfulWord = Regex("\\p{L}{3,}").containsMatchIn(sourceText)
            if (!hasMeaningfulWord) return true
        }
        return false
    }
}
