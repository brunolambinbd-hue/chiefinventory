package com.chefinventory.app.ui.actvity

import android.view.MenuItem
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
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
 * Unit tests for [RecipeCategoryListActivity]: Edge-to-Edge system bar insets and Up navigation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeCategoryListActivityTest {

    /**
     * Disables asynchronous SQLite auto-loading before each UI test.
     */
    @Before
    fun setUp() {
        RecipeCategoryListActivity.skipAutoLoadForTests = true
    }

    /**
     * Restores default auto-loading flag after each test.
     */
    @After
    fun tearDown() {
        RecipeCategoryListActivity.skipAutoLoadForTests = false
    }

    /**
     * Verifies that the root view enables fitsSystemWindows and applies system bar insets.
     */
    @Test
    fun testActivityAppliesFitsSystemWindowsAndSystemBarInsets() {
        val controller = Robolectric.buildActivity(RecipeCategoryListActivity::class.java).create()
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
        } finally {
            controller.destroy()
        }
    }

    /**
     * Verifies that Up navigation finishes the activity while other menu items delegate.
     */
    @Test
    fun testHomeMenuItemFinishesActivityAndOtherItemsDelegate() {
        val controller = Robolectric.buildActivity(RecipeCategoryListActivity::class.java).create()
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
