package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.dao.RecipeWithIngredients
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests de logique pure (`companion object`) de [SearchRecipeActivity] :
 * builder d'Intent et filtrage insensible aux accents sur titres et ingrédients.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SearchRecipeActivityLogicTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun createIntent_targetsSearchRecipeActivity() {
        val intent = SearchRecipeActivity.createIntent(context)
        assertThat(intent.component?.className).isEqualTo(SearchRecipeActivity::class.java.name)
    }

    @Test
    fun filterRecipesByQuery_matchesAccentsTitlesAndIngredientsAndReturnsEmptyOnBlank() {
        val crepes = RecipeWithIngredients(
            recipe = Recipe(id = 1L, title = "Crêpes suzette"),
            ingredients = listOf(
                RecipeIngredient(recipeId = 1L, ingredientName = "Farine de blé"),
                RecipeIngredient(recipeId = 1L, ingredientName = "Lait entier")
            )
        )
        val gratin = RecipeWithIngredients(
            recipe = Recipe(id = 2L, title = "Gratin dauphinois"),
            ingredients = listOf(
                RecipeIngredient(recipeId = 2L, ingredientName = "Pommes de terre"),
                RecipeIngredient(recipeId = 2L, ingredientName = "Crème fraîche")
            )
        )
        val all = listOf(crepes, gratin)

        // Vide / null / espaces -> liste vide
        assertThat(SearchRecipeActivity.filterRecipesByQuery(all, null)).isEmpty()
        assertThat(SearchRecipeActivity.filterRecipesByQuery(all, "")).isEmpty()
        assertThat(SearchRecipeActivity.filterRecipesByQuery(all, "   ")).isEmpty()

        // Recherche insensible aux accents sur le titre
        assertThat(SearchRecipeActivity.filterRecipesByQuery(all, "crepes").map { it.id })
            .containsExactly(1L)

        // Recherche insensible aux accents sur un ingrédient
        assertThat(SearchRecipeActivity.filterRecipesByQuery(all, "creme fraiche").map { it.id })
            .containsExactly(2L)

        // Aucun résultat
        assertThat(SearchRecipeActivity.filterRecipesByQuery(all, "saumon")).isEmpty()
    }
}
