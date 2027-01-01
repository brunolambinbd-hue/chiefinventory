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
import com.chefinventory.app.ui.actvity.robot.RecipeCategoryListActivityRobot
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [RecipeCategoryListActivity]
 * utilisant [InMemoryDatabaseRule] et [RecipeCategoryListActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class RecipeCategoryListActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = false)

    @Test
    fun emptyDatabase_displaysEmptyStateMessage() {
        val robot = RecipeCategoryListActivityRobot()
        ActivityScenario.launch<RecipeCategoryListActivity>(
            RecipeCategoryListActivity.createIntent(dbRule.context)
        ).use {
            robot.verifyEmptyStateVisible()
        }
    }

    @Test
    fun populatedCategories_displaySurviveRecreateAndNavigate() {
        runBlocking {
            dbRule.database.locationDao().insert(
                Location(id = 42L, name = "Desserts", parentId = null, type = LocationType.RECIPE)
            )
            dbRule.database.recipeDao().insertRecipe(
                Recipe(title = "Tarte Tatin", locationId = 42L)
            )
        }

        val robot = RecipeCategoryListActivityRobot()
        Intents.init()
        try {
            Intents.intending(hasComponent(RecipeListActivity::class.java.name))
                .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))
            Intents.intending(hasComponent(LocationManagementActivity::class.java.name))
                .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))

            ActivityScenario.launch<RecipeCategoryListActivity>(
                RecipeCategoryListActivity.createIntent(dbRule.context)
            ).use { scenario ->
                robot.verifyCategoryDisplayed("Desserts")

                scenario.recreate()
                robot
                    .verifyCategoryDisplayed("Desserts")
                    .tapFirstCategory()

                Intents.intended(
                    allOf(
                        hasComponent(RecipeListActivity::class.java.name),
                        hasExtra(RecipeListActivity.EXTRA_CATEGORY_ID, 42L),
                        hasExtra(RecipeListActivity.EXTRA_CATEGORY_NAME, "Desserts")
                    )
                )

                robot.tapManageFab()
                Intents.intended(
                    allOf(
                        hasComponent(LocationManagementActivity::class.java.name),
                        hasExtra(LocationManagementActivity.EXTRA_LOCATION_TYPE, LocationType.RECIPE.ordinal)
                    )
                )
            }
        } finally {
            Intents.release()
        }
    }
}
