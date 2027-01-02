package com.chefinventory.app.ui.actvity.robot

import android.widget.EditText
import androidx.annotation.StringRes
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.LocationManagementActivity]
 * instrumented tests.
 */
class LocationManagementActivityRobot : ScreenRobot() {

    fun verifyScreenVisible(): LocationManagementActivityRobot {
        waitUntilDisplayed(R.id.rv_locations)
        checkDisplayed(R.id.fab_add_location)
        return this
    }

    fun verifyToolbarTitle(@StringRes titleResId: Int): LocationManagementActivityRobot {
        waitUntilMatcher(withText(titleResId))
        return this
    }

    fun verifyLocationDisplayed(name: String): LocationManagementActivityRobot {
        waitUntilMatcher(withText(name))
        return this
    }

    fun addRootLocation(name: String): LocationManagementActivityRobot {
        tap(R.id.fab_add_location)
        onView(isAssignableFrom(EditText::class.java)).perform(replaceText(name), closeSoftKeyboard())
        onView(withText(R.string.ajouter)).perform(click())
        return this
    }
}
