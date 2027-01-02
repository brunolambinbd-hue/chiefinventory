package com.chefinventory.app.ui.actvity.robot

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.withText
import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.EditIngredientActivity]
 * instrumented tests.
 */
class EditIngredientActivityRobot : ScreenRobot() {

    fun verifyFormVisible(): EditIngredientActivityRobot {
        waitUntilDisplayed(R.id.et_name)
        checkDisplayed(R.id.et_quantity)
        checkDisplayed(R.id.btn_save)
        return this
    }

    fun verifyName(expectedName: String): EditIngredientActivityRobot {
        waitUntilText(R.id.et_name, expectedName)
        return this
    }

    fun fillIngredient(name: String, quantity: String, unit: String): EditIngredientActivityRobot {
        replaceInputText(R.id.et_name, name)
        replaceInputText(R.id.et_quantity, quantity)
        replaceInputText(R.id.et_unit, unit)
        return this
    }

    fun tapIncrement(): EditIngredientActivityRobot {
        scrollToAndTap(R.id.btnEditIncrement)
        return this
    }

    fun tapSave(): EditIngredientActivityRobot {
        tap(R.id.btn_save)
        return this
    }

    fun tapDeleteAndConfirm(): EditIngredientActivityRobot {
        tap(R.id.btn_delete)
        waitUntilMatcher(withText(R.string.dialog_delete_ingredient_title))
        onView(withText(R.string.supprimer)).perform(click())
        return this
    }
}
