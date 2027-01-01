package com.chefinventory.app.ui.actvity

import android.content.Context
import android.content.Intent
import android.view.MenuItem
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.repo.RecipeRepository
import com.chefinventory.app.utils.TraceMessages
import com.google.android.material.floatingactionbutton.FloatingActionButton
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
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Tests UI locaux (Robolectric) de [RecipeListActivity] :
 * edge-to-edge (jour/nuit), modes Toutes les recettes / Catégorie / Catégorie sans nom,
 * filtrage recherche live, clic recette, clic FAB, flèche retour et breadcrumbs TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class RecipeListActivityUiTest {

    private lateinit var app: ChefInventoryApplication
    private lateinit var context: Context
    private lateinit var allRecipesLive: MutableLiveData<List<Recipe>>
    private lateinit var categoryRecipesLive: MutableLiveData<List<Recipe>>

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = false
        app = ApplicationProvider.getApplicationContext()
        context = app
        context.setTheme(R.style.Theme_ChefInventory)

        allRecipesLive = MutableLiveData(emptyList())
        categoryRecipesLive = MutableLiveData(emptyList())

        val mockRecipeRepo = mock<RecipeRepository>()
        whenever(mockRecipeRepo.allRecipes).thenReturn(allRecipesLive)
        whenever(mockRecipeRepo.getRecipesByCategory(any())).thenReturn(categoryRecipesLive)
        app.recipeRepository = mockRecipeRepo
    }

    @After
    fun tearDown() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = null
        app.resetRepositories()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun allRecipesMode_appliesInsetsDisplaysListFiltersBySearchAndOpensRecipeAndFab() {
        val tarte = Recipe(id = 11L, title = "Tarte aux pommes", instructions = "Cuire au four")
        val soupe = Recipe(id = 12L, title = "Soupe à l'oignon", instructions = "Mijoter")
        allRecipesLive.value = listOf(tarte, soupe)

        val controller = Robolectric.buildActivity(
            RecipeListActivity::class.java,
            RecipeListActivity.createAllRecipesIntent(context)
        ).create().start().resume()
        try {
            val activity = controller.get()

            // Edge-to-Edge & strings externalisées
            val rootView = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            assertThat(rootView.fitsSystemWindows).isTrue()

            val simulatedInsets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(12, 96, 16, 128))
                .build()
            ViewCompat.dispatchApplyWindowInsets(rootView, simulatedInsets)
            assertThat(rootView.paddingLeft).isEqualTo(12)
            assertThat(rootView.paddingTop).isEqualTo(96)
            assertThat(rootView.paddingRight).isEqualTo(16)
            assertThat(rootView.paddingBottom).isEqualTo(128)

            val insetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            assertThat(insetsController.isAppearanceLightStatusBars).isTrue()
            assertThat(insetsController.isAppearanceLightNavigationBars).isTrue()

            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo(activity.getString(R.string.recipe_list_title_all))
            assertThat(activity.findViewById<TextInputLayout>(R.id.til_search).hint.toString())
                .isEqualTo(activity.getString(R.string.recipe_list_search_hint))
            assertThat(activity.findViewById<FloatingActionButton>(R.id.fab_add_recipe).contentDescription.toString())
                .isEqualTo(activity.getString(R.string.recipe_list_add_description))

            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.RecipeList.screenOpened(RecipeListActivity.ALL_CATEGORIES_ID, false)
            )

            // RecyclerView affiche les 2 recettes
            val rv = activity.findViewById<RecyclerView>(R.id.rv_recipe_list)
            awaitAdapterCount(rv, 2)

            // Filtrage par recherche live
            val etSearch = activity.findViewById<TextInputEditText>(R.id.et_search_recipe)
            etSearch.setText("Tarte")
            awaitAdapterCount(rv, 1)

            // Tolérance null sur onSearchTextChanged
            activity.onSearchTextChanged(null)
            awaitAdapterCount(rv, 2)

            // Clic sur la 1re recette -> ouvre EditRecipeActivity avec EXTRA_RECIPE_ID
            rv.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(1920, android.view.View.MeasureSpec.EXACTLY)
            )
            rv.layout(0, 0, 1080, 1920)
            BreadcrumbManager.clear()
            rv.findViewHolderForAdapterPosition(0)!!.itemView.performClick()

            val editIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(editIntent?.component?.className).isEqualTo(EditRecipeActivity::class.java.name)
            assertThat(editIntent?.getLongExtra(EditRecipeActivity.EXTRA_RECIPE_ID, -1L)).isEqualTo(11L)
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.RecipeList.openingRecipe(11L)
            )

            // Clic FAB -> ouvre EditRecipeActivity en création
            BreadcrumbManager.clear()
            activity.findViewById<FloatingActionButton>(R.id.fab_add_recipe).performClick()
            val createIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(createIntent?.component?.className).isEqualTo(EditRecipeActivity::class.java.name)
            assertThat(createIntent?.hasExtra(EditRecipeActivity.EXTRA_RECIPE_ID)).isFalse()
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.RecipeList.CREATING_NEW_RECIPE
            )

            // Menu Up / inconnu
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
    @CoveredRequirement("6.1.1.9")
    fun categoryMode_displaysCategoryTitleAndCategoryRecipes() {
        categoryRecipesLive.value = listOf(Recipe(id = 30L, title = "Mousse au chocolat", locationId = 42L))

        val controller = Robolectric.buildActivity(
            RecipeListActivity::class.java,
            RecipeListActivity.createCategoryIntent(context, 42L, "Desserts")
        ).create().start().resume()
        try {
            val activity = controller.get()
            assertThat(activity.supportActionBar?.title.toString()).isEqualTo("Desserts")
            awaitAdapterCount(activity.findViewById(R.id.rv_recipe_list), 1)
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.RecipeList.screenOpened(42L, true)
            )
        } finally {
            controller.destroy()
        }
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun categoryIdWithoutName_fallsBackToAllRecipesAndEmitsBranchAlt() {
        val intent = Intent(context, RecipeListActivity::class.java).apply {
            putExtra(RecipeListActivity.EXTRA_CATEGORY_ID, 99L)
        }

        val controller = Robolectric.buildActivity(RecipeListActivity::class.java, intent)
            .create().start().resume()
        try {
            val activity = controller.get()
            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo(activity.getString(R.string.recipe_list_title_all))
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.BRANCH_ALT,
                TraceMessages.RecipeList.categoryNameMissing(99L)
            )
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(qualifiers = "fr-night")
    fun nightMode_disablesLightSystemBarIcons() {
        val controller = Robolectric.buildActivity(RecipeListActivity::class.java)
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
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertThat(rv.adapter?.itemCount).isEqualTo(expected)
    }
}
