package com.chefinventory.app.ui.actvity.robot

import androidx.test.espresso.matcher.ViewMatchers.withText
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.RecipeCategoryListActivity] instrumented tests.
 */
class RecipeCategoryListActivityRobot : ScreenRobot() {

    fun verifyEmptyStateVisible(): RecipeCategoryListActivityRobot {
        waitUntilDisplayed(R.id.tv_empty_categories)
        checkDisplayed(R.id.fab_manage_categories)
        return this
    }

    fun verifyCategoryDisplayed(name: String): RecipeCategoryListActivityRobot {
        waitUntilDisplayed(R.id.rv_recipe_categories)
        waitUntilMatcher(withText(name))
        return this
    }

    fun tapFirstCategory(): RecipeCategoryListActivityRobot {
        tapRecyclerItemAt(R.id.rv_recipe_categories, 0)
        return this
    }

    fun tapManageFab(): RecipeCategoryListActivityRobot {
        tap(R.id.fab_manage_categories)
        return this
    }
}
