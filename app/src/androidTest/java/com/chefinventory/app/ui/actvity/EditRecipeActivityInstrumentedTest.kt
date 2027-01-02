package com.chefinventory.app.ui.actvity

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.testing.EspressoWaitUtils
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.EditRecipeActivityRobot
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [EditRecipeActivity]
 * utilisant [InMemoryDatabaseRule] et [EditRecipeActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class EditRecipeActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = true)

    @Test
    fun createNewRecipe_persistsRecipeAndIngredientsInRoom() {
        val robot = EditRecipeActivityRobot()

        ActivityScenario.launch<EditRecipeActivity>(
            EditRecipeActivity.createIntent(dbRule.context)
        ).use {
            robot
                .verifyFormVisible()
                .fillBasicRecipe(
                    title = "Quiche lorraine",
                    ingredients = "3 œufs\n200 g de lardons",
                    instructions = "Cuire 35 minutes au four."
                )
                .tapSave()

            EspressoWaitUtils.waitUntil(
                failureMessage = "La recette et ses ingrédients doivent être enregistrés dans Room"
            ) {
                runBlocking {
                    dbRule.database.recipeDao().getAllRecipesWithIngredients()
                        .any { it.recipe.title == "Quiche lorraine" && it.ingredients.size >= 2 }
                }
            }

            val saved = runBlocking {
                dbRule.database.recipeDao().getAllRecipesWithIngredients()
                    .first { it.recipe.title == "Quiche lorraine" }
            }
            assertThat(saved.recipe.instructions).contains("35 minutes")
            assertThat(saved.ingredients.size).isAtLeast(2)
        }
    }

    @Test
    fun editExistingRecipe_survivesRecreateAndDeletesFromRoom() {
        val seededId = runBlocking {
            dbRule.database.recipeDao().insertRecipe(
                Recipe(
                    title = "Tarte tatin",
                    instructions = "Caraméliser les pommes"
                )
            )
        }

        val robot = EditRecipeActivityRobot()
        ActivityScenario.launch<EditRecipeActivity>(
            EditRecipeActivity.createIntent(dbRule.context, recipeId = seededId)
        ).use { scenario ->
            robot
                .verifyFormVisible()
                .verifyTitle("Tarte tatin")

            scenario.recreate()
            robot
                .verifyFormVisible()
                .verifyTitle("Tarte tatin")
                .tapDeleteAndConfirm()

            EspressoWaitUtils.waitUntil(
                failureMessage = "La recette supprimée doit disparaître de Room"
            ) {
                runBlocking {
                    dbRule.database.recipeDao().getRecipeById(seededId) == null
                }
            }
        }
    }
}
