package com.chefinventory.app.testing

import android.os.SystemClock
import android.view.View
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.NoMatchingViewException
import androidx.test.espresso.ViewAssertion
import androidx.test.espresso.assertion.ViewAssertions.matches
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import androidx.test.platform.app.InstrumentationRegistry
import org.hamcrest.Matcher

/**
 * Deterministic polling helpers for asynchronous Activity / Room / Coroutine UI states,
 * avoiding arbitrary `Thread.sleep` calls as recommended by Android testing stability guidance.
 */
object EspressoWaitUtils {

    const val DEFAULT_TIMEOUT_MS: Long = 5_000L
    private const val POLL_INTERVAL_MS: Long = 50L

    /**
     * Polls until [matcher] satisfies [assertion], throwing the last [AssertionError] or
     * [NoMatchingViewException] if [timeoutMs] elapses.
     */
    fun waitUntilView(
        matcher: Matcher<View>,
        assertion: ViewAssertion = matches(isDisplayed()),
        timeoutMs: Long = DEFAULT_TIMEOUT_MS
    ) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        var lastError: Throwable? = null
        while (SystemClock.elapsedRealtime() < deadline) {
            try {
                onView(matcher).check(assertion)
                return
            } catch (e: AssertionError) {
                lastError = e
            } catch (e: NoMatchingViewException) {
                lastError = e
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            SystemClock.sleep(POLL_INTERVAL_MS)
        }
        // Final attempt to surface an accurate Espresso failure message
        try {
            onView(matcher).check(assertion)
        } catch (finalError: Throwable) {
            throw finalError.apply {
                if (lastError != null && lastError !== this) {
                    addSuppressed(lastError)
                }
            }
        }
    }

    /**
     * Polls an arbitrary boolean [condition] until it returns `true` or [timeoutMs] elapses.
     */
    fun waitUntil(
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        failureMessage: String = "Condition was not satisfied within ${timeoutMs}ms",
        condition: () -> Boolean
    ) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            SystemClock.sleep(POLL_INTERVAL_MS)
        }
        if (!condition()) {
            throw AssertionError(failureMessage)
        }
    }
}
