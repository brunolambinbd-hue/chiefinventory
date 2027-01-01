package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.utils.StarterRecipeSeedLoader
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests de logique pure (`companion object`) de [ImportRecipePacksActivity] :
 * builder d'Intent, formatage FR/EN des messages de résultat d'import,
 * cohérence des assets JSON réels et hooks de test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class ImportRecipePacksActivityLogicTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        ImportRecipePacksActivity.resetTestHooks()
    }

    @Test
    fun createIntent_targetsImportRecipePacksActivity() {
        val intent = ImportRecipePacksActivity.createIntent(context)
        assertThat(intent.component?.className).isEqualTo(ImportRecipePacksActivity::class.java.name)
    }

    @Test
    fun formatImportResultMessage_frenchCoversInsertedUpdatedAndUpToDate() {
        assertThat(
            ImportRecipePacksActivity.formatImportResultMessage(
                context,
                "Belgique",
                StarterRecipeSeedLoader.ImportSeedResult(insertedCount = 18, updatedCount = 0)
            )
        ).isEqualTo(context.getString(R.string.import_pack_toast_new, 18, "Belgique"))

        assertThat(
            ImportRecipePacksActivity.formatImportResultMessage(
                context,
                "Italie",
                StarterRecipeSeedLoader.ImportSeedResult(insertedCount = 0, updatedCount = 5)
            )
        ).isEqualTo(context.getString(R.string.import_pack_toast_updated, "Italie", 5))

        assertThat(
            ImportRecipePacksActivity.formatImportResultMessage(
                context,
                "France",
                StarterRecipeSeedLoader.ImportSeedResult(insertedCount = 0, updatedCount = 0)
            )
        ).isEqualTo(context.getString(R.string.import_pack_toast_already_up_to_date, "France"))
    }

    @Test
    @Config(qualifiers = "en")
    fun formatImportResultMessage_englishUsesEnglishTemplates() {
        val enContext = ApplicationProvider.getApplicationContext<Context>()
        assertThat(
            ImportRecipePacksActivity.formatImportResultMessage(
                enContext,
                "Belgium",
                StarterRecipeSeedLoader.ImportSeedResult(insertedCount = 18, updatedCount = 0)
            )
        ).isEqualTo("18 new recipes imported into the Belgium Pack!")
        assertThat(
            ImportRecipePacksActivity.formatImportResultMessage(
                enContext,
                "Italy",
                StarterRecipeSeedLoader.ImportSeedResult(insertedCount = 0, updatedCount = 3)
            )
        ).isEqualTo("The Italy Pack was updated successfully (3 recipes enriched)!")
        assertThat(
            ImportRecipePacksActivity.formatImportResultMessage(
                enContext,
                "France",
                StarterRecipeSeedLoader.ImportSeedResult(insertedCount = 0, updatedCount = 0)
            )
        ).isEqualTo("The France Pack is already 100% up to date in your recipe book!")
    }

    @Test
    fun assetConstants_matchActualSeedRecipeCounts() {
        val beCount = StarterRecipeSeedLoader
            .loadSeedRecipesFromAssetFile(context, ImportRecipePacksActivity.ASSET_PACK_BE)
            .size
        val itCount = StarterRecipeSeedLoader
            .loadSeedRecipesFromAssetFile(context, ImportRecipePacksActivity.ASSET_PACK_IT)
            .size
        val frCount = StarterRecipeSeedLoader
            .loadSeedRecipesFromAssetFile(context, ImportRecipePacksActivity.ASSET_PACK_FR)
            .size

        assertThat(beCount).isEqualTo(18)
        assertThat(itCount).isEqualTo(47)
        assertThat(frCount).isEqualTo(284)
    }
}
