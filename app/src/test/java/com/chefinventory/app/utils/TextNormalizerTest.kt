package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import java.text.Normalizer
import org.junit.Test

/**
 * Tests unitaires de [TextNormalizer] vérifiant les regex pré-compilées transversales,
 * le partage d'instance unique avec [OcrRegexes] et la normalisation [TextNormalizer.stripAccents].
 */
class TextNormalizerTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testPrecompiledNormalizationRegexes() {
        val nfd = Normalizer.normalize("crème fraîche ñora", Normalizer.Form.NFD)
        assertThat(nfd.replace(TextNormalizer.DIACRITICS, ""))
            .isEqualTo("creme fraiche nora")

        assertThat("e428, bacardi-151!".replace(TextNormalizer.NON_ALNUM_SPACE, " "))
            .isEqualTo("e428  bacardi 151 ")

        assertThat("farine   de\t  blé".replace(TextNormalizer.MULTI_SPACES, " "))
            .isEqualTo("farine de blé")

        assertThat("5407-0076 50477".replace(TextNormalizer.WHITESPACE_OR_HYPHEN, ""))
            .isEqualTo("5407007650477")

        assertThat(TextNormalizer.NON_WHITESPACE_TOKEN.findAll("  200 g  de farine ").map { it.value }.toList())
            .containsExactly("200", "g", "de", "farine")
            .inOrder()

        assertThat("200 g d'huile-d'olive (bio)!".replace(TextNormalizer.NON_LETTER, ""))
            .isEqualTo("gdhuiledolivebio")

        assertThat("huile-d'olive bio!".split(TextNormalizer.NON_ALNUM_LOWER).filter { it.isNotEmpty() })
            .containsExactly("huile", "d", "olive", "bio")
            .inOrder()

        assertThat("CAFE-EN_POUDRE!".split(TextNormalizer.NON_ALNUM_UPPER).filter { it.isNotEmpty() })
            .containsExactly("CAFE", "EN", "POUDRE")
            .inOrder()

        assertThat(TextNormalizer.DOUBLE_LETTER.replace("mozzarella cannelle", "$1"))
            .isEqualTo("mozarela canele")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMultiSpacesInstanceSharedWithOcrRegexes() {
        assertThat(OcrRegexes.Ingredients.MULTI_SPACES)
            .isSameInstanceAs(TextNormalizer.MULTI_SPACES)
        assertThat(OcrRegexes.Corrector.MULTIPLE_SPACES)
            .isSameInstanceAs(TextNormalizer.MULTI_SPACES)
        assertThat(OcrRegexes.Metadata.FILENAME_SLUG_SEPARATOR)
            .isSameInstanceAs(TextNormalizer.NON_ALNUM_LOWER)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testStripAccentsNormalizesCaseLigaturesAccentsAndNulls() {
        assertThat(TextNormalizer.stripAccents("  Bœuf à l’Étuvée & Ægide  "))
            .isEqualTo("boeuf a l’etuvee & aegide")
        assertThat(TextNormalizer.stripAccents(null)).isEmpty()
        assertThat(TextNormalizer.stripAccents("   ")).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testNormalizeAndFoldDoubleLettersProduceExpectedKeys() {
        assertThat(TextNormalizer.normalize("Crème fraîche d'Isigny — E428 !"))
            .isEqualTo("creme fraiche d isigny e428")
        assertThat(TextNormalizer.normalize("   ")).isEmpty()

        assertThat(TextNormalizer.foldDoubleLetters("   ")).isEmpty()
        assertThat(TextNormalizer.foldDoubleLetters("Mozarella")).isEqualTo("mozarela")
        assertThat(TextNormalizer.foldDoubleLetters("mozzarella")).isEqualTo("mozarela")
        assertThat(TextNormalizer.foldDoubleLetters("Cannelle")).isEqualTo("canele")

        assertThat(TextNormalizer.capitalizeFirstChar("")).isEmpty()
        assertThat(TextNormalizer.capitalizeFirstChar("lait")).isEqualTo("Lait")
        assertThat(TextNormalizer.capitalizeFirstChar("Lait")).isEqualTo("Lait")

        assertThat(TextNormalizer.trimWordPunctuation("«(Nutella®),»!")).isEqualTo("Nutella")
        assertThat(TextNormalizer.trimWordPunctuation("•-farine*")).isEqualTo("farine")
    }
}
