package com.chefinventory.app.utils

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests TDD de parité fonctionnelle, de cache et de performance pour [IngredientParser.CoreSpanDictionaryIndex]
 * et [OcrIngredientSpannableFormatter.formatIngredientHyperlinks] sur la taxonomie complète (~15 000 noms).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IngredientParserCoreSpanPerformanceTest {

    @After
    fun tearDown() {
        IngredientParser.clearCoreSpanIndexCache()
    }

    private fun loadFullTaxonomyNames(context: Context): List<String> {
        val json = context.assets.open("off_french_taxonomy.json").bufferedReader().use { it.readText() }
        val items = OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(json)
        val names = LinkedHashSet<String>()
        for (item in items) {
            item.cleanName.trim().takeIf { it.length >= 3 }?.let { names.add(it) }
            item.synonyms?.split(",")?.forEach { syn ->
                val clean = syn.trim()
                if (clean.length >= 3 && !clean.contains(":")) names.add(clean)
            }
        }
        return names.sortedByDescending { it.length }
    }

    @Test
    fun `formatIngredientHyperlinks sur Lasagnes faciles et 15 ingredients avec 15000 mots s execute en moins de 150 ms`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vocab = OcrVocabularyLoader.loadFromContext(context)
        val fullTaxonomy = loadFullTaxonomyNames(context)
        assertWithMessage("La taxonomie complète doit contenir au moins 10 000 entrées")
            .that(fullTaxonomy.size)
            .isGreaterThan(10_000)

        val lasagnesFacilesText = """
            oignon (Un)
            500 g de bœuf haché
            boule de mozzarella (Une)
            Environ 600 g de coulis de tomates
            Environ 12 plaques de lasagnes sèches
            sel, du poivre et un morceau de sucre (Du)
        """.trimIndent()

        // 1er appel : construit et met en cache l'index inversé
        val clickedWords = mutableListOf<String>()
        val spannable = OcrIngredientSpannableFormatter.formatIngredientHyperlinks(
            context = context,
            fullText = lasagnesFacilesText,
            vocabulary = vocab,
            offTaxonomyList = fullTaxonomy,
            onIngredientClick = { clickedWords.add(it) }
        )

        val spans = spannable.getSpans(0, spannable.length, android.text.style.ClickableSpan::class.java)
        val linkedWords = spans.map { span ->
            spannable.substring(spannable.getSpanStart(span), spannable.getSpanEnd(span)).lowercase()
        }
        assertWithMessage("Les ingrédients clés de Lasagnes faciles doivent rester cliquables")
            .that(linkedWords)
            .containsAtLeast("oignon", "mozzarella", "coulis de tomates", "lasagnes")

        // 2e appel (index chaud en RAM) sur une recette complète de 15 ingrédients -> doit être quasi instantané (< 150 ms)
        val bigRecipeText = """
            $lasagnesFacilesText
            2 cuillères à soupe d'huile d'olive
            200 g de parmesan râpé
            2 gousses d'ail hachées
            100 g de beurre doux
            500 ml de lait demi-écrémé
            50 g de farine de blé
            1 verre de vin blanc sec
            1 pincée de noix de muscade
            200 g de champignons de Paris
        """.trimIndent()

        val startNanos = System.nanoTime()
        val bigSpannable = OcrIngredientSpannableFormatter.formatIngredientHyperlinks(
            context = context,
            fullText = bigRecipeText,
            vocabulary = vocab,
            offTaxonomyList = fullTaxonomy
        )
        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L

        assertWithMessage("Des liens cliquables doivent être générés sur la grande recette")
            .that(bigSpannable.getSpans(0, bigSpannable.length, android.text.style.ClickableSpan::class.java).size)
            .isGreaterThan(10)
        assertWithMessage("Le formatage d'une recette de 15 ingrédients avec 15 000 mots doit prendre < 150 ms (mesuré: ${elapsedMs} ms)")
            .that(elapsedMs)
            .isLessThan(150L)
    }

    @Test
    fun `getOrBuildCoreSpanIndex met en cache et se renouvelle quand le vocabulaire ou la taxonomie change`() {
        IngredientParser.clearCoreSpanIndexCache()
        val vocabA = OcrVocabulary(
            commonIngredientsNoQty = listOf("lasagnes", "huile d'olive", "   ", "ab"),
            mandatoryComplementIngredients = listOf("huile", "vinaigre"),
            alcoholicBaseWords = listOf("vin", "porto")
        )
        val vocabB = vocabA.copy(commonIngredientsNoQty = listOf("tomate"))
        val taxoA = listOf("mozzarella", "coulis de tomates")
        val taxoB = listOf("parmesan")

        val idx1 = IngredientParser.getOrBuildCoreSpanIndex(vocabA, taxoA)
        val idx2 = IngredientParser.getOrBuildCoreSpanIndex(vocabA, taxoA)
        assertWithMessage("Même vocabulaire et même liste taxonomie -> doit réutiliser le cache RAM")
            .that(idx2)
            .isSameInstanceAs(idx1)

        val idxDiffTaxo = IngredientParser.getOrBuildCoreSpanIndex(vocabA, taxoB)
        assertWithMessage("Une nouvelle liste taxonomie doit reconstruire l'index")
            .that(idxDiffTaxo)
            .isNotSameInstanceAs(idx1)

        val idxDiffVocab = IngredientParser.getOrBuildCoreSpanIndex(vocabB, taxoB)
        assertWithMessage("Un nouveau vocabulaire doit reconstruire l'index")
            .that(idxDiffVocab)
            .isNotSameInstanceAs(idxDiffTaxo)

        // Vérifie l'indexation des racines de 1er mot, le paramètre par défaut et la garde ligne vide
        assertThat(idx1.entriesByFirstToken.keys).containsAtLeast("lasagne", "huile", "mozzarella", "couli")
        assertThat(IngredientParser.getOrBuildCoreSpanIndex(vocabA).entriesByFirstToken).isNotEmpty()
        assertThat(IngredientParser.findCoreIngredientSpansWithIndex("   ", idx1)).isEmpty()
    }
}
