package com.chefinventory.app.ui.actvity

import android.content.DialogInterface
import android.os.Looper
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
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
import com.chefinventory.app.ui.adapter.LocationAdapter
import com.chefinventory.app.utils.TraceMessages
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.utils.BreadcrumbManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog

/**
 * Tests UI Robolectric de [LocationManagementActivity] :
 * modes INGREDIENT et RECIPE, compteurs récursifs et navigation vers [IngredientListActivity],
 * ajout racine/sous-emplacement, renommage, changement de parent, suppression, expansion,
 * toolbar Up et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocationManagementActivityUiTest {

    private lateinit var app: ChefInventoryApplication
    private lateinit var mockDb: AppDatabase
    private lateinit var mockLocationDao: LocationDao
    private lateinit var mockIngredientDao: IngredientDao

    private lateinit var ingredientLocationsLiveData: MutableLiveData<List<Location>>
    private lateinit var recipeLocationsLiveData: MutableLiveData<List<Location>>
    private lateinit var ingredientsLiveData: MutableLiveData<List<Ingredient>>

    private val frigo = Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT)
    private val bac = Location(id = 2L, name = "Bac légumes", parentId = 1L, type = LocationType.INGREDIENT)
    private val placard = Location(id = 3L, name = "Placard", parentId = null, type = LocationType.INGREDIENT)
    private val entreeCat = Location(id = 10L, name = "Entrées", parentId = null, type = LocationType.RECIPE)

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        ShadowAlertDialog.reset()
        app = ApplicationProvider.getApplicationContext()

        ingredientLocationsLiveData = MutableLiveData(listOf(frigo, bac, placard))
        recipeLocationsLiveData = MutableLiveData(listOf(entreeCat))
        ingredientsLiveData = MutableLiveData(
            listOf(
                Ingredient(id = 100L, name = "Carottes", quantity = 4.0, locationId = 2L),
                Ingredient(id = 101L, name = "Lait", quantity = 1.0, locationId = 1L)
            )
        )

        mockDb = mock(AppDatabase::class.java)
        mockLocationDao = mock(LocationDao::class.java)
        mockIngredientDao = mock(IngredientDao::class.java)
        whenever(mockDb.locationDao()).thenReturn(mockLocationDao)
        whenever(mockDb.ingredientDao()).thenReturn(mockIngredientDao)
        whenever(mockLocationDao.getAllByType(LocationType.INGREDIENT)).thenReturn(ingredientLocationsLiveData)
        whenever(mockLocationDao.getAllByType(LocationType.RECIPE)).thenReturn(recipeLocationsLiveData)
        whenever(mockIngredientDao.getAll()).thenReturn(ingredientsLiveData)

        AppDatabase.setInstanceForTesting(mockDb)
        app.resetRepositories()
    }

    @After
    fun tearDown() {
        app.resetRepositories()
        AppDatabase.closeInstance()
        BreadcrumbManager.clear()
    }

    @Test
    fun ingredientMode_displaysHierarchyCountsNavigatesToIngredientsAndHandlesUp() {
        val intent = LocationManagementActivity.createIntent(app, LocationType.INGREDIENT)
        val controller = Robolectric.buildActivity(LocationManagementActivity::class.java, intent)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo(activity.getString(R.string.ingredients_management_title))

            val recyclerView = activity.findViewById<RecyclerView>(R.id.rv_locations)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 3 }
            layoutRecyclerView(recyclerView)

            // Position 1 = Bac légumes (enfant de Frigo)
            val bacHolder = recyclerView.findViewHolderForAdapterPosition(1)
                as LocationAdapter.LocationViewHolder
            assertThat(bacHolder.binding.locationName.text.toString()).isEqualTo("Bac légumes")
            assertThat(bacHolder.binding.locationItemCount.text.toString()).isEqualTo("(1)")

            // Clic expand (couvre onToggleExpand)
            bacHolder.binding.expandIcon.performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            // Clic sur le nom / compteur -> ouvre IngredientListActivity avec le chemin complet
            bacHolder.binding.locationName.performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val started = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(started).isNotNull()
            assertThat(started.component?.className).isEqualTo(IngredientListActivity::class.java.name)
            assertThat(started.getLongExtra(IngredientListActivity.EXTRA_LOCATION_ID, -1L)).isEqualTo(2L)
            assertThat(started.getStringExtra(IngredientListActivity.EXTRA_LOCATION_NAME))
                .isEqualTo("Frigo > Bac légumes")

            val history = BreadcrumbManager.getBreadcrumbs().joinToString("\n")
            assertThat(history).contains(TraceMessages.LocationManagement.screenOpened("INGREDIENT"))
            assertThat(history).contains(TraceMessages.LocationManagement.openingIngredientsForLocation(2L))

            // Demande d'édition sur un ID absent d'une liste non vide -> parcourt toute la liste sans ouvrir de dialogue
            ShadowAlertDialog.reset()
            activity.onEditLocationRequested(-999L)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(ShadowAlertDialog.getLatestDialog()).isNull()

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
    fun recipeMode_setsRecipeTitleAndIgnoresItemCountClick() {
        val intent = LocationManagementActivity.createIntent(app, LocationType.RECIPE)
        val controller = Robolectric.buildActivity(LocationManagementActivity::class.java, intent)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo(activity.getString(R.string.recipes_management_title))

            val recyclerView = activity.findViewById<RecyclerView>(R.id.rv_locations)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 1 }
            layoutRecyclerView(recyclerView)

            val holder = recyclerView.findViewHolderForAdapterPosition(0)
                as LocationAdapter.LocationViewHolder
            holder.binding.locationName.performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertThat(Shadows.shadowOf(activity).nextStartedActivity).isNull()
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.LocationManagement.screenOpened("RECIPE"))
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun dialogs_addRenameChangeParentAndDeleteCallViewModelAndTrace() {
        val intent = LocationManagementActivity.createIntent(app, LocationType.INGREDIENT)
        val controller = Robolectric.buildActivity(LocationManagementActivity::class.java, intent)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val recyclerView = activity.findViewById<RecyclerView>(R.id.rv_locations)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) == 3 }
            layoutRecyclerView(recyclerView)

            // 1. FAB -> dialogue d'ajout racine (nom vide ignoré puis nom valide)
            activity.findViewById<View>(R.id.fab_add_location).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val blankDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            blankDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            activity.findViewById<View>(R.id.fab_add_location).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val addDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            findEditText(addDialog)!!.setText("Cellier")
            addDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            runBlocking {
                verify(mockLocationDao).insert(Location(name = "Cellier", parentId = null, type = LocationType.INGREDIENT))
                Unit
            }

            val frigoHolder = recyclerView.findViewHolderForAdapterPosition(0)
                as LocationAdapter.LocationViewHolder

            // 2. Option 0 : Renommer (nom blanc ignoré puis nouveau nom valide)
            openLocationOption(frigoHolder, 0)
            val blankRenameDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            findEditText(blankRenameDialog)!!.setText("   ")
            blankRenameDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            openLocationOption(frigoHolder, 0)
            val renameDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            findEditText(renameDialog)!!.setText("Réfrigérateur")
            renameDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            runBlocking {
                verify(mockLocationDao).update(frigo.copy(name = "Réfrigérateur"))
                Unit
            }

            // 3. Option 1 : Ajouter un sous-emplacement
            openLocationOption(frigoHolder, 1)
            val subDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            findEditText(subDialog)!!.setText("Porte")
            subDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            runBlocking {
                verify(mockLocationDao).insert(Location(name = "Porte", parentId = 1L, type = LocationType.INGREDIENT))
                Unit
            }

            // 4. Option 2 : Changer de parent -> vers Placard (index 1) puis vers racine (index 0)
            openLocationOption(frigoHolder, 2)
            val moveToPlacard = ShadowAlertDialog.getLatestDialog() as AlertDialog
            moveToPlacard.listView.performItemClick(
                moveToPlacard.listView.adapter.getView(1, null, moveToPlacard.listView),
                1,
                1L
            )
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            runBlocking {
                verify(mockLocationDao).updateLocationParent(eq(1L), eq(3L))
                Unit
            }

            openLocationOption(frigoHolder, 2)
            val moveToRoot = ShadowAlertDialog.getLatestDialog() as AlertDialog
            moveToRoot.listView.performItemClick(
                moveToRoot.listView.adapter.getView(0, null, moveToRoot.listView),
                0,
                0L
            )
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            runBlocking {
                verify(mockLocationDao).updateLocationParent(eq(1L), eq(null))
                Unit
            }

            // 5. Option 3 : Supprimer
            openLocationOption(frigoHolder, 3)
            val deleteDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
            deleteDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            runBlocking {
                verify(mockLocationDao).delete(any())
                Unit
            }

            val history = BreadcrumbManager.getBreadcrumbs().joinToString("\n")
            assertThat(history).contains(TraceMessages.LocationManagement.locationAdded(false))
            assertThat(history).contains(TraceMessages.LocationManagement.locationAdded(true))
            assertThat(history).contains(TraceMessages.LocationManagement.locationRenamed(1L))
            assertThat(history).contains(TraceMessages.LocationManagement.locationParentChanged(1L, true))
            assertThat(history).contains(TraceMessages.LocationManagement.locationParentChanged(1L, false))
            assertThat(history).contains(TraceMessages.LocationManagement.locationDeleted(1L))
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun emptyLocationsAndUnknownEditRequest_handleGracefullyWithoutDialog() {
        ingredientLocationsLiveData.value = emptyList()
        val intent = LocationManagementActivity.createIntent(app, LocationType.INGREDIENT)
        val controller = Robolectric.buildActivity(LocationManagementActivity::class.java, intent)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val recyclerView = activity.findViewById<RecyclerView>(R.id.rv_locations)
            assertThat(recyclerView.adapter?.itemCount).isEqualTo(0)

            ShadowAlertDialog.reset()
            activity.onEditLocationRequested(-999L)
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(ShadowAlertDialog.getLatestDialog()).isNull()
        } finally {
            controller.destroy()
        }
    }

    private fun openLocationOption(holder: LocationAdapter.LocationViewHolder, optionIndex: Int) {
        holder.binding.editIcon.performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val optionsDialog = ShadowAlertDialog.getLatestDialog() as AlertDialog
        optionsDialog.listView.performItemClick(
            optionsDialog.listView.adapter.getView(optionIndex, null, optionsDialog.listView),
            optionIndex,
            optionIndex.toLong()
        )
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun findEditText(dialog: AlertDialog): EditText? {
        val root = dialog.window?.decorView ?: return null
        return findEditTextRecursive(root)
    }

    private fun findEditTextRecursive(view: View): EditText? {
        if (view is EditText) return view
        if (view is android.view.ViewGroup) {
            for (i in 0 until view.childCount) {
                val found = findEditTextRecursive(view.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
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
