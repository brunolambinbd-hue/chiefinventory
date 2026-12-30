package com.chefinventory.app.ui.dialog

import android.app.Activity
import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AlertDialog
import com.chefinventory.app.R
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.model.effectiveQuantity
import com.chefinventory.app.ui.actvity.EditIngredientActivity
import com.chefinventory.app.utils.IngredientStockMatch
import com.chefinventory.app.utils.RecipeShoppingPlanner
import java.util.Locale

/**
 * Routeur de clic intelligent (Volet 2.1 + D3b + Phase 1 achats directs) pour les ingrédients cliquables
 * d'une fiche recette :
 * - ingrédient disponible ([IngredientStockMatch.InStock]) : ouvre la fiche (ou le sélecteur `D3b` si > 1 fiche) ;
 * - ingrédient « À acheter » ([IngredientStockMatch.OutOfStockExisting] / [IngredientStockMatch.Missing]) sur
 *   une recette enregistrée (`onAddToShoppingList != null`) : permet de choisir quelle variante acheter et de
 *   l'ajouter directement à la liste de courses (avec option d'ouvrir/gérer/créer les fiches) ;
 * - sans callback d'achat (recette non enregistrée) : repli direct vers [EditIngredientActivity].
 */
object RecipeIngredientMatchPickerDialog {

