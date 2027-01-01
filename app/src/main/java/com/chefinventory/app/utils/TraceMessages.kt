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
}
