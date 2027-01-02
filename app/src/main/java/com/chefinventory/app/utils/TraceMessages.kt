package com.chefinventory.app.utils

/**
 * Centralized English technical trace messages for [com.parabd.lib.traceability.utils.LogManager]
 * breadcrumbs and Logcat diagnostics.
 *
 * Kept intentionally in English and independent of Android `Resources` so crash flight logs
 * remain consistent for maintainers across user locales and resilient to resource corruption.
 */
object TraceMessages {

    object Main {
        const val STARTUP_RESOURCE_CHECK_FAILED_UNEXPECTEDLY: String =
            "Startup resource check failed unexpectedly"
        const val OPENING_RESOURCE_DIAGNOSTIC: String =
            "Opening ResourceDiagnosticActivity from startup alert"
        const val CONTINUED_DEGRADED_MODE: String =
            "User continued in degraded mode despite resource issues"

        fun startupResourceCheckOk(checkedCount: Int): String =
            "Startup resource check OK ($checkedCount checks)"

        fun startupResourceCheckFailed(
            issueCount: Int,
            checkedCount: Int,
            failedResources: String
        ): String =
            "Startup resource check failed ($issueCount/$checkedCount): $failedResources"
    }

    object BarcodeScanner {
        const val CAMERA_PERMISSION_GRANTED: String = "Camera permission granted"
        const val CAMERA_PERMISSION_DENIED: String = "Camera permission denied by user"
        const val SCANNER_CLOSED_BY_USER: String = "Scanner closed by user"
        const val TORCH_TOGGLE_WITHOUT_CONTROLLER: String =
            "Torch toggle requested while cameraController is null"
        const val CAMERAX_ANALYZER_STARTED: String = "CameraX barcode analyzer started"
        const val CAMERAX_INIT_FAILED: String = "CameraX initialization failed"
        const val CAMERAX_INIT_FALLBACK: String = "CameraX init error"
        const val MLKIT_ANALYSIS_ERROR: String = "ML Kit barcode analysis error"
        const val MLKIT_ANALYSIS_FALLBACK: String = "ML Kit analysis error"
        const val MANUAL_ENTRY_DIALOG_OPENED: String = "Manual barcode entry dialog opened"
        const val MANUAL_ENTRY_BLANK_REJECTED: String = "Manual barcode entry rejected: blank input"
        const val CONFIRMED_BARCODE_EMPTY_IGNORED: String =
            "Confirmed barcode ignored: empty after normalization"

        fun scannerOpened(mode: String?): String =
            "Scanner opened (mode=${mode ?: "RESULT"})"

        fun torchToggled(enabled: Boolean): String =
            "Torch toggled: enabled=$enabled"

        fun barcodeDelivered(barcode: String, mode: String?): String =
            "Barcode delivered: $barcode (mode=${mode ?: "RESULT"})"

        fun invalidHomeScanMode(mode: String): String =
            "Invalid homeScanMode extra: $mode"
    }

    object ResourceHealth {
        const val NOT_FOUND_FALLBACK: String = "NotFound"

        fun arrayIncomplete(name: String, actualSize: Int, minExpected: Int): String =
            "Resource R.array.$name incomplete ($actualSize/$minExpected items)"

        fun arrayInaccessible(name: String): String =
            "Resource R.array.$name inaccessible"

        fun stringBlank(name: String): String =
            "Resource R.string.$name is blank"

        fun stringInaccessible(name: String): String =
            "Resource R.string.$name inaccessible"

        fun commonIngredientsSummary(size: Int, containsThymRomarin: Boolean): String =
            "Resource diagnostic: common_ingredients_no_qty size=$size, contains 'du thym et du romarin frais'=$containsThymRomarin"

        fun checkOk(checkedCount: Int): String =
            "Resource health check OK ($checkedCount checks)"

        fun checkIssuesDetected(issueCount: Int, checkedCount: Int): String =
            "Resource health check detected $issueCount issue(s) out of $checkedCount checks"
    }

    object Crash {
        const val MISSING_CRASH_INFO: String = "CrashActivity opened without EXTRA_CRASH_INFO"
        const val REPORT_COPIED: String = "Crash report copied to clipboard"
        const val COPY_FAILED: String = "Failed to copy crash report to clipboard"
        const val COPY_FALLBACK: String = "Clipboard copy error"
        const val RESTART_REQUESTED: String = "Restarting MainActivity from CrashActivity"

