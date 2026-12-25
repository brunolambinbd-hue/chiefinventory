package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test

/**
 * Suite de tests unitaires de Type B vérifiant la beautification, la majusculation et le dé-doublonnage
 * des vins par [Ocr5BeautifierWine].
 */
class Ocr5BeautifierWineTest {

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyWines_EmptyList_ReturnsEmpty() {
        assertThat(Ocr5BeautifierWine.beautifyWines(emptyList())).isEmpty()
        assertThat(Ocr5BeautifierWine.beautifyWines(listOf("  ", ""))).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyWines_PunctuationOnlyAndAlreadyCapitalizedAndDigitStarts() {
        val input = listOf(
            ": : .",
            "Bordeaux 1996 75 cl",
            "2015 Château Margaux"
        )

        val result = Ocr5BeautifierWine.beautifyWines(input)

        assertThat(result).containsExactly(
            "Bordeaux 1996 75 cl",
            "2015 Château Margaux"
        ).inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyWines_CapitalizationAndPunctuationAndDeduplication() {
        val input = listOf(
            "bordeaux 1996 75 cl",
            ": bordeaux 1996 75 cl,",
            "  château margaux 2015  "
        )

        val result = Ocr5BeautifierWine.beautifyWines(input)

        assertThat(result).containsExactly(
            "Bordeaux 1996 75 cl",
            "Château margaux 2015"
        ).inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyWines_DeduplicationGuidedByDictionaryAppellations_ReplacesCorruptedLabelName() {
        val input = listOf(
            "TOLRAINE",
            "Touraine,",
            "Sauvignon blanc, 1995, 75 cl",
        )

        val result = Ocr5BeautifierWine.beautifyWines(input)

        assertThat(result).containsExactly(
            "Touraine",
            "Sauvignon blanc, 1995, 75 cl",
        ).inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyWines_FragmentMatchingRule_ReplacesAndPurgesCorruptedLabelFragments() {
        val input = listOf(
            "Maques",
            "Marqués de Cáceres",
            "Rioja blanc, M.O., 1996, 75 cl",
        )

        val result = Ocr5BeautifierWine.beautifyWines(input)

        assertThat(result).containsExactly(
            "Marqués de Cáceres",
            "Rioja blanc, M.O., 1996, 75 cl",
        ).inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAtomicHelpers_IsWordMatch_StandaloneYear() {
        // 1. isWordMatch
        assertThat(Ocr5BeautifierWine.isWordMatch("bordeaux", "bordeaux")).isTrue()
        assertThat(Ocr5BeautifierWine.isWordMatch("bordeaux", "bordeaux 1996")).isTrue()

        // 2. prependStandaloneYear
        val yearList1 = Ocr5BeautifierWine.prependStandaloneYear(listOf("1996", "Bordeaux"))
        assertThat(yearList1).containsExactly("1996", "Bordeaux").inOrder()

        val yearList2 = Ocr5BeautifierWine.prependStandaloneYear(listOf("1996", "Bordeaux 1996"))
        assertThat(yearList2).containsExactly("1996", "Bordeaux 1996").inOrder()

        val yearList3 = Ocr5BeautifierWine.prependStandaloneYear(listOf("1996"))
        assertThat(yearList3).containsExactly("1996")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyWines_ExhaustiveDeduplicationBranchesCoverage() {
        // 1. Longer non-dict wine replaces shorter non-dict wine
        val inputLonger = listOf(
            "Xzyw",
            "Xzyw Superieur Premier Cru"
        )
        val resultLonger = Ocr5BeautifierWine.beautifyWines(inputLonger)
        assertThat(resultLonger).containsExactly("Xzyw Superieur Premier Cru")

        // 2. Corrupted wine replaced by dict wine
        val inputCorrupted = listOf(
            "TOLRAINE",
            "Touraine"
        )
        val resultCorrupted = Ocr5BeautifierWine.beautifyWines(inputCorrupted)
        assertThat(resultCorrupted).containsExactly("Touraine")

        // 3. Dict wine preserved over corrupted wine
        val inputPreserved = listOf(
            "Touraine",
            "TOLRAINE"
        )
        val resultPreserved = Ocr5BeautifierWine.beautifyWines(inputPreserved)
        assertThat(resultPreserved).containsExactly("Touraine")

        // 4. Duplicate same-dict wines -> purge duplicate
        val inputSameDict = listOf(
            "Bordeaux 1996",
            "Bordeaux 1996"
        )
        val resultSameDict = Ocr5BeautifierWine.beautifyWines(inputSameDict)
        assertThat(resultSameDict).containsExactly("Bordeaux 1996")

        // 5. Single word fragment purging in beautifyWines
        val inputFragment = listOf(
            "Château Margaux Bordeaux",
            "Bordeaux"
        )
        val resultFragment = Ocr5BeautifierWine.beautifyWines(inputFragment)
        assertThat(resultFragment).containsExactly("Château Margaux Bordeaux")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExhaustiveHelperAndMatchBranchesCoverage() {
        val descriptors = setOf("VIN", "ROUGE", "BLANC", "SEC")

        // 1. findMatchingDeduplicatedWineIndex with empty wordsWine
        val idx1 = Ocr5BeautifierWine.findMatchingDeduplicatedWineIndex("VIN SEC", listOf("Vin Sec"), descriptors)
        assertWithMessage("empty wordsWine returns -1").that(idx1).isEqualTo(-1)

        // 2. substring match direction: lowerExisting contains lowerWine
        val idx2 = Ocr5BeautifierWine.findMatchingDeduplicatedWineIndex("MARGAUX", listOf("CHATEAU MARGAUX 1996"), descriptors)
        assertWithMessage("lowerExisting contains lowerWine").that(idx2).isEqualTo(0)

        // 3. substring match direction: lowerWine contains lowerExisting
        val idx3 = Ocr5BeautifierWine.findMatchingDeduplicatedWineIndex("CHATEAU MARGAUX 1996", listOf("MARGAUX"), descriptors)
        assertWithMessage("lowerWine contains lowerExisting").that(idx3).isEqualTo(0)

        // 4. beautifyWines with lowercase initial char (Line 88) vs uppercase vs digit
        val resultCap = Ocr5BeautifierWine.beautifyWines(listOf("bordeaux 1996", "Bordeaux 1996", "2015 Margaux"))
        assertThat(resultCap).containsExactly("Bordeaux 1996", "2015 Margaux")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsWineMatchAndEnsureInitialCapital_AtomicUnitTests() {
        // 1. isWineMatch word-by-word
        val isWordMatch = Ocr5BeautifierWine.isWineMatch("bordeaux 1996", listOf("bordeaux", "1996"), "bordeaux 1996", listOf("bordeaux", "1996"))
        assertWithMessage("isWordByWordMatch").that(isWordMatch).isTrue()

        // 2. isWineMatch substring
        val isSubMatch = Ocr5BeautifierWine.isWineMatch("chateau margaux bordeaux", listOf("chateau", "margaux", "bordeaux"), "bordeaux", listOf("bordeaux"))
        assertWithMessage("isSubstringMatch").that(isSubMatch).isTrue()

        // 3. isWineMatch fragment
        val isFragMatch = Ocr5BeautifierWine.isWineMatch("touraine blanc", listOf("touraine", "blanc"), "tolraine", listOf("tolraine"))
        assertWithMessage("isFragmentMatch").that(isFragMatch).isTrue()

        // 4. isWineMatch non-matching
        val isNoMatch = Ocr5BeautifierWine.isWineMatch("bordeaux", listOf("bordeaux"), "rhone", listOf("rhone"))
        assertWithMessage("isNoMatch").that(isNoMatch).isFalse()

        // 5. ensureInitialCapital
        assertWithMessage("blank line").that(Ocr5BeautifierWine.ensureInitialCapital("")).isEmpty()
        assertWithMessage("lowercase first char").that(Ocr5BeautifierWine.ensureInitialCapital("bordeaux")).isEqualTo("Bordeaux")
        assertWithMessage("uppercase first char").that(Ocr5BeautifierWine.ensureInitialCapital("Bordeaux")).isEqualTo("Bordeaux")
        assertWithMessage("digit first char").that(Ocr5BeautifierWine.ensureInitialCapital("2015 Bordeaux")).isEqualTo("2015 Bordeaux")

        // 6. wine.length > existing.length and blank cleaned
        val resultLength = Ocr5BeautifierWine.beautifyWines(listOf("Margaux", "Château Margaux", "  •  "))
        assertThat(resultLength).containsExactly("Château Margaux")

        // 7. isWordMatch false branches & short lowerWine (<4)
        assertWithMessage("isWordMatch false").that(Ocr5BeautifierWine.isWordMatch("bordeauxxxxx", "bordeauxyyyy")).isFalse()
        assertWithMessage("isWineMatch short").that(Ocr5BeautifierWine.isWineMatch("vin", listOf("vin"), "vin", listOf("vin"))).isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExhaustiveWineBeautifierCoverage_BlankLinesAndIsWordMatch() {
        // 1. Line that becomes blank after trailing punctuation stripping
        val resBlank = Ocr5BeautifierWine.beautifyWines(listOf("  :  -  "))
        assertThat(resBlank).isEmpty()

        // 2. isWordMatch where wineWord contains existingWord
        assertWithMessage("wineWord contains existingWord").that(Ocr5BeautifierWine.isWordMatch("bordeauxmerlot", "merlot")).isTrue()

        // 3. dict wine preserved over longer non-dict wine
        val resDictOverLonger = Ocr5BeautifierWine.beautifyWines(listOf("Bordeaux", "Bordeaux NonDictLongerName"))
        assertThat(resDictOverLonger).containsExactly("Bordeaux")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsWineMatch_AllChainedConditionBranches() {
        // 1. wordsWine or wordsExisting empty
        assertThat(Ocr5BeautifierWine.isWineMatch("bordeaux", emptyList(), "bordeaux", listOf("bordeaux"))).isFalse()
        assertThat(Ocr5BeautifierWine.isWineMatch("bordeaux", listOf("bordeaux"), "bordeaux", emptyList())).isFalse()

        // 2. lowerWine.length < 4 vs lowerExisting.length < 4
        assertThat(Ocr5BeautifierWine.isWineMatch("vin", listOf("vin"), "bordeaux", listOf("bordeaux"))).isFalse()
        assertThat(Ocr5BeautifierWine.isWineMatch("bordeaux", listOf("bordeaux"), "vin", listOf("vin"))).isFalse()

        // 3. Substring match: lowerWine contains lowerExisting vs lowerExisting contains lowerWine
        assertWithMessage("lowerWine contains lowerExisting").that(Ocr5BeautifierWine.isWineMatch("bordeaux graves 1995", listOf("bordeaux", "graves"), "graves", listOf("graves"))).isTrue()
        assertWithMessage("lowerExisting contains lowerWine").that(Ocr5BeautifierWine.isWineMatch("graves", listOf("graves"), "bordeaux graves 1995", listOf("bordeaux", "graves"))).isTrue()
        assertWithMessage("neither contains the other").that(Ocr5BeautifierWine.isWineMatch("bordeaux 1995", listOf("bordeaux"), "chateau margaux 1996", listOf("chateau"))).isFalse()

        // 4. beautifyWines with explicit non-null vocabulary parameter
        val customVocab = OcrVocabularyLoader.loadFromProjectResources()
        val resNonNullVocab = Ocr5BeautifierWine.beautifyWines(listOf("Bordeaux 1996"), vocabulary = customVocab)
        assertThat(resNonNullVocab).containsExactly("Bordeaux 1996")
    }

    /**
     * Vérifie que [Ocr5BeautifierWine.beautifyWines] filtre une lettre isolée (`"B"`)
     * mais conserve un caractère unique non-alphabétique (`"5"`, ligne 161).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyWines_FiltersSingleLetterButKeepsSingleDigit() {
        val customVocab = OcrVocabularyLoader.loadFromProjectResources()
        val result = Ocr5BeautifierWine.beautifyWines(
            wines = listOf("B", "5", "Bordeaux rouge 2020"),
            vocabulary = customVocab
        )
        assertWithMessage("La lettre isolée 'B' doit être écartée mais le chiffre '5' conservé (L161)")
            .that(result)
            .containsExactly("5", "Bordeaux rouge 2020")
            .inOrder()
    }
}
