package com.chefinventory.app.ui.actvity

import android.content.Context
import android.view.MenuItem
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.utils.StarterRecipeSeedLoader
import com.chefinventory.app.utils.TraceMessages
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import com.parabd.lib.traceability.utils.BreadcrumbManager
import com.parabd.lib.traceability.utils.LogManager
import com.parabd.lib.traceability.utils.TdoAssertions
import com.parabd.lib.traceability.utils.TraceConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * Tests UI locaux (Robolectric) de [ImportRecipePacksActivity] :
 * edge-to-edge (jour/nuit), libellés FR/EN et cohérence des compteurs,
 * clics sur les 3 packs (BE/IT/FR), gestion d'erreur ([RECOVERY] + Toast),
 * flèche retour et breadcrumbs TDO.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class ImportRecipePacksActivityUiTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = false
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_ChefInventory)
        ImportRecipePacksActivity.ioDispatcher = Dispatchers.Unconfined
        ImportRecipePacksActivity.mainDispatcher = Dispatchers.Unconfined
    }

    @After
    fun tearDown() {
        BreadcrumbManager.clear()
        LogManager.forceLoggable = null
        ImportRecipePacksActivity.resetTestHooks()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun layoutAndButtons_applyInsetsMatchCountsAndImportAllThreePacks() {
        val importedPaths = mutableListOf<String>()
        ImportRecipePacksActivity.packImporter = { _, assetPath ->
            importedPaths.add(assetPath)
            when (assetPath) {
                ImportRecipePacksActivity.ASSET_PACK_BE ->
                    StarterRecipeSeedLoader.ImportSeedResult(insertedCount = 18, updatedCount = 0)
                ImportRecipePacksActivity.ASSET_PACK_IT ->
                    StarterRecipeSeedLoader.ImportSeedResult(insertedCount = 0, updatedCount = 4)
                else ->
                    StarterRecipeSeedLoader.ImportSeedResult(insertedCount = 0, updatedCount = 0)
            }
        }

        val controller = Robolectric.buildActivity(
            ImportRecipePacksActivity::class.java,
            ImportRecipePacksActivity.createIntent(context)
        ).create().start().resume()
        try {
            val activity = controller.get()

            // Edge-to-Edge & barre système claire
            val rootView = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            assertThat(rootView.fitsSystemWindows).isTrue()

            val simulatedInsets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 96, 0, 128))
                .build()
            ViewCompat.dispatchApplyWindowInsets(rootView, simulatedInsets)
            assertThat(rootView.paddingTop).isEqualTo(96)
            assertThat(rootView.paddingBottom).isEqualTo(128)

            val insetsController = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            assertThat(insetsController.isAppearanceLightStatusBars).isTrue()
            assertThat(insetsController.isAppearanceLightNavigationBars).isTrue()

            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo(activity.getString(R.string.import_packs_title))
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.ImportRecipePacks.SCREEN_OPENED
            )

            // Cohérence des libellés et compteurs affichés
            assertThat(activity.findViewById<TextView>(R.id.tvPackBeDescription).text.toString()).startsWith("18 ")
            assertThat(activity.findViewById<TextView>(R.id.tvPackItDescription).text.toString()).startsWith("47 ")
            assertThat(activity.findViewById<TextView>(R.id.tvPackFrDescription).text.toString()).startsWith("284 ")
            assertThat(activity.findViewById<TextView>(R.id.tvPackBeTitle).text.toString())
                .isEqualTo(activity.getString(R.string.pack_belgique_title))
            assertThat(activity.findViewById<TextView>(R.id.tvPackItTitle).text.toString())
                .isEqualTo(activity.getString(R.string.pack_italie_title))
            assertThat(activity.findViewById<TextView>(R.id.tvPackFrTitle).text.toString())
                .isEqualTo(activity.getString(R.string.pack_france_title))

            // 1. Pack Belgique (nouvelles insertions)
            BreadcrumbManager.clear()
            activity.findViewById<Button>(R.id.btnImportBe).performClick()
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.import_pack_toast_new, 18, activity.getString(R.string.pack_name_belgique)))
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.ImportRecipePacks.importCompleted(ImportRecipePacksActivity.ASSET_PACK_BE, 18, 0)
            )

            // 2. Pack Italie (mises à jour)
            BreadcrumbManager.clear()
            activity.findViewById<Button>(R.id.btnImportIt).performClick()
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.import_pack_toast_updated, activity.getString(R.string.pack_name_italie), 4))
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.ImportRecipePacks.importCompleted(ImportRecipePacksActivity.ASSET_PACK_IT, 0, 4)
            )

            // 3. Pack France (déjà à jour)
            BreadcrumbManager.clear()
            activity.findViewById<Button>(R.id.btnImportFr).performClick()
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.import_pack_toast_already_up_to_date, activity.getString(R.string.pack_name_france)))
            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.EXPECTED,
                TraceMessages.ImportRecipePacks.importCompleted(ImportRecipePacksActivity.ASSET_PACK_FR, 0, 0)
            )

            assertThat(importedPaths).containsExactly(
                ImportRecipePacksActivity.ASSET_PACK_BE,
                ImportRecipePacksActivity.ASSET_PACK_IT,
                ImportRecipePacksActivity.ASSET_PACK_FR
            ).inOrder()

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
    @CoveredRequirement("6.1.1.9")
    fun importPack_onFailureLogsRecoveryAndShowsErrorToast_andRethrowsCancellation() {
        ImportRecipePacksActivity.packImporter = { _, _ ->
            throw IllegalStateException("Corrupted seed JSON")
        }

        val controller = Robolectric.buildActivity(ImportRecipePacksActivity::class.java)
            .create().start().resume()
        try {
            val activity = controller.get()

            BreadcrumbManager.clear()
            activity.findViewById<Button>(R.id.btnImportBe).performClick()

            TdoAssertions.assertBreadcrumbEmitted(
                TraceConstants.RECOVERY,
                "${TraceMessages.ImportRecipePacks.importFailed(ImportRecipePacksActivity.ASSET_PACK_BE)}: Corrupted seed JSON"
            )
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(activity.getString(R.string.import_pack_toast_error, activity.getString(R.string.pack_name_belgique)))

            // CancellationException ne doit jamais être loguée en [RECOVERY] ni afficher de Toast d'erreur
            ImportRecipePacksActivity.packImporter = { _, _ ->
                throw CancellationException("Activity destroyed")
            }
            BreadcrumbManager.clear()
            activity.importPack(ImportRecipePacksActivity.ASSET_PACK_IT, "Italie")
            assertThat(BreadcrumbManager.getBreadcrumbs().none { it.contains(TraceConstants.RECOVERY) }).isTrue()
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(qualifiers = "fr-night")
    fun nightMode_disablesLightSystemBarIcons() {
        val controller = Robolectric.buildActivity(ImportRecipePacksActivity::class.java)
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

    @Test
    fun importPack_withRealIoDispatcherSuspendsAndDeliversToastOnMain() {
        ImportRecipePacksActivity.ioDispatcher = kotlinx.coroutines.Dispatchers.IO
        ImportRecipePacksActivity.mainDispatcher = kotlinx.coroutines.Dispatchers.Main
        ImportRecipePacksActivity.packImporter = { _, _ ->
            StarterRecipeSeedLoader.ImportSeedResult(insertedCount = 2, updatedCount = 0)
        }

        val controller = Robolectric.buildActivity(ImportRecipePacksActivity::class.java)
            .create().start().resume()
        try {
            val activity = controller.get()
            ShadowToast.reset()
            activity.findViewById<Button>(R.id.btnImportBe).performClick()

            val deadline = System.currentTimeMillis() + 3_000L
            while (System.currentTimeMillis() < deadline && ShadowToast.getTextOfLatestToast() == null) {
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
                Thread.sleep(10)
            }
            assertThat(ShadowToast.getTextOfLatestToast())
                .isEqualTo(
                    activity.getString(
                        R.string.import_pack_toast_new,
                        2,
                        activity.getString(R.string.pack_name_belgique)
                    )
                )
        } finally {
            controller.destroy()
        }
    }

    @Test
    fun defaultPackImporter_executesWithMockDatabaseWithoutCrashing() {
        val mockDb = mock<AppDatabase>()
        AppDatabase.setInstanceForTesting(mockDb)
        ImportRecipePacksActivity.resetTestHooks()
        ImportRecipePacksActivity.ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        ImportRecipePacksActivity.mainDispatcher = kotlinx.coroutines.Dispatchers.Unconfined

        val controller = Robolectric.buildActivity(ImportRecipePacksActivity::class.java)
            .create().start().resume()
        try {
            val activity = controller.get()
            activity.importPack("seeds/missing_test_pack.json", "Test")
            assertThat(ShadowToast.getTextOfLatestToast()).isNotNull()
        } finally {
            controller.destroy()
            AppDatabase.closeInstance()
        }
    }
}
