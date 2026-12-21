package com.chefinventory.app.ui.adapter

import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.chefinventory.app.R
import com.chefinventory.app.data.CheckedShoppingEntry
import com.chefinventory.app.databinding.ItemShoppingListBinding
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.effectiveMinThreshold
import com.chefinventory.app.model.effectivePackSize
import com.chefinventory.app.model.effectiveQuantity

/**
 * Adaptateur de la liste de réassort et de courses.
 *
 * @see REQ-4.5.1.1 Formule de calcul de réassort (TargetThreshold - CurrentStock).
 * @see REQ-4.5.1.2 Format d'affichage papier caddie ultra-lisible ("6 L — Lait demi-écrémé").
 * @see REQ-4.5.1.3 Auto-réassort du garde-manger lors de la mise en caddie.
 */
class ShoppingListAdapter(
    private val onPhotoClick: ((Ingredient) -> Unit)? = null,
    private val onItemBoughtChanged: (Ingredient, Boolean) -> Unit
) : ListAdapter<Ingredient, ShoppingListAdapter.ViewHolder>(DiffCallback) {

    private var checkedEntries: Map<Long, CheckedShoppingEntry> = emptyMap()

    fun setCheckedEntries(entries: Map<Long, CheckedShoppingEntry>) {
        val previous = checkedEntries
        checkedEntries = entries
        currentList.forEachIndexed { index, item ->
            if (previous[item.id] != entries[item.id]) {
                notifyItemChanged(index)
            }
        }
    }

    class ViewHolder(val binding: ItemShoppingListBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemShoppingListBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    @Suppress("SetTextI18n")
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val ingredient = getItem(position)
        val binding = holder.binding
        val context = binding.root.context

        val currentQty = ingredient.effectiveQuantity
        val targetThreshold = ingredient.effectiveMinThreshold
        val packSize = ingredient.effectivePackSize

        val checkedEntry = checkedEntries[ingredient.id]
        val numPacks: Int
        val qtyToBuy: Double
        if (checkedEntry != null) {
            numPacks = checkedEntry.boughtNumPacksToDisplay
            qtyToBuy = checkedEntry.boughtQuantityToDisplay
        } else {
            val netMissing = calculateNetMissing(currentQty, targetThreshold)
            numPacks = kotlin.math.ceil(netMissing / packSize).toInt().coerceAtLeast(1)
            qtyToBuy = numPacks * packSize
        }

        val formattedQty = IngredientAdapter.formatDoubleValue(qtyToBuy)
        val unitStr = if (!ingredient.unit.isNullOrBlank()) {
            " ${ingredient.unit}"
        } else {
            ""
        }

        binding.tvQuantityToBuy.text = context.getString(R.string.quantity_unit_format, formattedQty, unitStr)
        binding.tvQuantityToBuy.visibility = View.VISIBLE

        val packInfoStr = formatPackInfo(packSize, numPacks)
        binding.tvItemName.text = context.getString(R.string.shopping_item_name_format, ingredient.name, packInfoStr)

        if (ingredient.isOrganic) {
            binding.tvOrganicBadge.text = context.getString(R.string.badge_organic)
            binding.tvOrganicBadge.visibility = View.VISIBLE
        } else {
            binding.tvOrganicBadge.visibility = View.GONE
        }

        val supplemental = ingredient.supplementalInfo?.trim()?.takeIf { it.isNotEmpty() }
        if (supplemental != null) {
            binding.tvSupplementalInfo.text = supplemental
            binding.tvSupplementalInfo.visibility = View.VISIBLE
        } else {
            binding.tvSupplementalInfo.text = ""
            binding.tvSupplementalInfo.visibility = View.GONE
        }

        val categoryStr = if (!ingredient.category.isNullOrBlank()) {
            ingredient.category
        } else {
            context.getString(R.string.shopping_default_category)
        }
        binding.tvCategoryAndLocation.text = categoryStr

        val isBought = checkedEntry != null || isItemBought(currentQty, targetThreshold)
        binding.cbBought.setOnCheckedChangeListener(null)
        binding.cbBought.isChecked = isBought

        if (isBought) {
            binding.tvQuantityToBuy.paintFlags = binding.tvQuantityToBuy.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            binding.tvItemName.paintFlags = binding.tvItemName.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            binding.tvSupplementalInfo.paintFlags = binding.tvSupplementalInfo.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            binding.cardShoppingItem.alpha = BOUGHT_CARD_ALPHA
        } else {
            binding.tvQuantityToBuy.paintFlags = binding.tvQuantityToBuy.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            binding.tvItemName.paintFlags = binding.tvItemName.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            binding.tvSupplementalInfo.paintFlags = binding.tvSupplementalInfo.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            binding.cardShoppingItem.alpha = ACTIVE_CARD_ALPHA
        }

        binding.cbBought.setOnCheckedChangeListener { _, isChecked ->
            onItemBoughtChanged(ingredient, isChecked)
        }

        binding.cardShoppingItem.setOnClickListener {
            binding.cbBought.isChecked = !binding.cbBought.isChecked
        }

        val photoUri = ingredient.imageUri?.takeIf { it.isNotBlank() }
        if (photoUri != null) {
            binding.ivItemPhoto.visibility = View.VISIBLE
            binding.ivItemPhoto.load(photoUri)
            binding.ivItemPhoto.setOnClickListener {
                onPhotoClick?.invoke(ingredient)
            }
        } else {
            binding.ivItemPhoto.setImageDrawable(null)
            binding.ivItemPhoto.visibility = View.GONE
            binding.ivItemPhoto.setOnClickListener(null)
        }
    }

    object DiffCallback : DiffUtil.ItemCallback<Ingredient>() {
        override fun areItemsTheSame(oldItem: Ingredient, newItem: Ingredient): Boolean = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: Ingredient, newItem: Ingredient): Boolean = oldItem == newItem
    }

    companion object {
        const val ACTIVE_CARD_ALPHA = 1.0f
        const val BOUGHT_CARD_ALPHA = 0.55f

        /**
         * Détermine si l'article est considéré comme déjà acheté/reconstitué :
         * strictement au-dessus du seuil d'alerte (évite qu'un article en Stock Faible avec `qty > 0`
         * mais `qty <= minThreshold` n'arrive déjà coché et barré dans la liste de courses).
         */
        fun isItemBought(currentQty: Double, targetThreshold: Double): Boolean {
            return currentQty > targetThreshold.coerceAtLeast(0.0)
        }

        fun calculateNetMissing(currentQty: Double, targetThreshold: Double): Double {
            return if (targetThreshold > currentQty) {
                targetThreshold - currentQty
            } else {
                1.0
            }
        }

        fun formatPackInfo(packSize: Double, numPacks: Int): String {
            if (packSize <= 1.0) {
                return ""
            }

            val plural = if (numPacks > 1) {
                "s"
            } else {
                ""
            }

            val formattedPackSize = IngredientAdapter.formatDoubleValue(packSize)
            return " ($numPacks pack$plural de $formattedPackSize)"
        }
    }
}
