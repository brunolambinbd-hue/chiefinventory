package com.chefinventory.app.utils

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Tests unitaires de [TraceMessages] garantissant le formatage cohérent en anglais
 * des messages techniques de traçabilité.
 */
class TraceMessagesTest {

    @Test
    fun mainMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.Main.startupResourceCheckOk(12))
            .isEqualTo("Startup resource check OK (12 checks)")
        assertThat(TraceMessages.Main.startupResourceCheckFailed(2, 12, "a, b"))
            .isEqualTo("Startup resource check failed (2/12): a, b")
        assertThat(TraceMessages.Main.STARTUP_RESOURCE_CHECK_FAILED_UNEXPECTEDLY)
            .isEqualTo("Startup resource check failed unexpectedly")
        assertThat(TraceMessages.Main.OPENING_RESOURCE_DIAGNOSTIC).isNotEmpty()
        assertThat(TraceMessages.Main.CONTINUED_DEGRADED_MODE).isNotEmpty()
    }

    @Test
    fun barcodeScannerMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.BarcodeScanner.scannerOpened(null))
            .isEqualTo("Scanner opened (mode=RESULT)")
        assertThat(TraceMessages.BarcodeScanner.scannerOpened("ENTRY"))
            .isEqualTo("Scanner opened (mode=ENTRY)")
        assertThat(TraceMessages.BarcodeScanner.torchToggled(true))
            .isEqualTo("Torch toggled: enabled=true")
        assertThat(TraceMessages.BarcodeScanner.barcodeDelivered("3596200056116", null))
            .isEqualTo("Barcode delivered: 3596200056116 (mode=RESULT)")
        assertThat(TraceMessages.BarcodeScanner.barcodeDelivered("3596200056116", "EXIT"))
            .isEqualTo("Barcode delivered: 3596200056116 (mode=EXIT)")
        assertThat(TraceMessages.BarcodeScanner.invalidHomeScanMode("BAD"))
            .isEqualTo("Invalid homeScanMode extra: BAD")
    }

    @Test
    fun resourceHealthMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.ResourceHealth.arrayIncomplete("verbs", 2, 5))
            .isEqualTo("Resource R.array.verbs incomplete (2/5 items)")
        assertThat(TraceMessages.ResourceHealth.arrayInaccessible("verbs"))
            .isEqualTo("Resource R.array.verbs inaccessible")
        assertThat(TraceMessages.ResourceHealth.stringBlank("hdr"))
            .isEqualTo("Resource R.string.hdr is blank")
        assertThat(TraceMessages.ResourceHealth.stringInaccessible("hdr"))
            .isEqualTo("Resource R.string.hdr inaccessible")
        assertThat(TraceMessages.ResourceHealth.commonIngredientsSummary(42, true))
            .isEqualTo("Resource diagnostic: common_ingredients_no_qty size=42, contains 'du thym et du romarin frais'=true")
        assertThat(TraceMessages.ResourceHealth.checkOk(12))
            .isEqualTo("Resource health check OK (12 checks)")
        assertThat(TraceMessages.ResourceHealth.checkIssuesDetected(3, 12))
            .isEqualTo("Resource health check detected 3 issue(s) out of 12 checks")
    }

    @Test
    fun crashMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.Crash.screenOpened(256))
            .isEqualTo("CrashActivity opened (detailsLength=256)")
        assertThat(TraceMessages.Crash.MISSING_CRASH_INFO).isNotEmpty()
        assertThat(TraceMessages.Crash.REPORT_COPIED).isNotEmpty()
        assertThat(TraceMessages.Crash.COPY_FAILED).isNotEmpty()
        assertThat(TraceMessages.Crash.COPY_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.Crash.RESTART_REQUESTED).isNotEmpty()
    }

    @Test
    fun fullScreenImageMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.FullScreenImage.MISSING_IMAGE_URI).isNotEmpty()
        assertThat(TraceMessages.FullScreenImage.screenOpened(hasTitle = true, visibleFieldsCount = 5))
            .isEqualTo("FullScreenImageActivity opened (hasTitle=true, visibleFields=5)")
        assertThat(TraceMessages.FullScreenImage.overlayToggled(visible = false))
            .isEqualTo("FullScreenImageActivity overlay toggled (visible=false)")
    }

    @Test
    fun recipeListMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.RecipeList.CREATING_NEW_RECIPE).isNotEmpty()
        assertThat(TraceMessages.RecipeList.screenOpened(42L, true))
            .isEqualTo("RecipeListActivity opened (categoryId=42, hasCategoryName=true)")
        assertThat(TraceMessages.RecipeList.categoryNameMissing(42L))
            .contains("Category ID 42")
        assertThat(TraceMessages.RecipeList.openingRecipe(7L))
            .isEqualTo("Opening EditRecipeActivity for recipeId=7")
    }

    @Test
    fun recipeCategoryListMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.RecipeCategoryList.SCREEN_OPENED).isNotEmpty()
        assertThat(TraceMessages.RecipeCategoryList.OPENING_CATEGORY_MANAGEMENT).isNotEmpty()
        assertThat(TraceMessages.RecipeCategoryList.openingCategory(42L, "Desserts"))
            .isEqualTo("Opening RecipeListActivity for categoryId=42 (Desserts)")
    }

    @Test
    fun backupMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.Backup.SCREEN_OPENED).isNotEmpty()
        assertThat(TraceMessages.Backup.BACKUP_PICKER_LAUNCHED).isNotEmpty()
        assertThat(TraceMessages.Backup.BACKUP_PICKER_CANCELED).isNotEmpty()
        assertThat(TraceMessages.Backup.BACKUP_STARTED).isNotEmpty()
        assertThat(TraceMessages.Backup.BACKUP_SUCCEEDED).isNotEmpty()
        assertThat(TraceMessages.Backup.RESTORE_PICKER_LAUNCHED).isNotEmpty()
        assertThat(TraceMessages.Backup.RESTORE_PICKER_CANCELED).isNotEmpty()
        assertThat(TraceMessages.Backup.RESTORE_STARTED).isNotEmpty()
        assertThat(TraceMessages.Backup.RESTORE_RESTART_DIALOG_SHOWN).isNotEmpty()
        assertThat(TraceMessages.Backup.RESTORE_RESTART_CONFIRMED).isNotEmpty()
        assertThat(TraceMessages.Backup.OPENING_RESOURCE_DIAGNOSTIC).isNotEmpty()
        assertThat(TraceMessages.Backup.TEST_CRASH_TRIGGERED).isNotEmpty()
        assertThat(TraceMessages.Backup.errorDialogShown(64))
            .isEqualTo("Backup/restore error dialog shown (messageLength=64)")
    }

    @Test
    fun importRecipePacksMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.ImportRecipePacks.SCREEN_OPENED).isNotEmpty()
        assertThat(TraceMessages.ImportRecipePacks.IMPORT_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.ImportRecipePacks.importStarted("seeds/be.json"))
            .isEqualTo("Importing recipe pack from seeds/be.json")
        assertThat(TraceMessages.ImportRecipePacks.importCompleted("seeds/be.json", 18, 0))
            .isEqualTo("Recipe pack import completed for seeds/be.json (inserted=18, updated=0)")
        assertThat(TraceMessages.ImportRecipePacks.importFailed("seeds/be.json"))
            .isEqualTo("Recipe pack import failed for seeds/be.json")
    }

    @Test
    fun searchRecipeMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.SearchRecipe.SCREEN_OPENED).isNotEmpty()
        assertThat(TraceMessages.SearchRecipe.openingRecipe(9L))
            .isEqualTo("Opening EditRecipeActivity from SearchRecipeActivity for recipeId=9")
    }
}
