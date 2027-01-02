package com.chefinventory.app.ui.actvity.robot

import com.chefinventory.app.R
import com.chefinventory.app.testing.ScreenRobot

/**
 * Robot Pattern helper for [com.chefinventory.app.ui.actvity.ImportWebRecipeActivity]
 * instrumented tests.
 */
class ImportWebRecipeActivityRobot : ScreenRobot() {

    fun verifyScreenVisible(): ImportWebRecipeActivityRobot {
        waitUntilDisplayed(R.id.etRecipeUrl)
        checkDisplayed(R.id.btnImportUrl)
        return this
    }

    fun enterUrlAndImport(url: String): ImportWebRecipeActivityRobot {
        replaceInputText(R.id.etRecipeUrl, url)
        tap(R.id.btnImportUrl)
        return this
    }

    fun verifyPreviewTitle(expectedTitle: String): ImportWebRecipeActivityRobot {
        waitUntilText(R.id.tvPreviewTitle, expectedTitle)
        return this
    }

    fun tapSaveRecipe(): ImportWebRecipeActivityRobot {
        scrollToAndTap(R.id.btnSaveRecipe)
        return this
    }
}
