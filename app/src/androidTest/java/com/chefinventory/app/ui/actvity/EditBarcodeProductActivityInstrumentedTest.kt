package com.chefinventory.app.ui.actvity

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.testing.EspressoWaitUtils
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.EditBarcodeProductActivityRobot
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso + Room en mémoire) de [EditBarcodeProductActivity]
 * utilisant [InMemoryDatabaseRule] et [EditBarcodeProductActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class EditBarcodeProductActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = false)

    @Test
    fun createAndSaveProduct_persistsInRoomDatabase() {
        val robot = EditBarcodeProductActivityRobot()

        ActivityScenario.launch<EditBarcodeProductActivity>(
            EditBarcodeProductActivity.createIntent(dbRule.context)
        ).use {
            robot
                .verifyFormVisible()
                .fillProductForm(
                    barcode = "3596200056116",
                    name = "Lait Bio",
                    brand = "Lactel",
                    quantity = "1 L",
                    nutriScore = "b"
                )
                .tapSave()

            EspressoWaitUtils.waitUntil(
                failureMessage = "Le produit code-barres doit être enregistré dans Room"
            ) {
                runBlocking {
                    dbRule.database.openFoodFactsDao().getProductByBarcode("3596200056116") != null
                }
            }

            val saved = runBlocking {
                dbRule.database.openFoodFactsDao().getProductByBarcode("3596200056116")
            }
            assertThat(saved?.productName).isEqualTo("Lait Bio")
            assertThat(saved?.brand).isEqualTo("Lactel")
            assertThat(saved?.nutriScore).isEqualTo("B")
        }
    }

    @Test
    fun existingBarcode_prefillsFormAndSurvivesRecreate() {
        runBlocking {
            dbRule.database.openFoodFactsDao().insertProduct(
                OpenFoodFactsProduct(
                    barcode = "5407007650477",
                    productName = "Beurre doux",
                    brand = "Ferme",
                    quantityStr = "250 g",
                    nutriScore = "D"
                )
            )
        }

        val robot = EditBarcodeProductActivityRobot()
        ActivityScenario.launch<EditBarcodeProductActivity>(
            EditBarcodeProductActivity.createIntent(dbRule.context, "5407007650477")
        ).use { scenario ->
            robot
                .verifyFormVisible()
                .verifyProductName("Beurre doux")

            scenario.recreate()
            robot
                .verifyFormVisible()
                .verifyProductName("Beurre doux")
        }
    }
}
