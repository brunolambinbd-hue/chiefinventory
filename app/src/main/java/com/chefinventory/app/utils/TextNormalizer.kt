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

    /** Remplace tout caractère hors `[a-z0-9]` et espaces (ponctuation, tirets, apostrophes) après décapage NFD. */
    val NON_ALNUM_SPACE: Regex = Regex("[^a-z0-9\\s]")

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
}
