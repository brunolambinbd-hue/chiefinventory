package com.chefinventory.app.ui.actvity

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.R
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.FullScreenImageActivityRobot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso) de [FullScreenImageActivity] utilisant [FullScreenImageActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class FullScreenImageActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = false)

    @Test
    fun productOverlay_displaysAllInfoAndSurvivesRecreate() {
        val intent = FullScreenImageActivity.createProductIntent(
            context = dbRule.context,
            imageUri = "file:///android_asset/test_image.jpg",
            title = "Lait Bio",
            brand = "Lactel",
            quantity = "6 L",
            location = "Frigo",
            category = "Crémerie",
            barcode = "3596200056116",
            nutriScore = "B",
            isOrganic = true,
            description = "Lait demi-écrémé pasteurisé"
        )
        val robot = FullScreenImageActivityRobot()

        ActivityScenario.launch<FullScreenImageActivity>(intent).use { scenario ->
            robot
                .verifyImageDisplayed()
                .verifyOverlayVisible(true)
                .verifyTitle("Lait Bio")
                .verifyFieldContains(R.id.image_info_brand, "Lactel")
                .verifyFieldContains(R.id.image_info_quantity, "6 L")
                .verifyFieldContains(R.id.image_info_location, "Frigo")
                .verifyFieldContains(R.id.image_info_barcode, "3596200056116")

            scenario.recreate()
            robot
                .verifyOverlayVisible(true)
                .verifyTitle("Lait Bio")
                .verifyFieldContains(R.id.image_info_brand, "Lactel")
        }
    }

    @Test
    fun emptyFields_areHiddenAndImageTapTogglesOverlay() {
        val intent = FullScreenImageActivity.createProductIntent(
            context = dbRule.context,
            imageUri = "file:///android_asset/test_image.jpg",
            title = "Farine"
        )
        val robot = FullScreenImageActivityRobot()

        ActivityScenario.launch<FullScreenImageActivity>(intent).use {
            robot
                .verifyImageDisplayed()
                .verifyOverlayVisible(true)
                .verifyTitle("Farine")
                .verifyFieldHidden(R.id.image_info_brand)
                .verifyFieldHidden(R.id.image_info_description)
                .tapImage()
                .verifyOverlayVisible(false)
                .tapImage()
                .verifyOverlayVisible(true)
        }
    }
}
