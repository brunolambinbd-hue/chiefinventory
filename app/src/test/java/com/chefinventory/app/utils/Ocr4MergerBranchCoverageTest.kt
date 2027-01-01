package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Before
import org.junit.Test

/**
 * Tests unitaires dédiés aux branches de [Ocr4Merger] (`mergeIngredients`, `mergeInstructions`,
 * `isHanging`, `startsWithConnector`) : césures typographiques, ponctuations, parenthèses non fermées,
 * connecteurs de plage, assaisonnements sel/poivre, abréviations d'unités et clitiques impératifs.
 */
class Ocr4MergerBranchCoverageTest {

    private lateinit var vocab: OcrVocabulary

    @Before
    fun setUp() {
        vocab = OcrVocabularyLoader.loadFromProjectResources()
    }

    /**
     * Couvre les branches de [Ocr4Merger.mergeIngredients] :
     * lignes vides, ponctuation terminale `,`/`.`, connecteurs de plage (`ou`, `à`, `a`, ` -`, `-`),
     * fusion assaisonnement poivre/sel, blocage sel/poivre invalide, césures avec trait d'union
     * (mot composé, préfixe, coupure intra-mot, parenthèse ouverte, tiret court) et parenthèse non fermée.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMergeIngredients_PunctuationRangeSeasoningHyphensAndParentheses() {
        val raw = listOf(
            "   ",
            "200 g de farine,",
            "100 g de beurre.",
            "2 ou",
            "3 tomates",
            "10 à",
            "15 olives",
            "4 a",
            "5 feuilles",
            "2 -",
            "3 gousses d'ail",
            "Poivre",
            "de Cayenne",
            "Sel",
            "de Guérande",
            "Sel",
            "de tomates",
            "Poivre",
            "du jardin",
            "200 g de cour-",
            "gettes",
            "1 demi-",
            "citron",
            "200 g de pâtes (type",
            "tagliatelles)",
            "100 g de fromage -",
            "râpé",
            "-",
        )
        val merged = Ocr4Merger.mergeIngredients(
            rawIngredients = raw,
            preparationModifiers = vocab.ingredientPreparationModifiers,
            commonIngredients = vocab.commonIngredientsNoQty,
            mandatoryComplements = vocab.mandatoryComplementIngredients,
            saltOrigins = vocab.saltVarietyOrigins,
            pepperOrigins = vocab.pepperDeOriginItems,
        )
        assertThat(merged).isNotEmpty()
        assertThat(merged.any { it.contains("courgettes", ignoreCase = true) }).isTrue()
        assertThat(merged.any { it.contains("demi-citron", ignoreCase = true) }).isTrue()
        assertThat(merged.any { it.contains("Cayenne", ignoreCase = true) }).isTrue()
        assertThat(merged.any { it.contains("Guérande", ignoreCase = true) }).isTrue()
    }

    /**
     * Couvre les cas limites de [Ocr4Merger.mergeIngredients] : sous-en-têtes, fallback origines sel/poivre,
     * blocages sel/poivre (`d'`, `de`), césures avec mot composé, parenthèse ouverte avec `et-`, `et-` seul,
     * et toutes les branches de `isOrphanModifier` (virgule, parenthèse, > 5 mots, participes passés, modificateurs).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMergeIngredients_HyphenEdgeCasesSubHeadersAndOrphanModifiers() {
        val raw = listOf(
            "200 g de",
            "Pour la sauce:",
            "Sel",
            "d'ailleurs",
            "Poivre",
            "de jardin",
            "Poivre",
            "d'ici",
            "Sel",
            "de Guérande",
            "Poivre",
            "du moulin",
            "1 garde-",
            "manger",
            "1 citron (et-",
            "zeste)",
            "et-",
            "sel",
            "cour-",
            "123",
            "200 g de tomates",
            ", pelées",
            "200 g de carottes",
            "(bio)",
            "200 g de courgettes",
            "un deux trois quatre cinq six",
            "1 oignon",
            "émincé",
            "1 pomme",
            "pelée",
            "2 poivrons",
            "coupés",
            "2 tomates",
            "pelées",
            "1 chou",
            "farci",
            "2 choux",
            "farcis",
            "1 tomate",
            "farcie",
            "2 tomates",
            "farcies",
            "1 citron",
            "bio",
            "1 orange",
            "bio frais",
            "1 pomme",
            "fra"
        )
        val merged = Ocr4Merger.mergeIngredients(
            rawIngredients = raw,
            preparationModifiers = listOf("bio", "frais"),
            commonIngredients = vocab.commonIngredientsNoQty,
            mandatoryComplements = vocab.mandatoryComplementIngredients
        )
        assertThat(merged).isNotEmpty()
    }

    /**
     * Couvre les branches de [Ocr4Merger.mergeInstructions] :
     * liste vide, lignes blanches, abréviation avec point (`c.`), point parasite après article ou verbe transitif,
     * conjonctions en fin/début de ligne (`et`, `ou`, `,`), marqueur d'étape explicite (`•`, `1.`),
     * parenthèse non fermée et césures avec trait d'union (impératif `-ez` + clitique, mot composé/préfixe,
     * césure intra-mot, parenthèse ouverte et tiret suivi de chiffre).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMergeInstructions_AbbreviationsParasiteDotsHyphensAndStepMarkers() {
        assertThat(Ocr4Merger.mergeInstructions(emptyList())).isEmpty()

        val raw = listOf(
            "   ",
            "Ajoutez 2 c.",
            "À soupe d'huile.",
            "Versez dans le.",
            "Saladier avec soin.",
            "Mélangez.",
            "les œufs et la farine.",
            "Faites cuire et.",
            "Servez bien chaud !",
            "Salez,.",
            "Poivrez aussitôt.",
            "Salez,",
            "ou poivrez selon goût ?",
            "Coupez en mor-",
            "ceaux réguliers.",
            "Mélangez-",
            "les délicatement.",
            "Cuire-",
            "le doucement.",
            "Ajoutez un demi-",
            "verre d'eau.",
            "Rangez au garde-",
            "manger frais.",
            "Faites cuire (15-",
            "20 minutes) au four.",
            "Faites cuire (et-",
            "remuez bien).",
            "et-",
            "puis servez.",
            "Préchauffez le four -",
            "180°C pendant 10 min.",
            "• Dressez sur assiette.",
            "1. Servez aussitôt.",
            "Et décorez de persil."
        )
        val merged = Ocr4Merger.mergeInstructions(raw)
        assertThat(merged).isNotEmpty()
        assertThat(merged.any { it.contains("morceaux", ignoreCase = true) }).isTrue()
        assertThat(merged.any { it.contains("Mélangez-les", ignoreCase = true) }).isTrue()
        assertThat(merged.any { it.contains("demi-verre", ignoreCase = true) }).isTrue()
    }

    /**
     * Couvre les branches de [Ocr4Merger.isHanging] et [Ocr4Merger.startsWithConnector]
     * avec et sans listes personnalisées (`customConnectors`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testIsHangingAndStartsWithConnector_DefaultAndCustomConnectors() {
        // isHanging : vide, article seul, parenthèse ouverte, tiret terminal, quantité/unité seule,
        // connecteur custom (avec apostrophe et exact), mot nombre final, nom suspendu exact, complet
        assertThat(Ocr4Merger.isHanging("")).isFalse()
        assertThat(Ocr4Merger.isHanging("du")).isTrue()
        assertThat(Ocr4Merger.isHanging("1 citron (jus")).isTrue()
        assertThat(Ocr4Merger.isHanging("sel -")).isTrue()
        assertThat(Ocr4Merger.isHanging("200 g de")).isTrue()
        assertThat(Ocr4Merger.isHanging("200 g de farine")).isFalse()
        assertThat(Ocr4Merger.isHanging("sel avec", listOf("avec"))).isTrue()
        assertThat(Ocr4Merger.isHanging("huile d'", listOf("d'"))).isTrue()
        assertThat(Ocr4Merger.isHanging("d'", listOf("d'"))).isTrue()
        assertThat(Ocr4Merger.isHanging("de", listOf("de"))).isTrue()
        assertThat(Ocr4Merger.isHanging("sans", listOf("sans"))).isTrue()
        assertThat(Ocr4Merger.isHanging("1/2")).isTrue()
        assertThat(Ocr4Merger.isHanging("200 g")).isTrue()
        assertThat(Ocr4Merger.isHanging("2 c. à soupe")).isTrue()
        assertThat(Ocr4Merger.isHanging("ajouter 1/2")).isTrue()
        assertThat(Ocr4Merger.isHanging("ajouter deux")).isTrue()
        assertThat(Ocr4Merger.isHanging("seize")).isFalse()
        assertThat(Ocr4Merger.isHanging("filet")).isTrue()

        // startsWithConnector : vide, connecteur custom, connecteur par défaut, apostrophe, exact, mot normal
        assertThat(Ocr4Merger.startsWithConnector("")).isFalse()
        assertThat(Ocr4Merger.startsWithConnector("d'olive")).isTrue()
        assertThat(Ocr4Merger.startsWithConnector("de tomates")).isTrue()
        assertThat(Ocr4Merger.startsWithConnector("de")).isTrue()
        assertThat(Ocr4Merger.startsWithConnector("sans gluten", listOf("sans"))).isTrue()
        assertThat(Ocr4Merger.startsWithConnector("d'ail", listOf("d'"))).isTrue()
        assertThat(Ocr4Merger.startsWithConnector("tomates cerises")).isFalse()
    }

    /**
     * Couvre les branches restantes de `allowMerge`, de normalisation de majuscule sur connecteur
     * et du flux uniquement blanc dans [Ocr4Merger.mergeIngredients].
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMergeIngredients_AllowMergeRemainingBranchesAndBlankOnly() {
        // 1. Lignes uniquement blanches -> current reste vide en fin de boucle
        assertThat(Ocr4Merger.mergeIngredients(listOf("   ", "\t"), emptyList(), emptyList())).isEmpty()

        // 2. isNextCommonIngredient = true + nextStartsWithPreposition = true (sans prevIsHanging)
        val mergedPrep = Ocr4Merger.mergeIngredients(
            rawIngredients = listOf("Tomates", "D'olive"),
            preparationModifiers = emptyList(),
            commonIngredients = listOf("d'olive"),
            mandatoryComplements = emptyList(),
            customConnectors = listOf("d'"),
        )
        assertThat(mergedPrep.any { it.contains("d'olive") }).isTrue()

        // 3. isNextCommonIngredient = true + nextIsComplement = true (sans prevIsHanging ni préposition)
        val mergedComp = Ocr4Merger.mergeIngredients(
            rawIngredients = listOf("Basilic", "frais"),
            preparationModifiers = emptyList(),
            commonIngredients = listOf("frais"),
            mandatoryComplements = listOf("frais"),
            customConnectors = listOf("xyz"),
        )
        assertThat(mergedComp).containsExactly("Basilic frais")

        // 4. isNextCommonIngredient = true sans aucun déclencheur de fusion -> reste séparé
        val unmergedCommon = Ocr4Merger.mergeIngredients(
            rawIngredients = listOf("Basilic", "carotte"),
            preparationModifiers = emptyList(),
            commonIngredients = listOf("carotte"),
            mandatoryComplements = emptyList(),
            customConnectors = listOf("xyz"),
        )
        assertThat(unmergedCommon).hasSize(2)

        // 5. isNewStart = true + hasUnclosedParen = true (ne court-circuite plus hasUnclosedParen)
        val mergedUnclosed = Ocr4Merger.mergeIngredients(
            rawIngredients = listOf("1 citron (ou", "2 citrons verts)"),
            preparationModifiers = emptyList(),
            commonIngredients = emptyList(),
        )
        assertThat(mergedUnclosed).hasSize(1)

        // 6. prevEndsWithRangeConnector = true atteint en fin de allowMerge (prevIsHanging = false via customConnectors)
        val mergedRange = Ocr4Merger.mergeIngredients(
            rawIngredients = listOf("2 ou", "3 tomates"),
            preparationModifiers = emptyList(),
            commonIngredients = emptyList(),
            mandatoryComplements = emptyList(),
            customConnectors = listOf("xyz"),
        )
        assertThat(mergedRange).containsExactly("2 ou 3 tomates")
    }

    /**
     * Couvre les branches de césure dans [Ocr4Merger.mergeIngredients] lorsque le tiret seul est suivi
     * d'une ligne ou lorsque [Ocr1Corrector.normalize] supprime le suffixe `+-` avant la fusion.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMergeIngredients_HyphenNormalizedAwayAndSingleDash() {
        // 1. Tiret seul suivi d'un mot -> charBeforeDash == null
        val singleDash = Ocr4Merger.mergeIngredients(
            rawIngredients = listOf("-", "tomate"),
            preparationModifiers = emptyList(),
            commonIngredients = emptyList(),
        )
        assertThat(singleDash).isNotEmpty()

        // 2. Suffixe "+-" supprimé par Ocr1Corrector.normalize -> prevWasHyphenated = true mais currentClean ne finit plus par "-"
        val prefixWithoutDash = Ocr4Merger.mergeIngredients(
            rawIngredients = listOf("1 demix+-", "citron"),
            preparationModifiers = emptyList(),
            commonIngredients = emptyList(),
        )
        assertThat(prefixWithoutDash).containsExactly("1 demix-citron")

        val splitWordWithoutDash = Ocr4Merger.mergeIngredients(
            rawIngredients = listOf("courx+-", "gettes"),
            preparationModifiers = emptyList(),
            commonIngredients = emptyList(),
        )
        assertThat(splitWordWithoutDash).containsExactly("courxgettes")

        val parenWithoutDash = Ocr4Merger.mergeIngredients(
            rawIngredients = listOf("1 citron (123+-", "zeste)"),
            preparationModifiers = emptyList(),
            commonIngredients = emptyList(),
        )
        assertThat(parenWithoutDash).containsExactly("1 citron (123 zeste)")

        val fallbackWithoutDash = Ocr4Merger.mergeIngredients(
            rawIngredients = listOf("123+-", "tomates"),
            preparationModifiers = emptyList(),
            commonIngredients = emptyList(),
        )
        assertThat(fallbackWithoutDash).containsExactly("123 tomates")
    }

    /**
     * Couvre les branches restantes de [Ocr4Merger.mergeInstructions] : flux uniquement blanc,
     * conjonctions/articles sans point, déclencheurs révélés après normalisation OCR (`t 1.`, `ģ`),
     * tiret seul, chiffre après césure lettre et césures avec suffixe `+-` normalisé.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testMergeInstructions_NormalizedTriggersHyphenFallbacksAndBlankOnly() {
        // 1. Lignes uniquement blanches -> currentBlock vide en fin de boucle
        assertThat(Ocr4Merger.mergeInstructions(listOf("   ", "\t"))).isEmpty()

        // 2. Conjonction sans point, article sans point, abréviation suivie d'une minuscule
        val conjAndArticle = Ocr4Merger.mergeInstructions(
            listOf(
                "Faites cuire et",
                "Servez chaud.",
                "Versez dans le",
                "saladier.",
                "Ajoutez 2 c.",
                "à soupe d'huile.",
            )
        )
        assertThat(conjAndArticle.any { it.contains("Faites cuire et Servez chaud.") }).isTrue()
        assertThat(conjAndArticle.any { it.contains("Versez dans le saladier.") }).isTrue()
        assertThat(conjAndArticle.any { it.contains("2 c. à soupe d'huile.") }).isTrue()

        // 3. Déclencheurs révélés uniquement sur normalizedLine (préfixes OCR "t " et "ģ ")
        val normalizedTriggers = Ocr4Merger.mergeInstructions(
            listOf(
                "Faites chauffer le plat",
                "t 1. Versez le lait.",
                "Faites chauffer le plat",
                "ģ et servez.",
                "Faites chauffer le plat",
                "ģ Versez le lait.",
            )
        )
        assertThat(normalizedTriggers).isNotEmpty()

        // 4. Tiret seul + césure lettre suivie d'un chiffre
        val dashAndDigit = Ocr4Merger.mergeInstructions(
            listOf(
                "-",
                "ajoutez du sel.",
                "Cuire pendant-",
                "15 minutes.",
            )
        )
        assertThat(dashAndDigit.any { it.contains("Cuire pendant 15 minutes.") }).isTrue()

        // 5. Suffixe "+-" supprimé par Ocr1Corrector.normalize sur les 5 branches de césure
        assertThat(Ocr4Merger.mergeInstructions(listOf("Mélangezx+-", "les bien.")))
            .containsExactly("Mélangezx-les bien.")
        assertThat(Ocr4Merger.mergeInstructions(listOf("Ajoutez un demix+-", "verre d'eau.")))
            .containsExactly("Ajoutez un demix-verre d'eau.")
        assertThat(Ocr4Merger.mergeInstructions(listOf("Faites cuire (15+-", "20 min).")))
            .containsExactly("Faites cuire (15 20 min).")
        assertThat(Ocr4Merger.mergeInstructions(listOf("Coupez en morx+-", "ceaux fins.")))
            .containsExactly("Coupez en morxceaux fins.")
        assertThat(Ocr4Merger.mergeInstructions(listOf("Préchauffez 180+-", "200 degrés.")))
            .containsExactly("Préchauffez 180 200 degrés.")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testRemainingAllowMergeInstructionAndIsHangingBranches() {
        // 1. allowMerge (L80) : prevEndsWithRangeConnector (' a') sans prevIsHanging +
        //    isNextCommonIngredient avec nextStartsWithPreposition / nextIsComplement
        val mergedRangeA = Ocr4Merger.mergeIngredients(
            rawIngredients = listOf("100 g a", "200 g de farine"),
            preparationModifiers = emptyList(),
            commonIngredients = emptyList()
        )
        assertThat(mergedRangeA.any { it.contains("100 g a 200 g") }).isTrue()

        val mergedCommonPrep = Ocr4Merger.mergeIngredients(
            rawIngredients = listOf("beurre", "de sel"),
            preparationModifiers = emptyList(),
            commonIngredients = listOf("de sel")
        )
        assertThat(mergedCommonPrep).containsExactly("beurre de sel")

        val mergedCommonComplement = Ocr4Merger.mergeIngredients(
            rawIngredients = listOf("caramel", "guérande"),
            preparationModifiers = emptyList(),
            commonIngredients = listOf("guérande"),
            mandatoryComplements = listOf("guérande")
        )
        assertThat(mergedCommonComplement).containsExactly("caramel", "guérande").inOrder()

        // 2. mergeInstructions (L194, L199, L249) : virgule, article avec/sans point,
        //    conjonction avec point, verbe transitif avec point, abréviation et isNewStep sur normalizedLine
        val mergedInst = Ocr4Merger.mergeInstructions(
            listOf(
                "Faites cuire,",
                "puis servez.",
                "Versez dans le.",
                "Saladier.",
                "Faites cuire et.",
                "Servez chaud.",
                "Ajoutez,.",
                "Le sel.",
                "Ajoutez.",
                "le sel.",
                "Faites chauffer le plat",
                "10 € Coupez les tomates."
            )
        )
        assertThat(mergedInst.any { it.contains("Faites cuire puis servez.") }).isTrue()
        assertThat(mergedInst.any { it.contains("Versez dans le saladier.") }).isTrue()
        assertThat(mergedInst).contains("Coupez les tomates.")

        // 3. isHanging (L309) : connecteur avec apostrophe ('d\'') match/non-match et égalité exacte (lower == it)
        assertThat(Ocr4Merger.isHanging("jus d'", customConnectors = listOf("d'"))).isTrue()
        assertThat(Ocr4Merger.isHanging("jus-d'", customConnectors = listOf("d'"))).isTrue()
        assertThat(Ocr4Merger.isHanging("jus de", customConnectors = listOf("d'"))).isFalse()
        assertThat(Ocr4Merger.isHanging("avec", customConnectors = listOf("avec"))).isTrue()
        assertThat(Ocr4Merger.isHanging("myconn", customConnectors = listOf("myconn"))).isTrue()
    }
}
