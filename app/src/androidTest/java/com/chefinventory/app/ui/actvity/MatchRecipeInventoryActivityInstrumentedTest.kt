package com.chefinventory.app.ui.actvity

import android.app.Activity
import android.app.Instrumentation
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.espresso.intent.matcher.IntentMatchers.hasExtra
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.MatchRecipeInventoryActivityRobot
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.allOf
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [MatchRecipeInventoryActivity]
 * utilisant [InMemoryDatabaseRule] et [MatchRecipeInventoryActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class MatchRecipeInventoryActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = true)

    private var omeletteId: Long = 0L

    @Before
    fun seedRoomData() {
        OpenFoodFactsTaxonomyLoader.saveStoredSeedVersion(
            dbRule.context,
            OpenFoodFactsTaxonomyLoader.CURRENT_TAXONOMY_SEED_VERSION
        )
        runBlocking {
            val taxonomies = (1..100).map { i ->
                OpenFoodFactsTaxonomy(
                    cleanName = "seed_item_$i",
                    category = "Épicerie & Divers",
                    categoryCode = 10,
                    synonyms = "syn_$i",
                    canonicalId = "en:seed-$i"
                )
            }
            dbRule.database.openFoodFactsDao().insertAllTaxonomy(taxonomies)

            dbRule.database.ingredientDao().insert(
                Ingredient(name = "Oeufs", quantity = 6.0, unit = "pièce", locationId = 1L)
            )

            omeletteId = dbRule.database.recipeDao().insertRecipe(
                Recipe(
                    title = "Omelette nature",
                    category = "Plat principal",
                    instructions = "Battre et cuire"
                )
            )
            val velouteId = dbRule.database.recipeDao().insertRecipe(
                Recipe(
                    title = "Velouté de potiron",
                    category = "Entrée",
                    instructions = "Mixer"
                )
            )

            dbRule.database.recipeDao().insertRecipeIngredients(
                listOf(
                    RecipeIngredient(
                        recipeId = omeletteId,
                        ingredientName = "oeufs",
                        quantityRequired = 3.0,
                        unit = "pièce"
                    ),
                    RecipeIngredient(
                        recipeId = velouteId,
                        ingredientName = "potiron",
                        quantityRequired = 500.0,
                        unit = "g"
                    )
                )
            )
        }
    }

    @Test
    fun tabsAndSearch_filterRealRoomMatchesAndSurviveRecreate() {
        val robot = MatchRecipeInventoryActivityRobot()

        ActivityScenario.launch<MatchRecipeInventoryActivity>(
            MatchRecipeInventoryActivity.createIntent(dbRule.context)
        ).use { scenario ->
            robot
                .verifyScreenVisible()
                .verifyRecipeDisplayed("Omelette nature")
                .verifyRecipeDisplayed("Velouté de potiron")
                .selectCourseTab(1) // Entrées
                .verifyRecipeDisplayed("Velouté de potiron")
                .verifyRecipeNotDisplayed("Omelette nature")
                .selectCourseTab(0) // Tout
                .search("omelette")
                .verifyRecipeDisplayed("Omelette nature")
                .verifyRecipeNotDisplayed("Velouté de potiron")

            scenario.recreate()
            robot
                .verifyScreenVisible()
                .verifyRecipeDisplayed("Omelette nature")
        }
    }

    @Test
    fun tapRecipe_launchesEditRecipeActivityWithExpectedId() {
        val robot = MatchRecipeInventoryActivityRobot()
        Intents.init()
        try {
            Intents.intending(hasComponent(EditRecipeActivity::class.java.name))
                .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))

            ActivityScenario.launch<MatchRecipeInventoryActivity>(
                MatchRecipeInventoryActivity.createIntent(dbRule.context)
            ).use {
                robot
                    .verifyScreenVisible()
                    .verifyRecipeDisplayed("Omelette nature")
                    .tapRecipeAt(0)

                Intents.intended(
                    allOf(
                        hasComponent(EditRecipeActivity::class.java.name),
                        hasExtra(EditRecipeActivity.EXTRA_RECIPE_ID, omeletteId)
                    )
                )
            }
        } finally {
            Intents.release()
        }
    }
}
