package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import coil.load
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ActivityFullScreenImageBinding
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.utils.TraceMessages
import com.parabd.lib.traceability.utils.LogManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Visionneuse d'image plein écran affichant en surimpression dans le bas de l'écran
 * l'ensemble des informations disponibles sur le produit, l'ingrédient ou la recette.
 *
 * Un tap sur l'image bascule l'affichage immersif (masquage/affichage de la barre supérieure
 * et du bandeau d'informations inférieur).
 */
class FullScreenImageActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFullScreenImageBinding
    internal var areSystemBarsVisible: Boolean = true
        private set
    private var hasOverlayInfo: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFullScreenImageBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = ""

        val imageUriString = intent.getStringExtra(EXTRA_IMAGE_URI)?.trim()
        if (imageUriString.isNullOrEmpty()) {
            LogManager.w(TAG, TraceMessages.FullScreenImage.MISSING_IMAGE_URI)
        } else {
            binding.fullScreenImageView.load(imageUriString) {
                placeholder(R.mipmap.ic_launcher)
                error(R.mipmap.ic_launcher)
            }
        }

        val visibleFieldsCount = bindProductInfoOverlay()
        hasOverlayInfo = visibleFieldsCount > 0
        binding.infoScrollView.isVisible = hasOverlayInfo

        val hasTitle = !intent.getStringExtra(EXTRA_TITLE).isNullOrBlank()
        LogManager.i(TAG, TraceMessages.FullScreenImage.screenOpened(hasTitle, visibleFieldsCount))

        binding.fullScreenImageView.setOnClickListener {
            toggleSystemUI()
        }
    }

    private fun bindProductInfoOverlay(): Int {
        var visibleCount = 0

        val title = intent.getStringExtra(EXTRA_TITLE)?.trim()
        if (title.isNullOrEmpty()) {
            binding.imageInfoTitle.visibility = View.GONE
        } else {
            binding.imageInfoTitle.text = title
            binding.imageInfoTitle.visibility = View.VISIBLE
            visibleCount++
        }

        val isOrganic = intent.getBooleanExtra(EXTRA_IS_ORGANIC, false)
        binding.imageInfoOrganic.isVisible = isOrganic
        if (isOrganic) {
            visibleCount++
        }

        visibleCount += bindLabeledField(binding.imageInfoBrand, R.string.fullscreen_label_brand, intent.getStringExtra(EXTRA_BRAND))
        visibleCount += bindLabeledField(binding.imageInfoQuantity, R.string.fullscreen_label_quantity, intent.getStringExtra(EXTRA_QUANTITY))
        visibleCount += bindLabeledField(binding.imageInfoLocation, R.string.fullscreen_label_location, intent.getStringExtra(EXTRA_LOCATION))
        visibleCount += bindLabeledField(binding.imageInfoCategory, R.string.fullscreen_label_category, intent.getStringExtra(EXTRA_CATEGORY))
        visibleCount += bindLabeledField(binding.imageInfoStockPolicy, R.string.fullscreen_label_stock_policy, intent.getStringExtra(EXTRA_STOCK_POLICY))
        visibleCount += bindLabeledField(binding.imageInfoThresholdPack, R.string.fullscreen_label_threshold_pack, intent.getStringExtra(EXTRA_THRESHOLD_PACK))
        visibleCount += bindLabeledField(binding.imageInfoExpiration, R.string.fullscreen_label_expiration, intent.getStringExtra(EXTRA_EXPIRATION))
        visibleCount += bindLabeledField(binding.imageInfoBarcode, R.string.fullscreen_label_barcode, intent.getStringExtra(EXTRA_BARCODE))
        visibleCount += bindLabeledField(
            binding.imageInfoNutriscore,
            R.string.fullscreen_label_nutriscore,
            intent.getStringExtra(EXTRA_NUTRI_SCORE)?.trim()?.uppercase(Locale.ROOT)
        )
        visibleCount += bindLabeledField(binding.imageInfoSupplemental, R.string.fullscreen_label_supplemental, intent.getStringExtra(EXTRA_SUPPLEMENTAL_INFO))

        val description = intent.getStringExtra(EXTRA_DESCRIPTION)?.trim()
        if (description.isNullOrEmpty()) {
            binding.imageInfoDescription.visibility = View.GONE
        } else {
            binding.imageInfoDescription.text = description
            binding.imageInfoDescription.visibility = View.VISIBLE
            visibleCount++
        }

        return visibleCount
    }

    private fun bindLabeledField(
        textView: TextView,
        @StringRes labelResId: Int,
        rawValue: String?
    ): Int {
        val value = rawValue?.trim()
        if (value.isNullOrEmpty()) {
            textView.visibility = View.GONE
            return 0
        }
        textView.text = getString(R.string.generic_field_format, getString(labelResId), value)
        textView.visibility = View.VISIBLE
        return 1
    }

    /**
     * Bascule l'affichage de la barre supérieure et du bandeau d'informations inférieur.
     */
    internal fun toggleSystemUI() {
        areSystemBarsVisible = !areSystemBarsVisible
        binding.toolbar.isVisible = areSystemBarsVisible
        binding.infoScrollView.isVisible = areSystemBarsVisible && hasOverlayInfo
        LogManager.d(TAG, TraceMessages.FullScreenImage.overlayToggled(areSystemBarsVisible))
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        private const val TAG = "FullScreenImageActivity"

        const val EXTRA_IMAGE_URI: String = "image_uri"
        const val EXTRA_TITLE: String = "title"
        const val EXTRA_BRAND: String = "brand"
        const val EXTRA_QUANTITY: String = "quantity"
        const val EXTRA_LOCATION: String = "location"
        const val EXTRA_CATEGORY: String = "category"
        const val EXTRA_STOCK_POLICY: String = "stock_policy"
        const val EXTRA_THRESHOLD_PACK: String = "threshold_pack"
        const val EXTRA_EXPIRATION: String = "expiration"
        const val EXTRA_BARCODE: String = "barcode"
        const val EXTRA_NUTRI_SCORE: String = "nutri_score"
        const val EXTRA_IS_ORGANIC: String = "is_organic"
        const val EXTRA_SUPPLEMENTAL_INFO: String = "supplemental_info"
        const val EXTRA_DESCRIPTION: String = "description"

        /**
         * Construit un [Intent] générique pour afficher une photo plein écran avec toutes
         * les informations produit / recette disponibles.
         */
        fun createProductIntent(
            context: Context,
            imageUri: String,
            title: String?,
            brand: String? = null,
            quantity: String? = null,
            location: String? = null,
            category: String? = null,
            stockPolicy: String? = null,
            thresholdPack: String? = null,
            expiration: String? = null,
            barcode: String? = null,
            nutriScore: String? = null,
            isOrganic: Boolean = false,
            supplementalInfo: String? = null,
            description: String? = null
        ): Intent = Intent(context, FullScreenImageActivity::class.java).apply {
            putExtra(EXTRA_IMAGE_URI, imageUri)
            title?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_TITLE, it.trim()) }
            brand?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_BRAND, it.trim()) }
            quantity?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_QUANTITY, it.trim()) }
            location?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_LOCATION, it.trim()) }
            category?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_CATEGORY, it.trim()) }
            stockPolicy?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_STOCK_POLICY, it.trim()) }
            thresholdPack?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_THRESHOLD_PACK, it.trim()) }
            expiration?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_EXPIRATION, it.trim()) }
            barcode?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_BARCODE, it.trim()) }
            nutriScore?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_NUTRI_SCORE, it.trim()) }
            if (isOrganic) putExtra(EXTRA_IS_ORGANIC, true)
            supplementalInfo?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_SUPPLEMENTAL_INFO, it.trim()) }
            description?.takeIf { it.isNotBlank() }?.let { putExtra(EXTRA_DESCRIPTION, it.trim()) }
        }

        /**
         * Construit un [Intent] enrichi depuis un [Ingredient] du garde-manger.
         */
        fun createIngredientIntent(
            context: Context,
            ingredient: Ingredient,
            imageUri: String = ingredient.imageUri.orEmpty(),
            locationName: String? = null,
            stockPolicyLabel: String? = resolveStockPolicyLabel(context, ingredient.stockPolicy),
            expirationText: String? = formatExpirationTimestamp(ingredient.expirationDate)
        ): Intent = createProductIntent(
            context = context,
            imageUri = imageUri,
            title = ingredient.name,
            quantity = formatQuantityText(ingredient.quantity, ingredient.unit),
            location = locationName,
            category = ingredient.category,
            stockPolicy = stockPolicyLabel,
            thresholdPack = formatThresholdPackText(
                context = context,
                minThreshold = ingredient.minThreshold,
                packSize = ingredient.packSize,
                unit = ingredient.unit
            ),
            expiration = expirationText,
            isOrganic = ingredient.isOrganic,
            supplementalInfo = ingredient.supplementalInfo,
            description = ingredient.description
        )

        /**
         * Construit un [Intent] enrichi depuis un produit [OpenFoodFactsProduct].
         */
        fun createOpenFoodFactsIntent(
            context: Context,
            product: OpenFoodFactsProduct,
            fallbackTitle: String
        ): Intent = createProductIntent(
            context = context,
            imageUri = product.imageUrl.orEmpty(),
            title = product.productName?.takeIf { it.isNotBlank() } ?: fallbackTitle,
            brand = product.brand,
            quantity = product.quantityStr,
            barcode = product.barcode,
            nutriScore = product.nutriScore,
            isOrganic = product.isOrganic,
            description = product.ingredientsText
        )

        internal fun formatQuantityValue(value: Double): String {
            val asLong = value.toLong()
            return if (value == asLong.toDouble()) asLong.toString() else value.toString()
        }

        internal fun formatQuantityText(quantity: Double?, unit: String?): String? {
            if (quantity == null) return null
            val formattedQty = formatQuantityValue(quantity)
            val cleanUnit = unit?.trim().orEmpty()
            return if (cleanUnit.isEmpty()) formattedQty else "$formattedQty $cleanUnit"
        }

        internal fun formatThresholdPackText(
            context: Context,
            minThreshold: Double?,
            packSize: Double,
            unit: String?
        ): String? {
            val cleanUnit = unit?.trim().orEmpty()
            val parts = mutableListOf<String>()
            if (minThreshold != null && minThreshold > 0.0) {
                val thresholdStr = formatQuantityValue(minThreshold).let {
                    if (cleanUnit.isEmpty()) it else "$it $cleanUnit"
                }
                parts.add(context.getString(R.string.fullscreen_threshold_format, thresholdStr))
            }
            if (packSize > 1.0) {
                val packStr = formatQuantityValue(packSize).let {
                    if (cleanUnit.isEmpty()) it else "$it $cleanUnit"
                }
                parts.add(context.getString(R.string.fullscreen_pack_format, packStr))
            }
            return parts.takeIf { it.isNotEmpty() }?.joinToString(" • ")
        }

        internal fun formatExpirationTimestamp(timestampMs: Long?): String? {
            if (timestampMs == null || timestampMs <= 0L) return null
            return SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(Date(timestampMs))
        }

        internal fun resolveStockPolicyLabel(context: Context, stockPolicy: String?): String? =
            when (stockPolicy?.uppercase(Locale.ROOT)) {
                StockPolicy.PERMANENT -> context.getString(R.string.stock_policy_permanent_label)
                StockPolicy.ON_DEMAND -> context.getString(R.string.stock_policy_on_demand_label)
                StockPolicy.GARDEN -> context.getString(R.string.stock_policy_garden_label)
                else -> null
            }
    }
}
