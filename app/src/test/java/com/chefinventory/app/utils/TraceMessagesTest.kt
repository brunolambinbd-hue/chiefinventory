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

    @Test
    fun resourceDiagnosticMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.ResourceDiagnostic.SCREEN_OPENED).isNotEmpty()
        assertThat(TraceMessages.ResourceDiagnostic.REPORT_COPIED).isNotEmpty()
        assertThat(TraceMessages.ResourceDiagnostic.COPY_FAILED).isNotEmpty()
        assertThat(TraceMessages.ResourceDiagnostic.COPY_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.ResourceDiagnostic.diagnosticCompleted(true, 0, 12))
            .isEqualTo("Resource diagnostic completed (healthy=true, issues=0/12)")
    }

    @Test
    fun shoppingListMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.ShoppingList.SCREEN_OPENED).isNotEmpty()
        assertThat(TraceMessages.ShoppingList.CLEARING_CHECKED_ITEMS).isNotEmpty()
        assertThat(TraceMessages.ShoppingList.PHOTO_SKIPPED_EMPTY_URI).isNotEmpty()
        assertThat(TraceMessages.ShoppingList.stockItemToggled(1L, true))
            .isEqualTo("Stock shopping item toggled (ingredientId=1, isBought=true)")
        assertThat(TraceMessages.ShoppingList.recipeItemToggled(2L, false))
            .isEqualTo("Recipe shopping item toggled (itemId=2, isBought=false)")
        assertThat(TraceMessages.ShoppingList.openingIngredient(3L))
            .isEqualTo("Opening EditIngredientActivity from ShoppingListActivity (ingredientId=3)")
        assertThat(TraceMessages.ShoppingList.openingRecipe(4L))
            .isEqualTo("Opening EditRecipeActivity from ShoppingListActivity (recipeId=4)")
    }

    @Test
    fun editBarcodeProductMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.EditBarcodeProduct.SAVE_SUCCEEDED).isNotEmpty()
        assertThat(TraceMessages.EditBarcodeProduct.screenOpened(true))
            .isEqualTo("EditBarcodeProductActivity opened (hasBarcodeExtra=true)")
        assertThat(TraceMessages.EditBarcodeProduct.savingProduct(" 3596200056116 "))
            .isEqualTo("Saving barcode product (barcodeLength=13)")
        assertThat(TraceMessages.EditBarcodeProduct.saveRejected("Erreur"))
            .isEqualTo("Barcode product save rejected: Erreur")
    }

    @Test
    fun openFoodFactsCatalogMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.OpenFoodFactsCatalog.SCREEN_OPENED).isNotEmpty()
        assertThat(TraceMessages.OpenFoodFactsCatalog.openingProductDetail(12L, "tomates"))
            .isEqualTo("Opening OpenFoodFactsProductDetailActivity (taxonomyId=12, cleanName=tomates)")
        assertThat(TraceMessages.OpenFoodFactsCatalog.importingToPantry("tomates"))
            .isEqualTo("Importing taxonomy entry to pantry (cleanName=tomates)")
    }

    @Test
    fun matchRecipeInventoryMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.MatchRecipeInventory.SCREEN_OPENED).isNotEmpty()
        assertThat(TraceMessages.MatchRecipeInventory.openingRecipe(5L))
            .isEqualTo("Opening EditRecipeActivity from MatchRecipeInventoryActivity (recipeId=5)")
        assertThat(TraceMessages.MatchRecipeInventory.openingAddMissingDialog(5L, 3))
            .isEqualTo("Opening AddRecipeMissingToShoppingDialog (recipeId=5, missingCount=3)")
    }

    @Test
    fun setupInventoryMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.SetupInventory.XML_PICKER_LAUNCHED).isNotEmpty()
        assertThat(TraceMessages.SetupInventory.XML_PICKER_CANCELED).isNotEmpty()
        assertThat(TraceMessages.SetupInventory.XML_STREAM_NULL).isNotEmpty()
        assertThat(TraceMessages.SetupInventory.XML_OPEN_FAILED).isNotEmpty()
        assertThat(TraceMessages.SetupInventory.XML_OPEN_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.SetupInventory.SAVING_SELECTED_STOCK).isNotEmpty()
        assertThat(TraceMessages.SetupInventory.SAVE_SUCCEEDED).isNotEmpty()
        assertThat(TraceMessages.SetupInventory.screenOpened(null))
            .isEqualTo("SetupInventoryActivity opened (mode=INIT)")
        assertThat(TraceMessages.SetupInventory.screenOpened("UPDATE"))
            .isEqualTo("SetupInventoryActivity opened (mode=UPDATE)")
        assertThat(TraceMessages.SetupInventory.xmlImportStarted(null))
            .isEqualTo("Starting external XML stock import (scheme=unknown)")
        assertThat(TraceMessages.SetupInventory.xmlImportStarted("content"))
            .isEqualTo("Starting external XML stock import (scheme=content)")
        assertThat(TraceMessages.SetupInventory.xmlImportSucceeded(5, 2))
            .isEqualTo("External XML stock import succeeded (added=5, skipped=2)")
        assertThat(TraceMessages.SetupInventory.xmlImportFailed(42))
            .isEqualTo("External XML stock import failed (errorLength=42)")
        assertThat(TraceMessages.SetupInventory.openingEditIngredient("Beurre", 7L))
            .isEqualTo("Opening EditIngredientActivity from SetupInventory (name=Beurre, existingId=7)")
    }

    @Test
    fun recipeAuditMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.RecipeAudit.SCREEN_OPENED).isNotEmpty()
        assertThat(TraceMessages.RecipeAudit.REPORT_COPIED).isNotEmpty()
        assertThat(TraceMessages.RecipeAudit.COPY_SKIPPED_EMPTY).isNotEmpty()
        assertThat(TraceMessages.RecipeAudit.COPY_FAILED).isNotEmpty()
        assertThat(TraceMessages.RecipeAudit.COPY_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.RecipeAudit.auditCompleted(8, 10, 80))
            .isEqualTo("Recipe audit completed (valid=8/10, health=80%)")
        assertThat(TraceMessages.RecipeAudit.openingRecipe(15L))
            .isEqualTo("Opening EditRecipeActivity from RecipeAuditActivity (recipeId=15)")
    }

    @Test
    fun importWebRecipeMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.ImportWebRecipe.SCREEN_OPENED).isNotEmpty()
        assertThat(TraceMessages.ImportWebRecipe.EMPTY_URL_REJECTED).isNotEmpty()
        assertThat(TraceMessages.ImportWebRecipe.SHARE_INTENT_RECEIVED).isNotEmpty()
        assertThat(TraceMessages.ImportWebRecipe.FETCH_STARTED).isNotEmpty()
        assertThat(TraceMessages.ImportWebRecipe.FETCH_NO_TITLE).isNotEmpty()
        assertThat(TraceMessages.ImportWebRecipe.FETCH_FAILED).isNotEmpty()
        assertThat(TraceMessages.ImportWebRecipe.FETCH_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.ImportWebRecipe.SAVE_FAILED).isNotEmpty()
        assertThat(TraceMessages.ImportWebRecipe.SAVE_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.ImportWebRecipe.fetchSucceeded(5, 3))
            .isEqualTo("Web recipe extracted (ingredients=5, instructions=3)")
        assertThat(TraceMessages.ImportWebRecipe.recipeSaved(12L, 5))
            .isEqualTo("Web recipe saved (recipeId=12, ingredients=5)")
    }

    @Test
    fun locationManagementMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.LocationManagement.screenOpened("INGREDIENT"))
            .isEqualTo("LocationManagementActivity opened (type=INGREDIENT)")
        assertThat(TraceMessages.LocationManagement.invalidLocationTypeOrdinal(99))
            .isEqualTo("Invalid EXTRA_LOCATION_TYPE ordinal=99; falling back to INGREDIENT")
        assertThat(TraceMessages.LocationManagement.locationAdded(true))
            .isEqualTo("Inserting location (hasParent=true)")
        assertThat(TraceMessages.LocationManagement.locationRenamed(4L))
            .isEqualTo("Renaming location (locationId=4)")
        assertThat(TraceMessages.LocationManagement.locationParentChanged(4L, false))
            .isEqualTo("Updating location parent (locationId=4, hasNewParent=false)")
        assertThat(TraceMessages.LocationManagement.locationDeleted(4L))
            .isEqualTo("Deleting location (locationId=4)")
        assertThat(TraceMessages.LocationManagement.openingIngredientsForLocation(4L))
            .isEqualTo("Opening IngredientListActivity for locationId=4")
    }

    @Test
    fun ingredientListMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.IngredientList.screenOpened(null))
            .isEqualTo("IngredientListActivity opened (focusedLocationId=null)")
        assertThat(TraceMessages.IngredientList.screenOpened(5L))
            .isEqualTo("IngredientListActivity opened (focusedLocationId=5)")
        assertThat(TraceMessages.IngredientList.openingEditIngredient(9L))
            .isEqualTo("Opening EditIngredientActivity from IngredientListActivity (ingredientId=9)")
        assertThat(TraceMessages.IngredientList.openingAddIngredient(3L, "GARDEN"))
            .isEqualTo("Opening EditIngredientActivity to add ingredient (targetLocationId=3, stockPolicy=GARDEN)")
    }

    @Test
    fun openFoodFactsProductDetailMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.OpenFoodFactsProductDetail.LINK_PICKER_EMPTY_PANTRY).isNotEmpty()
        assertThat(TraceMessages.OpenFoodFactsProductDetail.screenOpened(true, 0L))
            .isEqualTo("OpenFoodFactsProductDetailActivity opened (hasBarcode=true, taxonomyId=0)")
        assertThat(TraceMessages.OpenFoodFactsProductDetail.productRendered("3596200056116"))
            .isEqualTo("Rendered OpenFoodFactsProduct detail (barcodeLength=13)")
        assertThat(TraceMessages.OpenFoodFactsProductDetail.taxonomyRendered(12L))
            .isEqualTo("Rendered OpenFoodFactsTaxonomy detail (taxonomyId=12)")
        assertThat(TraceMessages.OpenFoodFactsProductDetail.notFoundRendered(true))
            .isEqualTo("Rendered OpenFoodFacts not-found state (hasBarcode=true)")
        assertThat(TraceMessages.OpenFoodFactsProductDetail.openingFullscreenPhoto("12345678"))
            .isEqualTo("Opening FullScreenImageActivity from product detail (barcodeLength=8)")
        assertThat(TraceMessages.OpenFoodFactsProductDetail.openingPrefilledEdit(true, false))
            .isEqualTo("Opening prefilled EditIngredientActivity (hasProduct=true, hasTaxonomy=false)")
        assertThat(TraceMessages.OpenFoodFactsProductDetail.openingLinkPicker(5))
            .isEqualTo("Opening existing ingredient link picker (candidates=5)")
        assertThat(TraceMessages.OpenFoodFactsProductDetail.linkingToExistingIngredient(77L))
            .isEqualTo("Linking barcode/product to existing ingredientId=77")
    }

    @Test
    fun editRecipeMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.EditRecipe.SAVE_TITLE_BLANK).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.SAVE_FAILED).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.SAVE_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.IMAGE_SAVE_FAILED).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.IMAGE_SAVE_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.IMAGE_LOAD_FAILED).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.IMAGE_DECODE_FAILED).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.IMAGE_DECODE_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.IMAGE_URI_ACCESS_FAILED).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.IMAGE_URI_ACCESS_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.OCR_STARTED).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.OCR_COMPLETED).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.OCR_FAILED).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.OCR_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.WEB_BROWSER_UNAVAILABLE).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.OPENING_FULLSCREEN_PHOTO).isNotEmpty()
        assertThat(TraceMessages.EditRecipe.screenOpened(12L))
            .isEqualTo("EditRecipeActivity opened (recipeId=12)")
        assertThat(TraceMessages.EditRecipe.recipeSaved(true, 4))
            .isEqualTo("Recipe saved (isNew=true, ingredients=4)")
        assertThat(TraceMessages.EditRecipe.recipeDeleted(12L))
            .isEqualTo("Deleting recipe (recipeId=12)")
        assertThat(TraceMessages.EditRecipe.singleIngredientShoppingResult("ADDED"))
            .isEqualTo("Single ingredient shopping list action result=ADDED")
    }

    @Test
    fun editIngredientMessages_formatExpectedEnglishStrings() {
        assertThat(TraceMessages.EditIngredient.SAVE_NAME_BLANK).isNotEmpty()
        assertThat(TraceMessages.EditIngredient.BARCODE_SCANNER_LAUNCH_FAILED).isNotEmpty()
        assertThat(TraceMessages.EditIngredient.BARCODE_SCANNER_LAUNCH_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.EditIngredient.BARCODE_LEARN_FAILED).isNotEmpty()
        assertThat(TraceMessages.EditIngredient.BARCODE_LEARN_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.EditIngredient.OCR_DETECTED).isNotEmpty()
        assertThat(TraceMessages.EditIngredient.OCR_FAILED).isNotEmpty()
        assertThat(TraceMessages.EditIngredient.OCR_FALLBACK).isNotEmpty()
        assertThat(TraceMessages.EditIngredient.PHOTO_CLEARED).isNotEmpty()
        assertThat(TraceMessages.EditIngredient.OPENING_FULLSCREEN_PHOTO).isNotEmpty()
        assertThat(TraceMessages.EditIngredient.screenOpened(12L, true))
            .isEqualTo("EditIngredientActivity opened (ingredientId=12, hasBarcodeExtra=true)")
        assertThat(TraceMessages.EditIngredient.barcodeLookupResult(true, 13))
            .isEqualTo("Barcode lookup completed (found=true, barcodeLength=13)")
        assertThat(TraceMessages.EditIngredient.ingredientSaved(true, "PERMANENT", false))
            .isEqualTo("Ingredient saved (isNew=true, stockPolicy=PERMANENT, learnedBarcode=false)")
        assertThat(TraceMessages.EditIngredient.ingredientDeleted(12L))
            .isEqualTo("Deleting ingredient (ingredientId=12)")
    }
}
