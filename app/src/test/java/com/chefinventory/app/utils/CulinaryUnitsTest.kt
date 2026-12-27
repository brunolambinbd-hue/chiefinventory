package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Before
import org.junit.Test

class CulinaryUnitsTest {

    private lateinit var vocabulary: OcrVocabulary

    @Before
    fun setUp() {
        vocabulary = OcrVocabularyLoader.loadFromProjectResources()
    }

    @Test
    fun `IngredientParser should correctly parse new unit abbreviation c a s`() {
        val parsed = IngredientParser.parse("2 c. à s. de mayonnaise", vocabulary.culinaryMeasurementUnits)

        assertThat(parsed.quantity).isEqualTo(2.0)
        assertThat(parsed.unit).isEqualTo("c. à s.")
        assertThat(parsed.name).isEqualTo("mayonnaise")
    }

    @Test
    fun `IngredientParser should correctly parse new unit abbreviation c a c`() {
        val parsed = IngredientParser.parse("1 c. à c. de miel", vocabulary.culinaryMeasurementUnits)

        assertThat(parsed.quantity).isEqualTo(1.0)
        assertThat(parsed.unit).isEqualTo("c. à c.")
        assertThat(parsed.name).isEqualTo("miel")
    }

    @Test
    fun `IngredientParser should correctly parse new unit abbreviation c a d and c a dessert`() {
        val parsed1 = IngredientParser.parse("1 c. à d. de rhum", vocabulary.culinaryMeasurementUnits)
        assertThat(parsed1.quantity).isEqualTo(1.0)
        assertThat(parsed1.unit).isEqualTo("c. à d.")
        assertThat(parsed1.name).isEqualTo("rhum")

        val parsed2 = IngredientParser.parse("1 c. à dessert de rhum", vocabulary.culinaryMeasurementUnits)
        assertThat(parsed2.quantity).isEqualTo(1.0)
        assertThat(parsed2.unit).isEqualTo("c. à dessert")
        assertThat(parsed2.name).isEqualTo("rhum")
    }

    @Test
    fun `IngredientParser should correctly parse plural units and abbreviations dynamically`() {
        val customUnits = vocabulary.culinaryMeasurementUnits

        val parsed1 = IngredientParser.parse("3 cuillères à soupe de farine", customUnits)
        assertThat(parsed1.quantity).isEqualTo(3.0)
        assertThat(parsed1.unit).isEqualTo("cuillères à soupe")
        assertThat(parsed1.name).isEqualTo("farine")

        val parsed2 = IngredientParser.parse("4 gousses d'ail", customUnits)
        assertThat(parsed2.quantity).isEqualTo(4.0)
        assertThat(parsed2.unit).isEqualTo("gousses")
        assertThat(parsed2.name).isEqualTo("ail")

        val parsed3 = IngredientParser.parse("2 bottes de persil", customUnits)
        assertThat(parsed3.quantity).isEqualTo(2.0)
        assertThat(parsed3.unit).isEqualTo("bottes")
        assertThat(parsed3.name).isEqualTo("persil")

        val parsed4 = IngredientParser.parse("3 sachets de levure", customUnits)
        assertThat(parsed4.quantity).isEqualTo(3.0)
        assertThat(parsed4.unit).isEqualTo("sachets")
        assertThat(parsed4.name).isEqualTo("levure")

        val parsed5 = IngredientParser.parse("2 verres d'eau", customUnits)
        assertThat(parsed5.quantity).isEqualTo(2.0)
        assertThat(parsed5.unit).isEqualTo("verres")
        assertThat(parsed5.name).isEqualTo("eau")

        val parsed6 = IngredientParser.parse("2 filets d'huile d'olive", customUnits)
        assertThat(parsed6.quantity).isEqualTo(2.0)
        assertThat(parsed6.unit).isEqualTo("filets")
        assertThat(parsed6.name).isEqualTo("huile d'olive")

        val parsed7 = IngredientParser.parse("3 brins d'aneth", customUnits)
        assertThat(parsed7.quantity).isEqualTo(3.0)
        assertThat(parsed7.unit).isEqualTo("brins")
        assertThat(parsed7.name).isEqualTo("aneth")
    }

    @Test
    fun `Ocr1Corrector and IngredientParser should handle casde and cacde typos from ocr_repairs`() {
        val normalized1 = Ocr1Corrector.normalize("2 casde mayonnaise", vocabulary.ocrSpellingRepairs)
        val parsed1 = IngredientParser.parse(normalized1, vocabulary.culinaryMeasurementUnits)
        assertThat(parsed1.quantity).isEqualTo(2.0)
        assertThat(parsed1.unit).isAnyOf("c. à s.", "c. à soupe")
        assertThat(parsed1.name).isEqualTo("mayonnaise")

        val normalized2 = Ocr1Corrector.normalize("1 cacde miel", vocabulary.ocrSpellingRepairs)
        val parsed2 = IngredientParser.parse(normalized2, vocabulary.culinaryMeasurementUnits)
        assertThat(parsed2.quantity).isEqualTo(1.0)
        assertThat(parsed2.unit).isAnyOf("c. à c.", "c. à café")
        assertThat(parsed2.name).isEqualTo("miel")
    }

