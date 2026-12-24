package com.chefinventory.app.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ItemMatchRecipeBinding
import com.chefinventory.app.utils.RecipeMatchResult
import com.chefinventory.app.utils.setOnSingleClickListener

/**
 * RecyclerView adapter displaying recipes ranked by pantry match percentage,
 * with missing ingredients summary and quick add-to-shopping-list action.
 *
 * @property onAddMissingClicked Optional callback invoked when the user taps the add-missing button.
 * @property onRecipeClicked Callback invoked when the user taps a recipe card.
 */
class MatchRecipeAdapter(
    private val onAddMissingClicked: ((RecipeMatchResult) -> Unit)? = null,
    private val onRecipeClicked: (RecipeMatchResult) -> Unit
) : ListAdapter<RecipeMatchResult, MatchRecipeAdapter.ViewHolder>(DiffCallback) {

    /**
     * ViewHolder holding the view binding for a single matched recipe card.
     *
     * @property binding ViewBinding for `item_match_recipe.xml`.
     */
    class ViewHolder(val binding: ItemMatchRecipeBinding) : RecyclerView.ViewHolder(binding.root)

    /**
     * Inflates a new [ViewHolder] for the matched recipes list.
     *
     * @param parent Parent view group.
     * @param viewType View type identifier.
     * @return Newly inflated [ViewHolder].
     */
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemMatchRecipeBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(binding)
    }

    /**
     * Binds the [RecipeMatchResult] at [position] to [holder], updating match badge color,
     * stock summary, missing ingredients list, and click listeners.
     *
     * @param holder Target view holder.
     * @param position Adapter position.
     */
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = getItem(position)
        val binding = holder.binding
        val context = binding.root.context

        binding.tvRecipeTitle.text = item.recipe.title
        val pctInt = item.matchPercentage.toInt()
        binding.tvMatchPercentage.text = context.getString(R.string.match_percentage_format, pctInt)

        if (pctInt == 100) {
            binding.tvMatchPercentage.setBackgroundColor(
                ContextCompat.getColor(context, android.R.color.holo_green_dark)
            )
            binding.tvStockDetails.text = context.getString(
                R.string.match_details_100_format,
                item.totalInStock,
                item.totalRequired
            )
            binding.tvMissingDetails.visibility = View.GONE
            binding.btnAddMissingToShopping.visibility = View.GONE
            binding.btnAddMissingToShopping.setOnClickListener(null)
        } else {
            val color = if (pctInt >= 50) android.R.color.holo_orange_dark else android.R.color.holo_red_dark
            binding.tvMatchPercentage.setBackgroundColor(ContextCompat.getColor(context, color))
            binding.tvStockDetails.text = context.getString(
                R.string.match_details_partial_format,
                item.totalInStock,
                item.totalRequired
            )
            binding.tvMissingDetails.visibility = View.VISIBLE
            binding.tvMissingDetails.text = context.getString(
                R.string.match_details_missing_format,
                item.missingIngredients.joinToString(", ")
            )
            if (item.missingIngredients.isNotEmpty()) {
                binding.btnAddMissingToShopping.visibility = View.VISIBLE
                binding.btnAddMissingToShopping.setOnSingleClickListener {
                    onAddMissingClicked?.invoke(item)
                }
            } else {
                binding.btnAddMissingToShopping.visibility = View.GONE
                binding.btnAddMissingToShopping.setOnClickListener(null)
            }
        }

        binding.root.setOnSingleClickListener {
            onRecipeClicked(item)
        }
    }

    /**
     * DiffUtil callback comparing [RecipeMatchResult] entries by recipe ID and full equality.
     */
    object DiffCallback : DiffUtil.ItemCallback<RecipeMatchResult>() {
        /**
         * Checks whether two match results refer to the same recipe ID.
         *
         * @param oldItem Previous match result.
         * @param newItem New match result.
         * @return `true` if both items share the same recipe ID.
         */
        override fun areItemsTheSame(oldItem: RecipeMatchResult, newItem: RecipeMatchResult): Boolean {
            return oldItem.recipe.id == newItem.recipe.id
        }

        /**
         * Checks whether two match results have identical content.
         *
         * @param oldItem Previous match result.
         * @param newItem New match result.
         * @return `true` if all properties are equal.
         */
        override fun areContentsTheSame(oldItem: RecipeMatchResult, newItem: RecipeMatchResult): Boolean {
            return oldItem == newItem
        }
    }
}
