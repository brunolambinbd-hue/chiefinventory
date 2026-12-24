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
import java.io.InputStream
import java.io.OutputStream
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
class DefaultDatabaseBackupManager internal constructor(
    private val context: Context,
    private val databaseCloser: () -> Unit,
    private val walCheckpointer: () -> Unit,
    private val sqliteOpener: (File) -> SQLiteDatabase
) : DatabaseBackupManager {

    /**
     * Crée un gestionnaire de sauvegarde/restauration utilisant Room [AppDatabase] et SQLite natif.
     *
     * @param context Contexte Android permettant d'accéder au chemin BDD et au [android.content.ContentResolver].
     * @param databaseCloser Action fermant l'instance Room avant remplacement du fichier `.db`.
     * @param walCheckpointer Action forçant le flush WAL avant la lecture de la base pour sauvegarde.
     */
    constructor(
        context: Context,
        databaseCloser: () -> Unit = { AppDatabase.closeInstance() },
        walCheckpointer: () -> Unit = { AppDatabase.checkpointWal() }
    ) : this(
        context = context,
        databaseCloser = databaseCloser,
        walCheckpointer = walCheckpointer,
        sqliteOpener = { file ->
            SQLiteDatabase.openDatabase(
                file.path,
                null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS
            )
        }
    )

    companion object {
        private const val TAG = "DefaultBackupManager"
        private val SQLITE_MAGIC_HEADER: ByteArray = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        private val REQUIRED_CHEF_INVENTORY_TABLES: Set<String> = setOf("locations", "ingredients", "recipes")

        /**
         * Supprime [file] s'il existe et indique si le fichier est bien absent après l'opération.
         *
         * @param file Fichier cible à supprimer.
         * @return `true` si le fichier n'existait pas ou a été supprimé avec succès, `false` sinon.
         */
        private fun deleteFileSafely(file: File): Boolean {
            if (file.exists()) {
                return file.delete()
            }
            return true
        }

        /**
         * Copie intégralement [input] vers [output] en garantissant la fermeture des deux flux.
         *
         * @param input Flux source à lire et fermer.
         * @param output Flux destination à écrire et fermer.
         * @return Le nombre total d'octets copiés.
         */
        internal fun copyStream(input: InputStream, output: OutputStream): Long {
            return input.use { src ->
                output.use { dst ->
                    src.copyTo(dst)
                }
            }
        }

        /**
         * Lit l'en-tête magique SQLite de 16 octets depuis [input] et ferme le flux.
         *
         * @param input Flux d'entrée du fichier candidat.
         * @return Paire `(nombreOctetsLus, tamponEntete)`.
         */
        internal fun readMagicHeader(input: InputStream): Pair<Int, ByteArray> {
            val header = ByteArray(SQLITE_MAGIC_HEADER.size)
            val readCount = input.use { it.read(header) }
            return readCount to header
        }
    }

    /**
     * Sauvegarde la base SQLite active vers [destinationUri] après vidage du journal WAL.
     *
     * @param destinationUri URI SAF de destination choisi par l'utilisateur.
     */
    override suspend fun backupDatabase(destinationUri: Uri) {
        val dbFile = context.getDatabasePath(AppDatabase.DATABASE_NAME)
        if (dbFile == null || !dbFile.exists()) {
            throw LogManager.uException(TAG, context.getString(R.string.error_db_file_not_found))
        }

        // Force le flush du journal WAL dans le fichier principal avant la copie
        walCheckpointer()

        val outputStream = context.contentResolver.openOutputStream(destinationUri)
            ?: throw LogManager.uException(TAG, context.getString(R.string.error_output_stream_unavailable))

        copyStream(FileInputStream(dbFile), outputStream)
    }

    /**
     * Restaure une sauvegarde SQLite depuis [sourceUri] après validation complète en zone de staging.
     *
     * @param sourceUri URI SAF du fichier de sauvegarde sélectionné par l'utilisateur.
     */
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

            val bytesCopied = copyStream(inputStream, FileOutputStream(tempRestoreFile))
            if (bytesCopied <= 0L) {
                throw LogManager.uException(TAG, context.getString(R.string.restore_empty_backup_file))
            }

            // 1b. Valider que le fichier est bien une base SQLite saine appartenant à ChefInventory
            validateBackupFile(tempRestoreFile)

            // 2. Fermer la base et purger la base existante + journaux WAL/SHM
            val walFile = File(dbPath, "$dbName-wal")
            val shmFile = File(dbPath, "$dbName-shm")

            databaseCloser()
            val appContext = context.applicationContext
            if (appContext is ChefInventoryApplication) {
                appContext.resetRepositories()
            }
            delay(500.milliseconds)

            val delDb = deleteFileSafely(dbFile)
            val delWal = deleteFileSafely(walFile)
            val delShm = deleteFileSafely(shmFile)

            if (!(delDb and delWal and delShm)) {
                throw LogManager.uException(TAG, context.getString(R.string.restore_failed_delete))
            }

            // 3. Installer le fichier validé à la place de la base
            copyStream(FileInputStream(tempRestoreFile), FileOutputStream(dbFile))
        } finally {
            deleteFileSafely(tempRestoreFile)
        }
    }

    /**
     * Vérifie l'en-tête magique SQLite de [file], ouvre la base en lecture seule puis délègue
     * la validation d'intégrité, de schéma et de version à [validateOpenedDatabase].
     *
     * @param file Fichier temporaire de sauvegarde à valider.
     */
    private fun validateBackupFile(file: File) {
        val (readCount, header) = readMagicHeader(FileInputStream(file))
        if (readCount != SQLITE_MAGIC_HEADER.size || !header.contentEquals(SQLITE_MAGIC_HEADER)) {
            throw LogManager.uException(TAG, context.getString(R.string.restore_invalid_backup_file))
        }

        val sqliteDb = try {
            sqliteOpener(file)
        } catch (_: Exception) {
            throw LogManager.uException(TAG, context.getString(R.string.restore_invalid_backup_file))
        }

        sqliteDb.use { db ->
            validateOpenedDatabase(db)
        }
    }

    /**
     * Valide une instance [SQLiteDatabase] déjà ouverte : `PRAGMA quick_check`, présence des tables
     * obligatoires ChefInventory (`locations`, `ingredients`, `recipes`) et compatibilité de version.
     *
     * @param db Base SQLite ouverte en lecture seule.
     */
    internal fun validateOpenedDatabase(db: SQLiteDatabase) {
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
                val tableName = cursor.getString(0)
                if (tableName != null) {
                    existingTables.add(tableName.lowercase())
                }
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
