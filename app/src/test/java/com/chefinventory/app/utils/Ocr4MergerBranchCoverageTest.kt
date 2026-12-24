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
        assertThat(Ocr4Merger.isHanging("de", listOf("de"))).isTrue()
        assertThat(Ocr4Merger.isHanging("1/2")).isTrue()
        assertThat(Ocr4Merger.isHanging("200 g")).isTrue()
        assertThat(Ocr4Merger.isHanging("2 c. à soupe")).isTrue()
        assertThat(Ocr4Merger.isHanging("ajouter 1/2")).isTrue()
        assertThat(Ocr4Merger.isHanging("ajouter deux")).isTrue()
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
}
