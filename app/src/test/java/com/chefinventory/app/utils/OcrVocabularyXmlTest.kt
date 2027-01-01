package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Before
import org.junit.Test

/**
 * Tests unitaires dédiés à l'intégrité du chargement et du contenu des fichiers XML de vocabulaire OCR.
 */
class OcrVocabularyXmlTest {

    private lateinit var vocabulary: OcrVocabulary

    @Before
    fun setUp() {
        OcrVocabularyLoader.clearCache()
        vocabulary = OcrVocabularyLoader.loadFromProjectResources()
    }

    @Test
    fun `loadFromProjectResources should load non-empty diacritic repairs list`() {
        assertWithMessage("La liste des réparations diacritiques chargées depuis le XML ne doit pas être vide")
            .that(vocabulary.ocrDiacriticRepairs)
            .isNotEmpty()
    }

    @Test
    fun `defaultDiacriticRepairs should convert accented characters correctly`() {
        assertWithMessage("Le diacritique corrompu 'ế' doit être corrigé en 'é'")
            .that(Ocr1Corrector.correct("ế"))
            .isEqualTo("é")

        assertWithMessage("Le diacritique corrompu 'ề' doit être corrigé en 'è'")
            .that(Ocr1Corrector.correct("ề"))
            .isEqualTo("è")

        assertWithMessage("Le diacritique corrompu 'ấ' doit être corrigé en 'â'")
            .that(Ocr1Corrector.correct("ấ"))
            .isEqualTo("â")

        assertWithMessage("Le diacritique corrompu 'ầ' doit être corrigé en 'à'")
            .that(Ocr1Corrector.correct("ầ"))
            .isEqualTo("à")

        assertWithMessage("Le diacritique corrompu 'ặ' doit être corrigé en 'a'")
            .that(Ocr1Corrector.correct("ặ"))
            .isEqualTo("a")
    }

    @Test
    fun `loadFromProjectResources should load non-empty orphan noun number and stop words`() {
        assertWithMessage("Les mots de nombres pour noms orphelins doivent être chargés depuis le XML")
            .that(vocabulary.orphanNounNumberWords)
            .isNotEmpty()

        assertWithMessage("Les mots-morts pour noms orphelins doivent être chargés depuis le XML")
            .that(vocabulary.orphanNounStopWords)
            .isNotEmpty()
    }

    @Test
    fun `loadFromProjectResources should load non-empty protected headers`() {
        assertWithMessage("Les en-têtes d'ingrédients protégés de l'Étape 1 doivent être chargés")
            .that(vocabulary.ocr1ProtectedIngredientsHeaders)
            .isNotEmpty()

        assertWithMessage("Les en-têtes d'instructions protégés de l'Étape 1 doivent être chargés")
            .that(vocabulary.ocr1ProtectedInstructionsHeaders)
            .isNotEmpty()
    }

    @Test
    fun `loadFromProjectResources should load non-empty culinary measurement units`() {
        assertWithMessage("Les unités de mesure culinaires doivent être chargées depuis le XML")
            .that(vocabulary.culinaryMeasurementUnits)
            .isNotEmpty()
    }

    @Test
    fun `loadFromProjectResources should load canonical resolver rules from res-pantry XML`() {
        assertWithMessage("canonical_prepared_head_words doit contenir les radicaux de plats préparés")
            .that(vocabulary.canonicalPreparedHeadWords)
            .containsAtLeast("soupe", "confiture", "coulis", "gateau", "huile")

        assertWithMessage("canonical_stripped_noise_tokens doit contenir les connecteurs FR/multilingues et contenants")
            .that(vocabulary.canonicalStrippedNoiseTokens)
            .containsAtLeast("de", "di", "van", "bio", "boite")

        assertWithMessage("canonical_ignored_single_extra_tokens doit contenir les mots génériques isolés")
            .that(vocabulary.canonicalIgnoredSingleExtraTokens)
            .containsAtLeast("huile", "farine", "poudre", "extra")

        assertWithMessage("canonical_broad_non_substitutable_parents doit contenir les parents OFF trop génériques")
            .that(vocabulary.canonicalBroadNonSubstitutableParents)
            .containsAtLeast("en:food", "en:pasta", "en:meat", "en:sugar", "en:vegetable-oil")
    }

    @Test
    fun `loadFromProjectResources should load recipe shopping beautifier rules from res-pantry XML`() {
        assertWithMessage("beautifier_aspirated_h_culinary_prefixes doit contenir les aliments à h aspiré")
            .that(vocabulary.beautifierAspiratedHCulinaryPrefixes)
            .containsAtLeast("haricot", "hachis", "homard", "houmous", "harissa")

        assertWithMessage("beautifier_orphan_grammatical_articles doit contenir les articles et apostrophes déséchappées")
            .that(vocabulary.beautifierOrphanGrammaticalArticles)
            .containsAtLeast("du", "de la", "de l'", "l'", "d'", "d’")

        assertWithMessage("beautifier_known_adjectives doit contenir les adjectifs de taille/forme")
            .that(vocabulary.beautifierKnownAdjectives)
            .containsAtLeast("petit", "grosse", "fin", "belles")

        assertWithMessage("beautifier_non_extractable_prefix_units doit contenir les unités à ne jamais extraire")
            .that(vocabulary.beautifierNonExtractablePrefixUnits)
            .containsAtLeast("soupe", "café", "thermostat", "th.", "c.")

        assertWithMessage("beautifier_short_metric_units_requiring_quantity doit contenir g/l courts")
            .that(vocabulary.beautifierShortMetricUnitsRequiringQuantity)
            .containsExactly("g.", "g", "l.", "l")

        assertWithMessage("non_countable_mass_or_volume_units doit contenir les unités de masse/volume")
            .that(vocabulary.nonCountableMassOrVolumeUnits)
            .containsAtLeast("g", "kg", "ml", "cl", "l", "oz", "lbs")

        assertWithMessage("contextual_food_units doit contenir noisette/noisettes/noix")
            .that(vocabulary.contextualFoodUnits)
            .containsExactly("noisette", "noisettes", "noix")

        assertWithMessage("spoon_or_cup_food_units doit contenir café/cafe/soupe")
            .that(vocabulary.spoonOrCupFoodUnits)
            .containsExactly("café", "cafe", "soupe")

        assertWithMessage("noix_compound_food_complements doit contenir les compléments figés de noix")
            .that(vocabulary.noixCompoundFoodComplements)
            .containsAtLeast("muscade", "coco", "pécan", "cajou", "saint-jacques", "veau")

        assertWithMessage("culinary_measurement_units doit contenir les variantes sans point et flacons")
            .that(vocabulary.culinaryMeasurementUnits)
            .containsAtLeast("c à soupe", "c à café", "flacons", "flacon")

        assertWithMessage("compound_ingredient_au_bases doit contenir les bases culinaires acceptant au/aux/à la")
            .that(vocabulary.compoundIngredientAuBases)
            .containsAtLeast("gelée", "sauce", "mousse", "moutarde", "crème", "glace")

        assertWithMessage("compound_non_complement_context_words doit contenir les mots de contexte/cuisson exclus")
            .that(vocabulary.compoundNonComplementContextWords)
            .containsAtLeast("cuisson", "qualité", "four", "poêle", "demi", "quelques")
    }
}
