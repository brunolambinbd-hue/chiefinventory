package com.chefinventory.app.ui.actvity

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.R
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.testing.EspressoWaitUtils
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.LocationManagementActivityRobot
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [LocationManagementActivity]
 * utilisant [InMemoryDatabaseRule] et [LocationManagementActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class LocationManagementActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = true)

    @Test
    fun ingredientMode_addsLocationToRoomAndSurvivesRecreate() {
        val robot = LocationManagementActivityRobot()

        ActivityScenario.launch<LocationManagementActivity>(
            LocationManagementActivity.createIntent(dbRule.context, LocationType.INGREDIENT)
        ).use { scenario ->
            robot
                .verifyScreenVisible()
                .verifyToolbarTitle(R.string.ingredients_management_title)
                .addRootLocation("Cellier Nord")
                .verifyLocationDisplayed("Cellier Nord")

            EspressoWaitUtils.waitUntil(
                failureMessage = "L'emplacement ajouté doit être persisté dans Room"
            ) {
                runBlocking {
                    dbRule.database.locationDao().getAllSync()
                        .any { it.name == "Cellier Nord" && it.type == LocationType.INGREDIENT }
                }
            }

            scenario.recreate()
            robot
                .verifyScreenVisible()
                .verifyLocationDisplayed("Cellier Nord")
        }
    }

    @Test
    fun recipeMode_displaysRecipeTitleAndAddsRecipeCategoryToRoom() {
        val robot = LocationManagementActivityRobot()

        ActivityScenario.launch<LocationManagementActivity>(
            LocationManagementActivity.createIntent(dbRule.context, LocationType.RECIPE)
        ).use {
            robot
                .verifyScreenVisible()
                .verifyToolbarTitle(R.string.recipes_management_title)
                .addRootLocation("Apéritifs")
                .verifyLocationDisplayed("Apéritifs")

            EspressoWaitUtils.waitUntil(
                failureMessage = "La catégorie de recette doit être persistée dans Room"
            ) {
                runBlocking {
                    dbRule.database.locationDao().getAllSync()
                        .any { it.name == "Apéritifs" && it.type == LocationType.RECIPE }
                }
            }

            val saved = runBlocking {
                dbRule.database.locationDao().getAllSync().first { it.name == "Apéritifs" }
            }
            assertThat(saved.type).isEqualTo(LocationType.RECIPE)
            assertThat(saved.parentId).isNull()
        }
    }
}
