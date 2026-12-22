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
import com.chefinventory.app.databinding.ItemShoppingListBinding
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.utils.RecipeShoppingBeautifier
import com.chefinventory.app.utils.RecipeShoppingPlanner

/**
 * Adaptateur affichant dans la Liste de courses les ingrédients manquants issus des recettes prévues,
 * avec le même rendu « feuille papier » (coché/barré + carte estompée) que [ShoppingListAdapter]
 * et un enrichissement en direct depuis la fiche `ON_DEMAND` éventuellement liée (marque, unité, Bio, photo).
 */
class RecipeShoppingItemAdapter(
    private val onRecipeClick: ((RecipeShoppingItem) -> Unit)? = null,
    private val onIngredientClick: ((RecipeShoppingItem) -> Unit)? = null,
    private val onPhotoClick: ((Ingredient) -> Unit)? = null,
    private val onItemBoughtChanged: (RecipeShoppingItem, Boolean) -> Unit
) : ListAdapter<RecipeShoppingItem, RecipeShoppingItemAdapter.ViewHolder>(DiffCallback) {

    private var linkedIngredientsById: Map<Long, Ingredient> = emptyMap()

    /**
     * Met à jour la map des fiches [Ingredient] (notamment `ON_DEMAND`) servant à enrichir en direct
     * les articles de recettes liés via `linkedIngredientId`, et rafraîchit uniquement les lignes impactées.
     *
     * @param ingredientsById Map `ingredientId -> Ingredient` issue du garde-manger.
     */
    fun setLinkedIngredients(ingredientsById: Map<Long, Ingredient>) {
        val previous = linkedIngredientsById
        linkedIngredientsById = ingredientsById
        currentList.forEachIndexed { index, item ->
            val linkedId = item.linkedIngredientId
            if (linkedId != null && previous[linkedId] != ingredientsById[linkedId]) {
                notifyItemChanged(index)
            }
        }
    }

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
        val linkedId = item.linkedIngredientId
        val linkedIngredient = if (linkedId != null) {
            linkedIngredientsById[linkedId]
        } else {
            null
        }

        val (effectiveQty, effectiveUnit) = RecipeShoppingPlanner.resolveEffectiveQuantityAndUnit(
            recipeQuantity = item.quantity,
            recipeUnit = item.unit,
            linkedIngredient = linkedIngredient
        )
        val qtyWithUnit = ShoppingListAdapter.formatQuantityWithUnit(context, effectiveQty, effectiveUnit)
        if (qtyWithUnit.isNotEmpty()) {
            binding.tvQuantityToBuy.text = qtyWithUnit
            binding.tvQuantityToBuy.visibility = View.VISIBLE
            binding.tvItemName.text = context.getString(R.string.shopping_item_name_format, item.ingredientName, "")
        } else {
            binding.tvQuantityToBuy.text = ""
            binding.tvQuantityToBuy.visibility = View.GONE
            binding.tvItemName.text = item.ingredientName
        }

        if (linkedIngredient != null && linkedIngredient.isOrganic) {
            binding.tvOrganicBadge.text = context.getString(R.string.badge_organic)
            binding.tvOrganicBadge.visibility = View.VISIBLE
        } else {
            binding.tvOrganicBadge.visibility = View.GONE
        }

        bindLinkedPhoto(binding, linkedIngredient)

        val supplemental = RecipeShoppingPlanner.mergeSupplementalWithLinked(item.supplementalInfo, linkedIngredient)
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

    /**
     * Affiche la miniature photo de [linkedIngredient] lorsqu'une URI non vide est disponible,
     * ou réinitialise proprement la vue pour éviter tout artefact lors du recyclage du ViewHolder.
     *
     * @param binding ViewBinding de la carte en cours de liaison.
     * @param linkedIngredient Fiche `ON_DEMAND` liée ou `null`.
     */
    private fun bindLinkedPhoto(binding: ItemShoppingListBinding, linkedIngredient: Ingredient?) {
        if (linkedIngredient == null) {
            clearLinkedPhoto(binding)
            return
        }
        val rawUri = linkedIngredient.imageUri
        if (rawUri == null || rawUri.isBlank()) {
            clearLinkedPhoto(binding)
            return
        }
        binding.ivItemPhoto.visibility = View.VISIBLE
        binding.ivItemPhoto.load(rawUri)
        if (onPhotoClick != null) {
            binding.ivItemPhoto.isClickable = true
            binding.ivItemPhoto.setOnClickListener {
                onPhotoClick.invoke(linkedIngredient)
            }
        } else {
            binding.ivItemPhoto.setOnClickListener(null)
            binding.ivItemPhoto.isClickable = false
        }
    }

    /**
     * Réinitialise la miniature photo pour éviter tout artefact lors du recyclage du ViewHolder.
     *
     * @param binding ViewBinding de la carte à réinitialiser.
     */
    private fun clearLinkedPhoto(binding: ItemShoppingListBinding) {
        binding.ivItemPhoto.setImageDrawable(null)
        binding.ivItemPhoto.visibility = View.GONE
        binding.ivItemPhoto.setOnClickListener(null)
        binding.ivItemPhoto.isClickable = false
    }

    object DiffCallback : DiffUtil.ItemCallback<RecipeShoppingItem>() {
        override fun areItemsTheSame(oldItem: RecipeShoppingItem, newItem: RecipeShoppingItem): Boolean =
            oldItem.id == newItem.id

        override fun areContentsTheSame(oldItem: RecipeShoppingItem, newItem: RecipeShoppingItem): Boolean =
            oldItem == newItem
    }
}
