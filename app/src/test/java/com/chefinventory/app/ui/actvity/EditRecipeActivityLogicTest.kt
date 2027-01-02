package com.chefinventory.app.ui.actvity

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.model.RecipeIngredient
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
 * Tests unitaires purs des helpers du companion object de [EditRecipeActivity] :
 * constructeurs d'Intents, mapping de coût, métadonnées photo, schéma HTTP(S),
 * extraction d'URL source, formatage legacy des instructions/ingrédients (`4.5.1.2`)
 * et stockage interne des photos (`6.1.1.9`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EditRecipeActivityLogicTest {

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
    fun createIntent_setsOptionalRecipeAndLocationExtras() {
        val newIntent = EditRecipeActivity.createIntent(context)
        assertThat(newIntent.component?.className).isEqualTo(EditRecipeActivity::class.java.name)
        assertThat(newIntent.hasExtra(EditRecipeActivity.EXTRA_RECIPE_ID)).isFalse()
        assertThat(newIntent.hasExtra(EditRecipeActivity.EXTRA_LOCATION_ID)).isFalse()

        val editIntent = EditRecipeActivity.createIntent(context, recipeId = 42L, locationId = 7L)
        assertThat(editIntent.getLongExtra(EditRecipeActivity.EXTRA_RECIPE_ID, -1L)).isEqualTo(42L)
        assertThat(editIntent.getLongExtra(EditRecipeActivity.EXTRA_LOCATION_ID, -1L)).isEqualTo(7L)
    }

    @Test
    fun priceRatingMappings_convertBetweenCodesAndLocalizedLabels() {
        val ratings = arrayOf("Éco", "Moyen", "Cher")

        assertThat(EditRecipeActivity.mapPriceRatingToDisplay(null, ratings)).isEmpty()
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("  ", ratings)).isEmpty()
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("1", ratings)).isEqualTo("Éco")
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("Éco", ratings)).isEqualTo("Éco")
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("Eco", ratings)).isEqualTo("Éco")
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("Bon marché", ratings)).isEqualTo("Éco")
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("2", ratings)).isEqualTo("Moyen")
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("Moyen", ratings)).isEqualTo("Moyen")
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("Medium", ratings)).isEqualTo("Moyen")
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("Coût moyen", ratings)).isEqualTo("Moyen")
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("3", ratings)).isEqualTo("Cher")
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("Cher", ratings)).isEqualTo("Cher")
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("High", ratings)).isEqualTo("Cher")
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("Assez cher", ratings)).isEqualTo("Cher")
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("Custom", ratings)).isEqualTo("Custom")

        val emptyRatings = emptyArray<String>()
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("1", emptyRatings)).isEmpty()
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("2", emptyRatings)).isEmpty()
        assertThat(EditRecipeActivity.mapPriceRatingToDisplay("3", emptyRatings)).isEmpty()

        assertThat(EditRecipeActivity.mapDisplayToPriceRating(null, ratings)).isNull()
        assertThat(EditRecipeActivity.mapDisplayToPriceRating(" ", ratings)).isNull()
        assertThat(EditRecipeActivity.mapDisplayToPriceRating("éco", ratings)).isEqualTo("1")
        assertThat(EditRecipeActivity.mapDisplayToPriceRating("Moyen", ratings)).isEqualTo("2")
        assertThat(EditRecipeActivity.mapDisplayToPriceRating("CHER", ratings)).isEqualTo("3")
        assertThat(EditRecipeActivity.mapDisplayToPriceRating("Luxe", ratings)).isEqualTo("Luxe")
    }

    @Test
    fun buildSupplementalInfo_andIsRemoteHttpUri_coverAllBranches() {
        assertThat(EditRecipeActivity.buildSupplementalInfo(null, null)).isNull()
        assertThat(EditRecipeActivity.buildSupplementalInfo("  ", " ")).isNull()
        assertThat(EditRecipeActivity.buildSupplementalInfo("4", null)).isEqualTo("4")
        assertThat(EditRecipeActivity.buildSupplementalInfo(null, "350")).isEqualTo("350 kcal")
        assertThat(EditRecipeActivity.buildSupplementalInfo("4", "350")).isEqualTo("4 • 350 kcal")

        assertThat(EditRecipeActivity.isRemoteHttpUri("http")).isTrue()
        assertThat(EditRecipeActivity.isRemoteHttpUri("HTTPS")).isTrue()
        assertThat(EditRecipeActivity.isRemoteHttpUri("content")).isFalse()
        assertThat(EditRecipeActivity.isRemoteHttpUri(null)).isFalse()
    }

    @Test
    fun extractUrlFromSource_returnsUrlOrNull() {
        assertThat(EditRecipeActivity.extractUrlFromSource(null)).isNull()
        assertThat(EditRecipeActivity.extractUrlFromSource("   ")).isNull()
        assertThat(EditRecipeActivity.extractUrlFromSource("Livre de cuisine")).isNull()
        assertThat(EditRecipeActivity.extractUrlFromSource("Marmiton https://example.org/tarte fin"))
            .isEqualTo("https://example.org/tarte")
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
        assertThat(savedInternalUri.toString()).startsWith("file://")
        assertThat(savedInternalUri.toString()).contains("recipe_images")
        expectedFile.delete()
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun testDisplayFormatting_BeautifiesLegacyCuillerOeufAndEllipsis() {
        assertThat(EditRecipeActivity.formatInstructionsForDisplay(null)).isEmpty()
        assertThat(EditRecipeActivity.formatInstructionsForDisplay("")).isEmpty()
        assertThat(
            EditRecipeActivity.formatInstructionsForDisplay(
                "Ajoutez 3 cuillers à soupe de marmelade...\nBattez 2 oeufs avec une cuiller à café…"
            )
        ).isEqualTo(
            "Ajoutez 3 cuillères à soupe de marmelade\nBattez 2 œufs avec une cuillère à café"
        )

        val blankSupplemental = RecipeIngredient(
            recipeId = 1L,
            ingredientName = "sucre",
            quantityRequired = 100.0,
            unit = "g",
            supplementalInfo = "   "
        )
        assertThat(EditRecipeActivity.formatIngredientForDisplay(blankSupplemental))
            .isEqualTo("100 g de sucre")

        val legacyIng = RecipeIngredient(
            recipeId = 1L,
            ingredientName = "sirop d'orgeat…",
            quantityRequired = 4.0,
            unit = "cuillers à café",
            supplementalInfo = null
        )
        assertThat(EditRecipeActivity.formatIngredientForDisplay(legacyIng))
            .isEqualTo("4 cuillères à café de sirop d'orgeat")

        val anisIng = RecipeIngredient(
            recipeId = 1L,
            ingredientName = "anis vert en poudre",
            quantityRequired = 1.0,
            unit = "cuillère à café",
            supplementalInfo = null
        )
        assertThat(EditRecipeActivity.formatIngredientForDisplay(anisIng))
            .isEqualTo("1 cuillère à café d'anis vert en poudre")

        val haricotsIng = RecipeIngredient(
            recipeId = 1L,
            ingredientName = "haricots verts",
            quantityRequired = 200.0,
            unit = "g",
            supplementalInfo = null
        )
        assertThat(EditRecipeActivity.formatIngredientForDisplay(haricotsIng))
            .isEqualTo("200 g de haricots verts")

        val legacyOeuf = RecipeIngredient(
            recipeId = 1L,
            ingredientName = "Oeufs",
            quantityRequired = 2.5,
            unit = null,
            supplementalInfo = "frais..."
        )
        assertThat(EditRecipeActivity.formatIngredientForDisplay(legacyOeuf))
            .isEqualTo("2.5 œufs (frais)")

        val legacyPanisse = RecipeIngredient(
            recipeId = 1L,
            ingredientName = "Prendre 240 g de farine de pois chiches",
            quantityRequired = null,
            unit = null,
            supplementalInfo = null
        )
        assertThat(EditRecipeActivity.formatIngredientForDisplay(legacyPanisse))
            .isEqualTo("240 g de farine de pois chiches")

        val noQtyIng = RecipeIngredient(
            recipeId = 1L,
            ingredientName = "sel",
            quantityRequired = null,
            unit = null,
            supplementalInfo = null
        )
        assertThat(EditRecipeActivity.formatIngredientForDisplay(noQtyIng)).isEqualTo("sel")
    }
}
