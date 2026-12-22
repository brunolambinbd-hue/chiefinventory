package com.chefinventory.app.ui.adapter

import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ItemShoppingListBinding
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.utils.RecipeShoppingBeautifier

/**
 * Adaptateur affichant dans la Liste de courses les ingrédients manquants issus des recettes prévues,
 * avec le même rendu « feuille papier » (coché/barré + carte estompée) que [ShoppingListAdapter].
 */
class RecipeShoppingItemAdapter(
    private val onRecipeClick: ((RecipeShoppingItem) -> Unit)? = null,
    private val onIngredientClick: ((RecipeShoppingItem) -> Unit)? = null,
    private val onItemBoughtChanged: (RecipeShoppingItem, Boolean) -> Unit
) : ListAdapter<RecipeShoppingItem, RecipeShoppingItemAdapter.ViewHolder>(DiffCallback) {

    class ViewHolder(val binding: ItemShoppingListBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemShoppingListBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val rawItem = getItem(position)
        val binding = holder.binding
        val context = binding.root.context
        val item = RecipeShoppingBeautifier.beautify(context, rawItem)

        val qtyWithUnit = ShoppingListAdapter.formatQuantityWithUnit(context, item.quantity, item.unit)
        if (qtyWithUnit.isNotEmpty()) {
            binding.tvQuantityToBuy.text = qtyWithUnit
            binding.tvQuantityToBuy.visibility = View.VISIBLE
            binding.tvItemName.text = context.getString(R.string.shopping_item_name_format, item.ingredientName, "")
        } else {
            binding.tvQuantityToBuy.text = ""
            binding.tvQuantityToBuy.visibility = View.GONE
            binding.tvItemName.text = item.ingredientName
        }

        binding.tvOrganicBadge.visibility = View.GONE
        binding.ivItemPhoto.setImageDrawable(null)
        binding.ivItemPhoto.visibility = View.GONE
        binding.ivItemPhoto.setOnClickListener(null)

        val supplemental = item.supplementalInfo?.trim()?.takeIf { it.isNotEmpty() }
        if (supplemental != null) {
            binding.tvSupplementalInfo.text = supplemental
            binding.tvSupplementalInfo.visibility = View.VISIBLE
        } else {
            binding.tvSupplementalInfo.text = ""
            binding.tvSupplementalInfo.visibility = View.GONE
        }

        binding.tvCategoryAndLocation.text = context.getString(
            R.string.shopping_recipe_source_format,
            item.recipeTitle
        )
        if (onRecipeClick != null) {
            binding.tvCategoryAndLocation.paintFlags =
                binding.tvCategoryAndLocation.paintFlags or Paint.UNDERLINE_TEXT_FLAG
            binding.tvCategoryAndLocation.isClickable = true
            binding.tvCategoryAndLocation.setOnClickListener {
                onRecipeClick.invoke(item)
            }
        } else {
            binding.tvCategoryAndLocation.paintFlags =
                binding.tvCategoryAndLocation.paintFlags and Paint.UNDERLINE_TEXT_FLAG.inv()
            binding.tvCategoryAndLocation.setOnClickListener(null)
            binding.tvCategoryAndLocation.isClickable = false
        }

        binding.cbBought.setOnCheckedChangeListener(null)
        binding.cbBought.isChecked = item.isBought

        if (item.isBought) {
            binding.tvQuantityToBuy.paintFlags = binding.tvQuantityToBuy.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            binding.tvItemName.paintFlags = binding.tvItemName.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            binding.tvSupplementalInfo.paintFlags = binding.tvSupplementalInfo.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            binding.cardShoppingItem.alpha = ShoppingListAdapter.BOUGHT_CARD_ALPHA
        } else {
            binding.tvQuantityToBuy.paintFlags = binding.tvQuantityToBuy.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            binding.tvItemName.paintFlags = binding.tvItemName.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            binding.tvSupplementalInfo.paintFlags = binding.tvSupplementalInfo.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
            binding.cardShoppingItem.alpha = ShoppingListAdapter.ACTIVE_CARD_ALPHA
        }

        binding.cbBought.setOnCheckedChangeListener { _, isChecked ->
            onItemBoughtChanged(rawItem, isChecked)
        }
        binding.cardShoppingItem.setOnClickListener {
            binding.cbBought.isChecked = !binding.cbBought.isChecked
        }

        if (onIngredientClick != null) {
            binding.tvItemName.isClickable = true
            binding.tvItemName.setOnClickListener {
                onIngredientClick.invoke(item)
            }
        } else {
            binding.tvItemName.setOnClickListener(null)
            binding.tvItemName.isClickable = false
        }
    }

    object DiffCallback : DiffUtil.ItemCallback<RecipeShoppingItem>() {
        override fun areItemsTheSame(oldItem: RecipeShoppingItem, newItem: RecipeShoppingItem): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: RecipeShoppingItem, newItem: RecipeShoppingItem): Boolean =
            oldItem == newItem
    }
}
