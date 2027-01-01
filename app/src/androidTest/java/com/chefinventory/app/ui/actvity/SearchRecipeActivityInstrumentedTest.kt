package com.chefinventory.app.ui.actvity

import android.app.Activity
import android.app.Instrumentation
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.espresso.intent.matcher.IntentMatchers.hasExtra
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.SearchRecipeActivityRobot
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [SearchRecipeActivity]
 * utilisant [InMemoryDatabaseRule] et [SearchRecipeActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class SearchRecipeActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = false)

    @Test
    fun searchByIngredientAndTitle_filtersRealRoomDataAndSurvivesRecreate() {
        var gratinId = -1L
        runBlocking {
            val recipeDao = dbRule.database.recipeDao()
            val crepesId = recipeDao.insertRecipe(Recipe(title = "Crêpes suzette"))
            recipeDao.insertRecipeIngredients(
                listOf(RecipeIngredient(recipeId = crepesId, ingredientName = "Farine"))
            )
            gratinId = recipeDao.insertRecipe(Recipe(title = "Gratin dauphinois"))
            recipeDao.insertRecipeIngredients(
                listOf(RecipeIngredient(recipeId = gratinId, ingredientName = "Crème fraîche"))
            )
        }

        val robot = SearchRecipeActivityRobot()
        Intents.init()
        try {
            Intents.intending(hasComponent(EditRecipeActivity::class.java.name))
                .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))

            ActivityScenario.launch<SearchRecipeActivity>(
                SearchRecipeActivity.createIntent(dbRule.context)
            ).use { scenario ->
                robot
                    .verifyScreenVisible()
                    .search("creme")
                    .verifyResultDisplayed("Gratin dauphinois")
                    .verifyResultNotDisplayed("Crêpes suzette")
                    .tapFirstResult()

                Intents.intended(
                    allOf(
                        hasComponent(EditRecipeActivity::class.java.name),
                        hasExtra(EditRecipeActivity.EXTRA_RECIPE_ID, gratinId)
                    )
                )

                robot
                    .search("introuvable")
                    .verifyNoResultsVisible()

                scenario.recreate()
                robot
                    .verifyScreenVisible()
                    .search("crepes")
                    .verifyResultDisplayed("Crêpes suzette")
            }
        } finally {
            Intents.release()
        }
    }
}
