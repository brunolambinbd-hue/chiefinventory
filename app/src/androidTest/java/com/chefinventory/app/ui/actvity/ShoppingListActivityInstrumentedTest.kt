package com.chefinventory.app.ui.actvity

import android.app.Activity
import android.app.Instrumentation
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.espresso.intent.matcher.IntentMatchers.hasExtra
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.ShoppingListActivityRobot
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [ShoppingListActivity]
 * utilisant [InMemoryDatabaseRule] et [ShoppingListActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class ShoppingListActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = false)

    @Test
    fun emptyDatabase_displaysEmptyStateMessage() {
        val robot = ShoppingListActivityRobot()
        ActivityScenario.launch<ShoppingListActivity>(
            ShoppingListActivity.createIntent(dbRule.context)
        ).use {
            robot.verifyEmptyStateVisible()
        }
    }

    @Test
    fun stockAndRecipeItems_displaySurviveRecreateAndOpenEditIngredient() {
        var milkId = -1L
        runBlocking {
            milkId = dbRule.database.ingredientDao().insert(
                Ingredient(
                    name = "Lait entier",
                    quantity = 0.0,
                    unit = "L",
                    minThreshold = 2.0,
                    packSize = 6.0,
                    stockPolicy = StockPolicy.PERMANENT
                )
            )
            val recipeId = dbRule.database.recipeDao().insertRecipe(Recipe(title = "Crêpes"))
            dbRule.database.recipeShoppingItemDao().insertAll(
                listOf(
                    RecipeShoppingItem(
                        recipeId = recipeId,
                        recipeTitle = "Crêpes",
                        ingredientName = "Farine fluide",
                        quantity = 250.0,
                        unit = "g",
                        isBought = false
                    )
                )
            )
        }

        val robot = ShoppingListActivityRobot()
        Intents.init()
        try {
            Intents.intending(hasComponent(EditIngredientActivity::class.java.name))
                .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))

            ActivityScenario.launch<ShoppingListActivity>(
                ShoppingListActivity.createIntent(dbRule.context)
            ).use { scenario ->
                robot
                    .verifyItemDisplayed("Lait entier")
                    .verifyItemDisplayed("Farine fluide")

                scenario.recreate()
                robot
                    .verifyItemDisplayed("Lait entier")
                    .tapItemName("Lait entier")

                Intents.intended(
                    allOf(
                        hasComponent(EditIngredientActivity::class.java.name),
                        hasExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, milkId)
                    )
                )
            }
        } finally {
            Intents.release()
        }
    }
}
