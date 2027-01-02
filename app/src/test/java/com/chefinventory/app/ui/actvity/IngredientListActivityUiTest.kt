package com.chefinventory.app.ui.actvity

import android.os.Looper
import android.view.MenuItem
import android.view.View
import android.widget.TextView
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.dao.IngredientDao
import com.chefinventory.app.dao.LocationDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.ui.adapter.IngredientAdapter
import com.chefinventory.app.utils.TraceMessages
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.utils.BreadcrumbManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

/**
 * Tests UI Robolectric de [IngredientListActivity] :
 * mode global (onglets avec compteurs, puces de sous-emplacements Tous / À ranger / tiroirs,
 * recherche live, état vide, FAB pré-rempli, édition, ajustement quantité -1/+1, toolbar Up),
 * mode focalisé (`EXTRA_LOCATION_ID` / `EXTRA_LOCATION_NAME`) et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IngredientListActivityUiTest {

    private lateinit var app: ChefInventoryApplication
    private lateinit var mockDb: AppDatabase
    private lateinit var mockIngredientDao: IngredientDao
    private lateinit var mockLocationDao: LocationDao

    private lateinit var ingredientsLiveData: MutableLiveData<List<Ingredient>>

    private val frigo = Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT)
    private val placard = Location(id = 2L, name = "Placard", parentId = null, type = LocationType.INGREDIENT)
    private val surgele = Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT)
    private val tiroirLegumes = Location(id = 10L, name = "Tiroir Légumes", parentId = 3L, type = LocationType.INGREDIENT)
    private val cave = Location(id = 4L, name = "Cave", parentId = null, type = LocationType.INGREDIENT)

    private val beurre = Ingredient(id = 101L, name = "Beurre doux", quantity = 2.0, unit = "pièce", locationId = 1L)
    private val haricots = Ingredient(id = 102L, name = "Haricots verts", quantity = 3.0, unit = "sac", locationId = 10L)
    private val glace = Ingredient(id = 103L, name = "Glace vanille", quantity = 1.0, unit = "bac", locationId = 3L)
    private val vin = Ingredient(id = 104L, name = "Vin rouge", quantity = 2.0, unit = "bouteille", locationId = 4L)

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        app = ApplicationProvider.getApplicationContext()

        ingredientsLiveData = MutableLiveData(listOf(beurre, haricots, glace, vin))
        mockDb = mock(AppDatabase::class.java)
        mockIngredientDao = mock(IngredientDao::class.java)
        mockLocationDao = mock(LocationDao::class.java)
        whenever(mockDb.ingredientDao()).thenReturn(mockIngredientDao)
        whenever(mockDb.locationDao()).thenReturn(mockLocationDao)
        whenever(mockIngredientDao.getAll()).thenReturn(ingredientsLiveData)
        whenever(mockIngredientDao.getByLocation(any())).thenReturn(ingredientsLiveData)

        runBlocking {
            whenever(mockLocationDao.getAllSync()).thenReturn(listOf(frigo, placard, surgele, tiroirLegumes, cave))
        }

        AppDatabase.setInstanceForTesting(mockDb)
        app.resetRepositories()
    }

    @After
    fun tearDown() {
        IngredientListActivity.resetTestHooks()
        app.resetRepositories()
        AppDatabase.closeInstance()
        BreadcrumbManager.clear()
    }

    @Test
    fun globalMode_tabsSubLocationChipsSearchFabAndItemCallbacksWork() {
        val controller = Robolectric.buildActivity(IngredientListActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo(activity.getString(R.string.ingredient_list_title_default))

            val recyclerView = activity.findViewById<RecyclerView>(R.id.rv_ingredient_list)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 4 }

            val tabLayout = activity.findViewById<TabLayout>(R.id.tab_location_filter)
            assertThat(tabLayout.getTabAt(0)?.text.toString())
                .isEqualTo(activity.getString(R.string.ingredient_list_tab_all_count, 4))
            assertThat(tabLayout.getTabAt(3)?.text.toString())
                .isEqualTo(activity.getString(R.string.ingredient_list_tab_surgele_count, 2))

            // Sélectionne l'onglet Surgélateur -> affiche les puces Tous(2), À ranger(1), Tiroir Légumes(1)
            tabLayout.getTabAt(3)?.select()
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }

            val chipsContainer = activity.findViewById<View>(R.id.hsv_sub_location_chips)
            val chipGroup = activity.findViewById<ChipGroup>(R.id.cg_sub_location_chips)
            assertThat(chipsContainer.visibility).isEqualTo(View.VISIBLE)
            assertThat(chipGroup.childCount).isEqualTo(3)

            // Puce "À ranger" (index 1) -> Glace vanille uniquement
            (chipGroup.getChildAt(1) as Chip).performClick()
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 1 }

            // Puce "Tiroir Légumes" (index 2) -> Haricots verts uniquement + FAB pré-rempli tiroir 10 + GARDEN
            (chipGroup.getChildAt(2) as Chip).performClick()
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 1 }

            activity.findViewById<View>(R.id.fab_add_ingredient).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val addIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(addIntent.component?.className).isEqualTo(EditIngredientActivity::class.java.name)
            assertThat(addIntent.getLongExtra(EditIngredientActivity.EXTRA_LOCATION_ID, -1L)).isEqualTo(10L)
            assertThat(addIntent.getStringExtra(EditIngredientActivity.EXTRA_STOCK_POLICY))
                .isEqualTo(StockPolicy.GARDEN)

            // Puce "Tous" (index 0) -> revient aux 2 articles du Surgélateur
            (chipGroup.getChildAt(0) as Chip).performClick()
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }

            // Autres onglets (Frigo, Placard, Cave, Tout)
            tabLayout.getTabAt(1)?.select()
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 1 }
            tabLayout.getTabAt(2)?.select()
            awaitCondition { (recyclerView.adapter?.itemCount ?: -1) == 0 }
            assertThat(activity.findViewById<TextView>(R.id.tv_ingredient_count_header).text.toString())
                .isEqualTo(activity.getString(R.string.ingredient_list_empty_header))
            tabLayout.getTabAt(4)?.select()
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 1 }
            tabLayout.getTabAt(0)?.select()
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 4 }

            // Recherche textuelle live
            val searchEt = activity.findViewById<TextInputEditText>(R.id.et_search_ingredient)
            searchEt.setText("beurre")
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 1 }

            // Interactions sur la carte : clic édition + incrément + décrément
            layoutRecyclerView(recyclerView)
            val holder = recyclerView.findViewHolderForAdapterPosition(0) as IngredientAdapter.ViewHolder
            holder.binding.btnQuickIncrement.performClick()
            holder.binding.btnQuickDecrement.performClick()
            holder.itemView.performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val editIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(editIntent.component?.className).isEqualTo(EditIngredientActivity::class.java.name)
            assertThat(editIntent.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L)).isEqualTo(101L)

            runBlocking {
                verify(mockIngredientDao, org.mockito.kotlin.atLeastOnce()).update(any())
            }

            val history = BreadcrumbManager.getBreadcrumbs().joinToString("\n")
            assertThat(history).contains(TraceMessages.IngredientList.screenOpened(null))
            assertThat(history).contains(TraceMessages.IngredientList.openingAddIngredient(10L, StockPolicy.GARDEN))
            assertThat(history).contains(TraceMessages.IngredientList.openingEditIngredient(101L))

            val otherItem = mock(MenuItem::class.java)
            whenever(otherItem.itemId).thenReturn(9999)
            assertThat(activity.onOptionsItemSelected(otherItem)).isFalse()
            assertThat(activity.isFinishing).isFalse()

            val homeItem = mock(MenuItem::class.java)
            whenever(homeItem.itemId).thenReturn(android.R.id.home)
            assertThat(activity.onOptionsItemSelected(homeItem)).isTrue()
            assertThat(activity.isFinishing).isTrue()
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun focusedLocationMode_hidesTabsFiltersRecursivelyAndPrefillsFab() {
        IngredientListActivity.ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        IngredientListActivity.mainDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        val intent = IngredientListActivity.createIntent(app, 3L, "Surgélateur")
        val controller = Robolectric.buildActivity(IngredientListActivity::class.java, intent)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            assertThat(activity.supportActionBar?.title.toString()).isEqualTo("Surgélateur")
            assertThat(activity.findViewById<View>(R.id.tab_location_filter).visibility)
                .isEqualTo(View.GONE)
            assertThat(activity.findViewById<View>(R.id.hsv_sub_location_chips).visibility)
                .isEqualTo(View.GONE)

            val recyclerView = activity.findViewById<RecyclerView>(R.id.rv_ingredient_list)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 2 }

            activity.findViewById<View>(R.id.fab_add_ingredient).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val addIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(addIntent.getLongExtra(EditIngredientActivity.EXTRA_LOCATION_ID, -1L)).isEqualTo(3L)
            assertThat(addIntent.getStringExtra(EditIngredientActivity.EXTRA_STOCK_POLICY))
                .isEqualTo(StockPolicy.GARDEN)
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.IngredientList.screenOpened(3L))
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun subLocationChips_selectAndDeselectFilterAndTabReselectWorks() {
        val controller = Robolectric.buildActivity(IngredientListActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val tabLayout = activity.findViewById<com.google.android.material.tabs.TabLayout>(R.id.tab_location_filter)
            val chipGroup = activity.findViewById<com.google.android.material.chip.ChipGroup>(R.id.cg_sub_location_chips)
            val recyclerView = activity.findViewById<RecyclerView>(R.id.rv_ingredient_list)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) >= 1 }

            // Sélection onglet Surgélateur (index 3) -> affiche chips de tiroirs
            tabLayout.getTabAt(3)?.select()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            // Re-sélection du même onglet (couvre onTabReselected)
            tabLayout.getTabAt(3)?.select()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            if (chipGroup.childCount >= 2) {
                // Clic sur le 1er chip tiroir puis retour sur le chip "Tous" (index 0)
                chipGroup.getChildAt(1).performClick()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                chipGroup.getChildAt(0).performClick()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }

            // Onglet sans sous-emplacements (ex. Placard, index 2) -> cache les chips
            tabLayout.getTabAt(2)?.select()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(activity.findViewById<View>(R.id.hsv_sub_location_chips).visibility)
                .isEqualTo(View.GONE)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun subLocationChips_unsortedZeroCountResetAllTabFabAndNullRoot_coverAllBranches() {
        val tiroirSurgele1 = Location(id = 10L, name = "Tiroir Viandes", parentId = 3L, type = LocationType.INGREDIENT)
        val tiroirVide = Location(id = 11L, name = "Tiroir Vide", parentId = 3L, type = LocationType.INGREDIENT)
        val caveRecipeRoot = Location(id = 40L, name = "Cave", parentId = null, type = LocationType.RECIPE)
        val etagereOrpheline = Location(id = 41L, name = "Étagère haute", parentId = 40L, type = LocationType.INGREDIENT)
        runBlocking {
            whenever(mockLocationDao.getAllSync()).thenReturn(
                listOf(frigo, placard, surgele, tiroirSurgele1, tiroirVide, caveRecipeRoot, etagereOrpheline)
            )
        }

        val controller = Robolectric.buildActivity(IngredientListActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val tabLayout = activity.findViewById<TabLayout>(R.id.tab_location_filter)
            val chipGroup = activity.findViewById<ChipGroup>(R.id.cg_sub_location_chips)
            val recyclerView = activity.findViewById<RecyclerView>(R.id.rv_ingredient_list)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 4 }

            // 1. Clic FAB sur l'onglet TOUT -> aucun locationId forcé (targetLocId == null)
            activity.findViewById<View>(R.id.fab_add_ingredient).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val allTabFabIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(allTabFabIntent.hasExtra(EditIngredientActivity.EXTRA_LOCATION_ID)).isFalse()

            // 2. Onglet Surgélateur : puces Tous, À ranger (1), Tiroir Viandes (1), Tiroir Vide (0)
            tabLayout.getTabAt(3)?.select()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(chipGroup.childCount).isEqualTo(4)

            // Clic sur le 1er tiroir alors qu'un 2e tiroir existe (couvre selectedSubLocationId != subLoc.id)
            (chipGroup.getChildAt(2) as Chip).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat((chipGroup.getChildAt(2) as Chip).isChecked).isTrue()
            assertThat((chipGroup.getChildAt(3) as Chip).isChecked).isFalse()

            val unsortedChip = chipGroup.getChildAt(1) as Chip
            assertThat(unsortedChip.text.toString()).isEqualTo(
                activity.getString(R.string.sub_location_chip_unsorted, 1)
            )
            // Clic sur "À ranger (1)" -> filtre exact uniquement sur la racine (glace)
            unsortedChip.performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(recyclerView.adapter?.itemCount).isEqualTo(1)

            // Suppression de l'ingrédient racine -> rootDirectCount passe à 0 -> réinitialise selectedSubLocationId
            ingredientsLiveData.value = listOf(beurre, haricots, vin)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(chipGroup.childCount).isEqualTo(3)
            assertThat((chipGroup.getChildAt(0) as Chip).isChecked).isTrue()

            // 3. Onglet Cave avec sous-emplacement rattaché à une racine RECIPE et aucune racine INGREDIENT Cave -> rootLocId == null
            tabLayout.getTabAt(4)?.select()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(activity.findViewById<View>(R.id.hsv_sub_location_chips).visibility)
                .isEqualTo(View.VISIBLE)
            assertThat(chipGroup.childCount).isEqualTo(2)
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

    private fun awaitCondition(timeoutMs: Long = 3_000L, condition: () -> Boolean) {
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
