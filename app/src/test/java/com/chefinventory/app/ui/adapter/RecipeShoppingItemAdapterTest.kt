package com.chefinventory.app.ui.adapter

import android.content.Context
import android.graphics.Paint
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.model.RecipeShoppingItem
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeShoppingItemAdapterTest {

    private lateinit var context: Context
    private lateinit var parent: FrameLayout

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_ChefInventory)
        parent = FrameLayout(context)
    }

    @Test
    fun `binds quantity unit supplemental info recipe label bought styling and card click`() {
        var toggledItem: RecipeShoppingItem? = null
        var toggledState: Boolean? = null
        val adapter = RecipeShoppingItemAdapter { item, bought ->
            toggledItem = item
            toggledState = bought
        }

        val withQty = RecipeShoppingItem(
            id = 1L,
            recipeId = 10L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "Ricotta",
            quantity = 250.0,
            unit = "g",
            supplementalInfo = "fraîche",
            isBought = false
        )
        val withoutUnit = RecipeShoppingItem(
            id = 2L,
            recipeId = 10L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "Oignon",
            quantity = 2.0,
            unit = "   ",
            supplementalInfo = "   ",
            isBought = false
        )
        val boughtNoQty = RecipeShoppingItem(
            id = 3L,
            recipeId = 11L,
            recipeTitle = "Quiche",
            ingredientName = "Muscade",
            quantity = null,
            unit = null,
            supplementalInfo = null,
            isBought = true
        )

        adapter.submitList(listOf(withQty, withoutUnit, boughtNoQty))

        val vh0 = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(vh0, 0)
        assertThat(vh0.binding.tvQuantityToBuy.visibility).isEqualTo(View.VISIBLE)
        assertThat(vh0.binding.tvQuantityToBuy.text.toString()).isEqualTo("250 g")
        assertThat(vh0.binding.tvItemName.text.toString()).contains("Ricotta")
        assertThat(vh0.binding.tvSupplementalInfo.visibility).isEqualTo(View.VISIBLE)
        assertThat(vh0.binding.tvSupplementalInfo.text.toString()).isEqualTo("fraîche")
        assertThat(vh0.binding.tvCategoryAndLocation.text.toString())
            .isEqualTo(context.getString(R.string.shopping_recipe_source_format, "Lasagnes faciles"))
        assertThat(vh0.binding.cbBought.isChecked).isFalse()
        assertThat(vh0.binding.cardShoppingItem.alpha).isEqualTo(ShoppingListAdapter.ACTIVE_CARD_ALPHA)
        assertThat(vh0.binding.tvItemName.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG).isEqualTo(0)

        vh0.binding.cardShoppingItem.performClick()
        assertThat(toggledItem).isEqualTo(withQty)
        assertThat(toggledState).isTrue()

        val vh1 = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(vh1, 1)
        assertThat(vh1.binding.tvQuantityToBuy.text.toString()).isEqualTo("2")
        assertThat(vh1.binding.tvSupplementalInfo.visibility).isEqualTo(View.GONE)

        val vh2 = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(vh2, 2)
        assertThat(vh2.binding.tvQuantityToBuy.visibility).isEqualTo(View.GONE)
        assertThat(vh2.binding.tvItemName.text.toString()).isEqualTo("Muscade")
        assertThat(vh2.binding.cbBought.isChecked).isTrue()
        assertThat(vh2.binding.cardShoppingItem.alpha).isEqualTo(ShoppingListAdapter.BOUGHT_CARD_ALPHA)
        assertThat(vh2.binding.tvItemName.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG).isNotEqualTo(0)
    }

    @Test
    fun `DiffCallback compares ids and contents`() {
        val a = RecipeShoppingItem(id = 1L, recipeId = 10L, recipeTitle = "Lasagnes", ingredientName = "Ricotta", createdAt = 1L)
        val aSame = a.copy()
        val b = a.copy(id = 2L, ingredientName = "Basilic")

        assertThat(RecipeShoppingItemAdapter.DiffCallback.areItemsTheSame(a, aSame)).isTrue()
        assertThat(RecipeShoppingItemAdapter.DiffCallback.areItemsTheSame(a, b)).isFalse()
        assertThat(RecipeShoppingItemAdapter.DiffCallback.areContentsTheSame(a, aSame)).isTrue()
        assertThat(RecipeShoppingItemAdapter.DiffCallback.areContentsTheSame(a, b)).isFalse()
    }

    @Test
    fun testOnBindViewHolder_BeautifiesLegacyMozzarellaBallWithUne() {
        val adapter = RecipeShoppingItemAdapter { _, _ -> }
        val legacyMozza = RecipeShoppingItem(
            id = 42L,
            recipeId = 10L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "boule de mozzarella",
            quantity = null,
            unit = null,
            supplementalInfo = "Une",
            isBought = false
        )
        adapter.submitList(listOf(legacyMozza))

        val vh = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(vh, 0)

        assertThat(vh.binding.tvQuantityToBuy.visibility).isEqualTo(View.VISIBLE)
        assertThat(vh.binding.tvQuantityToBuy.text.toString()).isEqualTo("1 boule")
        assertThat(vh.binding.tvItemName.text.toString()).isEqualTo("— mozzarella")
        assertThat(vh.binding.tvSupplementalInfo.visibility).isEqualTo(View.GONE)
        assertThat(vh.binding.tvCategoryAndLocation.paintFlags and Paint.UNDERLINE_TEXT_FLAG).isEqualTo(0)
        assertThat(vh.binding.tvCategoryAndLocation.isClickable).isFalse()
    }

    @Test
    fun testRecipeSourceClick_InvokesOnRecipeClickWithoutTogglingBought() {
        var clickedRecipe: RecipeShoppingItem? = null
        var toggled = false
        val adapter = RecipeShoppingItemAdapter(
            onRecipeClick = { clickedRecipe = it },
            onItemBoughtChanged = { _, _ -> toggled = true }
        )
        val item = RecipeShoppingItem(
            id = 50L,
            recipeId = 77L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "Ricotta",
            quantity = 250.0,
            unit = "g",
            isBought = false
        )
        adapter.submitList(listOf(item))

        val vh = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(vh, 0)

        assertThat(vh.binding.tvCategoryAndLocation.isClickable).isTrue()
        assertThat(vh.binding.tvCategoryAndLocation.paintFlags and Paint.UNDERLINE_TEXT_FLAG).isNotEqualTo(0)

        vh.binding.tvCategoryAndLocation.performClick()

        assertThat(clickedRecipe).isEqualTo(item)
        assertThat(toggled).isFalse()
        assertThat(vh.binding.cbBought.isChecked).isFalse()
        assertThat(vh.binding.tvItemName.isClickable).isFalse()
    }

    @Test
    fun testItemNameClick_InvokesOnIngredientClickWithBeautifiedItemWithoutTogglingBought() {
        var clickedIngredient: RecipeShoppingItem? = null
        var toggled = false
        val adapter = RecipeShoppingItemAdapter(
            onIngredientClick = { clickedIngredient = it },
            onItemBoughtChanged = { _, _ -> toggled = true }
        )
        val legacyBeef = RecipeShoppingItem(
            id = 51L,
            recipeId = 77L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "g de bœuf haché",
            quantity = 500.0,
            unit = null,
            isBought = false
        )
        adapter.submitList(listOf(legacyBeef))

        val vh = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(vh, 0)

        assertThat(vh.binding.tvQuantityToBuy.text.toString()).isEqualTo("500 g")
        assertThat(vh.binding.tvItemName.text.toString()).isEqualTo("— bœuf haché")
        assertThat(vh.binding.tvItemName.isClickable).isTrue()
        assertThat(vh.binding.tvQuantityToBuy.isClickable).isFalse()

        vh.binding.tvItemName.performClick()

        assertThat(clickedIngredient?.ingredientName).isEqualTo("bœuf haché")
        assertThat(clickedIngredient?.quantity).isEqualTo(500.0)
        assertThat(clickedIngredient?.unit).isEqualTo("g")
        assertThat(toggled).isFalse()
        assertThat(vh.binding.cbBought.isChecked).isFalse()
    }

    /**
     * Vérifie qu'un article legacy persisté avec préfixe d'approximation
     * (`"Environ 600 g de coulis de tomates"`) est immédiatement réparé à l'affichage :
     * quantité `600 g`, nom `— coulis de tomates`, et `supplementalInfo` visible avec `"Environ"`.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testBind_LegacyApproximationPrefix_DisplaysQuantityUnitNameAndApproximationInSupplementalInfo() {
        val adapter = RecipeShoppingItemAdapter(
            onItemBoughtChanged = { _, _ -> }
        )
        val legacyCoulis = RecipeShoppingItem(
            id = 52L,
            recipeId = 77L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "Environ 600 g de coulis de tomates",
            quantity = null,
            unit = null,
            supplementalInfo = null,
            isBought = false
        )
        adapter.submitList(listOf(legacyCoulis))

        val vh = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(vh, 0)

        assertThat(vh.binding.tvQuantityToBuy.text.toString()).isEqualTo("600 g")
        assertThat(vh.binding.tvItemName.text.toString()).isEqualTo("— coulis de tomates")
        assertThat(vh.binding.tvSupplementalInfo.visibility).isEqualTo(View.VISIBLE)
        assertThat(vh.binding.tvSupplementalInfo.text.toString()).isEqualTo("Environ")
    }
}
