package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar

/**
 * Tests de logique pure (`companion object`) de [BackupActivity] :
 * builder d'Intent, nom de fichier de sauvegarde par défaut, types MIME et hooks de test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupActivityLogicTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        BackupActivity.resetTestHooks()
    }

    @Test
    fun createIntent_targetsBackupActivity() {
        val intent = BackupActivity.createIntent(context)
        assertThat(intent.component?.className).isEqualTo(BackupActivity::class.java.name)
    }

    @Test
    fun buildDefaultBackupFileName_formatsTimestampAndExtension() {
        val cal = Calendar.getInstance().apply {
            set(2027, Calendar.JANUARY, 1, 22, 15, 30)
        }
        assertThat(BackupActivity.buildDefaultBackupFileName(cal.time))
            .isEqualTo("chef_inventory_backup_20270101_221530.db")

        val nowFileName = BackupActivity.buildDefaultBackupFileName()
        assertThat(nowFileName).startsWith("chef_inventory_backup_")
        assertThat(nowFileName).endsWith(".db")
    }

    @Test
    fun restoreMimeTypesAndResetTestHooks_areConfiguredProperly() {
        assertThat(BackupActivity.RESTORE_MIME_TYPES.toList())
            .containsExactly("application/x-sqlite3", "application/octet-stream", "*/*")
            .inOrder()

        var capturedExitCode = -1
        BackupActivity.processExitHandler = { capturedExitCode = it }
        BackupActivity.processExitHandler(0)
        assertThat(capturedExitCode).isEqualTo(0)

        BackupActivity.resetTestHooks()
        assertThat(BackupActivity.processExitHandler).isNotNull()
    }
}
