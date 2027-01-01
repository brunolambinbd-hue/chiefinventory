package com.chefinventory.app.ui.actvity

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.testing.EspressoWaitUtils
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.ImportRecipePacksActivityRobot
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [ImportRecipePacksActivity]
 * utilisant [InMemoryDatabaseRule] et [ImportRecipePacksActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class ImportRecipePacksActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = false)

    @After
    fun tearDown() {
        ImportRecipePacksActivity.resetTestHooks()
    }

    @Test
    fun packCards_displayedAndSurviveRecreate() {
        val robot = ImportRecipePacksActivityRobot()
        ActivityScenario.launch<ImportRecipePacksActivity>(
            ImportRecipePacksActivity.createIntent(dbRule.context)
        ).use { scenario ->
            robot.verifyAllPacksVisible()

            scenario.recreate()
            robot.verifyAllPacksVisible()
        }
    }

    @Test
    fun importingBelgiumPack_insertsAll18RecipesIdempotentlyInRoom() {
        val robot = ImportRecipePacksActivityRobot()
        ActivityScenario.launch<ImportRecipePacksActivity>(
            ImportRecipePacksActivity.createIntent(dbRule.context)
        ).use {
            robot.tapImportBelgium()

            EspressoWaitUtils.waitUntil(
                timeoutMs = 15_000L,
                failureMessage = "Le pack Belgique doit insérer 18 recettes dans Room"
            ) {
                runBlocking {
                    dbRule.database.recipeDao().getAllRecipesWithIngredients().size == 18
                }
            }

            // Second clic : idempotent (toujours exactement 18 recettes)
            robot.tapImportBelgium()
            EspressoWaitUtils.waitUntil(timeoutMs = 5_000L) {
                runBlocking {
                    dbRule.database.recipeDao().getAllRecipesWithIngredients().size == 18
                }
            }
            val finalCount = runBlocking {
                dbRule.database.recipeDao().getAllRecipesWithIngredients().size
            }
            assertThat(finalCount).isEqualTo(18)
        }
    }
}