        fun screenOpened(detailsLength: Int): String =
            "CrashActivity opened (detailsLength=$detailsLength)"
    }

    object FullScreenImage {
        const val MISSING_IMAGE_URI: String = "FullScreenImageActivity opened without EXTRA_IMAGE_URI"

        fun screenOpened(hasTitle: Boolean, visibleFieldsCount: Int): String =
            "FullScreenImageActivity opened (hasTitle=$hasTitle, visibleFields=$visibleFieldsCount)"

        fun overlayToggled(visible: Boolean): String =
            "FullScreenImageActivity overlay toggled (visible=$visible)"
    }

    object RecipeList {
        const val CREATING_NEW_RECIPE: String = "Opening EditRecipeActivity to create a new recipe"

        fun screenOpened(categoryId: Long, hasCategoryName: Boolean): String =
            "RecipeListActivity opened (categoryId=$categoryId, hasCategoryName=$hasCategoryName)"

        fun categoryNameMissing(categoryId: Long): String =
            "Category ID $categoryId provided without EXTRA_CATEGORY_NAME; falling back to all recipes"

        fun openingRecipe(recipeId: Long): String =
            "Opening EditRecipeActivity for recipeId=$recipeId"
    }

    object RecipeCategoryList {
        const val SCREEN_OPENED: String = "RecipeCategoryListActivity opened"
        const val OPENING_CATEGORY_MANAGEMENT: String =
            "Opening LocationManagementActivity for recipe categories"

        fun openingCategory(categoryId: Long, categoryName: String): String =
            "Opening RecipeListActivity for categoryId=$categoryId ($categoryName)"
    }

    object Backup {
        const val SCREEN_OPENED: String = "BackupActivity opened"
        const val BACKUP_PICKER_LAUNCHED: String = "SAF CreateDocument picker launched for database backup"
        const val BACKUP_PICKER_CANCELED: String = "Database backup picker canceled by user"
        const val BACKUP_STARTED: String = "Database backup started"
        const val BACKUP_SUCCEEDED: String = "Database backup completed successfully"
        const val RESTORE_PICKER_LAUNCHED: String = "SAF OpenDocument picker launched for database restore"
        const val RESTORE_PICKER_CANCELED: String = "Database restore picker canceled by user"
        const val RESTORE_STARTED: String = "Database restore started"
        const val RESTORE_RESTART_DIALOG_SHOWN: String = "Post-restore restart dialog displayed"
        const val RESTORE_RESTART_CONFIRMED: String = "Restarting application after database restore"
        const val OPENING_RESOURCE_DIAGNOSTIC: String = "Opening ResourceDiagnosticActivity from BackupActivity"
        const val TEST_CRASH_TRIGGERED: String = "Test crash triggered manually from BackupActivity"

        fun errorDialogShown(messageLength: Int): String =
            "Backup/restore error dialog shown (messageLength=$messageLength)"
    }

    object ImportRecipePacks {
        const val SCREEN_OPENED: String = "ImportRecipePacksActivity opened"
        const val IMPORT_FALLBACK: String = "Recipe pack import error"

        fun importStarted(assetPath: String): String =
            "Importing recipe pack from $assetPath"

        fun importCompleted(assetPath: String, inserted: Int, updated: Int): String =
            "Recipe pack import completed for $assetPath (inserted=$inserted, updated=$updated)"

        fun importFailed(assetPath: String): String =
            "Recipe pack import failed for $assetPath"
    }

    object SearchRecipe {
        const val SCREEN_OPENED: String = "SearchRecipeActivity opened"

        fun openingRecipe(recipeId: Long): String =
            "Opening EditRecipeActivity from SearchRecipeActivity for recipeId=$recipeId"
    }

    object ResourceDiagnostic {
        const val SCREEN_OPENED: String = "ResourceDiagnosticActivity opened"
        const val REPORT_COPIED: String = "Resource diagnostic report copied to clipboard"
        const val COPY_FAILED: String = "Failed to copy diagnostic report to clipboard"
        const val COPY_FALLBACK: String = "Clipboard copy error"

