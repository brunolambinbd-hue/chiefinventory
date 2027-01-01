package com.chefinventory.app.ui.actvity

import android.app.Activity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chefinventory.app.R
import com.chefinventory.app.testing.InMemoryDatabaseRule
import com.chefinventory.app.ui.actvity.robot.BarcodeScannerActivityRobot
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests instrumentés (Espresso) de [BarcodeScannerActivity] utilisant [BarcodeScannerActivityRobot].
 *
 * `skipCameraStartForTests = true` neutralise l'accès matériel CameraX afin d'exécuter les tests
 * de rendu réel, boîte de dialogue de saisie manuelle et cycle de vie de manière 100 % déterministe
 * sur émulateur headless/ATD.
 */
@RunWith(AndroidJUnit4::class)
class BarcodeScannerActivityInstrumentedTest {

    @get:Rule
    val dbRule = InMemoryDatabaseRule(seedDefaultLocations = false)

    @Before
    fun setUp() {
        BarcodeScannerActivity.skipCameraStartForTests = true
    }

    @After
    fun tearDown() {
        BarcodeScannerActivity.resetTestHooks()
    }

    @Test
    fun resultMode_displaysHudTogglesTorchAndSurvivesRecreate() {
        val robot = BarcodeScannerActivityRobot(dbRule.context)
        val intent = BarcodeScannerActivity.createResultIntent(dbRule.context)

        ActivityScenario.launch<BarcodeScannerActivity>(intent).use { scenario ->
            robot
                .verifyScannerHudVisible()
                .verifyTitle(dbRule.context.getString(R.string.barcode_scanner_title))
                .verifyTorchLabel(enabled = false)
                .tapToggleTorch()
                .verifyTorchLabel(enabled = true)

            scenario.recreate()
            robot
                .verifyScannerHudVisible()
                .verifyTitle(dbRule.context.getString(R.string.barcode_scanner_title))
        }
    }

    @Test
    fun manualEntryDialog_returnsNormalizedBarcodeAsActivityResult() {
        val robot = BarcodeScannerActivityRobot(dbRule.context)
        val intent = BarcodeScannerActivity.createResultIntent(dbRule.context)

        ActivityScenario.launchActivityForResult<BarcodeScannerActivity>(intent).use { scenario ->
            robot
                .verifyScannerHudVisible()
                .tapManualEntry()
                .submitManualBarcode("3596-2000-56116")

            val result = scenario.result
            assertThat(result.resultCode).isEqualTo(Activity.RESULT_OK)
            assertThat(result.resultData?.getStringExtra(BarcodeScannerActivity.EXTRA_SCANNED_BARCODE))
                .isEqualTo("3596200056116")
        }
    }

    @Test
    fun closeButton_finishesWithResultCanceled() {
        val robot = BarcodeScannerActivityRobot(dbRule.context)
        val intent = BarcodeScannerActivity.createResultIntent(dbRule.context)

        ActivityScenario.launchActivityForResult<BarcodeScannerActivity>(intent).use { scenario ->
            robot
                .verifyScannerHudVisible()
                .tapClose()

            assertThat(scenario.result.resultCode).isEqualTo(Activity.RESULT_CANCELED)
        }
    }

    @Test
    fun homeScanEntryMode_displaysEntryHeaderTitle() {
        val robot = BarcodeScannerActivityRobot(dbRule.context)
        val intent = BarcodeScannerActivity.createHomeScanIntent(dbRule.context, isEntryMode = true)

        ActivityScenario.launch<BarcodeScannerActivity>(intent).use {
            robot
                .verifyScannerHudVisible()
                .verifyTitle(dbRule.context.getString(R.string.barcode_scanner_mode_entry))
        }
    }
}
