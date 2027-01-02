package com.chefinventory.app.ui.actvity.robot

import android.view.View
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot
import com.google.android.material.tabs.TabLayout
import org.hamcrest.Matcher

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.MatchRecipeInventoryActivity]
 * instrumented tests.
 */
class MatchRecipeInventoryActivityRobot : ScreenRobot() {

    fun verifyScreenVisible(): MatchRecipeInventoryActivityRobot {
        waitUntilDisplayed(R.id.etMatchSearch)
        checkDisplayed(R.id.tabCourseFilter)
        waitUntilDisplayed(R.id.tvMatchCountHeader)
        return this
    }

    fun verifyRecipeDisplayed(title: String): MatchRecipeInventoryActivityRobot {
        waitUntilMatcher(withText(title))
        return this
    }

    fun verifyRecipeNotDisplayed(title: String): MatchRecipeInventoryActivityRobot {
        waitUntilDoesNotExist(withText(title))
        return this
    }

    fun search(query: String): MatchRecipeInventoryActivityRobot {
        replaceInputText(R.id.etMatchSearch, query)
        return this
    }

    fun selectCourseTab(position: Int): MatchRecipeInventoryActivityRobot {
        onView(withId(R.id.tabCourseFilter)).perform(selectTabAtPosition(position))
        return this
    }

    fun tapRecipeAt(position: Int): MatchRecipeInventoryActivityRobot {
        tapRecyclerItemAt(R.id.rvMatchRecipes, position)
        return this
    }

    private fun selectTabAtPosition(tabIndex: Int): ViewAction = object : ViewAction {
        override fun getConstraints(): Matcher<View> = isAssignableFrom(TabLayout::class.java)
        override fun getDescription(): String = "Select TabLayout tab at index $tabIndex"
        override fun perform(uiController: UiController, view: View) {
            val tabLayout = view as TabLayout
            val tab = tabLayout.getTabAt(tabIndex)
                ?: throw AssertionError("Tab $tabIndex not found in TabLayout")
            tab.select()
        }
    }
}
