package com.chefinventory.app.ui.actvity.robot

import androidx.annotation.StringRes
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.Visibility
import androidx.test.espresso.matcher.ViewMatchers.withEffectiveVisibility
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.SetupInventoryActivity]
 * instrumented tests.
 */
class SetupInventoryActivityRobot : ScreenRobot() {

    fun verifyXmlImportOnlyScreenVisible(): SetupInventoryActivityRobot {
        waitUntilDisplayed(R.id.btnImportXml)
        checkDisplayed(R.id.tvImportXmlHint)
        onView(withId(R.id.rvCatalog)).check(matches(withEffectiveVisibility(Visibility.GONE)))
        onView(withId(R.id.tabLocations)).check(matches(withEffectiveVisibility(Visibility.GONE)))
        onView(withId(R.id.llBottomAction)).check(matches(withEffectiveVisibility(Visibility.GONE)))
        return this
    }

    fun verifyToolbarTitle(@StringRes titleResId: Int): SetupInventoryActivityRobot {
        waitUntilMatcher(withText(titleResId))
        return this
    }

    fun verifyDialogTitle(@StringRes titleResId: Int): SetupInventoryActivityRobot {
        waitUntilMatcher(withText(titleResId))
        return this
    }

    fun dismissOkDialog(): SetupInventoryActivityRobot {
        onView(withText(android.R.string.ok)).perform(click())
        return this
    }
}
