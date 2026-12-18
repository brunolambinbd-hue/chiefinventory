package com.chefinventory.app.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.parabd.lib.traceability.utils.LogManager
import com.parabd.lib.traceability.utils.uException
import kotlinx.coroutines.delay
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.time.Duration.Companion.milliseconds

/**
 * Implémentation par défaut Android de [DatabaseBackupManager].
 *
 * Garanties d'intégrité :
 * - Checkpoint WAL (`PRAGMA wal_checkpoint(TRUNCATE)`) avant copie lors du backup afin d'inclure 100% des écritures récentes.
 * - Staging préalable dans un fichier temporaire + validation SQLite / intégrité / schéma ChefInventory
 *   avant toute fermeture ou suppression de la base active lors du restore.
 * - Réinitialisation des références de dépôts après restauration.
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
class DefaultDatabaseBackupManager(
    private val context: Context,
    private val databaseCloser: () -> Unit = { AppDatabase.closeInstance() },
    private val walCheckpointer: () -> Unit = { AppDatabase.checkpointWal() }
) : DatabaseBackupManager {

    companion object {
        private const val TAG = "DefaultBackupManager"
        private val SQLITE_MAGIC_HEADER: ByteArray = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        private val REQUIRED_CHEF_INVENTORY_TABLES: Set<String> = setOf("locations", "ingredients", "recipes")

        private fun deleteFileSafely(file: File): Boolean {
            if (file.exists()) {
                return file.delete()
            }
            return true
        }
    }

    override suspend fun backupDatabase(destinationUri: Uri) {
        val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
        if (dbFile == null || !dbFile.exists()) {
            throw LogManager.uException(TAG, context.getString(R.string.error_db_file_not_found))
        }

        // Force le flush du journal WAL dans le fichier principal avant la copie
        walCheckpointer()

        val outputStream = context.contentResolver.openOutputStream(destinationUri)
            ?: throw LogManager.uException(TAG, context.getString(R.string.error_output_stream_unavailable))

        outputStream.use { outStream ->
            FileInputStream(dbFile).use { inputStream ->
                inputStream.copyTo(outStream)
            }
        }
    }

    override suspend fun restoreDatabase(sourceUri: Uri) {
        val dbFileRaw = context.getDatabasePath(AppDatabase.DATABASE_NAME)
            ?: throw LogManager.uException(TAG, context.getString(R.string.error_db_path_unavailable))

        val dbPath = dbFileRaw.absoluteFile.parent
            ?: throw LogManager.uException(TAG, context.getString(R.string.error_db_parent_dir_unavailable))

        val dbName = dbFileRaw.name
        val dbFile = File(dbPath, dbName)
        if (!dbFile.exists()) {
            throw LogManager.uException(TAG, context.getString(R.string.error_db_file_not_found))
        }

        // 1. Lire et valider le fichier source dans un fichier temporaire AVANT toute suppression de la base active
        val tempRestoreFile = File(dbPath, "$dbName.restore.tmp")
        try {
            val inputStream = context.contentResolver.openInputStream(sourceUri)
                ?: throw LogManager.uException(TAG, context.getString(R.string.restore_null_input_stream))

            val bytesCopied = inputStream.use { input ->
                FileOutputStream(tempRestoreFile).use { output ->
                    input.copyTo(output)
                }
            }
            if (bytesCopied <= 0L) {
                throw LogManager.uException(TAG, context.getString(R.string.restore_empty_backup_file))
            }

            // 1b. Valider que le fichier est bien une base SQLite saine appartenant à ChefInventory
            validateBackupFile(tempRestoreFile)

            // 2. Fermer la base et purger la base existante + journaux WAL/SHM
            val walFile = File(dbPath, "$dbName-wal")
            val shmFile = File(dbPath, "$dbName-shm")

            databaseCloser()
            (context.applicationContext as? ChefInventoryApplication)?.resetRepositories()
            delay(500.milliseconds)

            val delDb = deleteFileSafely(dbFile)
            val delWal = deleteFileSafely(walFile)
            val delShm = deleteFileSafely(shmFile)

            if (!(delDb and delWal and delShm)) {
                throw LogManager.uException(TAG, context.getString(R.string.restore_failed_delete))
            }

            // 3. Installer le fichier validé à la place de la base
            FileInputStream(tempRestoreFile).use { input ->
                FileOutputStream(dbFile).use { output ->
                    input.copyTo(output)
                }
            }
        } finally {
            deleteFileSafely(tempRestoreFile)
        }
    }

    private fun validateBackupFile(file: File) {
        val header = ByteArray(SQLITE_MAGIC_HEADER.size)
        val readCount = FileInputStream(file).use { it.read(header) }
        if (readCount != SQLITE_MAGIC_HEADER.size || !header.contentEquals(SQLITE_MAGIC_HEADER)) {
            throw LogManager.uException(TAG, context.getString(R.string.restore_invalid_backup_file))
        }

        val sqliteDb = try {
            SQLiteDatabase.openDatabase(
                file.path,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            )
        } catch (_: Exception) {
            throw LogManager.uException(TAG, context.getString(R.string.restore_invalid_backup_file))
        }

        sqliteDb.use { db ->
            val quickCheckOk = try {
                db.rawQuery("PRAGMA quick_check", null).use { cursor ->
                    cursor.moveToFirst() && cursor.getString(0).equals("ok", ignoreCase = true)
                }
            } catch (_: Exception) {
                false
            }
            if (!quickCheckOk) {
                throw LogManager.uException(TAG, context.getString(R.string.restore_invalid_backup_file))
            }

            val existingTables = mutableSetOf<String>()
            db.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null).use { cursor ->
                while (cursor.moveToNext()) {
                    cursor.getString(0)?.lowercase()?.let { existingTables.add(it) }
                }
            }
            if (!existingTables.containsAll(REQUIRED_CHEF_INVENTORY_TABLES)) {
                throw LogManager.uException(TAG, context.getString(R.string.restore_invalid_backup_file))
            }

            val backupVersion = db.version
            if (backupVersion > AppDatabase.DATABASE_VERSION) {
                throw LogManager.uException(
                    TAG,
                    context.getString(
                        R.string.restore_invalid_backup_version,
                        backupVersion,
                        AppDatabase.DATABASE_VERSION
                    )
                )
            }
        }
    }
}
