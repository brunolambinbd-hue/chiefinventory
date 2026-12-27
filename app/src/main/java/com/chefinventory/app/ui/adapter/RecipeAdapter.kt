package com.chefinventory.app.ui.adapter

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.chefinventory.app.R
import com.chefinventory.app.databinding.ItemRecipeBinding
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.utils.StarterRecipeSeedLoader

/**
 * RecyclerView adapter displaying recipe summary cards (title, positive prep/cook/kcal info,
 * category/nutrition caption, and thumbnail).
 *
 * @property onRecipeClick Callback invoked when a recipe card is clicked.
 */
class RecipeAdapter(private val onRecipeClick: (Recipe) -> Unit) :
    ListAdapter<Recipe, RecipeAdapter.RecipeViewHolder>(RecipeDiffCallback()) {

    companion object {
        private const val INFO_SEPARATOR: String = " | "

        /**
         * Formats the recipe metadata line by including only strictly positive (`> 0`) values
         * for preparation time, cooking time, and kcal per serving.
         *
         * @param context Android context used to resolve localized string templates.
         * @param recipe Recipe whose metadata should be formatted.
         * @return Formatted metadata string, or empty string if none of the three values are positive.
         */
        internal fun formatRecipeInfo(context: Context, recipe: Recipe): String {
            val parts = ArrayList<String>(3)
            val prep = recipe.preparationTimeMinutes
            if (prep != null && prep > 0) {
                parts.add(context.getString(R.string.recipe_prep_time_format, prep))
            }
            val cook = recipe.cookingTimeMinutes
            if (cook != null && cook > 0) {
                parts.add(context.getString(R.string.recipe_cook_time_format, cook))
            }
            val kcal = recipe.kcalPerServing
            if (kcal != null && kcal > 0) {
                parts.add(context.getString(R.string.recipe_kcal_format, kcal))
            }
            return parts.joinToString(INFO_SEPARATOR)
        }
    }

    /**
     * Inflates a new [RecipeViewHolder] for the recipe list.
     *
     * @param parent Parent view group.
     * @param viewType View type identifier.
     * @return Newly inflated [RecipeViewHolder].
     */
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecipeViewHolder {
        val binding = ItemRecipeBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return RecipeViewHolder(binding)
    }

    /**
     * Binds the recipe at [position] to [holder].
     *
     * @param holder Target view holder.
     * @param position Adapter position.
     */
    override fun onBindViewHolder(holder: RecipeViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    /**
     * ViewHolder rendering a single [Recipe] card.
     *
     * @property binding ViewBinding for `item_recipe.xml`.
     */
    inner class RecipeViewHolder(internal val binding: ItemRecipeBinding) :
        RecyclerView.ViewHolder(binding.root) {

        /**
         * Populates all card fields for [recipe], hiding empty metadata/category rows
         * and resetting the thumbnail placeholder when no image URI is present.
         *
         * @param recipe Recipe model to render.
         */
        fun bind(recipe: Recipe) {
            val context = binding.root.context
            binding.tvRecipeTitle.text = recipe.title

            val infoText = formatRecipeInfo(context, recipe)
            if (infoText.isEmpty()) {
                binding.tvRecipeInfo.text = ""
                binding.tvRecipeInfo.visibility = View.GONE
            } else {
                binding.tvRecipeInfo.text = infoText
                binding.tvRecipeInfo.visibility = View.VISIBLE
            }

            val categoryStr = if (recipe.category != null) recipe.category.trim() else ""
            val nutritionStr = if (recipe.nutritionInfo != null) recipe.nutritionInfo.trim() else ""

            val displayCategory = when {
                categoryStr.isNotBlank() && nutritionStr.isNotBlank() ->
                    context.getString(R.string.recipe_category_nutrition_format, categoryStr, nutritionStr)
                categoryStr.isNotBlank() -> categoryStr
                else -> nutritionStr
            }

            if (displayCategory.isEmpty()) {
                binding.tvRecipeCategory.text = ""
                binding.tvRecipeCategory.visibility = View.GONE
            } else {
                binding.tvRecipeCategory.text = displayCategory
                binding.tvRecipeCategory.visibility = View.VISIBLE
            }

            val imageUri = StarterRecipeSeedLoader.sanitizeImageUri(recipe.imageUri)
            if (imageUri != null) {
                binding.ivRecipeThumbnail.load(imageUri)
            } else {
                binding.ivRecipeThumbnail.setImageResource(android.R.drawable.ic_menu_gallery)
            }

            binding.root.setOnClickListener { onRecipeClick(recipe) }
        }
    }

    /**
     * DiffUtil callback comparing [Recipe] items by ID and full content equality.
     */
    class RecipeDiffCallback : DiffUtil.ItemCallback<Recipe>() {
        /**
         * Checks whether two recipes share the same database identifier.
         *
         * @param oldItem Previous recipe item.
         * @param newItem New recipe item.
         * @return `true` if both items have the same ID.
         */
        override fun areItemsTheSame(oldItem: Recipe, newItem: Recipe): Boolean = oldItem.id == newItem.id

        /**
         * Checks whether two recipes have identical content.
         *
         * @param oldItem Previous recipe item.
         * @param newItem New recipe item.
         * @return `true` if all properties are equal.
         */
        override fun areContentsTheSame(oldItem: Recipe, newItem: Recipe): Boolean = oldItem == newItem
    }
}
