package com.chefinventory.app.utils

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite de tests unitaires TDD d'isolation vérifiant que '1 c. à café de curry' ne crée un lien que sur 'curry' (0 lien sur 'café'),
 * tandis que '100 g de café' crée bien un lien sur 'café'.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OcrCafeUnitNoLinkTest {

    private lateinit var context: Context
    private lateinit var vocabulary: OcrVocabulary

    @Before
    fun setUp() {
        OcrVocabularyLoader.clearCache()
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(com.chefinventory.app.R.style.Theme_ChefInventory)
        vocabulary = OcrVocabularyLoader.loadFromProjectResources()
    }

    @After
    fun tearDown() {
        OcrVocabularyLoader.clearCache()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFormatIngredientHyperlinks_CafeInUnitContext_DoesNotCreateLinkOnCafe() {
        val lineTeaspoon = "1 c. à café de curry"
        val offTaxonomy = listOf("café", "curry")
        val clickedWordsTeaspoon = mutableListOf<String>()

        val  spannableTeaspoon = OcrIngredientSpannableFormatter.formatIngredientHyperlinks(
            context = context,
            fullText = lineTeaspoon,
            vocabulary = vocabulary,
            offTaxonomyList = offTaxonomy,
            onIngredientClick = { clickedWordsTeaspoon.add(it) }
        )

        val spansTeaspoon =  spannableTeaspoon.getSpans(0,  spannableTeaspoon.length, android.text.style.ClickableSpan::class.java)

        assertWithMessage("Sur la ligne '1 c. à café de curry', il ne doit y avoir qu'UN SEUL lien cliquable (sur 'curry') et 0 lien sur 'café'")
            .that(spansTeaspoon.size)
            .isEqualTo(1)

        spansTeaspoon[0].onClick(android.view.View(context))

        assertWithMessage("Le seul lien cliquable doit être 'curry'")
            .that(clickedWordsTeaspoon.last())
            .isEqualTo("curry")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFormatIngredientHyperlinks_CafeAsMainIngredient_CreatesLinkOnCafe() {
        val lineCoffee = "100 g de café"
        val offTaxonomy = listOf("café", "curry")
        val clickedWordsCoffee = mutableListOf<String>()

        val  spannableCoffee = OcrIngredientSpannableFormatter.formatIngredientHyperlinks(
            context = context,
            fullText = lineCoffee,
            vocabulary = vocabulary,
            offTaxonomyList = offTaxonomy,
            onIngredientClick = { clickedWordsCoffee.add(it) }
        )

        val spansCoffee =  spannableCoffee.getSpans(0,  spannableCoffee.length, android.text.style.ClickableSpan::class.java)

        assertWithMessage("Sur la ligne '100 g de café', 'café' est l'ingrédient principal et doit recevoir un lien cliquable")
            .that(spansCoffee.size)
            .isEqualTo(1)

        spansCoffee[0].onClick(android.view.View(context))

        assertWithMessage("Le lien cliquable doit capturer 'café'")
            .that(clickedWordsCoffee.last())
            .isEqualTo("café")
    }

    /**
     * Vérifie que `"1 cuillerée à café de cannelle en poudre"` et `"1 cuiller à café de cannelle en poudre"`
     * ne créent aucun lien cliquable sur `"café"` (même lorsque `"cafés"` figure dans la taxonomie OFF)
     * et pointent uniquement vers `"cannelle en poudre"`.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFormatIngredientHyperlinks_CuillereeAndCuillerACafe_NeverLinkCafeEvenWithPluralSynonym() {
        val offTaxonomy = listOf("café", "cafés", "cannelle", "cannelle en poudre")

        val lineCuilleree = "1 cuillerée à café de cannelle en poudre"
        val clickedCuilleree = mutableListOf<String>()
        val spannableCuilleree = OcrIngredientSpannableFormatter.formatIngredientHyperlinks(
            context = context,
            fullText = lineCuilleree,
            vocabulary = vocabulary,
            offTaxonomyList = offTaxonomy,
            onIngredientClick = { clickedCuilleree.add(it) }
        )
        val spansCuilleree = spannableCuilleree.getSpans(
            0,
            spannableCuilleree.length,
            android.text.style.ClickableSpan::class.java
        )
        assertWithMessage("Un seul lien cliquable attendu sur '$lineCuilleree' (0 lien sur 'café')")
            .that(spansCuilleree.size)
            .isEqualTo(1)
        spansCuilleree[0].onClick(android.view.View(context))
        assertWithMessage("Le lien cliquable doit être 'cannelle en poudre'")
            .that(clickedCuilleree.last())
            .isEqualTo("cannelle en poudre")

        val lineCuiller = "1 cuiller à café de cannelle en poudre"
        val clickedCuiller = mutableListOf<String>()
        val spannableCuiller = OcrIngredientSpannableFormatter.formatIngredientHyperlinks(
            context = context,
            fullText = lineCuiller,
            vocabulary = vocabulary,
            offTaxonomyList = offTaxonomy,
            onIngredientClick = { clickedCuiller.add(it) }
        )
        val spansCuiller = spannableCuiller.getSpans(
            0,
            spannableCuiller.length,
            android.text.style.ClickableSpan::class.java
        )
        assertWithMessage("Un seul lien cliquable attendu sur '$lineCuiller' (0 lien sur 'café')")
            .that(spansCuiller.size)
            .isEqualTo(1)
        spansCuiller[0].onClick(android.view.View(context))
        assertWithMessage("Le lien cliquable doit être 'cannelle en poudre'")
            .that(clickedCuiller.last())
            .isEqualTo("cannelle en poudre")
    }

    /**
     * Vérifie que `"15 cl café très fort"` (Tiramisu) crée un unique lien sur `"café"` (et non sur `"très"`/`"fort"`),
     * tandis qu'une unité composée en milieu de ligne (`"sucre (1 cuillère à café)"`, `"huile (2 cuillères à soupe)"`)
     * ne crée jamais de faux lien sur `"café"` ni `"soupe"`.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testFormatIngredientHyperlinks_CafeWithQualifiersAndMidLineUnits() {
        val offTaxonomy = listOf("café", "soupe", "sucre", "miel", "huile", "sel", "poivre", "estragon")

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocabulary, offTaxonomy)
                .map { line.substring(it.first, it.last).trim() }

        assertWithMessage("'15 cl café très fort' doit souligner uniquement 'café'")
            .that(spansOf("15 cl café très fort"))
            .containsExactly("café")
        assertWithMessage("'1 tasse de café' doit souligner uniquement 'café'")
            .that(spansOf("1 tasse de café"))
            .containsExactly("café")
        assertWithMessage("'200 ml de soupe' doit souligner uniquement 'soupe'")
            .that(spansOf("200 ml de soupe"))
            .containsExactly("soupe")
        assertWithMessage("Une unité 'cuillère à café' en milieu de ligne ne doit jamais créer de lien sur 'café'")
            .that(spansOf("1 cuillère à café de sucre ou 1 cuillère à café de miel"))
            .containsExactly("sucre", "miel")
            .inOrder()
        assertWithMessage("Une unité 'cuillères à soupe' en milieu de ligne ne doit jamais créer de lien sur 'soupe'")
            .that(spansOf("huile (2 cuillères à soupe)"))
            .containsExactly("huile")
        assertWithMessage("'1 cuil. à café d'estragon' ne doit jamais créer de lien sur 'café'")
            .that(spansOf("1 cuil. à café d'estragon"))
            .containsExactly("estragon")
        assertWithMessage("'100 ml /3 cuillère à soupe d'eau' ne doit jamais créer de lien sur 'soupe' en fallback")
            .that(
                IngredientParser.findCoreIngredientSpans(
                    "100 ml /3 cuillère à soupe d'eau",
                    vocabulary,
                    listOf("eau", "soupe de légumes")
                ).map { "100 ml /3 cuillère à soupe d'eau".substring(it.first, it.last).trim() }
            )
            .containsExactly("eau")
    }
}
