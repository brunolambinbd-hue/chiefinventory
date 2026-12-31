package com.chefinventory.app.ui.actvity

import com.chefinventory.app.model.Ingredient
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Suite de tests unitaires de Type B vérifiant l'inclusion des articles sous le seuil minimum
 * dans la liste de réassort (sans filtrage à 0.0 intempestif).
 */
class ShoppingListActivityMinThresholdTypeBTest {

    @Test
    fun `shoppingList should include ingredients with quantity strictly below minThreshold even if quantity greater than 0`() {
        val lowStockItem = Ingredient(
            name = "Lait demi-écrémé",
            quantity = 0.25,
            unit = "l",
            minThreshold = 0.5,
            stockPolicy = "PERMANENT"
        )

        val outOfStockItem = Ingredient(
            name = "Beurre",
            quantity = 0.0,
            unit = "g",
            minThreshold = 50.0,
            stockPolicy = "PERMANENT"
        )

        val healthyAtThresholdItem = Ingredient(
            name = "Sauce Tomate Petit Pot",
            quantity = 1.0,
            unit = "pot",
            minThreshold = 1.0,
            stockPolicy = "PERMANENT"
        )

        val daoList = listOf(lowStockItem, outOfStockItem, healthyAtThresholdItem)

        // Vérifie que seuls les articles à 0 ou strictement sous le seuil minimum sont conservés
        val displayedList = daoList.filter { com.chefinventory.app.ui.viewmodel.ShoppingListViewModel.isIngredientNeedingPurchase(it) }

        assertThat(displayedList).containsExactly(lowStockItem, outOfStockItem)
    }
}
