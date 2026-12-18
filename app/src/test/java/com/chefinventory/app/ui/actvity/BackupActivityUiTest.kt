package com.chefinventory.app.ui.actvity

import android.content.Context
import android.view.LayoutInflater
import android.widget.Button
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires vérifiant les libellés localisés (FR/EN) et l'absence de texte "collection"
 * ou de chaînes codées en dur dans l'écran [BackupActivity].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class BackupActivityUiTest {

    @Test
    fun testBackupLayout_FrenchLabels_NoCollectionWordAndLocalizedButtons() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.setTheme(R.style.Theme_ChefInventory)
        val root = LayoutInflater.from(context).inflate(R.layout.activity_backup, null, false)

        val btnBackup = root.findViewById<Button>(R.id.btn_backup)
        val btnDiagnostic = root.findViewById<Button>(R.id.btn_diagnostic)

        assertWithMessage("Le bouton de sauvegarde ne doit plus mentionner 'collection'")
            .that(btnBackup.text.toString().lowercase())
            .doesNotContain("collection")
        assertWithMessage("Libellé FR attendu pour la sauvegarde")
            .that(btnBackup.text.toString())
            .isEqualTo("Sauvegarder les données")
        assertWithMessage("Libellé FR attendu pour le diagnostic OCR")
            .that(btnDiagnostic.text.toString())
            .isEqualTo("Diagnostic des Ressources OCR")
    }

    @Test
    @Config(qualifiers = "en")
    fun testBackupLayout_EnglishLabels_AreLocalizedNotHardcoded() {
        val enContext = ApplicationProvider.getApplicationContext<Context>()
        enContext.setTheme(R.style.Theme_ChefInventory)
        val root = LayoutInflater.from(enContext).inflate(R.layout.activity_backup, null, false)

        val btnBackup = root.findViewById<Button>(R.id.btn_backup)
        val btnDiagnostic = root.findViewById<Button>(R.id.btn_diagnostic)

        assertWithMessage("Libellé EN attendu pour la sauvegarde")
            .that(btnBackup.text.toString())
            .isEqualTo("Back up data")
        assertWithMessage("Le bouton diagnostic ne doit pas rester hardcodé en français en locale EN")
            .that(btnDiagnostic.text.toString())
            .isEqualTo("OCR Resources Diagnostics")
        assertWithMessage("Les messages d'erreur backup/restore doivent être localisés en EN")
            .that(enContext.getString(R.string.backup_error_dialog_title))
            .isEqualTo("Backup / Restore error")
    }

    @Test
    fun testBackupActivity_ShowsAlertDialogForLongErrorMessage() {
        val activity = org.robolectric.Robolectric.buildActivity(BackupActivity::class.java)
            .create()
            .start()
            .resume()
            .get()

        val longMsg = "Échec de la restauration : Cette sauvegarde provient d'une version plus récente de l'application (BDD v99 > v38)."
        activity.showBackupErrorDialog(longMsg)

        val latestDialog = org.robolectric.shadows.ShadowAlertDialog.getLatestDialog() as? androidx.appcompat.app.AlertDialog
        assertWithMessage("Une boîte de dialogue complète doit être affichée pour les erreurs (sans troncature Toast)")
            .that(latestDialog)
            .isNotNull()
        assertWithMessage("Le dialogue d'erreur doit être visible")
            .that(latestDialog?.isShowing)
            .isTrue()
        val messageView = latestDialog?.findViewById<android.widget.TextView>(android.R.id.message)
        assertWithMessage("Le message complet non tronqué doit être affiché dans le dialogue")
            .that(messageView?.text?.toString())
            .isEqualTo(longMsg)
    }

    @Test
    fun testResolveDisplayFileName_FromOpenableColumnsAndLastPathSegmentFallback() {
        val baseContext = ApplicationProvider.getApplicationContext<Context>()
        val mockResolver = org.mockito.kotlin.mock<android.content.ContentResolver>()
        val spyContext = org.mockito.kotlin.spy(baseContext)
        org.mockito.kotlin.whenever(spyContext.contentResolver).thenReturn(mockResolver)

        val uri = android.net.Uri.parse("content://com.android.externalstorage.documents/document/primary%3ADownload%2Ftest_backup_corrompu.db")
        val cursor = android.database.MatrixCursor(arrayOf(android.provider.OpenableColumns.DISPLAY_NAME))
        cursor.addRow(arrayOf("test_backup_corrompu.db"))
        org.mockito.kotlin.whenever(
            mockResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        ).thenReturn(cursor)

        assertWithMessage("Doit extraire DISPLAY_NAME depuis ContentResolver")
            .that(com.chefinventory.app.ui.viewmodel.BackupViewModel.resolveDisplayFileName(spyContext, uri))
            .isEqualTo("test_backup_corrompu.db")

        // Fallback when query returns null
        org.mockito.kotlin.whenever(
            mockResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
        ).thenReturn(null)
        assertWithMessage("Doit retomber sur lastPathSegment si le curseur est nul")
            .that(com.chefinventory.app.ui.viewmodel.BackupViewModel.resolveDisplayFileName(spyContext, uri))
            .isEqualTo("test_backup_corrompu.db")
    }
}
