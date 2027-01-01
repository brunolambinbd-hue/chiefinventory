package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.JUnit4

@RunWith(JUnit4::class)
class RecipeShoppingRegexesTest {

    @Test
    @CoveredRequirement("4.5.1.2")
    fun typographyRegexes_matchAndPreserveBoundaries() {
        // CUILLER_WORD
        val cuillerMatch = RecipeShoppingRegexes.CUILLER_WORD.find("2 cuillers à soupe")
        assertThat(cuillerMatch).isNotNull()
        assertThat(cuillerMatch!!.groupValues[1]).isEqualTo("c")
        assertThat(cuillerMatch.groupValues[2]).isEqualTo("s")
        assertThat(RecipeShoppingRegexes.CUILLER_WORD.containsMatchIn("Cuiller")).isTrue()
        assertThat(RecipeShoppingRegexes.CUILLER_WORD.containsMatchIn("cuillère")).isFalse()
        assertThat(RecipeShoppingRegexes.CUILLER_WORD.containsMatchIn("cuillerée")).isFalse()

        // CUILLERE_A_UNACCENTED
        assertThat(RecipeShoppingRegexes.CUILLERE_A_UNACCENTED.containsMatchIn("2 cuillères a soupe")).isTrue()
        assertThat(RecipeShoppingRegexes.CUILLERE_A_UNACCENTED.containsMatchIn("1 c. A café")).isTrue()
        assertThat(RecipeShoppingRegexes.CUILLERE_A_UNACCENTED.containsMatchIn("1 cuillère à soupe")).isFalse()
        assertThat(RecipeShoppingRegexes.CUILLERE_A_UNACCENTED.containsMatchIn("1 cuillère a bois")).isFalse()

        // OEUF_WORD
        assertThat(RecipeShoppingRegexes.OEUF_WORD.containsMatchIn("3 oeufs frais")).isTrue()
        assertThat(RecipeShoppingRegexes.OEUF_WORD.containsMatchIn("Oeuf dur")).isTrue()
        assertThat(RecipeShoppingRegexes.OEUF_WORD.containsMatchIn("Œufs bio")).isTrue()
        assertThat(RecipeShoppingRegexes.OEUF_WORD.containsMatchIn("boeuf")).isFalse()

        // TRAILING_ELLIPSIS
        assertThat(RecipeShoppingRegexes.TRAILING_ELLIPSIS.replace("farine...", "")).isEqualTo("farine")
        assertThat(RecipeShoppingRegexes.TRAILING_ELLIPSIS.replace("farine …", "")).isEqualTo("farine")
        assertThat(RecipeShoppingRegexes.TRAILING_ELLIPSIS.containsMatchIn("farine.")).isFalse()
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun preparationAndActionPrefixRegexes_matchExpectedClauses() {
        // TRAILING_REDUCED_TO_POWDER
        val powderMatch = RecipeShoppingRegexes.TRAILING_REDUCED_TO_POWDER.find("menthe séchée et réduite en poudre")
        assertThat(powderMatch).isNotNull()
        assertThat(powderMatch!!.groupValues[1]).isEqualTo("réduite en poudre")
        assertThat(RecipeShoppingRegexes.TRAILING_REDUCED_TO_POWDER.containsMatchIn("amandes, reduites en poudre")).isTrue()
        assertThat(RecipeShoppingRegexes.TRAILING_REDUCED_TO_POWDER.containsMatchIn("poudre d'amandes")).isFalse()

        // LEADING_ACTION_VERB_PREFIX
        val verbMatch = RecipeShoppingRegexes.LEADING_ACTION_VERB_PREFIX.find("Ajouter éventuellement un peu de sucre")
        assertThat(verbMatch).isNotNull()
        assertThat(verbMatch!!.groupValues[1]).isEqualTo("éventuellement")
        assertThat(RecipeShoppingRegexes.LEADING_ACTION_VERB_PREFIX.containsMatchIn("Prendre 240 g de farine")).isTrue()
        assertThat(RecipeShoppingRegexes.LEADING_ACTION_VERB_PREFIX.containsMatchIn("Prévoir d'autres épices")).isTrue()
        assertThat(RecipeShoppingRegexes.LEADING_ACTION_VERB_PREFIX.containsMatchIn("Ajouter sel")).isFalse()
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun compoundSplittingRegexes_matchConjunctionsAlternativesAndModifiers() {
        // LEADING_CONJUNCTION_ET
        assertThat(RecipeShoppingRegexes.LEADING_CONJUNCTION_ET.replaceFirst("Et 50 g de beurre", "")).isEqualTo("50 g de beurre")
        assertThat(RecipeShoppingRegexes.LEADING_CONJUNCTION_ET.containsMatchIn("échalote")).isFalse()

        // ALTERNATIVE_OU
        assertThat(RecipeShoppingRegexes.ALTERNATIVE_OU.containsMatchIn("beurre ou huile")).isTrue()
        assertThat(RecipeShoppingRegexes.ALTERNATIVE_OU.containsMatchIn("sel et/ou poivre")).isTrue()
        assertThat(RecipeShoppingRegexes.ALTERNATIVE_OU.containsMatchIn("poudre")).isFalse()

        // QUANTIFIED_SEGMENT_START
        assertThat(RecipeShoppingRegexes.QUANTIFIED_SEGMENT_START.containsMatchIn("200 g de farine")).isTrue()
        assertThat(RecipeShoppingRegexes.QUANTIFIED_SEGMENT_START.containsMatchIn("une pincée de sel")).isTrue()
        assertThat(RecipeShoppingRegexes.QUANTIFIED_SEGMENT_START.containsMatchIn("environ 100 ml")).isTrue()
        assertThat(RecipeShoppingRegexes.QUANTIFIED_SEGMENT_START.containsMatchIn("~50 g")).isTrue()
        assertThat(RecipeShoppingRegexes.QUANTIFIED_SEGMENT_START.containsMatchIn("tomates")).isFalse()

        // STANDALONE_QTY_OR_ARTICLE_START
        assertThat(RecipeShoppingRegexes.STANDALONE_QTY_OR_ARTICLE_START.containsMatchIn("2 oignons")).isTrue()
        assertThat(RecipeShoppingRegexes.STANDALONE_QTY_OR_ARTICLE_START.containsMatchIn("de l'huile")).isTrue()
        assertThat(RecipeShoppingRegexes.STANDALONE_QTY_OR_ARTICLE_START.containsMatchIn("du sel")).isTrue()
        assertThat(RecipeShoppingRegexes.STANDALONE_QTY_OR_ARTICLE_START.containsMatchIn("sucre")).isFalse()

        // MODIFIER_SEGMENT_PREFIX
        assertThat(RecipeShoppingRegexes.MODIFIER_SEGMENT_PREFIX.containsMatchIn("sans peau")).isTrue()
        assertThat(RecipeShoppingRegexes.MODIFIER_SEGMENT_PREFIX.containsMatchIn("d'olive")).isTrue()
        assertThat(RecipeShoppingRegexes.MODIFIER_SEGMENT_PREFIX.containsMatchIn("de préférence bio")).isTrue()
        // "de la ..." et "de l'..." doivent rester des articles partitifs autonomes, pas des modificateurs
        assertThat(RecipeShoppingRegexes.MODIFIER_SEGMENT_PREFIX.containsMatchIn("de la crème")).isFalse()
        assertThat(RecipeShoppingRegexes.MODIFIER_SEGMENT_PREFIX.containsMatchIn("de l'huile")).isFalse()

        // PREPARATION_PARTICIPLE
        assertThat(RecipeShoppingRegexes.PREPARATION_PARTICIPLE.containsMatchIn("épluchées")).isTrue()
        assertThat(RecipeShoppingRegexes.PREPARATION_PARTICIPLE.containsMatchIn("grossièrement haché")).isTrue()
        assertThat(RecipeShoppingRegexes.PREPARATION_PARTICIPLE.containsMatchIn("écaillée")).isTrue()
        assertThat(RecipeShoppingRegexes.PREPARATION_PARTICIPLE.containsMatchIn("carottes")).isFalse()

        // NON_SPLITTABLE_RANGE_OR_NOTE
        assertThat(RecipeShoppingRegexes.NON_SPLITTABLE_RANGE_OR_NOTE.containsMatchIn("entre 0,5 et 6 piments")).isTrue()
        assertThat(RecipeShoppingRegexes.NON_SPLITTABLE_RANGE_OR_NOTE.containsMatchIn("Suivant les goûts")).isTrue()
        assertThat(RecipeShoppingRegexes.NON_SPLITTABLE_RANGE_OR_NOTE.containsMatchIn("Selon la saison")).isTrue()
        assertThat(RecipeShoppingRegexes.NON_SPLITTABLE_RANGE_OR_NOTE.containsMatchIn("2 tomates, 1 oignon")).isFalse()

        // PARENTHESES_BLOCK
        assertThat(RecipeShoppingRegexes.PARENTHESES_BLOCK.replace("tomates (rouges ou jaunes) bio", " "))
            .isEqualTo("tomates   bio")
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun prepositionRegexes_matchExpectedPrefixesOnly() {
        // LEADING_PREPOSITION
        assertThat(RecipeShoppingRegexes.LEADING_PREPOSITION.replaceFirst("de la crème", "")).isEqualTo("crème")
        assertThat(RecipeShoppingRegexes.LEADING_PREPOSITION.replaceFirst("de l'eau", "")).isEqualTo("eau")
        assertThat(RecipeShoppingRegexes.LEADING_PREPOSITION.replaceFirst("d’huile", "")).isEqualTo("huile")
        assertThat(RecipeShoppingRegexes.LEADING_PREPOSITION.replaceFirst("du lait", "")).isEqualTo("lait")
        assertThat(RecipeShoppingRegexes.LEADING_PREPOSITION.containsMatchIn("la crème")).isFalse()

        // EXISTING_UNIT_PREPOSITION
        assertThat(RecipeShoppingRegexes.EXISTING_UNIT_PREPOSITION.containsMatchIn("de farine")).isTrue()
        assertThat(RecipeShoppingRegexes.EXISTING_UNIT_PREPOSITION.containsMatchIn("d'olive")).isTrue()
        assertThat(RecipeShoppingRegexes.EXISTING_UNIT_PREPOSITION.containsMatchIn("à soupe")).isTrue()
        assertThat(RecipeShoppingRegexes.EXISTING_UNIT_PREPOSITION.containsMatchIn("(facultatif)")).isTrue()
        assertThat(RecipeShoppingRegexes.EXISTING_UNIT_PREPOSITION.containsMatchIn("farine")).isFalse()
    }
}
