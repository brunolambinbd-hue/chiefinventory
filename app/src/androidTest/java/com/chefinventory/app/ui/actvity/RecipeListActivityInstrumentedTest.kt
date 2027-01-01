package com.chefinventory.app.ui.actvity

import android.app.Activity
import android.app.Instrumentation
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.espresso.intent.matcher.IntentMatchers.hasExtra
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.RecipeListActivityRobot
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [RecipeListActivity]
 * utilisant [InMemoryDatabaseRule] et [RecipeListActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class RecipeListActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = false)

    @Test
    fun searchAndRecreate_filterRealRoomRecipes() {
        runBlocking {
            val recipeDao = dbRule.database.recipeDao()
            recipeDao.insertRecipe(Recipe(title = "Tarte aux pommes", instructions = "Four 180C"))
            recipeDao.insertRecipe(Recipe(title = "Soupe à l'oignon", instructions = "Mijoter"))
        }

        val robot = RecipeListActivityRobot()
        ActivityScenario.launch<RecipeListActivity>(
            RecipeListActivity.createAllRecipesIntent(dbRule.context)
        ).use { scenario ->
            robot
                .verifyScreenVisible()
                .verifyRecipeDisplayed("Tarte aux pommes")
                .verifyRecipeDisplayed("Soupe à l'oignon")
                .searchRecipe("Tarte")
                .verifyRecipeDisplayed("Tarte aux pommes")
                .verifyRecipeNotDisplayed("Soupe à l'oignon")

            scenario.recreate()
            robot
                .verifyScreenVisible()
                .verifyRecipeDisplayed("Tarte aux pommes")
        }
    }

    @Test
    fun categoryFilterAndNavigation_openExpectedEditRecipeIntents() {
        var dessertRecipeId = -1L
        runBlocking {
            dbRule.database.locationDao().insert(
                Location(id = 42L, name = "Desserts", parentId = null, type = LocationType.RECIPE)
            )
            val recipeDao = dbRule.database.recipeDao()
            dessertRecipeId = recipeDao.insertRecipe(
                Recipe(title = "Mousse au chocolat", locationId = 42L)
            )
            recipeDao.insertRecipe(Recipe(title = "Gratin dauphinois", locationId = null))
        }

        val robot = RecipeListActivityRobot()
        Intents.init()
        try {
            Intents.intending(hasComponent(EditRecipeActivity::class.java.name))
                .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))

            val intent = RecipeListActivity.createCategoryIntent(dbRule.context, 42L, "Desserts")
            ActivityScenario.launch<RecipeListActivity>(intent).use {
                robot
                    .verifyScreenVisible()
                    .verifyRecipeDisplayed("Mousse au chocolat")
                    .verifyRecipeNotDisplayed("Gratin dauphinois")
                    .tapFirstRecipe()

                Intents.intended(
                    allOf(
                        hasComponent(EditRecipeActivity::class.java.name),
                        hasExtra(EditRecipeActivity.EXTRA_RECIPE_ID, dessertRecipeId)
                    )
                )

                robot.tapAddRecipeFab()
                Intents.intended(hasComponent(EditRecipeActivity::class.java.name), Intents.times(2))
            }
        } finally {
            Intents.release()
        }
    }
}
