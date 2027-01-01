package com.chefinventory.app.testing

import android.view.View
import androidx.annotation.IdRes
import androidx.recyclerview.widget.RecyclerView
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.action.ViewActions.scrollTo
import androidx.test.espresso.assertion.ViewAssertions.doesNotExist
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.contrib.RecyclerViewActions
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.matcher.ViewMatchers.withText
import org.hamcrest.Matcher
import org.hamcrest.Matchers.containsString

/**
 * Base class implementing the Robot Pattern for View-based instrumented UI tests.
 *
 * Subclasses expose domain-level screen actions and assertions while hiding Espresso
 * view matchers and synchronization details.
 */
abstract class ScreenRobot {

    protected fun waitUntilDisplayed(
        @IdRes viewId: Int,
        timeoutMs: Long = EspressoWaitUtils.DEFAULT_TIMEOUT_MS
    ) {
        EspressoWaitUtils.waitUntilView(withId(viewId), matches(isDisplayed()), timeoutMs)
    }

    protected fun waitUntilText(
        @IdRes viewId: Int,
        expectedText: String,
        timeoutMs: Long = EspressoWaitUtils.DEFAULT_TIMEOUT_MS
    ) {
        EspressoWaitUtils.waitUntilView(withId(viewId), matches(withText(expectedText)), timeoutMs)
    }

    protected fun waitUntilTextContains(
        @IdRes viewId: Int,
        substring: String,
        timeoutMs: Long = EspressoWaitUtils.DEFAULT_TIMEOUT_MS
    ) {
        EspressoWaitUtils.waitUntilView(withId(viewId), matches(withText(containsString(substring))), timeoutMs)
    }

    protected fun waitUntilMatcher(
        matcher: Matcher<View>,
        timeoutMs: Long = EspressoWaitUtils.DEFAULT_TIMEOUT_MS
    ) {
        EspressoWaitUtils.waitUntilView(matcher, matches(isDisplayed()), timeoutMs)
    }

    protected fun waitUntilDoesNotExist(
        matcher: Matcher<View>,
        timeoutMs: Long = EspressoWaitUtils.DEFAULT_TIMEOUT_MS
    ) {
        EspressoWaitUtils.waitUntilView(matcher, doesNotExist(), timeoutMs)
    }

    protected fun checkDisplayed(@IdRes viewId: Int) {
        onView(withId(viewId)).check(matches(isDisplayed()))
    }

    protected fun checkText(@IdRes viewId: Int, expectedText: String) {
        onView(withId(viewId)).check(matches(withText(expectedText)))
    }

    protected fun tap(@IdRes viewId: Int) {
        onView(withId(viewId)).perform(click())
    }

    protected fun scrollToAndTap(@IdRes viewId: Int) {
        onView(withId(viewId)).perform(scrollTo(), click())
    }

    protected fun replaceInputText(@IdRes viewId: Int, text: String) {
        onView(withId(viewId)).perform(replaceText(text), closeSoftKeyboard())
    }

    protected fun tapRecyclerItemAt(@IdRes recyclerViewId: Int, position: Int) {
        onView(withId(recyclerViewId)).perform(
            RecyclerViewActions.actionOnItemAtPosition<RecyclerView.ViewHolder>(position, click())
        )
    }
}
