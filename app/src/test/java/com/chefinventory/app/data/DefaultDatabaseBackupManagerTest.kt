package com.chefinventory.app.data

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Suite de tests unitaires vérifiant [DefaultDatabaseBackupManager].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultDatabaseBackupManagerTest {

    private lateinit var context: Context
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_ChefInventory)

        tempDir = File(System.getProperty("java.io.tmpdir"), "ci_bk_${System.nanoTime()}")
        tempDir.mkdirs()
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBackupDatabase_SuccessAndErrorBranches() = runBlocking {
        val mockContentResolver = mock<ContentResolver>()
        val mockUri = mock<Uri>()
        val outputStream = ByteArrayOutputStream()

        whenever(mockContentResolver.openOutputStream(mockUri)).thenReturn(outputStream)

        val spyContext = spy(context)
        whenever(spyContext.contentResolver).thenReturn(mockContentResolver)

        val dbFile = File(tempDir, "test_backup.db")
        dbFile.writeText("db_data_test")
        doReturn(dbFile).whenever(spyContext).getDatabasePath(any())

        var checkpointCalled = false
        val manager = DefaultDatabaseBackupManager(
            spyContext,
            walCheckpointer = { checkpointCalled = true }
        )
        manager.backupDatabase(mockUri)

        assertThat(checkpointCalled).isTrue()
        assertThat(outputStream.toString(Charsets.UTF_8)).isEqualTo("db_data_test")

        // Error branch: null output stream
        whenever(mockContentResolver.openOutputStream(mockUri)).thenReturn(null)
        try {
            manager.backupDatabase(mockUri)
            assertWithMessage("Exception attendue").fail()
        } catch (e: Exception) {
            assertThat(e.message).contains(context.getString(R.string.error_output_stream_unavailable))
        }

        // Error branch: dbFile null or non-existent
        doReturn(File(tempDir, "nonexistent.db")).whenever(spyContext).getDatabasePath(any())
        try {
            manager.backupDatabase(mockUri)
            assertWithMessage("Exception attendue").fail()
        } catch (e: Exception) {
            assertThat(e.message).contains(context.getString(R.string.error_db_file_not_found))
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testRestoreDatabase_SuccessAndErrorBranches() = runBlocking {
        val mockContentResolver = mock<ContentResolver>()
        val mockUri = mock<Uri>()
        val validBackupBytes = createValidChefInventorySqliteBytes()
        val inputStream = ByteArrayInputStream(validBackupBytes)

        whenever(mockContentResolver.openInputStream(mockUri)).thenReturn(inputStream)

        val spyContext = spy(context)
        whenever(spyContext.contentResolver).thenReturn(mockContentResolver)

        val dbFile = File(tempDir, "test_restore.db")
        dbFile.writeText("old_db_data")
        doReturn(dbFile).whenever(spyContext).getDatabasePath(any())

        var closerCalled = false
        val manager = DefaultDatabaseBackupManager(spyContext, databaseCloser = { closerCalled = true })

        manager.restoreDatabase(mockUri)

        assertThat(closerCalled).isTrue()
        assertThat(dbFile.readBytes()).isEqualTo(validBackupBytes)
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testRestoreDatabase_DbFileDoesNotExistAndNullStream_ThrowsExceptions() = runBlocking {
        val mockContentResolver = mock<ContentResolver>()
        val mockUri = mock<Uri>()

        val spyContext = spy(context)
        whenever(spyContext.contentResolver).thenReturn(mockContentResolver)

        // Non-existent DB file
        val nonexistentDb = File(tempDir, "nonexistent.db")
        doReturn(nonexistentDb).whenever(spyContext).getDatabasePath(any())

        val manager = DefaultDatabaseBackupManager(spyContext, databaseCloser = {})

        try {
            manager.restoreDatabase(mockUri)
            assertWithMessage("Exception attendue").fail()
        } catch (e: Exception) {
            assertThat(e.message).contains(context.getString(R.string.error_db_file_not_found))
        }

        // Null input stream -> must preserve existing DB and not close DB
        val existingDb = File(tempDir, "existing.db")
        existingDb.writeText("data")
        doReturn(existingDb).whenever(spyContext).getDatabasePath(any())
        whenever(mockContentResolver.openInputStream(mockUri)).thenReturn(null)

        var closerCalledOnFailure = false
        val guardedManager = DefaultDatabaseBackupManager(
            spyContext,
            databaseCloser = { closerCalledOnFailure = true }
        )

        try {
            guardedManager.restoreDatabase(mockUri)
            assertWithMessage("Exception attendue").fail()
        } catch (e: Exception) {
            assertThat(e.message).contains(context.getString(R.string.restore_null_input_stream))
        }
        assertThat(closerCalledOnFailure).isFalse()
        assertThat(existingDb.exists()).isTrue()
        assertThat(existingDb.readText()).isEqualTo("data")

        // Empty input stream -> must preserve existing DB and not close DB
        whenever(mockContentResolver.openInputStream(mockUri)).thenReturn(ByteArrayInputStream(ByteArray(0)))
        try {
            guardedManager.restoreDatabase(mockUri)
            assertWithMessage("Exception attendue").fail()
        } catch (e: Exception) {
            assertThat(e.message).isNotNull()
        }
        assertThat(closerCalledOnFailure).isFalse()
        assertThat(existingDb.exists()).isTrue()
        assertThat(existingDb.readText()).isEqualTo("data")
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testRestoreDatabase_RejectsXmlCorruptedOtherAppAndFutureVersionWithoutTouchingActiveDb() = runBlocking {
        val mockContentResolver = mock<ContentResolver>()
        val mockUri = mock<Uri>()
        val spyContext = spy(context)
        whenever(spyContext.contentResolver).thenReturn(mockContentResolver)

        val activeDb = File(tempDir, "active.db")
        activeDb.writeText("precious_active_data")
        doReturn(activeDb).whenever(spyContext).getDatabasePath(any())

        var closerCalled = false
        val manager = DefaultDatabaseBackupManager(spyContext, databaseCloser = { closerCalled = true })

        // 1. Non-empty XML file disguised as backup
        val xmlBytes = """<?xml version="1.0"?><resources><string-array name="catalog_cave"/></resources>""".toByteArray()
        whenever(mockContentResolver.openInputStream(mockUri)).thenReturn(ByteArrayInputStream(xmlBytes))
        try {
            manager.restoreDatabase(mockUri)
            assertWithMessage("Un fichier XML doit être refusé en restauration").fail()
        } catch (e: Exception) {
            assertThat(e.message).isNotEmpty()
        }
        assertThat(closerCalled).isFalse()
        assertThat(activeDb.readText()).isEqualTo("precious_active_data")

        // 2. Fake SQLite header followed by garbage / truncated bytes
        val corruptedBytes = "SQLite format 3\u0000corrupted_payload_123456".toByteArray()
        whenever(mockContentResolver.openInputStream(mockUri)).thenReturn(ByteArrayInputStream(corruptedBytes))
        try {
            manager.restoreDatabase(mockUri)
            assertWithMessage("Un fichier SQLite corrompu doit être refusé").fail()
        } catch (e: Exception) {
            assertThat(e.message).isNotEmpty()
        }
        assertThat(closerCalled).isFalse()
        assertThat(activeDb.readText()).isEqualTo("precious_active_data")

        // 3. Valid SQLite DB from ANOTHER app (e.g. ParaBDCollector without ChefInventory tables)
        val otherAppDbBytes = createSqliteBytes(
            version = AppDatabase.DATABASE_VERSION,
            createStatements = listOf("CREATE TABLE albums (id INTEGER PRIMARY KEY, title TEXT)")
        )
        whenever(mockContentResolver.openInputStream(mockUri)).thenReturn(ByteArrayInputStream(otherAppDbBytes))
        try {
            manager.restoreDatabase(mockUri)
            assertWithMessage("Une base SQLite d'une autre application doit être refusée").fail()
        } catch (e: Exception) {
            assertThat(e.message).isNotEmpty()
        }
        assertThat(closerCalled).isFalse()
        assertThat(activeDb.readText()).isEqualTo("precious_active_data")

        // 4. Valid ChefInventory tables but incompatible future schema version
        val futureDbBytes = createValidChefInventorySqliteBytes(version = AppDatabase.DATABASE_VERSION + 1)
        whenever(mockContentResolver.openInputStream(mockUri)).thenReturn(ByteArrayInputStream(futureDbBytes))
        try {
            manager.restoreDatabase(mockUri)
            assertWithMessage("Une sauvegarde d'une version BDD future incompatible doit être refusée").fail()
        } catch (e: Exception) {
            assertThat(e.message).isNotEmpty()
        }
        assertThat(closerCalled).isFalse()
        assertThat(activeDb.readText()).isEqualTo("precious_active_data")
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testRestoreDatabase_DefaultCloserLambdaAndWalShmExisting() = runBlocking {
        val mockContentResolver = mock<ContentResolver>()
        val mockUri = mock<Uri>()
        val validBackupBytes = createValidChefInventorySqliteBytes()
        val inputStream = ByteArrayInputStream(validBackupBytes)
        whenever(mockContentResolver.openInputStream(mockUri)).thenReturn(inputStream)

        val spyContext = spy(context)
        whenever(spyContext.contentResolver).thenReturn(mockContentResolver)

        val dbFile = File(tempDir, "test_default_closer.db")
        dbFile.writeText("old_data")
        val walFile = File(tempDir, "test_default_closer.db-wal")
        walFile.writeText("wal_data")
        val shmFile = File(tempDir, "test_default_closer.db-shm")
        shmFile.writeText("shm_data")

        doReturn(dbFile).whenever(spyContext).getDatabasePath(any())

        val manager = DefaultDatabaseBackupManager(spyContext)
        manager.restoreDatabase(mockUri)

        assertThat(dbFile.readBytes()).isEqualTo(validBackupBytes)
        assertThat(walFile.exists()).isFalse()
        assertThat(shmFile.exists()).isFalse()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testRestoreDatabase_NullDatabasePath_ThrowsException() = runBlocking {
        val spyContext = spy(context)
        doReturn(null).whenever(spyContext).getDatabasePath(any())

        val manager = DefaultDatabaseBackupManager(spyContext)
        try {
            manager.restoreDatabase(mock<Uri>())
            assertWithMessage("Exception attendue").fail()
        } catch (e: Exception) {
            assertThat(e.message).contains(context.getString(R.string.error_db_path_unavailable))
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testRestoreDatabase_NullParentDir_ThrowsException() = runBlocking {
        val mockFile = mock<File>()
        val mockAbsFile = mock<File>()
        whenever(mockFile.absoluteFile).thenReturn(mockAbsFile)
        whenever(mockAbsFile.parent).thenReturn(null)

        val spyContext = spy(context)
        doReturn(mockFile).whenever(spyContext).getDatabasePath(any())

        val manager = DefaultDatabaseBackupManager(spyContext)
        try {
            manager.restoreDatabase(mock<Uri>())
            assertWithMessage("Exception attendue").fail()
        } catch (e: Exception) {
            assertThat(e.message).contains(context.getString(R.string.error_db_parent_dir_unavailable))
        }
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testRestoreDatabase_DeleteFileFails_ThrowsException() = runBlocking {
        val mockContentResolver = mock<ContentResolver>()
        val mockUri = mock<Uri>()
        whenever(mockContentResolver.openInputStream(mockUri))
            .thenReturn(ByteArrayInputStream(createValidChefInventorySqliteBytes()))

        val spyContext = spy(context)
        whenever(spyContext.contentResolver).thenReturn(mockContentResolver)

        val lockedDbFile = File(tempDir, "test_locked.db")
        lockedDbFile.writeText("locked_db_data")

        // Open file stream to lock it on Windows so delete() fails
        val lockStream = java.io.FileOutputStream(lockedDbFile)

        doReturn(lockedDbFile).whenever(spyContext).getDatabasePath(any())

        val manager = DefaultDatabaseBackupManager(spyContext, databaseCloser = {})
        try {
            manager.restoreDatabase(mockUri)
            assertWithMessage("Exception attendue").fail()
        } catch (e: Exception) {
            assertThat(e.message).contains(context.getString(R.string.restore_failed_delete))
        } finally {
            lockStream.close()
        }
    }

    private fun createValidChefInventorySqliteBytes(version: Int = AppDatabase.DATABASE_VERSION): ByteArray {
        return createSqliteBytes(
            version = version,
            createStatements = listOf(
                "CREATE TABLE locations (id INTEGER PRIMARY KEY, name TEXT)",
                "CREATE TABLE ingredients (id INTEGER PRIMARY KEY, name TEXT)",
                "CREATE TABLE recipes (id INTEGER PRIMARY KEY, title TEXT)"
            )
        )
    }

    private fun createSqliteBytes(version: Int, createStatements: List<String>): ByteArray {
        val dbFile = File(tempDir, "fixture_${System.nanoTime()}.db")
        val db = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            for (sql in createStatements) {
                db.execSQL(sql)
            }
            db.version = version
        } finally {
            db.close()
        }
        return dbFile.readBytes().also { dbFile.delete() }
    }

    /**
     * Vérifie le `walCheckpointer` par défaut, la branche `dbFile == null` dans `backupDatabase`,
     * le cas d'un `applicationContext` générique dans `restoreDatabase`, le rejet d'un fichier
     * tronqué (< 16 octets) et le rejet d'un échec de `SQLiteDatabase.openDatabase`.
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testBackupAndRestore_DefaultWalCheckpointerNullDbPathGenericAppContextShortHeaderAndOpenFailure() = runBlocking {
        val mockContentResolver = mock<ContentResolver>()
        val mockUri = mock<Uri>()
        val spyContext = spy(context)
        whenever(spyContext.contentResolver).thenReturn(mockContentResolver)

        // 1. Backup avec walCheckpointer par défaut (ligne 29)
        val dbFile = File(tempDir, "default_wal_backup.db")
        dbFile.writeText("backup_payload")
        doReturn(dbFile).whenever(spyContext).getDatabasePath(any())
        val out = ByteArrayOutputStream()
        whenever(mockContentResolver.openOutputStream(mockUri)).thenReturn(out)

        val defaultManager = DefaultDatabaseBackupManager(spyContext)
        defaultManager.backupDatabase(mockUri)
        assertThat(out.toString(Charsets.UTF_8)).isEqualTo("backup_payload")

        // 2. Backup avec dbFile == null (branche null de la ligne 47)
        doReturn(null).whenever(spyContext).getDatabasePath(any())
        try {
            defaultManager.backupDatabase(mockUri)
            assertWithMessage("Exception attendue quand dbFile == null").fail()
        } catch (e: Exception) {
            assertThat(e.message).contains(context.getString(R.string.error_db_file_not_found))
        }

        // 3. Restore avec applicationContext non-ChefInventoryApplication (ligne 100)
        val validBytes = createValidChefInventorySqliteBytes()
        doReturn(dbFile).whenever(spyContext).getDatabasePath(any())
        doReturn(mock<Context>()).whenever(spyContext).applicationContext
        whenever(mockContentResolver.openInputStream(mockUri)).thenReturn(ByteArrayInputStream(validBytes))
        DefaultDatabaseBackupManager(spyContext, databaseCloser = {}).restoreDatabase(mockUri)
        assertThat(dbFile.readBytes()).isEqualTo(validBytes)

        // 4. Restore avec fichier trop court (< 16 octets -> readCount != 16)
        whenever(mockContentResolver.openInputStream(mockUri)).thenReturn(ByteArrayInputStream("short".toByteArray()))
        try {
            DefaultDatabaseBackupManager(spyContext, databaseCloser = {}).restoreDatabase(mockUri)
            assertWithMessage("Un fichier tronqué doit être refusé").fail()
        } catch (e: Exception) {
            assertThat(e.message).contains(context.getString(R.string.restore_invalid_backup_file))
        }

        // 5. Restore lorsque SQLiteDatabase.openDatabase lève une exception (lignes 135-136)
        val managerWithFailingOpener = DefaultDatabaseBackupManager(
            context = spyContext,
            databaseCloser = {},
            walCheckpointer = {},
            sqliteOpener = { throw android.database.sqlite.SQLiteException("Cannot open") }
        )
        whenever(mockContentResolver.openInputStream(mockUri)).thenReturn(ByteArrayInputStream(validBytes))
        try {
            managerWithFailingOpener.restoreDatabase(mockUri)
            assertWithMessage("Un échec d'ouverture SQLite doit être refusé").fail()
        } catch (e: Exception) {
            assertThat(e.message).contains(context.getString(R.string.restore_invalid_backup_file))
        }
    }

    /**
     * Vérifie les branches d'erreur I/O dans `copyStream` et `readMagicHeader` ainsi que les branches
     * limites de `validateOpenedDatabase` (curseur `quick_check` vide, `quick_check` != `"ok"`,
     * exception curseur `quick_check`, nom de table nul et exception curseur `sqlite_master`).
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testStreamHelpersAndValidateOpenedDatabase_CoverErrorAndNullBranches() {
        // 1. copyStream avec InputStream qui échoue en lecture -> ferme les 2 flux via .use
        val failingInput = object : java.io.InputStream() {
            override fun read(): Int = throw java.io.IOException("read error")
        }
        val trackedOutput = ByteArrayOutputStream()
        var copyCaught: Throwable? = null
        try {
            DefaultDatabaseBackupManager.copyStream(failingInput, trackedOutput)
        } catch (e: java.io.IOException) {
            copyCaught = e
        }
        assertThat(copyCaught).isInstanceOf(java.io.IOException::class.java)

        // 2. readMagicHeader avec InputStream qui échoue -> ferme le flux via .use
        var headerCaught: Throwable? = null
        try {
            DefaultDatabaseBackupManager.readMagicHeader(failingInput)
        } catch (e: java.io.IOException) {
            headerCaught = e
        }
        assertThat(headerCaught).isInstanceOf(java.io.IOException::class.java)

        val manager = DefaultDatabaseBackupManager(context)

        // 3. quick_check avec curseur vide (moveToFirst() == false)
        val dbEmptyQuickCheck = mock<android.database.sqlite.SQLiteDatabase>()
        val emptyCursor = mock<android.database.Cursor>()
        whenever(emptyCursor.moveToFirst()).thenReturn(false)
        whenever(dbEmptyQuickCheck.rawQuery("PRAGMA quick_check", null)).thenReturn(emptyCursor)
        try {
            manager.validateOpenedDatabase(dbEmptyQuickCheck)
            assertWithMessage("quick_check vide doit échouer").fail()
        } catch (e: Exception) {
            assertThat(e.message).contains(context.getString(R.string.restore_invalid_backup_file))
        }

        // 4. quick_check retournant un statut non-"ok"
        val dbCorruptQuickCheck = mock<android.database.sqlite.SQLiteDatabase>()
        val corruptCursor = mock<android.database.Cursor>()
        whenever(corruptCursor.moveToFirst()).thenReturn(true)
        whenever(corruptCursor.getString(0)).thenReturn("page 2 is never used")
        whenever(dbCorruptQuickCheck.rawQuery("PRAGMA quick_check", null)).thenReturn(corruptCursor)
        try {
            manager.validateOpenedDatabase(dbCorruptQuickCheck)
            assertWithMessage("quick_check non-ok doit échouer").fail()
        } catch (e: Exception) {
            assertThat(e.message).contains(context.getString(R.string.restore_invalid_backup_file))
        }

        // 5. quick_check lançant une exception dans cursor.moveToFirst() (couvre .use catch)
        val dbThrowingQuickCheck = mock<android.database.sqlite.SQLiteDatabase>()
        val throwingQuickCursor = mock<android.database.Cursor>()
        whenever(throwingQuickCursor.moveToFirst()).thenThrow(IllegalStateException("cursor boom"))
        whenever(dbThrowingQuickCheck.rawQuery("PRAGMA quick_check", null)).thenReturn(throwingQuickCursor)
        try {
            manager.validateOpenedDatabase(dbThrowingQuickCheck)
            assertWithMessage("quick_check en exception doit échouer").fail()
        } catch (e: Exception) {
            assertThat(e.message).contains(context.getString(R.string.restore_invalid_backup_file))
        }

        // 6. sqlite_master contenant un nom de table nul puis lançant une exception dans moveToNext()
        val dbTables = mock<android.database.sqlite.SQLiteDatabase>()
        val okCursor = mock<android.database.Cursor>()
        whenever(okCursor.moveToFirst()).thenReturn(true)
        whenever(okCursor.getString(0)).thenReturn("ok")
        whenever(dbTables.rawQuery("PRAGMA quick_check", null)).thenReturn(okCursor)

        val tablesCursor = mock<android.database.Cursor>()
        whenever(tablesCursor.moveToNext()).thenReturn(true).thenThrow(IllegalStateException("tables boom"))
        whenever(tablesCursor.getString(0)).thenReturn(null)
        whenever(dbTables.rawQuery("SELECT name FROM sqlite_master WHERE type='table'", null))
            .thenReturn(tablesCursor)

        var tablesCaught: Throwable? = null
        try {
            manager.validateOpenedDatabase(dbTables)
        } catch (e: IllegalStateException) {
            tablesCaught = e
        }
        assertThat(tablesCaught).isInstanceOf(IllegalStateException::class.java)
    }
}
