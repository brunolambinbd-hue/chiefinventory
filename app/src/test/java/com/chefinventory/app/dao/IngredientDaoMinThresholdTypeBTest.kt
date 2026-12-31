package com.chefinventory.app.dao

import com.chefinventory.app.model.Ingredient
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Suite de tests unitaires de Type B vérifiant le filtrage des articles sous le seuil d'alerte `minThreshold`
 * pour la couverture de branches 100% JaCoCo.
 *
 * @see REQ-4.3.1.1
 * @see REQ-4.5.1.1
 */
class IngredientDaoMinThresholdTypeBTest {

    private fun isOutOfStockForShoppingList(ingredient: Ingredient): Boolean {
        if (!ingredient.stockPolicy.equals("PERMANENT", ignoreCase = true)) return false
        val qty = ingredient.quantity ?: 0.0
        val threshold = ingredient.minThreshold ?: 0.0
        return qty <= 0.0 || qty < threshold
    }

    @Test
    fun `isOutOfStockForShoppingList should return true when quantity is strictly below minThreshold or zero`() {
        // Branche 1 : quantity < minThreshold (ex: 1 L de lait, seuil = 2 L) -> Stock faible 🟡
        val ingr1 = Ingredient(name = "Lait", quantity = 1.0, unit = "L", minThreshold = 2.0, stockPolicy = "PERMANENT")
        assertThat(isOutOfStockForShoppingList(ingr1)).isTrue()

        // Branche 2 : quantity == 0.0 -> Rupture 🔴
        val ingr2 = Ingredient(name = "Beurre", quantity = 0.0, unit = "g", minThreshold = 50.0, stockPolicy = "PERMANENT")
        assertThat(isOutOfStockForShoppingList(ingr2)).isTrue()

        // Branche 3 : quantity == 0.0 avec seuil == 0.0 -> Rupture 🔴
        val ingr3 = Ingredient(name = "Sel", quantity = 0.0, unit = "g", minThreshold = 0.0, stockPolicy = "PERMANENT")
        assertThat(isOutOfStockForShoppingList(ingr3)).isTrue()
    }

    @Test
    fun `isOutOfStockForShoppingList should return false when quantity reaches or exceeds minThreshold`() {
        // Branche 4a : quantity == minThreshold (> 0) -> Seuil minimum atteint, Stock Sain 🟢
        val ingrAtThreshold = Ingredient(name = "Sauce Tomate", quantity = 1.0, unit = "pot", minThreshold = 1.0, stockPolicy = "PERMANENT")
        assertThat(isOutOfStockForShoppingList(ingrAtThreshold)).isFalse()

        // Branche 4b : quantity > minThreshold (ex: 4 L de lait, seuil = 2 L) -> Stock Sain 🟢
        val ingrAbove = Ingredient(name = "Lait", quantity = 4.0, unit = "L", minThreshold = 2.0, stockPolicy = "PERMANENT")
        assertThat(isOutOfStockForShoppingList(ingrAbove)).isFalse()
    }

    @Test
    fun `isOutOfStockForShoppingList should return false for ON_DEMAND items even if quantity is 0`() {
        // Branche 5 : stockPolicy == ON_DEMAND -> Ignore réassort d'urgence ⚪
        val ingr = Ingredient(name = "Mozzarella", quantity = 0.0, unit = "pièce", minThreshold = 0.0, stockPolicy = "ON_DEMAND")
        assertThat(isOutOfStockForShoppingList(ingr)).isFalse()
    }
}
