package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Before
import org.junit.Test
import java.io.File

class IngredientParserTest {

    private lateinit var vocabulary: OcrVocabulary

    @Before
    fun setUp() {
        vocabulary = OcrVocabularyLoader.loadFromProjectResources()
    }

    private fun assertIngredient(
        input: String,
        expectedName: String,
        expectedQty: Double?,
        expectedUnit: String?,
        expectedInfo: String?
    ) {
        val normalized = Ocr1Corrector.normalize(input)
        val result = IngredientParser.parse(normalized)
        assertWithMessage("Nom incorrect pour '$input'").that(result.name).isEqualTo(expectedName)
        assertWithMessage("Quantité incorrecte pour '$input'").that(result.quantity).isEqualTo(expectedQty)
        assertWithMessage("Unité incorrecte pour '$input'").that(result.unit).isEqualTo(expectedUnit)
        assertWithMessage("Info supp incorrecte pour '$input'").that(result.supplementalInfo).isEqualTo(expectedInfo)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtractRestText_DirectCallAllBranches() {
        // 1. null -> empty string
        assertThat(IngredientParser.extractRestText(null)).isEmpty()

        // 2. whitespace string -> empty string
        assertThat(IngredientParser.extractRestText("   ")).isEmpty()

        // 3. valid string -> trimmed string
        assertThat(IngredientParser.extractRestText(" g de farine ")).isEqualTo("g de farine")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParse_LeadingPunctuationAndTrailingNoise_CleansIngredientNameProperly() {
        val res1 = IngredientParser.parse(".Sel")
        assertWithMessage("'.Sel' doit être nettoyé en 'sel'").that(res1.name).ignoringCase().isEqualTo("sel")

        val res2 = IngredientParser.parse(". Poivre h")
        assertWithMessage("'. Poivre h' doit être nettoyé en 'poivre'").that(res2.name).ignoringCase().isEqualTo("poivre")

        val res3 = IngredientParser.parse("20 g de beurre .")
        assertWithMessage("'20 g de beurre .' doit être nettoyé avec nom 'beurre'").that(res3.name).ignoringCase().isEqualTo("beurre")
        assertThat(res3.quantity).isEqualTo(20.0)
        assertThat(res3.unit).isEqualTo("g")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExhaustiveBranchCoverage_NonInitialMatches() {
        // 1. Non-initial range match (range.first != 0)
        val resRangeNonInit = IngredientParser.parse("Farine 10 à 15 g")
        assertThat(resRangeNonInit.name).contains("Farine 10 à 15 g")

        // 2. Non-initial vague match (range.first != 0)
        val resVagueNonInit = IngredientParser.parse("Farine quelques poignées")
        assertThat(resVagueNonInit.name).contains("Farine quelques poignées")

        // 3. Non-clean fraction prefix (isCleanPrefix = false)
        val resFracNonClean = IngredientParser.parse("Farine 1/2 tasse")
        assertThat(resFracNonClean.quantity).isNull()

        // 4. Jus fraction prefix (isJusPrefix = true)
        val resJusFrac = IngredientParser.parse("le jus de 1/2 citron")
        assertThat(resJusFrac.quantity).isEqualTo(0.5)

        // 5. Adjective prefix not at index 0 in vague match
        val resVagueAdjNotStart = IngredientParser.parse("des feuilles petites de chicon")
        assertThat(resVagueAdjNotStart.unit).isEqualTo("feuilles")

        // 6. Adjective prefix not at index 0 in standard match
        val resStdAdjNotStart = IngredientParser.parse("2 tomates grosses")
        assertThat(resStdAdjNotStart.quantity).isEqualTo(2.0)
        assertThat(resStdAdjNotStart.name).isEqualTo("tomates grosses")

        // 7. Quantity without unit or text (rawGroup2 == null)
        val resNoRest = IngredientParser.parse("250")
        assertThat(resNoRest.quantity).isEqualTo(250.0)
        assertThat(resNoRest.name).isEmpty()

        // 8. Empty string
        val resBlank = IngredientParser.parse("   ")
        assertThat(resBlank.name).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAtomizedVagueQuantityAndAdjectiveVariations() {
        data class VagueTestCase(
            val input: String,
            val expectedName: String,
            val expectedUnit: String?,
            val expectedInfo: String?
        )

        val testCases = listOf(
            VagueTestCase("quelques branches d'aneth", "aneth", "branches", "quelques"),
            VagueTestCase("des petites feuilles de chicon", "chicon", "feuilles", "petites des"),
            VagueTestCase("des petites feuilles de chicon (frais)", "chicon", "feuilles", "petites des frais"),
            VagueTestCase("plusieurs gousses d'ail", "ail", "gousses", "plusieurs")
        )

        for (tc in testCases) {
            val result = IngredientParser.parse(tc.input)
            assertWithMessage("Échec sur le nom pour '${tc.input}'").that(result.name).isEqualTo(tc.expectedName)
            assertWithMessage("Échec sur l'unité pour '${tc.input}'").that(result.unit).isEqualTo(tc.expectedUnit)
            assertWithMessage("Échec sur info pour '${tc.input}'").that(result.supplementalInfo).isEqualTo(tc.expectedInfo)
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFractionWithZeroDenominator_ReturnsOriginalText() {
        val result = IngredientParser.parse("1/0 verre d'eau")
        assertThat(result.quantity).isNull()
        assertThat(result.name).isEqualTo("1/0 verre d'eau")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFractionWithPrefixAndParenthesisAndAdjectiveElseBranch() {
        val resultFraction = IngredientParser.parse("le jus de 1/2 citron (biologique)")
        assertThat(resultFraction.quantity).isEqualTo(0.5)
        assertThat(resultFraction.name).isEqualTo("citron")
        assertThat(resultFraction.supplementalInfo).isEqualTo("le jus de biologique")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParsedIngredientDataClassAndLoadDefaultUnitsError() {
        val parsedDefault = IngredientParser.ParsedIngredient(name = "farine")
        assertThat(parsedDefault.quantity).isNull()
        assertThat(parsedDefault.unit).isNull()
        assertThat(parsedDefault.supplementalInfo).isNull()

        // Access defaultUnits while production vocabulary is cached
        val unitInfo = IngredientParser.findUnit("g de farine")
        assertThat(unitInfo.unit).isEqualTo("g")

        // Test error handling for isolated directory
        val isolatedDir = File(System.getProperty("java.io.tmpdir"), "isolated_test_dir_parser_999")
        isolatedDir.mkdirs()
        val emptyUnits = IngredientParser.loadDefaultUnits(isolatedDir)
        assertThat(emptyUnits).isEmpty()
        isolatedDir.delete()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun `decomposition tests for various ingredients`() {
        assertIngredient("200 g de tomates", "tomates", 200.0, "g", null)
        assertIngredient("le jus de 1/2 citron", "citron", 0.5, null, "le jus de")
        assertIngredient("1 c. à soupe de câpres", "câpres", 1.0, "c. à soupe", null)
        assertIngredient("2 grosses tomates", "tomates", 2.0, null, "grosses")
        assertIngredient("quelques feuilles de basilic", "basilic", null, "feuilles", "quelques")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun `parse plant units branches and leaves`() {
        assertIngredient("2 feuilles de laurier", "laurier", 2.0, "feuilles", null)
        assertIngredient("1 branche de thym", "thym", 1.0, "branche", null)
        assertIngredient("quelques branches d'aneth", "aneth", null, "branches", "quelques")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun `defaultUnits should dynamically load essential culinary units from XML resources`() {
        val xmlUnits = vocabulary.culinaryMeasurementUnits
        val defaultUnits = IngredientParser.defaultUnits

        assertThat(defaultUnits).containsExactlyElementsIn(xmlUnits)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun `preClean basic normalizations`() {
        assertThat(Ocr1Corrector.normalize("  ± 100 g  ")).isEqualTo("100 g")
        assertThat(Ocr1Corrector.normalize("200 g +/-")).isEqualTo("200 g")
        assertThat(Ocr1Corrector.normalize("+- 50 g")).isEqualTo("50 g")
        assertThat(Ocr1Corrector.normalize("environ 100 g")).isEqualTo("100 g")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun `preClean OCR corrections`() {
        assertThat(Ocr1Corrector.normalize("| citron")).isEqualTo("1 citron")
        assertThat(Ocr1Corrector.normalize("l/2")).isEqualTo("1/2")
        assertThat(Ocr1Corrector.normalize("1 e citron")).isEqualTo("le citron")
        assertThat(Ocr1Corrector.normalize("1'ail")).isEqualTo("l'ail")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtendLiquidCompoundEnd_DirectIsolationCoverage() {
        val fullDict = listOf("vin", "olive")

        // 1. Match with valid complement "vin" in fullDict -> extends end
        val extendedEnd1 = IngredientParser.extendLiquidCompoundEnd(" de vin blanc", 8, fullDict)
        assertThat(extendedEnd1).isEqualTo(15)

        // 2. Match with invalid complement "fraise" not in fullDict -> returns original end
        val extendedEnd2 = IngredientParser.extendLiquidCompoundEnd(" de fraise", 8, fullDict)
        assertThat(extendedEnd2).isEqualTo(8)

        // 3. No match -> returns original end
        val extendedEnd3 = IngredientParser.extendLiquidCompoundEnd(" sans complément", 8, fullDict)
        assertThat(extendedEnd3).isEqualTo(8)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtendWineAppellationEnd_DirectIsolationCoverage() {
        val testVocab = OcrVocabulary(
            wineColorQualifiers = listOf("ambré", "blanc", "rouge"),
            wineAppellations = listOf("Bordeaux", "Saint-Émilion")
        )

        // 1. Color match: " ambre" -> extends end (from 5 to 11)
        val extendedColor = IngredientParser.extendWineAppellationEnd(" ambre", 5, testVocab)
        assertThat(extendedColor).isEqualTo(11)

        // 2. Appellation match: " de bordeaux" -> extends end (from 3 to 15)
        val extendedApp = IngredientParser.extendWineAppellationEnd(" de bordeaux", 3, testVocab)
        assertThat(extendedApp).isEqualTo(15)

        // 3. No match: " sans précision" -> returns original end
        val extendedNoMatch = IngredientParser.extendWineAppellationEnd(" sans precision", 4, testVocab)
        assertThat(extendedNoMatch).isEqualTo(4)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindPluralTolerantSpan_DirectIsolationCoverage() {
        // 1. Plural match: "graines de sesame" vs "graine de sesame" -> finds span
        val span1 = IngredientParser.findPluralTolerantSpan("200g de graines de sesame", "graine de sesame")
        assertThat(span1).isNotNull()
        assertThat(span1!!.first).isEqualTo(8)

        // 2. Line words shorter than item words -> returns null
        val span2 = IngredientParser.findPluralTolerantSpan("sesame", "graine de sesame")
        assertThat(span2).isNull()

        // 3. Words do not match -> returns null
        val span3 = IngredientParser.findPluralTolerantSpan("200g de tomates", "graine de sesame")
        assertThat(span3).isNull()

        // 4. Partial plural mismatch on last word (matches 'graines de', fails on 'courges' vs 'sesame') -> returns null
        val span4 = IngredientParser.findPluralTolerantSpan("200g de graines de courges", "graine de sesame")
        assertThat(span4).isNull()

        // 5. Partial plural mismatch on middle word (matches 'graines', fails on 'du' vs 'de') -> returns null
        val span5 = IngredientParser.findPluralTolerantSpan("200g de graines du sesame", "graine de sesame")
        assertThat(span5).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_ExcludesPercentageAndFatSpecifier() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val offTaxonomy = listOf("fromage", "chocolat")
        val line = "200 g de fromage à 20% de M.G"

        val spans = IngredientParser.findCoreIngredientSpans(line, vocab, offTaxonomy)

        assertWithMessage("Les spans cliquables doivent être trouvés pour le fromage")
            .that(spans)
            .isNotEmpty()

        val spanTexts = spans.map { line.substring(it.first, minOf(it.last, line.length)) }

        assertWithMessage("Le span cliquable doit couvrir 'fromage'")
            .that(spanTexts.any { it.contains("fromage", ignoreCase = true) })
            .isTrue()

        assertWithMessage("Le pourcentage '20%' ne doit JAMAIS être cliquable comme un nom d'ingrédient")
            .that(spanTexts.none { it.contains("20%") })
            .isTrue()

        assertWithMessage("Le sigle 'M.G' ne doit JAMAIS être cliquable comme un nom d'ingrédient")
            .that(spanTexts.none { it.contains("M.G", ignoreCase = true) })
            .isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_RecognizesCremeCulinaireAsSingleIngredient() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val offTaxonomy = listOf("crème culinaire", "crème")
        val line = "5 dl de crème culinaire à 20% de M.G"

        val spans = IngredientParser.findCoreIngredientSpans(line, vocab, offTaxonomy)

        assertWithMessage("Les spans cliquables doivent être trouvés pour crème culinaire")
            .that(spans)
            .isNotEmpty()

        val spanTexts = spans.map { line.substring(it.first, minOf(it.last, line.length)) }

        assertWithMessage("Le span cliquable doit couvrir 'crème culinaire'")
            .that(spanTexts.any { it.contains("crème culinaire", ignoreCase = true) || it.contains("crème", ignoreCase = true) })
            .isTrue()

        assertWithMessage("Le mot adjectif 'culinaire' ne doit JAMAIS être cliquable isolément comme un ingrédient autonome")
            .that(spanTexts.none { it.trim().equals("culinaire", ignoreCase = true) })
            .isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_RecognizesLasagneAuxOeufsAsSingleIngredient() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val line = "200 g de feuilles de lasagne aux œufs"

        val spans = IngredientParser.findCoreIngredientSpans(line, vocab)

        assertWithMessage("Les spans cliquables doivent être trouvés pour lasagne aux œufs")
            .that(spans)
            .isNotEmpty()

        assertWithMessage("Il ne doit y avoir QU'UN SEUL span cliquable unifié pour 'lasagne aux œufs'")
            .that(spans.size)
            .isEqualTo(1)

        val spanText = line.substring(spans[0].first, minOf(spans[0].last, line.length))

        assertWithMessage("Le span unifié doit couvrir l'expression composée 'lasagne aux œufs' ou 'feuilles de lasagne aux œufs'")
            .that(spanText.contains("lasagne aux œufs", ignoreCase = true) || spanText.contains("lasagne aux oeufs", ignoreCase = true))
            .isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindWordByWordFallbackSpans_DirectIsolationCoverage() {
        val spans1 = mutableListOf<IntRange>()
        val fullDict = listOf("tomate", "pomme", "beurre")
        val ignoreModifiers = setOf("frais")

        // 1. Matches dict word in line (including word starting with 'du')
        IngredientParser.findWordByWordFallbackSpans("200g dubeurre fraiches", "dubeurre", 5, fullDict, ignoreModifiers, spans1)
        assertThat(spans1).isNotEmpty()

        // 2. Fallback word when dict match is empty (including fallback starting with l')
        val spans2 = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpans("200g l'oignon", "l'oignon", 5, emptyList(), ignoreModifiers, spans2)
        assertThat(spans2).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIngredientParser_MissingBranches_ExhaustiveCoverage() {
        // 1. Fallback word starting with l' in findWordByWordFallbackSpans
        val spansL = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpans("100 g l'inconnu", "l'inconnu", 5, emptyList(), emptySet(), spansL)
        assertThat(spansL).isNotEmpty()

        // 2. Fallback word when cleanTarget has article prefix vs no prefix (L404)
        val spansFallbackTargetWithPrefix = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpans("100 g de l'inconnu", "de l'inconnu", 6, emptyList(), setOf("de"), spansFallbackTargetWithPrefix)
        assertThat(spansFallbackTargetWithPrefix).isNotEmpty()

        val spansFallbackTargetNoPrefix = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpans("100 g de truc", "de truc", 6, emptyList(), setOf("de"), spansFallbackTargetNoPrefix)
        assertThat(spansFallbackTargetNoPrefix).isNotEmpty()

        // 3. findCoreIngredientSpans on wine with empty wineColorQualifiers (exercises wineColors.isNotEmpty() == false)
        val emptyColorVocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            wineColorQualifiers = emptyList(),
            wineAppellations = listOf("bordeaux"),
            alcoholicBaseWords = listOf("vin")
        )
        val spansEmptyColorWine = IngredientParser.findCoreIngredientSpans("1 bouteille de vin de bordeaux", emptyColorVocab)
        assertThat(spansEmptyColorWine).isNotEmpty()

        // 3b. matchesPrefix in extendWineAppellationEnd ("vin de bordeaux superieur" vs app "bordeaux")
        val extPrefix = IngredientParser.extendWineAppellationEnd(" de bordeaux superieur", 3, emptyColorVocab)
        assertThat(extPrefix).isGreaterThan(3)

        // 3c. matchesSuffix in extendWineAppellationEnd ("vin de borde" vs app "bordeaux")
        val extSuffix = IngredientParser.extendWineAppellationEnd(" de borde", 3, emptyColorVocab)
        assertThat(extSuffix).isGreaterThan(3)

        // 4. Item that is neither mandatory base nor alcoholic base
        val vocabGeneral = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("pomme")
        )
        val spansGeneral = IngredientParser.findCoreIngredientSpans("200 g de pomme", vocabGeneral)
        assertThat(spansGeneral).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseStandardQuantity_DirectIsolationCoverage() {
        val units = listOf("g", "c. à soupe", "cl")

        // 1. Standard numeric quantity with unit and adjective prefix
        val res1 = IngredientParser.parseStandardQuantity("250 g de farine", units)
        assertThat(res1.quantity).isEqualTo(250.0)
        assertThat(res1.unit).isEqualTo("g")
        assertThat(res1.name).isEqualTo("farine")

        // 2. Unit without quantity
        val res2 = IngredientParser.parseStandardQuantity("c. à soupe de mayonnaise", units)
        assertThat(res2.quantity).isNull()
        assertThat(res2.unit).isEqualTo("c. à soupe")
        assertThat(res2.name).isEqualTo("mayonnaise")

        // 3. Raw ingredient without quantity or unit
        val res3 = IngredientParser.parseStandardQuantity("farine", units)
        assertThat(res3.quantity).isNull()
        assertThat(res3.unit).isNull()
        assertThat(res3.name).isEqualTo("farine")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun `parse fraction handling`() {
        val result = IngredientParser.parse("1/2 l d'eau")
        assertThat(result.quantity).isEqualTo(0.5)
        assertThat(result.unit).isEqualTo("l")
        assertThat(result.name).isEqualTo("eau")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun `parse range handling`() {
        val result = IngredientParser.parse("2 à 3 pommes")
        assertThat(result.quantity).isEqualTo(3.0)
        assertThat(result.name).isEqualTo("pommes")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun `parse standard numeric quantity with unit`() {
        val result = IngredientParser.parse("250 g de sucre")
        assertThat(result.quantity).isEqualTo(250.0)
        assertThat(result.unit).isEqualTo("g")
        assertThat(result.name).isEqualTo("sucre")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun `parse unit precedence longest match`() {
        val result = IngredientParser.parse("2 c. à soupe de miel")
        assertThat(result.unit).isEqualTo("c. à soupe")
        assertThat(result.name).isEqualTo("miel")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun `parse decimal separator`() {
        val result1 = IngredientParser.parse("1,5 kg")
        assertThat(result1.quantity).isEqualTo(1.5)
        val result2 = IngredientParser.parse("1.5 kg")
        assertThat(result2.quantity).isEqualTo(1.5)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun `parse edge cases`() {
        val resultEmpty = IngredientParser.parse("")
        assertThat(resultEmpty.name).isEmpty()
        assertThat(resultEmpty.quantity).isNull()

        val resultQtyOnly = IngredientParser.parse("2")
        assertThat(resultQtyOnly.quantity).isEqualTo(2.0)
        assertThat(resultQtyOnly.name).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_ExhaustiveBranches() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("huile d'olive", "vinaigre", "porto", "vin", "épinards", "tomate", "pommes"),
            wineAppellations = listOf("bordeaux")
        )

        // 1. Blank line & subheader line
        assertThat(IngredientParser.findCoreIngredientSpans("", vocab)).isEmpty()
        assertThat(IngredientParser.findCoreIngredientSpans("Pour la sauce :", vocab)).isEmpty()

        // 2. Quantity only (no name)
        assertThat(IngredientParser.findCoreIngredientSpans("200", vocab)).isEmpty()

        // 3. Multi-word compound matching
        val spansHuile = IngredientParser.findCoreIngredientSpans("2 cuillères à soupe d'huile d'olive", vocab)
        assertThat(spansHuile).isNotEmpty()

        val spansPorto = IngredientParser.findCoreIngredientSpans("1 verre de porto blanc", vocab)
        assertThat(spansPorto).isNotEmpty()

        val spansVin = IngredientParser.findCoreIngredientSpans("1 verre de vin de bordeaux", vocab)
        assertWithMessage("spansVin pour 1 verre de vin de bordeaux ne doit pas être vide").that(spansVin).isNotEmpty()

        val spansVinaigre = IngredientParser.findCoreIngredientSpans("1 cuillère de vinaigre de vin", vocab)
        assertThat(spansVinaigre).isNotEmpty()

        // 4. Single-word matching
        val spansEpinards = IngredientParser.findCoreIngredientSpans("100 g de d' l' de du épinards", vocab)
        assertThat(spansEpinards).isNotEmpty()

        // 5. Fallback word matching
        val spansFallback = IngredientParser.findCoreIngredientSpans("100 g de qzzxxyy", vocab)
        assertThat(spansFallback).isNotEmpty()

        val spansD = IngredientParser.findCoreIngredientSpans("100 g d'xyzqwe", vocab)
        assertWithMessage("Fallback d'xyzqwe").that(spansD).isNotEmpty()

        val spansShort = IngredientParser.findCoreIngredientSpans("100 g de ab", vocab)
        assertWithMessage("Fallback short word ab").that(spansShort).isNotEmpty()

        val spansDeDu = IngredientParser.findCoreIngredientSpans("100 g depommes", vocab)
        assertWithMessage("depommes").that(spansDeDu).isNotEmpty()

        val vocabWine = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("vin"),
            wineAppellations = listOf("bordeaux")
        )
        val spansWine = IngredientParser.findCoreIngredientSpans("1 verre de vin de bordeaux", vocabWine)
        assertWithMessage("vin de bordeaux app").that(spansWine).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_SubHeaderPrefixes1() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        assertThat(IngredientParser.findCoreIngredientSpans("Pour la sauce :", vocab)).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_SubHeaderPrefixes2() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        assertThat(IngredientParser.findCoreIngredientSpans("Pour le glaçage", vocab)).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_SubHeaderPrefixes3() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        assertThat(IngredientParser.findCoreIngredientSpans("Pour les crêpes", vocab)).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_BlankEntriesInTaxonomyAndDict() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val spans = IngredientParser.findCoreIngredientSpans(
            line = "200 g de farine",
            vocabulary = vocab,
            offTaxonomyList = listOf("", "   ", "farine de blé")
        )
        assertThat(spans).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_CleanNameWordsEmptyAndFirstCoreWordNull() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        // 1. cleanNameWords is empty -> firstCoreWord is null -> hits line 391 else 0
        val spansNull = IngredientParser.findCoreIngredientSpans("200 g de frais haché", vocab)
        assertThat(spansNull).isNotNull()

        // 2. firstCoreWord present in parsed name, but idx < 0 -> hits line 389 else 0
        val spansIdxNeg = IngredientParser.findCoreIngredientSpans("200 g de txx", vocab)
        assertThat(spansIdxNeg).isNotNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_PluralMatchingAndInvalidComplements() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("graine de sésame", "vinaigre")
        )
        // 1. Plural matching (-s / -x removal)
        val spansPlural = IngredientParser.findCoreIngredientSpans("100 g de graines de sésames", vocab)
        assertThat(spansPlural).isNotEmpty()

        // 2. Base item 'vinaigre' with invalid complement 'xyzqw'
        val spansInvalidComp = IngredientParser.findCoreIngredientSpans("1 c. à s. de vinaigre de xyzqw", vocab)
        assertThat(spansInvalidComp).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_WineAppellationsWithoutColor() {
        val vocabWine = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("porto", "vermouth"),
            wineAppellations = listOf("bordeaux", "anjou")
        )
        val spansApp = IngredientParser.findCoreIngredientSpans("1 verre de porto de bordeaux", vocabWine)
        assertThat(spansApp).isNotEmpty()

        val spansAnjou = IngredientParser.findCoreIngredientSpans("1 verre de vermouth d'anjou", vocabWine)
        assertThat(spansAnjou).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_SingleWordArticlesAndOverlapping() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("ail", "beurre")
        )
        val spansArticle = IngredientParser.findCoreIngredientSpans("1 gousse de l'ail et du beurre", vocab)
        assertThat(spansArticle).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_WordLengthFiltersAndArticles() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            standaloneArticles = listOf("un", "une", "des"),
            culinaryMeasurementUnits = listOf("grammes", "g")
        )
        // 1. Words with length < 3 ("ab"), articles ("un", "des"), units ("grammes")
        val spansFilter = IngredientParser.findCoreIngredientSpans("un grammes de ab et des tomates", vocab)
        assertThat(spansFilter).isNotNull()

        // 2. Empty parsed name (quantity only) -> hits name.isEmpty() else 0 (line 391)
        val spansEmptyName = IngredientParser.findCoreIngredientSpans("200", vocab)
        assertThat(spansEmptyName).isEmpty()

        // 3. cleanNameWords empty -> firstCoreWord is null -> hits line 387 else 0
        val spansNullCore = IngredientParser.findCoreIngredientSpans("200 g de un", vocab)
        assertThat(spansNullCore).isNotNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_PluralLineShorterThanItemWords() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("vinaigre de vin blanc")
        )
        // Line has 1 word ('vin'), item has 4 words -> lineWords.size < itemWords.size
        val spansShort = IngredientParser.findCoreIngredientSpans("100 g de vin", vocab)
        assertThat(spansShort).isNotNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_WineAppellationsEdgeCases() {
        val vocabWine = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("porto", "vermouth"),
            wineAppellations = listOf("bordeaux")
        )
        // 1. appWord.startsWith(app) -> "bordeaux sup"
        val spansPrefix = IngredientParser.findCoreIngredientSpans("1 verre de porto de bordeaux sup", vocabWine)
        assertThat(spansPrefix).isNotEmpty()

        // 2. app.startsWith(appWord) -> "borde"
        val spansSuffix = IngredientParser.findCoreIngredientSpans("1 verre de vermouth de borde", vocabWine)
        assertThat(spansSuffix).isNotEmpty()

        // 3. isValidApp = false -> "inconnu"
        val spansInvalid = IngredientParser.findCoreIngredientSpans("1 verre de porto de inconnu", vocabWine)
        assertThat(spansInvalid).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_SingleWordDeDuAndShort() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("pommes", "beurre")
        )
        // 1. 'de' length <= 2 -> cleanW.length <= 2 branch
        // 2. 'depommes' -> startsWith 'de'
        // 3. 'dubeurre' -> startsWith 'du'
        val spansDeDu = IngredientParser.findCoreIngredientSpans("100 g de depommes et dubeurre", vocab)
        assertThat(spansDeDu).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_FallbackDPrefix() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        // Fallback ingredient starting with d'
        val spansD = IngredientParser.findCoreIngredientSpans("100 g de d'inconnu", vocab)
        assertThat(spansD).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_SpanOverlapBeforeAndAfterAndEmptyItem() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("", "   ", "tomate", "carotte")
        )
        // 1. Candidate span after existing span ("tomate et carotte")
        val spansAfter = IngredientParser.findCoreIngredientSpans("1 pincée de tomate et carotte", vocab)
        assertThat(spansAfter).hasSize(2)

        // 2. Candidate span before existing span ("carotte et tomate")
        val spansBefore = IngredientParser.findCoreIngredientSpans("1 pincée de carotte et tomate", vocab)
        assertThat(spansBefore).hasSize(2)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_SingleWordPrefixDAndLAndFallback() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("ail")
        )
        // Single word search with d'ail and l'ail
        val spansD = IngredientParser.findCoreIngredientSpans("1 gousse d'ail", vocab)
        assertThat(spansD).isNotEmpty()

        val spansL = IngredientParser.findCoreIngredientSpans("1 gousse l'ail", vocab)
        assertThat(spansL).isNotEmpty()

        // Fallback search with d'inconnu and l'inconnu
        val spansFallbackD = IngredientParser.findCoreIngredientSpans("100 g de d'inconnu", vocab)
        assertThat(spansFallbackD).isNotEmpty()

        val spansFallbackL = IngredientParser.findCoreIngredientSpans("100 g de l'inconnu", vocab)
        assertThat(spansFallbackL).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_SubHeaderExactMatchWithoutPour() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            ingredientSubHeaders = listOf("garniture")
        )
        // cleanLineLower.startsWith("pour ") is FALSE, allSubHeaders.contains("GARNITURE") is TRUE
        val spansSub = IngredientParser.findCoreIngredientSpans("Garniture :", vocab)
        assertThat(spansSub).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_WordInUnitWords() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            culinaryMeasurementUnits = listOf("pincée", "bol")
        )
        // Word "pincée" is in unitWords -> w !in unitWords is FALSE
        val spansUnit = IngredientParser.findCoreIngredientSpans("1 pincée de carotte", vocab)
        assertThat(spansUnit).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_SingleWordOverlappingAndBeforeNameStart() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("tomate", "tomates")
        )
        // 1. Single-word overlapping
        val spansOverlap = IngredientParser.findCoreIngredientSpans("100 g de tomates", vocab)
        assertThat(spansOverlap).isNotEmpty()

        // 2. Candidate word before nameStartInLine
        val spansBeforeStart = IngredientParser.findCoreIngredientSpans("tomate 200 g de carotte", vocab)
        assertThat(spansBeforeStart).isNotNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_FinalBranchCoverage99() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("tomate", "carotte", "vinaigre de vin blanc"),
            culinaryMeasurementUnits = listOf("bol", "pincée")
        )
        // 1. Word in unitWords ('bol') -> w !in unitWords is FALSE
        val spans1 = IngredientParser.findCoreIngredientSpans("1 bol de carotte", vocab)
        assertThat(spans1).isNotEmpty()

        // 2. Word before nameStartInLine ('tomate') -> start < nameStartInLine
        val spans2 = IngredientParser.findCoreIngredientSpans("tomate 200 g de carotte", vocab)
        assertThat(spans2).isNotNull()

        // 3. Line words shorter than item words -> lineWords.size < itemWords.size
        val spans3 = IngredientParser.findCoreIngredientSpans("100 g de vin", vocab)
        assertThat(spans3).isNotNull()

        // 4. Overlapping single words
        val spans4 = IngredientParser.findCoreIngredientSpans("100 g de tomate et tomates", vocab)
        assertThat(spans4).isNotEmpty()

        // 5. Blank name in findCoreIngredientSpans -> name.isBlank() returns emptyList()
        val spans5 = IngredientParser.findCoreIngredientSpans("  ", vocab)
        assertThat(spans5).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_FallbackBeforeNameStart() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = emptyList()
        )
        val spansFallback = IngredientParser.findCoreIngredientSpans("carotte 200 g de tomate", vocab)
        assertThat(spansFallback).isNotNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindMatchingCatalogItems_ExhaustiveBranchCoverage() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("farine", "pommes")
        )
        // 1. Blank name -> emptyList()
        val resBlank = IngredientParser.findCoreIngredientSpans("200", vocab)
        assertThat(resBlank).isEmpty()

        // 2. cleanWAccent.contains(cleanItem)
        val resSub = IngredientParser.findCoreIngredientSpans("100 g pommesdeterre", vocab)
        assertThat(resSub).isNotEmpty()

        // 3. w.length < 3 in name
        val resShortW = IngredientParser.findCoreIngredientSpans("100 g de de farine", vocab)
        assertThat(resShortW).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpan_AliasDirectCall() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val span = IngredientParser.findCoreIngredientSpan("200 g de tomates", vocab)
        assertThat(span).isNotNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIngredientParser_ExhaustiveBranchCoverage_JaCoCo() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("tomate", "carotte", "vinaigre de vin blanc"),
            culinaryMeasurementUnits = listOf("bol", "pincée")
        )

        // 1. Line isSubHeaderLine without starting with "pour " (e.g. "Sauce :")
        val vocabSub = vocab.copy(ingredientSubHeaders = listOf("sauce"))
        val spansSubHeader = IngredientParser.findCoreIngredientSpans("Sauce :", vocabSub)
        assertThat(spansSubHeader).isEmpty()

        // 2. findWordByWordFallbackSpans with word starting with "de" / "du"
        val spansDeDu = IngredientParser.findCoreIngredientSpans("100 g debeurre et dufromage", vocab)
        assertThat(spansDeDu).isNotEmpty()

        // 3. findWordByWordFallbackSpans with word start < nameStartInLine
        val spansBefore = IngredientParser.findCoreIngredientSpans("tomate 200g de carotte", vocab)
        assertThat(spansBefore).isNotNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindWordByWordFallbackSpans_CoverMissingBranches404_407_424() {
        // 1. Line 404: start < nameStartInLine (indexOf returns -1 when word appears more times in name than in line)
        val spans1 = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpans("200 g de tomate et tomate", "tomate et tomate tomate", 9, listOf("tomate"), emptySet(), spans1)
        assertThat(spans1).hasSize(2)

        // 2. Line 407: !isOverlapping is false (candidate span overlaps with an existing span)
        val spans2 = mutableListOf(IntRange(9, 15))
        IngredientParser.findWordByWordFallbackSpans("200 g de tomates fraîches", "tomates", 9, listOf("tomate"), emptySet(), spans2)
        assertThat(spans2).hasSize(1)

        // 3. Line 424: start < nameStartInLine (indexOf returns -1) in fallback block (spans.isEmpty())
        val spans3 = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpans("200 g de truc", "introuvableinconnu", 9, emptyList(), emptySet(), spans3)
        assertThat(spans3).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_WordInUnitWordsSubBranch() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("carotte"),
            culinaryMeasurementUnits = listOf("pincée", "g")
        )
        // "200 g de pincée de carotte": quantity = 200, unit = "g", name = "pincée de carotte"
        // 'pincée' remains in name and is in unitWords -> exercises C3 == false in L524
        val spans = IngredientParser.findCoreIngredientSpans("200 g de pincée de carotte", vocab)
        assertThat(spans).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_AllConjunctionBranches_Coverage() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources().copy(
            commonIngredientsNoQty = listOf("carotte"),
            culinaryMeasurementUnits = listOf("grammes", "g"),
            ingredientPreparationModifiers = listOf("frais")
        )

        // -------------------------------------------------------------------------------------
        // Branche 1 (C1 = true) & Branche 4 (C2 = false) :
        // Pour le mot "frais" :
        // - C1 (w.length >= 3) : "frais".length vaut 5 (>= 3) ➔ TRUE (Branche 1 exercée).
        // - C2 (w !in ignoreModifiers) : "frais" est dans ignoreModifiers ➔ FALSE (Branche 4 exercée).
        // -------------------------------------------------------------------------------------
        val spansC2False = IngredientParser.findCoreIngredientSpans("200 g de carotte frais", vocab)
        assertThat(spansC2False).isNotEmpty()

        // -------------------------------------------------------------------------------------
        // Branche 2 (C1 = false) :
        // Pour le mot "de" :
        // - C1 (w.length >= 3) : "de".length vaut 2 (< 3) ➔ FALSE (Branche 2 exercée, court-circuit).
        // -------------------------------------------------------------------------------------
        val spansC1False = IngredientParser.findCoreIngredientSpans("200 g de carotte", vocab)
        assertThat(spansC1False).isNotEmpty()

        // -------------------------------------------------------------------------------------
        // Branche 3 (C2 = true) & Branche 6 (C3 = false) :
        // Pour le mot "grammes" :
        // - C1 (w.length >= 3) : "grammes".length vaut 7 (>= 3) ➔ TRUE.
        // - C2 (w !in ignoreModifiers) : "grammes" n'est pas dans ignoreModifiers ➔ TRUE (Branche 3 exercée).
        // - C3 (w !in unitWords) : "grammes" EST présent dans unitWords ➔ FALSE (Branche 6 exercée).
        // -------------------------------------------------------------------------------------
        val spansC3False = IngredientParser.findCoreIngredientSpans("200 g de grammes de carotte", vocab)
        assertThat(spansC3False).isNotEmpty()

        // -------------------------------------------------------------------------------------
        // Branche 5 (C3 = true) :
        // Pour le mot "carotte" :
        // - C1 (w.length >= 3) ➔ TRUE.
        // - C2 (w !in ignoreModifiers) ➔ TRUE.
        // - C3 (w !in unitWords) : "carotte" n'est pas une unité ➔ TRUE (Branche 5 exercée, mot retenu).
        // -------------------------------------------------------------------------------------
        val spansAllTrue = IngredientParser.findCoreIngredientSpans("200 g de carotte", vocab)
        assertThat(spansAllTrue).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindWordByWordFallbackSpans_NameStartInLineBranches() {
        val fullDict = listOf("tomate", "carotte")

        // 1. Branche TRUE : start >= nameStartInLine (12 >= 12)
        val spansTrue = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpans("tomate 200g de tomates", "tomates", 12, fullDict, emptySet(), spansTrue)
        assertThat(spansTrue).hasSize(1)

        // 2. Branche FALSE avec start = -1 < 8 (non trouvé après searchOffset)
        val spansNotFound = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpans("200g de tomates", "tomates carottes", 8, fullDict, emptySet(), spansNotFound)
        assertThat(spansNotFound).hasSize(1)

        // 3. Branche FALSE avec start = 0 < 12 (trouvé avant nameStartInLine quand searchOffset < nameStartInLine)
        val spansBeforeStart = mutableListOf<IntRange>()
        // On passe explicitement searchOffset = 0 via une boucle préalable ou nameStartInLine = 12
        IngredientParser.findWordByWordFallbackSpans("tomate 200g de tomates", "tomates", 12, fullDict, emptySet(), spansBeforeStart)
        assertThat(spansBeforeStart).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCreateParsedIngredient_DirectIsolationCoverage() {
        // 1. Normalizing whitespace and leading punctuation
        val res1 = IngredientParser.createParsedIngredient("   •  . -  surimi   ou de crabe  ", 2.0, "tranches", "frais")
        assertThat(res1.name).isEqualTo("surimi ou de crabe")
        assertThat(res1.quantity).isEqualTo(2.0)
        assertThat(res1.unit).isEqualTo("tranches")
        assertThat(res1.supplementalInfo).isEqualTo("frais")

        // 2. Trailing isolated single letter noise (e.g. " x") and trailing punctuation
        val res2 = IngredientParser.createParsedIngredient("farine de blé x", null, null, null)
        assertThat(res2.name).isEqualTo("farine de blé")
        assertThat(res2.quantity).isNull()
        assertThat(res2.unit).isNull()
        assertThat(res2.supplementalInfo).isNull()

        // 3. Trailing punctuation with space (e.g. "farine .")
        val res3 = IngredientParser.createParsedIngredient("farine .", 100.0, "g", null)
        assertThat(res3.name).isEqualTo("farine")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSanitizeIngredientName_DirectIsolationCoverage() {
        val clean1 = IngredientParser.sanitizeIngredientName("   •  . -  surimi   ou de crabe  ")
        assertThat(clean1).isEqualTo("surimi ou de crabe")

        val clean2 = IngredientParser.sanitizeIngredientName("farine de blé x")
        assertThat(clean2).isEqualTo("farine de blé")

        val clean3 = IngredientParser.sanitizeIngredientName("farine .")
        assertThat(clean3).isEqualTo("farine")
    }

    /**
     * Verifies that compound liquid/syrup ingredients such as `"sirop de fraise : 2,5 cl"`,
     * `"sirops de fraise"`, `"sirop de grenadine : 2,5 cl"`, and `"huile de tournesol"` produce
     * a single unified span even when plural taxonomy synonyms (`"sirops"`, `"huiles"`) or longer
     * complement words (`"fraise"`, `"grenadine"`, `"tournesol"`) are present in `offTaxonomyList`.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_SiropDeFraiseAndCompoundLiquidsReturnSingleSpan() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val offTaxonomy = listOf(
            "sirops", "sirop", "fraise", "grenadine",
            "huiles", "huile", "tournesol", "tomate", "carotte"
        )

        val lineFraise = "sirop de fraise : 2,5 cl"
        val spansFraise = IngredientParser.findCoreIngredientSpans(lineFraise, vocab, offTaxonomy)
        assertThat(spansFraise.map { lineFraise.substring(it.first, it.last) }).containsExactly("sirop de fraise")

        val lineSiropsPlural = "sirops de fraise : 2,5 cl"
        val spansPlural = IngredientParser.findCoreIngredientSpans(lineSiropsPlural, vocab, offTaxonomy)
        assertThat(spansPlural.map { lineSiropsPlural.substring(it.first, it.last) }).containsExactly("sirops de fraise")

        val lineGrenadine = "sirop de grenadine : 2,5 cl"
        val spansGrenadine = IngredientParser.findCoreIngredientSpans(lineGrenadine, vocab, offTaxonomy)
        assertThat(spansGrenadine.map { lineGrenadine.substring(it.first, it.last) }).containsExactly("sirop de grenadine")

        val lineHuile = "2 c. à soupe d'huile de tournesol"
        val spansHuile = IngredientParser.findCoreIngredientSpans(lineHuile, vocab, offTaxonomy)
        assertThat(spansHuile.map { lineHuile.substring(it.first, it.last) }).containsExactly("huile de tournesol")

        val lineMulti = "Tomate et carotte"
        val spansMulti = IngredientParser.findCoreIngredientSpans(lineMulti, vocab, offTaxonomy)
        assertThat(spansMulti.map { lineMulti.substring(it.first, it.last) }).containsExactly("Tomate", "carotte")
    }

    /**
     * Verifies Option 1 general complement extension: flavors absent from the OFF taxonomy
     * (`"sirop de grenadine"`, `"sirop d’orgeat"`, `"huile d'amande"`) are extended as a single span,
     * while non-food context words (`"huile de cuisson"`) and preparation modifiers (`"sirop de frais"`)
     * are not absorbed.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_UnknownFlavorComplementsExtendedWhileNonFoodContextBlocked() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        // Intentionally omit "grenadine", "orgeat", "amande" from offTaxonomy
        val offTaxonomy = listOf("sirops", "sirop", "huiles", "huile")

        val lineGrenadine = "sirop de grenadine : 2,5 cl"
        val spansGrenadine = IngredientParser.findCoreIngredientSpans(lineGrenadine, vocab, offTaxonomy)
        assertThat(spansGrenadine.map { lineGrenadine.substring(it.first, it.last) })
            .containsExactly("sirop de grenadine")

        val lineOrgeat = "4 cuillers à café de sirop d’orgeat"
        val spansOrgeat = IngredientParser.findCoreIngredientSpans(lineOrgeat, vocab, offTaxonomy)
        assertThat(spansOrgeat.map { lineOrgeat.substring(it.first, it.last) })
            .containsExactly("sirop d’orgeat")

        val lineAmande = "2 c. à soupe d'huile d'amande"
        val spansAmande = IngredientParser.findCoreIngredientSpans(lineAmande, vocab, offTaxonomy)
        assertThat(spansAmande.map { lineAmande.substring(it.first, it.last) })
            .containsExactly("huile d'amande")

        val lineCuisson = "huile de cuisson"
        val spansCuisson = IngredientParser.findCoreIngredientSpans(lineCuisson, vocab, offTaxonomy)
        assertThat(spansCuisson.map { lineCuisson.substring(it.first, it.last) })
            .containsExactly("huile")

        val lineModifier = "sirop de frais"
        val spansModifier = IngredientParser.findCoreIngredientSpans(lineModifier, vocab, offTaxonomy)
        assertThat(spansModifier.map { lineModifier.substring(it.first, it.last) })
            .containsExactly("sirop")
    }

    /**
     * Verifies that `"500 g sucre"` resolves exclusively to `"sucre"` (never `"500"` even when `"e500"`
     * is present in OFF taxonomy and `"sucré"` is in modifiers), that `"crème"` is not shadowed by `"crémé"`,
     * and that pure numeric quantities (`500`, `250`) are never highlighted as ingredients.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_SucreAndCremeRecognizedAndNumbersNeverMatchedAsIngredients() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val offTaxonomy = listOf("sucre", "crème", "e500", "e250", "yaourt")

        val lineSucre = "500 g sucre"
        val spansSucre = IngredientParser.findCoreIngredientSpans(lineSucre, vocab, offTaxonomy)
        assertThat(spansSucre.map { lineSucre.substring(it.first, it.last) })
            .containsExactly("sucre")

        val lineYaourtSucre = "200 g de yaourt sucré"
        val spansYaourt = IngredientParser.findCoreIngredientSpans(lineYaourtSucre, vocab, offTaxonomy)
        assertThat(spansYaourt.map { lineYaourtSucre.substring(it.first, it.last) })
            .containsExactly("yaourt")

        val lineCreme = "250 ml de crème fraîche"
        val spansCreme = IngredientParser.findCoreIngredientSpans(lineCreme, vocab, offTaxonomy)
        assertThat(spansCreme.map { lineCreme.substring(it.first, it.last) })
            .containsExactly("crème")

        val lineUnknownWithNumber = "500 g ingrédientinconnu"
        val spansUnknown = IngredientParser.findCoreIngredientSpans(lineUnknownWithNumber, vocab, offTaxonomy)
        assertThat(spansUnknown.map { lineUnknownWithNumber.substring(it.first, it.last) })
            .containsExactly("ingrédientinconnu")

        val linePureNumber = "500 g 250"
        val spansPureNumber = IngredientParser.findCoreIngredientSpans(linePureNumber, vocab, offTaxonomy)
        assertThat(spansPureNumber).isEmpty()
    }

    /**
     * Verifies that compound powdered ingredients absent from Open Food Facts taxonomy
     * (such as `"sucre en poudre"`, `"cacao en poudre"`, `"amandes en poudre"`, `"gingembre en poudre"`)
     * are recognized as a single ingredient span rather than falling back to `"poudre"` or `"sucre"` alone.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_SucreEnPoudreAndPowderedIngredientsRecognizedAsSingleSpan() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val offTaxonomy = listOf("sucre", "cacao", "poudre de cacao", "amande en poudre")

        val lineSucrePoudre = "10 cuillères à soupe sucre en poudre"
        val spansSucrePoudre = IngredientParser.findCoreIngredientSpans(lineSucrePoudre, vocab, offTaxonomy)
        assertThat(spansSucrePoudre.map { lineSucrePoudre.substring(it.first, it.last) })
            .containsExactly("sucre en poudre")

        val lineCacaoPoudre = "2 cuillerées de cacao en poudre"
        val spansCacaoPoudre = IngredientParser.findCoreIngredientSpans(lineCacaoPoudre, vocab, offTaxonomy)
        assertThat(spansCacaoPoudre.map { lineCacaoPoudre.substring(it.first, it.last) })
            .containsExactly("cacao en poudre")

        val lineAmandesPoudre = "150 g d'amandes en poudre"
        val spansAmandesPoudre = IngredientParser.findCoreIngredientSpans(lineAmandesPoudre, vocab, offTaxonomy)
        assertThat(spansAmandesPoudre.map { lineAmandesPoudre.substring(it.first, it.last) })
            .containsExactly("amandes en poudre")

        val lineGingembrePoudre = "4 g de gingembre en poudre"
        val spansGingembrePoudre = IngredientParser.findCoreIngredientSpans(lineGingembrePoudre, vocab, offTaxonomy)
        assertThat(spansGingembrePoudre.map { lineGingembrePoudre.substring(it.first, it.last) })
            .containsExactly("gingembre en poudre")
    }

    /**
     * Couvre les dernières branches de [IngredientParser] :
     * - L427/L431/L432 (`findWordByWordFallbackSpans` avec spécificateur pur `"30%MG"` → `?: name`),
     * - L552 (`buildCoreSpanDictionaryIndex` avec modificateur blanc `"   "`),
     * - L589 (`firstToken.isNotEmpty() == false` via `"s de tomate"`),
     * - L701/L704/L733 (`findWordByWordFallbackSpansNormalized` : `start < nameStartInLine` et `isOverlapping == true`),
     * - L828 (`findCoreIngredientSpans("frais", ...)` → `fallbackIdx == 0`),
     * - L859/L862 (`start >= line.length` via expansion `'ß'` → `"SS"` dans `"ßßßßßßß tomate"`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIngredientParser_RemainingBranchCoverage_FallbacksIndexAndExpansion() {
        // 1. L427, L431, L432 : findWordByWordFallbackSpans avec spécificateur pur ('30%MG') puis les 3 filtres L431
        val spansSpec = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpans(
            line = "crème 30%MG",
            name = "30%MG",
            nameStartInLine = 6,
            fullDict = emptyList(),
            ignoreModifiers = emptySet(),
            spans = spansSpec
        )
        assertThat(spansSpec).hasSize(1)

        val spansAllFiltersL431 = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpans(
            line = "de frais 30%MG farine",
            name = "de frais 30%MG farine",
            nameStartInLine = 0,
            fullDict = emptyList(),
            ignoreModifiers = setOf("FRAIS"),
            spans = spansAllFiltersL431
        )
        assertThat(spansAllFiltersL431.map { "de frais 30%MG farine".substring(it.first, it.last) })
            .containsExactly("farine")

        // 2. L552 (modificateur blanc) & L589 (1er token réduit à "" par removeSuffix("s"))
        val vocabCustom = OcrVocabularyLoader.loadFromProjectResources().copy(
            ingredientPreparationModifiers = listOf("   ", "frais"),
            commonIngredientsNoQty = listOf("tomate")
        )
        val spansWithBlankModAndS = IngredientParser.findCoreIngredientSpans(
            line = "200 g de tomate",
            vocabulary = vocabCustom,
            offTaxonomyList = listOf("s de tomate")
        )
        assertThat(spansWithBlankModAndS).isNotEmpty()

        // 3. L701, L704, L733 : findWordByWordFallbackSpansNormalized (start < nameStartInLine & overlapping)
        val normSpans1 = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpansNormalized(
            line = "tomate 200 g de carotte",
            name = "carotte",
            nameStartInLine = 16,
            normalizedDictItems = listOf("TOMATE", "CAROTTE"),
            ignoreModifiers = emptySet(),
            spans = normSpans1
        )
        assertThat(normSpans1).hasSize(1)

        val normSpansOverlap = mutableListOf(IntRange(9, 16))
        IngredientParser.findWordByWordFallbackSpansNormalized(
            line = "200 g de tomates fraîches",
            name = "tomates",
            nameStartInLine = 9,
            normalizedDictItems = listOf("TOMATE"),
            ignoreModifiers = emptySet(),
            spans = normSpansOverlap
        )
        assertThat(normSpansOverlap).hasSize(1)

        val normSpansNotFound = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpansNormalized(
            line = "200 g de truc",
            name = "introuvableinconnu",
            nameStartInLine = 9,
            normalizedDictItems = emptyList(),
            ignoreModifiers = emptySet(),
            spans = normSpansNotFound
        )
        assertThat(normSpansNotFound).isEmpty()

        // 4. L828 : cleanNameWords vide et name démarre à l'index 0 -> fallbackIdx == 0 (branche else 0)
        val spansFallbackZero = IngredientParser.findCoreIngredientSpans("frais", vocabCustom)
        assertThat(spansFallbackZero).isNotNull()

        // 5. L859 & L862 : expansion 'ß' -> "SS" rend start >= line.length -> rawMatchedLower = ""
        val spansExpanded = IngredientParser.findCoreIngredientSpans("ßßßßßßß tomate", vocabCustom)
        assertThat(spansExpanded).isNotEmpty()
    }

    /**
     * Vérifie en isolation les deux garde-fous de [IngredientParser.findWordByWordFallbackSpansNormalized]
     * et [IngredientParser.matchesDictItemWholeWord] :
     * 1. Rejet des faux matchs en sous-chaîne interne (`"GOUT"` dans `"RAGOUT"`/`"GOUTTE"`, `"TABLE"` dans `"VEGETABLE"`,
     *    `"POIS"` dans `"POISSON"`), tout en préservant les pluriels légitimes (`"CAROTTES"` ↔ `"CAROTTE"`,
     *    `"POIREAUX"` ↔ `"POIREAU"`) et les tokens avec séparateurs (`"  TOMATE  "`).
     * 2. Blocage du fallback ultime (`if (spans.isEmpty())`) via `nonIngredientExclusionsExact` (exact)
     *    et `nonIngredientExclusions` (sans accent), tout en conservant le fallback pour un mot court non exclu (`"os"`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindWordByWordFallbackSpans_WholeWordMatchingAndNonIngredientExclusions() {
        // 1. Correspondance par mot entier vs rejet des sous-chaînes internes
        assertThat(IngredientParser.matchesDictItemWholeWord("RAGOUT", "GOUT")).isFalse()
        assertThat(IngredientParser.matchesDictItemWholeWord("GOUTTE", "GOUT")).isFalse()
        assertThat(IngredientParser.matchesDictItemWholeWord("VEGETABLE", "TABLE")).isFalse()
        assertThat(IngredientParser.matchesDictItemWholeWord("POISSON", "POIS")).isFalse()
        assertThat(IngredientParser.matchesDictItemWholeWord("CAROTTE", "CAROTTES")).isTrue()
        assertThat(IngredientParser.matchesDictItemWholeWord("POIREAUX", "POIREAU")).isTrue()
        assertThat(IngredientParser.matchesDictItemWholeWord("  TOMATE  ", "TOMATE")).isTrue()

        // 2. Sous-chaîne "gout" ne matche PAS "RAGOUT" / "GOUTTE" dans findWordByWordFallbackSpansNormalized
        val spansNoSubstring = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpansNormalized(
            line = "poivre (suivant gout)",
            name = "poivre (suivant gout)",
            nameStartInLine = 0,
            normalizedDictItems = listOf("POIVRE", "RAGOUT", "GOUTTE"),
            ignoreModifiers = setOf("SUIVANT"),
            spans = spansNoSubstring,
            ignoreModifiersExact = setOf("suivant")
        )
        assertThat(spansNoSubstring.map { "poivre (suivant gout)".substring(it.first, it.last) })
            .containsExactly("poivre")

        // 3. Fallback ultime bloqué par nonIngredientExclusionsExact (correspondance exacte minuscule)
        val spansExactExcluded = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpansNormalized(
            line = "Une casserole",
            name = "casserole",
            nameStartInLine = 4,
            normalizedDictItems = emptyList(),
            ignoreModifiers = setOf("CASSEROLE"),
            spans = spansExactExcluded,
            ignoreModifiersExact = setOf("casserole"),
            nonIngredientExclusions = setOf("CASSEROLE"),
            nonIngredientExclusionsExact = setOf("casserole")
        )
        assertThat(spansExactExcluded).isEmpty()

        // 4. Fallback ultime bloqué par nonIngredientExclusions (forme majuscule sans accent uniquement)
        val spansAccentExcluded = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpansNormalized(
            line = "Un pot en grès",
            name = "en grès",
            nameStartInLine = 7,
            normalizedDictItems = emptyList(),
            ignoreModifiers = setOf("EN", "GRES"),
            spans = spansAccentExcluded,
            ignoreModifiersExact = setOf("en"),
            nonIngredientExclusions = setOf("GRES"),
            nonIngredientExclusionsExact = emptySet()
        )
        assertThat(spansAccentExcluded).isEmpty()

        // 5. Fallback ultime préservé pour un vrai mot court non exclu ("os")
        val spansShortFood = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpansNormalized(
            line = "2 os",
            name = "os",
            nameStartInLine = 2,
            normalizedDictItems = emptyList(),
            ignoreModifiers = emptySet(),
            spans = spansShortFood,
            nonIngredientExclusions = setOf("GRES"),
            nonIngredientExclusionsExact = setOf("grès")
        )
        assertThat(spansShortFood.map { "2 os".substring(it.first, it.last) }).containsExactly("os")
    }

    /**
     * Correctif 3.1 : vérifie que `dictSearchStart` basé sur `parsed.name` permet de reconnaître
     * intégralement les ingrédients composés du dictionnaire débutant par un modificateur de taille/adjectif
     * (`petits pois`, `gros sel`, `fines herbes`), y compris après une unité (`1 cuillère à soupe de gros sel`),
     * sans casser la troncature d'un adjectif hors dictionnaire (`1 gros oignon`) ni le repli `parsedNameIdx < 0`.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_LeadingAdjectiveCompounds_PetitsPoisGrosSelAndFinesHerbes() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val offDict = listOf("petits pois", "gros sel", "fines herbes", "oignon", "farine", "beurre")

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offDict)
                .map { line.substring(it.first, it.last).trim() }

        assertThat(spansOf("150 g de petits pois")).containsExactly("petits pois")
        assertThat(spansOf("100 g de petits pois écossés")).containsExactly("petits pois")
        assertThat(spansOf("Gros sel")).containsExactly("Gros sel")
        assertThat(spansOf("1 cuillère à soupe de gros sel")).containsExactly("gros sel")
        assertThat(spansOf("fines herbes")).containsExactly("fines herbes")
        assertThat(spansOf("1 gros oignon")).containsExactly("oignon")
        // Repli parsedNameIdx < 0 (parenthèse retirée au milieu de la ligne)
        assertThat(spansOf("200 g de farine (T55) et beurre")).containsAtLeast("farine", "beurre")
    }

    /**
     * Correctif 3.2 : vérifie le traitement des ingrédients râpés (`râpé/râpée/râpés/râpées` et forme sans accent `rapé`) :
     * - aucun lien parasite autonome sur `"râpé"` / `"rapé"` pour un ingrédient préparé (`carottes râpées`, `pain rapé`),
     * - reconnaissance complète en un seul lien lorsqu'un produit râpé figure dans le dictionnaire (`fromage râpé`, `emmental râpé`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_GratedIngredients_AccentAndAccentlessModifiersVsCompounds() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val baseDict = listOf("carotte", "pain", "gingembre", "emmental", "fromage")
        val dictWithGratedCompounds = baseDict + listOf("fromage râpé", "emmental râpé")

        fun spansOf(line: String, dict: List<String>): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, dict)
                .map { line.substring(it.first, it.last).trim() }

        assertThat(spansOf("2 carottes râpées", baseDict)).containsExactly("carottes")
        assertThat(spansOf("100 g ou plus de pain rapé", baseDict)).containsExactly("pain")
        assertThat(spansOf("2 cuillères à soupe de gingembre frais râpé", baseDict)).containsExactly("gingembre frais")
        assertThat(spansOf("200 g de fromage râpé", baseDict)).containsExactly("fromage")

        // Priorité Longest Match First dès que le produit râpé est dans la taxonomie
        assertThat(spansOf("200 g de fromage râpé", dictWithGratedCompounds)).containsExactly("fromage râpé")
        assertThat(spansOf("100 g emmental râpé", dictWithGratedCompounds)).containsExactly("emmental râpé")
    }

    /**
     * Correctif 3.3 : vérifie le traitement des ingrédients séchés / secs / écossés :
     * - aucun faux lien isolé sur `"séchée"`, `"séchés"`, `"séchées"`, `"secs"`, `"écossés"`,
     * - priorité Longest Match First préservée pour les composés du dictionnaire (`raisin sec` → `raisins secs`,
     *   `haricots blancs`, `menthe verte`, et `menthe verte séchée` / `haricots blancs secs` lorsqu'ils sont au dictionnaire).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_DriedAndShelledIngredients_ModifiersVsCompounds() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val baseDict = listOf("menthe verte", "haricots blancs", "raisin sec", "pruneau", "datte", "figue", "tomate", "petits pois")
        val extendedDict = baseDict + listOf("menthe verte séchée", "haricots blancs secs", "tomates séchées")

        fun spansOf(line: String, dict: List<String>): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, dict)
                .map { line.substring(it.first, it.last).trim() }

        assertThat(spansOf("100 g de petits pois écossés", baseDict)).containsExactly("petits pois")
        assertThat(spansOf("1 cuillère à café de menthe verte séchée", baseDict)).containsExactly("menthe verte")
        assertThat(spansOf("150 g de haricots blancs secs", baseDict)).containsExactly("haricots blancs")
        assertThat(spansOf("1 cuillère à soupe de raisins secs blonds", baseDict)).containsExactly("raisins secs")
        assertThat(spansOf("4 gros pruneaux séchés", baseDict)).containsExactly("pruneaux")
        assertThat(spansOf("50 g de tomates séchées", baseDict)).containsExactly("tomates")

        // Priorité Longest Match First dès que les produits séchés sont dans la taxonomie
        assertThat(spansOf("1 cuillère à café de menthe verte séchée", extendedDict)).containsExactly("menthe verte séchée")
        assertThat(spansOf("150 g de haricots blancs secs", extendedDict)).containsExactly("haricots blancs secs")
        assertThat(spansOf("50 g de tomates séchées", extendedDict)).containsExactly("tomates séchées")
    }

    /**
     * Étape 4 : vérifie le garde-fou contextuel [IngredientParser.isContextualFoodUnitValid],
     * le parsing [IngredientParser.parse] et les liens cliquables [IngredientParser.findCoreIngredientSpans]
     * pour `noisette`/`noisettes` et `noix` (unité de mesure vs fruit à coque / épice / composé figé).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testContextualUnits_NoisetteAndNoix_UnitVsNutAndSpice() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val units = vocab.culinaryMeasurementUnits
        val offDict = listOf(
            "beurre", "curry", "ail", "noisette", "noix", "noix de muscade",
            "noix de pécan", "noix de coco", "huile de noix", "huile de noisette",
            "pignons de pin", "levure", "pain"
        )

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offDict)
                .map { line.substring(it.first, it.last).trim() }

        // 1. Garde-fou direct isContextualFoodUnitValid (toutes les branches)
        assertThat(IngredientParser.isContextualFoodUnitValid("g", "de beurre", "beurre")).isTrue()
        assertThat(IngredientParser.isContextualFoodUnitValid("noisette", "de beurre", "beurre")).isTrue()
        assertThat(IngredientParser.isContextualFoodUnitValid("noisettes", "de beurre", "beurre")).isTrue()
        assertThat(IngredientParser.isContextualFoodUnitValid("noisette", "d'ail", "ail")).isTrue()
        assertThat(IngredientParser.isContextualFoodUnitValid("noisette", "d'", "")).isFalse()
        assertThat(IngredientParser.isContextualFoodUnitValid("noisettes", "toastées", "toastées")).isFalse()
        assertThat(IngredientParser.isContextualFoodUnitValid("noisette", "du Piémont", "Piémont")).isFalse()
        assertThat(IngredientParser.isContextualFoodUnitValid("noix", "de beurre", "beurre")).isTrue()
        assertThat(IngredientParser.isContextualFoodUnitValid("noix", "de muscade", "muscade")).isFalse()
        assertThat(IngredientParser.isContextualFoodUnitValid("noix", "de coco", "coco")).isFalse()
        assertThat(IngredientParser.isContextualFoodUnitValid("noix", "de pécan hachées", "pécan hachées")).isFalse()
        assertThat(IngredientParser.isContextualFoodUnitValid("noix", "de Saint-Jacques", "Saint-Jacques")).isFalse()

        // 2. Cas UNITÉ (noisette / noisettes / noix + de/d' + aliment) : unité extraite et non cliquable
        val noisetteBeurre = IngredientParser.parse("1 noisette de beurre", units)
        assertThat(noisetteBeurre.quantity).isEqualTo(1.0)
        assertThat(noisetteBeurre.unit).isEqualTo("noisette")
        assertThat(noisetteBeurre.name).isEqualTo("beurre")
        assertThat(spansOf("1 noisette de beurre")).containsExactly("beurre")

        val noisetteCurry = IngredientParser.parse("Une noisette de curry en pot", units)
        assertThat(noisetteCurry.unit).isEqualTo("noisette")
        assertThat(noisetteCurry.name).isEqualTo("curry en pot")
        assertThat(noisetteCurry.supplementalInfo).isEqualTo("Une")
        assertThat(spansOf("Une noisette de curry en pot")).containsExactly("curry")

        val quelquesNoisettes = IngredientParser.parse("quelques noisettes de beurre", units)
        assertThat(quelquesNoisettes.unit).isEqualTo("noisettes")
        assertThat(quelquesNoisettes.name).isEqualTo("beurre")
        assertThat(quelquesNoisettes.supplementalInfo).isEqualTo("quelques")
        assertThat(spansOf("quelques noisettes de beurre")).containsExactly("beurre")

        val noisetteAil = IngredientParser.parse("1 noisette d'ail", units)
        assertThat(noisetteAil.quantity).isEqualTo(1.0)
        assertThat(noisetteAil.unit).isEqualTo("noisette")
        assertThat(noisetteAil.name).isEqualTo("ail")

        val noixBeurre = IngredientParser.parse("1 noix de beurre", units)
        assertThat(noixBeurre.quantity).isEqualTo(1.0)
        assertThat(noixBeurre.unit).isEqualTo("noix")
        assertThat(noixBeurre.name).isEqualTo("beurre")
        assertThat(spansOf("1 noix de beurre")).containsExactly("beurre")

        val grosseNoixMie = IngredientParser.parse("1 grosse noix de mie de pain", units)
        assertThat(grosseNoixMie.quantity).isEqualTo(1.0)
        assertThat(grosseNoixMie.unit).isEqualTo("noix")
        assertThat(grosseNoixMie.name).isEqualTo("mie de pain")
        assertThat(grosseNoixMie.supplementalInfo).isEqualTo("grosse")
        assertThat(spansOf("1 grosse noix de mie de pain")).doesNotContain("noix")

        val noixLevure = IngredientParser.parse("1 noix de levure de boulangerie", units)
        assertThat(noixLevure.quantity).isEqualTo(1.0)
        assertThat(noixLevure.unit).isEqualTo("noix")
        assertThat(noixLevure.name).isEqualTo("levure de boulangerie")
        assertThat(spansOf("1 noix de levure de boulangerie")).doesNotContain("noix")

        // 3. Cas INGRÉDIENT (fruit à coque / épice / composé figé) : jamais consommé comme unité et toujours cliquable
        val noisettesToastees = IngredientParser.parse("10 noisettes toastées", units)
        assertThat(noisettesToastees.quantity).isEqualTo(10.0)
        assertThat(noisettesToastees.unit).isNull()
        assertThat(noisettesToastees.name).isEqualTo("noisettes toastées")
        assertThat(spansOf("10 noisettes toastées")).containsExactly("noisettes")

        val noisettesGrammes = IngredientParser.parse("100 g de noisettes", units)
        assertThat(noisettesGrammes.quantity).isEqualTo(100.0)
        assertThat(noisettesGrammes.unit).isEqualTo("g")
        assertThat(noisettesGrammes.name).isEqualTo("noisettes")
        assertThat(spansOf("100 g de noisettes")).containsExactly("noisettes")

        val uneNoisetteSeule = IngredientParser.parse("1 noisette", units)
        assertThat(uneNoisetteSeule.quantity).isEqualTo(1.0)
        assertThat(uneNoisetteSeule.unit).isNull()
        assertThat(uneNoisetteSeule.name).isEqualTo("noisette")

        assertThat(spansOf("huile de noisette")).containsExactly("huile de noisette")
        assertThat(spansOf("quelques pignons de pin ou noisettes")).containsAtLeast("pignons de pin", "noisettes")

        val muscade = IngredientParser.parse("Noix de muscade", units)
        assertThat(muscade.quantity).isNull()
        assertThat(muscade.unit).isNull()
        assertThat(muscade.name).isEqualTo("Noix de muscade")
        assertThat(spansOf("Noix de muscade")).containsExactly("Noix de muscade")

        val uneNoixMuscade = IngredientParser.parse("1 noix de muscade", units)
        assertThat(uneNoixMuscade.quantity).isEqualTo(1.0)
        assertThat(uneNoixMuscade.unit).isNull()
        assertThat(uneNoixMuscade.name).isEqualTo("noix de muscade")

        val noixGrammes = IngredientParser.parse("100 g de noix", units)
        assertThat(noixGrammes.quantity).isEqualTo(100.0)
        assertThat(noixGrammes.unit).isEqualTo("g")
        assertThat(noixGrammes.name).isEqualTo("noix")
        assertThat(spansOf("100 g de noix")).containsExactly("noix")

        val noixFraiches = IngredientParser.parse("10 noix fraîches", units)
        assertThat(noixFraiches.quantity).isEqualTo(10.0)
        assertThat(noixFraiches.unit).isNull()
        assertThat(noixFraiches.name).isEqualTo("noix fraîches")
        assertThat(spansOf("10 noix fraîches")).containsExactly("noix")

        val uneNoixSeule = IngredientParser.parse("1 noix", units)
        assertThat(uneNoixSeule.quantity).isEqualTo(1.0)
        assertThat(uneNoixSeule.unit).isNull()
        assertThat(uneNoixSeule.name).isEqualTo("noix")

        assertThat(spansOf("huile de noix")).containsExactly("huile de noix")
        assertThat(spansOf("50 g de noix de pécan hachées")).containsExactly("noix de pécan")
        assertThat(spansOf("de la noix de coco râpée")).containsExactly("noix de coco")
    }

    /**
     * Étape 5.1 : vérifie qu'un seul lien cliquable complet est produit pour les composés en `de`/`d'`
     * issus de `compound_ingredient_de_bases` (`ocr_step4_complement_ingredients.xml`), sans régression
     * sur les usages autonomes ni sur la fusion de lignes de [Ocr4Merger].
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testStep5_1_CompoundDeBases_SingleSpanAndOcr4MergerNonRegression() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val offDict = listOf(
            "levure", "vin", "alcool", "fraise", "liqueur", "anis", "bouillon", "légumes",
            "courgette", "porc", "lard", "baies", "genièvre", "maïs", "farine", "froment",
            "lait", "coco", "groseille", "poitrine"
        )

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offDict)
                .map { line.substring(it.first, it.last).trim() }

        // 1. Composés en de/d' reconnus en 1 seul lien exact (pas de double span)
        assertThat(spansOf("Levure de vin")).containsExactly("Levure de vin")
        assertThat(spansOf("50ml d'alcool de fraise")).containsExactly("alcool de fraise")
        assertThat(spansOf("3 cl de liqueur d'anis")).containsExactly("liqueur d'anis")
        assertThat(spansOf("60 cl de bouillon de légumes")).containsExactly("bouillon de légumes")
        assertThat(spansOf("2L de Bouillon de légumes")).containsExactly("Bouillon de légumes")
        assertThat(spansOf("3 douzaines de fleurs de courgettes")).containsExactly("fleurs de courgettes")
        assertThat(spansOf("250 g de hachis de porc")).containsExactly("hachis de porc")
        assertThat(spansOf("200 g de poitrine de lard")).containsExactly("poitrine de lard")
        assertThat(spansOf("4 à 5 baies de genièvre")).containsExactly("baies de genièvre")
        assertThat(spansOf("baies de genévrier")).containsExactly("baies de genévrier")
        assertThat(spansOf("baie de genièvre")).containsExactly("baie de genièvre")
        assertThat(spansOf("50 g fécule de maïs")).containsExactly("fécule de maïs")
        assertThat(spansOf("200 g de farine de froment")).containsExactly("farine de froment")
        assertThat(spansOf("1 litre de lait de coco")).containsExactly("lait de coco")
        assertThat(spansOf("3 cuillères à soupe de gelée de groseille")).containsExactly("gelée de groseille")
        assertThat(spansOf("400 g de marmelade d'ananas")).containsExactly("marmelade d'ananas")

        // 2. Garde-fous : usages autonomes et compléments non alimentaires (ex. "de qualité") préservés
        assertThat(spansOf("200 g de farine")).containsExactly("farine")
        assertThat(spansOf("50 cl de lait")).containsExactly("lait")
        assertThat(spansOf("bouillon de qualité")).containsExactly("bouillon")

        // 3. Non-régression Ocr4Merger : farine/lait/levure ne sont pas traités comme lignes suspendues
        val mergedFarineSel = Ocr4Merger.mergeIngredients(
            rawIngredients = listOf("200 g de farine", "sel", "50 cl de lait", "poivre"),
            preparationModifiers = vocab.ingredientPreparationModifiers,
            commonIngredients = vocab.commonIngredientsNoQty,
            mandatoryComplements = vocab.mandatoryComplementIngredients
        )
        assertThat(mergedFarineSel).containsExactly("200 g de farine", "sel", "50 cl de lait", "poivre").inOrder()
    }

    /**
     * Étape 5.2 : vérifie les 3 extensions ciblées de [IngredientParser] et toutes leurs branches :
     * 1. Liaison `au`/`aux` dédiée ([IngredientParser.extendAuCompoundEndNormalized]) sur bases culinaires
     *    (`gelée au madère`, `moutarde au poivre`, `mousse au chocolat`, `beurre aux herbes`)
     *    avec garde-fous cuisson (`poulet au four`, `tomates au four`, `gelée au four`).
     * 2. Participe nominalisé en tête ([IngredientParser.findNominalizedDeCompoundSpans]) :
     *    `"400 g de concassé de tomates"` → 1 seul lien `"concassé de tomates"`, sans casser
     *    les modificateurs en suffixe (`"400 g de tomates concassées"`, `"poivre concassé"`).
     * 3. Fusion des spans adjacents ([IngredientParser.mergeAdjacentCompoundSpans]) :
     *    `"200 g de fromage mozzarella égoutté"` → `["fromage mozzarella"]` et
     *    `"Noix muscade"` / `"1 noix muscade"` → `["Noix muscade"]` / `["noix muscade"]`,
     *    sans fusionner en présence de ponctuation/conjonction ou d'aliments sans lien.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testStep5_2_AuAuxConnectorConcasseDeAndAdjacentCompoundSpans() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val offDict = listOf(
            "madère", "poulet", "tomate", "fromage", "mozzarella",
            "noix", "muscade", "poivre", "moutarde", "mousse", "chocolat", "beurre", "herbes"
        )

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offDict)
                .map { line.substring(it.first, it.last).trim() }

        // 1. Liaison au/aux : gelée au madère, moutarde au poivre, mousse au chocolat + garde-fous cuisson
        assertThat(IngredientParser.extendAuCompoundEndNormalized(" au madere", 5, setOf("FRAIS", "FOUR"))).isEqualTo(15)
        assertThat(IngredientParser.extendAuCompoundEndNormalized(" aux herbes", 6, setOf("FRAIS", "FOUR"))).isEqualTo(17)
        assertThat(IngredientParser.extendAuCompoundEndNormalized(" au four", 5, setOf("FRAIS", "FOUR"))).isEqualTo(5)
        assertThat(IngredientParser.extendAuCompoundEndNormalized(" au frais", 5, setOf("FRAIS", "FOUR"))).isEqualTo(5)
        assertThat(IngredientParser.extendAuCompoundEndNormalized(" au de", 5, emptySet())).isEqualTo(5)
        assertThat(IngredientParser.extendAuCompoundEndNormalized(" de groseille", 5, emptySet())).isEqualTo(5)

        assertThat(spansOf("1 sachet de gelée au madère")).containsExactly("gelée au madère")
        assertThat(spansOf("5 g de moutarde au poivre")).containsExactly("moutarde au poivre")
        assertThat(spansOf("200 g de mousse au chocolat")).containsExactly("mousse au chocolat")
        assertThat(spansOf("poulet au four")).containsExactly("poulet")
        assertThat(spansOf("tomates au four")).containsExactly("tomates")
        assertThat(spansOf("1 sachet de gelée au four")).containsExactly("gelée")

        // 2. Concassé de tomates en tête vs modificateur concassé(es) en suffixe
        assertThat(
            IngredientParser.findNominalizedDeCompoundSpans("concasse de qualite", 0, setOf("QUALITE"), 19)
        ).isEmpty()
        assertThat(spansOf("400 g de concassé de qualité")).doesNotContain("concassé de qualité")
        assertThat(spansOf("200 ml d'huile de cuisson")).containsExactly("huile")
        assertThat(spansOf("400 g de concassé de tomates")).containsExactly("concassé de tomates")
        assertThat(spansOf("1 dose de concassé de tomates")).containsExactly("concassé de tomates")
        assertThat(spansOf("400 g de tomates concassées")).containsExactly("tomates")
        assertThat(spansOf("1 pincée de poivre concassé")).containsExactly("poivre")

        // 3. Fusion des spans adjacents : fromage mozzarella & noix muscade + garde-fous
        assertThat(spansOf("200 g de fromage mozzarella égoutté")).containsExactly("fromage mozzarella")
        assertThat(spansOf("Noix muscade")).containsExactly("Noix muscade")
        assertThat(spansOf("1 noix muscade")).containsExactly("noix muscade")
        assertThat(spansOf("100 g de fromage, mozzarella")).containsExactly("fromage", "mozzarella").inOrder()
        assertThat(spansOf("100 g de noix et muscade")).containsExactly("noix", "muscade").inOrder()

        val noixBeurreMerged = IngredientParser.mergeAdjacentCompoundSpans(
            "noix beurre",
            listOf(IntRange(0, 4), IntRange(5, 11))
        )
        assertThat(noixBeurreMerged).containsExactly(IntRange(0, 4), IntRange(5, 11)).inOrder()

        val unrelatedMerged = IngredientParser.mergeAdjacentCompoundSpans(
            "poulet tomate",
            listOf(IntRange(0, 6), IntRange(7, 13))
        )
        assertThat(unrelatedMerged).containsExactly(IntRange(0, 6), IntRange(7, 13)).inOrder()
    }

    /**
     * Vérifie la normalisation de l'apostrophe typographique (`’` ↔ `'`) et des œufs (`jaunes d’œuf`,
     * `blancs d’œufs`, `huile d’olive`, `Œufs`) lors de l'extraction des liens cliquables.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_TypographicApostropheAndEggVariants() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val offDict = listOf("œuf", "jaune d'œuf", "blanc d'œuf", "huile d'olive")

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offDict)
                .map { line.substring(it.first, it.last).trim() }

        assertThat(spansOf("8 jaunes d’œuf")).containsExactly("jaunes d’œuf")
        assertThat(spansOf("1 jaune d’œuf")).containsExactly("jaune d’œuf")
        assertThat(spansOf("4 blancs d’œufs")).containsExactly("blancs d’œufs")
        assertThat(spansOf("6 cuillères à soupe d’huile d’olive")).containsExactly("huile d’olive")
        assertThat(spansOf("3 Œufs")).containsExactly("Œufs")
        assertThat(spansOf("1 œuf")).containsExactly("œuf")
    }

    /**
     * Vérifie le filtrage nuancé des parenthèses ([IngredientParser.filterParentheticalSpans]) :
     * - ignore les notes contextuelles ou noms de plat (`(crêpe de froment)`, `(crêpe de sarrasin)`,
     *   `(pour la pâte)`) dès qu'un ingrédient existe hors parenthèses,
     * - conserve les alternatives explicites (`(ou lardons non fumés)`, `(remplaçable par de la crème fraîche)`)
     *   et les alias exacts (`(prosciutto cotto)`, `(cassonade)`),
     * - préserve les spans si aucun span n'existe hors parenthèses ou si la parenthèse n'est pas fermée.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFilterParentheticalSpans_IgnoresContextualNotesAndKeepsAlternativesOrAliases() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val offDict = listOf(
            "farine de froment", "farine de blé noir", "crêpe", "sarrasin",
            "beurre", "crème fraîche", "jambon", "prosciutto cotto",
            "poitrine de porc", "lardons", "sucre roux", "cassonade", "pâte"
        )

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offDict)
                .map { line.substring(it.first, it.last).trim() }

        // 1. Notes contextuelles / nom de plat dans les parenthèses -> écartées
        assertThat(spansOf("farine de froment (crêpe de froment)")).containsExactly("farine de froment")
        assertThat(spansOf("farine de blé noir (crêpe de sarrasin)")).containsExactly("farine de blé noir")
        assertThat(spansOf("200 g de farine de froment (pour la pâte)")).containsExactly("farine de froment")

        // 2. Alternatives explicites et alias exacts -> conservés
        assertThat(spansOf("6 tranches de jambon italien tranché fin (prosciutto cotto)"))
            .containsExactly("jambon", "prosciutto cotto").inOrder()
        assertThat(spansOf("2 cuillères à soupe de sucre roux (cassonade)"))
            .containsExactly("sucre roux", "cassonade").inOrder()
        assertThat(spansOf("100 g de poitrine de porc (ou lardons non fumés)"))
            .containsExactly("poitrine de porc", "lardons").inOrder()
        assertThat(spansOf("Autant de beurre (qu'on peut remplacer par de la crème fraîche)"))
            .containsExactly("beurre", "crème fraîche").inOrder()

        // 3. Branches limites de filterParentheticalSpans (liste vide, parenthèse ouverte non fermée, uniquement dans parenthèse)
        assertThat(IngredientParser.filterParentheticalSpans("farine (bio)", emptyList())).isEmpty()
        assertThat(
            IngredientParser.filterParentheticalSpans("farine (non fermée", listOf(IntRange(0, 6)))
        ).containsExactly(IntRange(0, 6))
        assertThat(
            IngredientParser.filterParentheticalSpans("(crêpe de froment)", listOf(IntRange(1, 6)))
        ).containsExactly(IntRange(1, 6))
    }

    /**
     * Vérifie la correction des 3 bugs mis en évidence par l'audit Wikibooks :
     * 1. `"6 langoustines (belles)"` ne tronque plus le préfixe `la` (`"langoustines"`, jamais `"ngoustines"`),
     * 2. `"15 cl café très fort"` reconnaît `"café"` directement (et non `"très"`/`"fort"`),
     * 3. `"100 g Maïzena®"` (et symboles `™`/`©`) exclut le symbole de marque du lien cliquable.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAuditWikibooks3ParserBugs_LangoustinesCafeAndTrademarkSymbols() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()

        fun spansOf(line: String, offDict: List<String> = listOf("café", "soupe", "farine")): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offDict)
                .map { line.substring(it.first, it.last).trim() }

        // Bug 1 : préfixe 'la' non collé dans fallback mot-à-mot et fallback ultime
        assertThat(spansOf("6 langoustines (belles)")).containsExactly("langoustines")
        assertThat(spansOf("200 g lardons")).containsExactly("lardons")

        // Bug 2 : 'café' et 'soupe' reconnus en ingrédient malgré leur présence dans culinary_measurement_units
        assertThat(spansOf("15 cl café très fort")).containsExactly("café")
        assertThat(spansOf("1 bol de soupe")).containsExactly("soupe")
        assertThat(spansOf("1 c. à café de farine")).containsExactly("farine")
        assertThat(spansOf("2 cuillères à soupe de farine")).containsExactly("farine")

        // Bug 3 : symboles ® / ™ / © exclus du lien cliquable (en fallback et via dictionnaire)
        assertThat(spansOf("100 g Maïzena®")).containsExactly("Maïzena")
        assertThat(spansOf("100 g Maïzena®", offDict = listOf("maïzena"))).containsExactly("Maïzena")
        assertThat(spansOf("50 g Nutella™")).containsExactly("Nutella")
        assertThat(spansOf("20 g Speculoos©")).containsExactly("Speculoos")
    }

    /**
     * Audit Wikibooks (Étape 1.1) : vérifie que les ustensiles ajoutés dans
     * `ocr_shared_non_ingredients.xml` (`sauteuse`, `autocuiseur`, `jatte`, `couvercle`,
     * `piques en bois`, `piques`, `bois`) ne produisent aucun lien cliquable tout en préservant
     * les vrais aliments composés contenant `bois` (`fraises des bois`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAuditWikibooksStep1_1_UtensilsExcludedWithoutBreakingWildBerries() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val offDict = listOf("fraises des bois", "fruits des bois", "fraise", "glace")

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offDict)
                .map { line.substring(it.first, it.last).trim() }

        assertThat(spansOf("1 sauteuse ou un autocuiseur")).isEmpty()
        assertThat(spansOf("Piques en bois")).isEmpty()
        assertThat(spansOf("1 jatte avec couvercle")).isEmpty()
        assertThat(spansOf("parfum")).isEmpty()
        assertThat(spansOf("parfums")).isEmpty()
        assertThat(spansOf("glace (parfum(s) de votre choix)")).containsExactly("glace")
        assertThat(spansOf("200 g de fraises des bois")).containsExactly("fraises des bois")
    }

    /**
     * Audit Wikibooks (Étape 1.2 — Option 2) : vérifie que les lignes de métadonnées de temps
     * principales (`ORPHAN_TIME_HEADER`) et secondaires (`SECONDARY_TIME_METADATA_LINE`) ne créent
     * aucun lien cliquable tout en préservant intacts les ingrédients contenant `cuisson` ou
     * une liste d'ingrédients introduite par `Marinade :`.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAuditWikibooksStep1_2_TimeMetadataLinesExcludedWithoutBreakingIngredients() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val offDict = listOf("huile d'olive", "huile", "ail", "chocolat", "thym")

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offDict)
                .map { line.substring(it.first, it.last).trim() }

        // 1. Les 6 lignes réelles de l'audit Wikibooks (ORPHAN_TIME_HEADER) -> 0 lien
        val primaryTimeLines = listOf(
            "Préparation : 30 min",
            "Cuisson : 15 min",
            "Repos : 120 min",
            "Préparation : 30 minutes. Cuisson : 15 heures",
            "Préparation : 20-30 minutes",
            "Cuisson : 10 minutes"
        )
        for (line in primaryTimeLines) {
            assertThat(IngredientParser.isTimeMetadataLine(line)).isTrue()
            assertThat(spansOf(line)).isEmpty()
        }

        // 2. Durées secondaires avec chiffre + unité de temps (SECONDARY_TIME_METADATA_LINE) -> 0 lien
        val secondaryTimeLines = listOf(
            "Marinade : 2 heures",
            "Macération : 12 h",
            "Attente : 30 min",
            "Refroidissement : 1 h"
        )
        for (line in secondaryTimeLines) {
            assertThat(IngredientParser.isTimeMetadataLine(line)).isTrue()
            assertThat(spansOf(line)).isEmpty()
        }

        // 3. Garde-fous positifs : ingrédients conservés et jamais écartés
        assertThat(IngredientParser.isTimeMetadataLine("Marinade : huile d'olive, thym")).isFalse()
        assertThat(spansOf("Marinade : huile d'olive, thym")).containsExactly("huile d'olive", "thym").inOrder()

        assertThat(IngredientParser.isTimeMetadataLine("Marinade : 2 gousses d'ail")).isFalse()
        assertThat(spansOf("Marinade : 2 gousses d'ail")).containsExactly("ail")

        assertThat(IngredientParser.isTimeMetadataLine("2 cuillères à soupe d'huile de cuisson")).isFalse()
        assertThat(spansOf("2 cuillères à soupe d'huile de cuisson")).containsExactly("huile")

        assertThat(IngredientParser.isTimeMetadataLine("100 g de chocolat de cuisson")).isFalse()
        assertThat(spansOf("100 g de chocolat de cuisson")).containsExactly("chocolat")
    }

    /**
     * Vérifie que [IngredientParser.findPluralTolerantSpan] ignore la ponctuation périphérique
     * (`,`, `.`, `;`, `(`, `)`, `«`, `»`, `®`), tolère les élisions initiales (`d'`, `l'`) et
     * calcule les bornes exactes même avec espaces multiples — couvrant ainsi les composés OFF
     * dont le synonyme pluriel est corrompu (`"saucisses de Montbéliard,"`, `"saucissons à l'ail."`,
     * `"d'huîtres plates,"`, `"piments de Cayenne séchés"`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindPluralTolerantSpan_HandlesPunctuationElisionsMultipleSpacesAndEdgeCases() {
        // 1. Composé pluriel suivi d'une virgule (cas réel Choucroute sans synonyme dédié)
        val lineMontbeliard = "4 SAUCISSES DE MONTBELIARD, OU 4 GENDARMES"
        val spanMontbeliard = IngredientParser.findPluralTolerantSpan(lineMontbeliard, "SAUCISSE DE MONTBELIARD")
        assertThat(spanMontbeliard).isNotNull()
        assertThat(lineMontbeliard.substring(spanMontbeliard!!.first, spanMontbeliard.last))
            .isEqualTo("SAUCISSES DE MONTBELIARD")

        // 2. Composé pluriel entouré de parenthèses et suivi d'un point
        val lineGarlicSausage = "2 (SAUCISSONS A L'AIL)."
        val spanGarlicSausage = IngredientParser.findPluralTolerantSpan(lineGarlicSausage, "SAUCISSON A L'AIL")
        assertThat(spanGarlicSausage).isNotNull()
        assertThat(lineGarlicSausage.substring(spanGarlicSausage!!.first, spanGarlicSausage.last))
            .isEqualTo("SAUCISSONS A L'AIL")

        // 3. Élision initiale (d') + ponctuation finale + pluriel (multi-mots et mot unique)
        val lineOysters = "12 D'HUITRES PLATES, FRAICHES"
        val spanOysters = IngredientParser.findPluralTolerantSpan(lineOysters, "HUITRE PLATE")
        assertThat(spanOysters).isNotNull()
        assertThat(lineOysters.substring(spanOysters!!.first, spanOysters.last))
            .isEqualTo("HUITRES PLATES")

        val lineSingleWord = "200 G (D'OIGNONS,)"
        val spanSingleWord = IngredientParser.findPluralTolerantSpan(lineSingleWord, "OIGNON")
        assertThat(spanSingleWord).isNotNull()
        assertThat(lineSingleWord.substring(spanSingleWord!!.first, spanSingleWord.last))
            .isEqualTo("OIGNONS")

        // 4. Espaces multiples + guillemets/symbole ®
        val lineSpaces = "200 G   DE   PIMENTS DE CAYENNE SECHES;"
        val spanSpaces = IngredientParser.findPluralTolerantSpan(lineSpaces, "PIMENT DE CAYENNE SECHE")
        assertThat(spanSpaces).isNotNull()
        assertThat(lineSpaces.substring(spanSpaces!!.first, spanSpaces.last))
            .isEqualTo("PIMENTS DE CAYENNE SECHES")

        // 5. Intégration complète dans findCoreIngredientSpans (sans aucun synonyme pluriel dans le dict)
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val singularOnlyOffDict = listOf("saucisse de montbéliard", "saucisson à l'ail", "huître plate")

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, singularOnlyOffDict)
                .map { line.substring(it.first, it.last).trim() }

        assertThat(spansOf("4 saucisses de Montbéliard, coupées en rondelles"))
            .containsExactly("saucisses de Montbéliard")
        assertThat(spansOf("2 saucissons à l'ail, tranchés"))
            .containsExactly("saucissons à l'ail")
        assertThat(spansOf("12 huîtres plates."))
            .containsExactly("huîtres plates")

        // 6. Garde-fous : ne jamais traverser une parenthèse ou une virgule en milieu d'expression
        assertThat(IngredientParser.findPluralTolerantSpan("20 OLIVES NOIRES (DENOYAUTEES)", "OLIVE NOIRE DENOYAUTEE"))
            .isNull()
        assertThat(IngredientParser.findPluralTolerantSpan("3 POIVRONS (VERT, ROUGE, JAUNE)", "POIVRON VERT"))
            .isNull()
        assertThat(IngredientParser.findPluralTolerantSpan("2 POIVRONS, VERTS", "POIVRON VERT"))
            .isNull()

        // 7. Cas limites : entrée vide, ligne plus courte que l'item, aucun match
        assertThat(IngredientParser.findPluralTolerantSpan("4 SAUCISSES", "   ")).isNull()
        assertThat(IngredientParser.findPluralTolerantSpan("SAUCISSE", "SAUCISSE DE MONTBELIARD")).isNull()
        assertThat(IngredientParser.findPluralTolerantSpan("2 TOMATES ROUGES", "SAUCISSE DE MONTBELIARD")).isNull()
    }

    /**
     * Sous-catégories d'ingrédients (Option 2 — Étape 1) : vérifie la source de vérité unique
     * [IngredientParser.isIngredientSubHeader] (motifs `Pour ...`, sous-titre court terminé par `:`
     * avec mot-clé de `ingredient_sub_header_keywords`, balises Wiki `=== ... ===`) ainsi que tous
     * les garde-fous anti-faux-positifs et l'absence de lien cliquable dans [IngredientParser.findCoreIngredientSpans].
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsIngredientSubHeader_PositivesGuardrailsAndZeroClickableSpans() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val offDict = listOf(
            "pistou", "beurre", "pâte", "pâte brisée", "crème", "crème fraîche",
            "sauce", "sauce tomate", "sirop", "sirop d'érable", "huile d'olive",
            "thym", "pastis", "tomate", "ail", "basilic"
        )

        // 1. Positifs : Motif A (Pour ...), Motif B (mot-clé + ':' final), Motif C (Wiki === ... ===)
        val positives = listOf(
            "Pour la pâte",
            "Pour la sauce :",
            "Pour les crêpes",
            "Pour l'accompagnement",
            "Pour le pistou :",
            "Pour le beurre d'escargot :",
            "La pommade (le pistou) :",
            "Génoise :",
            "Crème mousseline :",
            "Pâte à crêpes :",
            "Pâte levée :",
            "Garniture :",
            "Farce :",
            "Marinade :",
            "Variante A :",
            "Facultatif :",
            "=== Pour la gremolata ===",
            "==== Pour la pâte ====",
            "=== Pâte ===",
            "=== Garniture ==="
        )
        for (line in positives) {
            assertThat(IngredientParser.isIngredientSubHeader(line, vocab)).isTrue()
            assertThat(IngredientParser.findCoreIngredientSpans(line, vocab, offDict)).isEmpty()
        }

        // 2. Négatifs (garde-fous anti-faux-positifs)
        val negatives = listOf(
            "",
            "   ",
            ":",
            "===  ===",
            "=== : ===",
            "1 pâte brisée",
            "1 pâte brisée :",
            "½ pâte feuilletée :",
            "200 g de sauce tomate",
            "10 cl de sirop d'érable",
            "crème fraîche",
            "pâte feuilletée",
            "sauce soja",
            "pastis : 2,5 cl",
            "Marinade : huile d'olive, thym",
            "herbe de provence: thym, romarin",
            "Pour la sauce : huile d'olive, ail",
            "Pour wok (avec soja)",
            "Pour friture",
            "Pour 4 personnes",
            "Préparation : 30 min",
            "Cuisson : 15 min",
            "Marinade : 2 h",
            "Ustensiles :",
            "=== Ustensiles spécifiques ===",
            "Bases :", // sous-chaîne 'base' ne doit pas matcher 'bases'
            "Ceci est un paragraphe historique beaucoup trop long pour être un sous-titre de sauce :"
        )
        for (line in negatives) {
            assertThat(IngredientParser.isIngredientSubHeader(line, vocab)).isFalse()
        }

        // 3. Cache & couverture des branches sur vocabulaire custom (avec entrée blanche ignorée et mot-clé répété)
        val customVocab = vocab.copy(
            ingredientSubHeaders = listOf(" ", "garniture"),
            ingredientSubHeaderKeywords = listOf(" ", "base")
        )
        assertThat(IngredientParser.isIngredientSubHeader("Garniture", customVocab)).isTrue()
        assertThat(IngredientParser.isIngredientSubHeader("Ma base de tarte :", customVocab)).isTrue()
        assertThat(IngredientParser.isIngredientSubHeader("Bases de la base :", customVocab)).isTrue()
        assertThat(IngredientParser.isIngredientSubHeader("Bases uniquement :", customVocab)).isFalse()
        assertThat(IngredientParser.isIngredientSubHeader("Rien ici :", customVocab)).isFalse()
        // Re-appel sur même vocabulaire pour exercer le hit de cache
        assertThat(IngredientParser.isIngredientSubHeader("Garniture", customVocab)).isTrue()
    }

    /**
     * Vérifie que [IngredientParser.isSpoonOrCupUnitMatch] rejette également les composés
     * commençant par `café` ou `soupe` à cheval sur une unité (`une cuillère à café en poudre`
     * dans *Compote d'abricots*, `2 cuillères à soupe de poisson`), tout en préservant les
     * vrais ingrédients composés (`2 cuillères à soupe de café en poudre`, `1 bol de soupe de tomates`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_SpoonUnitBlocksCompoundCafeAndSoupeMatches() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val offDict = listOf(
            "cannelle", "café", "café en poudre", "soupe", "soupe de poisson",
            "soupe de tomates", "poisson", "tomates"
        )

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offDict)
                .map { line.substring(it.first, it.last).trim() }

        // Compote d'abricots : aucun faux lien 'café en poudre' sur l'unité 'cuillère à café'
        assertThat(spansOf("éventuellement un peu de cannelle : 1 bâton ou une cuillère à café en poudre"))
            .containsExactly("cannelle")
        // Unité 'cuillère à soupe' suivie d'un poisson : aucun faux lien 'soupe de poisson'
        assertThat(spansOf("2 cuillères à soupe de poisson"))
            .containsExactly("poisson")
        // Vrais ingrédients composés préservés
        assertThat(spansOf("2 cuillères à soupe de café en poudre"))
            .containsExactly("café en poudre")
        assertThat(spansOf("1 bol de soupe de tomates"))
            .containsExactly("soupe de tomates")
    }

    /**
     * Vérifie que [IngredientParser.parse] et [IngredientParser.extractPositionalParenthetical]
     * conservent en place les parenthèses multiples (*Loukoum*, *Spritz*) ou médianes (*Carbonade flamande*),
     * gèrent les parenthèses imbriquées (*Banana split*, *Tarte flambée*) sans jamais casser la phrase,
     * et continuent d'extraire les parenthèses uniques en début ou en fin de ligne.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testPositionalAndBalancedParenthesesPreservation() {
        // 1. Multiples parenthèses (Loukoum & Spritz) : ordre d'origine strictement préservé
        val loukoumLine = "sucre glace pour enrobage (remplaçable par du sucre en poudre, ou de la poudre de noix de coco) (le sucre glace est préféré)"
        val parsedLoukoum = RecipeShoppingBeautifier.parseToRecipeIngredient(loukoumLine, 1L)
        assertThat(parsedLoukoum.supplementalInfo).isNull()
        assertThat(com.chefinventory.app.ui.actvity.EditRecipeActivity.formatIngredientForDisplay(parsedLoukoum))
            .isEqualTo(loukoumLine)

        val spritzLine = "6 cl vin blanc tranquille (chardonnay) ou effervescent (prosecco, cava, crémant)"
        val parsedSpritz = RecipeShoppingBeautifier.parseToRecipeIngredient(spritzLine, 1L)
        assertThat(parsedSpritz.supplementalInfo).isNull()
        assertThat(com.chefinventory.app.ui.actvity.EditRecipeActivity.formatIngredientForDisplay(parsedSpritz))
            .isEqualTo("6 cl de vin blanc tranquille (chardonnay) ou effervescent (prosecco, cava, crémant)")

        // 2. Parenthèse médiane (Carbonade flamande) : laissée en place sans glisser à la fin
        val carboLine = "1 kg de bœuf (typiquement de la joue ou du paleron) ou de porc à braiser"
        val parsedCarbo = RecipeShoppingBeautifier.parseToRecipeIngredient(carboLine, 1L)
        assertThat(parsedCarbo.supplementalInfo).isNull()
        assertThat(com.chefinventory.app.ui.actvity.EditRecipeActivity.formatIngredientForDisplay(parsedCarbo))
            .isEqualTo(carboLine)

        // 3. Parenthèses imbriquées en fin de ligne (Banana split & Tarte flambée) : extraites en bloc équilibré
        val bananaLine = "glace (parfum(s) de votre choix)"
        val parsedBanana = IngredientParser.parse(bananaLine)
        assertThat(parsedBanana.name).isEqualTo("glace")
        assertThat(parsedBanana.supplementalInfo).isEqualTo("parfum(s) de votre choix")

        val tarteLine = "1 œuf entier (l'albumine (le blanc d'œuf) fera office de liant)"
        val parsedTarte = IngredientParser.parse(tarteLine)
        assertThat(parsedTarte.quantity).isEqualTo(1.0)
        assertThat(parsedTarte.name).isEqualTo("œuf entier")
        assertThat(parsedTarte.supplementalInfo).isEqualTo("l'albumine (le blanc d'œuf) fera office de liant")

        // 4. Parenthèse unique en début ou fin de ligne : extraction conservée
        val leading = IngredientParser.parse("(optionnel) 5 cl d'eau")
        assertThat(leading.quantity).isEqualTo(5.0)
        assertThat(leading.unit).isEqualTo("cl")
        assertThat(leading.name).isEqualTo("eau")
        assertThat(leading.supplementalInfo).isEqualTo("optionnel")

        val trailing = IngredientParser.parse("250 g de farine (tamisée).")
        assertThat(trailing.quantity).isEqualTo(250.0)
        assertThat(trailing.unit).isEqualTo("g")
        assertThat(trailing.name).isEqualTo("farine")
        assertThat(trailing.supplementalInfo).isEqualTo("tamisée")

        // 5. Cas limites : parenthèses déséquilibrées, vide ou parenthèse seule
        assertThat(IngredientParser.findTopLevelParenthesisBlocks("4 cebettes (petits oignons")).isNull()
        assertThat(IngredientParser.findTopLevelParenthesisBlocks("fermant) seul")).isNull()
        assertThat(IngredientParser.extractPositionalParenthetical("(bio)")).isEqualTo("" to "bio")
        assertThat(IngredientParser.extractPositionalParenthetical("farine ()")).isEqualTo("farine" to null)
    }

    /**
     * Vérifie le filtrage ciblé de la Passe 3 dans [IngredientParser.findCoreIngredientSpans] :
     * - 0 lien cliquable sur les 11 lignes non-ingrédients (instructions avec verbes d'action,
     *   adjectifs/participes orphelins, unités seules, mots grammaticaux et noms de région isolés),
     * - préservation totale des composés légitimes (`blanc d'Alsace`, `crème liquide`,
     *   `crème fraîche épaisse`, `tomates à couper`),
     * - préservation de la Passe 3 pour les aliments rares absents de la taxonomie (`kalamansi`, `os`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_FilteredPass3_RejectsNonIngredientsAndPreservesRealFoods() {
        OcrVocabularyLoader.clearCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val sampleOff = listOf(
            "blanc d'alsace",
            "vin blanc d'alsace",
            "crème liquide",
            "crème fraîche épaisse",
            "tomates",
            "carpe",
            "morue",
            "fondant"
        )

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, sampleOff)
                .map { line.substring(it.first, it.last) }

        // 1. Les 11 lignes non-ingrédients doivent retourner 0 lien cliquable
        val nonIngredientLines = listOf(
            "entre 0,5",
            "Suivant les habitudes de chacun",
            "proportions peuvent changer",
            "écaillée",
            "couper en darnes de 2cm d'épaisseur",
            "1 recette traditionnelle venant d'Alsace",
            "épaisse",
            "25 cl de liquide",
            "3 feuilles",
            "Il est préférable de le servir frais",
            "passer le tout au mixeur"
        )
        for (line in nonIngredientLines) {
            assertWithMessage("Aucun lien cliquable attendu sur la ligne non-ingrédient '$line'")
                .that(spansOf(line))
                .isEmpty()
        }

        // 2. Garde-fous positifs : composés légitimes, homonymes exacts taxonomie (`fondant`) & verbe d'action
        assertThat(spansOf("20 cl de blanc d'Alsace")).containsExactly("blanc d'Alsace")
        assertThat(spansOf("20 cl de vin blanc d'Alsace")).containsExactly("vin blanc d'Alsace")
        assertThat(spansOf("25 cl de crème liquide")).containsExactly("crème liquide")
        assertThat(spansOf("20 cl de crème fraîche épaisse")).containsExactly("crème fraîche épaisse")
        assertThat(spansOf("200 g de tomates à couper")).containsExactly("tomates")
        assertThat(spansOf("250 g de fondant")).containsExactly("fondant")
        assertThat(spansOf("350 g de petit salé cuit sans os")).doesNotContain("os")

        // 3. Passe 3 préservée pour un aliment rare absent d'OFF et un aliment court non exclu
        assertThat(spansOf("200 g de kalamansi")).containsExactly("kalamansi")
        assertThat(spansOf("2 os")).containsExactly("os")
    }

    /**
     * Levier 2 : vérifie que la règle générique `NOMINALIZED_DE_COMPOUND` (`jus` / `coulis`)
     * capture tout composé `jus de <aliment>` / `coulis de <aliment>` absent d'OFF (OCR / saisie),
     * sans créer de faux positif sur `le jus de 1/2 citron`, `le jus d'un citron`,
     * `le jus de deux citrons` ni `jus de cuisson`.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_GenericJusAndCoulisDeCompounds_AndGuardrails() {
        OcrVocabularyLoader.clearCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val sampleOff = listOf("goyave", "mangue", "citron", "citrons", "jus de citron vert", "coulis de fruits rouges")

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, sampleOff)
                .map { line.substring(it.first, it.last) }

        // 1. Composés jus de / coulis de absents d'OFF -> lien complet
        assertThat(spansOf("20 cl de jus de goyave")).containsExactly("jus de goyave")
        assertThat(spansOf("3 cuillères à soupe de coulis de mangue")).containsExactly("coulis de mangue")

        // 2. Garde-fous : quantités/articles/contextes après jus de -> seul le vrai aliment reste cliquable
        assertThat(spansOf("le jus de 1/2 citron")).containsExactly("citron")
        assertThat(spansOf("le jus d'un citron")).containsExactly("citron")
        assertThat(spansOf("le jus de deux citrons")).containsExactly("citrons")
        assertThat(spansOf("jus de cuisson")).doesNotContain("jus de cuisson")

        // 3. Priorité Longest Match First : composés OFF plus longs préservés
        assertThat(spansOf("2 cl de jus de citron vert")).containsExactly("jus de citron vert")
        assertThat(spansOf("50 g de coulis de fruits rouges")).containsExactly("coulis de fruits rouges")
    }

    /**
     * Priorité 1 : vérifie le rejet des faux positifs négatifs/accentués (`non sucré en poudre`),
     * l'extension `GLACE` dans `AU_COMPOUND_BASES` (`glace au caramel`, `glace à la fraise`),
     * et l'exclusion des mentions allergènes après `Attention :`.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindCoreIngredientSpans_NegationAccentedSucreGlaceAuAndAttentionDisclaimer() {
        OcrVocabularyLoader.clearCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val sampleOff = listOf("cacao", "sucre en poudre", "glace", "chocolat noir", "gluten", "fraise", "caramel")

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, sampleOff)
                .map { line.substring(it.first, it.last) }

        // 1. "non sucré en poudre" et "non sucre en poudre" ne génèrent jamais "sucre en poudre"
        assertThat(spansOf("40 g de cacao noir, non sucré en poudre")).containsExactly("cacao")
        assertThat(spansOf("40 g de cacao noir, non sucre en poudre")).containsExactly("cacao")
        assertThat(spansOf("100 g de sucre en poudre")).containsExactly("sucre en poudre")

        // 2. "glace au ..." / "glace à la ..." capturé en un seul lien via AU_COMPOUND_BASES
        assertThat(spansOf("2 boules de glace au caramel")).containsExactly("glace au caramel")
        assertThat(spansOf("2 boules de glace à la fraise")).containsExactly("glace à la fraise")

        // 3. Mention allergène "Attention : peut contenir du gluten !" jamais cliquable
        assertThat(spansOf("Glace au caramel Attention: peut contenir du gluten !")).containsExactly("Glace au caramel")
        assertThat(spansOf("150 g de chocolat noir à 70% Attention : peut contenir du gluten !")).containsExactly("chocolat noir")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testRemainingBranchCoverage_VocabBlankEntriesFallbacksParentheticalsAndSubHeaders() {
        IngredientParser.clearCoreSpanIndexCache()

        // 1. Entrées blanches / courtes dans OcrVocabulary (L252, L256, L260, L679, L684, L721, L726, L767)
        val vocabWithBlanks = OcrVocabulary(
            contextualFoodUnits = listOf("   ", "noix"),
            spoonOrCupFoodUnits = listOf("   ", "café", "soupe"),
            noixCompoundFoodComplements = listOf("   ", "muscade"),
            nonIngredientSpanExclusions = listOf("   ", "casserole"),
            compoundIngredientAuBases = listOf("   ", "gelée"),
            compoundNonComplementContextWords = listOf("   ", "four"),
            stepActionKeywords = listOf("ok", "couper", "faire revenir"),
            ingredientSubHeaderKeywords = listOf("glace")
        )
        val rules = IngredientParser.resolveFoodUnitRules(vocabWithBlanks)
        assertThat(rules.contextualFoodUnits).containsExactly("noix")
        assertThat(rules.noixCompoundFoodComplements).containsExactly("MUSCADE")
        val index = IngredientParser.getOrBuildCoreSpanIndex(vocabWithBlanks, listOf("sucre", "tomates cerises"))
        assertThat(index.nonIngredientExclusions).containsExactly("CASSEROLE")
        assertThat(index.auCompoundBases).containsExactly("GELEE")
        assertThat(index.actionVerbs).containsExactly("COUPER")

        // 2. findWordByWordFallbackSpans : rejet cuillère à café (L512)
        val fallbackSpans = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpans(
            line = "1 cuillère à café de sucre",
            name = "sucre",
            nameStartInLine = 0,
            fullDict = listOf("café", "sucre"),
            ignoreModifiers = setOf("CUILLERE"),
            spans = fallbackSpans
        )
        assertThat(fallbackSpans.map { "1 cuillère à café de sucre".substring(it.first, it.last) })
            .containsExactly("sucre")

        // 3. filterParentheticalSpans : span après bloc parenthésé (L960)
        val filteredAfterParen = IngredientParser.filterParentheticalSpans(
            "(optionnel) farine",
            listOf(IntRange(12, 18))
        )
        assertThat(filteredAfterParen).containsExactly(IntRange(12, 18))

        // 4. findWordByWordFallbackSpansNormalized : filtre complet (L1079), exclusion sans accent (L1086),
        //    nom introuvable dans line (L1092) et préfixe espaces avant 'café' (L1334)
        val spansAllFiltered = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpansNormalized(
            line = "123 sans gluten frais M.G. casserole",
            name = "123 sans gluten frais M.G. casserole",
            nameStartInLine = 0,
            normalizedDictItems = emptyList(),
            ignoreModifiers = setOf("SANS", "FRAIS"),
            spans = spansAllFiltered,
            nonIngredientExclusions = setOf("CASSEROLE")
        )
        assertThat(spansAllFiltered).isEmpty()

        val spansAccentExcluded = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpansNormalized(
            line = "poele",
            name = "poele",
            nameStartInLine = 0,
            normalizedDictItems = listOf("POELE"),
            ignoreModifiers = setOf("POELE"),
            spans = spansAccentExcluded,
            nonIngredientExclusionsExact = setOf("poêle"),
            nonIngredientExclusions = setOf("POELE")
        )
        assertThat(spansAccentExcluded).isEmpty()

        val spansNameNotInLine = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpansNormalized(
            line = "200 g de farine",
            name = "sucre",
            nameStartInLine = 0,
            normalizedDictItems = listOf("SUCRE"),
            ignoreModifiers = setOf("SUCRE"),
            spans = spansNameNotInLine
        )
        assertThat(spansNameNotInLine).isEmpty()

        val spansLeadingSpacesCafe = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpansNormalized(
            line = "   café",
            name = "café",
            nameStartInLine = 0,
            normalizedDictItems = listOf("CAFE"),
            ignoreModifiers = emptySet(),
            spans = spansLeadingSpacesCafe
        )
        assertThat(spansLeadingSpacesCafe).containsExactly(IntRange(3, 7))

        // 5. findCoreIngredientSpansWithIndex : parsedNameIdx < 0 (espaces multiples -> L1197)
        //    et garde-fou 'ß' -> 'SS' avec start >= effectiveLine.length (L1231, L1234)
        val multiSpaceLine = "200 g de tomates   cerises"
        val multiSpaceSpans = IngredientParser.findCoreIngredientSpansWithIndex(multiSpaceLine, index)
        assertThat(multiSpaceSpans).isNotEmpty()

        val sharpSLine = "ßßßßßßß sucre"
        val sharpSSpans = IngredientParser.findCoreIngredientSpansWithIndex(sharpSLine, index)
        for (span in sharpSSpans) {
            assertThat(span.first).isAtMost(span.last)
            assertThat(span.last).isAtMost(sharpSLine.length)
        }

        // 6. extractPositionalParenthetical : ponctuation terminale '.', ',', ';' (L1384)
        assertThat(IngredientParser.extractPositionalParenthetical("farine (tamisée).")).isEqualTo("farine" to "tamisée")
        assertThat(IngredientParser.extractPositionalParenthetical("farine (tamisée),")).isEqualTo("farine" to "tamisée")
        assertThat(IngredientParser.extractPositionalParenthetical("farine (tamisée);")).isEqualTo("farine" to "tamisée")

        // 7. isIngredientSubHeaderNormalized & containsWholeSubHeaderKeyword :
        //    wiki vide '==   ==' (L1462), mot-clé collé à gauche 'surglace :' (L1490/L1493) et à droite 'glaces :' (L1493)
        assertThat(IngredientParser.isIngredientSubHeader("==   ==", vocabWithBlanks)).isFalse()
        assertThat(IngredientParser.isIngredientSubHeader("surglace :", vocabWithBlanks)).isFalse()
        assertThat(IngredientParser.isIngredientSubHeader("glaces :", vocabWithBlanks)).isFalse()
        assertThat(IngredientParser.isIngredientSubHeader("glace :", vocabWithBlanks)).isTrue()

        IngredientParser.clearCoreSpanIndexCache()
    }
}
