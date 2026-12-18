package com.chefinventory.app.ui.actvity

import android.app.DatePickerDialog
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Log
import android.view.MenuItem
import android.widget.ArrayAdapter
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.isVisible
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
import com.chefinventory.app.ui.viewmodel.EditIngredientViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.chefinventory.app.utils.BitmapUtils
import com.chefinventory.app.utils.ImageCaptureUtil
import com.chefinventory.app.utils.IngredientParser
import com.chefinventory.app.utils.TextRecognitionHelper
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class EditIngredientActivity : AppCompatActivity() {

    private lateinit var binding: ActivityEditIngredientBinding
    private lateinit var imageCaptureUtil: ImageCaptureUtil
    private lateinit var textRecognitionHelper: TextRecognitionHelper
    
    private var currentIngredient: Ingredient? = null
    private var newBitmap: Bitmap? = null
    private var locations: List<Location> = emptyList()
    private var selectedLocationId: Long? = null
    private var extractedOcrText: String? = null
    private var selectedStockPolicy: String = StockPolicy.ON_DEMAND
    private var selectedExpirationDate: Long? = null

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

        if (ingredientId != -1L) {
            binding.btnDelete.isVisible = true
            viewModel.loadIngredient(ingredientId)
            viewModel.ingredient.observe(this) { ingredient ->
                if (ingredient != null) {
                    currentIngredient = ingredient
                    selectedLocationId = ingredient.locationId
                    updateUI(ingredient)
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
            }
        }

        binding.btnTakePicture.setOnClickListener { imageCaptureUtil.start() }
        binding.btnScanBarcode.setOnClickListener { launchBarcodeScanner() }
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

    /**
     * Construit récursivement le chemin complet d'une localisation.
     */
    private fun buildLocationPath(location: Location, allLocations: List<Location>): String {
        val path = mutableListOf<String>()
        var current: Location? = location
        while (current != null) {
            path.add(0, current.name)
            current = allLocations.find { it.id == current.parentId }
        }
        return path.joinToString(" > ")
    }

    private fun setupImageCapture() {
        imageCaptureUtil = ImageCaptureUtil(this) { uri ->
            if (uri != null) {
                binding.ivIngredient.isVisible = true
                binding.ivIngredient.load(uri)
                viewModel.setImageUri(uri)
                newBitmap = BitmapUtils.getBitmapFromUri(this, uri)
                newBitmap?.let { runOcr(it) }
            }
        }
    }

    private fun runOcr(bitmap: Bitmap) {
        lifecycleScope.launch {
            try {
                extractedOcrText = textRecognitionHelper.recognizeText(bitmap)
                if (!extractedOcrText.isNullOrBlank()) {
                    val lines = extractedOcrText!!.lines()
                        .map { it.trim() }
                        .filter { it.length > 2 && !it.contains(Regex("[0-9]{8,13}")) }

                    val ingredientLine = lines.firstOrNull { it.matches(Regex(".*\\d.*[a-zA-Z].*")) } ?: lines.firstOrNull()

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
                        Toast.makeText(this@EditIngredientActivity, getString(R.string.toast_ingredient_detected), Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                Log.e("EditIngredient", "OCR failed", e)
            }
        }
    }

    private fun launchBarcodeScanner() {
        try {
            val options = GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_EAN_13,
                    Barcode.FORMAT_EAN_8,
                    Barcode.FORMAT_UPC_A,
                    Barcode.FORMAT_UPC_E
                )
                .enableAutoZoom()
                .build()

            GmsBarcodeScanning.getClient(this, options)
                .startScan()
                .addOnSuccessListener { barcode ->
                    val rawValue = barcode.rawValue?.trim()
                    if (!rawValue.isNullOrBlank()) {
                        lookupBarcodeAndPrefill(rawValue)
                    }
                }
                .addOnFailureListener { e ->
                    Toast.makeText(
                        this,
                        getString(R.string.toast_camera_scan_cancelled, e.message ?: ""),
                        Toast.LENGTH_SHORT
                    ).show()
                }
        } catch (e: Throwable) {
            Toast.makeText(
                this,
                getString(R.string.toast_camera_viewfinder_error, e.message ?: ""),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun lookupBarcodeAndPrefill(barcode: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            val offRepo = OpenFoodFactsRepository(AppDatabase.getDatabase(applicationContext).openFoodFactsDao())
            val product = offRepo.getProductByBarcode(barcode)
            val prefill = product?.let { buildBarcodePrefill(it) }
            withContext(Dispatchers.Main) {
                if (prefill != null) {
                    binding.etName.setText(prefill.name)
                    prefill.quantity?.let { binding.etQuantity.setText(formatQuantity(it)) }
                    if (!prefill.unit.isNullOrBlank()) {
                        binding.etUnit.setText(prefill.unit)
                    }
                    if (!prefill.supplementalInfo.isNullOrBlank() && binding.etSupplementalInfo.text.isNullOrBlank()) {
                        binding.etSupplementalInfo.setText(prefill.supplementalInfo)
                    }
                    Toast.makeText(
                        this@EditIngredientActivity,
                        getString(R.string.edit_ingredient_barcode_found, prefill.name),
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        this@EditIngredientActivity,
                        getString(R.string.edit_ingredient_barcode_not_found, barcode),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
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

    private fun updateUI(ingredient: Ingredient) {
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
        selectedExpirationDate = ingredient.expirationDate
        updateExpirationDateDisplay()

        ingredient.imageUri?.let {
            binding.ivIngredient.isVisible = true
            binding.ivIngredient.load(it.toUri())
        }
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
                imageUri = viewModel.imageUri.value?.toString() ?: currentIngredient?.imageUri,
                ocrText = extractedOcrText ?: currentIngredient?.ocrText,
                locationId = selectedLocationId,
                updatedAt = System.currentTimeMillis()
            )

            if (ingredient.id == 0L) viewModel.insert(ingredient) else viewModel.update(ingredient)
            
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
        const val EXTRA_LOCATION_ID: String = "location_id"
        const val EXTRA_INGREDIENT_ID: String = "ingredient_id"
        const val EXTRA_PREFILLED_NAME: String = "extra_prefilled_name"
        const val EXTRA_NAME: String = "extra_name"
        const val EXTRA_QTY: String = "extra_qty"
        const val EXTRA_UNIT: String = "extra_unit"
        const val EXTRA_THRESHOLD: String = "extra_threshold"
        const val EXTRA_PACK_SIZE: String = "extra_pack_size"
        const val EXTRA_STOCK_POLICY: String = "extra_stock_policy"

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
            val supplementalInfo: String?
        )

        /**
         * Extrait le nom, la quantité, l'unité et la marque d'un [OpenFoodFactsProduct] scanné.
         * Retourne `null` si le produit ne comporte ni nom ni marque exploitable.
         */
        fun buildBarcodePrefill(product: OpenFoodFactsProduct): BarcodePrefill? {
            val rawName = product.productName?.trim().orEmpty()
            val rawBrand = product.brand?.trim().orEmpty()
            val resolvedName = when {
                rawName.isNotEmpty() -> rawName
                rawBrand.isNotEmpty() -> rawBrand
                else -> return null
            }
            val qtyStr = product.quantityStr?.trim().orEmpty()
            val parsedQty = if (qtyStr.isNotEmpty()) {
                IngredientParser.parse(qtyStr)
            } else {
                null
            }
            val brandNote = if (rawBrand.isNotEmpty() && !resolvedName.contains(rawBrand, ignoreCase = true)) {
                rawBrand
            } else {
                null
            }
            return BarcodePrefill(
                name = resolvedName,
                quantity = parsedQty?.quantity,
                unit = parsedQty?.unit,
                supplementalInfo = brandNote
            )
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
    }
}
