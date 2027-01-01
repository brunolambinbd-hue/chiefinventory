package com.chefinventory.app.ui.actvity.robot

import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.ImportRecipePacksActivity] instrumented tests.
 */
class ImportRecipePacksActivityRobot : ScreenRobot() {

    fun verifyAllPacksVisible(): ImportRecipePacksActivityRobot {
        waitUntilDisplayed(R.id.tvPackBeTitle)
        checkDisplayed(R.id.btnImportBe)
        checkDisplayed(R.id.tvPackItTitle)
        checkDisplayed(R.id.btnImportIt)
        scrollToAndTapCheckVisible(R.id.btnImportFr)
        return this
    }

    fun tapImportBelgium(): ImportRecipePacksActivityRobot {
        scrollToAndTap(R.id.btnImportBe)
        return this
    }

    private fun scrollToAndTapCheckVisible(viewId: Int) {
        androidx.test.espresso.Espresso.onView(androidx.test.espresso.matcher.ViewMatchers.withId(viewId))
            .perform(androidx.test.espresso.action.ViewActions.scrollTo())
        checkDisplayed(viewId)
    }
}
