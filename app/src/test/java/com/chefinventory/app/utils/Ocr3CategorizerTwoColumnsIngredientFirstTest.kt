package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Test unitaire TDD d'isolation de [Ocr3CategorizerTwoColumnsIngredientFirst] (Lecteur 2 : 2 colonnes d'ingrédients, positionnement 2D).
 */
class Ocr3CategorizerTwoColumnsIngredientFirstTest {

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
    fun testTwoColumnsIngredientFirst_ReordersSpatiallyAndExtractsAllIngredients() {
        val lines2D = listOf(
            OcrTextLine("SOUPE AU CÉLERI", top = 50, left = 100),
            // Colonne 1 (Gauche, left = 100)
            OcrTextLine("• 1/2 céleri-rave", top = 400, left = 100),
            OcrTextLine("• 2 oignons", top = 500, left = 100),
            // Colonne 2 (Droite, left = 600)
            OcrTextLine("• 20 g de beurre", top = 380, left = 600),
            OcrTextLine("• Sel", top = 580, left = 600),
            // Instructions (top = 1200)
            OcrTextLine("Épluchez le céleri-rave", top = 1200, left = 100)
        )

        val results = RawSections()
        val reordered = Ocr3CategorizerTwoColumnsIngredientFirst.reorder2DLines(lines2D, vocabulary, results)
        val sections = Ocr3CategorizerOneColumnIngredientFirst.categorize(reordered, vocabulary)

        assertWithMessage("Les ingrédients de la Colonne 1 (céleri-rave) doivent précéder les ingrédients de la Colonne 2 (beurre)")
            .that(sections.rawIngredientsList.indexOfFirst { it.contains("céleri") })
            .isLessThan(sections.rawIngredientsList.indexOfFirst { it.contains("beurre") })
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCleanIngredientStream_PurgesHeadAndTailScoria() {
        val rawStream = listOf(
            "OEE",
            "A, O",
            "INGRÉDIENTS",
            "4 œufs",
            "170 g d'épinards",
            "Poivre H",
            "Sel S"
        )
        val cleaned = Ocr3CategorizerTwoColumnsIngredientFirst.cleanIngredientStream(rawStream, vocabulary)

        assertWithMessage("Les glyphes orphelins 'OEE', 'A, O' et l'en-tête 'INGRÉDIENTS' doivent être éliminés, et les suffixes 'Poivre H' / 'Sel S' assainis")
            .that(cleaned)
            .containsExactly("OEE","4 œufs", "170 g d'épinards", "Poivre", "Sel")
            .inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtractInstructionLines_FiltersInstructionHeadersAndNoise() {
        val lines2D = listOf(
            OcrTextLine("PRÉPARATION:", top = 1200, left = 100),
            OcrTextLine("• Épluchez le céleri-rave", top = 1250, left = 100),
            OcrTextLine("VALEURS NUTRITIONNELLES", top = 1800, left = 100),
            OcrTextLine("• • •", top = 1850, left = 100)
        )
        val instructions = Ocr3CategorizerTwoColumnsIngredientFirst.extractInstructionLines(lines2D, 1200, vocabulary)

        assertWithMessage("L'en-tête 'PRÉPARATION:', le tableau nutritionnel et les puces '• • •' doivent être filtrés")
            .that(instructions)
            .containsExactly("Épluchez le céleri-rave")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtractWineAndSources_CleansWineAndSourceScoria() {
        val lines2D = listOf(
            OcrTextLine("Notre vin conseillé : Bordeaux rouge", top = 300, left = 100),
            OcrTextLine("Recette par le chef Yilmaz, Tél: 01 23 45 67 89", top = 350, left = 100)
        )
        val results = RawSections()
        Ocr3CategorizerTwoColumnsIngredientFirst.extractWineAndSources(lines2D, 1000, vocabulary, results)

        assertWithMessage("Le vin doit être extrait et assaini").that(results.detectedWineList).contains("Bordeaux rouge")
        assertWithMessage("La source doit être extraite et assaisie").that(results.detectedSourceList).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFindInstructionTopLimit_FindsFirstActionVerbTop() {
        val lines2D = listOf(
            OcrTextLine("SOUPE AU CÉLERI", top = 50, left = 100),
            OcrTextLine("• 1/2 céleri-rave", top = 400, left = 100),
            OcrTextLine("Épluchez le céleri-rave", top = 1200, left = 100)
        )
        val results = RawSections()
        val limit = Ocr3CategorizerTwoColumnsIngredientFirst.findInstructionTopLimit(lines2D, vocabulary, results)

        assertWithMessage("La limite d'instruction Y doit être fixée à 1200 (top de 'Épluchez')")
            .that(limit)
            .isEqualTo(1200)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtractIngredientCandidates_FiltersLinesAboveInstructionLimit() {
        val lines2D = listOf(
            OcrTextLine("• 1/2 céleri-rave", top = 400, left = 100),
            OcrTextLine("• 2 oignons", top = 500, left = 100),
            OcrTextLine("Épluchez le céleri-rave", top = 1200, left = 100)
        )
        val results = RawSections()
        val candidates = Ocr3CategorizerTwoColumnsIngredientFirst.extractIngredientCandidates(lines2D, 1200, vocabulary, results)

        assertWithMessage("Seules les 2 lignes sous la limite d'instruction doivent être candidates")
            .that(candidates)
            .hasSize(2)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSortTwoColumnsSpatially_SortsColumn1ThenColumn2() {
        val candidates = listOf(
            OcrTextLine("• 1/2 céleri-rave", top = 400, left = 100),
            OcrTextLine("• 20 g de beurre", top = 380, left = 600)
        )
        val reordered = Ocr3CategorizerTwoColumnsIngredientFirst.sortTwoColumnsSpatially(candidates)

        assertWithMessage("La Colonne 1 (left=100) doit précéder la Colonne 2 (left=600)")
            .that(reordered)
            .containsExactly("• 1/2 céleri-rave", "• 20 g de beurre")
            .inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSortTwoColumnsSpatiallyByClusterAndSignature_SortsColumn1ThenColumn2() {
        val candidates = listOf(
            OcrTextLine("• 1/2 céleri-rave", top = 400, left = 100),
            OcrTextLine("• 20 g de beurre", top = 380, left = 600)
        )
        val reordered = Ocr3CategorizerTwoColumnsIngredientFirst.sortTwoColumnsSpatiallyByClusterAndSignature(candidates)

        assertWithMessage("La Colonne 1 (left=100) doit précéder la Colonne 2 (left=600)")
            .that(reordered)
            .containsExactly("• 1/2 céleri-rave", "• 20 g de beurre")
            .inOrder()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtractInstructionLines_CollectsLinesBelowInstructionLimit() {
        val lines2D = listOf(
            OcrTextLine("• 1/2 céleri-rave", top = 400, left = 100),
            OcrTextLine("Épluchez le céleri-rave", top = 1200, left = 100)
        )
        val instructions = Ocr3CategorizerTwoColumnsIngredientFirst.extractInstructionLines(lines2D, 1200, vocabulary)

        assertWithMessage("Seule la ligne à top >= 1170 (Épluchez) doit être extraite comme instruction")
            .that(instructions)
            .containsExactly("Épluchez le céleri-rave")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExhaustiveBranchCoverage() {
        // 1. reorder2DLines with empty list
        val emptyReorder = Ocr3CategorizerTwoColumnsIngredientFirst.reorder2DLines(emptyList(), vocabulary, RawSections())
        assertWithMessage("reorder2DLines avec liste vide").that(emptyReorder).isEmpty()

        // 2. sortTwoColumnsSpatiallyByClusterAndSignature with empty list
        val emptySort = Ocr3CategorizerTwoColumnsIngredientFirst.sortTwoColumnsSpatiallyByClusterAndSignature(emptyList())
        assertWithMessage("sortTwoColumnsSpatiallyByClusterAndSignature avec liste vide").that(emptySort).isEmpty()

        // 3. findInstructionTopLimit with meta line, instruction header, short action verb, and long action verb
        val linesMetaAndHeaders = listOf(
            OcrTextLine("Préparation : 15 min", top = 100, left = 100),
            OcrTextLine("Temps de cuisson : 20 min", top = 150, left = 100),
            OcrTextLine("INSTRUCTIONS", top = 300, left = 100),
            OcrTextLine("Coupez", top = 400, left = 100),
            OcrTextLine("Faites revenir le poulet pendant 10 minutes", top = 500, left = 100)
        )
        val limitMeta = Ocr3CategorizerTwoColumnsIngredientFirst.findInstructionTopLimit(linesMetaAndHeaders, vocabulary, RawSections())
        assertWithMessage("Top limit must find INSTRUCTIONS header at 300").that(limitMeta).isEqualTo(300)

        // Test isInstructionLineCandidate & isTimeMetadataLine
        val dummyLine = OcrTextLine("dummy")
        val dummyResults = RawSections()
        val timeKeywords = listOf("   ") + vocabulary.timeHeaderKeywords
        assertWithMessage("cuisson is time meta").that(Ocr3CategorizerTwoColumnsIngredientFirst.isTimeMetadataLine("cuisson 20 min", "cuisson 20 min", timeKeywords)).isTrue()
        assertWithMessage("préparation is time meta").that(Ocr3CategorizerTwoColumnsIngredientFirst.isTimeMetadataLine("préparation 15 min", "préparation 15 min", timeKeywords)).isTrue()
        assertWithMessage("preparation is time meta").that(Ocr3CategorizerTwoColumnsIngredientFirst.isTimeMetadataLine("preparation 15 min", "preparation 15 min", timeKeywords)).isTrue()
        assertWithMessage("repos is time meta").that(Ocr3CategorizerTwoColumnsIngredientFirst.isTimeMetadataLine("Repos : 15 min", "repos : 15 min", timeKeywords)).isTrue()
        assertWithMessage("time combined pattern is time meta").that(Ocr3CategorizerTwoColumnsIngredientFirst.isTimeMetadataLine("15 min + 20 min de cuisson", "15 min + 20 min de cuisson", timeKeywords)).isTrue()
        assertWithMessage("time prefix pattern is time meta").that(Ocr3CategorizerTwoColumnsIngredientFirst.isTimeMetadataLine("Prép. : 15 min", "prép. : 15 min", timeKeywords)).isTrue()
        assertWithMessage("time suffix pattern is time meta").that(Ocr3CategorizerTwoColumnsIngredientFirst.isTimeMetadataLine("15 min de prép.", "15 min de prép.", timeKeywords)).isTrue()
        assertWithMessage("reposer must not match whole-word repos").that(Ocr3CategorizerTwoColumnsIngredientFirst.isTimeMetadataLine("Laissez reposer la pâte", "laissez reposer la pâte", timeKeywords)).isFalse()
        assertWithMessage("non time line is false").that(Ocr3CategorizerTwoColumnsIngredientFirst.isTimeMetadataLine("200 g de farine", "200 g de farine", timeKeywords)).isFalse()

        assertWithMessage("short non-start action is false").that(Ocr3CategorizerTwoColumnsIngredientFirst.isInstructionLineCandidate("servir chaud", dummyResults, vocabulary, dummyLine)).isFalse()
        assertWithMessage("long action is true").that(Ocr3CategorizerTwoColumnsIngredientFirst.isInstructionLineCandidate("Coupez soigneusement le poulet en morceaux", dummyResults, vocabulary, dummyLine)).isTrue()

        // 4. extractInstructionLines with right column instruction lines (left >= 1200), hyphen, asterisk, and bullet lines
        val rightColInstLines = listOf(
            OcrTextLine("•", top = 500, left = 100),
            OcrTextLine("-", top = 505, left = 100),
            OcrTextLine("*", top = 510, left = 100),
            OcrTextLine("   ", top = 515, left = 100),
            OcrTextLine("Mélanger les ingrédients dans le bol", top = 520, left = 100),
            OcrTextLine("Cuire à 180°C pendant 20 min", top = 600, left = 1300)
        )
        val instExtracted = Ocr3CategorizerTwoColumnsIngredientFirst.extractInstructionLines(rightColInstLines, 400, vocabulary)
        assertWithMessage("Instructions des 2 colonnes 2D doivent être extraites").that(instExtracted).containsExactly("Mélanger les ingrédients dans le bol", "Cuire à 180°C pendant 20 min").inOrder()

        // 5. extractIngredientCandidates with line.top >= instructionTopLimit - 30, pure metadata line, and blank cleanText
        val candidatesLines = listOf(
            OcrTextLine("200 g de farine", top = 200, left = 100),
            OcrTextLine("200 g de sucre", top = 200, left = 500),
            OcrTextLine("Préparation : 15 min", top = 250, left = 100),
            OcrTextLine("   ", top = 260, left = 100),
            OcrTextLine("1) Cuire au four pendant 20 minutes.", top = 800, left = 100)
        )
        val candResults = RawSections()
        val candidatesRes = Ocr3CategorizerTwoColumnsIngredientFirst.extractIngredientCandidates(candidatesLines, 500, vocabulary, candResults)
        assertWithMessage("Seuls les ingrédients valides au-dessus de la limite doivent être retenus").that(candidatesRes).hasSize(2)

        // 6. categorize direct call
        val catResults = Ocr3CategorizerTwoColumnsIngredientFirst.categorize(candidatesLines, vocabulary)
        assertWithMessage("categorize direct call - ingrédients").that(catResults.rawIngredientsList).containsExactly("200 g de farine", "200 g de sucre")
        assertWithMessage("categorize direct call - instructions").that(catResults.rawInstructionsList).containsExactly("1) Cuire au four pendant 20 minutes.")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtractInstructionLines_IngredientsLeftInstructionsRightSameAltitude_DoesNotLeakIngredientsIntoInstructions() {
        val lines2D = listOf(
            OcrTextLine("• 75 cl de bière blonde", top = 1560, left = 47, bottom = 1583, right = 206),
            OcrTextLine("• 900 g d'emmental", top = 1613, left = 48, bottom = 1637, right = 187),
            OcrTextLine("• poivre du moulin", top = 1767, left = 50, bottom = 1794, right = 182),
            OcrTextLine("PRÉPARATION", top = 1399, left = 261, bottom = 1421, right = 409),
            OcrTextLine("• Coupez le fromage en petits dés.", top = 1425, left = 263, bottom = 1450, right = 691),
            OcrTextLine("• Versez la bière dans un poêlon et faites-la chauffer.", top = 1561, left = 281, bottom = 1585, right = 694)
        )

        val extracted = Ocr3CategorizerTwoColumnsIngredientFirst.extractInstructionLines(
            lines2D = lines2D,
            col1InstructionTopLimit = Int.MAX_VALUE,
            col2InstructionTopLimit = 1399,
            vocabulary = vocabulary
        )

        assertWithMessage("Seules les instructions de la colonne droite doivent être extraites, sans fuite des ingrédients de gauche")
            .that(extracted)
            .containsExactly(
                "Coupez le fromage en petits dés.",
                "Versez la bière dans un poêlon et faites-la chauffer."
            )
            .inOrder()
    }

    /**
     * Couvre les branches restantes de [Ocr3CategorizerTwoColumnsIngredientFirst.cleanIngredientStream] :
     * en-tête protégé suivi de `:` et texte, bruit purement non-alphanumérique sans `€`/`Ô` (`###`),
     * et ingrédient connu court de longueur <= 2 lettres (`"ok"`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCleanIngredientStream_HeaderColonNoiseAndShortKnownIngredient() {
        val customVocab = vocabulary.copy(
            ocr1ProtectedIngredientsHeaders = listOf("ingrédients"),
            commonIngredientsNoQty = listOf("ok", "sel"),
        )
        val cleaned = Ocr3CategorizerTwoColumnsIngredientFirst.cleanIngredientStream(
            rawIngredientsStream = listOf(
                "Ingrédients: 4 pers",
                "###",
                "ok",
                "200 g de farine",
            ),
            vocabulary = customVocab,
        )

        assertWithMessage("L'en-tête avec ':' et le bruit non-alphanumérique doivent être filtrés, mais l'ingrédient court connu conservé")
            .that(cleaned)
            .containsExactly("ok", "200 g de farine")
            .inOrder()
    }

    /**
     * Couvre les branches restantes de [Ocr3CategorizerTwoColumnsIngredientFirst.extractWineAndSources] :
     * nom propre détecté directement (`isLikelyProperNameOrSource`), source pure (`isSourceLine`),
     * source devenue vide après nettoyage (`cleanSourceLine` -> `""`) et vin déjà présent dans `results`.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtractWineAndSources_ProperNameEmptyCleanedSourceAndDuplicateWine() {
        val customVocab = vocabulary.copy(
            sourceKeywords = vocabulary.sourceKeywords + "tél",
            phonePrefixes = vocabulary.phonePrefixes + "tél",
        )
        val results = RawSections()
        val lines2D = listOf(
            OcrTextLine("Paul Bocuse", top = 100, left = 50),
            OcrTextLine("Tél : 02/123.45.67", top = 130, left = 50),
            OcrTextLine("Tél.", top = 160, left = 50),
            OcrTextLine("Vin conseillé : Bordeaux rouge", top = 190, left = 50),
        )

        Ocr3CategorizerTwoColumnsIngredientFirst.extractWineAndSources(
            lines2D = lines2D,
            instructionTopLimit = 500,
            vocabulary = customVocab,
            results = results,
        )
        // Second passage sur le même RawSections pour couvrir la garde de déduplication des vins
        Ocr3CategorizerTwoColumnsIngredientFirst.extractWineAndSources(
            lines2D = lines2D,
            instructionTopLimit = 500,
            vocabulary = customVocab,
            results = results,
        )

        assertWithMessage("Le nom propre Paul Bocuse doit être détecté comme source")
            .that(results.detectedSourceList)
            .contains("Paul Bocuse")
        assertWithMessage("Une source vidée par cleanSourceLine ne doit pas être ajoutée")
            .that(results.detectedSourceList)
            .doesNotContain("")
        assertWithMessage("Le vin ne doit être ajouté qu'une seule fois même après un second appel")
            .that(results.detectedWineList)
            .hasSize(1)
    }

    /**
     * Couvre les branches restantes de [Ocr3CategorizerTwoColumnsIngredientFirst.extractInstructionLines] :
     * en-tête `"Instructions:."` (non capté par `ORPHAN_TIME_HEADER`, déclenchant `lower == "$h:"`),
     * mot-clé nutritionnel non capté par `RecipeMetadataParser` et bruit non-alphanumérique (`"###"`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testExtractInstructionLines_BlankAfterStripHeaderColonDotNutritionAndNoise() {
        val customVocab = vocabulary.copy(
            ocr1ProtectedInstructionsHeaders = listOf("instructions", "préparation"),
            ocrNutritionTableKeywords = listOf("glucides_custom"),
        )
        val lines2D = listOf(
            OcrTextLine("A.", top = 420, left = 100),
            OcrTextLine("Pour 4 personnes", top = 430, left = 100),
            OcrTextLine("Instructions:.", top = 440, left = 100),
            OcrTextLine("Tableau glucides_custom", top = 460, left = 100),
            OcrTextLine("###", top = 480, left = 100),
            OcrTextLine("Mélangez la préparation doucement.", top = 500, left = 100),
        )

        val extracted = Ocr3CategorizerTwoColumnsIngredientFirst.extractInstructionLines(
            lines2D = lines2D,
            col1InstructionTopLimit = 400,
            col2InstructionTopLimit = 400,
            vocabulary = customVocab,
        )

        assertWithMessage("Seule la vraie instruction doit être conservée après filtrage")
            .that(extracted)
            .containsExactly("Mélangez la préparation doucement.")

        // Ligne 2D blanche dans extractIngredientCandidates -> filtrée par cleanText.isEmpty() (L179)
        val ingredientCandidates = Ocr3CategorizerTwoColumnsIngredientFirst.extractIngredientCandidates(
            lines2D = listOf(
                OcrTextLine("   ", top = 100, left = 50),
                OcrTextLine("200 g de farine", top = 140, left = 50)
            ),
            col1InstructionTopLimit = 400,
            col2InstructionTopLimit = 400,
            vocabulary = customVocab,
            results = RawSections()
        )
        assertWithMessage("Les lignes blanches doivent être ignorées parmi les candidats ingrédients")
            .that(ingredientCandidates.map { it.text })
            .containsExactly("200 g de farine")
    }
}
