package com.chefinventory.app.ui.actvity

import android.content.ClipboardManager
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.CrashActivityRobot
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés inter-processus (UI Automator) de [CrashActivity] (`android:process=":crash"`).
 */
@RunWith(AndroidJUnit4::class)
class CrashActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = false)

    @Test
    fun crashDetails_displayedInIsolatedProcess() {
        val sampleTrace = "IllegalStateException: Instrumented crash sample"
        val robot = CrashActivityRobot(dbRule.context)

        try {
            dbRule.context.startActivity(CrashActivity.createIntent(dbRule.context, sampleTrace))
            robot
                .waitUntilCrashScreenVisible()
                .verifyDetailsContain(sampleTrace)
        } finally {
            robot.pressHome()
        }
    }

    @Test
    fun copyAndRestartButtons_copyTraceAndRelaunchMain() {
        val sampleTrace = "OutOfMemoryError: Clipboard and restart check"
        val robot = CrashActivityRobot(dbRule.context)

        try {
            dbRule.context.startActivity(CrashActivity.createIntent(dbRule.context, sampleTrace))
            robot
                .waitUntilCrashScreenVisible()
                .verifyDetailsContain(sampleTrace)
                .tapCopy()
                .tapRestartAndWaitForMain()

            // Une fois MainActivity focalisée dans le processus principal, la lecture du presse-papiers est autorisée
            var copiedText: String? = null
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                val clipboard = dbRule.context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                copiedText = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
            }
            assertThat(copiedText).isEqualTo(sampleTrace)
        } finally {
            robot.pressHome()
        }
    }
}
