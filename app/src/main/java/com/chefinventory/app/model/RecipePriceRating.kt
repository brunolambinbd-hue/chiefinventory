package com.chefinventory.app.model

import java.util.Locale

/**
 * Niveaux de coût / budget canoniques d'une recette ([Recipe.priceRating]) et normalisation
 * des alias historiques présents en base Room ou issus de l'OCR.
 */
object RecipePriceRating {
    /** Budget économique / bon marché (index d'affichage `0`). */
    const val LOW: String = "1"

    /** Budget moyen (index d'affichage `1`). */
    const val MEDIUM: String = "2"

    /** Budget élevé / assez cher (index d'affichage `2`). */
    const val HIGH: String = "3"

    private val LOW_ALIASES = setOf(LOW, "éco", "eco", "bon marché", "bon marche")
    private val MEDIUM_ALIASES = setOf(MEDIUM, "moyen", "medium", "coût moyen", "cout moyen")
    private val HIGH_ALIASES = setOf(HIGH, "cher", "high", "assez cher")

    /**
     * Normalise un code canonique ou un alias legacy (insensible à la casse) vers [LOW], [MEDIUM] ou [HIGH].
     *
     * @param raw Code ou libellé historique issu de la base ou de l'OCR.
     * @return Code canonique (`"1"`, `"2"`, `"3"`), ou `null` si absent ou non reconnu.
     */
    fun normalizeCode(raw: String?): String? {
        val clean = raw?.trim().orEmpty().lowercase(Locale.ROOT)
        if (clean.isEmpty()) return null
        return when (clean) {
            in LOW_ALIASES -> LOW
            in MEDIUM_ALIASES -> MEDIUM
            in HIGH_ALIASES -> HIGH
            else -> null
        }
    }

    /**
     * Convertit un code ou alias legacy en index (`0`, `1`, `2`) dans `@array/recipe_price_ratings`.
     *
     * @return Index `0..2`, ou `null` si la valeur n'est pas reconnue.
     */
    fun toDisplayIndex(codeOrLegacy: String?): Int? = when (normalizeCode(codeOrLegacy)) {
        LOW -> 0
        MEDIUM -> 1
        HIGH -> 2
        else -> null
    }

    /**
     * Convertit un index sélectionné dans `@array/recipe_price_ratings` (`0`, `1`, `2`)
     * en code canonique ([LOW], [MEDIUM], [HIGH]).
     */
    fun fromDisplayIndex(index: Int): String? = when (index) {
        0 -> LOW
        1 -> MEDIUM
        2 -> HIGH
        else -> null
    }

    /**
     * Indique si [code] correspond à un niveau de coût reconnu (canonique ou alias legacy).
     */
    fun isValid(code: String?): Boolean = normalizeCode(code) != null
}