        fun diagnosticCompleted(isHealthy: Boolean, issueCount: Int, checkedCount: Int): String =
            "Resource diagnostic completed (healthy=$isHealthy, issues=$issueCount/$checkedCount)"
    }

    object ShoppingList {
        const val SCREEN_OPENED: String = "ShoppingListActivity opened"
        const val CLEARING_CHECKED_ITEMS: String = "Clearing checked shopping list items"
        const val PHOTO_SKIPPED_EMPTY_URI: String =
            "Skipped opening fullscreen photo: ingredient imageUri is empty"

        fun stockItemToggled(ingredientId: Long, isBought: Boolean): String =
            "Stock shopping item toggled (ingredientId=$ingredientId, isBought=$isBought)"

        fun recipeItemToggled(itemId: Long, isBought: Boolean): String =
            "Recipe shopping item toggled (itemId=$itemId, isBought=$isBought)"

        fun openingIngredient(ingredientId: Long): String =
            "Opening EditIngredientActivity from ShoppingListActivity (ingredientId=$ingredientId)"

        fun openingRecipe(recipeId: Long): String =
            "Opening EditRecipeActivity from ShoppingListActivity (recipeId=$recipeId)"
    }

    object EditBarcodeProduct {
        const val SAVE_SUCCEEDED: String = "Barcode product saved successfully"

        fun screenOpened(hasBarcodeExtra: Boolean): String =
            "EditBarcodeProductActivity opened (hasBarcodeExtra=$hasBarcodeExtra)"

        fun savingProduct(barcode: String): String =
            "Saving barcode product (barcodeLength=${barcode.trim().length})"

        fun saveRejected(status: String): String =
            "Barcode product save rejected: $status"
    }

    object OpenFoodFactsCatalog {
        const val SCREEN_OPENED: String = "OpenFoodFactsCatalogActivity opened"

        fun openingProductDetail(taxonomyId: Long, cleanName: String): String =
            "Opening OpenFoodFactsProductDetailActivity (taxonomyId=$taxonomyId, cleanName=$cleanName)"

        fun importingToPantry(cleanName: String): String =
            "Importing taxonomy entry to pantry (cleanName=$cleanName)"
    }

    object MatchRecipeInventory {
        const val SCREEN_OPENED: String = "MatchRecipeInventoryActivity opened"

        fun openingRecipe(recipeId: Long): String =
            "Opening EditRecipeActivity from MatchRecipeInventoryActivity (recipeId=$recipeId)"

        fun openingAddMissingDialog(recipeId: Long, missingCount: Int): String =
            "Opening AddRecipeMissingToShoppingDialog (recipeId=$recipeId, missingCount=$missingCount)"
    }

    object SetupInventory {
        const val XML_PICKER_LAUNCHED: String = "SAF OpenDocument picker launched for XML stock import"
        const val XML_PICKER_CANCELED: String = "XML stock import picker canceled by user"
        const val XML_STREAM_NULL: String = "Unable to open XML input stream (stream was null)"
        const val XML_OPEN_FAILED: String = "Failed to open selected XML document"
        const val XML_OPEN_FALLBACK: String = "XML document open error"
        const val SAVING_SELECTED_STOCK: String = "Saving selected catalog ingredients to stock"
        const val SAVE_SUCCEEDED: String = "Selected catalog ingredients saved successfully"

        fun screenOpened(mode: String?): String =
            "SetupInventoryActivity opened (mode=${mode ?: "INIT"})"

        fun xmlImportStarted(uriScheme: String?): String =
            "Starting external XML stock import (scheme=${uriScheme ?: "unknown"})"

        fun xmlImportSucceeded(addedCount: Int, skippedCount: Int): String =
            "External XML stock import succeeded (added=$addedCount, skipped=$skippedCount)"

        fun xmlImportFailed(errorLength: Int): String =
            "External XML stock import failed (errorLength=$errorLength)"

        fun openingEditIngredient(name: String, existingId: Long?): String =
            "Opening EditIngredientActivity from SetupInventory (name=$name, existingId=$existingId)"
    }

