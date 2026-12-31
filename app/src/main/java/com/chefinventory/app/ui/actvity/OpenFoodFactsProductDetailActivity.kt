package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import coil.load
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.databinding.ActivityOpenFoodFactsProductDetailBinding
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repository.OpenFoodFactsRepository
import com.chefinventory.app.ui.viewmodel.OpenFoodFactsProductDetailViewModel
import com.chefinventory.app.utils.CanonicalIngredientResolver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Écran d'IHM de consultation et d'édition visuelle des fiches ingrédients et produits Open*Facts (Niveau 2).
 */
class OpenFoodFactsProductDetailActivity : AppCompatActivity() {

    companion object {
        /** Allows layout/inset Robolectric UI tests to skip asynchronous SQLite disk loading. */
        @Volatile
        internal var skipAutoLoadForTests: Boolean = false

        const val EXTRA_BARCODE: String = "EXTRA_BARCODE"
        const val EXTRA_TAXONOMY_ID: String = "EXTRA_TAXONOMY_ID"
        const val EXTRA_CLEAN_NAME: String = "EXTRA_CLEAN_NAME"
        const val EXTRA_CATEGORY: String = "EXTRA_CATEGORY"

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
                ?.let { com.chefinventory.app.network.OpenFoodFactsApiClient.extractInStoreWeightGrams(it) }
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
                    val lookupKey = com.chefinventory.app.network.OpenFoodFactsApiClient
                        .resolveBarcodeLookupKey(product.barcode)
                        .takeIf { it.isNotBlank() }
                    if (lookupKey != null) {
                        putExtra(EditIngredientActivity.EXTRA_BARCODE, lookupKey)
                        putExtra(EditIngredientActivity.EXTRA_LEARN_BARCODE, false)
                    }
                } else if (taxonomy != null && taxonomy.cleanName.isNotBlank()) {
                    val formatted = taxonomy.cleanName.trim().replaceFirstChar {
                        if (it.isLowerCase()) it.titlecase() else it.toString()
                    }
                    putExtra(EditIngredientActivity.EXTRA_PREFILLED_NAME, formatted)
                } else {
                    val lookupKey = unmatchedBarcode
                        ?.let { com.chefinventory.app.network.OpenFoodFactsApiClient.resolveBarcodeLookupKey(it) }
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
    }

