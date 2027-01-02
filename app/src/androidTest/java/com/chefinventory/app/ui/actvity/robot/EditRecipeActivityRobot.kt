package com.chefinventory.app.ui.actvity.robot

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.EditRecipeActivity]
 * instrumented tests.
 */
class EditRecipeActivityRobot : ScreenRobot() {

    fun verifyFormVisible(): EditRecipeActivityRobot {
        waitUntilDisplayed(R.id.et_title)
        checkDisplayed(R.id.et_ingredients)
        return this
    }

    fun verifyTitle(expectedTitle: String): EditRecipeActivityRobot {
        waitUntilText(R.id.et_title, expectedTitle)
        return this
    }

    fun fillBasicRecipe(title: String, ingredients: String, instructions: String): EditRecipeActivityRobot {
        replaceInputText(R.id.et_title, title)
        replaceInputText(R.id.et_ingredients, ingredients)
        replaceInputText(R.id.et_instructions, instructions)
        return this
    }

    fun tapSave(): EditRecipeActivityRobot {
        tap(R.id.btn_save)
        return this
    }

    fun tapDeleteAndConfirm(): EditRecipeActivityRobot {
        tap(R.id.btn_delete)
        waitUntilMatcher(withText(R.string.dialog_delete_recipe_title))
        onView(withText(R.string.supprimer)).perform(click())
        return this
    }
}
