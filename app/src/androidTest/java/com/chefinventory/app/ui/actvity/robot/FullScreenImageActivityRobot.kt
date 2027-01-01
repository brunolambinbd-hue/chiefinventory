package com.chefinventory.app.ui.actvity.robot

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot
import org.hamcrest.Matchers.not

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.FullScreenImageActivity] instrumented tests.
 */
class FullScreenImageActivityRobot : ScreenRobot() {

    fun verifyImageDisplayed(): FullScreenImageActivityRobot {
        waitUntilDisplayed(R.id.full_screen_image_view)
        return this
    }

    fun verifyTitle(expectedTitle: String): FullScreenImageActivityRobot {
        waitUntilText(R.id.image_info_title, expectedTitle)
        return this
    }

    fun verifyFieldContains(viewId: Int, substring: String): FullScreenImageActivityRobot {
        waitUntilTextContains(viewId, substring)
        return this
    }

    fun verifyFieldHidden(viewId: Int): FullScreenImageActivityRobot {
        onView(withId(viewId)).check(matches(not(isDisplayed())))
        return this
    }

    fun verifyOverlayVisible(visible: Boolean): FullScreenImageActivityRobot {
        if (visible) {
            waitUntilDisplayed(R.id.info_scroll_view)
        } else {
            onView(withId(R.id.info_scroll_view)).check(matches(not(isDisplayed())))
        }
        return this
    }

    fun tapImage(): FullScreenImageActivityRobot {
        tap(R.id.full_screen_image_view)
        return this
    }
}
