package com.chefinventory.app.ui.actvity

import android.app.DatePickerDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.MenuItem
import android.widget.ArrayAdapter
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import coil.load
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.databinding.ActivityEditIngredientBinding
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.repository.OpenFoodFactsRepository
import com.chefinventory.app.ui.dialog.PackagingSearchDialog
import com.chefinventory.app.ui.viewmodel.EditIngredientViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.chefinventory.app.utils.BitmapUtils
import com.chefinventory.app.utils.CanonicalIngredientResolver
import com.chefinventory.app.utils.ImageCaptureUtil
import com.chefinventory.app.utils.IngredientParser
import com.chefinventory.app.utils.OcrRegexes
import com.chefinventory.app.utils.TextRecognitionHelper
import com.chefinventory.app.utils.TraceMessages
import com.parabd.lib.traceability.utils.LogManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class EditIngredientActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEditIngredientBinding
    private lateinit var imageCaptureUtil: ImageCaptureUtil
    internal lateinit var textRecognitionHelper: TextRecognitionHelper

    internal var currentIngredient: Ingredient? = null
    private var newBitmap: Bitmap? = null
    private var photoRemovedByUser: Boolean = false
    private var locations: List<Location> = emptyList()
    private var selectedLocationId: Long? = null
    private var extractedOcrText: String? = null
    internal var selectedStockPolicy: String = StockPolicy.ON_DEMAND
    internal var selectedExpirationDate: Long? = null
    internal var pendingUnknownBarcode: String? = null
    private var linkExtrasApplied: Boolean = false

    private val barcodeScannerLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        handleBarcodeScannerResult(result.resultCode, result.data)
    }

    internal fun handleBarcodeScannerResult(resultCode: Int, data: Intent?) {
        if (resultCode == RESULT_OK) {
            val rawValue = data
                ?.getStringExtra(BarcodeScannerActivity.EXTRA_SCANNED_BARCODE)
                ?.trim()
            if (!rawValue.isNullOrBlank()) {
                lookupBarcodeAndPrefill(rawValue)
            }
        }
    }

    private val viewModel: EditIngredientViewModel by viewModels {
        val app = application as ChefInventoryApplication
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository, app.recipeRepository)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityEditIngredientBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val ingredientId = intent.getLongExtra(EXTRA_INGREDIENT_ID, -1L)
        selectedLocationId = intent.getLongExtra(EXTRA_LOCATION_ID, -1L).takeIf { it != -1L }
        val extraBarcode = intent.getStringExtra(EXTRA_BARCODE)
            ?.let { com.chefinventory.app.network.OpenFoodFactsApiClient.resolveBarcodeLookupKey(it) }
            ?.takeIf { it.isNotBlank() }
        val shouldLearnExtraBarcode = intent.getBooleanExtra(EXTRA_LEARN_BARCODE, false)
        pendingUnknownBarcode = if (shouldLearnExtraBarcode) extraBarcode else null
        LogManager.i(TAG, TraceMessages.EditIngredient.screenOpened(ingredientId, extraBarcode != null))
        val prefilledName = intent.getStringExtra(EXTRA_PREFILLED_NAME) ?: intent.getStringExtra(EXTRA_NAME)
        if (ingredientId == -1L && !prefilledName.isNullOrBlank()) {
            binding.etName.setText(prefilledName)
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = if (ingredientId == -1L) getString(R.string.edit_ingredient_title_new) else getString(R.string.edit_ingredient_title_edit)

        textRecognitionHelper = TextRecognitionHelper(this)
        setupImageCapture()
        setupLocationDropdown()
        setupStockPolicyDropdown()
        setupExpirationDatePicker()
        binding.etQuantity.doAfterTextChanged { updateToBuyVisibility() }

        if (ingredientId != -1L) {
            binding.btnDelete.isVisible = true
            viewModel.loadIngredient(ingredientId)
            viewModel.ingredient.observe(this) { ingredient ->
                if (ingredient != null) {
                    currentIngredient = ingredient
                    selectedLocationId = ingredient.locationId
                    updateUI(ingredient)
                    applyLinkExtrasToExistingIngredientOnce(extraBarcode)
                }
            }
        } else {
            val extraName = intent.getStringExtra(EXTRA_NAME)
            val hasCatalogExtras = !extraName.isNullOrBlank()
            selectedStockPolicy = resolveDefaultStockPolicy(
                hasCatalogExtras = hasCatalogExtras,
                explicitStockPolicy = intent.getStringExtra(EXTRA_STOCK_POLICY)
            )
            updateStockPolicyDropdownText(selectedStockPolicy)

            if (hasCatalogExtras) {
                val extraQty = intent.getDoubleExtra(EXTRA_QTY, 1.0)
                val extraUnit = intent.getStringExtra(EXTRA_UNIT) ?: ""
                val extraThreshold = intent.getDoubleExtra(EXTRA_THRESHOLD, 0.0)
                val extraPackSize = intent.getDoubleExtra(EXTRA_PACK_SIZE, 1.0)

                binding.etName.setText(extraName)
                binding.etQuantity.setText(formatQuantity(extraQty))
                binding.etUnit.setText(extraUnit)
                binding.etMinThreshold.setText(if (extraThreshold > 0.0) formatQuantity(extraThreshold) else "")
                binding.etPackSize.setText(formatQuantity(extraPackSize))
            } else {
                if (intent.hasExtra(EXTRA_QTY)) {
                    val extraQty = intent.getDoubleExtra(EXTRA_QTY, 0.0)
                    if (extraQty > 0.0) {
                        binding.etQuantity.setText(formatQuantity(extraQty))
                    }
                }
                intent.getStringExtra(EXTRA_UNIT)?.takeIf { it.isNotBlank() }?.let {
                    binding.etUnit.setText(it)
                }
            }

            intent.getStringExtra(EXTRA_SUPPLEMENTAL_INFO)?.takeIf { it.isNotBlank() }?.let {
                binding.etSupplementalInfo.setText(it)
            }
            if (extraBarcode != null) {
                val withBarcode = mergeBarcodeIntoDescription(
                    currentDescription = binding.etDescription.text?.toString().orEmpty(),
                    barcode = extraBarcode
                )
                binding.etDescription.setText(withBarcode)
            }
            if (intent.getBooleanExtra(EXTRA_IS_ORGANIC, false)) {
                binding.cbIsOrganic.isChecked = true
            }
            intent.getStringExtra(EXTRA_IMAGE_URI)?.takeIf { it.isNotBlank() }?.let { url ->
                photoRemovedByUser = false
                viewModel.setImageUri(url.toUri())
                binding.ivIngredient.isVisible = true
                binding.btnRemovePhoto.isVisible = true
                binding.ivIngredient.load(url)
            }
            updateToBuyVisibility()
        }

        binding.btnTakePicture.setOnClickListener { imageCaptureUtil.start() }
        binding.btnScanBarcode.setOnClickListener { showBarcodeInputOrScanDialog() }
        binding.btnSearchPackaging.setOnClickListener { openPackagingSearchDialog() }
        binding.btnRemovePhoto.setOnClickListener { clearCurrentPhoto() }
        binding.ivIngredient.setOnClickListener { openFullScreenPhoto() }
        binding.btnSave.setOnClickListener { saveIngredient() }
        binding.btnDelete.setOnClickListener { showDeleteConfirmation() }

        binding.btnEditIncrement.setOnClickListener {
            val current = binding.etQuantity.text.toString().toDoubleOrNull() ?: 0.0
            val unit = binding.etUnit.text.toString()
            val step = calculateQuantityStep(unit)
            val nextVal = current + step
            binding.etQuantity.setText(formatQuantity(nextVal))
        }

        binding.btnEditDecrement.setOnClickListener {
            val current = binding.etQuantity.text.toString().toDoubleOrNull() ?: 0.0
            val unit = binding.etUnit.text.toString()
            val step = calculateQuantityStep(unit)
            val nextVal = (current - step).coerceAtLeast(0.0)
            binding.etQuantity.setText(formatQuantity(nextVal))
        }
    }

    @Suppress("UsePropertyAccessSyntax")
    private fun setupLocationDropdown() {
        viewModel.ingredientCategories.observe(this) { list ->
            val pathById = list.associate { it.id to buildLocationPath(it, list) }
            val sortedList = list.sortedBy { pathById[it.id].orEmpty().lowercase() }
            locations = sortedList
            // Construction des noms hiérarchiques triés (ex : Surgélateur, Surgélateur > Tiroir 1)
            val displayNames = sortedList.map { pathById[it.id].orEmpty() }
            val adapter = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, displayNames)
            binding.actvIngredientLocation.setAdapter(adapter)

            selectedLocationId?.let { id ->
                pathById[id]?.let { path ->
                    binding.actvIngredientLocation.setText(path, false)
                }
            }
        }

        binding.actvIngredientLocation.setOnItemClickListener { parent, _, position, _ ->
            val clickedLabel = parent.getItemAtPosition(position)?.toString()
            val matched = locations.find { buildLocationPath(it, locations) == clickedLabel }
            selectedLocationId = matched?.id ?: locations.getOrNull(position)?.id
        }
    }

    private fun setupImageCapture() {
        imageCaptureUtil = ImageCaptureUtil(this) { uri ->
            handleCapturedImageUri(uri)
        }
    }

    internal fun handleCapturedImageUri(uri: Uri?) {
        if (uri != null) {
            photoRemovedByUser = false
            binding.ivIngredient.isVisible = true
            binding.btnRemovePhoto.isVisible = true
            binding.ivIngredient.load(uri)
            viewModel.setImageUri(uri)
            newBitmap = BitmapUtils.getBitmapFromUri(this, uri)
            newBitmap?.let { runOcr(it) }
        }
    }

    internal fun clearCurrentPhoto() {
        LogManager.i(TAG, TraceMessages.EditIngredient.PHOTO_CLEARED)
        photoRemovedByUser = true
        newBitmap = null
        viewModel.setImageUri(null)
        binding.ivIngredient.setImageDrawable(null)
        binding.ivIngredient.isVisible = false
        binding.btnRemovePhoto.isVisible = false
    }

    internal fun openFullScreenPhoto() {
        val activeUri = resolveActiveImageUri() ?: return
        LogManager.i(TAG, TraceMessages.EditIngredient.OPENING_FULLSCREEN_PHOTO)
        val qtyVal = binding.etQuantity.text?.toString()?.trim()?.replace(",", ".")?.toDoubleOrNull()
        val unitStr = binding.etUnit.text?.toString()?.trim()
        val minThresholdVal = binding.etMinThreshold.text?.toString()?.trim()?.replace(",", ".")?.toDoubleOrNull()
        val packSizeVal = binding.etPackSize.text?.toString()?.trim()?.replace(",", ".")?.toDoubleOrNull() ?: 1.0
        val intent = FullScreenImageActivity.createProductIntent(
            context = this,
            imageUri = activeUri,
            title = binding.etName.text?.toString().orEmpty(),
            quantity = FullScreenImageActivity.formatQuantityText(qtyVal, unitStr),
            location = binding.actvIngredientLocation.text?.toString(),
            category = currentIngredient?.category,
            stockPolicy = binding.actvStockPolicy.text?.toString(),
            thresholdPack = FullScreenImageActivity.formatThresholdPackText(
                context = this,
                minThreshold = minThresholdVal,
                packSize = packSizeVal,
                unit = unitStr
            ),
            expiration = binding.etExpirationDate.text?.toString(),
            isOrganic = binding.cbIsOrganic.isChecked,
            supplementalInfo = binding.etSupplementalInfo.text?.toString(),
            description = binding.etDescription.text?.toString()
        )
        startActivity(intent)
    }

    private fun resolveActiveImageUri(): String? {
        if (photoRemovedByUser) return null
        return viewModel.imageUri.value?.toString()
            ?.takeIf { it.isNotBlank() }
            ?: currentIngredient?.imageUri?.takeIf { it.isNotBlank() }
    }

    internal fun runOcr(bitmap: Bitmap) {
        lifecycleScope.launch {
            try {
                extractedOcrText = textRecognitionHelper.recognizeText(bitmap)
                val ingredientLine = selectBestOcrIngredientLine(extractedOcrText)
                if (ingredientLine != null) {
                    val parsedIngredient = IngredientParser.parse(ingredientLine)
                    if (binding.etName.text.isNullOrBlank()) {
                        binding.etName.setText(parsedIngredient.name)
                    }
                    if (binding.etQuantity.text.isNullOrBlank()) {
                        binding.etQuantity.setText(parsedIngredient.quantity?.toString() ?: "")
                    }
                    if (binding.etUnit.text.isNullOrBlank()) {
                        binding.etUnit.setText(parsedIngredient.unit ?: "")
                    }
                    if (binding.etSupplementalInfo.text.isNullOrBlank()) {
                        binding.etSupplementalInfo.setText(parsedIngredient.supplementalInfo ?: "")
                    }
                    LogManager.i(TAG, TraceMessages.EditIngredient.OCR_DETECTED)
                    Toast.makeText(this@EditIngredientActivity, getString(R.string.toast_ingredient_detected), Toast.LENGTH_SHORT).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.e(
                    tag = TAG,
                    prefix = TraceMessages.EditIngredient.OCR_FAILED,
                    throwable = e,
                    fallbackMessage = TraceMessages.EditIngredient.OCR_FALLBACK
                )
            }
        }
    }

    internal fun showBarcodeInputOrScanDialog() {
        val input = android.widget.EditText(this).apply {
            hint = getString(R.string.edit_ingredient_barcode_input_hint)
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
        }
        val paddingPx = (20 * resources.displayMetrics.density).toInt()
        val container = android.widget.FrameLayout(this).apply {
            setPadding(paddingPx, paddingPx / 2, paddingPx, 0)
            addView(input)
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.edit_ingredient_barcode_dialog_title)
            .setView(container)
            .setPositiveButton(R.string.edit_ingredient_barcode_action_search) { _, _ ->
                val rawBarcode = input.text?.toString()?.trim().orEmpty()
                if (rawBarcode.isBlank()) {
                    Toast.makeText(this, getString(R.string.toast_please_enter_barcode), Toast.LENGTH_SHORT).show()
                } else {
                    lookupBarcodeAndPrefill(rawBarcode)
                }
            }
            .setNeutralButton(R.string.edit_ingredient_barcode_action_camera) { _, _ ->
                launchBarcodeScanner()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    internal fun launchBarcodeScanner(
        launchIntent: (Intent) -> Unit = { barcodeScannerLauncher.launch(it) }
    ) {
        try {
            launchIntent(BarcodeScannerActivity.createResultIntent(this))
        } catch (e: Exception) {
            LogManager.e(
                tag = TAG,
                prefix = TraceMessages.EditIngredient.BARCODE_SCANNER_LAUNCH_FAILED,
                throwable = e,
                fallbackMessage = TraceMessages.EditIngredient.BARCODE_SCANNER_LAUNCH_FALLBACK
            )
            Toast.makeText(
                this,
                getString(R.string.toast_camera_viewfinder_error, e.message ?: ""),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun openPackagingSearchDialog() {
        val db = AppDatabase.getDatabase(applicationContext)
        val offDao = db.openFoodFactsDao()
        val offRepo = OpenFoodFactsRepository(offDao)
        val initialQuery = binding.etName.text?.toString().orEmpty()
        val initialBrand = extractBrandHint(binding.etSupplementalInfo.text?.toString())
        PackagingSearchDialog.show(
            activity = this,
            offRepository = offRepo,
            initialQuery = initialQuery,
            initialBrand = initialBrand
        ) { chosenProduct ->
            onPackagingProductSelected(chosenProduct, offRepo)
        }
    }

    internal fun onPackagingProductSelected(
        chosenProduct: OpenFoodFactsProduct,
        offRepo: OpenFoodFactsRepository
    ) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                offRepo.saveProductLocally(chosenProduct)
            } catch (_: Exception) {
                // Cache local best-effort : ne bloque pas l'application du packaging
            }
            val resolver = (application as? ChefInventoryApplication)?.getOrLoadCanonicalResolver()
            withContext(Dispatchers.Main) {
                applyOpenFoodFactsProduct(chosenProduct, resolver)
            }
        }
    }

    internal fun lookupBarcodeAndPrefill(barcode: String) {
        val cleanBarcode = com.chefinventory.app.network.OpenFoodFactsApiClient.normalizeBarcode(barcode)
        if (cleanBarcode.isBlank()) return
        val lookupKey = com.chefinventory.app.network.OpenFoodFactsApiClient.resolveBarcodeLookupKey(cleanBarcode)
        val scannedWeightGrams = com.chefinventory.app.network.OpenFoodFactsApiClient.extractInStoreWeightGrams(cleanBarcode)
        lifecycleScope.launch(Dispatchers.IO) {
            val db = AppDatabase.getDatabase(applicationContext)
            val offDao = db.openFoodFactsDao()
            val offRepo = OpenFoodFactsRepository(offDao)
            val product = offRepo.getProductByBarcode(cleanBarcode)
            val resolver = if (product != null) {
                (application as? ChefInventoryApplication)?.getOrLoadCanonicalResolver()
            } else {
                null
            }
            withContext(Dispatchers.Main) {
                if (product != null && applyOpenFoodFactsProduct(product, resolver, scannedWeightGrams)) {
                    pendingUnknownBarcode = null
                    LogManager.i(
                        TAG,
                        TraceMessages.EditIngredient.barcodeLookupResult(found = true, barcodeLength = cleanBarcode.length)
                    )
                } else {
                    pendingUnknownBarcode = lookupKey
                    LogManager.i(
                        TAG,
                        TraceMessages.EditIngredient.barcodeLookupResult(found = false, barcodeLength = cleanBarcode.length)
                    )
                    val updatedDescription = mergeBarcodeIntoDescription(
                        currentDescription = binding.etDescription.text?.toString().orEmpty(),
                        barcode = lookupKey
                    )
                    binding.etDescription.setText(updatedDescription)
                    if (scannedWeightGrams != null) {
                        applyScannedWeightIfEmpty(scannedWeightGrams)
                    }
                    Toast.makeText(
                        this@EditIngredientActivity,
                        getString(R.string.edit_ingredient_barcode_not_found, lookupKey),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun applyScannedWeightIfEmpty(weightGrams: Double) {
        val currentQty = binding.etQuantity.text?.toString()?.trim()?.replace(",", ".")?.toDoubleOrNull()
        if (currentQty == null || currentQty <= 0.0) {
            binding.etQuantity.setText(formatQuantity(weightGrams))
            if (binding.etUnit.text.isNullOrBlank()) {
                binding.etUnit.setText("g")
            }
        }
    }

    private fun applyOpenFoodFactsProduct(
        product: OpenFoodFactsProduct,
        canonicalResolver: CanonicalIngredientResolver? = null,
        scannedWeightGrams: Double? = null
    ): Boolean {
        val prefill = buildBarcodePrefill(product, canonicalResolver) ?: return false
        val effectivePrefill = if (scannedWeightGrams != null) {
            prefill.copy(quantity = scannedWeightGrams, unit = "g")
        } else {
            prefill
        }
        val merged = mergeBarcodePrefill(
            currentName = binding.etName.text?.toString().orEmpty(),
            currentQuantity = binding.etQuantity.text?.toString().orEmpty(),
            currentUnit = binding.etUnit.text?.toString().orEmpty(),
            currentSupplementalInfo = binding.etSupplementalInfo.text?.toString().orEmpty(),
            currentIsOrganic = binding.cbIsOrganic.isChecked,
            prefill = effectivePrefill
        )
        binding.etName.setText(merged.name)
        binding.etQuantity.setText(merged.quantity)
        binding.etUnit.setText(merged.unit)
        if (scannedWeightGrams != null) {
            applyScannedWeightIfEmpty(scannedWeightGrams)
        }
        binding.etSupplementalInfo.setText(merged.supplementalInfo)
        val updatedDescription = mergeBarcodeIntoDescription(
            currentDescription = binding.etDescription.text?.toString().orEmpty(),
            barcode = product.barcode
        )
        binding.etDescription.setText(updatedDescription)
        binding.cbIsOrganic.isChecked = merged.isOrganic
        merged.imageUrl?.let { url ->
            photoRemovedByUser = false
            viewModel.setImageUri(url.toUri())
            binding.ivIngredient.isVisible = true
            binding.btnRemovePhoto.isVisible = true
            binding.ivIngredient.load(url)
        }
        Toast.makeText(
            this,
            getString(R.string.edit_ingredient_barcode_found, prefill.name),
            Toast.LENGTH_SHORT
        ).show()
        return true
    }

    @Suppress("UsePropertyAccessSyntax")
    private fun setupStockPolicyDropdown() {
        val stockPolicyOptions = listOf(
            getString(R.string.stock_policy_permanent_label),
            getString(R.string.stock_policy_on_demand_label),
            getString(R.string.stock_policy_garden_label)
        )
        val adapterDropdown = ArrayAdapter(this, android.R.layout.simple_dropdown_item_1line, stockPolicyOptions)
        binding.actvStockPolicy.setAdapter(adapterDropdown)
        binding.actvStockPolicy.setOnItemClickListener { _, _, position, _ ->
            selectedStockPolicy = when (position) {
                0 -> StockPolicy.PERMANENT
                1 -> StockPolicy.ON_DEMAND
                else -> StockPolicy.GARDEN
            }
            updateRestockFieldsVisibility(selectedStockPolicy)
        }
    }

    private fun updateRestockFieldsVisibility(policy: String) {
        val showRestockFields = StockPolicy.requiresRestockPolicy(policy)
        binding.tilMinThreshold.isVisible = showRestockFields
        binding.tilPackSize.isVisible = showRestockFields
        val dateHintRes = if (policy.equals(StockPolicy.GARDEN, ignoreCase = true)) {
            R.string.edit_ingredient_expiration_hint_frozen
        } else {
            R.string.edit_ingredient_expiration_hint_dlc
        }
        binding.tilExpirationDate.hint = getString(dateHintRes)
        updateToBuyVisibility()
    }

    private fun updateToBuyVisibility() {
        val visible = shouldShowToBuyOption(
            quantityText = binding.etQuantity.text?.toString(),
            stockPolicy = selectedStockPolicy
        )
        binding.cbToBuy.isVisible = visible
        if (!visible) {
            binding.cbToBuy.isChecked = false
        }
    }

    private fun updateStockPolicyDropdownText(policy: String) {
        val policyLabel = when {
            policy.equals(StockPolicy.GARDEN, ignoreCase = true) -> getString(R.string.stock_policy_garden_label)
            policy.equals(StockPolicy.ON_DEMAND, ignoreCase = true) -> getString(R.string.stock_policy_on_demand_label)
            else -> getString(R.string.stock_policy_permanent_label)
        }
        binding.actvStockPolicy.setText(policyLabel, false)
        updateRestockFieldsVisibility(policy)
    }

    internal fun updateUI(ingredient: Ingredient) {
        binding.etName.setText(ingredient.name)
        binding.etQuantity.setText(ingredient.quantity?.let { formatQuantity(it) } ?: "")
        binding.etUnit.setText(ingredient.unit ?: "")
        binding.etSupplementalInfo.setText(ingredient.supplementalInfo ?: "")
        binding.etDescription.setText(ingredient.description ?: "")
        val thresholdVal = ingredient.minThreshold ?: 0.0
        binding.etMinThreshold.setText(if (thresholdVal > 0.0) formatQuantity(thresholdVal) else "")
        val packVal = if (ingredient.packSize > 0.0) ingredient.packSize else 1.0
        binding.etPackSize.setText(formatQuantity(packVal))
        selectedStockPolicy = ingredient.stockPolicy.uppercase()
        updateStockPolicyDropdownText(selectedStockPolicy)
        binding.cbIsOrganic.isChecked = ingredient.isOrganic
        binding.cbToBuy.isChecked = resolveEffectiveToBuy(
            isChecked = ingredient.toBuy,
            quantity = ingredient.quantity,
            stockPolicy = selectedStockPolicy
        )
        selectedExpirationDate = ingredient.expirationDate
        updateExpirationDateDisplay()

        ingredient.imageUri?.takeIf { it.isNotBlank() }?.let {
            photoRemovedByUser = false
            binding.ivIngredient.isVisible = true
            binding.btnRemovePhoto.isVisible = true
            binding.ivIngredient.load(it)
        }
    }

    /**
     * Fusionne de façon non destructive les données issues d'une association code-barres
     * (`EXTRA_BARCODE`, contenance, Bio, photo si absente, poids vrac si stock à 0)
     * sur une fiche ingrédient déjà existante.
     */
    private fun applyLinkExtrasToExistingIngredientOnce(extraBarcode: String?) {
        if (linkExtrasApplied) return
        linkExtrasApplied = true

        if (extraBarcode != null) {
            val updatedDescription = mergeBarcodeIntoDescription(
                currentDescription = binding.etDescription.text?.toString().orEmpty(),
                barcode = extraBarcode
            )
            binding.etDescription.setText(updatedDescription)
        }

        val extraSupplemental = intent.getStringExtra(EXTRA_SUPPLEMENTAL_INFO)?.trim().orEmpty()
        if (extraSupplemental.isNotEmpty()) {
            val mergedSup = mergeSupplementalInfo(
                currentSupplementalInfo = binding.etSupplementalInfo.text?.toString().orEmpty(),
                prefillSupplemental = extraSupplemental
            )
            binding.etSupplementalInfo.setText(mergedSup)
        }

        if (intent.getBooleanExtra(EXTRA_IS_ORGANIC, false)) {
            binding.cbIsOrganic.isChecked = true
        }

        val extraImageUri = intent.getStringExtra(EXTRA_IMAGE_URI)?.trim().orEmpty()
        if (extraImageUri.isNotEmpty() && resolveActiveImageUri().isNullOrBlank()) {
            photoRemovedByUser = false
            viewModel.setImageUri(extraImageUri.toUri())
            binding.ivIngredient.isVisible = true
            binding.btnRemovePhoto.isVisible = true
            binding.ivIngredient.load(extraImageUri)
        }

        if (intent.hasExtra(EXTRA_QTY)) {
            val extraQty = intent.getDoubleExtra(EXTRA_QTY, 0.0)
            if (extraQty > 0.0) {
                applyScannedWeightIfEmpty(extraQty)
            }
        }
        updateToBuyVisibility()
    }

    private fun setupExpirationDatePicker() {
        binding.etExpirationDate.setOnClickListener {
            val calendar = Calendar.getInstance()
            selectedExpirationDate?.let { calendar.timeInMillis = it }
            val dialog = DatePickerDialog(
                this,
                { _, year, month, dayOfMonth ->
                    selectedExpirationDate = toStartOfDayMillis(year, month, dayOfMonth)
                    updateExpirationDateDisplay()
                },
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH),
                calendar.get(Calendar.DAY_OF_MONTH)
            )
            resolveDatePickerMaxDateMillis(selectedStockPolicy)?.let { maxMillis ->
                dialog.datePicker.maxDate = maxMillis
            }
            dialog.show()
        }
        binding.btnClearExpirationDate.setOnClickListener {
            selectedExpirationDate = null
            updateExpirationDateDisplay()
        }
    }

    private fun updateExpirationDateDisplay() {
        val formatted = formatExpirationDate(selectedExpirationDate)
        binding.etExpirationDate.setText(formatted)
        binding.btnClearExpirationDate.isVisible = selectedExpirationDate != null
    }

    private fun saveIngredient() {
        val name = binding.etName.text.toString()
        if (name.isBlank()) {
            LogManager.w(TAG, TraceMessages.EditIngredient.SAVE_NAME_BLANK)
            Toast.makeText(this, getString(R.string.toast_ingredient_name_required), Toast.LENGTH_SHORT).show()
            return
        }

        lifecycleScope.launch {
            val qtyVal = binding.etQuantity.text.toString().trim().replace(",", ".").toDoubleOrNull()
            val requiresRestock = StockPolicy.requiresRestockPolicy(selectedStockPolicy)
            val thresholdVal = if (requiresRestock) {
                resolveEffectiveMinThreshold(binding.etMinThreshold.text?.toString())
            } else {
                0.0
            }
            val packVal = if (requiresRestock) {
                binding.etPackSize.text.toString().trim().replace(",", ".").toDoubleOrNull() ?: 1.0
            } else {
                1.0
            }

            val ingredient = (currentIngredient ?: Ingredient(name = "")).copy(
                name = name,
                quantity = qtyVal,
                unit = binding.etUnit.text.toString(),
                stockPolicy = selectedStockPolicy,
                expirationDate = selectedExpirationDate,
                supplementalInfo = binding.etSupplementalInfo.text.toString(),
                description = binding.etDescription.text.toString(),
                minThreshold = thresholdVal,
                packSize = packVal,
                isOrganic = binding.cbIsOrganic.isChecked,
                toBuy = resolveEffectiveToBuy(
                    isChecked = binding.cbToBuy.isChecked,
                    quantity = qtyVal,
                    stockPolicy = selectedStockPolicy
                ),
                imageUri = resolveActiveImageUri(),
                ocrText = extractedOcrText ?: currentIngredient?.ocrText,
                locationId = selectedLocationId,
                updatedAt = System.currentTimeMillis()
            )

            val isNew = ingredient.id == 0L
            if (isNew) viewModel.insert(ingredient) else viewModel.update(ingredient)

            val barcodeToLearn = pendingUnknownBarcode
            var learnedBarcode = false
            if (!barcodeToLearn.isNullOrBlank()) {
                val localProduct = buildLocalBarcodeProduct(
                    barcode = barcodeToLearn,
                    name = ingredient.name,
                    supplementalInfo = ingredient.supplementalInfo,
                    imageUri = ingredient.imageUri,
                    isOrganic = ingredient.isOrganic
                )
                if (localProduct != null) {
                    withContext(Dispatchers.IO) {
                        try {
                            val offDao = AppDatabase.getDatabase(applicationContext).openFoodFactsDao()
                            OpenFoodFactsRepository(offDao).saveProductLocally(localProduct)
                            learnedBarcode = true
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            LogManager.e(
                                tag = TAG,
                                prefix = TraceMessages.EditIngredient.BARCODE_LEARN_FAILED,
                                throwable = e,
                                fallbackMessage = TraceMessages.EditIngredient.BARCODE_LEARN_FALLBACK
                            )
                        }
                    }
                }
            }

            LogManager.i(
                TAG,
                TraceMessages.EditIngredient.ingredientSaved(isNew, selectedStockPolicy, learnedBarcode)
            )
            Toast.makeText(this@EditIngredientActivity, getString(R.string.toast_ingredient_saved), Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun showDeleteConfirmation() {
        AlertDialog.Builder(this)
            .setTitle(R.string.dialog_delete_ingredient_title)
            .setMessage(R.string.dialog_delete_ingredient_message)
            .setPositiveButton(R.string.supprimer) { _, _ ->
                currentIngredient?.let {
                    LogManager.i(TAG, TraceMessages.EditIngredient.ingredientDeleted(it.id))
                    viewModel.delete(it)
                    finish()
                }
            }
            .setNegativeButton(R.string.annuler, null)
            .show()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) { finish(); return true }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        private const val TAG = "EditIngredientActivity"

        const val EXTRA_LOCATION_ID: String = "location_id"
        const val EXTRA_INGREDIENT_ID: String = "ingredient_id"
        internal const val EXTRA_PREFILLED_NAME: String = "extra_prefilled_name"
        internal const val EXTRA_NAME: String = "extra_name"
        internal const val EXTRA_QTY: String = "extra_qty"
        internal const val EXTRA_UNIT: String = "extra_unit"
        internal const val EXTRA_THRESHOLD: String = "extra_threshold"
        internal const val EXTRA_PACK_SIZE: String = "extra_pack_size"
        internal const val EXTRA_STOCK_POLICY: String = "extra_stock_policy"
        internal const val EXTRA_SUPPLEMENTAL_INFO: String = "extra_supplemental_info"
        internal const val EXTRA_IMAGE_URI: String = "extra_image_uri"
        internal const val EXTRA_IS_ORGANIC: String = "extra_is_organic"
        internal const val EXTRA_BARCODE: String = "extra_barcode"
        internal const val EXTRA_LEARN_BARCODE: String = "extra_learn_barcode"

        /**
         * Construit un [Intent] explicite vers [EditIngredientActivity] (création simple ou édition).
         */
        fun createIntent(
            context: Context,
            ingredientId: Long? = null,
            locationId: Long? = null,
            stockPolicy: String? = null
        ): Intent = Intent(context, EditIngredientActivity::class.java).apply {
            if (ingredientId != null) {
                putExtra(EXTRA_INGREDIENT_ID, ingredientId)
            }
            if (locationId != null) {
                putExtra(EXTRA_LOCATION_ID, locationId)
            }
            stockPolicy?.takeIf { it.isNotBlank() }?.let {
                putExtra(EXTRA_STOCK_POLICY, it)
            }
        }

        /**
         * Construit un [Intent] de création pré-remplie (hors mode catalogue, conserve la politique par défaut `ON_DEMAND`).
         */
        fun createPrefilledIntent(
            context: Context,
            prefilledName: String? = null,
            stockPolicy: String? = null,
            quantity: Double? = null,
            unit: String? = null,
            barcode: String? = null,
            learnBarcode: Boolean = false
        ): Intent = Intent(context, EditIngredientActivity::class.java).apply {
            prefilledName?.takeIf { it.isNotBlank() }?.let {
                putExtra(EXTRA_PREFILLED_NAME, it)
            }
            stockPolicy?.takeIf { it.isNotBlank() }?.let {
                putExtra(EXTRA_STOCK_POLICY, it)
            }
            if (quantity != null && quantity > 0.0) {
                putExtra(EXTRA_QTY, quantity)
            }
            unit?.takeIf { it.isNotBlank() }?.let {
                putExtra(EXTRA_UNIT, it.trim())
            }
            barcode?.takeIf { it.isNotBlank() }?.let {
                putExtra(EXTRA_BARCODE, it)
                putExtra(EXTRA_LEARN_BARCODE, learnBarcode)
            }
        }

        /**
         * Construit un [Intent] de création d'ingrédient pré-rempli depuis le catalogue standard,
         * une fiche produit Open Food Facts ou un article de liste de courses.
         */
        fun createCatalogIntent(
            context: Context,
            name: String,
            quantity: Double? = null,
            unit: String? = null,
            minThreshold: Double? = null,
            packSize: Double? = null,
            stockPolicy: String? = null,
            locationId: Long? = null,
            supplementalInfo: String? = null,
            imageUri: String? = null,
            isOrganic: Boolean = false,
            barcode: String? = null,
            learnBarcode: Boolean = false
        ): Intent = Intent(context, EditIngredientActivity::class.java).apply {
            putExtra(EXTRA_NAME, name)
            if (quantity != null) {
                putExtra(EXTRA_QTY, quantity)
            }
            unit?.takeIf { it.isNotBlank() }?.let {
                putExtra(EXTRA_UNIT, it.trim())
            }
            if (minThreshold != null) {
                putExtra(EXTRA_THRESHOLD, minThreshold)
            }
            if (packSize != null) {
                putExtra(EXTRA_PACK_SIZE, packSize)
            }
            stockPolicy?.takeIf { it.isNotBlank() }?.let {
                putExtra(EXTRA_STOCK_POLICY, it)
            }
            if (locationId != null) {
                putExtra(EXTRA_LOCATION_ID, locationId)
            }
            supplementalInfo?.takeIf { it.isNotBlank() }?.let {
                putExtra(EXTRA_SUPPLEMENTAL_INFO, it)
            }
            imageUri?.takeIf { it.isNotBlank() }?.let {
                putExtra(EXTRA_IMAGE_URI, it)
            }
            if (isOrganic) {
                putExtra(EXTRA_IS_ORGANIC, true)
            }
            barcode?.takeIf { it.isNotBlank() }?.let {
                putExtra(EXTRA_BARCODE, it)
                putExtra(EXTRA_LEARN_BARCODE, learnBarcode)
            }
        }

        /**
         * Construit un [Intent] d'association non destructive d'un code-barres / produit Open Food Facts
         * à une fiche ingrédient déjà existante ([ingredientId]).
         */
        fun createBarcodeLinkIntent(
            context: Context,
            ingredientId: Long,
            barcode: String? = null,
            learnBarcode: Boolean = false,
            supplementalInfo: String? = null,
            imageUri: String? = null,
            isOrganic: Boolean = false,
            quantity: Double? = null,
            unit: String? = null
        ): Intent = Intent(context, EditIngredientActivity::class.java).apply {
            putExtra(EXTRA_INGREDIENT_ID, ingredientId)
            barcode?.takeIf { it.isNotBlank() }?.let {
                putExtra(EXTRA_BARCODE, it)
                putExtra(EXTRA_LEARN_BARCODE, learnBarcode)
            }
            supplementalInfo?.takeIf { it.isNotBlank() }?.let {
                putExtra(EXTRA_SUPPLEMENTAL_INFO, it)
            }
            imageUri?.takeIf { it.isNotBlank() }?.let {
                putExtra(EXTRA_IMAGE_URI, it)
            }
            if (isOrganic) {
                putExtra(EXTRA_IS_ORGANIC, true)
            }
            if (quantity != null && quantity > 0.0) {
                putExtra(EXTRA_QTY, quantity)
            }
            unit?.takeIf { it.isNotBlank() }?.let {
                putExtra(EXTRA_UNIT, it.trim())
            }
        }

        /**
         * Sélectionne la ligne OCR la plus pertinente (quantité + lettres Unicode prioritaire, hors codes-barres).
         */
        internal fun selectBestOcrIngredientLine(ocrText: String?): String? {
            if (ocrText.isNullOrBlank()) return null
            val lines = ocrText.lines()
                .map { it.trim() }
                .filter { it.length > 2 && !OcrRegexes.Packaging.BARCODE_DIGITS.containsMatchIn(it) }
            return lines.firstOrNull { OcrRegexes.Packaging.QUANTITY_LETTER_LINE.containsMatchIn(it) }
                ?: lines.firstOrNull()
        }

        /**
         * Construit le chemin hiérarchique complet d'une localisation avec garde anti-cycle.
         */
        internal fun buildLocationPath(location: Location, allLocations: List<Location>): String {
            val byId = allLocations.associateBy { it.id }
            val path = mutableListOf<String>()
            val visited = mutableSetOf<Long>()
            var current: Location? = location
            while (current != null && visited.add(current.id)) {
                path.add(0, current.name)
                current = current.parentId?.let { byId[it] }
            }
            return path.joinToString(" > ")
        }

        fun calculateQuantityStep(unit: String): Double {
            val cleanUnit = unit.lowercase().trim()
            return when {
                cleanUnit.contains("g") || cleanUnit.contains("ml") || cleanUnit.contains("cl") -> 50.0
                else -> 1.0
            }
        }

        fun formatQuantity(value: Double): String {
            return if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
        }

        /**
         * Détermine la politique de stock par défaut à la création d'un ingrédient :
         * - Politique explicite si fournie et valide (`PERMANENT`, `ON_DEMAND` ou `GARDEN`).
         * - `PERMANENT` pour un article pré-rempli depuis le catalogue standard.
         * - `ON_DEMAND` pour un ajout libre (évite les faux positifs dans la liste de courses).
         */
        fun resolveDefaultStockPolicy(hasCatalogExtras: Boolean, explicitStockPolicy: String? = null): String {
            val cleanExplicit = explicitStockPolicy?.trim()?.uppercase()
            if (StockPolicy.isValid(cleanExplicit)) {
                return cleanExplicit!!
            }
            return if (hasCatalogExtras) StockPolicy.PERMANENT else StockPolicy.ON_DEMAND
        }

        /**
         * Résout le seuil minimum d'alerte à sauvegarder à partir de la saisie utilisateur :
         * retourne `0.0` si le champ est vide/invalide ou négatif (évite l'alerte immédiate « Stock bas »).
         */
        fun resolveEffectiveMinThreshold(rawThresholdInput: String?): Double {
            val parsed = rawThresholdInput?.trim()?.replace(",", ".")?.toDoubleOrNull() ?: return 0.0
            return parsed.coerceAtLeast(0.0)
        }

        /**
         * Formate un timestamp epoch-ms de date de congélation/DLC en `dd/MM/yyyy` (ou chaîne vide si null).
         */
        fun formatExpirationDate(timestampMillis: Long?): String {
            if (timestampMillis == null) return ""
            return SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(Date(timestampMillis))
        }

        /**
         * Convertit une date calendrier (année, mois 0-indexé, jour) en timestamp epoch-ms à minuit local.
         */
        fun toStartOfDayMillis(year: Int, monthZeroBased: Int, dayOfMonth: Int): Long {
            return Calendar.getInstance().apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, monthZeroBased)
                set(Calendar.DAY_OF_MONTH, dayOfMonth)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }

        /**
         * Données extraites d'un produit OpenFoodFacts scanné par code-barres pour pré-remplir le formulaire.
         */
        data class BarcodePrefill(
            val name: String,
            val quantity: Double?,
            val unit: String?,
            val supplementalInfo: String?,
            val imageUrl: String? = null,
            val isOrganic: Boolean = false
        )

        /**
         * Résultat de la fusion non destructive entre les champs déjà saisis dans le formulaire
         * et les données Open Food Facts d'un produit scanné.
         */
        data class MergedBarcodeFields(
            val name: String,
            val quantity: String,
            val unit: String,
            val supplementalInfo: String,
            val imageUrl: String?,
            val isOrganic: Boolean = false
        )

        /**
         * Extrait le nom, la quantité de départ (`1` unité/paquet scanné), les informations complémentaires
         * (marque + contenance nette, ex. `"A. Barbagallo Di Mauro srl • 250 g"`) et la photo du packaging
         * d'un [OpenFoodFactsProduct] scanné.
         *
         * Lorsqu'un [canonicalResolver] est fourni et que le titre produit est dans une langue étrangère
         * reconnue dans la taxonomie (ex. `"Lasaña integral"`, `"Jacqmotte Koffie Moka 500GR"`),
         * le nom canonique français (`"Lasagnes"`, `"Café"`) est utilisé comme nom principal et
         * le libellé commercial d'origine est préservé dans [BarcodePrefill.supplementalInfo].
         * Retourne `null` si le produit ne comporte ni nom ni marque exploitable.
         */
        fun buildBarcodePrefill(
            product: OpenFoodFactsProduct,
            canonicalResolver: CanonicalIngredientResolver? = null,
            targetLanguage: String = Locale.getDefault().language
        ): BarcodePrefill? {
            val rawName = product.productName?.trim().orEmpty()
            val primaryBrand = product.brand
                ?.split(",")
                ?.firstOrNull { it.isNotBlank() }
                ?.trim()
                .orEmpty()
            val rawResolvedName = when {
                rawName.isNotEmpty() -> rawName
                primaryBrand.isNotEmpty() -> primaryBrand
                else -> return null
            }
            val capitalizedOriginal = rawResolvedName.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
            }

            val foreignMatch = if (rawName.isNotEmpty() && targetLanguage.equals("fr", ignoreCase = true)) {
                canonicalResolver?.resolveForeignNameToFrench(rawName)
            } else {
                null
            }
            val resolvedName = if (foreignMatch != null) {
                foreignMatch.frenchCanonicalName.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
                }
            } else {
                capitalizedOriginal
            }
            val originalLabelNote = if (foreignMatch != null && !capitalizedOriginal.equals(resolvedName, ignoreCase = true)) {
                capitalizedOriginal
            } else {
                null
            }

            val brandAlreadyPresent = primaryBrand.isEmpty() ||
                resolvedName.contains(primaryBrand, ignoreCase = true) ||
                (originalLabelNote != null && originalLabelNote.contains(primaryBrand, ignoreCase = true))
            val brandNote = if (!brandAlreadyPresent) primaryBrand else null

            val qtyStr = product.quantityStr
                ?.trim()
                ?.replace(OcrRegexes.Packaging.ESTIMATED_SIGN_SUFFIX, "")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }

            val (dedupedOriginalNote, effectiveQtyStr) = if (originalLabelNote != null) {
                val (cleanLabel, keptQty) = deduplicateLabelAndQuantity(originalLabelNote, qtyStr)
                cleanLabel.takeIf { it.isNotBlank() } to keptQty
            } else {
                null to qtyStr
            }

            val supplemental = listOfNotNull(dedupedOriginalNote, brandNote, effectiveQtyStr)
                .joinToString(" • ")
                .ifBlank { null }

            val cleanImageUrl = product.imageUrl?.trim()?.takeIf { it.isNotEmpty() }

            return BarcodePrefill(
                name = resolvedName,
                quantity = 1.0,
                unit = null,
                supplementalInfo = supplemental,
                imageUrl = cleanImageUrl,
                isOrganic = product.isOrganic
            )
        }

        private fun normalizeMeasureUnit(rawUnit: String): String {
            return when (rawUnit.lowercase(Locale.ROOT)) {
                "gr", "grs" -> "g"
                "lt" -> "l"
                else -> rawUnit.lowercase(Locale.ROOT)
            }
        }

        private fun parseQuantityMeasure(raw: String): Pair<Double, String>? {
            val match = OcrRegexes.Packaging.MEASURE.matchEntire(raw.trim()) ?: return null
            val value = match.groupValues[1].replace(",", ".").toDoubleOrNull() ?: return null
            val unit = normalizeMeasureUnit(match.groupValues[2])
            return value to unit
        }

        /**
         * Évite la répétition du grammage/volume entre un libellé commercial d'origine et la contenance
         * (ex. `"Jacqmotte Koffie Moka 500GR"` + `"500 g"` → `"Jacqmotte Koffie Moka"` + `"500 g"`).
         *
         * - Si une contenance équivalente termine le libellé, retire ce suffixe brut pour garder la contenance propre à droite.
         * - Si elle apparaît au milieu du libellé, omet la contenance redondante (`null`).
         */
        fun deduplicateLabelAndQuantity(label: String, quantityStr: String?): Pair<String, String?> {
            val cleanQty = quantityStr?.trim()?.takeIf { it.isNotEmpty() } ?: return label to null
            val targetMeasure = parseQuantityMeasure(cleanQty) ?: return label to cleanQty

            val matchingOccurrences = OcrRegexes.Packaging.MEASURE.findAll(label).filter { match ->
                val value = match.groupValues[1].replace(",", ".").toDoubleOrNull()
                val unit = normalizeMeasureUnit(match.groupValues[2])
                value != null && value == targetMeasure.first && unit == targetMeasure.second
            }.toList()

            if (matchingOccurrences.isEmpty()) {
                return label to cleanQty
            }

            val lastMatch = matchingOccurrences.last()
            val trailingText = label.substring(lastMatch.range.last + 1).trim(' ', '-', '•', ',', ')')
            return if (trailingText.isEmpty()) {
                val strippedLabel = label.substring(0, lastMatch.range.first).trimEnd(' ', '-', '•', ',', '(')
                strippedLabel to cleanQty
            } else {
                label to null
            }
        }

        /**
         * Fusionne un [BarcodePrefill] dans le formulaire sans jamais écraser un champ déjà rempli par l'utilisateur
         * (nom français, quantité en stock, unité, statut Bio déjà coché), tout en enrichissant `supplementalInfo`
         * avec la contenance packaging lorsqu'elle manquait encore, et en appliquant toujours la photo du packaging.
         */
        fun mergeBarcodePrefill(
            currentName: String,
            currentQuantity: String,
            currentUnit: String,
            currentSupplementalInfo: String,
            currentIsOrganic: Boolean = false,
            prefill: BarcodePrefill
        ): MergedBarcodeFields {
            val finalName = currentName.trim().ifEmpty { prefill.name }
            val finalQuantity = currentQuantity.trim().ifEmpty {
                prefill.quantity?.let { formatQuantity(it) }.orEmpty()
            }
            val finalUnit = currentUnit.trim().ifEmpty { prefill.unit.orEmpty() }
            val finalSupplemental = mergeSupplementalInfo(currentSupplementalInfo, prefill.supplementalInfo)

            return MergedBarcodeFields(
                name = finalName,
                quantity = finalQuantity,
                unit = finalUnit,
                supplementalInfo = finalSupplemental,
                imageUrl = prefill.imageUrl,
                isOrganic = currentIsOrganic || prefill.isOrganic
            )
        }

        /**
         * Enrichit [currentSupplementalInfo] avec les informations packaging issues d'Open Food Facts
         * sans jamais écraser une note ou une contenance déjà présente :
         * - si [currentSupplementalInfo] est vide -> applique [prefillSupplemental] ;
         * - si [prefillSupplemental] englobe déjà [currentSupplementalInfo] (ex. `"Campina"` -> `"Campina • 500 ml"`)
         *   -> adopte la version enrichie ;
         * - si [currentSupplementalInfo] ne contient pas encore de contenance mesurable (`g`, `ml`, `cl`, `l`…)
         *   et que [prefillSupplemental] en fournit une -> ajoute uniquement cette contenance (`" • 500 ml"`).
         */
        internal fun mergeSupplementalInfo(currentSupplementalInfo: String, prefillSupplemental: String?): String {
            val cleanCurrent = currentSupplementalInfo.trim()
            val cleanPrefill = prefillSupplemental?.trim().orEmpty()
            if (cleanCurrent.isEmpty()) return cleanPrefill
            if (cleanPrefill.isEmpty()) return cleanCurrent

            if (cleanPrefill.contains(cleanCurrent, ignoreCase = true) && cleanPrefill.length > cleanCurrent.length) {
                return cleanPrefill
            }
            if (!OcrRegexes.Packaging.MEASURE.containsMatchIn(cleanCurrent)) {
                val measureSegment = cleanPrefill
                    .split("•")
                    .map { it.trim() }
                    .lastOrNull { OcrRegexes.Packaging.MEASURE.containsMatchIn(it) }
                if (!measureSegment.isNullOrEmpty() && !cleanCurrent.contains(measureSegment, ignoreCase = true)) {
                    return "$cleanCurrent • $measureSegment"
                }
            }
            return cleanCurrent
        }

        /**
         * Extrait un indice de marque / producteur depuis le champ d'information supplémentaire
         * (ex. `"La Bio Idea • 250 g"` → `"La Bio Idea"`), en ignorant les pures contenances
         * numériques (ex. `"500 g"`, `"1,5 L"`, `"6 x 1 L"`).
         */
        fun extractBrandHint(supplementalInfo: String?): String {
            val firstSegment = supplementalInfo
                ?.split("•")
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (firstSegment.isBlank()) return ""
            return if (OcrRegexes.Packaging.PURE_QUANTITY_SEGMENT.matches(firstSegment)) "" else firstSegment
        }

        /**
         * Retourne la date maximale autorisée dans le [DatePickerDialog] :
         * - pour [StockPolicy.GARDEN] (date de congélation / mise en bocal) : bornée à aujourd'hui ([nowMillis]),
         *   les dates futures n'ayant pas de sens ;
         * - pour [StockPolicy.PERMANENT] et [StockPolicy.ON_DEMAND] (DLC) : `null` (dates futures autorisées).
         */
        fun resolveDatePickerMaxDateMillis(
            stockPolicy: String,
            nowMillis: Long = System.currentTimeMillis()
        ): Long? {
            return if (stockPolicy.equals(StockPolicy.GARDEN, ignoreCase = true)) {
                nowMillis
            } else {
                null
            }
        }

        /**
         * Détermine si l'option « À acheter (ajouter à la liste de courses) » doit être affichée :
         * uniquement lorsque la quantité est vide ou `<= 0` et que la politique n'est pas [StockPolicy.PERMANENT]
         * (un article permanent à 0 figure déjà automatiquement dans la liste de courses).
         */
        fun shouldShowToBuyOption(quantityText: String?, stockPolicy: String): Boolean {
            if (StockPolicy.requiresRestockPolicy(stockPolicy)) {
                return false
            }
            val parsedQty = quantityText?.trim()?.replace(",", ".")?.toDoubleOrNull()
            return parsedQty == null || parsedQty <= 0.0
        }

        /**
         * Calcule la valeur effective de [Ingredient.toBuy] à persister :
         * retourne `true` uniquement si la case est cochée, que la quantité est nulle ou `<= 0`
         * et que l'article n'est pas sous politique [StockPolicy.PERMANENT].
         */
        fun resolveEffectiveToBuy(isChecked: Boolean, quantity: Double?, stockPolicy: String): Boolean {
            if (!isChecked || StockPolicy.requiresRestockPolicy(stockPolicy)) {
                return false
            }
            return quantity == null || quantity <= 0.0
        }

        /**
         * Construit une fiche locale [OpenFoodFactsProduct] à enregistrer dans Room lorsqu'un code-barres
         * inconnu en ligne est associé manuellement à un ingrédient, permettant une reconnaissance
         * instantanée (et hors-ligne) lors des scans ultérieurs.
         */
        fun buildLocalBarcodeProduct(
            barcode: String?,
            name: String,
            supplementalInfo: String?,
            imageUri: String?,
            isOrganic: Boolean
        ): OpenFoodFactsProduct? {
            val cleanBarcode = barcode
                ?.let { com.chefinventory.app.network.OpenFoodFactsApiClient.resolveBarcodeLookupKey(it) }
                ?.takeIf { it.isNotBlank() }
                ?: return null
            val cleanName = name.trim().takeIf { it.isNotBlank() } ?: return null

            val segments = supplementalInfo
                ?.split("•")
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                .orEmpty()

            val (brand, quantityStr) = when {
                segments.isEmpty() -> null to null
                segments.size == 1 -> {
                    val only = segments.first()
                    if (extractBrandHint(only).isNotEmpty()) only to null else null to only
                }
                else -> segments.dropLast(1).joinToString(" • ") to segments.last()
            }

            return OpenFoodFactsProduct(
                barcode = cleanBarcode,
                productName = cleanName,
                brand = brand,
                quantityStr = quantityStr,
                imageUrl = imageUri?.trim()?.takeIf { it.isNotBlank() },
                isOrganic = isOrganic,
                timestampAdded = System.currentTimeMillis()
            )
        }

        /**
         * Met à jour la ligne `EAN: <clé>` (7 chiffres pour un code vrac GS1 `20`–`29`, code complet sinon)
         * dans le champ Description / Notes afin qu'il reste visible, recherchable dans le garde-manger
         * et reconnu automatiquement par le Mode Sortie du scanner.
         *
         * Toute ancienne ligne `EAN: …` est remplacée pour ne conserver que le dernier code scanné,
         * tout en préservant intégralement les autres notes de l'utilisateur.
         */
        fun mergeBarcodeIntoDescription(currentDescription: String, barcode: String?): String {
            val cleanCurrent = currentDescription.trim()
            val cleanBarcode = barcode
                ?.let { com.chefinventory.app.network.OpenFoodFactsApiClient.resolveBarcodeLookupKey(it) }
                ?.takeIf { it.isNotBlank() }
                ?: return cleanCurrent
            val remainingLines = cleanCurrent
                .lines()
                .map { it.trimEnd() }
                .filter { line -> !OcrRegexes.Packaging.EAN_LINE.matches(line.trim()) }
                .dropLastWhile { it.isBlank() }
            val eanLine = "EAN: $cleanBarcode"
            return if (remainingLines.isEmpty()) {
                eanLine
            } else {
                (remainingLines + eanLine).joinToString("\n")
            }
        }
    }
}
