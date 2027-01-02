package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.MenuItem
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.chefinventory.app.BuildConfig
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.databinding.ActivityBackupBinding
import com.chefinventory.app.ui.viewmodel.BackupViewModel
import com.chefinventory.app.ui.viewmodel.ViewModelFactory
import com.chefinventory.app.utils.TraceMessages
import com.parabd.lib.traceability.utils.LogManager
import com.parabd.lib.traceability.utils.uException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * An activity for managing database backup and restore operations.
 */
class BackupActivity : AppCompatActivity() {

    private lateinit var binding: ActivityBackupBinding

    private val viewModel: BackupViewModel by viewModels {
        val app = application as ChefInventoryApplication
        @Suppress("VisibleForTests")
        ViewModelFactory(app, app.locationRepository, app.ingredientRepository)
    }

    // Launcher for the backup file creation intent.
    private val createDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument(SQLITE_MIME_TYPE)) { uri: Uri? ->
            onCreateDocumentResult(uri)
        }

    // Launcher for the restore file selection intent.
    private val openDocumentLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            onOpenDocumentResult(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityBackupBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.apply {
            setDisplayHomeAsUpEnabled(true)
            title = getString(R.string.menu_backup_title)
        }
        LogManager.i(TAG, TraceMessages.Backup.SCREEN_OPENED)

        setupVersionInfo()
        setupClickListeners()
        observeViewModel()
    }

    private fun setupVersionInfo() {
        val gitHash = BuildConfig.GIT_COMMIT_HASH
        val buildDate = BuildConfig.BUILD_DATE
        val versionInfo = getString(
            R.string.version_info_format,
            BuildConfig.VERSION_NAME,
            AppDatabase.DATABASE_VERSION,
            BuildConfig.API_URL,
            gitHash,
            buildDate
        )
        binding.tvVersionInfo.text = versionInfo
    }

    private fun setupClickListeners() {
        binding.btnBackup.setOnClickListener {
            val defaultFileName = buildDefaultBackupFileName()
            LogManager.i(TAG, TraceMessages.Backup.BACKUP_PICKER_LAUNCHED)
            createDocumentLauncher.launch(defaultFileName)
        }

        binding.btnRestore.setOnClickListener {
            LogManager.i(TAG, TraceMessages.Backup.RESTORE_PICKER_LAUNCHED)
            openDocumentLauncher.launch(RESTORE_MIME_TYPES)
        }

        binding.btnDiagnostic.setOnClickListener {
            LogManager.i(TAG, TraceMessages.Backup.OPENING_RESOURCE_DIAGNOSTIC)
            ResourceDiagnosticActivity.start(this)
        }

        binding.btnTestCrash.setOnClickListener {
            throw LogManager.uException(TAG, TraceMessages.Backup.TEST_CRASH_TRIGGERED)
        }
    }

    internal fun onCreateDocumentResult(
        uri: Uri?,
        backupAction: (Uri) -> Unit = { viewModel.backupDatabase(it) }
    ) {
        if (uri != null) {
            LogManager.i(TAG, TraceMessages.Backup.BACKUP_STARTED)
            backupAction(uri)
        } else {
            LogManager.w(TAG, TraceMessages.Backup.BACKUP_PICKER_CANCELED)
        }
    }

    internal fun onOpenDocumentResult(
        uri: Uri?,
        restoreAction: (Uri) -> Unit = { viewModel.restoreDatabase(it) }
    ) {
        if (uri != null) {
            LogManager.i(TAG, TraceMessages.Backup.RESTORE_STARTED)
            restoreAction(uri)
        } else {
            LogManager.w(TAG, TraceMessages.Backup.RESTORE_PICKER_CANCELED)
        }
    }

    private fun observeViewModel() {
        viewModel.errorMessage.observe(this) { errorMsg ->
            handleErrorMessage(errorMsg)
        }
        viewModel.operationStatus.observe(this) { status ->
            handleOperationStatus(status)
        }
        viewModel.restoreCompleted.observe(this) { restored ->
            handleRestoreCompleted(restored)
        }
    }

    internal fun handleErrorMessage(errorMsg: String?) {
        if (!errorMsg.isNullOrBlank()) {
            viewModel.clearErrorMessage()
            showBackupErrorDialog(errorMsg)
        }
    }

    internal fun handleOperationStatus(
        status: String?,
        currentError: String? = viewModel.errorMessage.value
    ) {
        if (!status.isNullOrBlank() &&
            currentError == null &&
            status == getString(R.string.backup_success)
        ) {
            LogManager.i(TAG, TraceMessages.Backup.BACKUP_SUCCEEDED)
            Toast.makeText(this, status, Toast.LENGTH_LONG).show()
        }
    }

    internal fun handleRestoreCompleted(restored: Boolean?) {
        if (restored == true) {
            showRestartAfterRestoreDialog()
        }
    }

    internal fun showBackupErrorDialog(message: String) {
        LogManager.w(TAG, TraceMessages.Backup.errorDialogShown(message.length))
        AlertDialog.Builder(this)
            .setTitle(R.string.backup_error_dialog_title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    internal fun showRestartAfterRestoreDialog() {
        LogManager.i(TAG, TraceMessages.Backup.RESTORE_RESTART_DIALOG_SHOWN)
        AlertDialog.Builder(this)
            .setTitle(R.string.restore_restart_title)
            .setMessage(R.string.restore_restart_message)
            .setCancelable(false)
            .setPositiveButton(R.string.restore_restart_button) { _, _ ->
                restartApplicationAfterRestore()
            }
            .show()
    }

    internal fun restartApplicationAfterRestore(
        launchIntent: Intent? = packageManager.getLaunchIntentForPackage(packageName)
    ) {
        LogManager.i(TAG, TraceMessages.Backup.RESTORE_RESTART_CONFIRMED)
        launchIntent?.component?.let { component ->
            val restartIntent = Intent.makeRestartActivityTask(component)
            startActivity(restartIntent)
        }
        finishAffinity()
        processExitHandler(0)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    companion object {
        private const val TAG = "BackupActivity"
        private const val SQLITE_MIME_TYPE = "application/x-sqlite3"

        internal val RESTORE_MIME_TYPES: Array<String> =
            arrayOf(SQLITE_MIME_TYPE, "application/octet-stream", "*/*")

        private val DEFAULT_PROCESS_EXIT_HANDLER: (Int) -> Unit = { code ->
            kotlin.system.exitProcess(code)
        }

        internal var processExitHandler: (Int) -> Unit = DEFAULT_PROCESS_EXIT_HANDLER

        internal fun resetTestHooks() {
            processExitHandler = DEFAULT_PROCESS_EXIT_HANDLER
        }

        fun createIntent(context: Context): Intent =
            Intent(context, BackupActivity::class.java)

        internal fun buildDefaultBackupFileName(date: Date = Date()): String {
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(date)
            return "chef_inventory_backup_$timeStamp.db"
        }
    }
}
