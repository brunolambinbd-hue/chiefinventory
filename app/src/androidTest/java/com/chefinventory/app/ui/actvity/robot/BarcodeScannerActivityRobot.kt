package com.chefinventory.app.ui.actvity.robot

import android.content.Context
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.action.ViewActions.closeSoftKeyboard
import androidx.test.espresso.action.ViewActions.replaceText
import androidx.test.espresso.matcher.RootMatchers.isDialog
import androidx.test.espresso.matcher.ViewMatchers.withId
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.BarcodeScannerActivity] instrumented tests.
 */
class BarcodeScannerActivityRobot(private val context: Context) : ScreenRobot() {

    fun verifyScannerHudVisible(): BarcodeScannerActivityRobot {
        waitUntilDisplayed(R.id.tv_scanner_title)
        checkDisplayed(R.id.btn_close_scanner)
        checkDisplayed(R.id.btn_toggle_torch)
        checkDisplayed(R.id.view_scan_reticle)
        checkDisplayed(R.id.tv_scan_status)
        checkDisplayed(R.id.pb_scan_confidence)
        checkDisplayed(R.id.btn_manual_entry)
        return this
    }

    fun verifyTitle(expectedTitle: String): BarcodeScannerActivityRobot {
        waitUntilText(R.id.tv_scanner_title, expectedTitle)
        return this
    }

    fun verifyTorchLabel(enabled: Boolean): BarcodeScannerActivityRobot {
        val expected = context.getString(
            if (enabled) R.string.barcode_scanner_torch_on else R.string.barcode_scanner_torch_off
        )
        waitUntilText(R.id.btn_toggle_torch, expected)
        return this
    }

    fun tapToggleTorch(): BarcodeScannerActivityRobot {
        tap(R.id.btn_toggle_torch)
        return this
    }

    fun tapClose(): BarcodeScannerActivityRobot {
        tap(R.id.btn_close_scanner)
        return this
    }

    fun tapManualEntry(): BarcodeScannerActivityRobot {
        tap(R.id.btn_manual_entry)
        waitUntilDisplayed(R.id.et_manual_barcode)
        return this
    }

    fun submitManualBarcode(barcode: String): BarcodeScannerActivityRobot {
        onView(withId(R.id.et_manual_barcode))
            .inRoot(isDialog())
            .perform(replaceText(barcode), closeSoftKeyboard())
        onView(withId(android.R.id.button1))
            .inRoot(isDialog())
            .perform(click())
        return this
    }
}
