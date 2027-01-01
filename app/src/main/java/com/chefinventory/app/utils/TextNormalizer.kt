package com.chefinventory.app.utils

import java.text.Normalizer
import java.util.Locale

/**
 * Registre transversal des expressions régulières pré-compilées et utilitaires de normalisation
 * textuelle partagés par les écrans de recherche, les dépôts et le résolveur taxonomique.
 */
object TextNormalizer {

    /** Supprime les marques diacritiques Unicode combinantes après décomposition NFD (`é → e`, `ñ → n`). */
    val DIACRITICS: Regex = Regex("\\p{M}")

    /** Effondre toute séquence d'espaces blancs consécutifs (`\s+`) en un espace unique. */
    val MULTI_SPACES: Regex = Regex("\\s+")

    /** Découpe ou supprime toute séquence d'espaces blancs ou tirets (`[\s-]+`). */
    val WHITESPACE_OR_HYPHEN: Regex = Regex("[\\s-]+")

    /** Capture chaque token contigu non blanc (`\S+`) avec ses indices de début/fin. */
    val NON_WHITESPACE_TOKEN: Regex = Regex("\\S+")

    /** Supprime tout caractère qui n'est pas une lettre Unicode (`[^\p{L}]`). */
    val NON_LETTER: Regex = Regex("[^\\p{L}]")

    /** Remplace tout caractère hors `[a-z0-9]` et espaces (ponctuation, tirets, apostrophes) après décapage NFD. */
    val NON_ALNUM_SPACE: Regex = Regex("[^a-z0-9\\s]")

    /** Découpe ou normalise toute séquence hors `[a-z0-9]` (tokens minuscules, slugs). */
    val NON_ALNUM_LOWER: Regex = Regex("[^a-z0-9]+")

    /** Découpe toute séquence hors `[A-Z0-9]` sur une chaîne déjà normalisée en majuscules. */
    val NON_ALNUM_UPPER: Regex = Regex("[^A-Z0-9]+")

    /** Réduit les lettres minuscules consécutives identiques (`zz → z`, `ll → l`, `nn → n`) en passe de tolérance orthographique. */
    val DOUBLE_LETTER: Regex = Regex("([a-z])\\1+")

    /**
     * Normalise un libellé en minuscules sans accents ni ligatures (`œ → oe`, `æ → ae`),
     * taillé aux extrémités, pour les recherches et comparaisons insensibles aux accents.
     *
     * @param text Chaîne source (retourne `""` si `null` ou vide).
     * @return Chaîne normalisée en minuscules sans diacritiques.
     */
    fun stripAccents(text: String?): String {
        if (text.isNullOrBlank()) return ""
        val lower = text.lowercase(Locale.ROOT)
            .replace("œ", "oe")
            .replace("æ", "ae")
        return Normalizer.normalize(lower, Normalizer.Form.NFD)
            .replace(DIACRITICS, "")
            .trim()
    }

    /**
     * Normalise un libellé en clé ASCII alphanumérique : minuscules, ligatures (`œ → oe`, `æ → ae`),
     * suppression des accents (`ñ → n`, `é → e`), remplacement de la ponctuation par des espaces
     * et effondrement des espaces multiples.
     *
     * @param text Chaîne source.
     * @return Clé normalisée prête pour l'indexation ou la comparaison.
     */
    fun normalize(text: String): String {
        return stripAccents(text)
            .replace(NON_ALNUM_SPACE, " ")
            .replace(MULTI_SPACES, " ")
            .trim()
    }

    /**
     * Normalise un libellé puis réduit les lettres consécutives identiques (`zz → z`, `ll → l`, `nn → n`…)
     * afin de tolérer les variations de consonnes doublées en passe de repli
     * (ex. `"Mozarella"` ↔ `"mozzarella"`, `"canelle"` ↔ `"cannelle"`, `"courgete"` ↔ `"courgette"`).
     *
     * @param text Libellé brut ou déjà normalisé.
     * @return Chaîne normalisée sans lettres consécutives doublées.
     */
    fun foldDoubleLetters(text: String): String {
        val normalized = normalize(text)
        if (normalized.isEmpty()) {
            return ""
        }
        return DOUBLE_LETTER.replace(normalized, "$1")
    }

    /**
     * Caractères de ponctuation, puces, parenthèses, guillemets et symboles de marque (`®`, `™`, `©`)
     * à écarter en bordure de mot lors de l'analyse OCR et de l'extraction de spans cliquables.
     */
    private val WORD_TRIM_CHARS: CharArray = charArrayOf(
        '.', ',', ';', ':', '!', '?', '•', '-', '*', '(', ')', '®', '™', '©', '«', '»', '"'
    )

    /**
     * Supprime en début et fin de [text] la ponctuation périphérique, les puces, parenthèses,
     * guillemets et symboles de marque (`®`, `™`, `©`).
     */
    fun trimWordPunctuation(text: String): String = text.trim(*WORD_TRIM_CHARS)

    /**
     * Met en majuscule uniquement le premier caractère de [text] (ou retourne `""` si vide).
     */
    fun capitalizeFirstChar(text: String): String {
        if (text.isEmpty()) return ""
        return text[0].uppercaseChar() + text.substring(1)
    }
}