    /**
     * Construit l'[Intent] d'édition directe d'une fiche existante du garde-manger.
     *
     * @param context Contexte Android.
     * @param ingredientId Identifiant Room de la fiche à ouvrir.
     * @return [Intent] configuré avec [EditIngredientActivity.EXTRA_INGREDIENT_ID].
     */
    fun buildEditIngredientIntent(context: Context, ingredientId: Long): Intent {
        return Intent(context, EditIngredientActivity::class.java).apply {
            putExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, ingredientId)
        }
    }

    /**
     * Construit l'[Intent] de création pré-remplie d'une nouvelle fiche dans le garde-manger.
     *
     * @param context Contexte Android.
     * @param suggestedName Nom pré-rempli (nettoyé ou canonique français).
     * @return [Intent] configuré avec [EditIngredientActivity.EXTRA_PREFILLED_NAME].
     */
    fun buildCreateIngredientIntent(context: Context, suggestedName: String): Intent {
        return Intent(context, EditIngredientActivity::class.java).apply {
            putExtra(EditIngredientActivity.EXTRA_PREFILLED_NAME, suggestedName)
        }
    }

    /**
     * Formate une entrée du sélecteur multi-fiches (`D3b`) avec badge de politique [StockPolicy]
     * et quantité actuelle (ex. `"🌿 Basilic (Jardin • 1 pot)"`, `"🛒 Courgettes (Ponctuel • 0)"`).
     *
     * @param context Contexte Android pour résoudre les formats localisés.
     * @param ingredient Fiche candidate du garde-manger.
     * @return Libellé lisible prêt pour l'[AlertDialog].
     */
    fun formatMatchChoiceLabel(context: Context, ingredient: Ingredient): String {
        val qty = ingredient.effectiveQuantity
        val qtyFormatted = if (qty % 1.0 == 0.0) qty.toInt().toString() else qty.toString()
        val unit = ingredient.unit?.trim().orEmpty()
        val qtyDisplay = if (unit.isNotEmpty() && qty > 0.0) "$qtyFormatted $unit" else qtyFormatted

        val formatRes = when {
            ingredient.stockPolicy.equals(StockPolicy.GARDEN, ignoreCase = true) ->
                R.string.dialog_pick_ingredient_garden_format
            StockPolicy.requiresRestockPolicy(ingredient.stockPolicy) ->
                R.string.dialog_pick_ingredient_permanent_format
            else ->
                R.string.dialog_pick_ingredient_on_demand_format
        }
        return context.getString(formatRes, ingredient.name, qtyDisplay)
    }

    /**
     * Formate une variante candidate dans le dialogue « À acheter » (Phase 1) :
     * - fiche `PERMANENT` à 0 ou fiche ponctuelle/jardin déjà cochée « À acheter » : signale qu'elle est déjà en liste de courses stock ;
     * - fiche `ON_DEMAND` / `GARDEN` à 0 : affiche le nom et ses infos complémentaires (marque/contenance) si présentes.
     *
     * @param context Contexte Android.
     * @param ingredient Fiche candidate à quantité `<= 0`.
     * @return Libellé lisible pour l'[AlertDialog] d'achat.
     */
    fun formatBuyVariantLabel(context: Context, ingredient: Ingredient): String {
        if (RecipeShoppingPlanner.isAlreadyInStockShoppingList(ingredient)) {
            return context.getString(R.string.dialog_buy_ingredient_already_restock_format, ingredient.name)
        }
        val hint = ingredient.supplementalInfo?.trim().orEmpty()
        return if (hint.isNotEmpty()) {
            context.getString(R.string.dialog_buy_ingredient_variant_hint_format, ingredient.name, hint)
        } else {
            context.getString(R.string.dialog_buy_ingredient_variant_format, ingredient.name)
        }
    }

    /**
     * Traite le clic sur un ingrédient de recette selon son [IngredientStockMatch] résolu.
     *
     * @param context Contexte Android (préférer l'`Activity` hôte pour l'affichage de dialogue).
     * @param targetWord Mot cliqué dans le texte de la recette.
     * @param match Résultat de correspondance garde-manger résolu.
     * @param suggestedNameForNew Nom suggéré pour créer une nouvelle fiche ou ajouter sans fiche liée.
     * @param onAddToShoppingList Callback optionnel (fourni sur recette enregistrée) déclenchant l'ajout
     *   dans `recipe_shopping_items` pour la fiche choisie (`Ingredient`) ou libre (`null`).
     * @param launchIntent Fonction d'exécution de l'[Intent] (ex. `ActivityResultLauncher` ou capteur de test).
     * @return L'[AlertDialog] affiché si un choix est proposé, ou `null` en cas de navigation directe.
     */
    fun handleIngredientClick(
        context: Context,
        targetWord: String,
        match: IngredientStockMatch,
        suggestedNameForNew: String = targetWord.trim().replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
        },
        onAddToShoppingList: ((chosenIngredient: Ingredient?) -> Unit)? = null,
        launchIntent: (Intent) -> Unit = { intent ->
            if (context !is Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    ): AlertDialog? {
        return when (match) {
            is IngredientStockMatch.Missing -> {
                if (onAddToShoppingList != null) {
                    showBuyMissingDialog(
                        context = context,
                        targetWord = targetWord,
                        suggestedName = match.suggestedName,
                        onAddToShoppingList = onAddToShoppingList,
                        launchIntent = launchIntent
                    )
                } else {
                    launchIntent(buildCreateIngredientIntent(context, match.suggestedName))
                    null
                }
            }
            is IngredientStockMatch.InStock -> {
                routeMatchedIngredients(
                    context = context,
                    targetWord = targetWord,
                    bestIngredient = match.ingredient,
                    allMatches = match.allMatches,
                    suggestedNameForNew = suggestedNameForNew,
                    launchIntent = launchIntent
                )
            }
            is IngredientStockMatch.OutOfStockExisting -> {
                if (onAddToShoppingList != null) {
                    showBuyOutOfStockDialog(
                        context = context,
                        targetWord = targetWord,
                        bestIngredient = match.ingredient,
                        allMatches = match.allMatches,
                        suggestedNameForNew = suggestedNameForNew,
                        onAddToShoppingList = onAddToShoppingList,
                        launchIntent = launchIntent
                    )
                } else {
                    routeMatchedIngredients(
                        context = context,
                        targetWord = targetWord,
                        bestIngredient = match.ingredient,
                        allMatches = match.allMatches,
                        suggestedNameForNew = suggestedNameForNew,
                        launchIntent = launchIntent
                    )
                }
            }
        }
    }

    private fun showBuyMissingDialog(
        context: Context,
        targetWord: String,
        suggestedName: String,
        onAddToShoppingList: (Ingredient?) -> Unit,
        launchIntent: (Intent) -> Unit
    ): AlertDialog {
        val labels = arrayOf(
            context.getString(R.string.dialog_buy_ingredient_add_generic, suggestedName),
            context.getString(R.string.dialog_pick_ingredient_create_new, suggestedName)
        )
        return AlertDialog.Builder(context)
            .setTitle(context.getString(R.string.dialog_buy_ingredient_title, targetWord))
            .setItems(labels) { dialog, which ->
                dialog.dismiss()
                if (which == 0) {
                    onAddToShoppingList(null)
                } else {
                    launchIntent(buildCreateIngredientIntent(context, suggestedName))
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun showBuyOutOfStockDialog(
        context: Context,
        targetWord: String,
        bestIngredient: Ingredient,
        allMatches: List<Ingredient>,
        suggestedNameForNew: String,
        onAddToShoppingList: (Ingredient?) -> Unit,
        launchIntent: (Intent) -> Unit
    ): AlertDialog {
        if (allMatches.size <= 1) {
            val labels = arrayOf(
                formatBuyVariantLabel(context, bestIngredient),
                context.getString(R.string.dialog_buy_ingredient_open_card, bestIngredient.name)
            )
            return AlertDialog.Builder(context)
                .setTitle(context.getString(R.string.dialog_buy_ingredient_title, targetWord))
                .setItems(labels) { dialog, which ->
                    dialog.dismiss()
                    if (which == 0) {
                        onAddToShoppingList(bestIngredient)
                    } else {
                        launchIntent(buildEditIngredientIntent(context, bestIngredient.id))
                    }
                }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
        }

        val labels = Array(allMatches.size + 1) { idx ->
            if (idx < allMatches.size) {
                formatBuyVariantLabel(context, allMatches[idx])
            } else {
                context.getString(R.string.dialog_buy_ingredient_without_card, suggestedNameForNew)
            }
        }
        return AlertDialog.Builder(context)
            .setTitle(context.getString(R.string.dialog_buy_ingredient_title, targetWord))
            .setItems(labels) { dialog, which ->
                dialog.dismiss()
                if (which < allMatches.size) {
                    onAddToShoppingList(allMatches[which])
                } else {
                    onAddToShoppingList(null)
                }
            }
            .setNeutralButton(R.string.dialog_buy_ingredient_manage_cards) { dialog, _ ->
                dialog.dismiss()
                routeMatchedIngredients(
                    context = context,
                    targetWord = targetWord,
                    bestIngredient = bestIngredient,
                    allMatches = allMatches,
                    suggestedNameForNew = suggestedNameForNew,
                    launchIntent = launchIntent
                )
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun routeMatchedIngredients(
        context: Context,
        targetWord: String,
        bestIngredient: Ingredient,
        allMatches: List<Ingredient>,
        suggestedNameForNew: String,
        launchIntent: (Intent) -> Unit
    ): AlertDialog? {
        if (allMatches.size <= 1) {
            launchIntent(buildEditIngredientIntent(context, bestIngredient.id))
            return null
        }

        val labels = Array(allMatches.size + 1) { idx ->
            if (idx < allMatches.size) {
                formatMatchChoiceLabel(context, allMatches[idx])
            } else {
                context.getString(R.string.dialog_pick_ingredient_create_new, suggestedNameForNew)
            }
        }

        return AlertDialog.Builder(context)
            .setTitle(context.getString(R.string.dialog_pick_ingredient_title, targetWord))
            .setItems(labels) { dialog, which ->
                dialog.dismiss()
                if (which < allMatches.size) {
                    launchIntent(buildEditIngredientIntent(context, allMatches[which].id))
                } else {
                    launchIntent(buildCreateIngredientIntent(context, suggestedNameForNew))
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
