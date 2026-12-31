package com.chefinventory.app.ui.actvity

import android.app.Activity
import android.content.Context
import android.view.View
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BarcodeScannerActivityTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        BarcodeScannerActivity.skipCameraStartForTests = true
    }

    @After
    fun tearDown() {
        BarcodeScannerActivity.resetTestHooks()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun createIntents_configureResultAndHomeModesCorrectly() {
        val resultIntent = BarcodeScannerActivity.createResultIntent(context)
        assertThat(resultIntent.getStringExtra(BarcodeScannerActivity.EXTRA_HOME_SCAN_MODE)).isNull()

        val entryIntent = BarcodeScannerActivity.createHomeScanIntent(context, isEntryMode = true)
        assertThat(entryIntent.getStringExtra(BarcodeScannerActivity.EXTRA_HOME_SCAN_MODE))
            .isEqualTo(BarcodeScannerActivity.MODE_ENTRY)

        val exitIntent = BarcodeScannerActivity.createHomeScanIntent(context, isEntryMode = false)
        assertThat(exitIntent.getStringExtra(BarcodeScannerActivity.EXTRA_HOME_SCAN_MODE))
            .isEqualTo(BarcodeScannerActivity.MODE_EXIT)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun processDetectedBarcodes_filtersOutsideReticleAndConfirmsAfterThreeFrames() {
        val controller = Robolectric.buildActivity(
            BarcodeScannerActivity::class.java,
            BarcodeScannerActivity.createResultIntent(context)
        ).create().start().resume()
        val activity = controller.get()

        // Simule des coordonnées de viseur connues : [100..500] x [200..400]
        activity.binding.previewView.layout(0, 0, 600, 800)
        activity.binding.viewScanReticle.layout(100, 200, 500, 400)

        // Code-barres hors du viseur -> ignoré
        activity.processDetectedBarcodes(
            listOf(BarcodeScannerActivity.DetectedBarcode("3596200056116", centerX = 30, centerY = 50)),
            nowMs = 100L
        )
        assertThat(activity.binding.pbScanConfidence.progress).isEqualTo(0)
        assertThat(activity.binding.tvScanCandidate.visibility).isEqualTo(View.GONE)

        // 1re lecture dans le viseur -> 1/3
        activity.processDetectedBarcodes(
            listOf(BarcodeScannerActivity.DetectedBarcode("3596200056116", centerX = 300, centerY = 300)),
            nowMs = 200L
        )
        assertThat(activity.binding.pbScanConfidence.progress).isEqualTo(1)
        assertThat(activity.binding.tvScanCandidate.visibility).isEqualTo(View.VISIBLE)
        assertThat(activity.binding.tvScanCandidate.text.toString()).isEqualTo("3596200056116")
        assertThat(activity.isFinishing).isFalse()

        // 2e lecture concordante -> 2/3
        activity.processDetectedBarcodes(
            listOf(BarcodeScannerActivity.DetectedBarcode("3596200056116", centerX = 305, centerY = 305)),
            nowMs = 300L
        )
        assertThat(activity.binding.pbScanConfidence.progress).isEqualTo(2)
        assertThat(activity.isFinishing).isFalse()

        // 3e lecture concordante -> confirmé 3/3 et renvoie RESULT_OK
        activity.processDetectedBarcodes(
            listOf(BarcodeScannerActivity.DetectedBarcode("3596200056116", centerX = 298, centerY = 302)),
            nowMs = 400L
        )
        assertThat(activity.binding.pbScanConfidence.progress).isEqualTo(3)
        assertThat(activity.isFinishing).isTrue()

        val shadow = shadowOf(activity)
        assertThat(shadow.resultCode).isEqualTo(Activity.RESULT_OK)
        assertThat(shadow.resultIntent?.getStringExtra(BarcodeScannerActivity.EXTRA_SCANNED_BARCODE))
            .isEqualTo("3596200056116")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun homeScanMode_dispatchesToHomeHandlerAndDisplaysModeTitle() {
        var dispatchedBarcode: String? = null
        var dispatchedEntryMode: Boolean? = null
        BarcodeScannerActivity.homeScanDispatcher = { _, barcode, isEntry ->
            dispatchedBarcode = barcode
            dispatchedEntryMode = isEntry
        }

        val controller = Robolectric.buildActivity(
            BarcodeScannerActivity::class.java,
            BarcodeScannerActivity.createHomeScanIntent(context, isEntryMode = false)
        ).create().start().resume()
        val activity = controller.get()

        assertThat(activity.binding.tvScannerTitle.text.toString())
            .isEqualTo(activity.getString(R.string.barcode_scanner_mode_exit))

        activity.deliverConfirmedBarcode("5407-0076-50477")

        assertThat(dispatchedBarcode).isEqualTo("5407007650477")
        assertThat(dispatchedEntryMode).isFalse()
        assertThat(activity.isFinishing).isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun torchToggleAndInvalidChecksumHintAndManualEntry_workAsExpected() {
        val controller = Robolectric.buildActivity(
            BarcodeScannerActivity::class.java,
            BarcodeScannerActivity.createHomeScanIntent(context, isEntryMode = true)
        ).create().start().resume()
        val activity = controller.get()

        assertThat(activity.binding.tvScannerTitle.text.toString())
            .isEqualTo(activity.getString(R.string.barcode_scanner_mode_entry))

        // Bascule du flash
        assertThat(activity.isTorchEnabled).isFalse()
        activity.binding.btnToggleTorch.performClick()
        assertThat(activity.isTorchEnabled).isTrue()
        assertThat(activity.binding.btnToggleTorch.text.toString())
            .isEqualTo(activity.getString(R.string.barcode_scanner_torch_on))

        // Code à checksum invalide -> message d'aide sans progression
        activity.processDetectedBarcodes(
            listOf(BarcodeScannerActivity.DetectedBarcode("3596200056119", null, null)),
            nowMs = 100L
        )
        assertThat(activity.binding.pbScanConfidence.progress).isEqualTo(0)
        assertThat(activity.binding.tvScanStatus.text.toString())
            .isEqualTo(activity.getString(R.string.barcode_scanner_invalid_checksum_hint))

        // Saisie manuelle de secours
        var dispatchedCode: String? = null
        BarcodeScannerActivity.homeScanDispatcher = { _, code, _ -> dispatchedCode = code }

        val dialog = activity.showManualBarcodeDialog()
        val input = dialog.findViewById<EditText>(R.id.et_manual_barcode)
        assertThat(input).isNotNull()
        input!!.setText("2720150006308")
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(android.os.Looper.getMainLooper()).idle()

        assertThat(dispatchedCode).isEqualTo("2720150006308")
        assertThat(activity.isFinishing).isTrue()
        assertThat(shadowOf(activity).resultIntent?.getStringExtra(BarcodeScannerActivity.EXTRA_SCANNED_BARCODE))
            .isEqualTo("2720150006308")
    }
}
