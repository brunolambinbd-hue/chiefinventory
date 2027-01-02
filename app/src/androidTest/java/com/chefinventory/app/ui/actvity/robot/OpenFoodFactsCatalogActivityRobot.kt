package com.chefinventory.app.ui.actvity.robot

import android.view.KeyEvent
import android.view.View
import androidx.annotation.IdRes
import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.UiController
import androidx.test.espresso.ViewAction
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.pressKey
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot
import org.hamcrest.Matcher

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.OpenFoodFactsCatalogActivity]
 * instrumented tests.
 */
class OpenFoodFactsCatalogActivityRobot : ScreenRobot() {

    fun verifyScreenVisible(): OpenFoodFactsCatalogActivityRobot {
        waitUntilDisplayed(R.id.search_view)
        checkDisplayed(R.id.chip_group_categories)
        checkDisplayed(R.id.recycler_view_catalog)
        checkDisplayed(R.id.layout_alphabet_sidebar)
        return this
    }

    fun verifyItemDisplayed(name: String): OpenFoodFactsCatalogActivityRobot {
        waitUntilMatcher(withText(name))
        return this
    }

    fun verifyItemNotDisplayed(name: String): OpenFoodFactsCatalogActivityRobot {
        waitUntilDoesNotExist(withText(name))
        return this
    }

    fun tapCategoryChip(@IdRes chipId: Int): OpenFoodFactsCatalogActivityRobot {
        tap(chipId)
        return this
    }

    fun search(query: String): OpenFoodFactsCatalogActivityRobot {
        onView(withId(androidx.appcompat.R.id.search_src_text))
            .perform(replaceText(query), pressKey(KeyEvent.KEYCODE_ENTER), closeSoftKeyboard())
        return this
    }

    fun tapAddToPantryOnItemAt(position: Int): OpenFoodFactsCatalogActivityRobot {
        onView(withId(R.id.recycler_view_catalog)).perform(
            RecyclerViewActions.actionOnItemAtPosition<RecyclerView.ViewHolder>(
                position,
                clickChildViewWithId(R.id.btn_add_to_pantry)
            )
        )
        return this
    }

    private fun clickChildViewWithId(@IdRes childId: Int): ViewAction = object : ViewAction {
        override fun getConstraints(): Matcher<View> = isAssignableFrom(View::class.java)
        override fun getDescription(): String = "Click on a child view with id $childId"
        override fun perform(uiController: UiController, view: View) {
            view.findViewById<View>(childId)?.performClick()
        }
    }
}
