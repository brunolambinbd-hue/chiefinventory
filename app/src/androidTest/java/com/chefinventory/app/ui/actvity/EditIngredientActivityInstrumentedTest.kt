package com.chefinventory.app.ui.actvity

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.testing.EspressoWaitUtils
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.EditIngredientActivityRobot
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [EditIngredientActivity]
 * utilisant [InMemoryDatabaseRule] et [EditIngredientActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class EditIngredientActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = true)

    @Test
    fun createNewIngredient_withStepperIncrementPersistsInRoom() {
        val robot = EditIngredientActivityRobot()

        ActivityScenario.launch<EditIngredientActivity>(
            EditIngredientActivity.createIntent(dbRule.context, locationId = 1L)
        ).use {
            robot
                .verifyFormVisible()
                .fillIngredient(name = "Crème fraîche", quantity = "200", unit = "ml")
                .tapIncrement() // +50 ml -> 250 ml
                .tapSave()

            EspressoWaitUtils.waitUntil(
                failureMessage = "L'ingrédient créé doit être persisté dans Room"
            ) {
                runBlocking {
                    dbRule.database.ingredientDao().getByName("Crème fraîche") != null
                }
            }

            val saved = runBlocking {
                dbRule.database.ingredientDao().getByName("Crème fraîche")
            }
            assertThat(saved?.quantity).isEqualTo(250.0)
            assertThat(saved?.unit).isEqualTo("ml")
        }
    }

    @Test
    fun editExistingIngredient_survivesRecreateAndDeletesFromRoom() {
        val seededId = runBlocking {
            dbRule.database.ingredientDao().insert(
                Ingredient(name = "Comté affiné", quantity = 300.0, unit = "g", locationId = 1L)
            )
        }

        val robot = EditIngredientActivityRobot()
        ActivityScenario.launch<EditIngredientActivity>(
            EditIngredientActivity.createIntent(dbRule.context, ingredientId = seededId)
        ).use { scenario ->
            robot
                .verifyFormVisible()
                .verifyName("Comté affiné")

            scenario.recreate()
            robot
                .verifyFormVisible()
                .verifyName("Comté affiné")
                .tapDeleteAndConfirm()

            EspressoWaitUtils.waitUntil(
                failureMessage = "L'ingrédient supprimé doit disparaître de Room"
            ) {
                runBlocking {
                    dbRule.database.ingredientDao().getById(seededId) == null
                }
            }
        }
    }
}
