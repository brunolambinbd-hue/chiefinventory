package com.chefinventory.app.ui.actvity

import android.content.Context
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.SearchView
import androidx.core.content.ContextCompat
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.dao.IngredientDao
import com.chefinventory.app.dao.OpenFoodFactsDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.chefinventory.app.repository.OpenFoodFactsRepository
import com.chefinventory.app.ui.adapter.OpenFoodFactsCatalogAdapter
import com.chefinventory.app.utils.TraceMessages
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.chip.Chip
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.utils.BreadcrumbManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * Tests UI Robolectric de [OpenFoodFactsCatalogActivity] :
 * insets Edge-to-Edge (clair/sombre), barre d'outils, chargement catalogue, chips de catégories,
 * index alphabétique A-Z, recherche `SearchView`, navigation fiche produit, import garde-manger
 * et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenFoodFactsCatalogActivityUiTest {

    private lateinit var context: Context
    private lateinit var mockDb: AppDatabase
    private lateinit var mockOffDao: OpenFoodFactsDao
    private lateinit var mockIngredientDao: IngredientDao

    private val sampleItems = listOf(
        OpenFoodFactsTaxonomy(
            id = 10L,
            cleanName = "tomates cerises",
            category = "Fruits & Légumes",
            categoryCode = 1,
            synonyms = "tomate cerise"
        ),
        OpenFoodFactsTaxonomy(
            id = 20L,
            cleanName = "beurre doux",
            category = "Produits Laitiers & Crémerie",
            categoryCode = 2
        )
    )

    private var recordedQueries = mutableListOf<Pair<Int, String?>>()
    private var insertedIngredients = mutableListOf<Ingredient>()

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        ShadowToast.reset()
        recordedQueries.clear()
        insertedIngredients.clear()

        context = ApplicationProvider.getApplicationContext()
        OpenFoodFactsTaxonomyLoader.saveStoredSeedVersion(
            context,
            OpenFoodFactsTaxonomyLoader.CURRENT_TAXONOMY_SEED_VERSION
        )

        mockDb = mock(AppDatabase::class.java)
        mockOffDao = mock(OpenFoodFactsDao::class.java)
        mockIngredientDao = mock(IngredientDao::class.java)
        whenever(mockDb.openFoodFactsDao()).thenReturn(mockOffDao)
        whenever(mockDb.ingredientDao()).thenReturn(mockIngredientDao)

        runBlocking {
            whenever(mockOffDao.getTaxonomyCount()).thenReturn(200)
            whenever(mockOffDao.getSynonymsCount()).thenReturn(200)
            whenever(mockOffDao.getCanonicalIdCount()).thenReturn(200)
            whenever(mockOffDao.getTaxonomyByCodePaged(any(), anyOrNull(), any(), any())).thenAnswer { invocation ->
                val categoryCode = invocation.getArgument<Int>(0)
                val query = invocation.getArgument<String?>(1)
                recordedQueries.add(categoryCode to query)
                sampleItems.filter { item ->
                    (categoryCode == 0 || item.categoryCode == categoryCode) &&
                        (query.isNullOrBlank() || item.cleanName.contains(query.replace("%", ""), ignoreCase = true))
                }
            }
            whenever(mockIngredientDao.insert(any())).thenAnswer { invocation ->
                insertedIngredients.add(invocation.getArgument(0))
                1L
            }
        }

        AppDatabase.setInstanceForTesting(mockDb)
    }

    @After
    fun tearDown() {
        OpenFoodFactsRepository.clearStaticCache()
        AppDatabase.closeInstance()
        BreadcrumbManager.clear()
    }

    @Test
    fun onCreate_lightModeAppliesInsetsToolbarAndLoadsCatalog() {
        val controller = Robolectric.buildActivity(OpenFoodFactsCatalogActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val rootView = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            assertThat(rootView.fitsSystemWindows).isTrue()

            val insets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(8, 96, 12, 128))
                .build()
            ViewCompat.dispatchApplyWindowInsets(rootView, insets)

            assertThat(rootView.paddingLeft).isEqualTo(8)
            assertThat(rootView.paddingTop).isEqualTo(96)
            assertThat(rootView.paddingRight).isEqualTo(12)
            assertThat(rootView.paddingBottom).isEqualTo(128)
            assertThat(activity.supportActionBar).isNotNull()

            val recyclerView = activity.findViewById<RecyclerView>(R.id.recycler_view_catalog)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }

            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.OpenFoodFactsCatalog.SCREEN_OPENED)

            val toolbar = activity.findViewById<MaterialToolbar>(R.id.toolbar)
            val navButton = findToolbarNavigationButton(toolbar)
            assertThat(navButton).isNotNull()
            navButton!!.performClick()
            assertThat(activity.isFinishing).isTrue()
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(qualifiers = "night")
    fun onCreate_darkModeConfiguresWindowWithoutCrashing() {
        val controller = Robolectric.buildActivity(OpenFoodFactsCatalogActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val recyclerView = activity.findViewById<RecyclerView>(R.id.recycler_view_catalog)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }
            assertThat(activity.supportActionBar).isNotNull()
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun categoryChips_filterByAllEcoBalyseCodes() {
        val controller = Robolectric.buildActivity(OpenFoodFactsCatalogActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val recyclerView = activity.findViewById<RecyclerView>(R.id.recycler_view_catalog)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }

            val chipsWithExpectedCodes = listOf(
                R.id.chip_cat_legumes to 1,
                R.id.chip_cat_cremerie to 2,
                R.id.chip_cat_huiles to 3,
                R.id.chip_cat_viandes to 4,
                R.id.chip_cat_volailles to 5,
                R.id.chip_cat_poissons to 6,
                R.id.chip_cat_epices to 7,
                R.id.chip_cat_cereales to 8,
                R.id.chip_cat_boissons to 9,
                R.id.chip_cat_epicerie to 10,
                R.id.chip_cat_all to 0
            )

            for ((chipId, expectedCode) in chipsWithExpectedCodes) {
                val previousSize = recordedQueries.size
                activity.findViewById<Chip>(chipId).performClick()
                awaitCondition { recordedQueries.size > previousSize }
                assertThat(recordedQueries.last().first).isEqualTo(expectedCode)
            }
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun alphabetSidebar_highlightsSelectedLetterAndFiltersCatalog() {
        val controller = Robolectric.buildActivity(OpenFoodFactsCatalogActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val recyclerView = activity.findViewById<RecyclerView>(R.id.recycler_view_catalog)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }

            val sidebar = activity.findViewById<LinearLayout>(R.id.layout_alphabet_sidebar)
            assertThat(sidebar.childCount).isEqualTo(27)

            val starView = sidebar.getChildAt(0) as TextView
            val letterBView = sidebar.getChildAt(2) as TextView
            val activeColor = ContextCompat.getColor(activity, R.color.colorPrimary)
            val inactiveColor = ContextCompat.getColor(activity, android.R.color.darker_gray)

            assertThat(starView.text.toString()).isEqualTo(OpenFoodFactsCatalogActivity.ALL_LETTERS_SYMBOL)
            assertThat(starView.currentTextColor).isEqualTo(activeColor)
            assertThat(letterBView.text.toString()).isEqualTo("B")
            assertThat(letterBView.currentTextColor).isEqualTo(inactiveColor)

            val countBeforeB = recordedQueries.size
            letterBView.performClick()
            awaitCondition { recordedQueries.size > countBeforeB }

            assertThat(letterBView.currentTextColor).isEqualTo(activeColor)
            assertThat(starView.currentTextColor).isEqualTo(inactiveColor)
            assertThat(recordedQueries.last().second).isEqualTo("B%")

            val countBeforeStar = recordedQueries.size
            starView.performClick()
            awaitCondition { recordedQueries.size > countBeforeStar }

            assertThat(starView.currentTextColor).isEqualTo(activeColor)
            assertThat(letterBView.currentTextColor).isEqualTo(inactiveColor)
            assertThat(recordedQueries.last().second).isNull()
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun searchView_triggersLiveAndSubmitQueries() {
        val controller = Robolectric.buildActivity(OpenFoodFactsCatalogActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val recyclerView = activity.findViewById<RecyclerView>(R.id.recycler_view_catalog)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }

            val searchView = activity.findViewById<SearchView>(R.id.search_view)

            val beforeChange = recordedQueries.size
            searchView.setQuery("tomate", false)
            awaitCondition { recordedQueries.size > beforeChange }
            assertThat(recordedQueries.last().second).isEqualTo("%tomate%")

            val beforeSubmit = recordedQueries.size
            searchView.setQuery("beurre", true)
            awaitCondition { recordedQueries.size > beforeSubmit }
            assertThat(recordedQueries.last().second).isEqualTo("%beurre%")
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun recyclerItemCallbacks_openProductDetailAndImportToPantry() {
        val controller = Robolectric.buildActivity(OpenFoodFactsCatalogActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val recyclerView = activity.findViewById<RecyclerView>(R.id.recycler_view_catalog)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }

            layoutRecyclerView(recyclerView)
            val holder = recyclerView.findViewHolderForAdapterPosition(0)
                as OpenFoodFactsCatalogAdapter.ViewHolder

            // 1. Clic sur l'élément -> ouverture de OpenFoodFactsProductDetailActivity
            holder.itemView.performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val startedIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(startedIntent).isNotNull()
            assertThat(startedIntent.component?.className)
                .isEqualTo(OpenFoodFactsProductDetailActivity::class.java.name)
            assertThat(startedIntent.getLongExtra(OpenFoodFactsProductDetailActivity.EXTRA_TAXONOMY_ID, -1L))
                .isEqualTo(10L)
            assertThat(startedIntent.getStringExtra(OpenFoodFactsProductDetailActivity.EXTRA_CLEAN_NAME))
                .isEqualTo("tomates cerises")
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.OpenFoodFactsCatalog.openingProductDetail(10L, "tomates cerises"))

            // 2. Clic sur le bouton d'import -> insertion en BDD + Toast + trace TDO
            holder.binding.btnAddToPantry.performClick()
            awaitCondition { insertedIngredients.size == 1 && ShadowToast.getTextOfLatestToast() != null }

            assertThat(insertedIngredients.single().name).isEqualTo("Tomates cerises")
            assertThat(ShadowToast.getTextOfLatestToast()).contains("Tomates cerises")
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.OpenFoodFactsCatalog.importingToPantry("tomates cerises"))
            runBlocking {
                verify(mockIngredientDao).insert(any())
                Unit
            }
        } finally {
            controller.destroy()
        }
    }

    private fun layoutRecyclerView(recyclerView: RecyclerView) {
        recyclerView.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        )
        recyclerView.layout(0, 0, 1080, 1920)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun findToolbarNavigationButton(toolbar: MaterialToolbar): View? {
        for (index in 0 until toolbar.childCount) {
            val child = toolbar.getChildAt(index)
            if (child.isClickable && child is android.widget.ImageButton) {
                return child
            }
        }
        return null
    }

    private fun awaitCondition(timeoutMs: Long = 2_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertThat(condition()).isTrue()
    }
}