    private lateinit var binding: ActivityOpenFoodFactsProductDetailBinding
    private lateinit var viewModel: OpenFoodFactsProductDetailViewModel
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
        if (!skipAutoLoadForTests) {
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

            viewModel.loadProduct(requestedBarcode, cleanName, taxonomyId, category)
        }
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
    }

    private fun openPrefilledEditIngredient() {
        val currentProduct = viewModel.product.value
        val currentTaxonomy = viewModel.taxonomy.value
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
        binding.tvNotFoundMessage.isVisible = false
        binding.cardDetails.isVisible = true
        binding.btnImportToPantry.text = getString(R.string.off_detail_add_to_pantry)
        binding.btnImportToPantry.isVisible = true

        binding.tvProductName.text = product.productName ?: "Produit Code-Barres"
        binding.tvProductName.isVisible = true

        val brandWithOrganic = buildString {
            append("Marque : ${product.brand ?: "Non spécifiée"}")
            if (product.isOrganic) {
                append(" • ${getString(R.string.badge_organic)}")
            }
        }
        binding.tvCategory.text = brandWithOrganic
        binding.tvCategory.isVisible = true

        binding.tvCiqualName.text = "Code-Barres : ${product.barcode}"
        binding.tvCiqualName.isVisible = true

        val scannedWeightGrams = requestedBarcode
            ?.let { com.chefinventory.app.network.OpenFoodFactsApiClient.extractInStoreWeightGrams(it) }
        binding.tvAverageWeight.text = if (scannedWeightGrams != null) {
            getString(
                R.string.off_detail_scanned_weight_format,
                EditIngredientActivity.formatQuantity(scannedWeightGrams)
            )
        } else {
            "📦 Contenance : ${product.quantityStr ?: "Non renseignée"}"
        }
        binding.tvAverageWeight.isVisible = true

        if (!product.nutriScore.isNullOrBlank()) {
            binding.tvSeason.text = "📊 Nutri-Score : ${product.nutriScore}"
            binding.tvSeason.isVisible = true
        } else {
            binding.tvSeason.isVisible = false
        }

        if (!product.ingredientsText.isNullOrBlank()) {
            binding.tvEcobalyseCategory.text = "📝 Composition : ${product.ingredientsText}"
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
                val intent = Intent(this, FullScreenImageActivity::class.java).apply {
                    putExtra(FullScreenImageActivity.EXTRA_IMAGE_URI, product.imageUrl)
                    putExtra(FullScreenImageActivity.EXTRA_TITLE, product.productName ?: getString(R.string.off_detail_title))
                }
                startActivity(intent)
            }
        } else {
            binding.ivProductImage.isVisible = false
            binding.ivProductImage.setOnClickListener(null)
        }
    }

    private fun renderTaxonomy(taxonomy: OpenFoodFactsTaxonomy) {
        binding.ivProductImage.isVisible = false
        binding.tvNotFoundMessage.isVisible = false
        binding.cardDetails.isVisible = true
        binding.btnImportToPantry.text = getString(R.string.off_detail_add_to_pantry)
        binding.btnImportToPantry.isVisible = true

        val formattedName = taxonomy.cleanName.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        binding.tvProductName.text = formattedName
        binding.tvProductName.isVisible = true

        val categoryText = when {
            !taxonomy.ecobalyseCategory.isNullOrBlank() -> taxonomy.ecobalyseCategory
            !taxonomy.category.isNullOrBlank() && taxonomy.category != "Alimentation" -> taxonomy.category
            else -> "Épicerie & Divers"
        }
        binding.tvCategory.text = "Catégorie : $categoryText"
        binding.tvCategory.isVisible = true

        binding.tvCiqualName.text = if (!taxonomy.ciqualName.isNullOrBlank()) {
            "Dénomination Ciqual / Anses : \"${taxonomy.ciqualName}\""
        } else {
            "Dénomination Ciqual / Anses : Non renseignée"
        }
        binding.tvCiqualName.isVisible = true

        binding.tvParents.text = if (!taxonomy.parentsStr.isNullOrBlank()) {
            "🌳 Parent Ontologique OFF : ${taxonomy.parentsStr}"
        } else {
            "🌳 Parent Ontologique OFF : Non renseigné"
        }
        binding.tvParents.isVisible = true

        binding.tvChildren.text = if (!taxonomy.childrenStr.isNullOrBlank()) {
            "🌿 Sous-déclinaisons Dérivées OFF : ${taxonomy.childrenStr}"
        } else {
            "🌿 Sous-déclinaisons Dérivées OFF : Aucune"
        }
        binding.tvChildren.isVisible = true

        binding.tvAverageWeight.text = if (!taxonomy.averageWeightStr.isNullOrBlank()) {
            "⚖️ Poids Moyen Unitaire : ${taxonomy.averageWeightStr}"
        } else {
            "⚖️ Poids Moyen Unitaire : Non renseigné"
        }
        binding.tvAverageWeight.isVisible = true

        binding.tvSeason.text = if (!taxonomy.seasonStr.isNullOrBlank()) {
            "☀️ Saisonnalité en France : ${taxonomy.seasonStr}"
        } else {
            "☀️ Saisonnalité en France : Toute l'année"
        }
        binding.tvSeason.isVisible = true

        binding.tvEcobalyseCategory.text = if (!taxonomy.ecobalyseCategory.isNullOrBlank()) {
            "🌿 Catégorie Ecobalyse : ${taxonomy.ecobalyseCategory}"
        } else {
            "🌿 Catégorie Ecobalyse : Non classée"
        }
        binding.tvEcobalyseCategory.isVisible = true

        binding.tvCarbonFootprint.text = if (!taxonomy.carbonFootprintStr.isNullOrBlank()) {
            "🌍 Empreinte Carbone : ${taxonomy.carbonFootprintStr}"
        } else {
            "🌍 Empreinte Carbone : Non évaluée"
        }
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
        binding.ivProductImage.isVisible = false
        binding.tvCategory.isVisible = false
        binding.cardDetails.isVisible = false
        binding.tvSynonymsLabel.isVisible = false
        binding.tvSynonymsText.isVisible = false

        binding.tvProductName.text = getString(R.string.off_detail_not_found_title)
        binding.tvProductName.isVisible = true

        val cleanCode = requestedBarcode?.trim().orEmpty()
        binding.tvNotFoundMessage.text = if (cleanCode.isNotEmpty() && com.chefinventory.app.network.OpenFoodFactsApiClient.isInStoreVariableBarcode(cleanCode)) {
            val prefix = com.chefinventory.app.network.OpenFoodFactsApiClient.resolveBarcodeLookupKey(cleanCode)
            val weightGrams = com.chefinventory.app.network.OpenFoodFactsApiClient.extractInStoreWeightGrams(cleanCode)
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
    }
}
