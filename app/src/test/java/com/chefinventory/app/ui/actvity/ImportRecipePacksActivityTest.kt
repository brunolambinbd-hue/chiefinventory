package com.chefinventory.app.ui.actvity

import android.view.MenuItem
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.chefinventory.app.R
import com.chefinventory.app.utils.StarterRecipeSeedLoader
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit tests for [ImportRecipePacksActivity]: Edge-to-Edge insets, toolbar navigation,
 * externalized strings, and consistency between displayed pack counts and actual seed assets.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ImportRecipePacksActivityTest {

    /**
     * Verifies that the activity root applies fitsSystemWindows and system bar insets.
     */
    @Test
    fun testActivityAppliesFitsSystemWindowsAndSystemBarInsets() {
        val controller = Robolectric.buildActivity(ImportRecipePacksActivity::class.java).create()
        try {
            val activity = controller.get()

            val rootView = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            assertThat(rootView.fitsSystemWindows).isTrue()

            val simulatedInsets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 96, 0, 128))
                .build()
            ViewCompat.dispatchApplyWindowInsets(rootView, simulatedInsets)

            assertThat(rootView.paddingTop).isEqualTo(96)
            assertThat(rootView.paddingBottom).isEqualTo(128)
            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo(activity.getString(R.string.import_packs_title))
        } finally {
            controller.destroy()
        }
    }

    /**
     * Verifies that Up navigation finishes the activity while other menu items delegate.
     */
    @Test
    fun testHomeMenuItemFinishesActivityAndOtherItemsDelegate() {
        val controller = Robolectric.buildActivity(ImportRecipePacksActivity::class.java).create()
        try {
            val activity = controller.get()

            val otherItem = mock<MenuItem>()
            whenever(otherItem.itemId).thenReturn(9999)
            assertThat(activity.onOptionsItemSelected(otherItem)).isFalse()
            assertThat(activity.isFinishing).isFalse()

            val homeItem = mock<MenuItem>()
            whenever(homeItem.itemId).thenReturn(android.R.id.home)
            assertThat(activity.onOptionsItemSelected(homeItem)).isTrue()
            assertThat(activity.isFinishing).isTrue()
        } finally {
            controller.destroy()
        }
    }

    /**
     * Verifies that pack card descriptions use externalized strings whose recipe counts
     * match the real asset files (BE = 18, IT = 47, FR = 282).
     */
    @Test
    fun testPackDescriptionsMatchActualSeedRecipeCounts() {
        val controller = Robolectric.buildActivity(ImportRecipePacksActivity::class.java).create()
        try {
            val activity = controller.get()

            val beCount = StarterRecipeSeedLoader
                .loadSeedRecipesFromAssetFile(activity, "seeds/recipes_seed_be.json")
                .size
            val itCount = StarterRecipeSeedLoader
                .loadSeedRecipesFromAssetFile(activity, "seeds/recipes_seed_it.json")
                .size
            val frCount = StarterRecipeSeedLoader
                .loadSeedRecipesFromAssetFile(activity, "seeds/recipes_seed_fr.json")
                .size

            assertThat(beCount).isEqualTo(18)
            assertThat(itCount).isEqualTo(47)
            assertThat(frCount).isEqualTo(282)

            val tvPackBeDesc = activity.findViewById<TextView>(R.id.tvPackBeDescription)
            val tvPackItDesc = activity.findViewById<TextView>(R.id.tvPackItDescription)
            val tvPackFrDesc = activity.findViewById<TextView>(R.id.tvPackFrDescription)

            assertThat(tvPackBeDesc.text.toString()).startsWith("$beCount ")
            assertThat(tvPackItDesc.text.toString()).startsWith("$itCount ")
            assertThat(tvPackFrDesc.text.toString()).startsWith("$frCount ")

            assertThat(activity.findViewById<TextView>(R.id.tvPackBeTitle).text.toString())
                .isEqualTo(activity.getString(R.string.pack_belgique_title))
            assertThat(activity.findViewById<TextView>(R.id.tvPackItTitle).text.toString())
                .isEqualTo(activity.getString(R.string.pack_italie_title))
            assertThat(activity.findViewById<TextView>(R.id.tvPackFrTitle).text.toString())
                .isEqualTo(activity.getString(R.string.pack_france_title))

            assertThat(activity.findViewById<Button>(R.id.btnImportBe).text.toString())
                .isEqualTo(activity.getString(R.string.pack_belgique_button))
            assertThat(activity.findViewById<Button>(R.id.btnImportIt).text.toString())
                .isEqualTo(activity.getString(R.string.pack_italie_button))
            assertThat(activity.findViewById<Button>(R.id.btnImportFr).text.toString())
                .isEqualTo(activity.getString(R.string.pack_france_button))
        } finally {
            controller.destroy()
        }
    }
}
