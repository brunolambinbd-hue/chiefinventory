package com.chefinventory.app.ui.actvity

import android.content.Intent
import android.view.MenuItem
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.chefinventory.app.R
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.textfield.TextInputLayout
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit tests for [RecipeListActivity]: Edge-to-Edge system bar insets, externalized UI strings,
 * default and category toolbar titles, and Up navigation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeListActivityTest {

    /**
     * Disables asynchronous SQLite auto-loading before each UI test.
     */
    @Before
    fun setUp() {
        RecipeListActivity.skipAutoLoadForTests = true
    }

    /**
     * Restores default auto-loading flag after each test.
     */
    @After
    fun tearDown() {
        RecipeListActivity.skipAutoLoadForTests = false
    }

    /**
     * Verifies that the root view enables fitsSystemWindows, applies system bar insets,
     * and displays externalized strings for default title, search hint, and add FAB.
     */
    @Test
    fun testActivityAppliesEdgeToEdgeInsetsAndExternalizedStrings() {
        val controller = Robolectric.buildActivity(RecipeListActivity::class.java).create()
        try {
            val activity = controller.get()

            val rootView = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            assertThat(rootView.fitsSystemWindows).isTrue()

            val simulatedInsets = WindowInsetsCompat.Builder()
                .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(12, 96, 16, 128))
                .build()
            ViewCompat.dispatchApplyWindowInsets(rootView, simulatedInsets)

            assertThat(rootView.paddingLeft).isEqualTo(12)
            assertThat(rootView.paddingTop).isEqualTo(96)
            assertThat(rootView.paddingRight).isEqualTo(16)
            assertThat(rootView.paddingBottom).isEqualTo(128)

            assertThat(activity.supportActionBar?.title.toString())
                .isEqualTo(activity.getString(R.string.recipe_list_title_all))

            val searchLayout = activity.findViewById<TextInputLayout>(R.id.til_search)
            assertThat(searchLayout.hint.toString())
                .isEqualTo(activity.getString(R.string.recipe_list_search_hint))

            val addFab = activity.findViewById<FloatingActionButton>(R.id.fab_add_recipe)
            assertThat(addFab.contentDescription.toString())
                .isEqualTo(activity.getString(R.string.recipe_list_add_description))
        } finally {
            controller.destroy()
        }
    }

    /**
     * Verifies that passing a valid category ID and name sets the category name as toolbar title.
     */
    @Test
    fun testCategoryExtrasSetToolbarTitleToCategoryName() {
        val intent = Intent().apply {
            putExtra(RecipeListActivity.EXTRA_CATEGORY_ID, 42L)
            putExtra(RecipeListActivity.EXTRA_CATEGORY_NAME, "Desserts")
        }
        val controller = Robolectric.buildActivity(RecipeListActivity::class.java, intent).create()
        try {
            val activity = controller.get()
            assertThat(activity.supportActionBar?.title.toString()).isEqualTo("Desserts")
        } finally {
            controller.destroy()
        }
    }

    /**
     * Verifies that Up navigation finishes the activity while other menu items delegate.
     */
    @Test
    fun testHomeMenuItemFinishesActivityAndOtherItemsDelegate() {
        val controller = Robolectric.buildActivity(RecipeListActivity::class.java).create()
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
}
