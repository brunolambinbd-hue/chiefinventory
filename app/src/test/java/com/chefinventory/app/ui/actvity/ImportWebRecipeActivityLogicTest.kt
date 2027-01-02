package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.utils.WebRecipeImporter
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires purs des helpers `internal` / `companion object` de [ImportWebRecipeActivity] :
 * extraction d'URL partagée (`REQ-4.7.1.2`), filtrage `ACTION_SEND`, formatage de l'aperçu
 * et construction d'entité [com.chefinventory.app.model.Recipe].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImportWebRecipeActivityLogicTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun createIntent_targetsImportWebRecipeActivity() {
        val intent = ImportWebRecipeActivity.createIntent(context)
        assertThat(intent.component?.className).isEqualTo(ImportWebRecipeActivity::class.java.name)
    }

    @Test
    fun extractUrlFromSharedText_extractsUrlsAndFallsBackToTrimmedText() {
        val marmiton = "Regarde cette recette gourmande : https://www.marmiton.org/recettes/recette_tarte-aux-chicons_12345.aspx ! C'est trop bon."
        assertThat(ImportWebRecipeActivity.extractUrlFromSharedText(marmiton))
            .isEqualTo("https://www.marmiton.org/recettes/recette_tarte-aux-chicons_12345.aspx")

        val raw = "https://www.750g.com/goulash-hongrois-r99.htm"
        assertThat(ImportWebRecipeActivity.extractUrlFromSharedText(raw))
            .isEqualTo(raw)

        assertThat(ImportWebRecipeActivity.extractUrlFromSharedText("   texte sans url   "))
            .isEqualTo("texte sans url")
    }

    @Test
    fun extractSharedUrlFromIntent_validatesActionTypeAndNonBlankText() {
        assertThat(ImportWebRecipeActivity.extractSharedUrlFromIntent(null)).isNull()

        val wrongAction = Intent(Intent.ACTION_VIEW).apply { type = "text/plain" }
        assertThat(ImportWebRecipeActivity.extractSharedUrlFromIntent(wrongAction)).isNull()

        val wrongType = Intent(Intent.ACTION_SEND).apply {
            type = "image/jpeg"
            putExtra(Intent.EXTRA_TEXT, "https://example.org/r")
        }
        assertThat(ImportWebRecipeActivity.extractSharedUrlFromIntent(wrongType)).isNull()

        val missingExtra = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
        }
        assertThat(ImportWebRecipeActivity.extractSharedUrlFromIntent(missingExtra)).isNull()

        val blankExtra = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "   ")
        }
        assertThat(ImportWebRecipeActivity.extractSharedUrlFromIntent(blankExtra)).isNull()

        val validShare = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Super recette : https://example.org/tarte")
        }
        assertThat(ImportWebRecipeActivity.extractSharedUrlFromIntent(validShare))
            .isEqualTo("https://example.org/tarte")
    }

    @Test
    fun formatPreviewHelpers_formatPopulatedAndEmptyStates() {
        assertThat(
            ImportWebRecipeActivity.formatPreviewMetadata("Catégorie : Plat", null, "Cuisson : 30 min", "  ")
        ).isEqualTo("Catégorie : Plat | Cuisson : 30 min")
        assertThat(ImportWebRecipeActivity.formatPreviewMetadata(null, null, null, null)).isEmpty()

        assertThat(
            ImportWebRecipeActivity.formatPreviewIngredients(listOf("2 œufs", "100 g farine"), "Vide")
        ).isEqualTo("• 2 œufs\n• 100 g farine")
        assertThat(ImportWebRecipeActivity.formatPreviewIngredients(emptyList(), "Vide"))
            .isEqualTo("Vide")

        assertThat(
            ImportWebRecipeActivity.formatPreviewInstructions(listOf("Mélanger", "Cuire"), "Vide")
        ).isEqualTo("1. Mélanger\n\n2. Cuire")
        assertThat(ImportWebRecipeActivity.formatPreviewInstructions(emptyList(), "Vide"))
            .isEqualTo("Vide")
    }

    @Test
    fun buildRecipeEntity_mapsFieldsResolvesLocationAndHandlesFallbackTitle() {
        val locations = listOf(
            Location(id = 10L, name = "Plat principal", parentId = null, type = LocationType.RECIPE),
            Location(id = 20L, name = "Dessert", parentId = null, type = LocationType.RECIPE)
        )

        val fullResult = WebRecipeImporter.WebRecipeResult(
            title = "Tarte aux chicons",
            category = "plat principal",
            ingredients = listOf("4 chicons"),
            instructions = listOf("Nettoyer", "Cuire"),
            prepTimeMinutes = "15",
            cookTimeMinutes = "30",
            servings = "4",
            imageUrl = "https://example.org/img.jpg",
            sourceUrl = "https://example.org/tarte"
        )
        val recipe = ImportWebRecipeActivity.buildRecipeEntity(fullResult, locations, "Recette Web")
        assertThat(recipe.title).isEqualTo("Tarte aux chicons")
        assertThat(recipe.instructions).isEqualTo("Nettoyer\n\nCuire")
        assertThat(recipe.preparationTimeMinutes).isEqualTo(15)
        assertThat(recipe.cookingTimeMinutes).isEqualTo(30)
        assertThat(recipe.servings).isEqualTo(4)
        assertThat(recipe.imageUri).isEqualTo("https://example.org/img.jpg")
        assertThat(recipe.source).isEqualTo("https://example.org/tarte")
        assertThat(recipe.locationId).isEqualTo(10L)

        val minimalResult = WebRecipeImporter.WebRecipeResult(
            title = "  ",
            category = "Inconnue",
            ingredients = emptyList(),
            instructions = emptyList(),
            prepTimeMinutes = "invalid",
            cookTimeMinutes = null,
            servings = "abc",
            imageUrl = null,
            sourceUrl = "https://example.org/min"
        )
        val fallbackRecipe = ImportWebRecipeActivity.buildRecipeEntity(minimalResult, locations, "Recette Web")
        assertThat(fallbackRecipe.title).isEqualTo("Recette Web")
        assertThat(fallbackRecipe.preparationTimeMinutes).isNull()
        assertThat(fallbackRecipe.cookingTimeMinutes).isNull()
        assertThat(fallbackRecipe.servings).isNull()
        assertThat(fallbackRecipe.locationId).isNull()

        val nullTitleResult = minimalResult.copy(title = null, category = null)
        assertThat(ImportWebRecipeActivity.buildRecipeEntity(nullTitleResult, locations, "Def").title)
            .isEqualTo("Def")

        // Cas limites extractUrlFromSharedText & extractSharedUrlFromIntent
        assertThat(ImportWebRecipeActivity.extractUrlFromSharedText("  pas de lien ici  "))
            .isEqualTo("pas de lien ici")
        assertThat(ImportWebRecipeActivity.extractSharedUrlFromIntent(null)).isNull()
        val wrongTypeIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_TEXT, "https://example.org/x")
        }
        assertThat(ImportWebRecipeActivity.extractSharedUrlFromIntent(wrongTypeIntent)).isNull()
    }
}
