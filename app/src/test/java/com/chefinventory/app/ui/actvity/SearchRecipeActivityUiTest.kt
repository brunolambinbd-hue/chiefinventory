package com.chefinventory.app.ui.actvity

import android.content.Context
import android.os.Looper
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.dao.RecipeWithIngredients
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.repo.IngredientRepository
import com.chefinventory.app.repo.RecipeRepository
import com.chefinventory.app.utils.TraceMessages
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import com.parabd.lib.traceability.utils.BreadcrumbManager
import com.parabd.lib.traceability.utils.LogManager
import com.parabd.lib.traceability.utils.TdoAssertions
import com.parabd.lib.traceability.utils.TraceConstants
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Tests UI locaux (Robolectric) de [SearchRecipeActivity] :
 * edge-to-edge (jour/nuit), localisation FR/EN, filtrage par titre/ingrédient,
 * état « Aucune recette trouvée », clic résultat -> [EditRecipeActivity], flèche retour et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class SearchRecipeActivityUiTest {

    private lateinit var app: ChefInventoryApplication
    private lateinit var context: Context
    private lateinit var recipesWithIngrLive: MutableLiveData<List<RecipeWithIngredients>>

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = false
        app = ApplicationProvider.getApplicationContext()
        context = app
        context.setTheme(R.style.Theme_ChefInventory)

        recipesWithIngrLive = MutableLiveData(emptyList())
        val mockRecipeRepo = mock<RecipeRepository>()
        val mockIngrRepo = mock<IngredientRepository>()
        whenever(mockRecipeRepo.getAllRecipesWithIngredientsLiveData()).thenReturn(recipesWithIngrLive)
        whenever(mockIngrRepo.getAll()).thenReturn(MutableLiveData<List<Ingredient>>(emptyList()))

        app.recipeRepository = mockRecipeRepo
        app.ingredientRepository = mockIngrRepo
    }

    @After
    fun tearDown() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = null
        app.resetRepositories()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun searchByTitleAndIngredient_togglesEmptyStateOpensRecipeAndAppliesInsets() {
        val crepes = RecipeWithIngredients(
            recipe = Recipe(id = 15L, title = "Crêpes"),
            ingredients = listOf(RecipeIngredient(recipeId = 15L, ingredientName = "Farine"))
        )
        val gratin = RecipeWithIngredients(
            recipe = Recipe(id = 16L, title = "Gratin dauphinois"),
            ingredients = listOf(RecipeIngredient(recipeId = 16L, ingredientName = "Crème fraîche"))
        )
        recipesWithIngrLive.value = listOf(crepes, gratin)

        val controller = Robolectric.buildActivity(
            SearchRecipeActivity::class.java,
            SearchRecipeActivity.createIntent(context)
        ).create().start().resume()
        try {
            val activity = controller.get()

            // Edge-to-Edge & barre système claire
            val rootView = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            assertThat(rootView.fitsSystemWindows).isTrue()

            val simulatedInsets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(8, 96, 12, 128))
                .build()
            ViewCompat.dispatchApplyWindowInsets(rootView, simulatedInsets)
            assertThat(rootView.paddingLeft).isEqualTo(8)
            assertThat(rootView.paddingTop).isEqualTo(96)
            assertThat(rootView.paddingRight).isEqualTo(12)
            assertThat(rootView.paddingBottom).isEqualTo(128)

            val insetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            assertThat(insetsController.isAppearanceLightStatusBars).isTrue()
            assertThat(insetsController.isAppearanceLightNavigationBars).isTrue()

            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo(activity.getString(R.string.search_recipe_title))
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.SearchRecipe.SCREEN_OPENED
            )

            val etSearch = activity.findViewById<TextInputEditText>(R.id.et_search_stock)
            val rv = activity.findViewById<RecyclerView>(R.id.rv_search_results)
            val tvNoResults = activity.findViewById<TextView>(R.id.tv_no_results)

            // Requête vide au départ -> 0 résultat et tvNoResults caché
            awaitAdapterCount(rv, 0)
            assertThat(tvNoResults.visibility).isEqualTo(View.GONE)

            // Recherche par ingrédient sans accent ("creme") -> trouve Gratin dauphinois
            etSearch.setText("creme")
            awaitAdapterCount(rv, 1)
            assertThat(tvNoResults.visibility).isEqualTo(View.GONE)

            // Clic sur le résultat -> ouvre EditRecipeActivity avec EXTRA_RECIPE_ID = 16L
            rv.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            )
            rv.layout(0, 0, 1080, 1920)
            BreadcrumbManager.clear()
            rv.findViewHolderForAdapterPosition(0)!!.itemView.performClick()

            val editIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(editIntent?.component?.className).isEqualTo(EditRecipeActivity::class.java.name)
            assertThat(editIntent?.getLongExtra(EditRecipeActivity.EXTRA_RECIPE_ID, -1L)).isEqualTo(16L)
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.SearchRecipe.openingRecipe(16L)
            )

            // Recherche sans résultat -> affiche tvNoResults
            etSearch.setText("introuvable")
            awaitAdapterCount(rv, 0)
            assertThat(tvNoResults.visibility).isEqualTo(View.VISIBLE)

            // Effacement / null -> masque tvNoResults
            activity.onSearchQueryChanged(null)
            assertThat(tvNoResults.visibility).isEqualTo(View.GONE)

            // Tolérance null sur LiveData
            recipesWithIngrLive.value = null
            awaitAdapterCount(rv, 0)

            // Menu Up / item inconnu
            val otherItem = mock<MenuItem>().apply { whenever(itemId).thenReturn(9999) }
            assertThat(activity.onOptionsItemSelected(otherItem)).isFalse()
            assertThat(activity.isFinishing).isFalse()

            val homeItem = mock<MenuItem>().apply { whenever(itemId).thenReturn(android.R.id.home) }
            assertThat(activity.onOptionsItemSelected(homeItem)).isTrue()
            assertThat(activity.isFinishing).isTrue()
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(qualifiers = "en")
    fun englishLocalization_usesEnglishTitleHintAndNoResults() {
        val controller = Robolectric.buildActivity(SearchRecipeActivity::class.java)
            .create().start().resume()
        try {
            val activity = controller.get()
            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo("🔍 What to Cook (by My Recipes)?")
            assertThat(activity.findViewById<TextInputLayout>(R.id.til_search_ingredients).hint.toString())
                .isEqualTo("Search a recipe or an ingredient…")
            assertThat(activity.findViewById<TextView>(R.id.tv_no_results).text.toString())
                .isEqualTo("No recipes found")
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(qualifiers = "fr-night")
    fun nightMode_disablesLightSystemBarIcons() {
        val controller = Robolectric.buildActivity(SearchRecipeActivity::class.java)
            .create().start().resume()
        try {
            val activity = controller.get()
            val insetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            assertThat(insetsController.isAppearanceLightStatusBars).isFalse()
            assertThat(insetsController.isAppearanceLightNavigationBars).isFalse()
        } finally {
            controller.destroy()
        }
    }

    private fun awaitAdapterCount(rv: RecyclerView, expected: Int) {
        val deadline = System.currentTimeMillis() + 2_000L
        while (rv.adapter?.itemCount != expected && System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertThat(rv.adapter?.itemCount).isEqualTo(expected)
    }
}
