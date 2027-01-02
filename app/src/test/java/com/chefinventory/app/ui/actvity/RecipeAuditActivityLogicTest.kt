package com.chefinventory.app.ui.actvity

import android.content.Context
import android.text.TextPaint
import android.text.style.ClickableSpan
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.dao.RecipeWithIngredients
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.utils.RecipeAuditReport
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires purs des sous-fonctions `internal` non-UI de [RecipeAuditActivity] :
 * constructeurs d'Intents, calcul du score de santé, formatage du rapport copiable et spans cliquables.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeAuditActivityLogicTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun createIntent_targetsRecipeAuditActivity() {
        val intent = RecipeAuditActivity.createIntent(context)
        assertThat(intent.component?.className).isEqualTo(RecipeAuditActivity::class.java.name)
    }

    @Test
    fun createEditRecipeIntent_targetsEditRecipeActivityWithRecipeId() {
        val intent = RecipeAuditActivity.createEditRecipeIntent(context, 42L)
        assertThat(intent.component?.className).isEqualTo(EditRecipeActivity::class.java.name)
        assertThat(intent.getLongExtra(EditRecipeActivity.EXTRA_RECIPE_ID, -1L)).isEqualTo(42L)
    }

    @Test
    fun computeHealthPercentage_handlesZeroPartialAndFullScores() {
        assertThat(RecipeAuditActivity.computeHealthPercentage(0, 0)).isEqualTo(100)
        assertThat(RecipeAuditActivity.computeHealthPercentage(0, 5)).isEqualTo(0)
        assertThat(RecipeAuditActivity.computeHealthPercentage(8, 10)).isEqualTo(80)
        assertThat(RecipeAuditActivity.computeHealthPercentage(5, 5)).isEqualTo(100)
    }

    @Test
    fun formatAuditReportText_formatsEmptyAndPopulatedSections() {
        val labels = AuditReportLabels(
            banner = "=== BANNER ===",
            healthLine = "Santé globale : 1 / 2 (50%)",
            missingIngredientsHeader = "Sans ingrédients :",
            missingInstructionsHeader = "Sans instructions :",
            missingCategoriesHeader = "Sans catégorie :",
            noneLine = "• Aucune"
        )

        val emptyReport = RecipeAuditReport(
            totalRecipes = 0,
            validRecipesCount = 0,
            missingIngredientsList = emptyList(),
            missingInstructionsList = emptyList(),
            missingCategoryList = emptyList(),
            drinkRecipesList = emptyList(),
            sideRecipesList = emptyList()
        )
        val emptyText = RecipeAuditActivity.formatAuditReportText(emptyReport, labels)
        assertThat(emptyText).contains("=== BANNER ===")
        assertThat(emptyText).contains("Santé globale : 1 / 2 (50%)")
        assertThat(emptyText.split("• Aucune").size - 1).isEqualTo(3)

        val recipeNoIngr = RecipeWithIngredients(Recipe(id = 1L, title = "Soupe vide"), emptyList())
        val recipeNoInst = RecipeWithIngredients(Recipe(id = 2L, title = "Tarte sans étape"), emptyList())
        val recipeNoCat = RecipeWithIngredients(Recipe(id = 3L, title = "Recette secrète"), emptyList())
        val populatedReport = RecipeAuditReport(
            totalRecipes = 3,
            validRecipesCount = 0,
            missingIngredientsList = listOf(recipeNoIngr),
            missingInstructionsList = listOf(recipeNoInst),
            missingCategoryList = listOf(recipeNoCat),
            drinkRecipesList = emptyList(),
            sideRecipesList = emptyList()
        )

        val populatedText = RecipeAuditActivity.formatAuditReportText(populatedReport, labels)
        assertThat(populatedText).contains("• Soupe vide")
        assertThat(populatedText).contains("• Tarte sans étape")
        assertThat(populatedText).contains("• Recette secrète")
        assertThat(populatedText).doesNotContain("• Aucune")
    }

    @Test
    fun buildClickableSpannable_createsUnderlinedClickableSpansPerRecipe() {
        val items = listOf(
            RecipeWithIngredients(Recipe(id = 10L, title = "Soupe à l'ail"), emptyList()),
            RecipeWithIngredients(Recipe(id = 20L, title = "Tarte tatin"), emptyList())
        )
        val clickedIds = mutableListOf<Long>()

        val spannable = RecipeAuditActivity.buildClickableSpannable(items) { id ->
            clickedIds.add(id)
        }

        assertThat(spannable.toString()).isEqualTo("• Soupe à l'ail\n• Tarte tatin")

        val spans = spannable.getSpans(0, spannable.length, ClickableSpan::class.java)
        assertThat(spans).hasLength(2)

        val dummyView = View(context)
        spans[0].onClick(dummyView)
        spans[1].onClick(dummyView)
        assertThat(clickedIds).containsExactly(10L, 20L).inOrder()

        val paint = TextPaint()
        paint.isUnderlineText = false
        spans[0].updateDrawState(paint)
        assertThat(paint.isUnderlineText).isTrue()
    }
}
