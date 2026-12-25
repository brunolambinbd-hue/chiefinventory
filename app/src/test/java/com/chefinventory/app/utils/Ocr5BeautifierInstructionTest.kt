package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Before
import org.junit.Test

/**
 * Suite de tests unitaires de Type B vérifiant la beautification, la ponctuation et le recollage de consignes
 * suspendues par [Ocr5BeautifierInstruction].
 */
class Ocr5BeautifierInstructionTest {

    private lateinit var vocabulary: OcrVocabulary

    @Before
    fun setUp() {
        vocabulary = OcrVocabularyLoader.loadFromProjectResources()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_ActionVerbWithRecetteWordAndFinalStandaloneTrashFilter() {
        val input = listOf(
            "Incorporez les oeufs selon la recette.",
            "Servir chaud."
        )

        val result = Ocr5BeautifierInstruction.beautifyInstructions(
            input,
            vocabulary.stepActionKeywords,
            vocabulary.hangingConnectors
        )

        assertWithMessage("Une ligne contenant un verbe d'action 'Incorporez' doit être conservée même si elle contient le mot 'recette'")
            .that(result)
            .contains("Incorporez les oeufs selon la recette.")

        assertWithMessage("La consigne finale 'Servir chaud.' doit être conservée")
            .that(result)
            .contains("Servir chaud.")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_UncapitalizedNextAndStandaloneTrashFinalFilter() {
        val input = listOf(
            "Mélangez le sucre et.",
            "ajoutez la farine",
            "pour."
        )

        val result = Ocr5BeautifierInstruction.beautifyInstructions(
            input,
            vocabulary.stepActionKeywords,
            vocabulary.hangingConnectors
        )

        assertWithMessage("La consigne tronquée se terminant par 'et.' doit fusionner avec 'ajoutez la farine' et éliminer le mot-poubelle 'pour.'")
            .that(result)
            .containsExactly("Mélangez le sucre et ajoutez la farine.")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_ConjunctionWithoutDotAndPluralRecettesHeader() {
        val input = listOf(
            "FICHE RECETTES",
            "mélangez le sucre et",
            "ajoutez la farine",
            "faire revenir ou",
            "faire mijoter à feu doux"
        )

        val result = Ocr5BeautifierInstruction.beautifyInstructions(
            input,
            vocabulary.stepActionKeywords,
            vocabulary.hangingConnectors,
            vocabulary.culinaryMeasurementUnits
        )

        assertWithMessage("Les consignes tronquées par 'et' doivent être majusculées et fusionnées")
            .that(result)
            .contains("Mélangez le sucre et ajoutez la farine.")

        assertWithMessage("Les consignes tronquées par 'ou' doivent être fusionnées et majusculées")
            .that(result)
            .contains("Faire revenir ou faire mijoter à feu doux.")

        assertWithMessage("L'en-tête 'FICHE RECETTES' sans verbe d'action doit être éliminé")
            .that(result)
            .doesNotContain("FICHE RECETTES")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_ExhaustiveBranchVariations() {
        val input = listOf(
            "Ə RECETTES DU CHEF",
            "Ə Fiche du chef",
            "consignes",
            "preparation",
            "Mélanger les ingrédients ou.",
            "Ajoutez du sel,.",
            "Poivrez.",
            "Servir chaud !",
            "Déguster chaud ?"
        )

        val result = Ocr5BeautifierInstruction.beautifyInstructions(
            input,
            vocabulary.stepActionKeywords,
            vocabulary.hangingConnectors,
            vocabulary.culinaryMeasurementUnits,
            vocabulary.ocrSpellingRepairs
        )

        assertWithMessage("Les consignes séparées par 'ou.' et ',.' doivent être fusionnées en une seule phrase fluide")
            .that(result)
            .contains("Mélanger les ingrédients ou ajoutez du sel, poivrez.")

        assertWithMessage("Le point d'exclamation final doit être conservé")
            .that(result)
            .contains("Servir chaud !")

        assertWithMessage("Le point d'interrogation final doit être conservé")
            .that(result)
            .contains("Déguster chaud ?")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_DefaultArgumentsAndBlankLinesAndTrailingPeriod() {
        val input = listOf(
            "",
            "   ",
            "PRÉPARATION",
            "INSTRUCTIONS",
            "CONSIGNES",
            "FICHE RECETTE",
            "mélangez l'huile d'olive",
            "   ",
            "laissez mariner au réfrigérateur"
        )

        val result = Ocr5BeautifierInstruction.beautifyInstructions(input)

        assertWithMessage("La consigne 'mélangez l'huile d'olive' doit être majusculée et ponctuée")
            .that(result)
            .contains("Mélangez l'huile d'olive.")

        assertWithMessage("La consigne 'laissez mariner au réfrigérateur' doit être majusculée et ponctuée")
            .that(result)
            .contains("Laissez mariner au réfrigérateur.")

        assertWithMessage("L'en-tête de section 'PRÉPARATION' doit être éliminé")
            .that(result)
            .doesNotContain("PRÉPARATION")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_MergeInstructionSentenceBrokenAfterConjunctionEtDot() {
        val input = listOf(
            "Nappez de la sauce au yaourt et à la mayonnaise et.",
            "Garnissez de quelques branches de cerfeuil."
        )

        val result = Ocr5BeautifierInstruction.beautifyInstructions(
            input,
            vocabulary.stepActionKeywords,
            vocabulary.hangingConnectors
        )

        assertWithMessage("La consigne tronquée par 'et.' doit être fusionnée et 'Garnissez' passé en minuscules 'garnissez'")
            .that(result)
            .containsExactly(
                "Nappez de la sauce au yaourt et à la mayonnaise et garnissez de quelques branches de cerfeuil."
            )
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_MergeInstructionSentenceBrokenAfterUnitAbbreviationCDot() {
        val input = listOf(
            "Mélangez les légumes, la feta et l'estragon haché aux 4 c.",
            "À soupe de yaourt."
        )

        val result = Ocr5BeautifierInstruction.beautifyInstructions(
            input,
            vocabulary.stepActionKeywords,
            vocabulary.hangingConnectors,
            vocabulary.culinaryMeasurementUnits
        )

        assertWithMessage("L'abréviation d'unité 'c.' ne doit pas couper la phrase et doit fusionner avec 'À soupe'")
            .that(result)
            .containsExactly(
                "Mélangez les légumes, la feta et l'estragon haché aux 4 c. à soupe de yaourt."
            )
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_MergeInstructionSentenceBrokenAfterComma() {
        val input = listOf(
            "Mélangez l'huile d'olive, le piment,",
            "Le thym et le romarin effeuillé."
        )

        val result = Ocr5BeautifierInstruction.beautifyInstructions(
            input,
            vocabulary.stepActionKeywords,
            vocabulary.hangingConnectors
        )

        assertWithMessage("Une virgule de fin de ligne doit fusionner la phrase et passer 'Le' en minuscules 'le'")
            .that(result)
            .containsExactly(
                "Mélangez l'huile d'olive, le piment, le thym et le romarin effeuillé."
            )
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_LeaveCompleteSentencesEndingWithAPeriodSeparate() {
        val input = listOf(
            "Mélangez l'huile d'olive et le thym.",
            "Laissez mariner au réfrigérateur."
        )

        val result = Ocr5BeautifierInstruction.beautifyInstructions(
            input,
            vocabulary.stepActionKeywords,
            vocabulary.hangingConnectors
        )

        assertWithMessage("Deux phrases complètes se terminant par des points doivent rester séparées")
            .that(result)
            .containsExactly(
                "Mélangez l'huile d'olive et le thym.",
                "Laissez mariner au réfrigérateur."
            )
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_FiltersOutShortStandaloneOrphanScanNoise() {
        val input = listOf(
            "e t",
            "e",
            "r",
            "Délayez le curry avec la mayonnaise.",
            "e t"
        )

        val result = Ocr5BeautifierInstruction.beautifyInstructions(
            input,
            vocabulary.stepActionKeywords,
            vocabulary.hangingConnectors
        )

        assertWithMessage("Les bruits de lettres isolées 'e t', 'e', 'r' doivent être éliminés")
            .that(result)
            .containsExactly("Délayez le curry avec la mayonnaise.")

        assertWithMessage("Le bruit 'E t.' ne doit pas figurer dans le résultat")
            .that(result)
            .doesNotContain("E t.")

        assertWithMessage("Le bruit 'E.' ne doit pas figurer dans le résultat")
            .that(result)
            .doesNotContain("E.")

        assertWithMessage("Le bruit 'R.' ne doit pas figurer dans le résultat")
            .that(result)
            .doesNotContain("R.")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_WineCrossCheckFilter_PurgesTrailingWineTextFromInstructions() {
        val input = listOf(
            "Disposez les bûchettes sur une assiette.",
            "Décorez de brins d'aneth.",
            "EAt ATINUM GRAVES."
        )

        val detectedWineList = listOf("Atinium, Bordeaux Graves M.O., 1995, 75 cl")

        val result = Ocr5BeautifierInstruction.beautifyInstructions(
            instructions = input,
            stepActionKeywords = vocabulary.stepActionKeywords,
            hangingConnectors = vocabulary.hangingConnectors,
            culinaryUnits = vocabulary.culinaryMeasurementUnits,
            spellingRepairs = vocabulary.ocrSpellingRepairs,
            detectedWineList = detectedWineList
        )

        assertWithMessage("La ligne 'EAt ATINUM GRAVES.' correspondant au texte du vin doit être purgée des instructions")
            .that(result)
            .containsExactly(
                "Disposez les bûchettes sur une assiette.",
                "Décorez de brins d'aneth.",
            )
            .inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFixFrenchInstructionElisions_ExhaustiveCoverage() {
        val vocab = vocabulary.copy(commonIngredientsNoQty = listOf("ail", "oignon", "olive", "farine de blé"))

        // 1. Blank line
        assertThat(Ocr5BeautifierInstruction.fixFrenchInstructionElisions("   ", vocab)).isEqualTo("   ")

        // 2. Empty dictionary
        val emptyVocab = vocabulary.copy(commonIngredientsNoQty = emptyList())
        assertThat(Ocr5BeautifierInstruction.fixFrenchInstructionElisions("Mélanger lail", emptyVocab)).isEqualTo("Mélanger lail")

        // 3. Elision fix for "lail", "loignon"
        val fixed = Ocr5BeautifierInstruction.fixFrenchInstructionElisions("Ajouter lail et loignon", vocab)
        assertThat(fixed).isEqualTo("Ajouter l'ail et l'oignon")

        // 4. EndsWith and StartsWith ingredient matches
        val fixedCompound = Ocr5BeautifierInstruction.fixFrenchInstructionElisions("Ajouter lolive et lfarine", vocab)
        assertThat(fixedCompound).isEqualTo("Ajouter l'olive et l'farine")

        // 5. Default vocabulary = null parameter call
        val fixedDefaultNullVocab = Ocr5BeautifierInstruction.fixFrenchInstructionElisions("Ajouter lail")
        assertThat(fixedDefaultNullVocab).isEqualTo("Ajouter l'ail")

        // 6. Explicit offTaxonomyList and compound ingredient endsWith / startsWith
        val vocabCompound = vocabulary.copy(commonIngredientsNoQty = listOf("jus d'oignon", "orange sanguine"))
        val fixedOffTax = Ocr5BeautifierInstruction.fixFrenchInstructionElisions(
            line = "Verser loignon et lorange",
            vocabulary = vocabCompound,
            offTaxonomyList = listOf("oignon")
        )
        assertThat(fixedOffTax).isEqualTo("Verser l'oignon et l'orange")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_WineLeakageSubstringMatchCoverage() {
        val detectedWineList = listOf("Graves")
        val input = listOf("bordeauxgraves")
        val res = Ocr5BeautifierInstruction.beautifyInstructions(
            instructions = input,
            stepActionKeywords = emptyList(),
            detectedWineList = detectedWineList
        )
        assertThat(res).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsNounMatch_AllBranches() {
        assertWithMessage("exact match").that(Ocr5BeautifierInstruction.isNounMatch("oignon", "oignon")).isTrue()
        assertWithMessage("suffix match").that(Ocr5BeautifierInstruction.isNounMatch("sauce oignon", "oignon")).isTrue()
        assertWithMessage("prefix match").that(Ocr5BeautifierInstruction.isNounMatch("oignon rouge", "oignon")).isTrue()
        assertWithMessage("no match").that(Ocr5BeautifierInstruction.isNounMatch("farine", "oignon")).isFalse()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_PurgesPureNoiseOrphanInstructionHeaders() {
        val input = listOf(
            "OEE A.",
            "Faites revenir l'oignon haché à feu doux dans une petite cocotte."
        )

        val result = Ocr5BeautifierInstruction.beautifyInstructions(input)

        assertWithMessage("Le bruit d'en-tête orphelin 'OEE A.' doit être éliminé de la liste d'instructions")
            .that(result)
            .containsExactly("Faites revenir l'oignon haché à feu doux dans une petite cocotte.")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCleanImpossibleHyphens_RemovesParasiteHyphenAfterCompleteWord() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()

        val input = "Pelez les oranges en enlevant aussi la membrane blanche- avec un couteau."
        val result = Ocr5BeautifierInstruction.cleanImpossibleHyphens(input, vocab)

        assertWithMessage("Le tiret parasite en fin de mot complet 'blanche-' doit être supprimé ('blanche')")
            .that(result)
            .isEqualTo("Pelez les oranges en enlevant aussi la membrane blanche avec un couteau.")

        val legitimateInput = "Mettez-les au-dessus des demi-feuilles."
        val legitimateResult = Ocr5BeautifierInstruction.cleanImpossibleHyphens(legitimateInput, vocab)

        assertWithMessage("Les tirets légitimes d'impératif clitique, de mots composés et de préfixes doivent être préservés")
            .that(legitimateResult)
            .isEqualTo("Mettez-les au-dessus des demi-feuilles.")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_PreservesSentenceTextWithoutStrippingMidSentenceVerbs() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val input = listOf(
            "Épluchez les pommes de terre et taillez-les en petits dés."
        )

        val result = Ocr5BeautifierInstruction.beautifyInstructions(
            instructions = input,
            stepActionKeywords = vocab.stepActionKeywords
        )

        assertWithMessage("La phrase contenant un deuxième verbe d'action 'et taillez-les' doit rester entière avec son 't' minuscule")
            .that(result)
            .containsExactly("Épluchez les pommes de terre et taillez-les en petits dés.")
    }

    /**
     * Couvre les branches restantes de [Ocr5BeautifierInstruction.beautifyInstructions] :
     * filtrage d'une lettre isolée résiduelle après suppression du préfixe numérique (`"1. A."`, ligne 100)
     * et fusion d'une ligne se terminant par un mot suspendu sans virgule ni conjonction (`matchesTrash == true`, ligne 123).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifyInstructions_FiltersSingleLetterAfterStepPrefixAndMergesTrailingArticle() {
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val result = Ocr5BeautifierInstruction.beautifyInstructions(
            instructions = listOf(
                "1. A.",
                "Versez la pâte dans le.",
                "Moule beurré."
            ),
            stepActionKeywords = vocab.stepActionKeywords
        )

        assertWithMessage("'1. A.' doit être filtré (L100) et 'dans le.' fusionné avec 'Moule beurré.' (L123)")
            .that(result)
            .containsExactly("Versez la pâte dans le moule beurré.")
    }
}
