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
 * ViewModel gérant la sauvegarde et la restauration de la base de données SQLite via SAF.
 *
 * @param application Instance [Application] hôte.
 * @property backupManager Gestionnaire d'E/S réalisant les sauvegardes et restaurations validées.
 * @property ioDispatcher Dispatcher coroutine utilisé pour les opérations disque.
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
class BackupViewModel(
    application: Application,
    private val backupManager: DatabaseBackupManager = DefaultDatabaseBackupManager(application),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : AndroidViewModel(application) {

    private val _operationStatus = MutableLiveData<String>()

    /** Message textuel de statut affiché à l'utilisateur après chaque opération de sauvegarde/restauration. */
    val operationStatus: LiveData<String> = _operationStatus

    private val _errorMessage = MutableLiveData<String?>(null)

    /** Message d'erreur détaillé en cas d'échec d'une opération, ou `null` après succès/acquittement. */
    val errorMessage: LiveData<String?> = _errorMessage

    private val _restoreCompleted = MutableLiveData<Boolean>(false)

    /** Passe à `true` lorsqu'une restauration complète s'est terminée avec succès. */
    val restoreCompleted: LiveData<Boolean> = _restoreCompleted

    /**
     * Efface le dernier message d'erreur [errorMessage] après son affichage dans l'UI.
     */
    fun clearErrorMessage() {
        _errorMessage.value = null
    }

    /**
     * Exécute la sauvegarde de la base de données vers [destinationUri] sur [ioDispatcher]
     * et met à jour [operationStatus] et [errorMessage].
     *
     * @param destinationUri URI SAF du fichier de destination sélectionné.
     * @return Le [Job] de la coroutine de sauvegarde.
     */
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

    /**
     * Exécute la restauration de la base de données depuis [sourceUri] sur [ioDispatcher]
     * et met à jour [operationStatus], [errorMessage] et [restoreCompleted].
     *
     * @param sourceUri URI SAF du fichier de sauvegarde à restaurer.
     * @return Le [Job] de la coroutine de restauration.
     */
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
         *
         * @param context Contexte Android donnant accès au [android.content.ContentResolver].
         * @param uri URI SAF du fichier sélectionné.
         * @return Le nom de fichier lisible et non vide, ou `null` si indisponible.
         */
        fun resolveDisplayFileName(context: android.content.Context, uri: Uri): String? {
            try {
                val resolver = context.contentResolver
                val cursor = if (resolver != null) {
                    resolver.query(
                        uri,
                        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                        null,
                        null,
                        null
                    )
                } else {
                    null
                }
                if (cursor != null) {
                    cursor.use { c ->
                        if (c.moveToFirst()) {
                            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                            if (idx >= 0) {
                                val rawName = c.getString(idx)
                                if (rawName != null) {
                                    val trimmed = rawName.trim()
                                    if (trimmed.isNotEmpty()) {
                                        return trimmed
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (_: Exception) {
                // Repli sur lastPathSegment ci-dessous
            }
            val segment = uri.lastPathSegment
            if (segment == null) {
                return null
            }
            val candidate = segment
                .substringAfterLast('/')
                .substringAfterLast(':')
                .trim()
            if (candidate.isEmpty()) {
                return null
            }
            return candidate
        }
    }
}
