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

    /**
     * Non-régression : vérifie qu'une recette enregistrée en base avec l'ancienne chaîne littérale
     * `imageUri = "null"` n'affiche aucun Toast d'erreur d'accès image et masque `ivRecipe`.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testUpdateUi_WithLiteralNullImageUri_HidesImageViewWithoutErrorToast() {
        val activity = org.robolectric.Robolectric.buildActivity(EditRecipeActivity::class.java)
            .create()
            .get()

        val legacyRecipe = com.chefinventory.app.model.Recipe(
            id = 42L,
            title = "Taboulé exotique",
            instructions = "Mélanger",
            imageUri = "null"
        )
        val updateUiMethod = EditRecipeActivity::class.java.getDeclaredMethod(
            "updateUI",
            com.chefinventory.app.model.Recipe::class.java
        )
        updateUiMethod.isAccessible = true
        updateUiMethod.invoke(activity, legacyRecipe)

        val ivRecipe = activity.findViewById<android.widget.ImageView>(R.id.iv_recipe)
        assertThat(ivRecipe.visibility).isEqualTo(android.view.View.GONE)
        assertThat(org.robolectric.shadows.ShadowToast.getTextOfLatestToast()).isNull()
    }

    /**
     * Vérifie que [EditRecipeActivity.formatInstructionsForDisplay] et
     * [EditRecipeActivity.formatIngredientForDisplay] harmonisent aussi les données legacy Room
     * (`cuiller(s)` → `cuillère(s)`, `oeuf(s)` → `œuf(s)`, suppression des `...`/`…` terminaux).
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testDisplayFormatting_BeautifiesLegacyCuillerOeufAndEllipsis() {
        assertThat(EditRecipeActivity.formatInstructionsForDisplay(null)).isEmpty()
        assertThat(
            EditRecipeActivity.formatInstructionsForDisplay(
                "Ajoutez 3 cuillers à soupe de marmelade...\nBattez 2 oeufs avec une cuiller à café…"
            )
        ).isEqualTo(
            "Ajoutez 3 cuillères à soupe de marmelade\nBattez 2 œufs avec une cuillère à café"
        )

        val legacyIng = com.chefinventory.app.model.RecipeIngredient(
            recipeId = 1L,
            ingredientName = "sirop d'orgeat…",
            quantityRequired = 4.0,
            unit = "cuillers à café",
            supplementalInfo = null
        )
        assertThat(EditRecipeActivity.formatIngredientForDisplay(legacyIng))
            .isEqualTo("4 cuillères à café de sirop d'orgeat")

        val anisIng = com.chefinventory.app.model.RecipeIngredient(
            recipeId = 1L,
            ingredientName = "anis vert en poudre",
            quantityRequired = 1.0,
            unit = "cuillère à café",
            supplementalInfo = null
        )
        assertThat(EditRecipeActivity.formatIngredientForDisplay(anisIng))
            .isEqualTo("1 cuillère à café d'anis vert en poudre")

        val haricotsIng = com.chefinventory.app.model.RecipeIngredient(
            recipeId = 1L,
            ingredientName = "haricots verts",
            quantityRequired = 200.0,
            unit = "g",
            supplementalInfo = null
        )
        assertThat(EditRecipeActivity.formatIngredientForDisplay(haricotsIng))
            .isEqualTo("200 g de haricots verts")

        val legacyOeuf = com.chefinventory.app.model.RecipeIngredient(
            recipeId = 1L,
            ingredientName = "Oeufs",
            quantityRequired = 2.5,
            unit = null,
            supplementalInfo = "frais..."
        )
        assertThat(EditRecipeActivity.formatIngredientForDisplay(legacyOeuf))
            .isEqualTo("2.5 œufs (frais)")

        val legacyPanisse = com.chefinventory.app.model.RecipeIngredient(
            recipeId = 1L,
            ingredientName = "Prendre 240 g de farine de pois chiches",
            quantityRequired = null,
            unit = null,
            supplementalInfo = null
        )
        assertThat(EditRecipeActivity.formatIngredientForDisplay(legacyPanisse))
            .isEqualTo("240 g de farine de pois chiches")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testApplyFormattedIngredientsToUi_ShowsStockLegendAndPreservesCursorSelection() {
        val controller = org.robolectric.Robolectric.buildActivity(EditRecipeActivity::class.java).create()
        try {
            val activity = controller.get()
            val etIngredients = activity.findViewById<android.widget.EditText>(R.id.et_ingredients)
            val tvLegend = activity.findViewById<android.widget.TextView>(R.id.tv_ingredient_stock_legend)

            assertThat(tvLegend.visibility).isEqualTo(android.view.View.GONE)

            val rawText = "25 cl de lait\n10 feuilles de basilic"
            etIngredients.setText(rawText)
            etIngredients.setSelection(6, 12)

            val vocab = com.chefinventory.app.utils.OcrVocabularyLoader.loadFromProjectResources()
            val formatted = com.chefinventory.app.utils.OcrIngredientSpannableFormatter.formatIngredientHyperlinks(
                context = activity,
                fullText = rawText,
                vocabulary = vocab,
                offTaxonomyList = listOf("lait", "basilic")
            )
            activity.applyFormattedIngredientsToUi(formatted)

            assertThat(etIngredients.text.toString()).isEqualTo(rawText)
            assertThat(etIngredients.selectionStart).isEqualTo(6)
            assertThat(etIngredients.selectionEnd).isEqualTo(12)
            assertThat(tvLegend.visibility).isEqualTo(android.view.View.VISIBLE)
            assertThat(tvLegend.text.toString()).isNotEmpty()

            // Texte vide -> masque la légende
            activity.applyFormattedIngredientsToUi("")
            assertThat(tvLegend.visibility).isEqualTo(android.view.View.GONE)
        } finally {
            controller.destroy()
        }
    }
}
