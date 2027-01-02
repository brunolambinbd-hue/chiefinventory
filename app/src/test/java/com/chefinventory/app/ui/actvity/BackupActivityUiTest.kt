package com.chefinventory.app.ui.actvity

import android.content.ComponentName
import android.content.ContentResolver
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import android.provider.OpenableColumns
import android.view.LayoutInflater
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.BuildConfig
import com.chefinventory.app.R
import com.chefinventory.app.ui.viewmodel.BackupViewModel
import com.chefinventory.app.utils.TraceMessages
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import com.parabd.lib.traceability.utils.BreadcrumbManager
import com.parabd.lib.traceability.utils.LogManager
import com.parabd.lib.traceability.utils.TdoAssertions
import com.parabd.lib.traceability.utils.TraceConstants
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.fakes.RoboMenuItem
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowToast

/**
 * Tests UI locaux (Robolectric) de [BackupActivity] :
 * libellés localisés FR/EN, affichage version, clics boutons (backup, restore, diagnostic, test crash),
 * résultats SAF, handlers LiveData, dialogue de redémarrage post-restauration, flèche retour et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class BackupActivityUiTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = false
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_ChefInventory)
    }

    @After
    fun tearDown() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = null
        BackupActivity.resetTestHooks()
    }

    private fun launchResumed(): BackupActivity =
        Robolectric.buildActivity(BackupActivity::class.java, BackupActivity.createIntent(context))
            .create()
            .start()
            .resume()
            .get()

    @Test
    fun testBackupLayout_FrenchLabels_NoCollectionWordAndLocalizedButtons() {
        val root = LayoutInflater.from(context).inflate(R.layout.activity_backup, null, false)

        val btnBackup = root.findViewById<Button>(R.id.btn_backup)
        val btnDiagnostic = root.findViewById<Button>(R.id.btn_diagnostic)

        assertWithMessage("Le bouton de sauvegarde ne doit plus mentionner 'collection'")
            .that(btnBackup.text.toString().lowercase())
            .doesNotContain("collection")
        assertThat(btnBackup.text.toString()).isEqualTo("Sauvegarder les données")
        assertThat(btnDiagnostic.text.toString()).isEqualTo("Diagnostic des Ressources OCR")
    }

    @Test
    @Config(qualifiers = "en")
    fun testBackupLayout_EnglishLabels_AreLocalizedNotHardcoded() {
        val enContext = ApplicationProvider.getApplicationContext<Context>()
        enContext.setTheme(R.style.Theme_ChefInventory)
        val root = LayoutInflater.from(enContext).inflate(R.layout.activity_backup, null, false)

        val btnBackup = root.findViewById<Button>(R.id.btn_backup)
        val btnDiagnostic = root.findViewById<Button>(R.id.btn_diagnostic)

        assertThat(btnBackup.text.toString()).isEqualTo("Back up data")
        assertThat(btnDiagnostic.text.toString()).isEqualTo("OCR Resources Diagnostics")
        assertThat(enContext.getString(R.string.backup_error_dialog_title))
            .isEqualTo("Backup / Restore error")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun buttonsAndVersionInfo_displayVersionLaunchPickersDiagnosticAndCrashViaTraceabilityLib() {
        val activity = launchResumed()
        val shadow = Shadows.shadowOf(activity)

        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, TraceMessages.Backup.SCREEN_OPENED)
        assertThat(activity.findViewById<TextView>(R.id.tv_version_info).text.toString())
            .contains(BuildConfig.VERSION_NAME)

        // Clic Sauvegarder -> lance ACTION_CREATE_DOCUMENT + trace [EXPECTED]
        BreadcrumbManager.clear()
        activity.findViewById<Button>(R.id.btn_backup).performClick()
        val createIntent = shadow.nextStartedActivity
        assertThat(createIntent?.action).isEqualTo(Intent.ACTION_CREATE_DOCUMENT)
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            TraceMessages.Backup.BACKUP_PICKER_LAUNCHED
        )

        // Clic Restaurer -> lance ACTION_OPEN_DOCUMENT + trace [EXPECTED]
        BreadcrumbManager.clear()
        activity.findViewById<Button>(R.id.btn_restore).performClick()
        val openIntent = shadow.nextStartedActivity
        assertThat(openIntent?.action).isEqualTo(Intent.ACTION_OPEN_DOCUMENT)
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            TraceMessages.Backup.RESTORE_PICKER_LAUNCHED
        )

        // Clic Diagnostic -> ouvre ResourceDiagnosticActivity + trace [EXPECTED]
        BreadcrumbManager.clear()
        activity.findViewById<Button>(R.id.btn_diagnostic).performClick()
        val diagIntent = shadow.nextStartedActivity
        assertThat(diagIntent?.component?.className).isEqualTo(ResourceDiagnosticActivity::class.java.name)
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            TraceMessages.Backup.OPENING_RESOURCE_DIAGNOSTIC
        )

        // Clic Test Crash -> lève IllegalStateException via LogManager.uException + [UNEXPECTED]
        BreadcrumbManager.clear()
        val thrown = assertThrows(IllegalStateException::class.java) {
            activity.findViewById<Button>(R.id.btn_test_crash).performClick()
        }
        assertThat(thrown.message).isEqualTo(TraceMessages.Backup.TEST_CRASH_TRIGGERED)
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.UNEXPECTED,
            TraceMessages.Backup.TEST_CRASH_TRIGGERED
        )

        // Navigation Up / item inconnu
        assertThat(activity.onOptionsItemSelected(RoboMenuItem(9999))).isFalse()
        assertThat(activity.isFinishing).isFalse()
        assertThat(activity.onOptionsItemSelected(RoboMenuItem(android.R.id.home))).isTrue()
        assertThat(activity.isFinishing).isTrue()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun safDocumentCallbacks_dispatchOnUriAndLogBranchAltWhenCanceled() {
        val activity = launchResumed()
        val sampleUri = Uri.parse("content://docs/backup.db")

        // CreateDocument : URI sélectionnée puis annulée
        var backupCalledWith: Uri? = null
        BreadcrumbManager.clear()
        activity.onCreateDocumentResult(sampleUri) { backupCalledWith = it }
        assertThat(backupCalledWith).isEqualTo(sampleUri)
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, TraceMessages.Backup.BACKUP_STARTED)

        BreadcrumbManager.clear()
        activity.onCreateDocumentResult(null) { backupCalledWith = null }
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.BRANCH_ALT,
            TraceMessages.Backup.BACKUP_PICKER_CANCELED
        )

        // OpenDocument : URI sélectionnée puis annulée
        var restoreCalledWith: Uri? = null
        BreadcrumbManager.clear()
        activity.onOpenDocumentResult(sampleUri) { restoreCalledWith = it }
        assertThat(restoreCalledWith).isEqualTo(sampleUri)
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, TraceMessages.Backup.RESTORE_STARTED)

        BreadcrumbManager.clear()
        activity.onOpenDocumentResult(null) { restoreCalledWith = null }
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.BRANCH_ALT,
            TraceMessages.Backup.RESTORE_PICKER_CANCELED
        )
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun liveDataHandlers_showErrorDialogSuccessToastAndRestartAfterRestore() {
        val activity = launchResumed()

        // 1. Erreur vide/nulle ignorée ; erreur non vide -> AlertDialog complet + [BRANCH_ALT]
        activity.handleErrorMessage(null)
        activity.handleErrorMessage("   ")
        assertThat(ShadowAlertDialog.getLatestDialog()).isNull()

        val longMsg = "Échec de la restauration : Cette sauvegarde provient d'une version plus récente de l'application (BDD v99 > v38)."
        BreadcrumbManager.clear()
        activity.handleErrorMessage(longMsg)

        val errorDialog = ShadowAlertDialog.getLatestDialog() as? AlertDialog
        assertThat(errorDialog).isNotNull()
        assertThat(errorDialog!!.isShowing).isTrue()
        assertThat(errorDialog.findViewById<TextView>(android.R.id.message)?.text?.toString())
            .isEqualTo(longMsg)
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.BRANCH_ALT,
            TraceMessages.Backup.errorDialogShown(longMsg.length)
        )
        errorDialog.dismiss()

        // 2. Statut opération : null / vide / autre texte / erreur active ignorés ; backup_success -> Toast + [EXPECTED]
        val successMsg = context.getString(R.string.backup_success)
        activity.handleOperationStatus(null)
        activity.handleOperationStatus("")
        activity.handleOperationStatus("En cours...")
        activity.handleOperationStatus(successMsg, currentError = "Erreur active")
        assertThat(ShadowToast.getTextOfLatestToast()).isNull()

        BreadcrumbManager.clear()
        activity.handleOperationStatus(successMsg)
        assertThat(ShadowToast.getTextOfLatestToast()).isEqualTo(successMsg)
        TdoAssertions.assertBreadcrumbEmitted(TraceConstants.EXPECTED, TraceMessages.Backup.BACKUP_SUCCEEDED)

        // 3. restoreCompleted = false/null ignorés ; true -> dialogue redémarrage + restart hook
        var exitCodeCaptured: Int? = null
        BackupActivity.processExitHandler = { exitCodeCaptured = it }

        activity.handleRestoreCompleted(null)
        activity.handleRestoreCompleted(false)

        BreadcrumbManager.clear()
        activity.handleRestoreCompleted(true)
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            TraceMessages.Backup.RESTORE_RESTART_DIALOG_SHOWN
        )
        val restartDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
        assertThat(restartDialog.isShowing).isTrue()
        restartDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertThat(exitCodeCaptured).isEqualTo(0)
        TdoAssertions.assertBreadcrumbEmitted(
            TraceConstants.EXPECTED,
            TraceMessages.Backup.RESTORE_RESTART_CONFIRMED
        )

        // 4. restartApplicationAfterRestore avec launchIntent explicite (component != null) puis sans component (component == null)
        exitCodeCaptured = null
        val launchIntent = Intent().setComponent(ComponentName(context, MainActivity::class.java))
        activity.restartApplicationAfterRestore(launchIntent)
        val restartedIntent = Shadows.shadowOf(activity).nextStartedActivity
        assertThat(restartedIntent?.component?.className).isEqualTo(MainActivity::class.java.name)
        assertThat(exitCodeCaptured).isEqualTo(0)

        exitCodeCaptured = null
        activity.restartApplicationAfterRestore(Intent())
        assertThat(exitCodeCaptured).isEqualTo(0)

        exitCodeCaptured = null
        activity.restartApplicationAfterRestore(null)
        assertThat(exitCodeCaptured).isEqualTo(0)

        // 5. Appels des lambdas par défaut onCreateDocumentResult / onOpenDocumentResult (sans override)
        activity.onCreateDocumentResult(Uri.parse("content://invalid.authority/backup.db"))
        activity.onOpenDocumentResult(Uri.parse("content://invalid.authority/restore.db"))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun testResolveDisplayFileName_FromOpenableColumnsAndLastPathSegmentFallback() {
        val mockResolver = mock<ContentResolver>()
        val spyContext = spy(context)
        whenever(spyContext.contentResolver).thenReturn(mockResolver)

        val uri = Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload%2Ftest_backup_corrompu.db")
        val cursor = MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME))
        cursor.addRow(arrayOf("test_backup_corrompu.db"))
        whenever(
            mockResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ).thenReturn(cursor)

        assertThat(BackupViewModel.resolveDisplayFileName(spyContext, uri))
            .isEqualTo("test_backup_corrompu.db")

        whenever(
            mockResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ).thenReturn(null)
        assertThat(BackupViewModel.resolveDisplayFileName(spyContext, uri))
            .isEqualTo("test_backup_corrompu.db")
    }
}
