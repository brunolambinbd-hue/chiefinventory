package com.chefinventory.app.ui.actvity.robot

import androidx.test.espresso.matcher.ViewMatchers.withText
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.SearchRecipeActivity] instrumented tests.
 */
class SearchRecipeActivityRobot : ScreenRobot() {

    fun verifyScreenVisible(): SearchRecipeActivityRobot {
        waitUntilDisplayed(R.id.et_search_stock)
        return this
    }

    fun search(query: String): SearchRecipeActivityRobot {
        replaceInputText(R.id.et_search_stock, query)
        return this
    }

    fun verifyResultDisplayed(recipeTitle: String): SearchRecipeActivityRobot {
        waitUntilMatcher(withText(recipeTitle))
        return this
    }

    fun verifyResultNotDisplayed(recipeTitle: String): SearchRecipeActivityRobot {
        waitUntilDoesNotExist(withText(recipeTitle))
        return this
    }

    fun verifyNoResultsVisible(): SearchRecipeActivityRobot {
        waitUntilDisplayed(R.id.tv_no_results)
        return this
    }

    fun tapFirstResult(): SearchRecipeActivityRobot {
        tapRecyclerItemAt(R.id.rv_search_results, 0)
        return this
    }
}
