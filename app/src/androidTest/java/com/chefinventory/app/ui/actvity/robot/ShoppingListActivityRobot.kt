package com.chefinventory.app.ui.actvity.robot

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot
import org.hamcrest.Matchers.containsString

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.ShoppingListActivity] instrumented tests.
 */
class ShoppingListActivityRobot : ScreenRobot() {

    fun verifyEmptyStateVisible(): ShoppingListActivityRobot {
        waitUntilDisplayed(R.id.tvEmptyState)
        return this
    }

    fun verifyItemDisplayed(substring: String): ShoppingListActivityRobot {
        waitUntilDisplayed(R.id.rvShoppingList)
        waitUntilMatcher(withText(containsString(substring)))
        return this
    }

    fun tapItemName(substring: String): ShoppingListActivityRobot {
        onView(withText(containsString(substring))).perform(click())
        return this
    }
}
