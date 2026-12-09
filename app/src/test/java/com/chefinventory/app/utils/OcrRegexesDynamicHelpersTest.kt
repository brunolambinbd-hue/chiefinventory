package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertWithMessage
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Suite de tests unitaires isolés vérifiant les générateurs de Regexes dynamiques de [OcrRegexesDynamicHelpers].
 */
class OcrRegexesDynamicHelpersTest {

    @Before
    fun setUp() {
        OcrRegexesDynamicHelpers.clearCache()
    }

    @After
    fun tearDown() {
        OcrRegexesDynamicHelpers.clearCache()
    }

    @Test
    fun testGetUnitPattern_MatchesAccentedUnitsAtLineEndOnJvm() {
        val pattern = OcrRegexesDynamicHelpers.getUnitPattern("c. à café")
        val input = "c. à café"

        assertWithMessage("Le motif d'unité dynamique doit matcher l'unité accentuée 'c. à café' en fin de ligne")
            .that(pattern.containsMatchIn(input))
            .isTrue()
    }

    @Test
    fun testGetPhonePrefixPattern_MatchesAccentedPhonePrefixesOnJvm() {
        val pattern = OcrRegexesDynamicHelpers.getPhonePrefixPattern("Tél")
        val input = "Tél: 02/542.42.42"

        assertWithMessage("Le motif de préfixe téléphonique doit matcher 'Tél:'")
            .that(pattern.containsMatchIn(input))
            .isTrue()
    }

    @Test
    fun testGetAdPrefixPattern_MatchesAdExclusions() {
        val pattern = OcrRegexesDynamicHelpers.getAdPrefixPattern("Maxi GB")
        val input = "Plat disponible chez Maxi GB"

        assertWithMessage("Le motif de préfixe publicitaire doit matcher l'enseigne 'Maxi GB'")
            .that(pattern.containsMatchIn(input))
            .isTrue()
    }

    @Test
    fun testGetAFractionToQuarterPattern_CompilesAndCachesPattern() {
        val verbs = listOf("étalez", "ajoutez", "versez")
        val pattern1 = OcrRegexesDynamicHelpers.getAFractionToQuarterPattern(verbs)
        val pattern2 = OcrRegexesDynamicHelpers.getAFractionToQuarterPattern(verbs)

        assertWithMessage("Le motif dynamique doit être mis en cache et réutiliser la même instance")
            .that(pattern1)
            .isSameInstanceAs(pattern2)

        assertWithMessage("Le motif de la fraction 'A' doit matcher 'Étalez A de la'")
            .that(pattern1.containsMatchIn("Étalez A de la préparation"))
            .isTrue()

        assertWithMessage("Le motif de la fraction 'A' doit matcher 'Ajoutez A d'eau'")
            .that(pattern1.containsMatchIn("Ajoutez A d'eau"))
            .isTrue()

        assertWithMessage("Le motif ne doit pas matcher 'Ajoutez à la préparation'")
            .that(pattern1.containsMatchIn("Ajoutez à la préparation"))
            .isFalse()
    }

    @Test
    fun testGetThirdFractionPattern_CompilesAndCachesPattern() {
        val verbs = listOf("répartissez", "versez", "mettez")
        val pattern1 = OcrRegexesDynamicHelpers.getThirdFractionPattern(verbs)
        val pattern2 = OcrRegexesDynamicHelpers.getThirdFractionPattern(verbs)

        assertWithMessage("Le motif dynamique de la fraction 1/3 doit être mis en cache et réutiliser la même instance")
            .that(pattern1)
            .isSameInstanceAs(pattern2)

        assertWithMessage("Le motif de la fraction 'Ys' doit matcher 'Répartissez Ys du saumon'")
            .that(pattern1.containsMatchIn("Répartissez Ys du saumon par-dessus"))
            .isTrue()

        assertWithMessage("Le motif de la fraction 'Y' doit matcher 'Versez Y de la crème'")
            .that(pattern1.containsMatchIn("Versez Y de la crème"))
            .isTrue()
    }

    @Test
    fun testGetInstructionPrefixPattern_MatchesActionVerbs() {
        val keywords = listOf("Coupez", "Plongez", "Mélangez")
        val pattern = OcrRegexesDynamicHelpers.getInstructionPrefixPattern(keywords)

        assertWithMessage("Le motif de préfixe d'instruction doit matcher la consigne '1. Coupez les légumes'")
            .that(pattern.containsMatchIn("1. Coupez les légumes"))
            .isTrue()
    }

    @Test
    fun testGetSpellingRepairPattern_MatchesUppercaseOnJvm() {
        val pattern = OcrRegexesDynamicHelpers.getSpellingRepairPattern("salade")
        val input = "SALADE DE LANGOUSTINES AU CURRY"

        assertWithMessage("Le motif de réparation orthographique doit matcher le mot majuscule 'SALADE' sur la JVM")
            .that(pattern.containsMatchIn(input))
            .isTrue()
    }

    @Test
    fun testGetStemWordPattern_MatchesAccentedStemsOnJvm() {
        val pattern = OcrRegexesDynamicHelpers.getStemWordPattern("épinards")
        val input = "Crevettes grises aux épinards"

        assertWithMessage("Le motif de radical d'ingrédient doit matcher le mot accentué 'épinards'")
            .that(pattern.containsMatchIn(input))
            .isTrue()
    }

    @Test
    fun testGetWholeWordPattern_MatchesWholeWordsOnJvm() {
        val pattern = OcrRegexesDynamicHelpers.getWholeWordPattern("Bordeaux")
        val input = "Un bon vin de Bordeaux"

        assertWithMessage("Le motif de mot entier doit matcher 'Bordeaux'")
            .that(pattern.containsMatchIn(input))
            .isTrue()
    }
}
