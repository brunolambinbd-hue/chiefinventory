package com.chefinventory.app.ui.actvity

import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.testing.EspressoWaitUtils
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.RecipeAuditActivityRobot
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [RecipeAuditActivity]
 * utilisant [InMemoryDatabaseRule] et [RecipeAuditActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class RecipeAuditActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = true)

    @Before
    fun seedRoomRecipes() {
        runBlocking {
            val validId = dbRule.database.recipeDao().insertRecipe(
                Recipe(
                    title = "Omelette complète",
                    category = "Plat principal",
                    instructions = "Battre et cuire",
                    source = "Plat principal"
                )
            )
            dbRule.database.recipeDao().insertRecipeIngredients(
                listOf(RecipeIngredient(recipeId = validId, ingredientName = "oeufs"))
            )

            dbRule.database.recipeDao().insertRecipe(
                Recipe(
                    title = "Soupe incomplète",
                    instructions = ""
                )
            )
        }
    }

    @Test
    fun auditDisplaysRealRoomHealthAndAnomaliesAndSurvivesRecreate() {
        val robot = RecipeAuditActivityRobot()

        ActivityScenario.launch<RecipeAuditActivity>(
            RecipeAuditActivity.createIntent(dbRule.context)
        ).use { scenario ->
            robot
                .verifyScreenVisible()
                .verifyHealthContains("1 / 2")
                .verifyMissingIngredientsContains("Soupe incomplète")
                .verifyMissingInstructionsContains("Soupe incomplète")

            scenario.recreate()
            robot
                .verifyScreenVisible()
                .verifyHealthContains("1 / 2")
                .verifyMissingIngredientsContains("Soupe incomplète")
        }
    }

    @Test
    fun tapCopyReport_copiesAuditSummaryToSystemClipboard() {
        val robot = RecipeAuditActivityRobot()

        ActivityScenario.launch<RecipeAuditActivity>(
            RecipeAuditActivity.createIntent(dbRule.context)
        ).use { scenario ->
            robot
                .verifyScreenVisible()
                .verifyHealthContains("1 / 2")
                .tapCopyReport()

            var copiedText: String? = null
            EspressoWaitUtils.waitUntil(
                failureMessage = "Le rapport d'audit doit être copié dans le presse-papiers"
            ) {
                scenario.onActivity { activity ->
                    val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    copiedText = cm.primaryClip?.getItemAt(0)?.text?.toString()
                }
                copiedText?.contains("Soupe incomplète") == true
            }
            assertThat(copiedText).contains("1 / 2")
        }
    }
}
