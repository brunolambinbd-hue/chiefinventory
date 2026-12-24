package com.chefinventory.app.ui.adapter

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ItemPackagingCandidateBinding
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.chefinventory.app.ui.actvity.EditIngredientActivity

import java.util.Locale

/**
 * Adaptateur de grille visuelle présentant les candidats packaging Open Food Facts
 * (photo produit, nom nettoyé, marque + contenance nette et badge Bio).
 *
 * @property onSelect Callback déclenché lors de la sélection d'un produit candidat.
 */
class PackagingCandidateAdapter(
    private val onSelect: (OpenFoodFactsProduct) -> Unit
) : ListAdapter<OpenFoodFactsProduct, PackagingCandidateAdapter.CandidateViewHolder>(DiffCallback) {

    /**
     * ViewHolder portant le binding d'une carte candidat packaging.
     *
     * @property binding Binding de la vue `item_packaging_candidate.xml`.
     */
    class CandidateViewHolder(
        val binding: ItemPackagingCandidateBinding
    ) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CandidateViewHolder {
        val binding = ItemPackagingCandidateBinding.inflate(
            LayoutInflater.from(parent.context),
            parent,
            false
        )
        return CandidateViewHolder(binding)
    }

    override fun onBindViewHolder(holder: CandidateViewHolder, position: Int) {
        val product = getItem(position)
        val context = holder.binding.root.context
        val prefill = EditIngredientActivity.buildBarcodePrefill(product)

        holder.binding.tvCandidateName.text = if (prefill != null) {
            prefill.name
        } else {
            product.barcode
        }

        val displayBrand = formatDisplayBrand(product.brand)
        val displayQty = formatDisplayQuantity(product.quantityStr)
        val organicLabel = if (product.isOrganic) {
            context.getString(R.string.badge_organic)
        } else {
            null
        }

        val details = listOfNotNull(
            displayBrand,
            displayQty,
            organicLabel
        ).joinToString(" • ")

        holder.binding.tvCandidateDetails.text = details
        holder.binding.tvCandidateDetails.isVisible = details.isNotBlank()

        val cleanBarcode = product.barcode.trim()
        holder.binding.tvCandidateBarcode.text = cleanBarcode
        holder.binding.tvCandidateBarcode.isVisible = cleanBarcode.isNotBlank()

        val imageUrl = normalizeImageUrl(product.imageUrl)
        if (imageUrl != null) {
            holder.binding.ivCandidatePhoto.load(imageUrl) {
                crossfade(true)
            }
        } else {
            holder.binding.ivCandidatePhoto.setImageDrawable(null)
        }

        holder.binding.root.setOnClickListener {
            onSelect(product)
        }
    }

    /**
     * Comparateur DiffUtil basé sur le code-barres et l'égalité complète des champs produit.
     */
    internal object DiffCallback : DiffUtil.ItemCallback<OpenFoodFactsProduct>() {
        override fun areItemsTheSame(
            oldItem: OpenFoodFactsProduct,
            newItem: OpenFoodFactsProduct
        ): Boolean {
            return oldItem.barcode == newItem.barcode
        }

        override fun areContentsTheSame(
            oldItem: OpenFoodFactsProduct,
            newItem: OpenFoodFactsProduct
        ): Boolean {
            return oldItem == newItem
        }
    }

    companion object {
        private val NET_WEIGHT_ESTIMATED_SUFFIX: Regex = Regex("\\s+[e℮]$", RegexOption.IGNORE_CASE)

        /**
         * Extrait et capitalise la première marque non vide d'une chaîne brute Open Food Facts
         * (séparée par des virgules), ou retourne `null` si aucune marque exploitable n'est présente.
         *
         * @param rawBrand Chaîne brute de marques Open Food Facts (ex. `"La Bio Idea, Barbagallo"`).
         * @return Marque principale nettoyée et capitalisée, ou `null`.
         */
        internal fun formatDisplayBrand(rawBrand: String?): String? {
            if (rawBrand == null) {
                return null
            }
            val rawFirst = rawBrand.split(",").firstOrNull { it.isNotBlank() }
            if (rawFirst == null) {
                return null
            }
            val trimmed = rawFirst.trim()
            val firstChar = trimmed[0]
            val head = if (firstChar.isLowerCase()) {
                firstChar.titlecase(Locale.getDefault())
            } else {
                firstChar.toString()
            }
            return head + trimmed.substring(1)
        }

        /**
         * Nettoie la chaîne de contenance nette en supprimant le symbole métrologique final (`e` / `℮`),
         * ou retourne `null` si la chaîne résultante est vide.
         *
         * @param rawQuantity Contenance brute Open Food Facts (ex. `"250 g e"`).
         * @return Contenance nettoyée (ex. `"250 g"`), ou `null`.
         */
        internal fun formatDisplayQuantity(rawQuantity: String?): String? {
            if (rawQuantity == null) {
                return null
            }
            val cleaned = NET_WEIGHT_ESTIMATED_SUFFIX.replace(rawQuantity.trim(), "").trim()
            if (cleaned.isEmpty()) {
                return null
            }
            return cleaned
        }

        /**
         * Normalise l'URL d'image d'un produit candidat en retirant les espaces superflus,
         * ou retourne `null` si aucune URL exploitable n'est renseignée.
         *
         * @param rawUrl URL brute de photo produit.
         * @return URL nettoyée non vide, ou `null`.
         */
        internal fun normalizeImageUrl(rawUrl: String?): String? {
            if (rawUrl == null) {
                return null
            }
            val trimmed = rawUrl.trim()
            if (trimmed.isEmpty()) {
                return null
            }
            return trimmed
        }
    }
}
