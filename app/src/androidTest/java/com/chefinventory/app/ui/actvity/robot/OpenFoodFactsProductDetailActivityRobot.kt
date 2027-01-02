package com.chefinventory.app.ui.actvity.robot

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.OpenFoodFactsProductDetailActivity]
 * instrumented tests.
 */
class OpenFoodFactsProductDetailActivityRobot : ScreenRobot() {

    fun verifyProductName(expectedName: String): OpenFoodFactsProductDetailActivityRobot {
        waitUntilText(R.id.tv_product_name, expectedName)
        return this
    }

    fun verifyNotFoundMessageContains(substring: String): OpenFoodFactsProductDetailActivityRobot {
        waitUntilTextContains(R.id.tv_not_found_message, substring)
        return this
    }

    fun tapLinkExistingIngredient(): OpenFoodFactsProductDetailActivityRobot {
        scrollToAndTap(R.id.btn_link_existing_ingredient)
        return this
    }

    fun verifyPickerDialogVisibleWithIngredient(labelSubstring: String): OpenFoodFactsProductDetailActivityRobot {
        waitUntilMatcher(withText(R.string.off_detail_link_dialog_title))
        waitUntilMatcher(withText(org.hamcrest.Matchers.containsString(labelSubstring)))
        return this
    }

    fun dismissCancelDialog(): OpenFoodFactsProductDetailActivityRobot {
        onView(withText(android.R.string.cancel)).perform(androidx.test.espresso.action.ViewActions.click())
        return this
    }
}
