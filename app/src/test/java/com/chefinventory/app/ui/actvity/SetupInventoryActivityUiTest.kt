package com.chefinventory.app.ui.actvity

import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.view.MenuItem
import android.view.View
import android.widget.Button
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
import com.chefinventory.app.model.StandardCatalogItem
import com.chefinventory.app.ui.adapter.StandardCatalogAdapter
import com.chefinventory.app.utils.TraceMessages
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import com.parabd.lib.traceability.utils.BreadcrumbManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.shadows.ShadowToast
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Tests UI Robolectric de [SetupInventoryActivity] :
 * modes INIT/UPDATE, masquage du catalogue standard au démarrage (exigence 6.1.1.9),
 * import XML SAF (lancement, annulation, flux null/exception, XML valide et invalide),
 * flux catalogue réversible (onglets, recherche, sélection, édition crayon, sauvegarde) et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SetupInventoryActivityUiTest {

    private lateinit var app: ChefInventoryApplication
    private lateinit var mockDb: AppDatabase
    private lateinit var mockIngredientDao: IngredientDao
    private lateinit var mockLocationDao: LocationDao

    private val insertedIngredients = mutableListOf<Ingredient>()
    private val defaultLocations = listOf(
        Location(id = 1L, name = "Frigo", parentId = null, type = LocationType.INGREDIENT),
        Location(id = 2L, name = "Placard", parentId = null, type = LocationType.INGREDIENT),
        Location(id = 3L, name = "Surgélateur", parentId = null, type = LocationType.INGREDIENT),
        Location(id = 4L, name = "Cave", parentId = null, type = LocationType.INGREDIENT)
    )

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        ShadowAlertDialog.reset()
        ShadowToast.reset()
        insertedIngredients.clear()

        app = ApplicationProvider.getApplicationContext()
        mockDb = mock(AppDatabase::class.java)
        mockIngredientDao = mock(IngredientDao::class.java)
        mockLocationDao = mock(LocationDao::class.java)
        whenever(mockDb.ingredientDao()).thenReturn(mockIngredientDao)
        whenever(mockDb.locationDao()).thenReturn(mockLocationDao)

        runBlocking {
            whenever(mockIngredientDao.getAllSync()).thenAnswer { insertedIngredients.toList() }
            whenever(mockIngredientDao.insert(any())).thenAnswer { invocation ->
                val ingredient = invocation.getArgument<Ingredient>(0)
                insertedIngredients.add(ingredient)
                insertedIngredients.size.toLong()
            }
            whenever(mockLocationDao.getAllSync()).thenReturn(defaultLocations)
        }

        AppDatabase.setInstanceForTesting(mockDb)
        app.resetRepositories()
    }

    @After
    fun tearDown() {
        SetupInventoryActivity.resetTestHooks()
        app.resetRepositories()
        AppDatabase.closeInstance()
        BreadcrumbManager.clear()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun onCreate_initModeHidesBuiltInCatalogShowsXmlImportOnlyAndHandlesUpNavigation() {
        val controller = Robolectric.buildActivity(SetupInventoryActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()

            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo(activity.getString(R.string.setup_inventory_title_init))
            assertWithMessage("Le bouton d'import XML externe doit être visible")
                .that(activity.findViewById<View>(R.id.btnImportXml).visibility)
                .isEqualTo(View.VISIBLE)
            assertWithMessage("Le texte explicatif d'import XML doit être visible")
                .that(activity.findViewById<View>(R.id.tvImportXmlHint).visibility)
                .isEqualTo(View.VISIBLE)
            assertWithMessage("La grille du catalogue standard ne doit pas être affichée au démarrage")
                .that(activity.findViewById<View>(R.id.rvCatalog).visibility)
                .isEqualTo(View.GONE)
            assertWithMessage("Les onglets du catalogue standard doivent être masqués")
                .that(activity.findViewById<View>(R.id.tabLocations).visibility)
                .isEqualTo(View.GONE)
            assertWithMessage("Le bouton Valider doit être masqué au démarrage")
                .that(activity.findViewById<View>(R.id.llBottomAction).visibility)
                .isEqualTo(View.GONE)
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.SetupInventory.screenOpened(null))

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
    fun onCreate_updateModeSetsUpdateTitleAndLaunchesXmlPicker() {
        val intent = SetupInventoryActivity.createIntent(app, SetupInventoryActivity.MODE_UPDATE)
        val controller = Robolectric.buildActivity(SetupInventoryActivity::class.java, intent)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo(activity.getString(R.string.setup_inventory_title_update))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.SetupInventory.screenOpened(SetupInventoryActivity.MODE_UPDATE))

            activity.findViewById<View>(R.id.btnImportXml).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val started = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(started?.action).isEqualTo(Intent.ACTION_OPEN_DOCUMENT)
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.SetupInventory.XML_PICKER_LAUNCHED)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun handleXmlPickerResult_handlesCancelNullStreamAndExceptionSafely() {
        val controller = Robolectric.buildActivity(SetupInventoryActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()

            // 1. Annulation du sélecteur SAF
            activity.handleXmlPickerResult(null)
            assertThat(ShadowAlertDialog.getLatestDialog()).isNull()
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.SetupInventory.XML_PICKER_CANCELED)

            // 2. Flux d'entrée introuvable -> exception capturée + dialogue d'erreur
            val missingFile = File(app.cacheDir, "does_not_exist_${System.nanoTime()}.xml")
            activity.handleXmlPickerResult(Uri.fromFile(missingFile))
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertThat(ShadowAlertDialog.getLatestDialog()).isNotNull()
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.SetupInventory.XML_OPEN_FAILED)

            // 3. Flux null retourné par ContentResolver -> avertissement + dialogue d'erreur
            ShadowAlertDialog.reset()
            val nullUri = Uri.parse("content://com.chefinventory.test/null_stream")
            activity.inputStreamOpener = { null }
            activity.handleSelectedXmlUri(nullUri)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertThat(ShadowAlertDialog.getLatestDialog()).isNotNull()
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.SetupInventory.XML_STREAM_NULL)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun handleSelectedXmlUri_validAndInvalidXmlDisplaySuccessAndErrorDialogs() {
        val controller = Robolectric.buildActivity(SetupInventoryActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()

            // 1. XML valide -> import réussi + dialogue de succès
            val validXml = """
                <resources>
                    <string-array name="catalog_frigo">
                        <item>Beurre doux|250|g|Crémerie</item>
                    </string-array>
                </resources>
            """.trimIndent()
            val validUri = Uri.parse("content://com.chefinventory.test/valid.xml")
            Shadows.shadowOf(activity.contentResolver).registerInputStream(
                validUri,
                ByteArrayInputStream(validXml.toByteArray(Charsets.UTF_8))
            )

            activity.handleXmlPickerResult(validUri)
            awaitCondition { ShadowAlertDialog.getLatestDialog() != null }

            assertThat(insertedIngredients.map { it.name }).contains("Beurre doux")
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.SetupInventory.xmlImportSucceeded(1, 0))
            ShadowAlertDialog.getLatestDialog().dismiss()
            ShadowAlertDialog.reset()

            // 2. XML vide -> dialogue d'erreur diagnostique
            val invalidUri = Uri.parse("content://com.chefinventory.test/empty.xml")
            Shadows.shadowOf(activity.contentResolver).registerInputStream(
                invalidUri,
                ByteArrayInputStream("   ".toByteArray(Charsets.UTF_8))
            )

            activity.handleXmlPickerResult(invalidUri)
            awaitCondition { ShadowAlertDialog.getLatestDialog() != null }

            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains("External XML stock import failed")
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun catalogFlow_tabsSearchEditAndSaveWorkWhenCatalogIsLoaded() {
        val controller = Robolectric.buildActivity(SetupInventoryActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            activity.viewModel.loadCatalog(activity.resources, forceSelectAll = true)

            val recyclerView = activity.findViewById<RecyclerView>(R.id.rvCatalog)
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) > 0 }

            val validateBtn = activity.findViewById<Button>(R.id.fabValidateStock)
            assertThat(validateBtn.text.toString()).isNotEmpty()

            // Sélection des 4 onglets d'emplacement et saisie dans le champ de recherche
            val tabLocations = activity.findViewById<TabLayout>(R.id.tabLocations)
            for (index in listOf(1, 2, 3, 0)) {
                tabLocations.getTabAt(index)?.select()
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }

            val searchInput = activity.findViewById<TextInputEditText>(R.id.etSearchCatalog)
            searchInput.setText("beurre")
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            searchInput.setText("")
            awaitCondition { (recyclerView.adapter?.itemCount ?: 0) > 0 }

            // Interaction avec la carte catalogue (sélection + bouton crayon de l'adaptateur)
            recyclerView.visibility = View.VISIBLE
            layoutRecyclerView(recyclerView)
            val holder = recyclerView.findViewHolderForAdapterPosition(0)
                as StandardCatalogAdapter.ViewHolder
            holder.binding.cardChip.performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            holder.binding.btnEditIngredient.performClick()
            awaitCondition { Shadows.shadowOf(activity).peekNextStartedActivity() != null }
            assertThat(Shadows.shadowOf(activity).nextStartedActivity.component?.className)
                .isEqualTo(EditIngredientActivity::class.java.name)

            // Édition crayon : ingrédient nouveau (avec résolution d'emplacement) puis ingrédient existant
            val newItem = StandardCatalogItem(name = "Yaourt nature", defaultLocationName = "Frigo")
            activity.openEditIngredientForItem(newItem)
            awaitCondition { Shadows.shadowOf(activity).peekNextStartedActivity() != null }
            val newEditIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(newEditIntent.getStringExtra(EditIngredientActivity.EXTRA_NAME))
                .isEqualTo("Yaourt nature")
            assertThat(newEditIntent.getLongExtra(EditIngredientActivity.EXTRA_LOCATION_ID, -1L))
                .isEqualTo(1L)

            insertedIngredients.add(Ingredient(id = 76L, name = "Lait entier", quantity = 1.0))
            insertedIngredients.add(Ingredient(id = 77L, name = "Yaourt nature", quantity = 4.0))
            SetupInventoryActivity.ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
            SetupInventoryActivity.mainDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
            activity.openEditIngredientForItem(newItem)
            awaitCondition { Shadows.shadowOf(activity).peekNextStartedActivity() != null }
            val existingEditIntent = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(existingEditIntent.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L))
                .isEqualTo(77L)

            // Validation du stock -> Toast + finish()
            validateBtn.performClick()
            awaitCondition { activity.isFinishing }
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.setup_inventory_toast_success))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.SetupInventory.SAVE_SUCCEEDED)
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
