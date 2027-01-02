package com.chefinventory.app.ui.actvity

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import androidx.camera.core.TorchState
import androidx.camera.view.LifecycleCameraController
import androidx.lifecycle.MutableLiveData
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.utils.BarcodeConsensusTracker
import com.google.common.truth.Truth.assertThat
import com.google.mlkit.vision.barcode.BarcodeScanner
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
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * Tests UI locaux (Robolectric) de [BarcodeScannerActivity] :
 * viseur, consensus multi-frames, modes Entrée/Sortie, torche, saisie manuelle,
 * permissions caméra, résilience CameraX/ML Kit et journal de vol TraceabilityLib.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BarcodeScannerActivityUiTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = false
        context = ApplicationProvider.getApplicationContext()
        BarcodeScannerActivity.skipCameraStartForTests = true
    }

    @After
    fun tearDown() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = null
        BarcodeScannerActivity.resetTestHooks()
    }

    private fun launchResumed(
        intent: android.content.Intent = BarcodeScannerActivity.createResultIntent(context)
    ): BarcodeScannerActivity =
        Robolectric.buildActivity(BarcodeScannerActivity::class.java, intent)
            .create()
            .start()
            .resume()
            .get()

    @Test
    @CoveredRequirement("6.1.1.9")
    fun processDetectedBarcodes_filtersOutsideReticleConfirmsAfterThreeFramesAndIgnoresDuplicates() {
        val activity = launchResumed()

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
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            "Barcode delivered: 3596200056116 (mode=RESULT)"
        )

        // Lectures ultérieures après livraison -> ignorées sans second breadcrumb
        BreadcrumbManager.clear()
        activity.processDetectedBarcodes(
            listOf(BarcodeScannerActivity.DetectedBarcode("3596200056116", centerX = 300, centerY = 300)),
            nowMs = 500L
        )
        activity.deliverConfirmedBarcode("3596200056116")
        assertThat(BreadcrumbManager.getBreadcrumbs()).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun homeScanMode_exit_dispatchesToHomeHandlerAndDisplaysExitTitle() {
        var dispatchedBarcode: String? = null
        var dispatchedEntryMode: Boolean? = null
        BarcodeScannerActivity.homeScanDispatcher = { _, barcode, isEntry ->
            dispatchedBarcode = barcode
            dispatchedEntryMode = isEntry
        }

        val activity = launchResumed(
            BarcodeScannerActivity.createHomeScanIntent(context, isEntryMode = false)
        )

        assertThat(activity.binding.tvScannerTitle.text.toString())
            .isEqualTo(activity.getString(R.string.barcode_scanner_mode_exit))
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, "Scanner opened (mode=EXIT)")

        activity.deliverConfirmedBarcode("5407-0076-50477")

        assertThat(dispatchedBarcode).isEqualTo("5407007650477")
        assertThat(dispatchedEntryMode).isFalse()
        assertThat(activity.isFinishing).isTrue()
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            "Barcode delivered: 5407007650477 (mode=EXIT)"
        )
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun torchToggle_invalidChecksumHint_andManualEntry_workAsExpected() {
        val activity = launchResumed(
            BarcodeScannerActivity.createHomeScanIntent(context, isEntryMode = true)
        )

        assertThat(activity.binding.tvScannerTitle.text.toString())
            .isEqualTo(activity.getString(R.string.barcode_scanner_mode_entry))

        // Bascule du flash (ON puis OFF) sans contrôleur caméra actif -> trace [BRANCH_ALT]
        assertThat(activity.isTorchEnabled).isFalse()
        BreadcrumbManager.clear()
        activity.binding.btnToggleTorch.performClick()
        assertThat(activity.isTorchEnabled).isTrue()
        assertThat(activity.binding.btnToggleTorch.text.toString())
            .isEqualTo(activity.getString(R.string.barcode_scanner_torch_on))
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.BRANCH_ALT,
            "Torch toggle requested while cameraController is null"
        )

        activity.binding.btnToggleTorch.performClick()
        assertThat(activity.isTorchEnabled).isFalse()
        assertThat(activity.binding.btnToggleTorch.text.toString())
            .isEqualTo(activity.getString(R.string.barcode_scanner_torch_off))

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
        var dispatchedIsEntry: Boolean? = null
        BarcodeScannerActivity.homeScanDispatcher = { _, code, isEntry ->
            dispatchedCode = code
            dispatchedIsEntry = isEntry
        }

        val dialog = activity.showManualBarcodeDialog()
        val input = dialog.findViewById<EditText>(R.id.et_manual_barcode)
        assertThat(input).isNotNull()
        input!!.setText("2720150006308")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        assertThat(dispatchedCode).isEqualTo("2720150006308")
        assertThat(dispatchedIsEntry).isTrue()
        assertThat(activity.isFinishing).isTrue()
        assertThat(shadowOf(activity).resultIntent?.getStringExtra(BarcodeScannerActivity.EXTRA_SCANNED_BARCODE))
            .isEqualTo("2720150006308")
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.BRANCH_ALT, "Manual barcode entry dialog opened")
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, "Barcode delivered: 2720150006308 (mode=ENTRY)")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun invalidHomeScanMode_inIntent_throwsUnexpectedIllegalStateException() {
        val invalidIntent = BarcodeScannerActivity.createResultIntent(context).apply {
            putExtra(BarcodeScannerActivity.EXTRA_HOME_SCAN_MODE, "INVALID_MODE")
        }

        val thrown = assertThrows(IllegalStateException::class.java) {
            Robolectric.buildActivity(BarcodeScannerActivity::class.java, invalidIntent).create()
        }

        assertThat(thrown.message).contains("Invalid homeScanMode extra: INVALID_MODE")
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.UNEXPECTED, "Invalid homeScanMode extra: INVALID_MODE")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun startCamera_handlesRecoverableExceptionWithToast_andPropagatesFatalError() {
        val activity = launchResumed()

        // 1. Succès
        BreadcrumbManager.clear()
        activity.startCamera {}
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, "CameraX barcode analyzer started")

        // 2. Exception récupérable -> breadcrumb [RECOVERY] + Toast sans crasher
        BreadcrumbManager.clear()
        activity.startCamera { throw IllegalStateException("Camera hardware busy") }
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.RECOVERY,
            "CameraX initialization failed: Camera hardware busy"
        )
        assertThat(ShadowToast.getTextOfLatestToast()).contains("Camera hardware busy")

        // 2b. Exception sans message (e.message == null) -> utilise le fallbackMessage
        BreadcrumbManager.clear()
        activity.startCamera { throw IllegalStateException() }
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.RECOVERY,
            "CameraX initialization failed: CameraX init error"
        )

        // 3. Error JVM fatale -> doit propager (ne jamais être avalée par le Toast)
        assertThrows(OutOfMemoryError::class.java) {
            activity.startCamera { throw OutOfMemoryError("Camera buffer OOM") }
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun traceabilityBranches_permissionDenied_analyzerErrorDeduplicated_blankInput_andClose() {
        val controller = Robolectric.buildActivity(
            BarcodeScannerActivity::class.java,
            BarcodeScannerActivity.createResultIntent(context)
        ).create().start().resume()
        val activity = controller.get()

        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, "Scanner opened (mode=RESULT)")

        // Permission refusée -> [BRANCH_ALT] + Toast
        BreadcrumbManager.clear()
        activity.onCameraPermissionResult(granted = false)
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.BRANCH_ALT, "Camera permission denied by user")
        assertThat(ShadowToast.getTextOfLatestToast())
            .isEqualTo(context.getString(R.string.toast_camera_permission_denied))

        // Erreur ML Kit dédupliquée (n'émet [RECOVERY] qu'une seule fois)
        BreadcrumbManager.clear()
        activity.handleAnalyzerError(null)
        assertThat(BreadcrumbManager.getBreadcrumbs()).isEmpty()
        activity.handleAnalyzerError(RuntimeException("ML Kit model unavailable"))
        activity.handleAnalyzerError(RuntimeException("ML Kit model unavailable again"))
        val recoveryEntries = BreadcrumbManager.getBreadcrumbs().filter {
            it.contains(TraceConstants.RECOVERY)
        }
        assertThat(recoveryEntries).hasSize(1)
        assertThat(recoveryEntries.first()).contains("ML Kit barcode analysis error: ML Kit model unavailable")

        // Saisie manuelle vide -> [BRANCH_ALT] + Toast
        BreadcrumbManager.clear()
        val dialog = activity.showManualBarcodeDialog()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.BRANCH_ALT, "Manual barcode entry rejected: blank input")
        assertThat(ShadowToast.getTextOfLatestToast())
            .isEqualTo(context.getString(R.string.toast_please_enter_barcode))

        // Code vide après normalisation -> [BRANCH_ALT]
        BreadcrumbManager.clear()
        activity.deliverConfirmedBarcode("---")
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.BRANCH_ALT,
            "Confirmed barcode ignored: empty after normalization"
        )

        // Fermeture manuelle -> [EXPECTED] + RESULT_CANCELED
        BreadcrumbManager.clear()
        activity.binding.btnCloseScanner.performClick()
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, "Scanner closed by user")
        assertThat(shadowOf(activity).resultCode).isEqualTo(Activity.RESULT_CANCELED)
        assertThat(activity.isFinishing).isTrue()

        // Teardown propre
        controller.pause().stop().destroy()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun cameraLifecycle_withGrantedPermission_bindsControllerTogglesTorchAndCleansUpOnDestroy() {
        val torchLiveData = MutableLiveData(TorchState.OFF)
        val mockScanner = mock<BarcodeScanner>()
        val mockController = mock<LifecycleCameraController>()
        whenever(mockController.torchState).thenReturn(torchLiveData)

        BarcodeScannerActivity.skipCameraStartForTests = false
        BarcodeScannerActivity.barcodeScannerFactory = { mockScanner }
        BarcodeScannerActivity.cameraControllerFactory = { mockController }
        shadowOf(context.applicationContext as Application).grantPermissions(Manifest.permission.CAMERA)

        val controller = Robolectric.buildActivity(
            BarcodeScannerActivity::class.java,
            BarcodeScannerActivity.createResultIntent(context)
        ).create().start().resume()
        val activity = controller.get()

        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, "CameraX barcode analyzer started")
        verify(mockController).setImageAnalysisAnalyzer(any(), any())
        verify(mockController).bindToLifecycle(activity)

        // Observation TorchState ON, OFF puis null
        torchLiveData.value = TorchState.ON
        assertThat(activity.isTorchEnabled).isTrue()
        assertThat(activity.binding.btnToggleTorch.text.toString())
            .isEqualTo(activity.getString(R.string.barcode_scanner_torch_on))

        torchLiveData.value = TorchState.OFF
        assertThat(activity.isTorchEnabled).isFalse()

        torchLiveData.value = null
        assertThat(activity.isTorchEnabled).isFalse()

        // Toggle torche avec contrôleur actif -> enableTorch(true) + breadcrumb [EXPECTED]
        BreadcrumbManager.clear()
        activity.toggleTorch()
        verify(mockController).enableTorch(true)
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, "Torch toggled: enabled=true")

        // Teardown -> libère analyseur, contrôleur et scanner
        controller.pause().stop().destroy()
        verify(mockController).clearImageAnalysisAnalyzer()
        verify(mockController).unbind()
        verify(mockScanner).close()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun cameraPermissionFlow_withoutPermissionRequestsAndGrantedStartsCamera() {
        val torchLiveData = MutableLiveData(TorchState.OFF)
        val mockScanner = mock<BarcodeScanner>()
        val mockController = mock<LifecycleCameraController>()
        whenever(mockController.torchState).thenReturn(torchLiveData)

        BarcodeScannerActivity.skipCameraStartForTests = false
        BarcodeScannerActivity.barcodeScannerFactory = { mockScanner }
        BarcodeScannerActivity.cameraControllerFactory = { mockController }
        shadowOf(context.applicationContext as Application).denyPermissions(Manifest.permission.CAMERA)

        val activity = launchResumed()
        // Permission refusée au départ -> la caméra n'est pas encore démarrée
        assertThat(BreadcrumbManager.getBreadcrumbs().none { it.contains("CameraX barcode analyzer started") }).isTrue()

        // L'utilisateur accorde ensuite la permission -> démarre CameraX
        BreadcrumbManager.clear()
        activity.onCameraPermissionResult(granted = true)
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, "Camera permission granted")
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, "CameraX barcode analyzer started")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun mlKitResult_partialCoordinates_andConsensusEdgeCases_areCovered() {
        val activity = launchResumed()
        activity.binding.previewView.layout(0, 0, 600, 800)
        activity.binding.viewScanReticle.layout(100, 200, 500, 400)

        // centerX non-null mais centerY null -> considéré dans le viseur + paramètre par défaut nowMs
        activity.processDetectedBarcodes(
            listOf(BarcodeScannerActivity.DetectedBarcode("3596200056116", centerX = 300, centerY = null))
        )
        assertThat(activity.binding.pbScanConfidence.progress).isEqualTo(1)

        // ConsensusUpdate avec candidateBarcode vide ou null malgré isConfirmed
        activity.applyConsensusUpdate(
            BarcodeConsensusTracker.ConsensusUpdate(
                candidateBarcode = "",
                currentHits = 0,
                requiredHits = 3,
                isConfirmed = false
            )
        )
        assertThat(activity.binding.tvScanCandidate.visibility).isEqualTo(View.GONE)

        activity.applyConsensusUpdate(
            BarcodeConsensusTracker.ConsensusUpdate(
                candidateBarcode = null,
                currentHits = 3,
                requiredHits = 3,
                isConfirmed = true
            )
        )
        assertThat(activity.isFinishing).isFalse()

        activity.applyConsensusUpdate(
            BarcodeConsensusTracker.ConsensusUpdate(
                candidateBarcode = "",
                currentHits = 3,
                requiredHits = 3,
                isConfirmed = true
            )
        )
        assertThat(activity.isFinishing).isFalse()

        // onMlKitResult avec erreur + liste nulle puis avec Barcode valide confirmant le scan
        BreadcrumbManager.clear()
        activity.onMlKitResult(barcodes = null, error = RuntimeException("Transient ML Kit error"))
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.RECOVERY, "ML Kit barcode analysis error: Transient ML Kit error")

        val validBarcode = mock<Barcode>().apply {
            whenever(rawValue).thenReturn("3596200056116")
            whenever(boundingBox).thenReturn(Rect(200, 250, 400, 350))
        }
        activity.onMlKitResult(listOf(validBarcode), error = null, nowMs = 1000L)
        activity.onMlKitResult(listOf(validBarcode), error = null, nowMs = 1100L)
        activity.onMlKitResult(listOf(validBarcode), error = null, nowMs = 1200L)
        assertThat(activity.isFinishing).isTrue()

        // Nouvel appel onMlKitResult après livraison -> retour anticipé sans effet
        BreadcrumbManager.clear()
        activity.onMlKitResult(listOf(validBarcode), error = RuntimeException("Ignored after delivery"))
        assertThat(BreadcrumbManager.getBreadcrumbs()).isEmpty()
    }
}
