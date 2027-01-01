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
import com.chefinventory.app.dao.RecipeCategoryInfo
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.repo.RecipeRepository
import com.chefinventory.app.utils.TraceMessages
import com.google.android.material.floatingactionbutton.FloatingActionButton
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
 * Tests UI locaux (Robolectric) de [RecipeCategoryListActivity] :
 * edge-to-edge (jour/nuit), localisation FR/EN, état vide vs liste peuplée,
 * clic catégorie -> [RecipeListActivity], clic FAB -> [LocationManagementActivity],
 * navigation retour et breadcrumbs TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class RecipeCategoryListActivityUiTest {

    private lateinit var app: ChefInventoryApplication
    private lateinit var context: Context
    private lateinit var categoriesLive: MutableLiveData<List<RecipeCategoryInfo>>

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = false
        app = ApplicationProvider.getApplicationContext()
        context = app
        context.setTheme(R.style.Theme_ChefInventory)

        categoriesLive = MutableLiveData(emptyList())
        val mockRecipeRepo = mock<RecipeRepository>()
        whenever(mockRecipeRepo.getRecipeCategoriesWithCount()).thenReturn(categoriesLive)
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
    fun emptyAndPopulatedStates_applyInsetsNavigateAndEmitBreadcrumbs() {
        val controller = Robolectric.buildActivity(
            RecipeCategoryListActivity::class.java,
            RecipeCategoryListActivity.createIntent(context)
        ).create().start().resume()
        try {
            val activity = controller.get()

            // Edge-to-Edge & strings FR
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
                .isEqualTo(activity.getString(R.string.recipe_categories_title))
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.RecipeCategoryList.SCREEN_OPENED
            )

            // État vide initial
            val rv = activity.findViewById<RecyclerView>(R.id.rv_recipe_categories)
            val tvEmpty = activity.findViewById<TextView>(R.id.tv_empty_categories)
            assertThat(tvEmpty.visibility).isEqualTo(View.VISIBLE)
            assertThat(rv.visibility).isEqualTo(View.GONE)

            // Tolérance null
            categoriesLive.value = null
            assertThat(tvEmpty.visibility).isEqualTo(View.VISIBLE)

            // Liste peuplée -> affiche le RecyclerView et masque le message vide
            categoriesLive.value = listOf(
                RecipeCategoryInfo(categoryId = 42L, categoryName = "Desserts", recipeCount = 3),
                RecipeCategoryInfo(categoryId = 43L, categoryName = "Entrées", recipeCount = 1)
            )
            awaitAdapterCount(rv, 2)
            assertThat(rv.visibility).isEqualTo(View.VISIBLE)
            assertThat(tvEmpty.visibility).isEqualTo(View.GONE)

            // Clic sur la 1re catégorie -> ouvre RecipeListActivity filtrée
            rv.measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
            )
            rv.layout(0, 0, 1080, 1920)
            BreadcrumbManager.clear()
            rv.findViewHolderForAdapterPosition(0)!!.itemView.performClick()

            val listIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(listIntent?.component?.className).isEqualTo(RecipeListActivity::class.java.name)
            assertThat(listIntent?.getLongExtra(RecipeListActivity.EXTRA_CATEGORY_ID, -1L)).isEqualTo(42L)
            assertThat(listIntent?.getStringExtra(RecipeListActivity.EXTRA_CATEGORY_NAME)).isEqualTo("Desserts")
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.RecipeCategoryList.openingCategory(42L, "Desserts")
            )

            // Clic sur le FAB -> ouvre LocationManagementActivity en mode RECIPE
            BreadcrumbManager.clear()
            activity.findViewById<FloatingActionButton>(R.id.fab_manage_categories).performClick()
            val manageIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(manageIntent?.component?.className).isEqualTo(LocationManagementActivity::class.java.name)
            assertThat(manageIntent?.getIntExtra(LocationManagementActivity.EXTRA_LOCATION_TYPE, -1))
                .isEqualTo(LocationType.RECIPE.ordinal)
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.RecipeCategoryList.OPENING_CATEGORY_MANAGEMENT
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
    @Config(qualifiers = "en")
    fun englishLocalization_usesEnglishTitleEmptyTextAndFabDescription() {
        val controller = Robolectric.buildActivity(RecipeCategoryListActivity::class.java)
            .create().start().resume()
        try {
            val activity = controller.get()
            assertThat(activity.supportActionBar?.title.toString()).isEqualTo("Recipe Types")
            assertThat(activity.findViewById<TextView>(R.id.tv_empty_categories).text.toString())
                .contains("No recipe types defined yet")
            assertThat(activity.findViewById<FloatingActionButton>(R.id.fab_manage_categories).contentDescription.toString())
                .isEqualTo("Manage recipe types")
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(qualifiers = "fr-night")
    fun nightMode_disablesLightSystemBarIcons() {
        val controller = Robolectric.buildActivity(RecipeCategoryListActivity::class.java)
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
