package com.chefinventory.app.ui.actvity

import android.app.Activity
import android.app.Instrumentation
import androidx.test.core.app.ActivityScenario
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.BuildConfig
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.BackupActivityRobot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso) de [BackupActivity] utilisant [BackupActivityRobot].
 */
@RunWith(AndroidJUnit4::class)
class BackupActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = false)

    @Test
    fun controlsAndVersionInfo_displayedAndSurviveRecreate() {
        val robot = BackupActivityRobot()
        ActivityScenario.launch<BackupActivity>(
            BackupActivity.createIntent(dbRule.context)
        ).use { scenario ->
            robot
                .verifyScreenVisible()
                .verifyVersionContains(BuildConfig.VERSION_NAME)

            scenario.recreate()
            robot
                .verifyScreenVisible()
                .verifyVersionContains(BuildConfig.VERSION_NAME)
        }
    }

    @Test
    fun tappingDiagnostic_launchesResourceDiagnosticActivity() {
        val robot = BackupActivityRobot()
        Intents.init()
        try {
            Intents.intending(hasComponent(ResourceDiagnosticActivity::class.java.name))
                .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, null))

            ActivityScenario.launch<BackupActivity>(
                BackupActivity.createIntent(dbRule.context)
            ).use {
                robot
                    .verifyScreenVisible()
                    .tapDiagnostic()

                Intents.intended(hasComponent(ResourceDiagnosticActivity::class.java.name))
            }
        } finally {
            Intents.release()
        }
    }
}
