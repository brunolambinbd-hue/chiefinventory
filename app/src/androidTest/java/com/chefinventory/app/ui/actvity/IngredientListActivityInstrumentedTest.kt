package com.chefinventory.app.ui.actvity

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.testing.EspressoWaitUtils
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.IngredientListActivityRobot
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [IngredientListActivity]
 * utilisant [InMemoryDatabaseRule] et [IngredientListActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class IngredientListActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = true)

    private var surgeleId: Long = 0L

    @Before
    fun seedRoomIngredients() {
        runBlocking {
            val allLocations = dbRule.database.locationDao().getAllSync()
            val frigoLoc = allLocations.first { it.name.equals("Frigo", ignoreCase = true) }
            val surgeleLoc = allLocations.first {
                it.name.contains("Surg", ignoreCase = true) || it.name.contains("Cong", ignoreCase = true)
            }
            surgeleId = surgeleLoc.id

            dbRule.database.locationDao().insert(
                Location(
                    id = 50L,
                    name = "Tiroir Légumes",
                    parentId = surgeleLoc.id,
                    type = LocationType.INGREDIENT
                )
            )

            dbRule.database.ingredientDao().insert(
                Ingredient(name = "Beurre doux", quantity = 2.0, unit = "pièce", locationId = frigoLoc.id)
            )
            dbRule.database.ingredientDao().insert(
                Ingredient(name = "Haricots verts", quantity = 3.0, unit = "sac", locationId = 50L)
            )
        }
    }

    @Test
    fun tabsDrawerChipAndSearch_filterRealRoomStockAndSurviveRecreate() {
        val robot = IngredientListActivityRobot()

        ActivityScenario.launch<IngredientListActivity>(
            IngredientListActivity.createIntent(dbRule.context)
        ).use { scenario ->
            robot
                .verifyScreenVisible()
                .verifyIngredientDisplayed("Beurre doux")
                .verifyIngredientDisplayed("Haricots verts")
                .selectLocationTab(3) // Surgélateur
                .verifyIngredientDisplayed("Haricots verts")
                .verifyIngredientNotDisplayed("Beurre doux")
                .tapChipWithText("Tiroir Légumes (1)")
                .verifyIngredientDisplayed("Haricots verts")
                .selectLocationTab(0) // Tout
                .search("beurre")
                .verifyIngredientDisplayed("Beurre doux")
                .verifyIngredientNotDisplayed("Haricots verts")

            scenario.recreate()
            robot
                .verifyScreenVisible()
                .verifyIngredientDisplayed("Beurre doux")
        }
    }

    @Test
    fun quickIncrementAndFocusedMode_persistQuantityUpdateInRoom() {
        val robot = IngredientListActivityRobot()

        ActivityScenario.launch<IngredientListActivity>(
            IngredientListActivity.createIntent(dbRule.context, surgeleId, "Surgélateur")
        ).use {
            robot
                .verifyScreenVisible()
                .verifyIngredientDisplayed("Haricots verts")
                .verifyIngredientNotDisplayed("Beurre doux")
                .tapQuickIncrementAt(0)

            EspressoWaitUtils.waitUntil(
                failureMessage = "L'incrément rapide doit persister la nouvelle quantité dans Room"
            ) {
                runBlocking {
                    dbRule.database.ingredientDao().getByName("Haricots verts")?.quantity == 4.0
                }
            }

            val updated = runBlocking {
                dbRule.database.ingredientDao().getByName("Haricots verts")
            }
            assertThat(updated?.quantity).isEqualTo(4.0)
        }
    }
}
