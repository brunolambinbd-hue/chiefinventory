package com.chefinventory.app.ui.actvity.robot

import androidx.test.espresso.matcher.ViewMatchers.withText
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.RecipeListActivity] instrumented tests.
 */
class RecipeListActivityRobot : ScreenRobot() {

    fun verifyScreenVisible(): RecipeListActivityRobot {
        waitUntilDisplayed(R.id.et_search_recipe)
        checkDisplayed(R.id.rv_recipe_list)
        checkDisplayed(R.id.fab_add_recipe)
        return this
    }

    fun verifyRecipeDisplayed(title: String): RecipeListActivityRobot {
        waitUntilMatcher(withText(title))
        return this
    }

    fun verifyRecipeNotDisplayed(title: String): RecipeListActivityRobot {
        waitUntilDoesNotExist(withText(title))
        return this
    }

    fun searchRecipe(query: String): RecipeListActivityRobot {
        replaceInputText(R.id.et_search_recipe, query)
        return this
    }

    fun tapFirstRecipe(): RecipeListActivityRobot {
        tapRecyclerItemAt(R.id.rv_recipe_list, 0)
        return this
    }

    fun tapAddRecipeFab(): RecipeListActivityRobot {
        tap(R.id.fab_add_recipe)
        return this
    }
}