    object RecipeAudit {
        const val SCREEN_OPENED: String = "RecipeAuditActivity opened"
        const val REPORT_COPIED: String = "Recipe audit report copied to clipboard"
        const val COPY_SKIPPED_EMPTY: String = "Audit report copy skipped: report not ready"
        const val COPY_FAILED: String = "Failed to copy recipe audit report to clipboard"
        const val COPY_FALLBACK: String = "Clipboard copy error"

        fun auditCompleted(validCount: Int, totalCount: Int, percentage: Int): String =
            "Recipe audit completed (valid=$validCount/$totalCount, health=$percentage%)"

        fun openingRecipe(recipeId: Long): String =
            "Opening EditRecipeActivity from RecipeAuditActivity (recipeId=$recipeId)"
    }

    object ImportWebRecipe {
        const val SCREEN_OPENED: String = "ImportWebRecipeActivity opened"
        const val EMPTY_URL_REJECTED: String = "Web recipe import rejected: empty URL"
        const val SHARE_INTENT_RECEIVED: String = "Received ACTION_SEND text share intent for web recipe"
        const val FETCH_STARTED: String = "Starting web recipe extraction"
        const val FETCH_NO_TITLE: String = "Web recipe extraction returned blank title"
        const val FETCH_FAILED: String = "Web recipe extraction failed"
        const val FETCH_FALLBACK: String = "Web recipe extraction error"
        const val SAVE_FAILED: String = "Failed to save imported web recipe"
        const val SAVE_FALLBACK: String = "Web recipe save error"

        fun fetchSucceeded(ingredientCount: Int, instructionCount: Int): String =
            "Web recipe extracted (ingredients=$ingredientCount, instructions=$instructionCount)"

        fun recipeSaved(recipeId: Long, ingredientCount: Int): String =
            "Web recipe saved (recipeId=$recipeId, ingredients=$ingredientCount)"
    }

    object LocationManagement {
        fun screenOpened(typeName: String): String =
            "LocationManagementActivity opened (type=$typeName)"

        fun invalidLocationTypeOrdinal(ordinal: Int): String =
            "Invalid EXTRA_LOCATION_TYPE ordinal=$ordinal; falling back to INGREDIENT"

        fun locationAdded(hasParent: Boolean): String =
            "Inserting location (hasParent=$hasParent)"

        fun locationRenamed(locationId: Long): String =
            "Renaming location (locationId=$locationId)"

        fun locationParentChanged(locationId: Long, hasNewParent: Boolean): String =
            "Updating location parent (locationId=$locationId, hasNewParent=$hasNewParent)"

        fun locationDeleted(locationId: Long): String =
            "Deleting location (locationId=$locationId)"

        fun openingIngredientsForLocation(locationId: Long): String =
            "Opening IngredientListActivity for locationId=$locationId"
    }

    object IngredientList {
        fun screenOpened(focusedLocationId: Long?): String =
            "IngredientListActivity opened (focusedLocationId=$focusedLocationId)"

        fun openingEditIngredient(ingredientId: Long): String =
            "Opening EditIngredientActivity from IngredientListActivity (ingredientId=$ingredientId)"

        fun openingAddIngredient(targetLocationId: Long?, stockPolicy: String?): String =
            "Opening EditIngredientActivity to add ingredient (targetLocationId=$targetLocationId, stockPolicy=$stockPolicy)"
    }

    object OpenFoodFactsProductDetail {
        const val LINK_PICKER_EMPTY_PANTRY: String =
            "Existing ingredient picker skipped: pantry is empty"

        fun screenOpened(hasBarcode: Boolean, taxonomyId: Long): String =
            "OpenFoodFactsProductDetailActivity opened (hasBarcode=$hasBarcode, taxonomyId=$taxonomyId)"

        fun productRendered(barcode: String): String =
            "Rendered OpenFoodFactsProduct detail (barcodeLength=${barcode.length})"

        fun taxonomyRendered(taxonomyId: Long): String =
            "Rendered OpenFoodFactsTaxonomy detail (taxonomyId=$taxonomyId)"

        fun notFoundRendered(hasBarcode: Boolean): String =
            "Rendered OpenFoodFacts not-found state (hasBarcode=$hasBarcode)"

        fun openingFullscreenPhoto(barcode: String): String =
            "Opening FullScreenImageActivity from product detail (barcodeLength=${barcode.length})"

