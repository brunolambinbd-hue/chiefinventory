package com.chefinventory.app.ui.actvity

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.utils.BitmapUtils
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Test unitaire Robolectric vérifiant la persistance et le stockage interne des photos de recettes lors de l'enregistrement dans [EditRecipeActivity].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EditRecipeActivityImagePersistenceTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_ChefInventory)
    }

    @After
    fun tearDown() {
        val imagesDir = File(context.filesDir, "recipe_images")
        if (imagesDir.exists()) {
            imagesDir.deleteRecursively()
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testSaveRecipe_WithNewBitmap_SavesPhotoToInternalStorageAndReturnsPermanentUri() {
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        val fileName = "recipe_${System.currentTimeMillis()}.jpg"

        val savedInternalUri = BitmapUtils.saveBitmapToInternalStorage(context, bitmap, fileName)

        assertThat(savedInternalUri).isNotNull()
        val expectedFile = File(context.filesDir, "recipe_images/$fileName")
        assertThat(expectedFile.exists()).isTrue()
        assertThat(expectedFile.length()).isGreaterThan(0L)

        val uriString = savedInternalUri.toString()
        assertThat(uriString).startsWith("file://")
        assertThat(uriString).contains("recipe_images")

        expectedFile.delete()
    }

    /**
     * Vérifie que [EditRecipeActivity.parseIngredientsFromText] délègue à
     * [com.chefinventory.app.utils.RecipeShoppingBeautifier.parseToRecipeIngredient]
     * et structure proprement `"Une boule de mozzarella"` et `"Un oignon"`.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testParseIngredientsFromText_BeautifiesUnUneAndCulinaryUnits() {
        val activity = org.robolectric.Robolectric.buildActivity(EditRecipeActivity::class.java)
            .create()
            .get()

        val parsed = activity.parseIngredientsFromText(
            text = "Une boule de  mozzarella\n\nUn oignon\nUne pincée de sel (suivant goût)\nDu sel, du poivre et un morceau de sucre",
            recipeId = 77L
        )

        assertThat(parsed).hasSize(6)
        assertThat(parsed[0].quantityRequired).isEqualTo(1.0)
        assertThat(parsed[0].unit).isEqualTo("boule")
        assertThat(parsed[0].ingredientName).isEqualTo("mozzarella")
        assertThat(parsed[0].supplementalInfo).isNull()

        assertThat(parsed[1].quantityRequired).isEqualTo(1.0)
        assertThat(parsed[1].unit).isNull()
        assertThat(parsed[1].ingredientName).isEqualTo("oignon")
        assertThat(parsed[1].supplementalInfo).isNull()

        assertThat(parsed[2].quantityRequired).isEqualTo(1.0)
        assertThat(parsed[2].unit).isEqualTo("pincée")
        assertThat(parsed[2].ingredientName).isEqualTo("sel")
        assertThat(parsed[2].supplementalInfo).isEqualTo("suivant goût")

        assertThat(parsed[3].ingredientName).isEqualTo("sel")
        assertThat(parsed[4].ingredientName).isEqualTo("poivre")
        assertThat(parsed[5].ingredientName).isEqualTo("morceau de sucre")
        assertThat(parsed[5].quantityRequired).isEqualTo(1.0)
    }
}
