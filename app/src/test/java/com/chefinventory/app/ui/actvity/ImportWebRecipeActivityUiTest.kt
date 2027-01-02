package com.chefinventory.app.ui.actvity

import android.content.Intent
import android.os.Looper
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import coil.Coil
import com.chefinventory.app.ChefInventoryApplication
import com.chefinventory.app.R
import com.chefinventory.app.dao.LocationDao
import com.chefinventory.app.dao.RecipeDao
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.utils.TraceMessages
import com.chefinventory.app.utils.WebRecipeImporter
import com.google.common.truth.Truth.assertThat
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
import org.robolectric.shadows.ShadowToast
import java.io.IOException

/**
 * Tests UI Robolectric de [ImportWebRecipeActivity] :
 * insets Edge-to-Edge (clair/sombre), toolbar Up, validation URL vide, partage `ACTION_SEND`,
 * aperçu complet/minimal, erreurs réseau/extraction, enregistrement BDD succès/échec et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImportWebRecipeActivityUiTest {

    private lateinit var app: ChefInventoryApplication
    private lateinit var mockDb: AppDatabase
    private lateinit var mockRecipeDao: RecipeDao
    private lateinit var mockLocationDao: LocationDao

    private val insertedRecipes = mutableListOf<Recipe>()
    private val insertedIngredients = mutableListOf<RecipeIngredient>()

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        ShadowToast.reset()
        ImportWebRecipeActivity.recipeFetcherOverride = null
        insertedRecipes.clear()
        insertedIngredients.clear()

        app = ApplicationProvider.getApplicationContext()
        mockDb = mock(AppDatabase::class.java)
        mockRecipeDao = mock(RecipeDao::class.java)
        mockLocationDao = mock(LocationDao::class.java)
        whenever(mockDb.recipeDao()).thenReturn(mockRecipeDao)
        whenever(mockDb.locationDao()).thenReturn(mockLocationDao)

        runBlocking {
            whenever(mockLocationDao.getAllSync()).thenReturn(
                listOf(Location(id = 10L, name = "Plat principal", parentId = null, type = LocationType.RECIPE))
            )
            whenever(mockRecipeDao.insertRecipe(any())).thenAnswer { invocation ->
                insertedRecipes.add(invocation.getArgument(0))
                42L
            }
            whenever(mockRecipeDao.insertRecipeIngredients(any())).thenAnswer { invocation ->
                insertedIngredients.addAll(invocation.getArgument(0))
                Unit
            }
        }

        AppDatabase.setInstanceForTesting(mockDb)
        app.resetRepositories()
    }

    @After
    fun tearDown() {
        ImportWebRecipeActivity.resetTestHooks()
        Coil.imageLoader(app).shutdown()
        Coil.reset()
        app.resetRepositories()
        AppDatabase.closeInstance()
        BreadcrumbManager.clear()
    }

    @Test
    fun onCreate_lightModeAppliesInsetsHandlesToolbarAndRejectsEmptyUrl() {
        val controller = Robolectric.buildActivity(ImportWebRecipeActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()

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
            assertThat(activity.supportActionBar).isNotNull()

            // Clic IMPORTER avec champ vide -> Toast + trace
            activity.findViewById<Button>(R.id.btnImportUrl).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.import_web_recipe_toast_invalid_url))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.ImportWebRecipe.EMPTY_URL_REJECTED)

            // Clic ENREGISTRER avant tout résultat -> no-op
            activity.saveRecipeToDatabase()
            assertThat(insertedRecipes).isEmpty()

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
    @Config(qualifiers = "night")
    fun onCreate_darkModeAndShareIntentAutoFetchesAndDisplaysPreview() {
        ImportWebRecipeActivity.recipeFetcherOverride = { url ->
            WebRecipeImporter.WebRecipeResult(
                title = "Tarte aux chicons",
                category = "Plat principal",
                ingredients = listOf("4 chicons", "200 g jambon"),
                instructions = listOf("Nettoyer les chicons", "Cuire 30 min"),
                prepTimeMinutes = "15",
                cookTimeMinutes = "30",
                servings = "4",
                imageUrl = null,
                sourceUrl = url
            )
        }

        val shareIntent = Intent(app, ImportWebRecipeActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "Super recette : https://example.org/chicons")
        }

        val controller = Robolectric.buildActivity(ImportWebRecipeActivity::class.java, shareIntent)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val preview = activity.findViewById<View>(R.id.scrollPreview)
            awaitCondition { preview.visibility == View.VISIBLE }

            assertThat(activity.findViewById<EditText>(R.id.etRecipeUrl).text.toString())
                .isEqualTo("https://example.org/chicons")
            assertThat(activity.findViewById<TextView>(R.id.tvPreviewTitle).text.toString())
                .isEqualTo("Tarte aux chicons")
            assertThat(activity.findViewById<ImageView>(R.id.ivRecipeImage).visibility)
                .isEqualTo(View.GONE)
            assertThat(activity.findViewById<TextView>(R.id.tvPreviewIngredients).text.toString())
                .contains("• 4 chicons")
            assertThat(activity.findViewById<TextView>(R.id.tvPreviewInstructions).text.toString())
                .contains("1. Nettoyer les chicons")

            // Enregistrement -> insertion Room + Toast + finish()
            activity.findViewById<Button>(R.id.btnSaveRecipe).performClick()
            awaitCondition { activity.isFinishing }

            assertThat(insertedRecipes).hasSize(1)
            assertThat(insertedRecipes.single().title).isEqualTo("Tarte aux chicons")
            assertThat(insertedRecipes.single().locationId).isEqualTo(10L)
            assertThat(insertedIngredients).isNotEmpty()
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.import_web_recipe_toast_saved, "Tarte aux chicons"))
            val history = BreadcrumbManager.getBreadcrumbs().joinToString("\n")
            assertThat(history).contains(TraceMessages.ImportWebRecipe.SHARE_INTENT_RECEIVED)
            assertThat(history).contains(TraceMessages.ImportWebRecipe.fetchSucceeded(2, 2))
            assertThat(history).contains("Web recipe saved (recipeId=42")
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun fetchAndSaveErrors_areHandledGracefullyWithToastsAndBreadcrumbs() {
        val controller = Robolectric.buildActivity(ImportWebRecipeActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            val urlField = activity.findViewById<EditText>(R.id.etRecipeUrl)
            val importBtn = activity.findViewById<Button>(R.id.btnImportUrl)

            // 1. Titre vide puis titre null -> Toast échec extraction + trace
            ImportWebRecipeActivity.recipeFetcherOverride = {
                WebRecipeImporter.WebRecipeResult(
                    title = "",
                    category = null,
                    ingredients = emptyList(),
                    instructions = emptyList(),
                    prepTimeMinutes = null,
                    cookTimeMinutes = null,
                    servings = null,
                    imageUrl = null,
                    sourceUrl = it
                )
            }
            urlField.setText("https://example.org/empty")
            importBtn.performClick()
            awaitCondition { ShadowToast.getTextOfLatestToast() != null }
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.import_web_recipe_toast_extract_failed))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.ImportWebRecipe.FETCH_NO_TITLE)

            ShadowToast.reset()
            ImportWebRecipeActivity.recipeFetcherOverride = {
                WebRecipeImporter.WebRecipeResult(
                    title = null,
                    category = null,
                    ingredients = emptyList(),
                    instructions = emptyList(),
                    prepTimeMinutes = null,
                    cookTimeMinutes = null,
                    servings = null,
                    imageUrl = null,
                    sourceUrl = it
                )
            }
            urlField.setText("https://example.org/nulltitle")
            importBtn.performClick()
            awaitCondition { ShadowToast.getTextOfLatestToast() != null }

            // 2. Exception réseau -> capturée, progressBar masquée, Toast + trace RECOVERY
            ShadowToast.reset()
            ImportWebRecipeActivity.recipeFetcherOverride = { throw IOException("Network down") }
            urlField.setText("https://example.org/crash")
            importBtn.performClick()
            awaitCondition { ShadowToast.getTextOfLatestToast() != null }
            assertThat(activity.findViewById<View>(R.id.progressBar).visibility).isEqualTo(View.GONE)
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.ImportWebRecipe.FETCH_FAILED)

            // 3. Aperçu avec image + erreur à la sauvegarde BDD -> Toast erreur sauvegarde
            ShadowToast.reset()
            ImportWebRecipeActivity.recipeFetcherOverride = { url ->
                WebRecipeImporter.WebRecipeResult(
                    title = "Recette photo",
                    category = null,
                    ingredients = emptyList(),
                    instructions = emptyList(),
                    prepTimeMinutes = null,
                    cookTimeMinutes = null,
                    servings = null,
                    imageUrl = "https://example.org/photo.jpg",
                    sourceUrl = url
                )
            }
            runBlocking {
                whenever(mockRecipeDao.insertRecipe(any())).thenThrow(RuntimeException("DB locked"))
            }
            urlField.setText("https://example.org/photo")
            importBtn.performClick()
            awaitCondition { activity.findViewById<View>(R.id.scrollPreview).visibility == View.VISIBLE }
            assertThat(activity.findViewById<ImageView>(R.id.ivRecipeImage).visibility)
                .isEqualTo(View.VISIBLE)

            activity.findViewById<Button>(R.id.btnSaveRecipe).performClick()
            awaitCondition { ShadowToast.getTextOfLatestToast() != null }
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.import_web_recipe_toast_save_failed))
            assertThat(activity.isFinishing).isFalse()
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.ImportWebRecipe.SAVE_FAILED)
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun synchronousUnconfinedDispatchers_coverSyncFastPathOfFetchAndSave() {
        ImportWebRecipeActivity.ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        ImportWebRecipeActivity.mainDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        ImportWebRecipeActivity.recipeFetcherOverride = { url ->
            WebRecipeImporter.WebRecipeResult(
                title = "Quiche rapide",
                category = "Plat principal",
                ingredients = listOf("3 œufs"),
                instructions = listOf("Cuire 30 min"),
                prepTimeMinutes = "10",
                cookTimeMinutes = "30",
                servings = "4",
                imageUrl = null,
                sourceUrl = url
            )
        }

        val controller = Robolectric.buildActivity(ImportWebRecipeActivity::class.java)
            .create().start().resume()
        try {
            val activity = controller.get()
            activity.findViewById<EditText>(R.id.etRecipeUrl).setText("https://example.org/quiche")
            activity.findViewById<Button>(R.id.btnImportUrl).performClick()
            assertThat(activity.findViewById<TextView>(R.id.tvPreviewTitle).text.toString())
                .isEqualTo("Quiche rapide")

            activity.findViewById<Button>(R.id.btnSaveRecipe).performClick()
            assertThat(activity.isFinishing).isTrue()
            assertThat(insertedRecipes.last().title).isEqualTo("Quiche rapide")
        } finally {
            controller.destroy()
        }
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
