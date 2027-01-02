package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests de logique pure (`companion object`) de [EditBarcodeProductActivity] :
 * builder d'Intent (création / édition) et détection du statut de succès de sauvegarde.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EditBarcodeProductActivityLogicTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun createIntent_setsBarcodeExtraOnlyWhenNonBlank() {
        val createNew = EditBarcodeProductActivity.createIntent(context)
        assertThat(createNew.component?.className).isEqualTo(EditBarcodeProductActivity::class.java.name)
        assertThat(createNew.hasExtra(EditBarcodeProductActivity.EXTRA_BARCODE)).isFalse()

        val blankBarcode = EditBarcodeProductActivity.createIntent(context, "   ")
        assertThat(blankBarcode.hasExtra(EditBarcodeProductActivity.EXTRA_BARCODE)).isFalse()

        val editExisting = EditBarcodeProductActivity.createIntent(context, " 3596200056116 ")
        assertThat(editExisting.getStringExtra(EditBarcodeProductActivity.EXTRA_BARCODE))
            .isEqualTo("3596200056116")
    }

    @Test
    fun isSaveSuccessStatus_matchesFrenchAndEnglishSuccessOnly() {
        assertThat(EditBarcodeProductActivity.isSaveSuccessStatus("Produit '123' enregistré avec succès !"))
            .isTrue()
        assertThat(EditBarcodeProductActivity.isSaveSuccessStatus("Saved with SUCCESS"))
            .isTrue()
        assertThat(EditBarcodeProductActivity.isSaveSuccessStatus("Erreur : Le code-barres EAN13 est obligatoire"))
            .isFalse()
    }
}
