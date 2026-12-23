package com.chefinventory.app.ui.dialog

import android.content.Context
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.utils.CanonicalIngredientResolver
import com.chefinventory.app.utils.MissingShoppingCandidate
import com.chefinventory.app.utils.RecipeShoppingPlan
import com.chefinventory.app.utils.RecipeShoppingPlanner
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Boîte de dialogue réutilisable permettant d'ajouter les ingrédients manquants d'une recette
 * à la liste de courses (utilisée depuis la fiche recette et depuis « Que cuisiner ? »).
 */
object AddRecipeMissingToShoppingDialog {

    fun formatCandidateLabel(context: Context, candidate: MissingShoppingCandidate): String {
        val matched = candidate.matchedOnDemandIngredient
        val rawHint = if (matched != null) {
            matched.supplementalInfo
        } else {
            null
        }
        val trimmedHint = if (rawHint != null) {
            rawHint.trim()
        } else {
            ""
        }
        val baseLabel = if (trimmedHint.isNotEmpty()) {
            context.getString(R.string.dialog_add_missing_on_demand_hint_format, candidate.displayLabel, trimmedHint)
        } else {
            candidate.displayLabel
        }
        return if (candidate.alreadyInStockShoppingList) {
            "$baseLabel ${context.getString(R.string.dialog_add_missing_already_in_list_suffix)}"
        } else {
            baseLabel
        }
    }

    fun show(
        context: Context,
        plan: RecipeShoppingPlan,
        onConfirmSelection: (List<RecipeIngredient>) -> Unit
    ): AlertDialog? {
        if (plan.totalRequired == 0) {
            Toast.makeText(context, R.string.toast_recipe_no_ingredients, Toast.LENGTH_SHORT).show()
            return null
        }
        if (plan.candidates.isEmpty()) {
            Toast.makeText(context, R.string.toast_recipe_all_in_stock, Toast.LENGTH_SHORT).show()
            return null
        }

        val labels = plan.candidates
            .map { formatCandidateLabel(context, it) }
            .toTypedArray<CharSequence>()
        val checkedStates = BooleanArray(plan.candidates.size) { idx ->
            plan.candidates[idx].preselected
        }

        val title = context.getString(R.string.dialog_add_missing_title, plan.recipe.title)
        val summary = context.getString(
            R.string.dialog_add_missing_summary,
            plan.totalInStock,
            plan.candidates.size
        )

        val dialog = AlertDialog.Builder(context)
            .setTitle("$title\n$summary")
            .setMultiChoiceItems(labels, checkedStates) { _, which, isChecked ->
                checkedStates[which] = isChecked
            }
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.dialog_add_missing_confirm) { _, _ ->
                val selected = plan.candidates.indices
                    .filter { checkedStates[it] }
                    .map { plan.candidates[it].recipeIngredient }
                onConfirmSelection(selected)
            }
            .create()
        dialog.show()
        return dialog
    }

    fun launchForRecipe(
        activity: AppCompatActivity,
        recipe: Recipe,
        onAdded: (Int) -> Unit = {}
    ): Job = launchForRecipe(
        activity = activity,
        recipe = recipe,
        ioDispatcher = Dispatchers.IO,
        mainDispatcher = Dispatchers.Main,
        databaseProvider = { AppDatabase.getDatabase(activity.applicationContext) },
        seedTaxonomy = { db ->
            OpenFoodFactsTaxonomyLoader.seedTaxonomyIfEmpty(activity.applicationContext, db)
        },
        canonicalResolverProvider = {
            val app = activity.application
            if (app is com.chefinventory.app.ChefInventoryApplication) {
                app.getOrLoadCanonicalResolver()
            } else {
                null
            }
        },
        onAdded = onAdded
    )

    internal fun launchForRecipe(
        activity: AppCompatActivity,
        recipe: Recipe,
        ioDispatcher: CoroutineDispatcher,
        mainDispatcher: CoroutineDispatcher,
        databaseProvider: () -> AppDatabase,
        seedTaxonomy: suspend (AppDatabase) -> Unit,
        canonicalResolverProvider: (suspend () -> CanonicalIngredientResolver?)? = null,
        onAdded: (Int) -> Unit = {}
    ): Job {
        return activity.lifecycleScope.launch(ioDispatcher) {
            val db = databaseProvider()
            val recipeIngredients = db.recipeDao().getIngredientsForRecipeSync(recipe.id)
            val pantryIngredients = db.ingredientDao().getAllSync()
            val resolver = if (canonicalResolverProvider != null) {
                canonicalResolverProvider.invoke()
            } else {
                seedTaxonomy(db)
                val taxonomy = db.openFoodFactsDao().getAllTaxonomyItems()
                CanonicalIngredientResolver(taxonomy)
            }

            val plan = RecipeShoppingPlanner.buildPlan(
                recipe = recipe,
                recipeIngredients = recipeIngredients,
                pantryIngredients = pantryIngredients,
                canonicalResolver = resolver
            )

            val linkedIdsByKey = HashMap<String, Long>()
            for (candidate in plan.candidates) {
                val matched = candidate.matchedOnDemandIngredient
                if (matched != null) {
                    linkedIdsByKey[RecipeShoppingPlanner.normalizeKey(candidate.recipeIngredient.ingredientName)] = matched.id
                }
            }

            withContext(mainDispatcher) {
                show(activity, plan) { selected ->
                    if (selected.isEmpty()) return@show
                    activity.lifecycleScope.launch(ioDispatcher) {
                        val existing = db.recipeShoppingItemDao().getByRecipeId(recipe.id)
                        val toInsert = RecipeShoppingPlanner.buildItemsToInsert(
                            recipe = recipe,
                            selectedIngredients = selected,
                            existingForRecipe = existing,
                            linkedIngredientIdsByKey = linkedIdsByKey
                        )
                        if (toInsert.isNotEmpty()) {
                            db.recipeShoppingItemDao().insertAll(toInsert)
                        }
                        withContext(mainDispatcher) {
                            if (toInsert.isNotEmpty()) {
                                Toast.makeText(
                                    activity,
                                    activity.getString(R.string.toast_recipe_added_to_shopping, toInsert.size),
                                    Toast.LENGTH_SHORT
                                ).show()
                                onAdded(toInsert.size)
                            } else {
                                Toast.makeText(
                                    activity,
                                    R.string.toast_recipe_already_on_shopping,
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                }
            }
        }
    }
}
