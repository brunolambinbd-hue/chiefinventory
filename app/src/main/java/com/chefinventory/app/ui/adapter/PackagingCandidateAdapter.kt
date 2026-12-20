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

/**
 * Adaptateur de grille visuelle présentant les candidats packaging Open Food Facts
 * (photo produit, nom nettoyé, marque + contenance nette et badge Bio).
 */
class PackagingCandidateAdapter(
    private val onSelect: (OpenFoodFactsProduct) -> Unit
) : ListAdapter<OpenFoodFactsProduct, PackagingCandidateAdapter.CandidateViewHolder>(DiffCallback) {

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

        holder.binding.tvCandidateName.text = prefill?.name
            ?: product.productName
            ?: product.brand
            ?: product.barcode

        val displayBrand = product.brand
            ?.split(",")
            ?.firstOrNull { it.isNotBlank() }
            ?.trim()
            ?.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(java.util.Locale.getDefault()) else ch.toString()
            }
            ?.takeIf { it.isNotBlank() }
        val displayQty = product.quantityStr
            ?.trim()
            ?.replace(Regex("\\s+[e℮]$", RegexOption.IGNORE_CASE), "")
            ?.trim()
            ?.takeIf { it.isNotBlank() }

        val details = listOfNotNull(
            displayBrand,
            displayQty,
            if (product.isOrganic) context.getString(R.string.badge_organic) else null
        ).joinToString(" • ")

        holder.binding.tvCandidateDetails.text = details
        holder.binding.tvCandidateDetails.isVisible = details.isNotBlank()

        val cleanBarcode = product.barcode.trim()
        holder.binding.tvCandidateBarcode.text = cleanBarcode
        holder.binding.tvCandidateBarcode.isVisible = cleanBarcode.isNotBlank()

        val imageUrl = product.imageUrl?.trim()?.takeIf { it.isNotEmpty() }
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

    private object DiffCallback : DiffUtil.ItemCallback<OpenFoodFactsProduct>() {
        override fun areItemsTheSame(
            oldItem: OpenFoodFactsProduct,
            newItem: OpenFoodFactsProduct
        ): Boolean = oldItem.barcode == newItem.barcode

        override fun areContentsTheSame(
            oldItem: OpenFoodFactsProduct,
            newItem: OpenFoodFactsProduct
        ): Boolean = oldItem == newItem
    }
}
