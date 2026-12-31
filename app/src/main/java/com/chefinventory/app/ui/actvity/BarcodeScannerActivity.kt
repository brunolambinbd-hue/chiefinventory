package com.chefinventory.app.ui.actvity

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.TorchState
import androidx.camera.mlkit.vision.MlKitAnalyzer
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.core.content.ContextCompat
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ActivityBarcodeScannerBinding
import com.chefinventory.app.network.OpenFoodFactsApiClient
import com.chefinventory.app.ui.dialog.BarcodeScannerDialog
import com.chefinventory.app.utils.BarcodeConsensusTracker
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.parabd.lib.traceability.utils.LogManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Lecteur de codes-barres plein écran basé sur CameraX ([LifecycleCameraController]) et
 * ML Kit ([MlKitAnalyzer] en mode [ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED]).
 *
 * Fiabilise la lecture optique grâce à :
 * 1. Un filtrage spatial sur le viseur central (évite de lire un produit voisin).
 * 2. Une validation systématique de la clé de contrôle GS1 (EAN-13, EAN-8, UPC-A, UPC-E).
 * 3. Un consensus multi-frames (3 lectures concordantes) avec jauge de confiance en temps réel.
 * 4. Un bouton flash (torche) et une saisie manuelle de secours.
 */
class BarcodeScannerActivity : AppCompatActivity() {

    internal data class DetectedBarcode(
        val rawValue: String,
        val centerX: Int?,
        val centerY: Int?
    )

    internal lateinit var binding: ActivityBarcodeScannerBinding
    internal val consensusTracker = BarcodeConsensusTracker()

