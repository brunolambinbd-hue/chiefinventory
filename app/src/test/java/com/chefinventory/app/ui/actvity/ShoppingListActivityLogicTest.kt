package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.ui.viewmodel.ShoppingListViewModel
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests de logique pure (`companion object`) de [ShoppingListActivity] :
 * builder d'Intent, partitionnement stock / recettes et règle de seuil minimum.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShoppingListActivityLogicTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun createIntent_targetsShoppingListActivity() {
        val intent = ShoppingListActivity.createIntent(context)
        assertThat(intent.component?.className).isEqualTo(ShoppingListActivity::class.java.name)
    }

    @Test
    fun partitionStockItems_separatesUnboughtFromCheckedOrRestocked() {
        val unbought = Ingredient(id = 1L, name = "Lait", quantity = 0.0, minThreshold = 2.0)
        val checked = Ingredient(id = 2L, name = "Beurre", quantity = 0.0, minThreshold = 1.0)
        val restocked = Ingredient(id = 3L, name = "Eau", quantity = 6.0, minThreshold = 2.0)

        val (top, bottom) = ShoppingListActivity.partitionStockItems(
            items = listOf(checked, unbought, restocked),
            checkedIds = setOf(2L)
        )

        assertThat(top).containsExactly(unbought).inOrder()
        assertThat(bottom).containsExactly(checked, restocked).inOrder()
    }

    @Test
    fun partitionRecipeItems_separatesUnboughtFromBought() {
        val unbought = RecipeShoppingItem(
            id = 10L,
            recipeId = 42L,
            recipeTitle = "Lasagnes",
            ingredientName = "coulis de tomates",
            isBought = false
        )
        val bought = RecipeShoppingItem(
            id = 11L,
            recipeId = 42L,
            recipeTitle = "Lasagnes",
            ingredientName = "mozzarella",
            isBought = true
        )

        val (top, bottom) = ShoppingListActivity.partitionRecipeItems(listOf(bought, unbought))
        assertThat(top).containsExactly(unbought).inOrder()
        assertThat(bottom).containsExactly(bought).inOrder()
    }

    @Test
    fun minThresholdRule_includesLowStockAndOutOfStockButExcludesHealthyAtThreshold() {
        val lowStock = Ingredient(
            name = "Lait demi-écrémé",
            quantity = 0.25,
            unit = "l",
            minThreshold = 0.5,
            stockPolicy = StockPolicy.PERMANENT
        )
        val outOfStock = Ingredient(
            name = "Beurre",
            quantity = 0.0,
            unit = "g",
            minThreshold = 50.0,
            stockPolicy = StockPolicy.PERMANENT
        )
        val healthyAtThreshold = Ingredient(
            name = "Sauce Tomate",
            quantity = 1.0,
            unit = "pot",
            minThreshold = 1.0,
            stockPolicy = StockPolicy.PERMANENT
        )

        val displayed = listOf(lowStock, outOfStock, healthyAtThreshold)
            .filter { ShoppingListViewModel.isIngredientNeedingPurchase(it) }
        assertThat(displayed).containsExactly(lowStock, outOfStock)
    }
}
