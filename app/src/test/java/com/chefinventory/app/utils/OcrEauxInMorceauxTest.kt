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
 * Suite de tests unitaires TDD d'isolation vérifiant que 'eaux' ne crée jamais de lien à l'intérieur du mot 'morceaux'.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OcrEauxInMorceauxTest {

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
    fun testFormatIngredientHyperlinks_Morceaux_HasZeroLinkOnEauxAndOnlyLinksParmesan() {
        val fullText = "4 c. à soupe de parmesan (moulu ou en morceaux)"
        val offTaxonomy = listOf("eaux", "parmesan")
        val clickedWords = mutableListOf<String>()

        val spannable = OcrIngredientSpannableFormatter.formatIngredientHyperlinks(
            context = context,
            fullText = fullText,
            vocabulary = vocabulary,
            offTaxonomyList = offTaxonomy,
            onIngredientClick = { clickedWords.add(it) }
        )

        val spans = spannable.getSpans(0, spannable.length, android.text.style.ClickableSpan::class.java)

        val spanTexts = spans.map { spannable.substring(spannable.getSpanStart(it), spannable.getSpanEnd(it)).trim().trim(')', '(') }

        assertWithMessage("Le sub-word 'eaux' isolé ne doit JAMAIS être un lien hypertexte")
            .that(spanTexts)
            .doesNotContain("eaux")

        assertWithMessage("Le mot 'parmesan' doit être un lien hypertexte cliquable")
            .that(spanTexts)
            .contains("parmesan")
    }
}