    private var cameraController: LifecycleCameraController? = null
    private var barcodeScanner: BarcodeScanner? = null
    internal var isTorchEnabled: Boolean = false
    private var hasDeliveredResult: Boolean = false
    private var homeScanMode: String? = null

    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startCamera()
        } else {
            Toast.makeText(
                this,
                getString(R.string.toast_camera_permission_denied),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBarcodeScannerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        homeScanMode = intent.getStringExtra(EXTRA_HOME_SCAN_MODE)
        setupHeaderTitle()
        setupControls()
        updateConfidenceUi(
            BarcodeConsensusTracker.ConsensusUpdate(
                candidateBarcode = null,
                currentHits = 0,
                requiredHits = consensusTracker.requiredConsecutiveReads,
                isConfirmed = false
            )
        )

        if (!skipCameraStartForTests) {
            ensureCameraPermissionAndStart()
        }
    }

    private fun setupHeaderTitle() {
        binding.tvScannerTitle.text = when (homeScanMode) {
            MODE_ENTRY -> getString(R.string.barcode_scanner_mode_entry)
            MODE_EXIT -> getString(R.string.barcode_scanner_mode_exit)
            else -> getString(R.string.barcode_scanner_title)
        }
    }

    private fun setupControls() {
        binding.btnCloseScanner.setOnClickListener {
            setResult(RESULT_CANCELED)
            finish()
        }

        binding.btnToggleTorch.setOnClickListener {
            toggleTorch()
        }

        binding.btnManualEntry.setOnClickListener {
            showManualBarcodeDialog()
        }
    }

    internal fun toggleTorch() {
        isTorchEnabled = !isTorchEnabled
        cameraController?.enableTorch(isTorchEnabled)
        updateTorchButtonLabel(isTorchEnabled)
    }

    private fun updateTorchButtonLabel(enabled: Boolean) {
        binding.btnToggleTorch.text = getString(
            if (enabled) R.string.barcode_scanner_torch_on else R.string.barcode_scanner_torch_off
        )
    }

    private fun ensureCameraPermissionAndStart() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        try {
            val options = BarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_EAN_13,
                    Barcode.FORMAT_EAN_8,
                    Barcode.FORMAT_UPC_A,
                    Barcode.FORMAT_UPC_E
                )
                .build()

            val scanner = BarcodeScanning.getClient(options)
            barcodeScanner = scanner

            val mainExecutor = ContextCompat.getMainExecutor(this)
            val controller = LifecycleCameraController(this).apply {
                cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
                setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
                torchState.observe(this@BarcodeScannerActivity) { state ->
                    isTorchEnabled = (state == TorchState.ON)
                    updateTorchButtonLabel(isTorchEnabled)
                }
            }

            val analyzer = MlKitAnalyzer(
                listOf(scanner),
                ImageAnalysis.COORDINATE_SYSTEM_VIEW_REFERENCED,
                mainExecutor
            ) { result ->
                if (hasDeliveredResult) return@MlKitAnalyzer
                val barcodes = result.getValue(scanner).orEmpty()
                val mapped = barcodes.mapNotNull { barcode ->
                    val raw = barcode.rawValue?.trim().orEmpty()
                    if (raw.isBlank()) return@mapNotNull null
                    val box = barcode.boundingBox
                    DetectedBarcode(
                        rawValue = raw,
                        centerX = box?.centerX(),
                        centerY = box?.centerY()
                    )
                }
                processDetectedBarcodes(mapped, SystemClock.elapsedRealtime())
            }

            controller.setImageAnalysisAnalyzer(mainExecutor, analyzer)
            controller.bindToLifecycle(this)
            binding.previewView.controller = controller
            cameraController = controller
        } catch (e: Throwable) {
            LogManager.e(TAG, "Erreur lors de l'initialisation CameraX", e)
            Toast.makeText(
                this,
                getString(R.string.toast_camera_viewfinder_error, e.message ?: ""),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    internal fun processDetectedBarcodes(
        detected: List<DetectedBarcode>,
        nowMs: Long = SystemClock.elapsedRealtime()
    ) {
        if (hasDeliveredResult) return

        val reticleLeft = binding.viewScanReticle.left - binding.previewView.left
        val reticleTop = binding.viewScanReticle.top - binding.previewView.top
        val reticleRight = binding.viewScanReticle.right - binding.previewView.left
        val reticleBottom = binding.viewScanReticle.bottom - binding.previewView.top

        val insideReticle = detected.mapNotNull { item ->
            val cx = item.centerX
            val cy = item.centerY
            val inside = if (cx == null || cy == null) {
                true
            } else {
                BarcodeConsensusTracker.isInsideReticle(
                    centerX = cx,
                    centerY = cy,
                    reticleLeft = reticleLeft,
                    reticleTop = reticleTop,
                    reticleRight = reticleRight,
                    reticleBottom = reticleBottom
                )
            }
            if (inside) item.rawValue else null
        }

        val update = consensusTracker.onFrame(insideReticle, nowMs)
        updateConfidenceUi(update)

        if (update.isConfirmed && !update.candidateBarcode.isNullOrBlank()) {
            deliverConfirmedBarcode(update.candidateBarcode)
        }
    }

    private fun updateConfidenceUi(update: BarcodeConsensusTracker.ConsensusUpdate) {
        binding.pbScanConfidence.max = update.requiredHits
        binding.pbScanConfidence.progress = update.currentHits

        if (!update.candidateBarcode.isNullOrBlank()) {
            binding.tvScanCandidate.visibility = View.VISIBLE
            binding.tvScanCandidate.text = update.candidateBarcode
            binding.viewScanReticle.setBackgroundResource(R.drawable.bg_barcode_reticle_locked)
        } else {
            binding.tvScanCandidate.visibility = View.GONE
            binding.tvScanCandidate.text = ""
            binding.viewScanReticle.setBackgroundResource(R.drawable.bg_barcode_reticle)
        }

        binding.tvScanStatus.text = when {
            update.isConfirmed -> getString(
                R.string.barcode_scanner_confirmed_format,
                update.currentHits,
                update.requiredHits
            )
            update.currentHits > 0 -> getString(
                R.string.barcode_scanner_stabilizing_format,
                update.currentHits,
                update.requiredHits
            )
            update.rejectedInvalidChecksum -> getString(R.string.barcode_scanner_invalid_checksum_hint)
            else -> getString(R.string.barcode_scanner_prompt_aim)
        }
    }

    internal fun showManualBarcodeDialog(): AlertDialog {
        val density = resources.displayMetrics.density
        val padH = (20 * density).toInt()
        val padV = (8 * density).toInt()
        val input = EditText(this).apply {
            id = R.id.et_manual_barcode
            hint = getString(R.string.edit_ingredient_barcode_input_hint)
            inputType = InputType.TYPE_CLASS_PHONE
            setSingleLine(true)
        }
        val container = FrameLayout(this).apply {
            setPadding(padH, padV, padH, padV)
            addView(input)
        }

        return AlertDialog.Builder(this)
            .setTitle(R.string.edit_ingredient_barcode_dialog_title)
            .setView(container)
            .setPositiveButton(R.string.edit_ingredient_barcode_action_search) { _, _ ->
                val raw = input.text?.toString()?.trim().orEmpty()
                if (raw.isBlank()) {
                    Toast.makeText(
                        this,
                        getString(R.string.toast_please_enter_barcode),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    deliverConfirmedBarcode(raw)
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    internal fun deliverConfirmedBarcode(rawBarcode: String) {
        if (hasDeliveredResult) return
        val normalized = OpenFoodFactsApiClient.normalizeBarcode(rawBarcode)
        if (normalized.isBlank()) return
        hasDeliveredResult = true

        val hapticConstant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        binding.root.performHapticFeedback(hapticConstant)

        val resultIntent = Intent().putExtra(EXTRA_SCANNED_BARCODE, normalized)
        setResult(RESULT_OK, resultIntent)

        val mode = homeScanMode
        if (mode == MODE_ENTRY || mode == MODE_EXIT) {
            homeScanDispatcher(applicationContext, normalized, mode == MODE_ENTRY)
        }
        finish()
    }

    override fun onDestroy() {
        cameraController?.clearImageAnalysisAnalyzer()
        cameraController?.unbind()
        cameraController = null
        barcodeScanner?.close()
        barcodeScanner = null
        super.onDestroy()
    }

    companion object {
        private const val TAG = "BarcodeScannerActivity"

        const val EXTRA_SCANNED_BARCODE = "extra_scanned_barcode"
        const val EXTRA_HOME_SCAN_MODE = "extra_home_scan_mode"
        const val MODE_ENTRY = "ENTRY"
        const val MODE_EXIT = "EXIT"

        internal var skipCameraStartForTests: Boolean = false
        internal var homeScanDispatcher: (Context, String, Boolean) -> Unit =
            { appContext, barcode, isEntryMode ->
                val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                BarcodeScannerDialog.processBarcodeScan(appContext, ioScope, barcode, isEntryMode)
            }

        internal fun resetTestHooks() {
            skipCameraStartForTests = false
            homeScanDispatcher = { appContext, barcode, isEntryMode ->
                val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                BarcodeScannerDialog.processBarcodeScan(appContext, ioScope, barcode, isEntryMode)
            }
        }

        /**
         * Construit un [Intent] pour scanner un code-barres et le retourner dans `RESULT_OK`
         * via [EXTRA_SCANNED_BARCODE] (ex. depuis [EditIngredientActivity]).
         */
        fun createResultIntent(context: Context): Intent {
            return Intent(context, BarcodeScannerActivity::class.java)
        }

        /**
         * Construit un [Intent] pour scanner depuis la page d'accueil et déclencher automatiquement
         * [BarcodeScannerDialog.processBarcodeScan] en mode Entrée ou Sortie.
         */
        fun createHomeScanIntent(context: Context, isEntryMode: Boolean): Intent {
            return Intent(context, BarcodeScannerActivity::class.java).apply {
                putExtra(EXTRA_HOME_SCAN_MODE, if (isEntryMode) MODE_ENTRY else MODE_EXIT)
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }
    }
}
