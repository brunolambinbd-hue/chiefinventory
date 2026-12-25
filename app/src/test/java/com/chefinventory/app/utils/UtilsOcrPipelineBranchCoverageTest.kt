package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Before
import org.junit.Test

/**
 * Tests unitaires ciblés améliorant la couverture en branches des étapes du pipeline OCR dans
 * `com.chefinventory.app.utils` (`IngredientParser`, `Ocr1Corrector`, `Ocr2DSpatialLayoutSorter`,
 * `Ocr3Categorizer1_BlockA_Metadata`, `Ocr3Categorizer5_BlockE_Dispatch`, `Ocr3CategorizerRouter`,
 * `Ocr3CategorizerSource`, `Ocr3CategorizerTitleExtractor2_BlockB_Scoring`,
 * `Ocr3CategorizerUnfinishedIngredient`, `OcrInstructionUtils`, `Ocr5BeautifierIngredient`,
 * `Ocr5BeautifierInstruction`, `Ocr5BeautifierWine`, `Ocr4MergerIngredientSplitter`).
 */
class UtilsOcrPipelineBranchCoverageTest {

    private lateinit var vocab: OcrVocabulary

    @Before
    fun setUp() {
        vocab = OcrVocabularyLoader.loadFromProjectResources()
    }

    /**
     * Couvre les branches de fallback et de valeurs par défaut de [IngredientParser] :
     * `FAT_OR_VOLUME_SPECIFIER`, `PERCENTAGE_SPECIFIER`, `extendLiquidCompoundEnd` (`startsWith`/`endsWith`),
     * `extendLiquidCompoundEndNormalized` / `findWordByWordFallbackSpansNormalized` (surcharges par défaut),
     * entrées non alphabétiques dans la taxonomie et chevauchement de spans.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIngredientParser_FallbackAndDefaultParameterBranches() {
        // 1. extendLiquidCompoundEnd avec startsWith et endsWith dans fullDict
        val extStarts = IngredientParser.extendLiquidCompoundEnd(
            remainingAfterBase = " de vin rouge",
            currentEnd = 8,
            fullDict = listOf("vinaigre blanc", "vin rouge de bourgogne"),
        )
        assertThat(extStarts).isGreaterThan(8)

        val extEnds = IngredientParser.extendLiquidCompoundEnd(
            remainingAfterBase = " de noix",
            currentEnd = 5,
            fullDict = listOf("cerneaux de noix")
        )
        assertThat(extEnds).isGreaterThan(5)

        // 2. findWordByWordFallbackSpans avec FAT_OR_VOLUME_SPECIFIER ("12% vol", "30% MG") et fallback vide
        val spansLegacy = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpans(
            line = "200 ml crème 30% MG 12% vol bio",
            name = "crème 30% MG 12% vol bio",
            nameStartInLine = 7,
            fullDict = listOf("crème fraîche"),
            ignoreModifiers = setOf("BIO"),
            spans = spansLegacy
        )
        assertThat(spansLegacy).isNotEmpty()

        val spansLegacyFallback = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpans(
            line = "200 ml 30% MG xyzabc",
            name = "30% MG xyzabc",
            nameStartInLine = 7,
            fullDict = emptyList(),
            ignoreModifiers = emptySet(),
            spans = spansLegacyFallback
        )
        assertThat(spansLegacyFallback).isNotEmpty()

        // 3. Surcharges par défaut extendLiquidCompoundEndNormalized & findWordByWordFallbackSpansNormalized
        assertThat(IngredientParser.extendLiquidCompoundEndNormalized(" de grenadine", 5)).isGreaterThan(5)
        assertThat(IngredientParser.extendLiquidCompoundEndNormalized(" de x", 5)).isEqualTo(5)

        val spansNorm = mutableListOf<IntRange>()
        IngredientParser.findWordByWordFallbackSpansNormalized(
            line = "100 ml lait 12% vol 30% MG inconnu",
            name = "lait 12% vol 30% MG inconnu",
            nameStartInLine = 7,
            normalizedDictItems = listOf("LAIT ENTIER"),
            ignoreModifiers = emptySet(),
            spans = spansNorm
        )
        assertThat(spansNorm).isNotEmpty()

        // 4. Taxonomie contenant des chaînes purement numériques/symboliques ("1234", "---") + accents
        val spansClean = IngredientParser.findCoreIngredientSpans(
            line = "200 g de 30% MG 12% vol xyzunknown",
            vocabulary = vocab,
            offTaxonomyList = listOf("1234", "----", "   ", "tomate")
        )
        assertThat(spansClean).isNotEmpty()
    }

    /**
     * Couvre les branches de [Ocr1Corrector], [Ocr2DSpatialLayoutSorter], [OcrInstructionUtils],
     * [Ocr3CategorizerSource] et [Ocr3CategorizerUnfinishedIngredient].
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCorrectorSpatialSorterInstructionUtilsSourceAndUnfinishedIngredient() {
        // 1. Ocr1Corrector : correction standard (exerce actionVerbs et réparations)
        assertThat(Ocr1Corrector.correct("Laissez reposer l heure")).contains("1 heure")
        assertThat(Ocr1Corrector.correct("200 g de farine")).contains("farine")

        // 2. Ocr2DSpatialLayoutSorter : 3 colonnes, 2 colonnes (>= 3 lignes en col 2), puces et préfixes d'unité
        val lines3Col = listOf(
            OcrTextLine("200 g farine", top = 100, left = 20, bottom = 130, right = 200),
            OcrTextLine("3 oeufs", top = 140, left = 20, bottom = 170, right = 200),
            OcrTextLine("Mélanger le tout", top = 100, left = 360, bottom = 130, right = 600),
            OcrTextLine("Cuire 20 min", top = 140, left = 360, bottom = 170, right = 600),
            OcrTextLine("Vin rouge", top = 100, left = 720, bottom = 130, right = 950)
        )
        assertThat(Ocr2DSpatialLayoutSorter.analyzeSpatialDensity(lines3Col).columnCount).isEqualTo(3)

        val lines2Col = listOf(
            OcrTextLine("• 1 c.", top = 100, left = 20, bottom = 130, right = 200),
            OcrTextLine("2", top = 140, left = 20, bottom = 170, right = 200),
            OcrTextLine("1", top = 180, left = 20, bottom = 210, right = 200),
            OcrTextLine("Etape 1", top = 100, left = 420, bottom = 130, right = 700),
            OcrTextLine("Etape 2", top = 140, left = 420, bottom = 170, right = 700),
            OcrTextLine("Etape 3", top = 180, left = 420, bottom = 210, right = 700)
        )
        assertThat(Ocr2DSpatialLayoutSorter.analyzeSpatialDensity(lines2Col).columnCount).isEqualTo(2)
        val (banners, body) = Ocr2DSpatialLayoutSorter.extractTitleBanners(lines2Col, vocab)
        assertThat(banners.size + body.size).isEqualTo(lines2Col.size)
        assertThat(Ocr2DSpatialLayoutSorter.sortSingleColumn(lines2Col)).hasSize(lines2Col.size)

        // 3. OcrInstructionUtils.hasActionVerb avec keywords vides/courts (< 3 chars) -> false (ligne 85)
        assertThat(OcrInstructionUtils.hasActionVerb("Mélanger les œufs", listOf("", "a", "de"))).isFalse()

        // 4. Ocr3CategorizerSource : lignes contenant kcal, pers., personnes (ligne 65)
        assertThat(Ocr3CategorizerSource.isSourceLine("450 kcal par part", vocab)).isFalse()
        assertThat(Ocr3CategorizerSource.isSourceLine("Pour 4 pers.", vocab)).isFalse()
        assertThat(Ocr3CategorizerSource.isSourceLine("Pour 6 personnes", vocab)).isFalse()

        // 5. Ocr3CategorizerUnfinishedIngredient : retour false (ligne 117) et isModifierName (ligne 90)
        val rawIngs = mutableListOf("200 g de tomates")
        val mergedFalse = Ocr3CategorizerUnfinishedIngredient.tryMergeUnfinishedQuantityLine(
            workingLine = "Mélanger dans un bol",
            currentSection = Ocr3Categorizer.SECTION_INGREDIENTS,
            containsAction = false,
            startsWithBullet = false,
            vocabulary = vocab,
            rawIngredientsList = rawIngs,
            seenIngredientKeywords = mutableSetOf()
        )
        assertThat(mergedFalse).isFalse()

        val rawIngsMod = mutableListOf("2 gros")
        Ocr3CategorizerUnfinishedIngredient.tryMergeUnfinishedQuantityLine(
            workingLine = "oignons blancs",
            currentSection = Ocr3Categorizer.SECTION_INGREDIENTS,
            containsAction = false,
            startsWithBullet = false,
            vocabulary = vocab,
            rawIngredientsList = rawIngsMod,
            seenIngredientKeywords = mutableSetOf()
        )
        assertThat(rawIngsMod).isNotEmpty()
    }

    /**
     * Couvre les branches de [Ocr3CategorizerRouter], [Ocr3CategorizerTitleExtractor2_BlockB_Scoring],
     * [Ocr3Categorizer1_BlockA_Metadata] et [Ocr3Categorizer5_BlockE_Dispatch].
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testCategorizerRouterTitleScoringMetadataAndDispatchBranches() {
        // 1. Ocr3CategorizerRouter : calculateDynamicSplitX (vide, activeWidth <= 0, 1 seule colonne), align2DLines, evaluateColumnIngredientSignal
        assertThat(Ocr3CategorizerRouter.calculateDynamicSplitX(emptyList())).isEqualTo(450)
        assertThat(Ocr3CategorizerRouter.calculateDynamicSplitX(listOf(OcrTextLine("A", 10, 100, 20, 50)))).isEqualTo(450)
        assertThat(
            Ocr3CategorizerRouter.calculateDynamicSplitX(
                listOf(OcrTextLine("A", 10, 10, 20, 300), OcrTextLine("B", 30, 20, 40, 280))
            )
        ).isGreaterThan(0)
        assertThat(
            Ocr3CategorizerRouter.align2DLinesWithCleanedLines(
                lines2D = emptyList(),
                linesWithoutTitle = listOf("A"),
                titleLines2D = emptyList(),
                repairs = emptyList(),
                diacriticRepairs = emptyList()
            )
        ).isEmpty()
        assertThat(
            Ocr3CategorizerRouter.align2DLinesWithCleanedLines(
                lines2D = listOf(OcrTextLine("A", bottom = 10, right = 10)),
                linesWithoutTitle = emptyList(),
                titleLines2D = emptyList(),
                repairs = emptyList(),
                diacriticRepairs = emptyList()
            )
        ).isEmpty()
        val alignedPartial = Ocr3CategorizerRouter.align2DLinesWithCleanedLines(
            lines2D = listOf(
                OcrTextLine("   ", bottom = 10, right = 100),
                OcrTextLine("200 g de farine", 20, 0, 30, 100),
                OcrTextLine("tomates cerises bio", 40, 0, 50, 100)
            ),
            linesWithoutTitle = listOf("200 g de farine blanche", "tomates cerises"),
            titleLines2D = emptyList(),
            repairs = emptyList(),
            diacriticRepairs = emptyList()
        )
        assertThat(alignedPartial).hasSize(2)

        val signalLines = listOf(
            OcrTextLine("   ", 0, 0, 10, 100),
            OcrTextLine("Marché facile budget prix mardh marche", 20, 0, 30, 200),
            OcrTextLine("4 personnes", 25, 0, 35, 200),
            OcrTextLine("Ingrédients:", 40, 0, 50, 200),
            OcrTextLine("Ingrédients pour 4", 60, 0, 70, 200),
            OcrTextLine("Fleur de sel de Guérande", 80, 0, 90, 200),
            OcrTextLine("200 g de farine", 100, 0, 110, 200)
        )
        val (hasIng, _) = Ocr3CategorizerRouter.evaluateColumnIngredientSignal(signalLines, vocab)
        assertThat(hasIng).isTrue()
        val (hasShort, hasStrongShort) = Ocr3CategorizerRouter.evaluateColumnIngredientSignal(
            listOf(
                OcrTextLine("Truc court", 10, 0, 20, 100),
                OcrTextLine("1. Mélangez le tout dans un grand bol", 30, 0, 40, 200)
            ),
            vocab
        )
        assertThat(hasShort).isTrue()
        assertThat(hasStrongShort).isFalse()
        val (hasStopByHeader, _) = Ocr3CategorizerRouter.evaluateColumnIngredientSignal(
            listOf(OcrTextLine("Préparation:", 10, 0, 20, 200)),
            vocab
        )
        assertThat(hasStopByHeader).isFalse()
        assertThat(Ocr3CategorizerRouter.isTitleCandidateLine("Tarte aux pommes", listOf("Tarte aux pommes"))).isTrue()

        // 2. Ocr3CategorizerTitleExtractor2_BlockB_Scoring : '*', 'EE *', mots de prix accentués/non accentués, connecteur apostrophe typographique
        val priceVocab = vocab.copy(
            priceTitleKeywords = listOf("bon marché", "budget raisonnable"),
            titleScoringConnectors = listOf("d'", "d’", "de")
        )
        assertThat(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Tarte *", priceVocab, null)).isFalse()
        assertThat(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Tarte EE *", priceVocab, null)).isFalse()
        assertThat(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Bon marché", priceVocab, null)).isFalse()
        assertThat(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Bon marche facile", priceVocab, null)).isFalse()
        assertThat(Ocr3CategorizerTitleExtractor2_BlockB_Scoring.isBaseCandidate("Repas bon marché", priceVocab, null)).isFalse()
        val (score, _) = Ocr3CategorizerTitleExtractor2_BlockB_Scoring.evaluateScore(
            candidate = "Tarte d’automne aux pommes",
            vocabulary = priceVocab,
            recipeIngredientWords = setOf("pommes"),
            firstIngredientWord = "pommes"
        )
        assertThat(score).isGreaterThan(0)

        // 3. Ocr3Categorizer1_BlockA_Metadata : article seul orphelin suivi d'une ligne avec quantité (lignes 106-107)
        val secBlockA = RawSections()
        secBlockA.rawIngredientsList.add("du")
        Ocr3Categorizer1_BlockA_Metadata.processBlockA_MetadataAndHangingLine(
            rawLine = "200 g de sucre",
            results = secBlockA,
            vocabulary = vocab,
            containsActionRegex = null,
            ingredientConnectors = vocab.ingredientConnectors,
            currentSection = Ocr3Categorizer.SECTION_INGREDIENTS,
            seenIngredientKeywords = mutableSetOf()
        )
        assertThat(secBlockA.rawIngredientsList).doesNotContain("du")

        // 4. Ocr3Categorizer5_BlockE_Dispatch : astuces/conseils (cuisson, étouffée, moelleuse, sauce, conseil, astuce)
        val secBlockE = RawSections()
        secBlockE.rawInstructionsList.add("Faites revenir doucement (sans brûler")
        val priorityVocab = vocab.copy(priorityIngredientPhrases = listOf("gousse de vanille"))
        val tipLines = listOf(
            "Conseil : servez chaud",
            "Astuce pour une viande moelleuse",
            "Cuisson à l'étouffée recommandée",
            "etouffee douce avec la sauce",
            "et mélangez doucement",
            "15 min de cuisson",
            "15 min + 30 min",
            "Temps de cuisson : 20 min",
            "20 min de repos",
            "2 heures",
            "1 gousse de vanille",
            "de beurre fondu"
        )
        for (tip in tipLines) {
            if (tip == "de beurre fondu") {
                secBlockE.rawInstructionsList.add("Ajoutez un morceau")
            }
            Ocr3Categorizer5_BlockE_Dispatch.processBlockE_SectionDispatch(
                workingLine = tip,
                lowerLine = tip.lowercase(),
                currentSection = Ocr3Categorizer.SECTION_INSTRUCTIONS,
                isIngredientListClosed = false,
                containsAction = false,
                startsWithBullet = false,
                startsWithConnector = tip.startsWith("et ") || tip.startsWith("de "),
                hasWeight = false,
                hasHardQuantity = tip.startsWith("1 "),
                isReappearance = false,
                hasInstructionTrigger = false,
                looksLikeIngredient = true,
                vocabulary = priorityVocab,
                results = secBlockE,
                seenIngredientKeywords = mutableSetOf()
            )
        }
        assertThat(secBlockE.rawInstructionsList).isNotEmpty()
    }

    /**
     * Couvre les branches de [Ocr3CategorizerTwoColumnsIngredientFirst] :
     * `isInstructionLineCandidate`, `extractIngredientCandidates`, `cleanIngredientsStream`,
     * `extractWineAndSources` et `extractInstructionLines` sur 2 colonnes 2D.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testTwoColumnsIngredientFirstBranches() {
        val customVocab = vocab.copy(
            ocrNoiseExclusions = vocab.ocrNoiseExclusions + "bruit_ocr",
            excludedOcrKeywords = vocab.excludedOcrKeywords + "motexclu"
        )
        val dummyLine = OcrTextLine("dummy", 10, 10, 20, 100)

        // 1. isInstructionLineCandidate (paramètre results par défaut + isTimeMetadataLine sans accent / préfixe / suffixe)
        assertThat(
            Ocr3CategorizerTwoColumnsIngredientFirst.isInstructionLineCandidate(
                cleanInstLine = "4 personnes",
                vocabulary = customVocab,
                line2D = dummyLine
            )
        ).isFalse()
        assertThat(
            Ocr3CategorizerTwoColumnsIngredientFirst.isInstructionLineCandidate(
                cleanInstLine = "Preparation 10 min",
                vocabulary = customVocab,
                line2D = dummyLine
            )
        ).isFalse()
        assertThat(
            Ocr3CategorizerTwoColumnsIngredientFirst.isInstructionLineCandidate(
                cleanInstLine = "Cuisson : 25 min",
                vocabulary = customVocab,
                line2D = dummyLine
            )
        ).isFalse()
        assertThat(
            Ocr3CategorizerTwoColumnsIngredientFirst.isInstructionLineCandidate(
                cleanInstLine = "25 min de repos",
                vocabulary = customVocab,
                line2D = dummyLine
            )
        ).isFalse()
        assertThat(
            Ocr3CategorizerTwoColumnsIngredientFirst.isInstructionLineCandidate(
                cleanInstLine = "Court",
                vocabulary = customVocab,
                line2D = dummyLine
            )
        ).isFalse()
        assertThat(
            Ocr3CategorizerTwoColumnsIngredientFirst.isInstructionLineCandidate(
                cleanInstLine = "Dans un grand saladier mélangez tous les ingrédients",
                vocabulary = customVocab,
                line2D = dummyLine
            )
        ).isTrue()

        // 2. extractIngredientCandidates (2 colonnes avec limites Y distinctes, pure metadata, vide)
        val lines2D = listOf(
            OcrTextLine("4 personnes", 10, 20, 20, 200),
            OcrTextLine("   ", 25, 20, 35, 200),
            OcrTextLine("200 g de farine", 50, 20, 60, 250),
            OcrTextLine("100 g de beurre", 50, 600, 60, 850),
            OcrTextLine("Mélangez la farine", 150, 20, 160, 300),
            OcrTextLine("Faites cuire 20 min", 250, 600, 260, 900)
        )
        val candidates = Ocr3CategorizerTwoColumnsIngredientFirst.extractIngredientCandidates(
            lines2D = lines2D,
            col1InstructionTopLimit = 150,
            col2InstructionTopLimit = 250,
            vocabulary = customVocab,
            results = RawSections()
        )
        assertThat(candidates).hasSize(2)

        // 3. cleanIngredientStream (vide, en-têtes protégés, glyphes orphelins € / Ô, bruit OCR, scorie, connecteur suspendu, vide après clean)
        val cleanedIng = Ocr3CategorizerTwoColumnsIngredientFirst.cleanIngredientStream(
            rawIngredientsStream = listOf(
                "   ",
                "Ingrédients",
                "Ingrédients pour 4",
                "Ingrédients:",
                "A.",
                "€€€",
                "ÔÔÔ",
                "1 €",
                "sel €",
                "bruit_ocr",
                "Poivre H",
                "200 g de",
                "motexclu"
            ),
            vocabulary = customVocab
        )
        assertThat(cleanedIng).contains("Poivre")
        assertThat(cleanedIng).contains("200 g de")

        // 4. extractWineAndSources (limite par défaut, ligne vide, verbe d'action ignoré, doublons vin et source)
        val wineSourceRes = RawSections()
        Ocr3CategorizerTwoColumnsIngredientFirst.extractWineAndSources(
            lines2D = listOf(
                OcrTextLine("   ", 10, 10, 20, 100),
                OcrTextLine("Mélangez le vin rouge dans la sauce", 30, 10, 40, 300),
                OcrTextLine("Vin conseillé : Bordeaux rouge", 50, 10, 60, 300),
                OcrTextLine("Vin conseillé : Bordeaux rouge", 70, 10, 80, 300),
                OcrTextLine("Recette proposée par Chef Paul", 90, 10, 100, 300),
                OcrTextLine("Recette proposée par Chef Paul", 110, 10, 120, 300)
            ),
            vocabulary = customVocab,
            results = wineSourceRes
        )
        assertThat(wineSourceRes.detectedSourceList).isNotEmpty()

        // 5. extractInstructionLines (2 colonnes, métadonnée pure, puce seule, en-tête instruction, nutrition, bruit non alphanum)
        val instLines = Ocr3CategorizerTwoColumnsIngredientFirst.extractInstructionLines(
            lines2D = listOf(
                OcrTextLine("4 personnes", 200, 20, 210, 200),
                OcrTextLine("•", 220, 20, 230, 200),
                OcrTextLine("Préparation", 240, 20, 250, 200),
                OcrTextLine("Préparation:", 260, 600, 270, 800),
                OcrTextLine("Valeurs nutritionnelles : 300 kcal", 280, 20, 290, 300),
                OcrTextLine("---", 300, 600, 310, 800),
                OcrTextLine("1. Mélangez tous les ingrédients.", 320, 20, 330, 300),
                OcrTextLine("2. Enfournez 30 min à 180°C.", 340, 600, 350, 900)
            ),
            col1InstructionTopLimit = 200,
            col2InstructionTopLimit = 200,
            vocabulary = customVocab
        )
        assertThat(instLines).hasSize(2)
    }

    /**
     * Couvre les branches restantes de [Ocr5BeautifierIngredient], [Ocr5BeautifierInstruction],
     * [Ocr5BeautifierWine] et [Ocr4MergerIngredientSplitter].
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBeautifiersAndIngredientSplitterBranches() {
        // 1. Ocr5BeautifierIngredient.clean3sIngredientScoria avec vocab null et non-null + trailing hanging word
        assertThat(Ocr5BeautifierIngredient.clean3sIngredientScoria("200 g de farine EE *"))
            .isEqualTo("200 g de farine")
        assertThat(Ocr5BeautifierIngredient.clean3sIngredientScoria("200 g de farine de EE *", vocab))
            .contains("farine")
        assertThat(Ocr5BeautifierIngredient.clean3sIngredientScoria("200 g de", vocab))
            .isEqualTo("200 g de")
        assertThat(Ocr5BeautifierIngredient.beautifyIngredients(listOf("2 tomates fraîches")))
            .isNotEmpty()

        // 2. Ocr5BeautifierInstruction : lettre isolée, ",.", mot poubelle final, unité finale, et toutes branches cleanImpossibleHyphens
        val beautifiedInst = Ocr5BeautifierInstruction.beautifyInstructions(
            instructions = listOf(
                "A.",
                "Mélangez-les et",
                "servez aussitôt.",
                "Ajoutez 2 c",
                "à soupe d'huile.",
                "Versez dans le,.",
                "saladier propre.",
                "Ajoutez le demi-citron, pré-chauffé, ou",
                "laissez reposer."
            ),
            stepActionKeywords = listOf("a", "mélanger", "servir"),
            hangingConnectors = listOf("de", "et")
        )
        assertThat(beautifiedInst).isNotEmpty()
        val hyphenVocab = vocab.copy(
            hyphenatedPrefixes = listOf("mi", "demi"),
            stepActionKeywords = listOf("ab", "cuire"),
            imperativePronounClitics = listOf("les"),
            standaloneHyphenatedWords = listOf("garde-manger")
        )
        assertThat(Ocr5BeautifierInstruction.cleanImpossibleHyphens("Sans tiret ici", hyphenVocab))
            .isEqualTo("Sans tiret ici")
        val cleanedHyphens = Ocr5BeautifierInstruction.cleanImpossibleHyphens(
            "mi- cuit mélangez- bien cuire- doucement ab- rien les- ajouter garde- manger four- chaud",
            hyphenVocab
        )
        assertThat(cleanedHyphens).contains("mi-")
        assertThat(cleanedHyphens).contains("mélangez-")
        assertThat(cleanedHyphens).contains("cuire-")
        assertThat(cleanedHyphens).contains("les-")
        assertThat(cleanedHyphens).contains("garde-")
        assertThat(cleanedHyphens).contains("four chaud")

        // 3. Ocr5BeautifierWine : lettre isolée ignorée (ligne 161)
        val wines = Ocr5BeautifierWine.beautifyWines(listOf("B", "Bordeaux rouge 2020"), vocab)
        assertThat(wines).hasSize(1)

        // 4. Ocr4MergerIngredientSplitter : c. à café, cuillère à café, parenthèses, préfixe/connecteur/nombre, suivi de "de"
        val splitLines = listOf(
            "1 c. à café de sel",
            "1 cuillère à café de cannelle",
            "200 g de tomates (ou poivrons rouges)",
            "huile d'olive et vinaigre de vin",
            "deux tomates et trois carottes"
        )
        for (line in splitLines) {
            val parts = Ocr4MergerIngredientSplitter.splitCombinedIngredients(
                line = line,
                commonItems = vocab.commonIngredientsNoQty,
                mandatoryComplements = vocab.mandatoryComplementIngredients
            )
            assertThat(parts).isNotEmpty()
        }
    }
}
