package com.chefinventory.app.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.arch.core.executor.testing.InstantTaskExecutorRule
import com.chefinventory.app.R
import com.chefinventory.app.data.DatabaseBackupManager
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * Suite de tests unitaires purement JVM vérifiant [BackupViewModel] avec un FakeManager.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BackupViewModelTest {

    @get:Rule
    val instantTaskExecutorRule = InstantTaskExecutorRule()

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var mockApp: Application

    class FakeDatabaseBackupManager : DatabaseBackupManager {
        var shouldFailBackup = false
        var backupException: Exception? = null

        var shouldFailRestore = false
        var restoreException: Exception? = null

        override suspend fun backupDatabase(destinationUri: Uri) {
            if (shouldFailBackup) {
                throw backupException ?: RuntimeException("Backup failed")
            }
        }

        override suspend fun restoreDatabase(sourceUri: Uri) {
            if (shouldFailRestore) {
                throw restoreException ?: RuntimeException("Restore failed")
            }
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        mockApp = mock()
        whenever(mockApp.getString(anyInt())).thenReturn("string_resource")
        whenever(mockApp.getString(anyInt(), anyOrNull())).thenAnswer { inv -> "formatted: ${inv.arguments.getOrNull(1)}" }
        whenever(mockApp.getString(anyInt(), anyOrNull(), anyOrNull())).thenAnswer { inv -> "formatted: ${inv.arguments.getOrNull(1)}" }

        whenever(mockApp.getString(R.string.backup_success)).thenReturn("Sauvegarde réussie")
        whenever(mockApp.getString(R.string.restore_success)).thenReturn("Restauration réussie")
        whenever(mockApp.getString(R.string.error_unknown)).thenReturn("Erreur inconnue")
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testBackupDatabase_SuccessAndFailureBranches() = runTest {
        val fakeManager = FakeDatabaseBackupManager()
        val viewModel = BackupViewModel(mockApp, fakeManager, testDispatcher)
        val mockUri = mockUri()

        // 1. Success
        val j1 = viewModel.backupDatabase(mockUri)
        testDispatcher.scheduler.advanceUntilIdle()
        j1.join()
        assertThat(viewModel.operationStatus.value).isEqualTo("Sauvegarde réussie")

        // 2. Exception with message
        fakeManager.shouldFailBackup = true
        fakeManager.backupException = RuntimeException("Disk full")
        val j2 = viewModel.backupDatabase(mockUri)
        testDispatcher.scheduler.advanceUntilIdle()
        j2.join()
        assertThat(viewModel.operationStatus.value).contains("Disk full")

        // 3. Exception with blank message -> fallback
        fakeManager.backupException = RuntimeException("   ")
        val j3 = viewModel.backupDatabase(mockUri)
        testDispatcher.scheduler.advanceUntilIdle()
        j3.join()
        assertThat(viewModel.operationStatus.value).contains("Erreur inconnue")

        // 4. Exception with null message -> fallback
        fakeManager.backupException = RuntimeException(null as String?)
        val j4 = viewModel.backupDatabase(mockUri)
        testDispatcher.scheduler.advanceUntilIdle()
        j4.join()
        assertThat(viewModel.operationStatus.value).contains("Erreur inconnue")
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testRestoreDatabase_SuccessAndFailureBranches() = runTest {
        val fakeManager = FakeDatabaseBackupManager()
        val viewModel = BackupViewModel(mockApp, fakeManager, testDispatcher)
        val mockUri = mockUri()

        // 1. Success -> restoreCompleted becomes true, errorMessage stays null
        val j1 = viewModel.restoreDatabase(mockUri)
        testDispatcher.scheduler.advanceUntilIdle()
        j1.join()
        assertThat(viewModel.operationStatus.value).isEqualTo("Restauration réussie")
        assertThat(viewModel.restoreCompleted.value).isTrue()
        assertThat(viewModel.errorMessage.value).isNull()

        // 2. Failure on fresh ViewModel -> restoreCompleted stays false, errorMessage populated
        val viewModelFail = BackupViewModel(mockApp, fakeManager, testDispatcher)
        fakeManager.shouldFailRestore = true
        fakeManager.restoreException = RuntimeException("Corrupted DB")
        val j2 = viewModelFail.restoreDatabase(mockUri)
        testDispatcher.scheduler.advanceUntilIdle()
        j2.join()
        assertThat(viewModelFail.operationStatus.value).contains("Corrupted DB")
        assertThat(viewModelFail.errorMessage.value).contains("Corrupted DB")
        assertThat(viewModelFail.restoreCompleted.value).isFalse()

        viewModelFail.clearErrorMessage()
        assertThat(viewModelFail.errorMessage.value).isNull()

        // 3. Exception with blank message -> fallback
        fakeManager.restoreException = RuntimeException("   ")
        val j3 = viewModelFail.restoreDatabase(mockUri)
        testDispatcher.scheduler.advanceUntilIdle()
        j3.join()
        assertThat(viewModelFail.operationStatus.value).contains("Erreur inconnue")
        assertThat(viewModelFail.errorMessage.value).contains("Erreur inconnue")
        assertThat(viewModelFail.restoreCompleted.value).isFalse()

        // 4. Exception with null message -> fallback
        fakeManager.restoreException = RuntimeException(null as String?)
        val j4 = viewModelFail.restoreDatabase(mockUri)
        testDispatcher.scheduler.advanceUntilIdle()
        j4.join()
        assertThat(viewModelFail.operationStatus.value).contains("Erreur inconnue")
        assertThat(viewModelFail.errorMessage.value).contains("Erreur inconnue")
        assertThat(viewModelFail.restoreCompleted.value).isFalse()
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testRestoreAndBackupFailure_IncludesSelectedFileNameInErrorMessage() = runTest {
        val fakeManager = FakeDatabaseBackupManager().apply {
            shouldFailRestore = true
            restoreException = RuntimeException("Ce fichier n'est pas une sauvegarde ChefInventory valide.")
            shouldFailBackup = true
            backupException = RuntimeException("Disk full")
        }
        whenever(mockApp.getString(org.mockito.ArgumentMatchers.eq(R.string.restore_failed_with_file), anyOrNull(), anyOrNull()))
            .thenAnswer { inv -> "Échec de la restauration (${inv.arguments[1]}) :\n${inv.arguments[2]}" }
        whenever(mockApp.getString(org.mockito.ArgumentMatchers.eq(R.string.backup_failed_with_file), anyOrNull(), anyOrNull()))
            .thenAnswer { inv -> "Échec de la sauvegarde (${inv.arguments[1]}) :\n${inv.arguments[2]}" }

        val mockUri = mock<Uri>()
        whenever(mockUri.lastPathSegment).thenReturn("primary:Download/test_congelateur.xml")

        val viewModel = BackupViewModel(mockApp, fakeManager, testDispatcher)

        val jRestore = viewModel.restoreDatabase(mockUri)
        testDispatcher.scheduler.advanceUntilIdle()
        jRestore.join()
        assertThat(viewModel.errorMessage.value).contains("test_congelateur.xml")
        assertThat(viewModel.errorMessage.value).contains("sauvegarde ChefInventory valide")

        val jBackup = viewModel.backupDatabase(mockUri)
        testDispatcher.scheduler.advanceUntilIdle()
        jBackup.join()
        assertThat(viewModel.errorMessage.value).contains("test_congelateur.xml")
        assertThat(viewModel.errorMessage.value).contains("Disk full")
    }

    /**
     * Vérifie toutes les branches de [BackupViewModel.resolveDisplayFileName] : résolution via
     * `OpenableColumns.DISPLAY_NAME`, curseur vide/nul/colonne absente/valeur nulle ou blanche,
     * exception durant la lecture du curseur et repli sur `lastPathSegment` (valide, blanc ou nul).
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testResolveDisplayFileName_CoversCursorSuccessEdgeCasesExceptionAndLastPathSegment() {
        val mockContext = mock<android.content.Context>()
        val mockResolver = mock<android.content.ContentResolver>()
        val uri = mock<Uri>()
        whenever(uri.lastPathSegment).thenReturn("primary:Download/fallback.db")

        // 1. contentResolver == null + lastPathSegment == null -> null
        val nullSegmentUri = mock<Uri>()
        whenever(nullSegmentUri.lastPathSegment).thenReturn(null)
        whenever(mockContext.contentResolver).thenReturn(null)
        assertThat(BackupViewModel.resolveDisplayFileName(mockContext, nullSegmentUri)).isNull()

        // 2. contentResolver != null mais query retourne null + lastPathSegment blanc -> null
        val blankSegmentUri = mock<Uri>()
        whenever(blankSegmentUri.lastPathSegment).thenReturn("primary:Download/   ")
        whenever(mockContext.contentResolver).thenReturn(mockResolver)
        whenever(mockResolver.query(any(), any(), anyOrNull(), anyOrNull(), anyOrNull())).thenReturn(null)
        assertThat(BackupViewModel.resolveDisplayFileName(mockContext, blankSegmentUri)).isNull()

        // 3. Curseur avec DISPLAY_NAME valide -> retourne le nom nettoyé
        val validCursor = mock<android.database.Cursor>()
        whenever(validCursor.moveToFirst()).thenReturn(true)
        whenever(validCursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)).thenReturn(0)
        whenever(validCursor.getString(0)).thenReturn("  chef_backup.db  ")
        whenever(mockResolver.query(any(), any(), anyOrNull(), anyOrNull(), anyOrNull())).thenReturn(validCursor)
        assertThat(BackupViewModel.resolveDisplayFileName(mockContext, uri)).isEqualTo("chef_backup.db")

        // 4. Curseur vide (moveToFirst == false) -> repli sur lastPathSegment
        val emptyCursor = mock<android.database.Cursor>()
        whenever(emptyCursor.moveToFirst()).thenReturn(false)
        whenever(mockResolver.query(any(), any(), anyOrNull(), anyOrNull(), anyOrNull())).thenReturn(emptyCursor)
        assertThat(BackupViewModel.resolveDisplayFileName(mockContext, uri)).isEqualTo("fallback.db")

        // 5. Colonne DISPLAY_NAME absente (idx == -1) -> repli sur lastPathSegment
        val missingColCursor = mock<android.database.Cursor>()
        whenever(missingColCursor.moveToFirst()).thenReturn(true)
        whenever(missingColCursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)).thenReturn(-1)
        whenever(mockResolver.query(any(), any(), anyOrNull(), anyOrNull(), anyOrNull())).thenReturn(missingColCursor)
        assertThat(BackupViewModel.resolveDisplayFileName(mockContext, uri)).isEqualTo("fallback.db")

        // 6. DISPLAY_NAME nul puis blanc -> repli sur lastPathSegment
        val nullNameCursor = mock<android.database.Cursor>()
        whenever(nullNameCursor.moveToFirst()).thenReturn(true)
        whenever(nullNameCursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)).thenReturn(0)
        whenever(nullNameCursor.getString(0)).thenReturn(null)
        whenever(mockResolver.query(any(), any(), anyOrNull(), anyOrNull(), anyOrNull())).thenReturn(nullNameCursor)
        assertThat(BackupViewModel.resolveDisplayFileName(mockContext, uri)).isEqualTo("fallback.db")

        val blankNameCursor = mock<android.database.Cursor>()
        whenever(blankNameCursor.moveToFirst()).thenReturn(true)
        whenever(blankNameCursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)).thenReturn(0)
        whenever(blankNameCursor.getString(0)).thenReturn("   ")
        whenever(mockResolver.query(any(), any(), anyOrNull(), anyOrNull(), anyOrNull())).thenReturn(blankNameCursor)
        assertThat(BackupViewModel.resolveDisplayFileName(mockContext, uri)).isEqualTo("fallback.db")

        // 7. Exception dans cursor.moveToFirst() -> .use ferme le curseur, catch attrape, repli sur lastPathSegment
        val throwingCursor = mock<android.database.Cursor>()
        whenever(throwingCursor.moveToFirst()).thenThrow(SecurityException("Denied"))
        whenever(mockResolver.query(any(), any(), anyOrNull(), anyOrNull(), anyOrNull())).thenReturn(throwingCursor)
        assertThat(BackupViewModel.resolveDisplayFileName(mockContext, uri)).isEqualTo("fallback.db")
    }

    private fun mockUri(): Uri {
        return mock<Uri>()
    }
}
