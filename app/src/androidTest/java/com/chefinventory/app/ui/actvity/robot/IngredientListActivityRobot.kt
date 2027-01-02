package com.chefinventory.app.ui.actvity.robot

import android.view.View
import androidx.annotation.IdRes
import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot
import com.google.android.material.tabs.TabLayout
import org.hamcrest.Matcher

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.IngredientListActivity]
 * instrumented tests.
 */
class IngredientListActivityRobot : ScreenRobot() {

    fun verifyScreenVisible(): IngredientListActivityRobot {
        waitUntilDisplayed(R.id.et_search_ingredient)
        checkDisplayed(R.id.rv_ingredient_list)
        checkDisplayed(R.id.fab_add_ingredient)
        return this
    }

    fun verifyIngredientDisplayed(name: String): IngredientListActivityRobot {
        waitUntilMatcher(withText(name))
        return this
    }

    fun verifyIngredientNotDisplayed(name: String): IngredientListActivityRobot {
        waitUntilDoesNotExist(withText(name))
        return this
    }

    fun search(query: String): IngredientListActivityRobot {
        replaceInputText(R.id.et_search_ingredient, query)
        return this
    }

    fun selectLocationTab(position: Int): IngredientListActivityRobot {
        onView(withId(R.id.tab_location_filter)).perform(selectTabAtPosition(position))
        return this
    }

    fun tapChipWithText(label: String): IngredientListActivityRobot {
        waitUntilMatcher(withText(label))
        onView(withText(label)).perform(click())
        return this
    }

    fun tapQuickIncrementAt(position: Int): IngredientListActivityRobot {
        onView(withId(R.id.rv_ingredient_list)).perform(
            RecyclerViewActions.actionOnItemAtPosition<RecyclerView.ViewHolder>(
                position,
                clickChildViewWithId(R.id.btnQuickIncrement)
            )
        )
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

    private fun clickChildViewWithId(@IdRes childId: Int): ViewAction = object : ViewAction {
        override fun getConstraints(): Matcher<View> = isAssignableFrom(View::class.java)
        override fun getDescription(): String = "Click on child view $childId"
        override fun perform(uiController: UiController, view: View) {
            view.findViewById<View>(childId)?.performClick()
        }
    }
}
