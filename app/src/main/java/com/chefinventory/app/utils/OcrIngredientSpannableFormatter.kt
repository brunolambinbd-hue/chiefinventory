package com.chefinventory.app.utils

import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import androidx.annotation.ColorRes
import androidx.core.content.ContextCompat
import com.chefinventory.app.R
import com.chefinventory.app.ui.actvity.EditIngredientActivity
import com.chefinventory.app.ui.dialog.RecipeIngredientMatchPickerDialog

/**
 * Assistant de l'IHM ("Vieille École") responsable du formatage hypertexte des lignes d'ingrédients.
 *
 * Responsabilités :
 * - Localiser le mot noyau d'ingrédient sur chaque ligne du champ texte.
 * - Transformer le texte en [SpannableStringBuilder] avec des [ClickableSpan] soulignés,
 *   éventuellement colorés selon le statut réel du garde-manger (Option A : Jardin, En stock,
 *   Ponctuel/Hors-saison à 0, Manquant/Rupture).
 * - Intercepter le clic utilisateur pour naviguer vers [EditIngredientActivity].
 */
object OcrIngredientSpannableFormatter {

    /**
     * Retourne la ressource couleur Light/Dark correspondant à un [IngredientStockVisualState] :
     * - [IngredientStockVisualState.AVAILABLE] → vert (`stock_garden_text`) ;
     * - [IngredientStockVisualState.TO_BUY] → ambre / orange chaud (`stock_low_text`).
     */
    @ColorRes
    internal fun resolveColorRes(state: IngredientStockVisualState): Int {
        return when (state) {
            IngredientStockVisualState.AVAILABLE -> R.color.stock_garden_text
            IngredientStockVisualState.TO_BUY -> R.color.stock_low_text
        }
    }

    /**
     * Construit la légende compacte colorée des 2 états visuels de stock (`● Disponible   ● À acheter`)
     * pour affichage au-dessus du champ d'ingrédients de [com.chefinventory.app.ui.actvity.EditRecipeActivity].
     *
     * @param context Contexte Android pour résoudre les chaînes localisées et couleurs Light/Dark.
     * @return [SpannableStringBuilder] coloré prêt à être affecté à un `TextView`.
     */
    fun buildStockLegend(context: Context): SpannableStringBuilder {
        val entries = listOf(
            R.string.recipe_stock_legend_available to IngredientStockVisualState.AVAILABLE,
            R.string.recipe_stock_legend_to_buy to IngredientStockVisualState.TO_BUY
        )
        val builder = SpannableStringBuilder()
        entries.forEachIndexed { index, (labelRes, state) ->
            if (index > 0) {
                builder.append("   ")
            }
            val start = builder.length
            val label = context.getString(labelRes)
            builder.append(label)
            val color = ContextCompat.getColor(context, resolveColorRes(state))
            builder.setSpan(
                ForegroundColorSpan(color),
                start,
                builder.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return builder
    }

    /**
     * Formate un texte multi-lignes d'ingrédients en y insérant des liens hypertextes interactifs sur les mots d'ingrédients noyaux.
     *
     * @param context Le contexte Android permettant de démarrer l'Activity et résoudre les couleurs.
     * @param fullText Le texte complet multi-lignes des ingrédients.
     * @param vocabulary Le vocabulaire métier OCR.
     * @param offTaxonomyList La liste des noms d'aliments français Open Food Facts (Room DB).
     * @param onIngredientClick Callback facultatif lors du clic (pour les tests unitaires TDD).
     * @param stockResolver Résolveur optionnel reliant chaque ingrédient au garde-manger pour la coloration Option A.
     * @param onIngredientMatchClick Callback facultatif recevant le mot cliqué, son [IngredientStockMatch] résolu et la ligne complète.
     * @return Le [SpannableStringBuilder] enrichi de liens hypertextes cliquables.
     */
    fun formatIngredientHyperlinks(
        context: Context,
        fullText: String,
        vocabulary: OcrVocabulary,
        offTaxonomyList: List<String> = emptyList(),
        onIngredientClick: ((ingredientName: String) -> Unit)? = null,
        stockResolver: RecipeIngredientStockResolver? = null,
        onIngredientMatchClick: ((ingredientName: String, match: IngredientStockMatch, rawLine: String) -> Unit)? = null
    ): SpannableStringBuilder {
        val builder = SpannableStringBuilder(fullText)
        if (fullText.isBlank()) return builder

        val lines = fullText.split("\n")
        val coreSpanIndex = IngredientParser.getOrBuildCoreSpanIndex(vocabulary, offTaxonomyList)
        var currentOffset = 0
        val createdSpanWords = mutableListOf<String>()

        for (line in lines) {
            if (line.isNotBlank()) {
                if (IngredientParser.isIngredientSubHeader(line, vocabulary)) {
                    builder.setSpan(
                        StyleSpan(Typeface.BOLD),
                        currentOffset,
                        currentOffset + line.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                } else {
                    val spanRanges = IngredientParser.findCoreIngredientSpansWithIndex(line, coreSpanIndex)
                    spanRanges.forEach { spanRange ->
                        val targetWord = line.substring(spanRange.first, spanRange.last).trim()
                        createdSpanWords.add(targetWord)
                        val stockMatch = stockResolver?.resolve(targetWord)
                        val spanColorRes = if (stockMatch != null) {
                            resolveColorRes(stockMatch.visualState)
                        } else {
                            R.color.colorPrimary
                        }
                        android.util.Log.d("OcrSpannableFormatter", "🔗 [LIEN CLIQUABLE CRÉÉ] Sur la ligne '$line' -> Mot cliquable: '$targetWord' [${spanRange.first}..${spanRange.last}]")

                        val startInBuilder = currentOffset + spanRange.first
                        val endInBuilder = currentOffset + spanRange.last

                        val clickableSpan = object : ClickableSpan() {
                            override fun onClick(widget: View) {
                                if (onIngredientMatchClick != null && stockMatch != null) {
                                    onIngredientMatchClick.invoke(targetWord, stockMatch, line)
                                } else if (onIngredientClick != null) {
                                    onIngredientClick.invoke(targetWord)
                                } else if (stockMatch != null) {
                                    RecipeIngredientMatchPickerDialog.handleIngredientClick(
                                        context = context,
                                        targetWord = targetWord,
                                        match = stockMatch,
                                        suggestedNameForNew = stockResolver.buildSuggestedName(targetWord, null)
                                    )
                                } else {
                                    openEditIngredientActivity(context, targetWord)
                                }
                            }

                            override fun updateDrawState(ds: TextPaint) {
                                super.updateDrawState(ds)
                                ds.isUnderlineText = true
                                ds.color = ContextCompat.getColor(context, spanColorRes)
                            }
                        }

                        builder.setSpan(
                            clickableSpan,
                            startInBuilder,
                            endInBuilder,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                        )
                    }
                }
            }
            currentOffset += line.length + 1 // +1 pour le saut de ligne \n
        }

        android.util.Log.d("OcrSpannableFormatter", "📌 [BILAN INGRÉDIENTS CLIQUABLES] ${createdSpanWords.size} liens créés au total : $createdSpanWords")
        return builder
    }

    /**
     * Ouvre [EditIngredientActivity] en transmettant le nom d'ingrédient pré-rempli.
     */
    internal fun openEditIngredientActivity(context: Context, ingredientName: String) {
        val intent = Intent(context, EditIngredientActivity::class.java).apply {
            putExtra(EditIngredientActivity.EXTRA_PREFILLED_NAME, ingredientName)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    }
}
