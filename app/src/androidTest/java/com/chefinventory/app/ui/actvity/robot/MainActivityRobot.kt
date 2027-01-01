package com.chefinventory.app.ui.actvity.robot

import android.content.Context
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.MainActivity] instrumented tests.
 */
class MainActivityRobot(private val context: Context) : ScreenRobot() {

    fun verifyStockCount(expectedCount: Int): MainActivityRobot {
        waitUntilText(R.id.total_ingredients_text, context.getString(R.string.main_card_stock_count, expectedCount))
        return this
    }

    fun verifyShoppingCount(expectedCount: Int): MainActivityRobot {
        waitUntilText(R.id.total_shopping_items_text, context.getString(R.string.main_card_shopping_count, expectedCount))
        return this
    }

    fun verifyShoppingPreviewContains(substring: String): MainActivityRobot {
        waitUntilTextContains(R.id.shopping_preview_text, substring)
        return this
    }

    fun verifyDashboardCardsVisible(): MainActivityRobot {
        waitUntilDisplayed(R.id.card_ingredients)
        checkDisplayed(R.id.card_shopping_list)
        checkDisplayed(R.id.card_locations)
        checkDisplayed(R.id.card_recipes)
        return this
    }

    fun tapIngredientsCard(): MainActivityRobot {
        tap(R.id.card_ingredients)
        return this
    }
}
