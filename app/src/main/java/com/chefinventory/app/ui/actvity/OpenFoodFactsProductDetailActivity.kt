package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import coil.load
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.databinding.ActivityOpenFoodFactsProductDetailBinding
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.model.effectiveQuantity
import com.chefinventory.app.network.OpenFoodFactsApiClient
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repository.OpenFoodFactsRepository
import com.chefinventory.app.ui.viewmodel.OpenFoodFactsProductDetailViewModel
import com.chefinventory.app.utils.CanonicalIngredientResolver
import com.chefinventory.app.utils.TextNormalizer
import com.chefinventory.app.utils.TraceMessages
import com.parabd.lib.traceability.utils.LogManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Écran d'IHM de consultation et d'édition visuelle des fiches ingrédients et produits Open*Facts (Niveau 2).
 */
class OpenFoodFactsProductDetailActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "OFFProductDetail"
        private const val CATEGORY_FOOD_GENERIC = "Alimentation"

        const val EXTRA_BARCODE: String = "EXTRA_BARCODE"
        const val EXTRA_TAXONOMY_ID: String = "EXTRA_TAXONOMY_ID"
        const val EXTRA_CLEAN_NAME: String = "EXTRA_CLEAN_NAME"
        const val EXTRA_CATEGORY: String = "EXTRA_CATEGORY"

        /**
         * Construit un [Intent] explicite vers [OpenFoodFactsProductDetailActivity] pour un code-barres.
         */
        fun createIntentForBarcode(
            context: Context,
            barcode: String,
            cleanName: String? = null
        ): Intent = Intent(context, OpenFoodFactsProductDetailActivity::class.java).apply {
            putExtra(EXTRA_BARCODE, barcode)
            if (cleanName != null) {
                putExtra(EXTRA_CLEAN_NAME, cleanName)
            }
        }

        /**
         * Construit un [Intent] explicite vers [OpenFoodFactsProductDetailActivity] pour une entrée de taxonomie.
         */
        fun createIntentForTaxonomy(
            context: Context,
            taxonomyId: Long,
            cleanName: String,
            category: String? = null
        ): Intent = Intent(context, OpenFoodFactsProductDetailActivity::class.java).apply {
            putExtra(EXTRA_TAXONOMY_ID, taxonomyId)
            putExtra(EXTRA_CLEAN_NAME, cleanName)
            putExtra(EXTRA_CATEGORY, category)
        }

        /**
         * Met en majuscule la première lettre du nom canonique de taxonomie.
         */
        internal fun formatTaxonomyDisplayName(cleanName: String): String =
            cleanName.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }

        /**
         * Résout le libellé de catégorie à afficher pour une fiche [taxonomy].
         */
        internal fun resolveTaxonomyCategoryDisplay(
            taxonomy: OpenFoodFactsTaxonomy,
            fallbackCategory: String
        ): String = when {
            !taxonomy.ecobalyseCategory.isNullOrBlank() -> taxonomy.ecobalyseCategory
            !taxonomy.category.isNullOrBlank() && taxonomy.category != CATEGORY_FOOD_GENERIC -> taxonomy.category
            else -> fallbackCategory
        }

        /**
         * Filtre la liste des ingrédients existants proposés dans le sélecteur d'association.
         */
        internal fun filterPickerIngredients(
            rankedIngredients: List<Ingredient>,
            rawQuery: String
        ): List<Ingredient> {
            val q = TextNormalizer.normalize(rawQuery)
            if (q.isEmpty()) return rankedIngredients
            return rankedIngredients.filter { ingr ->
                TextNormalizer.normalize(ingr.name).contains(q) ||
                    TextNormalizer.normalize(ingr.supplementalInfo.orEmpty()).contains(q)
            }
        }

        /**
         * Construit l'[Intent] vers [EditIngredientActivity] pré-rempli avec toutes les informations
         * connues du produit scanné ([product]) ou de la fiche taxonomie ([taxonomy]), ou vierge en
         * mode création manuelle lorsque le code-barres n'existe dans aucune base Open*Facts.
         */
        fun buildPrefilledEditIngredientIntent(
            context: Context,
            product: OpenFoodFactsProduct?,
            taxonomy: OpenFoodFactsTaxonomy?,
            canonicalResolver: CanonicalIngredientResolver? = null,
            unmatchedBarcode: String? = null
        ): Intent {
            val scannedWeightGrams = unmatchedBarcode
                ?.let { OpenFoodFactsApiClient.extractInStoreWeightGrams(it) }
            return Intent(context, EditIngredientActivity::class.java).apply {
                putExtra(EditIngredientActivity.EXTRA_STOCK_POLICY, StockPolicy.ON_DEMAND)
                if (product != null) {
                    val prefill = EditIngredientActivity.buildBarcodePrefill(product, canonicalResolver)
                    if (prefill != null) {
                        putExtra(EditIngredientActivity.EXTRA_NAME, prefill.name)
                        if (scannedWeightGrams != null) {
                            putExtra(EditIngredientActivity.EXTRA_QTY, scannedWeightGrams)
                            putExtra(EditIngredientActivity.EXTRA_UNIT, "g")
                        } else {
                            putExtra(EditIngredientActivity.EXTRA_QTY, prefill.quantity ?: 1.0)
                            prefill.unit?.takeIf { it.isNotBlank() }?.let {
                                putExtra(EditIngredientActivity.EXTRA_UNIT, it)
                            }
                        }
                        prefill.supplementalInfo?.takeIf { it.isNotBlank() }?.let {
                            putExtra(EditIngredientActivity.EXTRA_SUPPLEMENTAL_INFO, it)
                        }
                        prefill.imageUrl?.takeIf { it.isNotBlank() }?.let {
                            putExtra(EditIngredientActivity.EXTRA_IMAGE_URI, it)
                        }
                        putExtra(EditIngredientActivity.EXTRA_IS_ORGANIC, prefill.isOrganic)
                    }
                    val lookupKey = OpenFoodFactsApiClient
                        .resolveBarcodeLookupKey(product.barcode)
                        .takeIf { it.isNotBlank() }
                    if (lookupKey != null) {
                        putExtra(EditIngredientActivity.EXTRA_BARCODE, lookupKey)
                        putExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, false)
                    }
                } else if (taxonomy != null && taxonomy.cleanName.isNotBlank()) {
                    putExtra(
                        EditIngredientActivity.EXTRA_PREFILLED_NAME,
                        formatTaxonomyDisplayName(taxonomy.cleanName.trim())
                    )
                } else {
                    val lookupKey = unmatchedBarcode
                        ?.let { OpenFoodFactsApiClient.resolveBarcodeLookupKey(it) }
                        ?.takeIf { it.isNotBlank() }
                    if (lookupKey != null) {
                        putExtra(EditIngredientActivity.EXTRA_BARCODE, lookupKey)
                        putExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, true)
                    }
                    if (scannedWeightGrams != null) {
                        putExtra(EditIngredientActivity.EXTRA_QTY, scannedWeightGrams)
                        putExtra(EditIngredientActivity.EXTRA_UNIT, "g")
                    }
                }
            }
        }

        /**
         * Construit l'[Intent] vers [EditIngredientActivity] pour associer le produit scanné ou le
         * code-barres inconnu ([scannedBarcode]) à une fiche existante ([existingIngredientId])
         * sans créer de doublon ni écraser les données déjà renseignées.
         */
        fun buildLinkExistingIngredientIntent(
            context: Context,
            existingIngredientId: Long,
            product: OpenFoodFactsProduct?,
            canonicalResolver: CanonicalIngredientResolver? = null,
            scannedBarcode: String? = null
        ): Intent {
            val rawBarcode = product?.barcode?.takeIf { it.isNotBlank() } ?: scannedBarcode
            val lookupKey = rawBarcode
                ?.let { OpenFoodFactsApiClient.resolveBarcodeLookupKey(it) }
                ?.takeIf { it.isNotBlank() }
            val scannedWeightGrams = scannedBarcode
                ?.let { OpenFoodFactsApiClient.extractInStoreWeightGrams(it) }

            return Intent(context, EditIngredientActivity::class.java).apply {
                putExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, existingIngredientId)
                if (lookupKey != null) {
                    putExtra(EditIngredientActivity.EXTRA_BARCODE, lookupKey)
                    putExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, product == null)
                }
                if (product != null) {
                    val prefill = EditIngredientActivity.buildBarcodePrefill(product, canonicalResolver)
                    if (prefill != null) {
                        prefill.supplementalInfo?.takeIf { it.isNotBlank() }?.let {
                            putExtra(EditIngredientActivity.EXTRA_SUPPLEMENTAL_INFO, it)
                        }
                        prefill.imageUrl?.takeIf { it.isNotBlank() }?.let {
                            putExtra(EditIngredientActivity.EXTRA_IMAGE_URI, it)
                        }
                        putExtra(EditIngredientActivity.EXTRA_IS_ORGANIC, prefill.isOrganic)
                    }
                }
                if (scannedWeightGrams != null) {
                    putExtra(EditIngredientActivity.EXTRA_QTY, scannedWeightGrams)
                    putExtra(EditIngredientActivity.EXTRA_UNIT, "g")
                }
            }
        }

        /**
         * Trie les ingrédients existants du garde-manger en remontant en tête ceux dont le nom
         * correspond au produit scanné (ou à la fiche taxonomie), puis par ordre alphabétique.
         */
        internal fun rankExistingIngredientsForProduct(
            ingredients: List<Ingredient>,
            product: OpenFoodFactsProduct?,
            taxonomy: OpenFoodFactsTaxonomy?
        ): List<Ingredient> {
            val hintNorm = TextNormalizer.normalize(product?.productName ?: taxonomy?.cleanName.orEmpty())
            val hintTokens = hintNorm.split(" ").filter { it.length >= 3 }.toSet()
            return ingredients.sortedWith(
                compareBy<Ingredient>(
                    { ingredient ->
                        if (hintNorm.isEmpty()) {
                            1
                        } else {
                            val nameNorm = TextNormalizer.normalize(ingredient.name)
                            when {
                                nameNorm == hintNorm -> 0
                                nameNorm.isNotEmpty() && (hintNorm.contains(nameNorm) || nameNorm.contains(hintNorm)) -> 1
                                hintTokens.isNotEmpty() && nameNorm.split(" ").any { it in hintTokens } -> 2
                                else -> 3
                            }
                        }
                    },
                    { TextNormalizer.normalize(it.name) }
                )
            )
        }

        /**
         * Formate une ligne lisible d'ingrédient existant dans le sélecteur d'association
         * (ex. `"Skyr (1) • Bio"` ou `"Riz Blanc Bio Vrac (500 g) • Kazidomi • 800 g"`).
         */
        internal fun formatExistingIngredientChoiceLabel(ingredient: Ingredient): String {
            val qty = ingredient.effectiveQuantity
            val qtyStr = EditIngredientActivity.formatQuantity(qty)
            val unit = ingredient.unit?.trim().orEmpty()
            val qtyDisplay = if (unit.isNotEmpty()) "$qtyStr $unit" else qtyStr
            val sup = ingredient.supplementalInfo?.trim().orEmpty()
            return buildString {
                append(ingredient.name)
                append(" (")
                append(qtyDisplay)
                append(")")
                if (sup.isNotEmpty()) {
                    append(" • ")
                    append(sup)
                }
            }
        }
    }

    private lateinit var binding: ActivityOpenFoodFactsProductDetailBinding
    internal lateinit var viewModel: OpenFoodFactsProductDetailViewModel
    private var requestedBarcode: String? = null

    /**
     * Initializes Edge-to-Edge insets, toolbar, listeners, and product/taxonomy loading.
     *
     * @param savedInstanceState Previously saved instance state, if any.
     */
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOpenFoodFactsProductDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val isNightMode = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !isNightMode
            isAppearanceLightNavigationBars = !isNightMode
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setupToolbar()

        val database = AppDatabase.getDatabase(this)
        val offRepository = OpenFoodFactsRepository(database.openFoodFactsDao())
        val ingredientRepository = IngredientRepository(database.ingredientDao())
        viewModel = OpenFoodFactsProductDetailViewModel(offRepository, ingredientRepository)

        setupListeners()
        observeViewModel()

        requestedBarcode = intent.getStringExtra(EXTRA_BARCODE)
        val taxonomyId = intent.getLongExtra(EXTRA_TAXONOMY_ID, 0L)
        val cleanName = intent.getStringExtra(EXTRA_CLEAN_NAME)
        val category = intent.getStringExtra(EXTRA_CATEGORY)
        LogManager.i(
            TAG,
            TraceMessages.OpenFoodFactsProductDetail.screenOpened(
                hasBarcode = !requestedBarcode.isNullOrBlank(),
                taxonomyId = taxonomyId
            )
        )

        viewModel.loadProduct(requestedBarcode, cleanName, taxonomyId, category)
    }

    private fun setupToolbar() {
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener {
            finish()
        }
    }

    private fun setupListeners() {
        binding.btnImportToPantry.setOnClickListener {
            openPrefilledEditIngredient()
        }
        binding.btnLinkExistingIngredient.setOnClickListener {
            openExistingIngredientPicker()
        }
    }

    private fun openExistingIngredientPicker() {
        val currentProduct = viewModel.product.value
        val currentTaxonomy = viewModel.taxonomy.value
        lifecycleScope.launch {
            val allIngredients = withContext(Dispatchers.IO) {
                AppDatabase.getDatabase(applicationContext).ingredientDao().getAllSync()
            }
            if (allIngredients.isEmpty()) {
                LogManager.w(TAG, TraceMessages.OpenFoodFactsProductDetail.LINK_PICKER_EMPTY_PANTRY)
                Toast.makeText(
                    this@OpenFoodFactsProductDetailActivity,
                    getString(R.string.off_detail_link_empty_pantry),
                    Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            val ranked = rankExistingIngredientsForProduct(allIngredients, currentProduct, currentTaxonomy)
            LogManager.i(TAG, TraceMessages.OpenFoodFactsProductDetail.openingLinkPicker(ranked.size))
            showSearchableIngredientPickerDialog(ranked, currentProduct)
        }
    }

    private fun showSearchableIngredientPickerDialog(
        rankedIngredients: List<Ingredient>,
        currentProduct: OpenFoodFactsProduct?
    ) {
        val density = resources.displayMetrics.density
        val padH = (20 * density).toInt()
        val padV = (12 * density).toInt()

        var filtered = rankedIngredients
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_list_item_1,
            filtered.map { formatExistingIngredientChoiceLabel(it) }.toMutableList()
        )

        val searchInput = EditText(this).apply {
            hint = getString(R.string.off_detail_link_search_hint)
            setSingleLine(true)
            minHeight = (48 * density).toInt()
        }
        val listView = ListView(this).apply {
            this.adapter = adapter
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, 0)
            addView(searchInput)
            addView(
                listView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (320 * density).toInt()
                )
            )
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.off_detail_link_dialog_title)
            .setView(container)
            .setNegativeButton(android.R.string.cancel, null)
            .create()

        searchInput.doAfterTextChanged { editable ->
            filtered = filterPickerIngredients(rankedIngredients, editable?.toString().orEmpty())
            adapter.clear()
            adapter.addAll(filtered.map { formatExistingIngredientChoiceLabel(it) })
            adapter.notifyDataSetChanged()
        }

        listView.setOnItemClickListener { _, _, position, _ ->
            val chosen = filtered.getOrNull(position) ?: return@setOnItemClickListener
            dialog.dismiss()
            LogManager.i(
                TAG,
                TraceMessages.OpenFoodFactsProductDetail.linkingToExistingIngredient(chosen.id)
            )
            lifecycleScope.launch {
                val resolver = if (currentProduct != null) {
                    withContext(Dispatchers.IO) {
                        (application as? ChefInventoryApplication)?.getOrLoadCanonicalResolver()
                    }
                } else {
                    null
                }
                val intent = buildLinkExistingIngredientIntent(
                    context = this@OpenFoodFactsProductDetailActivity,
                    existingIngredientId = chosen.id,
                    product = currentProduct,
                    canonicalResolver = resolver,
                    scannedBarcode = requestedBarcode
                )
                startActivity(intent)
                finish()
            }
        }

        dialog.show()
    }

    private fun openPrefilledEditIngredient() {
        val currentProduct = viewModel.product.value
        val currentTaxonomy = viewModel.taxonomy.value
        LogManager.i(
            TAG,
            TraceMessages.OpenFoodFactsProductDetail.openingPrefilledEdit(
                hasProduct = currentProduct != null,
                hasTaxonomy = currentTaxonomy != null
            )
        )
        lifecycleScope.launch {
            val resolver = if (currentProduct != null) {
                withContext(Dispatchers.IO) {
                    (application as? ChefInventoryApplication)?.getOrLoadCanonicalResolver()
                }
            } else {
                null
            }
            val intent = buildPrefilledEditIngredientIntent(
                context = this@OpenFoodFactsProductDetailActivity,
                product = currentProduct,
                taxonomy = currentTaxonomy,
                canonicalResolver = resolver,
                unmatchedBarcode = requestedBarcode
            )
            startActivity(intent)
            finish()
        }
    }

    private fun observeViewModel() {
        viewModel.isLoading.observe(this) { isLoading ->
            binding.pbLoading.isVisible = isLoading == true
            if (isLoading == true) {
                binding.ivProductImage.isVisible = false
                binding.tvProductName.isVisible = false
                binding.tvCategory.isVisible = false
                binding.tvNotFoundMessage.isVisible = false
                binding.cardDetails.isVisible = false
                binding.tvSynonymsLabel.isVisible = false
                binding.tvSynonymsText.isVisible = false
                binding.btnImportToPantry.isVisible = false
                binding.btnLinkExistingIngredient.isVisible = false
            } else {
                renderCurrentState()
            }
        }

        viewModel.product.observe(this) {
            if (viewModel.isLoading.value != true) {
                renderCurrentState()
            }
        }

        viewModel.taxonomy.observe(this) {
            if (viewModel.isLoading.value != true) {
                renderCurrentState()
            }
        }

        viewModel.importStatus.observe(this) { status ->
            if (!status.isNullOrBlank()) {
                Toast.makeText(this, status, Toast.LENGTH_SHORT).show()
                viewModel.clearImportStatus()
            }
        }
    }

    private fun renderCurrentState() {
        val product = viewModel.product.value
        val taxonomy = viewModel.taxonomy.value

        when {
            product != null -> renderProduct(product)
            taxonomy != null -> renderTaxonomy(taxonomy)
            else -> renderNotFound()
        }
    }

    private fun renderProduct(product: OpenFoodFactsProduct) {
        LogManager.i(TAG, TraceMessages.OpenFoodFactsProductDetail.productRendered(product.barcode))
        binding.tvNotFoundMessage.isVisible = false
        binding.cardDetails.isVisible = true
        binding.btnImportToPantry.text = getString(R.string.off_detail_add_to_pantry)
        binding.btnImportToPantry.isVisible = true
        binding.btnLinkExistingIngredient.isVisible = true

        binding.tvProductName.text = product.productName ?: getString(R.string.off_detail_default_product_name)
        binding.tvProductName.isVisible = true

        val brandWithOrganic = buildString {
            append(
                getString(
                    R.string.off_detail_brand_format,
                    product.brand ?: getString(R.string.off_detail_brand_unspecified)
                )
            )
            if (product.isOrganic) {
                append(" • ${getString(R.string.badge_organic)}")
            }
        }
        binding.tvCategory.text = brandWithOrganic
        binding.tvCategory.isVisible = true

        binding.tvCiqualName.text = getString(R.string.off_detail_barcode_format, product.barcode)
        binding.tvCiqualName.isVisible = true

        val scannedWeightGrams = requestedBarcode
            ?.let { OpenFoodFactsApiClient.extractInStoreWeightGrams(it) }
        binding.tvAverageWeight.text = if (scannedWeightGrams != null) {
            getString(
                R.string.off_detail_scanned_weight_format,
                EditIngredientActivity.formatQuantity(scannedWeightGrams)
            )
        } else {
            getString(
                R.string.off_detail_quantity_format,
                product.quantityStr ?: getString(R.string.off_detail_value_unspecified_f)
            )
        }
        binding.tvAverageWeight.isVisible = true

        if (!product.nutriScore.isNullOrBlank()) {
            binding.tvSeason.text = getString(R.string.off_detail_nutriscore_format, product.nutriScore)
            binding.tvSeason.isVisible = true
        } else {
            binding.tvSeason.isVisible = false
        }

        if (!product.ingredientsText.isNullOrBlank()) {
            binding.tvEcobalyseCategory.text = getString(
                R.string.off_detail_composition_format,
                product.ingredientsText
            )
            binding.tvEcobalyseCategory.isVisible = true
        } else {
            binding.tvEcobalyseCategory.isVisible = false
        }

        binding.tvParents.isVisible = false
        binding.tvChildren.isVisible = false
        binding.tvCarbonFootprint.isVisible = false
        binding.tvSynonymsLabel.isVisible = false
        binding.tvSynonymsText.isVisible = false

        if (!product.imageUrl.isNullOrBlank()) {
            binding.ivProductImage.load(product.imageUrl)
            binding.ivProductImage.isVisible = true
            binding.ivProductImage.setOnClickListener {
                LogManager.i(
                    TAG,
                    TraceMessages.OpenFoodFactsProductDetail.openingFullscreenPhoto(product.barcode)
                )
                startActivity(
                    FullScreenImageActivity.createOpenFoodFactsIntent(
                        context = this,
                        product = product,
                        fallbackTitle = getString(R.string.off_detail_title)
                    )
                )
            }
        } else {
            binding.ivProductImage.isVisible = false
            binding.ivProductImage.setOnClickListener(null)
        }
    }

    private fun renderTaxonomy(taxonomy: OpenFoodFactsTaxonomy) {
        LogManager.i(TAG, TraceMessages.OpenFoodFactsProductDetail.taxonomyRendered(taxonomy.id))
        binding.ivProductImage.isVisible = false
        binding.tvNotFoundMessage.isVisible = false
        binding.cardDetails.isVisible = true
        binding.btnImportToPantry.text = getString(R.string.off_detail_add_to_pantry)
        binding.btnImportToPantry.isVisible = true
        binding.btnLinkExistingIngredient.isVisible = true

        binding.tvProductName.text = formatTaxonomyDisplayName(taxonomy.cleanName)
        binding.tvProductName.isVisible = true

        val categoryText = resolveTaxonomyCategoryDisplay(
            taxonomy = taxonomy,
            fallbackCategory = getString(R.string.off_detail_default_category)
        )
        binding.tvCategory.text = getString(R.string.off_detail_category_format, categoryText)
        binding.tvCategory.isVisible = true

        binding.tvCiqualName.text = if (!taxonomy.ciqualName.isNullOrBlank()) {
            getString(R.string.off_detail_ciqual_format, taxonomy.ciqualName)
        } else {
            getString(R.string.off_detail_ciqual_unknown)
        }
        binding.tvCiqualName.isVisible = true

        binding.tvParents.text = getString(
            R.string.off_detail_parents_format,
            taxonomy.parentsStr?.takeIf { it.isNotBlank() }
                ?: getString(R.string.off_detail_value_unspecified_m)
        )
        binding.tvParents.isVisible = true

        binding.tvChildren.text = getString(
            R.string.off_detail_children_format,
            taxonomy.childrenStr?.takeIf { it.isNotBlank() }
                ?: getString(R.string.off_detail_children_none)
        )
        binding.tvChildren.isVisible = true

        binding.tvAverageWeight.text = getString(
            R.string.off_detail_avg_weight_format,
            taxonomy.averageWeightStr?.takeIf { it.isNotBlank() }
                ?: getString(R.string.off_detail_value_unspecified_m)
        )
        binding.tvAverageWeight.isVisible = true

        binding.tvSeason.text = getString(
            R.string.off_detail_season_format,
            taxonomy.seasonStr?.takeIf { it.isNotBlank() }
                ?: getString(R.string.off_detail_season_all_year)
        )
        binding.tvSeason.isVisible = true

        binding.tvEcobalyseCategory.text = getString(
            R.string.off_detail_ecobalyse_format,
            taxonomy.ecobalyseCategory?.takeIf { it.isNotBlank() }
                ?: getString(R.string.off_detail_ecobalyse_unclassified)
        )
        binding.tvEcobalyseCategory.isVisible = true

        binding.tvCarbonFootprint.text = getString(
            R.string.off_detail_carbon_format,
            taxonomy.carbonFootprintStr?.takeIf { it.isNotBlank() }
                ?: getString(R.string.off_detail_carbon_unevaluated)
        )
        binding.tvCarbonFootprint.isVisible = true

        if (!taxonomy.synonyms.isNullOrBlank()) {
            binding.tvSynonymsText.text = taxonomy.synonyms
            binding.tvSynonymsText.isVisible = true
            binding.tvSynonymsLabel.isVisible = true
        } else {
            binding.tvSynonymsText.isVisible = false
            binding.tvSynonymsLabel.isVisible = false
        }
    }

    private fun renderNotFound() {
        val cleanCode = requestedBarcode?.trim().orEmpty()
        LogManager.i(
            TAG,
            TraceMessages.OpenFoodFactsProductDetail.notFoundRendered(cleanCode.isNotEmpty())
        )
        binding.ivProductImage.isVisible = false
        binding.tvCategory.isVisible = false
        binding.cardDetails.isVisible = false
        binding.tvSynonymsLabel.isVisible = false
        binding.tvSynonymsText.isVisible = false

        binding.tvProductName.text = getString(R.string.off_detail_not_found_title)
        binding.tvProductName.isVisible = true

        binding.tvNotFoundMessage.text = if (cleanCode.isNotEmpty() && OpenFoodFactsApiClient.isInStoreVariableBarcode(cleanCode)) {
            val prefix = OpenFoodFactsApiClient.resolveBarcodeLookupKey(cleanCode)
            val weightGrams = OpenFoodFactsApiClient.extractInStoreWeightGrams(cleanCode)
            if (weightGrams != null) {
                getString(
                    R.string.off_detail_vrac_not_found_with_weight,
                    prefix,
                    EditIngredientActivity.formatQuantity(weightGrams)
                )
            } else {
                getString(R.string.off_detail_vrac_not_found, prefix)
            }
        } else if (cleanCode.isNotEmpty()) {
            getString(R.string.off_detail_not_found_message, cleanCode)
        } else {
            getString(R.string.off_detail_not_found_generic)
        }
        binding.tvNotFoundMessage.isVisible = true

        binding.btnImportToPantry.text = getString(R.string.off_detail_create_manual)
        binding.btnImportToPantry.isVisible = true
        binding.btnLinkExistingIngredient.isVisible = true
    }
}
