package com.chefinventory.app.ui.actvity

import android.content.ClipboardManager
import android.content.Context
import android.os.Looper
import android.text.Spanned
import android.text.style.ClickableSpan
import android.view.MenuItem
import android.widget.Button
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.dao.LocationDao
import com.chefinventory.app.dao.RecipeDao
import com.chefinventory.app.dao.RecipeWithIngredients
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.utils.TraceMessages
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.utils.BreadcrumbManager
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * Tests UI Robolectric de [RecipeAuditActivity] :
 * audit complet depuis DAO mocké, affichage des sections vides et remplies,
 * navigation par `ClickableSpan` vers [EditRecipeActivity], copie presse-papiers
 * (vide / succès / exception), toolbar Up et traces TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeAuditActivityUiTest {

    private lateinit var context: Context
    private lateinit var mockDb: AppDatabase
    private lateinit var mockRecipeDao: RecipeDao
    private lateinit var mockLocationDao: LocationDao

    private val completeRecipe = RecipeWithIngredients(
        recipe = Recipe(id = 1L, title = "Omelette", instructions = "Cuire", locationId = 10L),
        ingredients = listOf(RecipeIngredient(id = 1L, recipeId = 1L, ingredientName = "oeufs"))
    )
    private val incompleteRecipe = RecipeWithIngredients(
        recipe = Recipe(id = 2L, title = "Recette brouillon", instructions = "", locationId = null),
        ingredients = emptyList()
    )

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        ShadowToast.reset()
        context = ApplicationProvider.getApplicationContext()

        mockDb = mock(AppDatabase::class.java)
        mockRecipeDao = mock(RecipeDao::class.java)
        mockLocationDao = mock(LocationDao::class.java)
        whenever(mockDb.recipeDao()).thenReturn(mockRecipeDao)
        whenever(mockDb.locationDao()).thenReturn(mockLocationDao)

        runBlocking {
            whenever(mockLocationDao.getAllSync()).thenReturn(
                listOf(Location(id = 10L, name = "Plat principal", parentId = null, type = LocationType.RECIPE))
            )
            whenever(mockRecipeDao.getAllRecipesWithIngredients()).thenReturn(
                listOf(completeRecipe, incompleteRecipe)
            )
        }

        AppDatabase.setInstanceForTesting(mockDb)
    }

    @After
    fun tearDown() {
        RecipeAuditActivity.resetTestHooks()
        AppDatabase.closeInstance()
        BreadcrumbManager.clear()
    }

    @Test
    fun onCreate_loadsAuditDisplaysAnomaliesAndOpensRecipeOnSpanClick() {
        val controller = Robolectric.buildActivity(RecipeAuditActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            awaitCondition { activity.lastReportText.isNotBlank() }

            val healthTv = activity.findViewById<TextView>(R.id.tvValidRecipesCount)
            assertThat(healthTv.text.toString())
                .isEqualTo(activity.getString(R.string.recipe_audit_health_status, 1, 2, 50))

            val missingIngrTv = activity.findViewById<TextView>(R.id.tvMissingIngredientsList)
            assertThat(missingIngrTv.text.toString()).contains("Recette brouillon")
            assertThat(missingIngrTv.movementMethod).isNotNull()

            val spanned = missingIngrTv.text as Spanned
            val spans = spanned.getSpans(0, spanned.length, ClickableSpan::class.java)
            assertThat(spans).hasLength(1)
            spans[0].onClick(missingIngrTv)
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val started = Shadows.shadowOf(activity).nextStartedActivity
            assertThat(started).isNotNull()
            assertThat(started.component?.className).isEqualTo(EditRecipeActivity::class.java.name)
            assertThat(started.getLongExtra(EditRecipeActivity.EXTRA_RECIPE_ID, -1L)).isEqualTo(2L)

            val history = BreadcrumbManager.getBreadcrumbs().joinToString("\n")
            assertThat(history).contains(TraceMessages.RecipeAudit.SCREEN_OPENED)
            assertThat(history).contains(TraceMessages.RecipeAudit.auditCompleted(1, 2, 50))
            assertThat(history).contains(TraceMessages.RecipeAudit.openingRecipe(2L))
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun onCreate_withOnlyValidRecipesDisplaysEmptySectionMessagesAndHandlesUpNavigation() {
        RecipeAuditActivity.ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        RecipeAuditActivity.mainDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        runBlocking {
            whenever(mockRecipeDao.getAllRecipesWithIngredients()).thenReturn(listOf(completeRecipe))
        }

        val controller = Robolectric.buildActivity(RecipeAuditActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            awaitCondition { activity.lastReportText.isNotBlank() }

            val missingIngrTv = activity.findViewById<TextView>(R.id.tvMissingIngredientsList)
            val missingInstTv = activity.findViewById<TextView>(R.id.tvMissingInstructionsList)
            val missingCatTv = activity.findViewById<TextView>(R.id.tvMissingCategoryList)

            assertThat(missingIngrTv.text.toString())
                .isEqualTo(activity.getString(R.string.recipe_audit_no_missing_ingredients))
            assertThat(missingInstTv.text.toString())
                .isEqualTo(activity.getString(R.string.recipe_audit_no_missing_instructions))
            assertThat(missingCatTv.text.toString())
                .isEqualTo(activity.getString(R.string.recipe_audit_no_missing_categories))
            assertThat(missingIngrTv.movementMethod).isNull()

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
    fun copyReportToClipboard_handlesBlankSuccessAndClipboardException() {
        val controller = Robolectric.buildActivity(RecipeAuditActivity::class.java)
            .create()
            .start()
            .resume()
        try {
            val activity = controller.get()
            awaitCondition { activity.lastReportText.isNotBlank() }

            // 1. Succès via clic bouton
            activity.findViewById<Button>(R.id.btnCopyAuditReport).performClick()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            assertThat(clipboard.primaryClip?.getItemAt(0)?.text.toString())
                .contains("Recette brouillon")
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.recipe_audit_toast_copied))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.RecipeAudit.REPORT_COPIED)

            // 2. Rapport vide -> ignoré avec trace
            ShadowToast.reset()
            activity.lastReportText = "   "
            activity.copyReportToClipboard()
            assertThat(ShadowToast.getTextOfLatestToast()).isNull()
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.RecipeAudit.COPY_SKIPPED_EMPTY)

            // 3. Exception presse-papiers -> capturée + Toast erreur + trace RECOVERY
            activity.lastReportText = "Rapport non vide"
            activity.clipboardProvider = { throw SecurityException("Clipboard unavailable") }
            activity.copyReportToClipboard()
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.recipe_audit_toast_copy_failed))
            assertThat(BreadcrumbManager.getBreadcrumbs().joinToString("\n"))
                .contains(TraceMessages.RecipeAudit.COPY_FAILED)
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
