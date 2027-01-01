package com.chefinventory.app.ui.actvity

import android.app.Activity
import android.app.Instrumentation
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.MainActivityRobot
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented UI tests for [MainActivity] backed by real Room SQLite in-memory
 * ([InMemoryDatabaseRule]) and [MainActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class MainActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = true)

    @Test
    fun dashboardCounters_displayAccurateStockAndSurviveRecreate() {
        runBlocking {
            val dao = dbRule.database.ingredientDao()
            dao.insert(Ingredient(name = "Farine", quantity = 2.0, stockPolicy = StockPolicy.PERMANENT, minThreshold = 1.0))
            dao.insert(Ingredient(name = "Lait", quantity = 0.0, unit = "L", stockPolicy = StockPolicy.PERMANENT, minThreshold = 1.0, packSize = 1.0))
            dao.insert(Ingredient(name = "Sucre", quantity = 1.0, stockPolicy = StockPolicy.ON_DEMAND))
        }

        val robot = MainActivityRobot(dbRule.context)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            robot
                .verifyDashboardCardsVisible()
                .verifyStockCount(3)
                .verifyShoppingCount(1)
                .verifyShoppingPreviewContains("Lait")

            // Verify configuration change / lifecycle resilience
            scenario.recreate()
            robot
                .verifyStockCount(3)
                .verifyShoppingCount(1)
        }
    }

    @Test
    fun tappingIngredientsCard_launchesIngredientListActivity() {
        val robot = MainActivityRobot(dbRule.context)
        Intents.init()
        try {
            Intents.intending(hasComponent(IngredientListActivity::class.java.name))
                .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))

            ActivityScenario.launch(MainActivity::class.java).use {
                robot
                    .verifyDashboardCardsVisible()
                    .tapIngredientsCard()

                Intents.intended(hasComponent(IngredientListActivity::class.java.name))
            }
        } finally {
            Intents.release()
        }
    }
}
