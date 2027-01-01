package com.chefinventory.app.ui.actvity

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.mlkit.vision.barcode.common.Barcode
import com.parabd.lib.traceability.CoveredRequirement
import com.parabd.lib.traceability.utils.BreadcrumbManager
import com.parabd.lib.traceability.utils.LogManager
import com.parabd.lib.traceability.utils.TdoAssertions
import com.parabd.lib.traceability.utils.TraceConstants
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests de logique pure (`companion object` et contrats d'Intent) de [BarcodeScannerActivity]
 * sans instancier le cycle de vie complet de l'Activity.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BarcodeScannerActivityLogicTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = false
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = null
        BarcodeScannerActivity.resetTestHooks()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun validateHomeScanMode_acceptsNullEntryAndExit() {
        assertThat(BarcodeScannerActivity.validateHomeScanMode(null)).isNull()
        assertThat(BarcodeScannerActivity.validateHomeScanMode(BarcodeScannerActivity.MODE_ENTRY))
            .isEqualTo(BarcodeScannerActivity.MODE_ENTRY)
        assertThat(BarcodeScannerActivity.validateHomeScanMode(BarcodeScannerActivity.MODE_EXIT))
            .isEqualTo(BarcodeScannerActivity.MODE_EXIT)
        assertThat(BreadcrumbManager.getBreadcrumbs()).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun validateHomeScanMode_rejectsInvalidOrBlankModeWithUnexpectedBreadcrumb() {
        val invalidError = assertThrows(IllegalStateException::class.java) {
            BarcodeScannerActivity.validateHomeScanMode("UNKNOWN")
        }
        assertThat(invalidError.message).isEqualTo("Invalid homeScanMode extra: UNKNOWN")
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.UNEXPECTED,
            "Invalid homeScanMode extra: UNKNOWN"
        )

        BreadcrumbManager.clear()
        val blankError = assertThrows(IllegalStateException::class.java) {
            BarcodeScannerActivity.validateHomeScanMode("")
        }
        assertThat(blankError.message).isEqualTo("Invalid homeScanMode extra: ")
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.UNEXPECTED,
            "Invalid homeScanMode extra: "
        )
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun createResultIntent_targetsActivityWithoutHomeScanMode() {
        val intent = BarcodeScannerActivity.createResultIntent(context)

        assertThat(intent.component?.className).isEqualTo(BarcodeScannerActivity::class.java.name)
        assertThat(intent.getStringExtra(BarcodeScannerActivity.EXTRA_HOME_SCAN_MODE)).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun createHomeScanIntent_setsModeAndNewTaskFlagOnlyForNonActivityContext() {
        val entryFromApp = BarcodeScannerActivity.createHomeScanIntent(context, isEntryMode = true)
        assertThat(entryFromApp.getStringExtra(BarcodeScannerActivity.EXTRA_HOME_SCAN_MODE))
            .isEqualTo(BarcodeScannerActivity.MODE_ENTRY)
        assertThat(entryFromApp.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
            .isEqualTo(Intent.FLAG_ACTIVITY_NEW_TASK)

        val exitFromApp = BarcodeScannerActivity.createHomeScanIntent(context, isEntryMode = false)
        assertThat(exitFromApp.getStringExtra(BarcodeScannerActivity.EXTRA_HOME_SCAN_MODE))
            .isEqualTo(BarcodeScannerActivity.MODE_EXIT)
        assertThat(exitFromApp.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
            .isEqualTo(Intent.FLAG_ACTIVITY_NEW_TASK)

        val mockActivity = mock<Activity>()
        val entryFromActivity = BarcodeScannerActivity.createHomeScanIntent(mockActivity, isEntryMode = true)
        assertThat(entryFromActivity.getStringExtra(BarcodeScannerActivity.EXTRA_HOME_SCAN_MODE))
            .isEqualTo(BarcodeScannerActivity.MODE_ENTRY)
        assertThat(entryFromActivity.flags and Intent.FLAG_ACTIVITY_NEW_TASK).isEqualTo(0)
    }

    @Test
    fun detectedBarcodeAndResetTestHooks_behaveAsExpected() {
        val first = BarcodeScannerActivity.DetectedBarcode("3596200056116", 120, 240)
        val copy = first.copy(centerX = 130)
        assertThat(first.rawValue).isEqualTo("3596200056116")
        assertThat(copy.centerX).isEqualTo(130)
        assertThat(copy.centerY).isEqualTo(240)
        assertThat(first).isNotEqualTo(copy)

        BarcodeScannerActivity.skipCameraStartForTests = true
        BarcodeScannerActivity.resetTestHooks()
        assertThat(BarcodeScannerActivity.skipCameraStartForTests).isFalse()
    }

    @Test
    fun resolveConfirmHapticConstant_returnsConfirmOnApi30PlusAndLongPressBelow() {
        assertThat(BarcodeScannerActivity.resolveConfirmHapticConstant(Build.VERSION_CODES.Q))
            .isEqualTo(HapticFeedbackConstants.LONG_PRESS)
        assertThat(BarcodeScannerActivity.resolveConfirmHapticConstant(Build.VERSION_CODES.R))
            .isEqualTo(HapticFeedbackConstants.CONFIRM)
        assertThat(BarcodeScannerActivity.resolveConfirmHapticConstant(Build.VERSION_CODES.UPSIDE_DOWN_CAKE))
            .isEqualTo(HapticFeedbackConstants.CONFIRM)
    }

    @Test
    fun mapMlKitBarcodes_filtersBlankOrNullAndMapsBoundingBoxes() {
        val nullValueBarcode = mock<Barcode>().apply {
            whenever(rawValue).thenReturn(null)
        }
        val blankValueBarcode = mock<Barcode>().apply {
            whenever(rawValue).thenReturn("   ")
        }
        val noBoxBarcode = mock<Barcode>().apply {
            whenever(rawValue).thenReturn(" 3596200056116 ")
            whenever(boundingBox).thenReturn(null)
        }
        val boxedBarcode = mock<Barcode>().apply {
            whenever(rawValue).thenReturn("5407007650477")
            whenever(boundingBox).thenReturn(Rect(100, 200, 300, 400))
        }

        val mapped = BarcodeScannerActivity.mapMlKitBarcodes(
            listOf(nullValueBarcode, blankValueBarcode, noBoxBarcode, boxedBarcode)
        )

        assertThat(mapped).containsExactly(
            BarcodeScannerActivity.DetectedBarcode("3596200056116", null, null),
            BarcodeScannerActivity.DetectedBarcode("5407007650477", 200, 300)
        ).inOrder()
    }
}
