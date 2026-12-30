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
    }
}
