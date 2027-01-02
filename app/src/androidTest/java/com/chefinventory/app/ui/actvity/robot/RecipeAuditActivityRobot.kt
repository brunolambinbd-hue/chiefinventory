package com.chefinventory.app.ui.actvity.robot

import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.RecipeAuditActivity]
 * instrumented tests.
 */
class RecipeAuditActivityRobot : ScreenRobot() {

    fun verifyScreenVisible(): RecipeAuditActivityRobot {
        waitUntilDisplayed(R.id.btnCopyAuditReport)
        checkDisplayed(R.id.tvAuditTitle)
        checkDisplayed(R.id.tvValidRecipesCount)
        return this
    }

    fun verifyHealthContains(substring: String): RecipeAuditActivityRobot {
        waitUntilTextContains(R.id.tvValidRecipesCount, substring)
        return this
    }

    fun verifyMissingIngredientsContains(recipeTitle: String): RecipeAuditActivityRobot {
        waitUntilTextContains(R.id.tvMissingIngredientsList, recipeTitle)
        return this
    }

    fun verifyMissingInstructionsContains(recipeTitle: String): RecipeAuditActivityRobot {
        waitUntilTextContains(R.id.tvMissingInstructionsList, recipeTitle)
        return this
    }

    fun tapCopyReport(): RecipeAuditActivityRobot {
        tap(R.id.btnCopyAuditReport)
        return this
    }
}
