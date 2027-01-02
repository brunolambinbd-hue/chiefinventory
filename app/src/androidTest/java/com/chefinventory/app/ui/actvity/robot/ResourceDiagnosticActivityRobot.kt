package com.chefinventory.app.ui.actvity.robot

import androidx.test.espresso.matcher.ViewMatchers.withText
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.ResourceDiagnosticActivity] instrumented tests.
 */
class ResourceDiagnosticActivityRobot : ScreenRobot() {

    fun verifyScreenVisible(): ResourceDiagnosticActivityRobot {
        waitUntilDisplayed(R.id.tvDiagnosticSummaryTitle)
        checkDisplayed(R.id.tvDiagnosticSummaryDetail)
        checkDisplayed(R.id.btnCopyReport)
        return this
    }

    fun verifySummaryTitle(expectedTitle: String): ResourceDiagnosticActivityRobot {
        waitUntilText(R.id.tvDiagnosticSummaryTitle, expectedTitle)
        return this
    }

    fun verifyIssueDisplayed(resourceName: String): ResourceDiagnosticActivityRobot {
        waitUntilMatcher(withText(resourceName))
        return this
    }

    fun tapCopyReport(): ResourceDiagnosticActivityRobot {
        tap(R.id.btnCopyReport)
        return this
    }
}
