package com.chefinventory.app.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.chefinventory.app.R
import com.chefinventory.app.data.DatabaseBackupManager
import com.chefinventory.app.data.DefaultDatabaseBackupManager
import com.parabd.lib.traceability.utils.LogManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * ViewModel gérant la sauvegarde et la restauration de la base de données.
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
class BackupViewModel(
    application: Application,
    private val backupManager: DatabaseBackupManager = DefaultDatabaseBackupManager(application),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : AndroidViewModel(application) {

    private val _operationStatus = MutableLiveData<String>()
    val operationStatus: LiveData<String> = _operationStatus

    private val _errorMessage = MutableLiveData<String?>(null)
    val errorMessage: LiveData<String?> = _errorMessage

    private val _restoreCompleted = MutableLiveData<Boolean>(false)
    val restoreCompleted: LiveData<Boolean> = _restoreCompleted

    fun clearErrorMessage() {
        _errorMessage.value = null
    }

    fun backupDatabase(destinationUri: Uri): Job = viewModelScope.launch(ioDispatcher) {
        val context = getApplication<Application>()
        try {
            backupManager.backupDatabase(destinationUri)
            _errorMessage.postValue(null)
            _operationStatus.postValue(context.getString(R.string.backup_success))
        } catch (e: Exception) {
            val fallback = context.getString(R.string.error_unknown)
            val prefix = context.getString(R.string.log_backup_failed_prefix)
            LogManager.e(TAG, prefix, e, fallbackMessage = fallback)
            val rawMsg = e.message
            val errorMsg = if (!rawMsg.isNullOrBlank()) rawMsg else fallback
            val fileName = resolveDisplayFileName(context, destinationUri)
            val fullMsg = if (fileName != null) {
                context.getString(R.string.backup_failed_with_file, fileName, errorMsg)
            } else {
                context.getString(R.string.backup_failed, errorMsg)
            }
            _errorMessage.postValue(fullMsg)
            _operationStatus.postValue(fullMsg)
        }
    }

    fun restoreDatabase(sourceUri: Uri): Job = viewModelScope.launch(ioDispatcher) {
        val context = getApplication<Application>()
        try {
            backupManager.restoreDatabase(sourceUri)
            _errorMessage.postValue(null)
            _operationStatus.postValue(context.getString(R.string.restore_success))
            _restoreCompleted.postValue(true)
        } catch (e: Exception) {
            val fallback = context.getString(R.string.error_unknown)
            val prefix = context.getString(R.string.log_restore_failed_prefix)
            LogManager.e(TAG, prefix, e, fallbackMessage = fallback)
            val rawMsg = e.message
            val errorMsg = if (!rawMsg.isNullOrBlank()) rawMsg else fallback
            val fileName = resolveDisplayFileName(context, sourceUri)
            val fullMsg = if (fileName != null) {
                context.getString(R.string.restore_failed_with_file, fileName, errorMsg)
            } else {
                context.getString(R.string.restore_failed, errorMsg)
            }
            _errorMessage.postValue(fullMsg)
            _operationStatus.postValue(fullMsg)
        }
    }

    companion object {
        private const val TAG = "BackupViewModel"

        /**
         * Extrait le nom lisible du fichier associé à un [Uri] (via `OpenableColumns.DISPLAY_NAME`,
         * puis en repli via `lastPathSegment`).
         */
        fun resolveDisplayFileName(context: android.content.Context, uri: Uri): String? {
            try {
                context.contentResolver?.query(
                    uri,
                    arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = cursor.getString(idx)?.trim()
                            if (!name.isNullOrEmpty()) return name
                        }
                    }
                }
            } catch (_: Exception) {
                // Repli sur lastPathSegment ci-dessous
            }
            return uri.lastPathSegment
                ?.substringAfterLast('/')
                ?.substringAfterLast(':')
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
        }
    }
}
