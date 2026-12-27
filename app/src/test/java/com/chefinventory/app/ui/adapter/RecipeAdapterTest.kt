package com.chefinventory.app.ui.adapter

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.model.Recipe
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit tests for [RecipeAdapter]: conditional display of prep/cook/kcal metadata (no "0 min"),
 * category/nutrition visibility, thumbnail placeholder reset on recycling, click handling, and DiffUtil.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeAdapterTest {

    private lateinit var context: Context
    private lateinit var parentContainer: FrameLayout

    /**
     * Initializes themed application context and parent container before each test.
     */
    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_ChefInventory)
        parentContainer = FrameLayout(context)
    }

    /**
     * Verifies full binding when prep, cook, kcal, category, nutrition, and image are all provided.
     */
    @Test
    fun testBindFullRecipeInfoCategoryImageAndClick() {
        var clickedRecipe: Recipe? = null
        val adapter = RecipeAdapter { clickedRecipe = it }

        val recipe = Recipe(
            id = 10L,
            title = "Tarte aux pommes",
            preparationTimeMinutes = 20,
            cookingTimeMinutes = 40,
            kcalPerServing = 350,
            category = "Dessert",
            nutritionInfo = "Glucides: 45g",
            imageUri = "file:///tmp/tarte.jpg",
            updatedAt = 1000L
        )

        adapter.submitList(listOf(recipe))

        val viewHolder = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.onBindViewHolder(viewHolder, 0)

        assertThat(viewHolder.binding.tvRecipeTitle.text.toString()).isEqualTo("Tarte aux pommes")
        assertThat(viewHolder.binding.tvRecipeInfo.visibility).isEqualTo(View.VISIBLE)
        assertThat(viewHolder.binding.tvRecipeInfo.text.toString()).contains("20 min")
        assertThat(viewHolder.binding.tvRecipeInfo.text.toString()).contains("40 min")
        assertThat(viewHolder.binding.tvRecipeInfo.text.toString()).contains("350 kcal")
        assertThat(viewHolder.binding.tvRecipeCategory.visibility).isEqualTo(View.VISIBLE)
        assertThat(viewHolder.binding.tvRecipeCategory.text.toString()).contains("Dessert")
        assertThat(viewHolder.binding.tvRecipeCategory.text.toString()).contains("Glucides: 45g")

        viewHolder.binding.root.performClick()
        assertThat(clickedRecipe).isEqualTo(recipe)
    }

    /**
     * Verifies that null or zero preparation/cooking/kcal values are omitted (never shown as "0 min")
     * and that the info row is hidden when no positive value is available.
     */
    @Test
    fun testBindOmitsNullOrZeroTimesAndHidesEmptyInfoRow() {
        val adapter = RecipeAdapter {}

        val prepOnlyNullCook = Recipe(
            id = 1L,
            title = "Salade fraîche",
            category = "Entrée",
            preparationTimeMinutes = 15,
            cookingTimeMinutes = null,
            kcalPerServing = null
        )
        val prepOnlyZeroCook = Recipe(
            id = 2L,
            title = "Tartare",
            category = "Entrée",
            preparationTimeMinutes = 10,
            cookingTimeMinutes = 0,
            kcalPerServing = 0
        )
        val cookOnly = Recipe(
            id = 3L,
            title = "Rôti",
            category = null,
            nutritionInfo = "Protéines: 30g",
            preparationTimeMinutes = 0,
            cookingTimeMinutes = 45,
            kcalPerServing = null
        )
        val kcalOnly = Recipe(
            id = 4L,
            title = "Yaourt",
            category = "Dessert",
            preparationTimeMinutes = null,
            cookingTimeMinutes = 0,
            kcalPerServing = 120
        )
        val noInfoAndBlankCategory = Recipe(
            id = 5L,
            title = "Eau",
            category = "   ",
            nutritionInfo = "   ",
            preparationTimeMinutes = null,
            cookingTimeMinutes = 0,
            kcalPerServing = 0
        )

        adapter.submitList(listOf(prepOnlyNullCook, prepOnlyZeroCook, cookOnly, kcalOnly, noInfoAndBlankCategory))
        val vh = adapter.onCreateViewHolder(parentContainer, 0)

        adapter.onBindViewHolder(vh, 0)
        assertThat(vh.binding.tvRecipeInfo.visibility).isEqualTo(View.VISIBLE)
        assertThat(vh.binding.tvRecipeInfo.text.toString()).isEqualTo(context.getString(R.string.recipe_prep_time_format, 15))
        assertThat(vh.binding.tvRecipeInfo.text.toString()).doesNotContain("0 min")
        assertThat(vh.binding.tvRecipeCategory.visibility).isEqualTo(View.VISIBLE)
        assertThat(vh.binding.tvRecipeCategory.text.toString()).isEqualTo("Entrée")

        adapter.onBindViewHolder(vh, 1)
        assertThat(vh.binding.tvRecipeInfo.visibility).isEqualTo(View.VISIBLE)
        assertThat(vh.binding.tvRecipeInfo.text.toString()).isEqualTo(context.getString(R.string.recipe_prep_time_format, 10))
        assertThat(vh.binding.tvRecipeInfo.text.toString()).doesNotContain("|")
        assertThat(vh.binding.tvRecipeInfo.text.toString()).doesNotContain(" 0 min")

        adapter.onBindViewHolder(vh, 2)
        assertThat(vh.binding.tvRecipeInfo.visibility).isEqualTo(View.VISIBLE)
        assertThat(vh.binding.tvRecipeInfo.text.toString()).isEqualTo(context.getString(R.string.recipe_cook_time_format, 45))
        assertThat(vh.binding.tvRecipeInfo.text.toString()).doesNotContain("0 min")
        assertThat(vh.binding.tvRecipeCategory.visibility).isEqualTo(View.VISIBLE)
        assertThat(vh.binding.tvRecipeCategory.text.toString()).isEqualTo("Protéines: 30g")

        adapter.onBindViewHolder(vh, 3)
        assertThat(vh.binding.tvRecipeInfo.visibility).isEqualTo(View.VISIBLE)
        assertThat(vh.binding.tvRecipeInfo.text.toString()).isEqualTo(context.getString(R.string.recipe_kcal_format, 120))
        assertThat(vh.binding.tvRecipeInfo.text.toString()).doesNotContain("|")

        adapter.onBindViewHolder(vh, 4)
        assertThat(vh.binding.tvRecipeInfo.visibility).isEqualTo(View.GONE)
        assertThat(vh.binding.tvRecipeInfo.text.toString()).isEmpty()
        assertThat(vh.binding.tvRecipeCategory.visibility).isEqualTo(View.GONE)
        assertThat(vh.binding.tvRecipeCategory.text.toString()).isEmpty()
    }

    /**
     * Verifies that binding a recipe without an imageUri on a recycled ViewHolder restores the gallery placeholder.
     */
    @Test
    fun testRecycledViewHolderResetsThumbnailWhenImageUriIsBlankOrNull() {
        val adapter = RecipeAdapter {}
        val withImage = Recipe(id = 1L, title = "Avec photo", imageUri = "file:///tmp/photo.jpg")
        val withoutImage = Recipe(id = 2L, title = "Sans photo", imageUri = null)
        val blankImage = Recipe(id = 3L, title = "URI vide", imageUri = "   ")
        val literalNullImage = Recipe(id = 4L, title = "URI littéral null", imageUri = "null")

        adapter.submitList(listOf(withImage, withoutImage, blankImage, literalNullImage))
        val vh = adapter.onCreateViewHolder(parentContainer, 0)

        adapter.onBindViewHolder(vh, 0)
        adapter.onBindViewHolder(vh, 1)
        assertThat(vh.binding.ivRecipeThumbnail.drawable).isNotNull()

        adapter.onBindViewHolder(vh, 2)
        assertThat(vh.binding.ivRecipeThumbnail.drawable).isNotNull()

        adapter.onBindViewHolder(vh, 3)
        assertThat(vh.binding.ivRecipeThumbnail.drawable).isNotNull()
    }

    /**
     * Verifies [RecipeAdapter.RecipeDiffCallback] item and content comparison.
     */
    @Test
    fun testRecipeDiffCallbackComparesItemsAndContents() {
        val diffCallback = RecipeAdapter.RecipeDiffCallback()
        val r1 = Recipe(id = 10L, title = "Crêpes", updatedAt = 1000L)
        val r1Same = Recipe(id = 10L, title = "Crêpes", updatedAt = 1000L)
        val r2 = Recipe(id = 20L, title = "Gaufres", updatedAt = 1000L)

        assertThat(diffCallback.areItemsTheSame(r1, r1Same)).isTrue()
        assertThat(diffCallback.areItemsTheSame(r1, r2)).isFalse()
        assertThat(diffCallback.areContentsTheSame(r1, r1Same)).isTrue()
        assertThat(diffCallback.areContentsTheSame(r1, r2)).isFalse()
    }
}
