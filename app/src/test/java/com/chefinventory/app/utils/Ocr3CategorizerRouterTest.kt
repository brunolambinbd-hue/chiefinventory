package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Test unitaire TDD d'isolation de [Ocr3CategorizerRouter] (Aiguilleur Étape 3)
 * vérifiant l'orientations des 4 types de recettes vers leurs lecteurs respectifs.
 */
class Ocr3CategorizerRouterTest {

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
    fun testRouter_OneColumnRecipe_RoutesToClassicOneColumn() {
        val linesWithoutTitle = listOf(
            "INGRÉDIENTS",
            "• 4 tomates",
            "• 2 c. à soupe d'huile",
            "INSTRUCTIONS",
            "• Coupez les tomates en dés."
        )

        val sections = Ocr3CategorizerRouter.routeAndCategorize(linesWithoutTitle, emptyList(), linesWithoutTitle, vocabulary)

        assertThat(sections.rawIngredientsList).containsAtLeast("4 tomates", "2 c. à soupe d'huile")
        assertThat(sections.rawInstructionsList).contains("Coupez les tomates en dés.")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testRouter_NarrativeRecipe_RoutesToOneColumnOnlyInstructions() {
        val linesWithoutTitle = listOf(
            "Faites revenir 200 g de poulet dans 2 c. à soupe d'huile d'olive pendant 10 min.",
            "Servez chaud."
        )

        val sections = Ocr3CategorizerRouter.routeAndCategorize(linesWithoutTitle, emptyList(), linesWithoutTitle, vocabulary)

        assertThat(sections.rawInstructionsList).hasSize(2)
        assertThat(sections.rawIngredientsList).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testEvaluateReaderType_IsolatesEvaluationCleanly() {
        val linesWithoutTitle = listOf(
            "INGRÉDIENTS",
            "• 4 tomates",
            "INSTRUCTIONS",
            "• Coupez les tomates."
        )

        val (readerType, _) = Ocr3CategorizerRouter.evaluateReaderType(linesWithoutTitle, emptyList(), vocabulary)
        assertThat(readerType).isEqualTo(Ocr3CategorizerRouter.ReaderType.ONE_COLUMN_INGREDIENT_FIRST)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testReaderTypeEnumAndEmptyLines2D_Coverage() {
        val types = Ocr3CategorizerRouter.ReaderType.entries
        assertThat(types).hasSize(4)
        assertThat(Ocr3CategorizerRouter.ReaderType.valueOf("ONE_COLUMN_INSTRUCTION_FIRST"))
            .isEqualTo(Ocr3CategorizerRouter.ReaderType.ONE_COLUMN_INSTRUCTION_FIRST)

        val (type, lines2D) = Ocr3CategorizerRouter.evaluateReaderType(listOf("4 tomates"), emptyList(), vocabulary)
        assertThat(type).isEqualTo(Ocr3CategorizerRouter.ReaderType.ONE_COLUMN_INGREDIENT_FIRST)
        assertThat(lines2D).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testEvaluateReaderType_TwoColumnsWithoutIngredientsHeader_RoutesToTwoColumns() {
        val lines2D = listOf(
            OcrTextLine("4 tomates", top = 100, left = 100, bottom = 400, right = 400),
            OcrTextLine("2 c. à soupe d'huile", top = 100, left = 500, bottom = 400, right = 800)
        )
        val linesWithoutTitle = lines2D.map { it.text }

        val (readerType, processed2D) = Ocr3CategorizerRouter.evaluateReaderType(linesWithoutTitle, lines2D, vocabulary)
        assertThat(readerType).isEqualTo(Ocr3CategorizerRouter.ReaderType.TWO_COLUMNS_INGREDIENT_FIRST)
        assertThat(processed2D).isNotEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsTitleCandidateLine_AllAtomicBranches() {
        val linesWithoutTitle = listOf("salade de tomates", "coupez les tomates")

        // 1. Blank text -> false
        assertWithMessage("Une chaîne de texte vide ne doit pas être candidate titre")
            .that(Ocr3CategorizerRouter.isTitleCandidateLine("", linesWithoutTitle))
            .isFalse()

        // 2. Exact match -> false
        assertWithMessage("Un texte égal à une ligne courante ne doit pas être conservé comme titre 2D indépendant")
            .that(Ocr3CategorizerRouter.isTitleCandidateLine("salade de tomates", linesWithoutTitle))
            .isFalse()

        // 3. Target contains cleanText -> false
        assertWithMessage("Un fragment contenu dans une ligne courante ne doit pas être conservé comme titre 2D")
            .that(Ocr3CategorizerRouter.isTitleCandidateLine("tomates", linesWithoutTitle))
            .isFalse()

        // 4. CleanText contains target -> false
        assertWithMessage("Un texte englobant une ligne courante ne doit pas être conservé comme titre 2D")
            .that(Ocr3CategorizerRouter.isTitleCandidateLine("la salade de tomates maison", linesWithoutTitle))
            .isFalse()

        // 5. No match in linesWithoutTitle -> true
        assertWithMessage("Un titre autonome absent du corps de texte doit être retenu comme candidat titre 2D")
            .that(Ocr3CategorizerRouter.isTitleCandidateLine("poulet rôti aux herbes", linesWithoutTitle))
            .isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCalculateDynamicSplitX_NarrowAndWideImages_AdaptsSplitThreshold() {
        // Image étroite (largeur active de 10 à 500 px) : Colonne 1 (left=20), Colonne 2 (left=280)
        val narrowLines2D = listOf(
            OcrTextLine("500 g d'épinards", left = 20, right = 200, top = 100, bottom = 130),
            OcrTextLine("2 gousses d'ail", left = 20, right = 180, top = 140, bottom = 170),
            OcrTextLine("250 g de ricotta", left = 280, right = 480, top = 100, bottom = 130),
            OcrTextLine("200 g de parmesan", left = 280, right = 490, top = 140, bottom = 170)
        )
        val narrowSplitX = Ocr3CategorizerRouter.calculateDynamicSplitX(narrowLines2D)
        assertWithMessage("Sur une image étroite de 500 px, splitX doit s'adapter dynamiquement à la moitié (ex: ~150 px)")
            .that(narrowSplitX)
            .isEqualTo(150)

        // Image large/standard (largeur active de 50 à 1000 px) : Colonne 1 (left=50), Colonne 2 (left=550)
        val wideLines2D = listOf(
            OcrTextLine("500 g d'épinards", left = 50, right = 400, top = 100, bottom = 130),
            OcrTextLine("250 g de ricotta", left = 550, right = 950, top = 100, bottom = 130)
        )
        val wideSplitX = Ocr3CategorizerRouter.calculateDynamicSplitX(wideLines2D)
        assertWithMessage("Sur une image standard/large, splitX doit valoir 300 px")
            .that(wideSplitX)
            .isEqualTo(300)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testRouter_MetadataSidebarOnLeftInstructionsOnRight_RoutesToNarrativeOnlyInstructions() {
        val lines2D = listOf(
            OcrTextLine("20 MIN", top = 100, left = 50, bottom = 130, right = 200),
            OcrTextLine("4 PERS.", top = 140, left = 50, bottom = 170, right = 200),
            OcrTextLine("FACILE", top = 180, left = 50, bottom = 210, right = 200),
            OcrTextLine("1) Faites chauffer l'huile d'olive dans une sauteuse.", top = 100, left = 500, bottom = 130, right = 950),
            OcrTextLine("Ajoutez 200 g de poulet et faites rissoler pendant 10 minutes.", top = 140, left = 500, bottom = 170, right = 950),
            OcrTextLine("Versez la crème et laissez mijoter à feu doux.", top = 180, left = 500, bottom = 210, right = 950)
        )
        val linesWithoutTitle = lines2D.map { it.text }

        val (readerType, _) = Ocr3CategorizerRouter.evaluateReaderType(linesWithoutTitle, lines2D, vocabulary)

        assertWithMessage("Une recette avec bandeau de méta-données à gauche et instructions à droite doit être routée vers le Type 3 (Instructions Seules)")
            .that(readerType)
            .isEqualTo(Ocr3CategorizerRouter.ReaderType.ONE_COLUMN_ONLY_INSTRUCTIONS)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testRouter_SoupeGlaceePoivrons_MetadataLeftInstructionsRight_RoutesToNarrativeOnlyInstructions() {
        val lines2D = listOf(
            OcrTextLine("Soupe glacée de poivrons", top = 74, left = 56, bottom = 191, right = 1137),
            OcrTextLine("Bon mardhé", top = 232, left = 56, bottom = 275, right = 252),
            OcrTextLine("Préparation: 10 mn", top = 287, left = 72, bottom = 337, right = 383),
            OcrTextLine("Cuisson: 15 mn", top = 343, left = 56, bottom = 394, right = 313),
            OcrTextLine("Repos: 3 h", top = 404, left = 58, bottom = 460, right = 226),
            OcrTextLine("1 Egouttez et taillez 200 g de poivrons rouges", top = 209, left = 438, bottom = 265, right = 1276),
            OcrTextLine("en conserve en gros morceaux.", top = 270, left = 431, bottom = 327, right = 997),
            OcrTextLine("2 Faites-les revenir avec 1 oignon rouge haché", top = 322, left = 468, bottom = 377, right = 1290),
            OcrTextLine("dans 1 cà sd'huile d'olive, 5 mn à feu moyen,", top = 380, left = 434, bottom = 434, right = 1268),
            OcrTextLine("le temps quil devienne transparent.", top = 440, left = 436, bottom = 497, right = 1074),
            OcrTextLine("3 Ajoutez-y 50 cl de bouillon, portez à ébullition", top = 493, left = 473, bottom = 555, right = 1328),
            OcrTextLine("et laissez mijoter, 5 mn, à feu moyen. Mixez en", top = 551, left = 436, bottom = 611, right = 1278),
            OcrTextLine("velouté fin. Laissez refroidir puis réservez, 3 h,", top = 610, left = 447, bottom = 667, right = 1274),
            OcrTextLine("au frigo. Servez avec des pistaches rôties.", top = 671, left = 438, bottom = 729, right = 1182)
        )
        val linesWithoutTitle = lines2D.drop(1).map { it.text }

        val (readerType, _) = Ocr3CategorizerRouter.evaluateReaderType(linesWithoutTitle, lines2D, vocabulary)

        assertWithMessage("La recette 'Soupe glacée de poivrons' (bandeau méta à gauche, consignes à droite) doit être routée vers le Type 3 (Instructions Seules)")
            .that(readerType)
            .isEqualTo(Ocr3CategorizerRouter.ReaderType.ONE_COLUMN_ONLY_INSTRUCTIONS)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testEvaluateReaderType_OneColumnSmallCoordinatesNoHeader_SelectsOneColumn() {
        val lines2D = listOf(
            OcrTextLine("sel", left = 10, right = 50, top = 10, bottom = 20)
        )
        val (readerType, _) = Ocr3CategorizerRouter.evaluateReaderType(
            linesWithoutTitle = listOf("sel"),
            lines2D = lines2D,
            vocabulary = vocabulary
        )
        assertWithMessage("Un scan 1 colonne avec petites coordonnées et sans en-tête doit sélectionner ONE_COLUMN_INGREDIENT_FIRST")
            .that(readerType)
            .isEqualTo(Ocr3CategorizerRouter.ReaderType.ONE_COLUMN_INGREDIENT_FIRST)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testEvaluateReaderType_Real2DScanSubConditions_SelectsTwoColumns() {
        // Sub-condition 1: right > 300
        val linesRight = listOf(
            OcrTextLine("100 g de farine", left = 10, right = 200, top = 10, bottom = 20),
            OcrTextLine("200 g de sucre", left = 350, right = 550, top = 10, bottom = 20)
        )
        val (resRight, _) = Ocr3CategorizerRouter.evaluateReaderType(listOf("100 g de farine", "200 g de sucre"), linesRight, vocabulary)
        assertThat(resRight).isEqualTo(Ocr3CategorizerRouter.ReaderType.TWO_COLUMNS_INGREDIENT_FIRST)

        // Sub-condition 2: left > 300
        val linesLeft = listOf(
            OcrTextLine("100 g de farine", left = 10, right = 200, top = 10, bottom = 20),
            OcrTextLine("200 g de sucre", left = 350, right = 550, top = 10, bottom = 20)
        )
        val (resLeft, _) = Ocr3CategorizerRouter.evaluateReaderType(listOf("100 g de farine", "200 g de sucre"), linesLeft, vocabulary)
        assertThat(resLeft).isEqualTo(Ocr3CategorizerRouter.ReaderType.TWO_COLUMNS_INGREDIENT_FIRST)

        // Sub-condition 3: bottom > 300
        val linesBottom = listOf(
            OcrTextLine("100 g de farine", left = 10, right = 200, top = 10, bottom = 20),
            OcrTextLine("200 g de sucre", left = 350, right = 550, top = 10, bottom = 350)
        )
        val (resBottom, _) = Ocr3CategorizerRouter.evaluateReaderType(listOf("100 g de farine", "200 g de sucre"), linesBottom, vocabulary)
        assertThat(resBottom).isEqualTo(Ocr3CategorizerRouter.ReaderType.TWO_COLUMNS_INGREDIENT_FIRST)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testEvaluateReaderType_EmptyLines2D_SelectsOneColumn() {
        // Empty lines2D -> ONE_COLUMN_INGREDIENT_FIRST
        val (resEmpty, _) = Ocr3CategorizerRouter.evaluateReaderType(listOf("sel"), emptyList(), vocabulary)
        assertThat(resEmpty).isEqualTo(Ocr3CategorizerRouter.ReaderType.ONE_COLUMN_INGREDIENT_FIRST)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testRouter_MetadataSidebarWithShortNonIngredientLabelAndInstructionsOnRight_RoutesToNarrativeOnlyInstructions() {
        val lines2D = listOf(
            OcrTextLine("20 MIN", top = 100, left = 50, bottom = 130, right = 200),
            OcrTextLine("4 PERS.", top = 140, left = 50, bottom = 170, right = 200),
            OcrTextLine("NIVEAU 1", top = 180, left = 50, bottom = 210, right = 200),
            OcrTextLine("ENTRÉE FROIDE", top = 220, left = 50, bottom = 250, right = 220),
            OcrTextLine("1) Faites chauffer l'huile d'olive dans une sauteuse.", top = 100, left = 500, bottom = 130, right = 950),
            OcrTextLine("Ajoutez 200 g de poulet et faites rissoler pendant 10 minutes.", top = 140, left = 500, bottom = 170, right = 950),
            OcrTextLine("Versez la crème et laissez mijoter à feu doux.", top = 180, left = 500, bottom = 210, right = 950)
        )
        val linesWithoutTitle = lines2D.map { it.text }

        val (readerType, _) = Ocr3CategorizerRouter.evaluateReaderType(linesWithoutTitle, lines2D, vocabulary)

        assertWithMessage("Un bandeau latéral gauche contenant une mention courte non-ingrédient ('NIVEAU 1', 'ENTRÉE FROIDE') face à des instructions à droite doit router vers le Type 3 (Instructions Seules)")
            .that(readerType)
            .isEqualTo(Ocr3CategorizerRouter.ReaderType.ONE_COLUMN_ONLY_INSTRUCTIONS)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testEvaluateColumnIngredientSignal_StopsAtInstructionStart_AndIgnoresWrappedContinuations() {
        val instructionColumn = listOf(
            OcrTextLine("1) Découpez deux grands tronçons dans le concombre.", top = 220, left = 95, bottom = 260, right = 590),
            OcrTextLine("gorger.", top = 650, left = 95, bottom = 680, right = 190),
            OcrTextLine("blanc avec les herbes et la salade.", top = 760, left = 95, bottom = 800, right = 590),
            OcrTextLine("douille.", top = 1015, left = 95, bottom = 1045, right = 205)
        )
        val (hasAnyInst, hasStrongInst) = Ocr3CategorizerRouter.evaluateColumnIngredientSignal(instructionColumn, vocabulary)
        assertWithMessage("Une colonne démarrant par une étape d'instruction ne doit pas être qualifiée en ingrédient (hasAny)")
            .that(hasAnyInst)
            .isFalse()
        assertWithMessage("Une colonne démarrant par une étape d'instruction ne doit pas être qualifiée en ingrédient (hasStrong)")
            .that(hasStrongInst)
            .isFalse()

        val preparationHeaderColumn = listOf(
            OcrTextLine("PRÉPARATION", top = 200, left = 500, bottom = 230, right = 650),
            OcrTextLine("sel", top = 250, left = 500, bottom = 280, right = 560)
        )
        val (hasAnyHeader, hasStrongHeader) = Ocr3CategorizerRouter.evaluateColumnIngredientSignal(preparationHeaderColumn, vocabulary)
        assertWithMessage("Une colonne démarrant par un en-tête 'PRÉPARATION' doit stopper la détection d'ingrédients (hasAny)")
            .that(hasAnyHeader)
            .isFalse()
        assertWithMessage("Une colonne démarrant par un en-tête 'PRÉPARATION' doit stopper la détection d'ingrédients (hasStrong)")
            .that(hasStrongHeader)
            .isFalse()

        val ingredientsBeforeInstructionsColumn = listOf(
            OcrTextLine("Préparation : 15 mn", top = 100, left = 50, bottom = 130, right = 220),
            OcrTextLine("250 g de fromage blanc", top = 160, left = 50, bottom = 190, right = 250),
            OcrTextLine("1) Mélangez le tout.", top = 300, left = 50, bottom = 330, right = 280)
        )
        val (hasAnyIngrFirst, hasStrongIngrFirst) = Ocr3CategorizerRouter.evaluateColumnIngredientSignal(ingredientsBeforeInstructionsColumn, vocabulary)
        assertWithMessage("Une colonne ayant un ingrédient quantifié avant les instructions doit conserver hasAny = true")
            .that(hasAnyIngrFirst)
            .isTrue()
        assertWithMessage("Une colonne ayant un ingrédient quantifié avant les instructions doit conserver hasStrong = true")
            .that(hasStrongIngrFirst)
            .isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testRouter_InstructionsOnLeftIngredientsOnRight_RoutesToOneColumnInstructionFirst() {
        val lines2D = listOf(
            OcrTextLine("1) Découpez le concombre en tronçons.", top = 220, left = 95, bottom = 260, right = 590),
            OcrTextLine("gorger.", top = 650, left = 95, bottom = 680, right = 190),
            OcrTextLine("2) Mélangez le fromage blanc avec les herbes.", top = 720, left = 95, bottom = 760, right = 590),
            OcrTextLine("douille.", top = 1015, left = 95, bottom = 1045, right = 205),
            OcrTextLine("POUR", top = 230, left = 1700, bottom = 260, right = 1810),
            OcrTextLine("4 PERSONNES:", top = 270, left = 1610, bottom = 300, right = 1900),
            OcrTextLine("1 grand concombre", top = 310, left = 1630, bottom = 355, right = 1900),
            OcrTextLine("250 g de fromage blanc", top = 435, left = 1590, bottom = 480, right = 1930)
        )
        val linesWithoutTitle = lines2D.map { it.text }

        val (readerType, _) = Ocr3CategorizerRouter.evaluateReaderType(linesWithoutTitle, lines2D, vocabulary)

        assertWithMessage("Une fiche avec instructions en colonne gauche et ingrédients en colonne droite doit router vers le Type 4 (ONE_COLUMN_INSTRUCTION_FIRST)")
            .that(readerType)
            .isEqualTo(Ocr3CategorizerRouter.ReaderType.ONE_COLUMN_INSTRUCTION_FIRST)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testAlign2DLinesWithCleanedLines_RemovedTitleFragmentDoesNotDuplicateExactMatchedLine() {
        val lines2D = listOf(
            OcrTextLine("FONDUE EE *", top = 1403, left = 42, bottom = 1420, right = 154),
            OcrTextLine("•75 cl de bière blonde", top = 1561, left = 47, bottom = 1583, right = 206),
            OcrTextLine("•poivre du moulin", top = 1767, left = 50, bottom = 1794, right = 182),
            OcrTextLine("FONDUE", top = 1246, left = 293, bottom = 1286, right = 431),
            OcrTextLine("À LA BIÈRE", top = 1299, left = 284, bottom = 1342, right = 442),
            OcrTextLine("PRÉPARATION", top = 1399, left = 261, bottom = 1421, right = 409)
        )
        // Le titre "FONDUE À LA BIÈRE" a été extrait ; "FONDUE EE *" subsiste une seule fois dans linesWithoutTitle
        val linesWithoutTitle = listOf(
            "FONDUE EE *",
            "•75 cl de bière blonde",
            "•poivre du moulin",
            "PRÉPARATION"
        )

        val aligned = Ocr3CategorizerRouter.align2DLinesWithCleanedLines(
            lines2D = lines2D,
            linesWithoutTitle = linesWithoutTitle,
            titleLines2D = emptyList(),
            repairs = vocabulary.ocrSpellingRepairs,
            diacriticRepairs = vocabulary.ocrDiacriticRepairs
        )

        assertWithMessage("La ligne de titre 'FONDUE' (colonne droite) ne doit pas être réinjectée en doublon de 'FONDUE EE *'")
            .that(aligned.count { it.text == "FONDUE EE *" })
            .isEqualTo(1)
        assertWithMessage("Seule la vraie ligne 'FONDUE EE *' (colonne gauche, left=42) doit être conservée")
            .that(aligned.first { it.text == "FONDUE EE *" }.left)
            .isEqualTo(42)
        assertWithMessage("Les 4 lignes alignées doivent correspondre exactement à linesWithoutTitle sans fantôme de titre")
            .that(aligned.map { it.text })
            .containsExactly("FONDUE EE *", "•75 cl de bière blonde", "•poivre du moulin", "PRÉPARATION")
            .inOrder()
    }

    /**
     * Couvre les branches restantes de [Ocr3CategorizerRouter.evaluateColumnIngredientSignal]
     * (lignes 190, 198, 207) et de [Ocr3CategorizerRouter.align2DLinesWithCleanedLines] (ligne 267).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testEvaluateColumnSignalAndAlign2DLines_RemainingBranches() {
        // 1. L190 : chacun des 6 mots-clés de filtre sur une ligne distincte + L207 (unit != null sans quantity)
        val unitOnlyVocab = vocabulary.copy(culinaryMeasurementUnits = listOf("pincée", "cuillère à soupe"))
        val skipAndUnitLines = listOf(
            OcrTextLine("Marché", top = 10, left = 0, bottom = 20, right = 100),
            OcrTextLine("Marche", top = 20, left = 0, bottom = 30, right = 100),
            OcrTextLine("Mardh", top = 30, left = 0, bottom = 40, right = 100),
            OcrTextLine("Budget", top = 40, left = 0, bottom = 50, right = 100),
            OcrTextLine("Prix", top = 50, left = 0, bottom = 60, right = 100),
            OcrTextLine("Facile", top = 60, left = 0, bottom = 70, right = 100),
            OcrTextLine("pincée de safran", top = 70, left = 0, bottom = 80, right = 150)
        )
        val (hasAnyUnit, hasStrongUnit) = Ocr3CategorizerRouter.evaluateColumnIngredientSignal(skipAndUnitLines, unitOnlyVocab)
        assertWithMessage("Une unité sans quantité doit fournir un signal fort d'ingrédient (L207)")
            .that(hasAnyUnit && hasStrongUnit)
            .isTrue()

        // 2. L198 : en-tête d'instructions suivi d'un espace ('Préparation de la sauce') puis de ':' au milieu ('Préparation: étape 1')
        val (hasAfterSpaceHeader, _) = Ocr3CategorizerRouter.evaluateColumnIngredientSignal(
            listOf(OcrTextLine("Préparation de la sauce", top = 10, left = 0, bottom = 20, right = 200)),
            vocabulary
        )
        assertWithMessage("En-tête suivi d'un espace doit interrompre la détection (L198)")
            .that(hasAfterSpaceHeader)
            .isFalse()

        val (hasAfterColonHeader, _) = Ocr3CategorizerRouter.evaluateColumnIngredientSignal(
            listOf(OcrTextLine("Préparation: étape 1", top = 10, left = 0, bottom = 20, right = 200)),
            vocabulary
        )
        assertWithMessage("En-tête suivi de ':' interne doit interrompre la détection (L198)")
            .that(hasAfterColonHeader)
            .isFalse()

        val (hasAfterInstSpace, _) = Ocr3CategorizerRouter.evaluateColumnIngredientSignal(
            listOf(OcrTextLine("Instructions de montage", top = 10, left = 0, bottom = 20, right = 200)),
            vocabulary
        )
        assertWithMessage("'Instructions de montage' doit interrompre via startsWith(\"h \") (L198)")
            .that(hasAfterInstSpace)
            .isFalse()

        val (hasAfterInstColon, _) = Ocr3CategorizerRouter.evaluateColumnIngredientSignal(
            listOf(OcrTextLine("Instructions: début", top = 10, left = 0, bottom = 20, right = 200)),
            vocabulary
        )
        assertWithMessage("'Instructions: début' doit interrompre via startsWith(\"h:\") (L198)")
            .that(hasAfterInstColon)
            .isFalse()

        // 3. L267 : cible blanche dans linesWithoutTitle + ligne non appariée en passe 2
        val aligned = Ocr3CategorizerRouter.align2DLinesWithCleanedLines(
            lines2D = listOf(OcrTextLine("beurre salé", top = 10, left = 10, bottom = 20, right = 100)),
            linesWithoutTitle = listOf("   ", "carottes râpées"),
            titleLines2D = emptyList(),
            repairs = emptyList(),
            diacriticRepairs = emptyList()
        )
        assertWithMessage("Aucune correspondance partielle ne doit être trouvée entre 'beurre salé' et 'carottes râpées'")
            .that(aligned)
            .isEmpty()
    }
}