        fun openingPrefilledEdit(hasProduct: Boolean, hasTaxonomy: Boolean): String =
            "Opening prefilled EditIngredientActivity (hasProduct=$hasProduct, hasTaxonomy=$hasTaxonomy)"

        fun openingLinkPicker(candidateCount: Int): String =
            "Opening existing ingredient link picker (candidates=$candidateCount)"

        fun linkingToExistingIngredient(ingredientId: Long): String =
            "Linking barcode/product to existing ingredientId=$ingredientId"
    }

    object EditRecipe {
        const val SAVE_TITLE_BLANK: String = "Recipe save rejected: blank title"
        const val SAVE_FAILED: String = "Error saving recipe"
        const val SAVE_FALLBACK: String = "Recipe save error"
        const val IMAGE_SAVE_FAILED: String = "Failed to save recipe image to internal storage"
        const val IMAGE_SAVE_FALLBACK: String = "Recipe image save error"
        const val IMAGE_LOAD_FAILED: String = "Failed to load recipe image"
        const val IMAGE_DECODE_FAILED: String = "Failed to decode recipe bitmap from URI"
        const val IMAGE_DECODE_FALLBACK: String = "Recipe bitmap decode error"
        const val IMAGE_URI_ACCESS_FAILED: String = "Failed to access recipe image URI"
        const val IMAGE_URI_ACCESS_FALLBACK: String = "Recipe image URI error"
        const val OCR_STARTED: String = "Starting recipe OCR scan"
        const val OCR_COMPLETED: String = "Recipe OCR scan completed and injected into UI"
        const val OCR_FAILED: String = "Recipe OCR scan failed"
        const val OCR_FALLBACK: String = "Recipe OCR error"
        const val WEB_BROWSER_UNAVAILABLE: String = "No web browser available to open recipe source URL"
        const val OPENING_FULLSCREEN_PHOTO: String = "Opening FullScreenImageActivity from EditRecipeActivity"

        fun screenOpened(recipeId: Long): String =
            "EditRecipeActivity opened (recipeId=$recipeId)"

        fun recipeSaved(isNew: Boolean, ingredientCount: Int): String =
            "Recipe saved (isNew=$isNew, ingredients=$ingredientCount)"

        fun recipeDeleted(recipeId: Long): String =
            "Deleting recipe (recipeId=$recipeId)"

        fun singleIngredientShoppingResult(status: String): String =
            "Single ingredient shopping list action result=$status"
    }

    object EditIngredient {
        const val SAVE_NAME_BLANK: String = "Ingredient save rejected: blank name"
        const val BARCODE_SCANNER_LAUNCH_FAILED: String = "Failed to launch BarcodeScannerActivity"
        const val BARCODE_SCANNER_LAUNCH_FALLBACK: String = "Barcode scanner launch error"
        const val BARCODE_LEARN_FAILED: String = "Failed to save local barcode product"
        const val BARCODE_LEARN_FALLBACK: String = "Local barcode learning error"
        const val OCR_DETECTED: String = "Ingredient line detected from photo OCR"
        const val OCR_FAILED: String = "Ingredient photo OCR failed"
        const val OCR_FALLBACK: String = "Ingredient OCR error"
        const val PHOTO_CLEARED: String = "Ingredient photo cleared by user"
        const val OPENING_FULLSCREEN_PHOTO: String = "Opening FullScreenImageActivity from EditIngredientActivity"

        fun screenOpened(ingredientId: Long, hasBarcodeExtra: Boolean): String =
            "EditIngredientActivity opened (ingredientId=$ingredientId, hasBarcodeExtra=$hasBarcodeExtra)"

        fun barcodeLookupResult(found: Boolean, barcodeLength: Int): String =
            "Barcode lookup completed (found=$found, barcodeLength=$barcodeLength)"

        fun ingredientSaved(isNew: Boolean, stockPolicy: String, learnedBarcode: Boolean): String =
            "Ingredient saved (isNew=$isNew, stockPolicy=$stockPolicy, learnedBarcode=$learnedBarcode)"

        fun ingredientDeleted(ingredientId: Long): String =
            "Deleting ingredient (ingredientId=$ingredientId)"
    }
}