    @Test
    fun `vocabulary should load all culinary_measurement_units from XML`() {
        assertThat(vocabulary.culinaryMeasurementUnits).contains("c. à s.")
        assertThat(vocabulary.culinaryMeasurementUnits).contains("c. à c.")
        assertThat(vocabulary.culinaryMeasurementUnits).contains("c. à d.")
        assertThat(vocabulary.culinaryMeasurementUnits).contains("c. à dessert")
        assertThat(vocabulary.culinaryMeasurementUnits).contains("cuillères à soupe")
        assertThat(vocabulary.culinaryMeasurementUnits).contains("gousses")
        assertThat(vocabulary.culinaryMeasurementUnits).contains("sachets")
        assertThat(vocabulary.culinaryMeasurementUnits).contains("boules")
        assertThat(vocabulary.culinaryMeasurementUnits).contains("boule")
        assertThat(vocabulary.culinaryMeasurementUnits).contains("bouteilles")
        assertThat(vocabulary.culinaryMeasurementUnits).contains("bouteille")
        assertThat(vocabulary.culinaryMeasurementUnits).contains("briques")
        assertThat(vocabulary.culinaryMeasurementUnits).contains("brique")
    }

    /**
     * Vérifie que les nouvelles unités culinaires (`boule(s)`, `bouteille(s)`, `brique(s)`)
     * sont correctement extraites par [IngredientParser.parse] au singulier comme au pluriel.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseNewCulinaryUnits_BouleBouteilleBrique_SingularAndPlural() {
        val units = vocabulary.culinaryMeasurementUnits

        val bouleSingle = IngredientParser.parse("1 boule de mozzarella", units)
        assertThat(bouleSingle.quantity).isEqualTo(1.0)
        assertThat(bouleSingle.unit).isEqualTo("boule")
        assertThat(bouleSingle.name).isEqualTo("mozzarella")

        val boulePlural = IngredientParser.parse("2 boules de mozzarella di buffala", units)
        assertThat(boulePlural.quantity).isEqualTo(2.0)
        assertThat(boulePlural.unit).isEqualTo("boules")
        assertThat(boulePlural.name).isEqualTo("mozzarella di buffala")

        val bouteilleSingle = IngredientParser.parse("1 bouteille de vin blanc", units)
        assertThat(bouteilleSingle.quantity).isEqualTo(1.0)
        assertThat(bouteilleSingle.unit).isEqualTo("bouteille")
        assertThat(bouteilleSingle.name).isEqualTo("vin blanc")

        val bouteillePlural = IngredientParser.parse("2 bouteilles de bière", units)
        assertThat(bouteillePlural.quantity).isEqualTo(2.0)
        assertThat(bouteillePlural.unit).isEqualTo("bouteilles")
        assertThat(bouteillePlural.name).isEqualTo("bière")

        val briqueSingle = IngredientParser.parse("1 brique de crème fraîche liquide", units)
        assertThat(briqueSingle.quantity).isEqualTo(1.0)
        assertThat(briqueSingle.unit).isEqualTo("brique")
        assertThat(briqueSingle.name).isEqualTo("crème fraîche liquide")

        val briquePlural = IngredientParser.parse("2 briques de coulis de tomates", units)
        assertThat(briquePlural.quantity).isEqualTo(2.0)
        assertThat(briquePlural.unit).isEqualTo("briques")
        assertThat(briquePlural.name).isEqualTo("coulis de tomates")
    }

    /**
     * Test de non-régression vérifiant l'ordre Longest Match First dans `culinary_measurement_units`
     * (aucune forme singulière ou préfixe ne doit précéder sa forme plurielle ou plus longue).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCulinaryMeasurementUnits_RespectsLongestMatchFirstForPlurals() {
        val units = vocabulary.culinaryMeasurementUnits
        val pluralSingularPairs = listOf(
            "boules" to "boule",
            "bouteilles" to "bouteille",
            "briques" to "brique",
            "barquettes" to "barquette",
            "boîtes" to "boîte",
            "gousses" to "gousse",
            "cuillères à soupe" to "cuillère"
        )

        for ((longer, shorter) in pluralSingularPairs) {
            val longerIdx = units.indexOf(longer)
            val shorterIdx = units.indexOf(shorter)
            assertWithMessage("'$longer' doit apparaître avant '$shorter' (Longest Match First)")
                .that(longerIdx)
                .isAtLeast(0)
            assertWithMessage("'$shorter' doit être présent dans culinary_measurement_units")
                .that(shorterIdx)
                .isAtLeast(0)
            assertWithMessage("'$longer' (idx=$longerIdx) doit précéder '$shorter' (idx=$shorterIdx)")
                .that(longerIdx)
                .isLessThan(shorterIdx)
        }
    }

    /**
     * Test de non-régression vérifiant que l'ajout des unités (`boule`, `bouteille`, `brique`)
     * ne perturbe pas les ingrédients composés ni la désambiguïsation OCR moules/boules.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testNewCulinaryUnits_NonRegressionOnCompoundNamesAndMusselDisambiguation() {
        val units = vocabulary.culinaryMeasurementUnits

        // 1. "1/2 boîte de boules de melon au sirop" conserve "boîte" comme unité principale
        val melon = IngredientParser.parse("1/2 boîte de boules de melon au sirop", units)
        assertThat(melon.quantity).isEqualTo(0.5)
        assertThat(melon.unit).isEqualTo("boîte")
        assertThat(melon.name).isEqualTo("boules de melon au sirop")

        // 2. "1 bouquet garni" n'est pas tronqué en unité "bouquet" + nom "garni"
        val bouquetGarni = IngredientParser.parse("1 bouquet garni", units)
        assertThat(bouquetGarni.quantity).isEqualTo(1.0)
        assertThat(bouquetGarni.unit).isNull()
        assertThat(bouquetGarni.name).isEqualTo("bouquet garni")

        // 3. Accord pluriel automatique sur "2 boule de mozzarella" et préservation moules/boules
        val beautified = Ocr5BeautifierIngredient.beautifyIngredients(
            listOf("2 boule de mozzarella", "1 kg de boules de Zélande"),
            offTaxonomyList = listOf("mozzarella", "moules", "moules de Zélande")
        )
        assertThat(beautified).containsExactly(
            "2 boules de mozzarella",
            "1 kg de moules de Zélande"
        )
    }

    /**
     * Vérifie le parsing des variantes de cuillerées, cuillers, cuillères à thé et tasses à café
     * ainsi que l'ordre Longest Match First dans `culinary_measurement_units`.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseSpoonAndCupVariants_CuillereeCuillerTheTasse() {
        val units = vocabulary.culinaryMeasurementUnits

        val parsedCuillereeCafe = IngredientParser.parse("1 cuillerée à café de cannelle en poudre", units)
        assertThat(parsedCuillereeCafe.quantity).isEqualTo(1.0)
        assertThat(parsedCuillereeCafe.unit).isEqualTo("cuillerée à café")
        assertThat(parsedCuillereeCafe.name).isEqualTo("cannelle en poudre")

        val parsedCuillereesSoupe = IngredientParser.parse("2 cuillerées à soupe de sucre", units)
        assertThat(parsedCuillereesSoupe.quantity).isEqualTo(2.0)
        assertThat(parsedCuillereesSoupe.unit).isEqualTo("cuillerées à soupe")
        assertThat(parsedCuillereesSoupe.name).isEqualTo("sucre")

        val parsedCuillerCafe = IngredientParser.parse("1 cuiller à café de cannelle en poudre", units)
        assertThat(parsedCuillerCafe.quantity).isEqualTo(1.0)
        assertThat(parsedCuillerCafe.unit).isEqualTo("cuiller à café")
        assertThat(parsedCuillerCafe.name).isEqualTo("cannelle en poudre")

        val parsedCuillersCafe = IngredientParser.parse("6 cuillers à café de ciboulette ciselée", units)
        assertThat(parsedCuillersCafe.quantity).isEqualTo(6.0)
        assertThat(parsedCuillersCafe.unit).isEqualTo("cuillers à café")
        assertThat(parsedCuillersCafe.name).isEqualTo("ciboulette ciselée")

        val parsedCuilleresThe = IngredientParser.parse("2 cuillères à thé de fécule de maïs", units)
        assertThat(parsedCuilleresThe.quantity).isEqualTo(2.0)
        assertThat(parsedCuilleresThe.unit).isEqualTo("cuillères à thé")
        assertThat(parsedCuilleresThe.name).isEqualTo("fécule de maïs")

        val parsedTasseCafe = IngredientParser.parse("1/2 tasse à café de jus de citron vert", units)
        assertThat(parsedTasseCafe.quantity).isEqualTo(0.5)
        assertThat(parsedTasseCafe.unit).isEqualTo("tasse à café")
        assertThat(parsedTasseCafe.name).isEqualTo("jus de citron vert")

        val orderingPairs = listOf(
            "cuillerées à café" to "cuillerée",
            "cuillerée à café" to "cuillerée",
            "cuillers à café" to "cuiller",
            "cuiller à café" to "cuiller",
            "tasses à café" to "tasse",
            "tasse à café" to "tasse",
            "noisettes" to "noisette"
        )
        for ((longer, shorter) in orderingPairs) {
            assertWithMessage("'$longer' doit précéder '$shorter' (Longest Match First)")
                .that(units.indexOf(longer))
                .isLessThan(units.indexOf(shorter))
        }
    }
}
