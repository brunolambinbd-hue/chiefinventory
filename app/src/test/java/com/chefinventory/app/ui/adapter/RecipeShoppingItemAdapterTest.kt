package com.chefinventory.app.ui.adapter

import android.content.Context
import android.graphics.Paint
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.model.RecipeShoppingItem
import com.google.common.truth.Truth.assertThat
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
    }
}
