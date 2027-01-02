package com.chefinventory.app.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Tests unitaires JVM de [RecipePriceRating] : normalisation canonique et alias legacy
 * (insensibles à la casse), mapping d'index d'affichage et validation.
 */
class RecipePriceRatingTest {

    @Test
    fun normalizeCode_mapsCanonicalAndLegacyAliasesCaseInsensitively() {
        assertThat(RecipePriceRating.normalizeCode(null)).isNull()
        assertThat(RecipePriceRating.normalizeCode("")).isNull()
        assertThat(RecipePriceRating.normalizeCode("   ")).isNull()
        assertThat(RecipePriceRating.normalizeCode("inconnu")).isNull()

        listOf("1", "Éco", "éco", "ECO", "Bon marché", "bon marche").forEach { raw ->
            assertThat(RecipePriceRating.normalizeCode(" $raw ")).isEqualTo(RecipePriceRating.LOW)
        }
        listOf("2", "Moyen", "MOYEN", "Medium", "Coût moyen", "cout moyen").forEach { raw ->
            assertThat(RecipePriceRating.normalizeCode(raw)).isEqualTo(RecipePriceRating.MEDIUM)
        }
        listOf("3", "Cher", "CHER", "High", "Assez cher", "assez cher").forEach { raw ->
            assertThat(RecipePriceRating.normalizeCode(raw)).isEqualTo(RecipePriceRating.HIGH)
        }
    }

    @Test
    fun displayIndexConversionsAndValidation_coverAllBranches() {
        assertThat(RecipePriceRating.toDisplayIndex(RecipePriceRating.LOW)).isEqualTo(0)
        assertThat(RecipePriceRating.toDisplayIndex("bon marché")).isEqualTo(0)
        assertThat(RecipePriceRating.toDisplayIndex(RecipePriceRating.MEDIUM)).isEqualTo(1)
        assertThat(RecipePriceRating.toDisplayIndex("moyen")).isEqualTo(1)
        assertThat(RecipePriceRating.toDisplayIndex(RecipePriceRating.HIGH)).isEqualTo(2)
        assertThat(RecipePriceRating.toDisplayIndex("Assez cher")).isEqualTo(2)
        assertThat(RecipePriceRating.toDisplayIndex(null)).isNull()
        assertThat(RecipePriceRating.toDisplayIndex("Luxe")).isNull()

        assertThat(RecipePriceRating.fromDisplayIndex(0)).isEqualTo(RecipePriceRating.LOW)
        assertThat(RecipePriceRating.fromDisplayIndex(1)).isEqualTo(RecipePriceRating.MEDIUM)
        assertThat(RecipePriceRating.fromDisplayIndex(2)).isEqualTo(RecipePriceRating.HIGH)
        assertThat(RecipePriceRating.fromDisplayIndex(-1)).isNull()
        assertThat(RecipePriceRating.fromDisplayIndex(3)).isNull()

        assertThat(RecipePriceRating.isValid("1")).isTrue()
        assertThat(RecipePriceRating.isValid("Coût moyen")).isTrue()
        assertThat(RecipePriceRating.isValid("Luxe")).isFalse()
        assertThat(RecipePriceRating.isValid(null)).isFalse()
    }
}
