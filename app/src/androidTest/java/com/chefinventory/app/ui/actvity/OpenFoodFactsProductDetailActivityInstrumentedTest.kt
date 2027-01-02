package com.chefinventory.app.ui.actvity

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.network.OpenFoodFactsApiClient
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.OpenFoodFactsProductDetailActivityRobot
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [OpenFoodFactsProductDetailActivity]
 * utilisant [InMemoryDatabaseRule] et [OpenFoodFactsProductDetailActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class OpenFoodFactsProductDetailActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = true)

    private var seededTaxonomyId: Long = 0L

    @Before
    fun seedRoomData() {
        OpenFoodFactsApiClient.baseUrlProvider = { "http://127.0.0.1:1" }
        runBlocking {
            dbRule.database.openFoodFactsDao().insertProduct(
                OpenFoodFactsProduct(
                    barcode = "3596200056116",
                    productName = "Skyr Nature Bio",
                    brand = "Ferme Bio",
                    quantityStr = "450 g",
                    nutriScore = "A",
                    isOrganic = true
                )
            )
            seededTaxonomyId = dbRule.database.openFoodFactsDao().insertTaxonomy(
                OpenFoodFactsTaxonomy(
                    cleanName = "tomates cerises",
                    category = "Fruits & Légumes",
                    synonyms = "tomate cerise"
                )
            )
            dbRule.database.ingredientDao().insert(
                Ingredient(name = "Skyr", quantity = 2.0, unit = "pot", locationId = 1L)
            )
        }
    }

    @Test
    fun barcodeProduct_displaysRoomDetailOpensLinkPickerAndSurvivesRecreate() {
        val robot = OpenFoodFactsProductDetailActivityRobot()

        ActivityScenario.launch<OpenFoodFactsProductDetailActivity>(
            OpenFoodFactsProductDetailActivity.createIntentForBarcode(dbRule.context, "3596200056116")
        ).use { scenario ->
            robot
                .verifyProductName("Skyr Nature Bio")
                .tapLinkExistingIngredient()
                .verifyPickerDialogVisibleWithIngredient("Skyr")
                .dismissCancelDialog()

            scenario.recreate()
            robot.verifyProductName("Skyr Nature Bio")
        }
    }

    @Test
    fun taxonomyAndUnknownVracBarcode_renderExpectedStates() {
        val robot = OpenFoodFactsProductDetailActivityRobot()

        ActivityScenario.launch<OpenFoodFactsProductDetailActivity>(
            OpenFoodFactsProductDetailActivity.createIntentForTaxonomy(
                dbRule.context,
                seededTaxonomyId,
                "tomates cerises",
                "Fruits & Légumes"
            )
        ).use {
            robot.verifyProductName("Tomates cerises")
        }

        ActivityScenario.launch<OpenFoodFactsProductDetailActivity>(
            OpenFoodFactsProductDetailActivity.createIntentForBarcode(dbRule.context, "2720150006308")
        ).use {
            robot.verifyNotFoundMessageContains("630")
        }
    }
}
