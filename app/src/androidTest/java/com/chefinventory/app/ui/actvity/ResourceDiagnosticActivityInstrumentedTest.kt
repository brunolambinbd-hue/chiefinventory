package com.chefinventory.app.ui.actvity

import android.content.ClipboardManager
import android.content.Context
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.R
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.ResourceDiagnosticActivityRobot
import com.chefinventory.app.utils.DiagnosticReport
import com.chefinventory.app.utils.ResourceIssue
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso) de [ResourceDiagnosticActivity]
 * utilisant [InMemoryDatabaseRule] et [ResourceDiagnosticActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class ResourceDiagnosticActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = false)

    @After
    fun tearDown() {
        ResourceDiagnosticActivity.resetTestHooks()
    }

    @Test
    fun healthyResources_displayedAndSurviveRecreate() {
        val robot = ResourceDiagnosticActivityRobot()
        val okTitle = dbRule.context.getString(R.string.diagnostic_status_ok_title)

        ActivityScenario.launch<ResourceDiagnosticActivity>(
            ResourceDiagnosticActivity.createIntent(dbRule.context)
        ).use { scenario ->
            robot
                .verifyScreenVisible()
                .verifySummaryTitle(okTitle)

            scenario.recreate()
            robot
                .verifyScreenVisible()
                .verifySummaryTitle(okTitle)
        }
    }

    @Test
    fun unhealthyReport_displaysIssuesAndCopiesFormattedReport() {
        ResourceDiagnosticActivity.healthChecker = {
            DiagnosticReport(
                isHealthy = false,
                issues = listOf(
                    ResourceIssue("OCR", "step_start_verbs", "Missing dictionary", isCritical = true)
                ),
                checkedCount = 12
            )
        }

        val robot = ResourceDiagnosticActivityRobot()
        val issuesTitle = dbRule.context.getString(R.string.diagnostic_status_issues_title)

        ActivityScenario.launch<ResourceDiagnosticActivity>(
            ResourceDiagnosticActivity.createIntent(dbRule.context)
        ).use { scenario ->
            robot
                .verifyScreenVisible()
                .verifySummaryTitle(issuesTitle)
                .verifyIssueDisplayed("step_start_verbs")
                .tapCopyReport()

            scenario.onActivity { activity ->
                val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
                assertThat(clipText).contains("step_start_verbs")
                assertThat(clipText).contains("Missing dictionary")
            }
        }
    }
}
