package com.chefinventory.app.ui.actvity

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.testing.EspressoWaitUtils
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.ImportWebRecipeActivityRobot
import com.chefinventory.app.utils.WebRecipeImporter
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [ImportWebRecipeActivity]
 * utilisant [InMemoryDatabaseRule] et [ImportWebRecipeActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class ImportWebRecipeActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = true)

    @After
    fun tearDown() {
        ImportWebRecipeActivity.recipeFetcherOverride = null
    }

    @Test
    fun importAndSaveWebRecipe_persistsRecipeAndIngredientsInRoom() {
        ImportWebRecipeActivity.recipeFetcherOverride = { url ->
            WebRecipeImporter.WebRecipeResult(
                title = "Gratin de chicons",
                category = "Plat principal",
                ingredients = listOf("4 chicons", "200 g de jambon"),
                instructions = listOf("Préchauffer le four", "Enfourner 25 minutes"),
                prepTimeMinutes = "15",
                cookTimeMinutes = "25",
                servings = "4",
                imageUrl = null,
                sourceUrl = url
            )
        }

        val robot = ImportWebRecipeActivityRobot()
        ActivityScenario.launch<ImportWebRecipeActivity>(
            ImportWebRecipeActivity.createIntent(dbRule.context)
        ).use {
            robot
                .verifyScreenVisible()
                .enterUrlAndImport("https://example.org/gratin-chicons")
                .verifyPreviewTitle("Gratin de chicons")
                .tapSaveRecipe()

            EspressoWaitUtils.waitUntil(
                failureMessage = "La recette Web importée doit être enregistrée dans Room"
            ) {
                runBlocking {
                    dbRule.database.recipeDao().getAllRecipesWithIngredients()
                        .any { it.recipe.title == "Gratin de chicons" }
                }
            }

            val saved = runBlocking {
                dbRule.database.recipeDao().getAllRecipesWithIngredients()
                    .first { it.recipe.title == "Gratin de chicons" }
            }
            assertThat(saved.recipe.preparationTimeMinutes).isEqualTo(15)
            assertThat(saved.recipe.cookingTimeMinutes).isEqualTo(25)
            assertThat(saved.recipe.servings).isEqualTo(4)
            assertThat(saved.ingredients).isNotEmpty()
        }
    }

    @Test
    fun screenSurvivesRecreate() {
        val robot = ImportWebRecipeActivityRobot()
        ActivityScenario.launch<ImportWebRecipeActivity>(
            ImportWebRecipeActivity.createIntent(dbRule.context)
        ).use { scenario ->
            robot.verifyScreenVisible()
            scenario.recreate()
            robot.verifyScreenVisible()
        }
    }
}
