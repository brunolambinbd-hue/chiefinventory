package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Suite de tests unitaires de Type B vérifiant le comportement et les règles de beautification d'ingrédients de [Ocr5BeautifierIngredient].
 */
class Ocr5BeautifierIngredientTest {

    private lateinit var vocabulary: OcrVocabulary

    @Before
    fun setUp() {
        OcrVocabularyLoader.clearCache()
        vocabulary = OcrVocabularyLoader.loadFromProjectResources()
    }

    @After
    fun tearDown() {
        OcrVocabularyLoader.clearCache()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyIngredients_CapitalizesFirstLetterAndHandlesUppercaseDigitsAndEmpty() {
        val input = listOf("sel", "poivre du moulin", "2 carottes", "Farine", "", "   ")
        val expected = listOf("Sel", "Poivre du moulin", "2 carottes", "Farine")

        val result = Ocr5BeautifierIngredient.beautifyIngredients(input)
        assertWithMessage("Les ingrédients doivent être majusculés en premier caractère et les lignes vides purgées")
            .that(result)
            .containsExactlyElementsIn(expected)
            .inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyIngredients_FiltersOutResidualHeadersAndTrashWords() {
        val input = listOf("INGRÉDIENTS:", "ingredients:", "composition:", "ngrédients:", "les", "du", "200 g de farine")
        val expected = listOf("200 g de farine")

        val result = Ocr5BeautifierIngredient.beautifyIngredients(input)
        assertWithMessage("Les en-têtes d'ingrédients résiduels et articles isolés doivent être éliminés")
            .that(result)
            .containsExactlyElementsIn(expected)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyIngredients_MergesOrphanVarietyQualifiers() {
        val vocabulary = OcrVocabularyLoader.loadFromProjectResources()
        val input = listOf("200 g de haricots", "princesses")

        val result = Ocr5BeautifierIngredient.beautifyIngredients(
            input,
            vocabulary.baseIngredientsExpectingVariety,
            vocabulary.ingredientVarietyQualifiers
        )

        assertWithMessage("Le qualificatif de variété orphelin 'princesses' doit être regroupé avec '200 g de haricots'")
            .that(result)
            .containsExactly("200 g de haricots princesses")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testApplyFrenchPluralIfQuantityGreaterThanOne_AllBranches() {
        val vocabulary = OcrVocabularyLoader.loadFromProjectResources()

        // 1. Quantity null or <= 1 -> unchanged
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("sel", null, vocabulary)).isEqualTo("sel")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("1 gousse d'ail", 1.0, vocabulary)).isEqualTo("1 gousse d'ail")

        // 2. Unit present in container units -> pluralized unit
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 gousse d'ail", 2.0, vocabulary)).isEqualTo("2 gousses d'ail")

        // 3. Unit present but not container unit (e.g. g, cl) -> unchanged
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("200 g de farine", 200.0, vocabulary)).isEqualTo("200 g de farine")

        // 4. No unit, target word ends with s or x -> unchanged
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 radis", 2.0, vocabulary)).isEqualTo("2 radis")

        // 5. No unit, target word ends with eau/eu -> pluralized with x
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 nouveau poireau", 2.0, vocabulary)).isEqualTo("2 nouveau poireaux")

        // 6. No unit, target word regular -> pluralized with s
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 petite tomate", 2.0, vocabulary)).isEqualTo("2 petite tomates")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyIngredients_MusselContextAndTypoElisionAndGeneratedMethods() {
        assertWithMessage("Ocr5BeautifierIngredient doit générer une représentation textuelle valide")
            .that(Ocr5BeautifierIngredient.toString())
            .contains("Ocr5BeautifierIngredient")

        // Mussel context: "boules" -> "moules"
        val inputMussels = listOf("1 douzaine de boules de Zeeland")
        val resultMussels = Ocr5BeautifierIngredient.beautifyIngredients(inputMussels)
        assertThat(resultMussels).containsExactly("1 douzaine de moules de Zeeland")

        // Dessert context: "boules" preserved
        val inputDessert = listOf("1 boule de glace vanille sur du melon")
        val resultDessert = Ocr5BeautifierIngredient.beautifyIngredients(inputDessert)
        assertThat(resultDessert).containsExactly("1 boule de glace vanille sur du melon")

        // Typo correction with elision prefix: "d'hoile" -> "d'huile", "d’hoile" -> "d’huile"
        val inputElision = listOf("2 c. à soupe d'hoile d'olive", "1 c. à soupe d’hoile d'olive")
        val resultElision = Ocr5BeautifierIngredient.beautifyIngredients(inputElision)
        assertThat(resultElision).containsExactly("2 c. à soupe d'huile d'olive", "1 c. à soupe d’huile d'olive")

        // Mozzarella / Glace / Pain / Pate context: preserves 'boule'
        val inputMozza = listOf("1 boule de mozzarella", "1 boule de glace", "1 boule de pain", "1 boule de pate")
        val resultMozza = Ocr5BeautifierIngredient.beautifyIngredients(inputMozza)
        assertThat(resultMozza).containsExactly("1 boule de mozzarella", "1 boule de glace", "1 boule de pain", "1 boule de pate")

        // Mussel context: "bouchot", "mariniere", "marinière", "zelande", "zélande", "parc", "boule" (singular)
        val inputMussel2 = listOf("1 kg de boule de bouchot", "1 kg de boules mariniere", "1 kg de boules de zelande")
        val resultMussel2 = Ocr5BeautifierIngredient.beautifyIngredients(inputMussel2)
        assertThat(resultMussel2).containsExactly("1 kg de moules de bouchot", "1 kg de moules mariniere", "1 kg de moules de zelande")

        // Plural rules for -eau and -eu and container unit
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 couteau", 2.0, vocabulary)).isEqualTo("2 couteaux")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 pneu", 2.0, vocabulary)).isEqualTo("2 pneux")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("   ", 2.0, vocabulary)).isEqualTo("   ")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 maïs", 2.0, vocabulary)).isEqualTo("2 maïs")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 choux", 2.0, vocabulary)).isEqualTo("2 choux")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 gousse d'ail", 2.0, vocabulary)).isEqualTo("2 gousses d'ail")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("1 gousse d'ail", 1.0, vocabulary)).isEqualTo("1 gousse d'ail")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 g de farine", 2.0, vocabulary)).isEqualTo("2 g de farine")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2", 2.0, vocabulary)).isEqualTo("2")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyIngredients_BranchCoverageExhaustive() {
        // Non-elision prefix with apostrophe "s'il" and hyphen "d-hoile"
        val inputNonElision = listOf("2 c. à soupe s'il vous plaît", "2 c. à soupe d-hoile", "d'", "farine", "2 c. à s. d’hoile d'olive")
        val resNonElision = Ocr5BeautifierIngredient.beautifyIngredients(inputNonElision)
        assertThat(resNonElision).containsAtLeast("2 c. à soupe s'il vous plaît", "2 c. à soupe d-hoile", "Farine")

        // Mussel context with "douzaine", "mariniere", "parc", "zelande"
        val inputDouzaine = listOf("1 douzaine de boules", "1 kg de boules de parc", "1 kg de boules mariniere", "1 kg de boules de zélande")
        val resDouzaine = Ocr5BeautifierIngredient.beautifyIngredients(inputDouzaine)
        assertThat(resDouzaine).containsAtLeast("1 douzaine de moules", "1 kg de moules de parc")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testApplyFrenchPluralIfQuantityGreaterThanOne_Coverage() {
        // 1. Singular container unit with quantity > 1.0 -> pluralizes container
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 gousse d'ail", 2.0, vocabulary)).isEqualTo("2 gousses d'ail")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 tranche de pain", 2.0, vocabulary)).isEqualTo("2 tranches de pain")

        // 2. Non-container unit (e.g. 'g', 'cl', 'kg') -> returns cleanedLine unchanged
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("250 g de farine", 250.0, vocabulary)).isEqualTo("250 g de farine")

        // 3. Countable ingredient without unit -> pluralizes target word
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 pomme", 2.0, vocabulary)).isEqualTo("2 pommes")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 gâteau", 2.0, vocabulary)).isEqualTo("2 gâteaux")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 jsp", 2.0, vocabulary)).isEqualTo("2 jsps")

        // 4. Quantity null or <= 1.0 or blank line -> returns cleanedLine
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("1 pomme", 1.0, vocabulary)).isEqualTo("1 pomme")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("pomme", null, vocabulary)).isEqualTo("pomme")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("", 2.0, vocabulary)).isEqualTo("")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testApplyFrenchPluralIfQuantityGreaterThanOne_CountableContainersVsMassUnits() {
        // 1. Countable container units (gousse, tranche, boite, sachet) -> pluralized
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 gousse d'ail", 2.0, vocabulary)).isEqualTo("2 gousses d'ail")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 tranche de pain", 2.0, vocabulary)).isEqualTo("2 tranches de pain")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 boite de tomates", 2.0, vocabulary)).isEqualTo("2 boites de tomates")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 sachet de levure", 2.0, vocabulary)).isEqualTo("2 sachets de levure")

        // 2. Abbreviated / Mass / Volume units (g, kg, cl, dl, l) -> preserved unchanged
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("250 g de farine", 250.0, vocabulary)).isEqualTo("250 g de farine")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("10 cl de lait", 10.0, vocabulary)).isEqualTo("10 cl de lait")
        assertThat(Ocr5BeautifierIngredient.applyFrenchPluralIfQuantityGreaterThanOne("2 kg de pommes", 2.0, vocabulary)).isEqualTo("2 kg de pommes")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCorrectMusselContextWord_DirectIsolationCoverage() {
        // 1. Mussel context with 'boules' -> converts 'boules' to 'moules'
        val corrected1 = Ocr5BeautifierIngredient.correctMusselContextWord("1 kg de boules de zélande", vocabulary)
        assertThat(corrected1).isEqualTo("1 kg de moules de zélande")

        // 2. Dessert/Fruit context -> preserves 'boules'
        val corrected2 = Ocr5BeautifierIngredient.correctMusselContextWord("3 boules de glace au melon", vocabulary)
        assertThat(corrected2).isEqualTo("3 boules de glace au melon")

        // 3. Mussel context WITHOUT 'boules' -> evaluates (isMusselContext = true, Regex.containsMatchIn = false)
        val corrected3 = Ocr5BeautifierIngredient.correctMusselContextWord("1 kg de moules de zélande", vocabulary)
        assertThat(corrected3).isEqualTo("1 kg de moules de zélande")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCorrectWordWithLevenshtein_DirectIsolationCoverage() {
        val fullDict = listOf("poulet", "farine", "tomate")
        val dictHashSet = fullDict.map { OcrLevenshteinUtils.stripAccents(it) }.toSet()
        val trash = setOf("de", "du", "la")
        val adj = setOf("frais", "bio")

        // 1. Word already in dict -> unchanged
        val res1 = Ocr5BeautifierIngredient.correctWordWithLevenshtein("200 g de poulet", "poulet", fullDict, dictHashSet, trash, adj)
        assertThat(res1).isEqualTo("200 g de poulet")

        // 2. Misspelled word with straight apostrophe ("d'pouleut" -> "d'poulet")
        val res2 = Ocr5BeautifierIngredient.correctWordWithLevenshtein("200 g d'pouleut", "d'pouleut", fullDict, dictHashSet, trash, adj)
        assertThat(res2).isEqualTo("200 g d'poulet")

        // 3. Misspelled word with curly apostrophe ’ (U+2019) -> evaluates cleanLower[1] == '’'
        val res3 = Ocr5BeautifierIngredient.correctWordWithLevenshtein("200 g d’pouleut", "d’pouleut", fullDict, dictHashSet, trash, adj)
        assertThat(res3).isEqualTo("200 g d’poulet")

        // 4. Plural difference only -> evaluates !isPluralDiffOnly to false
        val res4 = Ocr5BeautifierIngredient.correctWordWithLevenshtein("200 g de poulets", "poulets", listOf("poulet"), setOf("poulet"), trash, adj)
        assertThat(res4).isEqualTo("200 g de poulets")

        // 5. Misspelled word (dist = 1) not matching in cleanedLine -> evaluates pattern.containsMatchIn to false
        val res5 = Ocr5BeautifierIngredient.correctWordWithLevenshtein("200 g de tomate", "pouleut", fullDict, dictHashSet, trash, adj)
        assertThat(res5).isEqualTo("200 g de tomate")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifySingleIngredientLine_DirectIsolationCoverage() {
        val fullDict = listOf("poulet", "farine")
        val dictHashSet = fullDict.map { OcrLevenshteinUtils.stripAccents(it) }.toSet()
        val trash = setOf("de", "du")
        val adj = setOf("frais")

        // Cleans bullet and capitalizes first letter
        val res = Ocr5BeautifierIngredient.beautifySingleIngredientLine("• 200 g de poulet.", vocabulary, fullDict, dictHashSet, trash, adj)
        assertThat(res).isEqualTo("200 g de poulet")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testApplyLevenshteinReplacement_DirectIsolationCoverage() {
        // 1. Valid replacement ("pouleut" -> "poulet")
        val res1 = Ocr5BeautifierIngredient.applyLevenshteinReplacement("200 g de pouleut", "pouleut", "pouleut", "poulet", "")
        assertThat(res1).isEqualTo("200 g de poulet")

        // 2. Distance exceeds max allowed ("xyz" -> "poulet" distance 6 > 1) -> returns cleanedLine
        val res2 = Ocr5BeautifierIngredient.applyLevenshteinReplacement("200 g de xyz", "xyz", "xyz", "poulet", "")
        assertThat(res2).isEqualTo("200 g de xyz")

        // 3. Plural difference only ("poulets" -> "poulet") -> returns cleanedLine
        val res3 = Ocr5BeautifierIngredient.applyLevenshteinReplacement("200 g de poulets", "poulets", "poulets", "poulet", "")
        assertThat(res3).isEqualTo("200 g de poulets")

        // 4. Pattern not matching in cleanedLine ("pouleut" not in "200 g de tomate") -> returns cleanedLine
        val res4 = Ocr5BeautifierIngredient.applyLevenshteinReplacement("200 g de tomate", "pouleut", "pouleut", "poulet", "")
        assertThat(res4).isEqualTo("200 g de tomate")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyIngredient_CleansLeadingAndTrailing3sScoria() {
        val fullDict = listOf("oignon", "pomme de terre")
        val dictHashSet = setOf("oignon", "pommedeterre")
        val trash = setOf<String>()
        val adj = setOf<String>()

        val res1 = Ocr5BeautifierIngredient.beautifySingleIngredientLine(
            "3s oignons 3s", vocabulary, fullDict, dictHashSet, trash, adj
        )
        assertWithMessage("Le préfixe '3s' en début de ligne doit devenir la quantité '3' et le '3s' final supprimé")
            .that(res1)
            .isEqualTo("3 oignons")

        val res2 = Ocr5BeautifierIngredient.beautifySingleIngredientLine(
            "2 pommes de terre multiUsages (+ 215 g) 3", vocabulary, fullDict, dictHashSet, trash, adj
        )
        assertWithMessage("Le chiffre parasite '3' isolé en fin de ligne doit être supprimé")
            .that(res2)
            .isEqualTo("2 pommes de terre multiUsages (+ 215 g)")

        val res3 = Ocr5BeautifierIngredient.beautifySingleIngredientLine(
            "250 g de ricotta S", vocabulary, fullDict, dictHashSet, trash, adj
        )
        assertWithMessage("La lettre parasite 'S' orpheline en fin de ligne doit être supprimée")
            .that(res3)
            .isEqualTo("250 g de ricotta")

        val res4 = Ocr5BeautifierIngredient.beautifySingleIngredientLine(
            "Poivre H", vocabulary, fullDict, dictHashSet, trash, adj
        )
        assertWithMessage("La lettre parasite 'H' orpheline en fin de ligne doit être supprimée")
            .that(res4)
            .isEqualTo("Poivre")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyIngredients_PurgesUppercaseAsteriskBannerAndNonWordArtifacts() {
        val input = listOf(
            "2",
            "1923 eu) FONDUE EE *",
            "2, 1923 eu) FONDUE EE *",
            "FONDUE EE *",
            "75 cl de bière blonde",
            "sel",
            "1 œuf",
            "poivre du moulin FONDUE EE *"
        )

        val result = Ocr5BeautifierIngredient.beautifyIngredients(input)

        assertWithMessage("Les chiffres isolés, résidus sans mot >= 3 lettres et bannières MAJUSCULES terminées par '*' doivent être purgés")
            .that(result)
            .containsExactly(
                "75 cl de bière blonde",
                "Sel",
                "1 œuf",
                "Poivre du moulin"
            )
            .inOrder()
    }
}
