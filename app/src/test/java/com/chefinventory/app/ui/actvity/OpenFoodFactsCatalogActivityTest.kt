package com.chefinventory.app.ui.actvity

import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit tests for [OpenFoodFactsCatalogActivity] and [OpenFoodFactsProductDetailActivity]:
 * Edge-to-Edge system bar insets (top and bottom) and toolbar setup.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenFoodFactsCatalogActivityTest {

    /**
     * Disables asynchronous SQLite auto-loading before each UI test.
     */
    @Before
    fun setUp() {
        OpenFoodFactsCatalogActivity.skipAutoLoadForTests = true
        OpenFoodFactsProductDetailActivity.skipAutoLoadForTests = true
    }

    /**
     * Restores default auto-loading flags after each test.
     */
    @After
    fun tearDown() {
        OpenFoodFactsCatalogActivity.skipAutoLoadForTests = false
        OpenFoodFactsProductDetailActivity.skipAutoLoadForTests = false
    }

    /**
     * Verifies that [OpenFoodFactsCatalogActivity] enables fitsSystemWindows and applies system bar insets.
     */
    @Test
    fun testCatalogActivityAppliesFitsSystemWindowsAndSystemBarInsets() {
        val controller = Robolectric.buildActivity(OpenFoodFactsCatalogActivity::class.java).create()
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
     * Verifies that [OpenFoodFactsProductDetailActivity] enables fitsSystemWindows and applies system bar insets.
     */
    @Test
    fun testProductDetailActivityAppliesFitsSystemWindowsAndSystemBarInsets() {
        val controller = Robolectric.buildActivity(OpenFoodFactsProductDetailActivity::class.java).create()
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
}
