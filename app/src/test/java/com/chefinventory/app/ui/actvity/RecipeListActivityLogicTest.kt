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
 * Tests de logique pure (`companion object`) de [RecipeListActivity] :
 * builders d'Intent et résolution de la catégorie active / titre de barre d'action.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeListActivityLogicTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun createIntents_configureAllAndCategoryModes() {
        val allIntent = RecipeListActivity.createAllRecipesIntent(context)
        assertThat(allIntent.component?.className).isEqualTo(RecipeListActivity::class.java.name)
        assertThat(allIntent.getLongExtra(RecipeListActivity.EXTRA_CATEGORY_ID, RecipeListActivity.ALL_CATEGORIES_ID))
            .isEqualTo(RecipeListActivity.ALL_CATEGORIES_ID)
        assertThat(allIntent.getStringExtra(RecipeListActivity.EXTRA_CATEGORY_NAME)).isNull()

        val catIntent = RecipeListActivity.createCategoryIntent(context, 42L, "Desserts")
        assertThat(catIntent.component?.className).isEqualTo(RecipeListActivity::class.java.name)
        assertThat(catIntent.getLongExtra(RecipeListActivity.EXTRA_CATEGORY_ID, -1L)).isEqualTo(42L)
        assertThat(catIntent.getStringExtra(RecipeListActivity.EXTRA_CATEGORY_NAME)).isEqualTo("Desserts")
    }

    @Test
    fun resolveEffectiveCategoryIdAndHeaderTitle_coverAllCombinations() {
        assertThat(RecipeListActivity.resolveEffectiveCategoryId(42L, "Desserts")).isEqualTo(42L)
        assertThat(RecipeListActivity.resolveEffectiveCategoryId(42L, null))
            .isEqualTo(RecipeListActivity.ALL_CATEGORIES_ID)
        assertThat(RecipeListActivity.resolveEffectiveCategoryId(42L, "   "))
            .isEqualTo(RecipeListActivity.ALL_CATEGORIES_ID)
        assertThat(RecipeListActivity.resolveEffectiveCategoryId(RecipeListActivity.ALL_CATEGORIES_ID, "Desserts"))
            .isEqualTo(RecipeListActivity.ALL_CATEGORIES_ID)

        assertThat(RecipeListActivity.resolveHeaderTitle(42L, " Desserts ", "Toutes")).isEqualTo("Desserts")
        assertThat(RecipeListActivity.resolveHeaderTitle(42L, null, "Toutes")).isEqualTo("Toutes")
        assertThat(RecipeListActivity.resolveHeaderTitle(42L, "", "Toutes")).isEqualTo("Toutes")
        assertThat(RecipeListActivity.resolveHeaderTitle(RecipeListActivity.ALL_CATEGORIES_ID, "Desserts", "Toutes"))
            .isEqualTo("Toutes")
    }
}
