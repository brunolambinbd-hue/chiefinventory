package com.chefinventory.app.ui.dialog

import android.content.DialogInterface
import android.os.Looper
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.ui.actvity.MatchRecipeInventoryActivity
import com.chefinventory.app.utils.MissingShoppingCandidate
import com.chefinventory.app.utils.RecipeShoppingPlan
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowToast

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class AddRecipeMissingToShoppingDialogTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private lateinit var db: AppDatabase
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        MatchRecipeInventoryActivity.skipAutoLoadForTests = true
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        MatchRecipeInventoryActivity.skipAutoLoadForTests = false
        db.close()
        AppDatabase.closeInstance()
    }

    @Test
    fun `show displays toast when recipe has no ingredients or all ingredients in stock`() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java).setup()
        val activity = controller.get()
        try {
            val recipe = Recipe(id = 1L, title = "Crêpes")

            val emptyDialog = AddRecipeMissingToShoppingDialog.show(
                activity,
                RecipeShoppingPlan(recipe, totalRequired = 0, totalInStock = 0, candidates = emptyList())
            ) {}
            assertThat(emptyDialog).isNull()
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_recipe_no_ingredients))

            val readyDialog = AddRecipeMissingToShoppingDialog.show(
                activity,
                RecipeShoppingPlan(recipe, totalRequired = 3, totalInStock = 3, candidates = emptyList())
            ) {}
            assertThat(readyDialog).isNull()
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_recipe_all_in_stock))
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `show toggles multi-choice selection and returns checked ingredients on confirm`() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java).setup()
        val activity = controller.get()
        try {
            val recipe = Recipe(id = 2L, title = "Lasagnes")
            val ricotta = RecipeIngredient(recipeId = 2L, ingredientName = "Ricotta", quantityRequired = 250.0, unit = "g")
            val lait = RecipeIngredient(recipeId = 2L, ingredientName = "Lait", quantityRequired = 50.0, unit = "cl")
            val plan = RecipeShoppingPlan(
                recipe = recipe,
                totalRequired = 4,
                totalInStock = 2,
                candidates = listOf(
                    MissingShoppingCandidate(ricotta, "250 g Ricotta", alreadyInStockShoppingList = false, preselected = true),
                    MissingShoppingCandidate(lait, "50 cl Lait", alreadyInStockShoppingList = true, preselected = false)
                )
            )

            assertThat(AddRecipeMissingToShoppingDialog.formatCandidateLabel(activity, plan.candidates[0]))
                .isEqualTo("250 g Ricotta")
            assertThat(AddRecipeMissingToShoppingDialog.formatCandidateLabel(activity, plan.candidates[1]))
                .contains(activity.getString(R.string.dialog_add_missing_already_in_list_suffix))

            var confirmed: List<RecipeIngredient> = emptyList()
            val dialog = AddRecipeMissingToShoppingDialog.show(activity, plan) { confirmed = it }
            assertThat(dialog).isNotNull()

            // Cocher aussi Lait (index 1) via la ListView du dialogue
            val listView = dialog!!.listView
            listView.performItemClick(listView.getChildAt(1), 1, listView.getItemIdAtPosition(1))

            dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(confirmed).containsExactly(ricotta, lait)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun `launchForRecipe inserts missing items deduplicates second run and ignores empty selection`() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java).setup()
        val activity: AppCompatActivity = controller.get()
        try {
            val savedRecipe = runBlocking {
                val recipeId = db.recipeDao().insertRecipe(Recipe(title = "Lasagnes faciles"))
                db.recipeDao().insertRecipeIngredients(
                    listOf(
                        RecipeIngredient(recipeId = recipeId, ingredientName = "Ricotta", quantityRequired = 250.0, unit = "g"),
                        RecipeIngredient(recipeId = recipeId, ingredientName = "Sel")
                    )
                )
                db.ingredientDao().insert(
                    Ingredient(name = "Sel fin", quantity = 1.0, stockPolicy = StockPolicy.PERMANENT, minThreshold = 0.5)
                )
                db.recipeDao().getRecipeById(recipeId)!!
            }

            var addedCount = 0
            // 1. Premier lancement : Ricotta est manquant et pré-coché -> confirmé -> inséré
            runBlocking {
                AddRecipeMissingToShoppingDialog.launchForRecipe(
                    activity = activity,
                    recipe = savedRecipe,
                    ioDispatcher = testDispatcher,
                    mainDispatcher = testDispatcher,
                    databaseProvider = { db },
                    seedTaxonomy = {},
                    onAdded = { addedCount = it }
                ).join()
            }

            val dialog1 = ShadowAlertDialog.getLatestDialog() as AlertDialog
            dialog1.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertThat(addedCount).isEqualTo(1)
            assertThat(runBlocking { db.recipeShoppingItemDao().getByRecipeId(savedRecipe.id) }).hasSize(1)
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_recipe_added_to_shopping, 1))

            // 2. Deuxième lancement sur la même recette -> déjà sur la liste de courses (pas de doublon)
            runBlocking {
                AddRecipeMissingToShoppingDialog.launchForRecipe(
                    activity = activity,
                    recipe = savedRecipe,
                    ioDispatcher = testDispatcher,
                    mainDispatcher = testDispatcher,
                    databaseProvider = { db },
                    seedTaxonomy = {}
                ).join()
            }

            val dialog2 = ShadowAlertDialog.getLatestDialog() as AlertDialog
            dialog2.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertThat(runBlocking { db.recipeShoppingItemDao().getByRecipeId(savedRecipe.id) }).hasSize(1)
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.toast_recipe_already_on_shopping))

            // 3. Troisième lancement où l'utilisateur décoche tout -> aucun appel d'insertion
            runBlocking {
                AddRecipeMissingToShoppingDialog.launchForRecipe(
                    activity = activity,
                    recipe = savedRecipe,
                    ioDispatcher = testDispatcher,
                    mainDispatcher = testDispatcher,
                    databaseProvider = { db },
                    seedTaxonomy = {}
                ).join()
            }

            val dialog3 = ShadowAlertDialog.getLatestDialog() as AlertDialog
            val lv = dialog3.listView
            lv.performItemClick(lv.getChildAt(0), 0, lv.getItemIdAtPosition(0))
            dialog3.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(runBlocking { db.recipeShoppingItemDao().getByRecipeId(savedRecipe.id) }).hasSize(1)
        } finally {
            controller.destroy()
        }
    }
}
