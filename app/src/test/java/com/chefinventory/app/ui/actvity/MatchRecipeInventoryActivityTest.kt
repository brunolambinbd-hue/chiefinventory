package com.chefinventory.app.ui.actvity

import android.view.MenuItem
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.chefinventory.app.data.AppDatabase
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires TDD pour [MatchRecipeInventoryActivity] (« Que cuisiner ? ») :
 * conformité Edge-to-Edge (insets barres système haut/bas) et navigation retour.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MatchRecipeInventoryActivityTest {

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
    }

    @Test
    fun `la page Que cuisiner applique fitsSystemWindows et les insets des barres systeme haut et bas`() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java).create()
        val activity = controller.get()

        val rootView = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        assertThat(rootView.fitsSystemWindows).isTrue()

        val simulatedInsets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 96, 0, 128))
            .build()
        ViewCompat.dispatchApplyWindowInsets(rootView, simulatedInsets)

        assertThat(rootView.paddingTop).isEqualTo(96)
        assertThat(rootView.paddingBottom).isEqualTo(128)
        assertThat(activity.supportActionBar).isNotNull()
    }

    @Test
    fun `la fleche retour ferme l activite et les autres items deleguent`() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java).create()
        val activity = controller.get()

        val otherItem = mock<MenuItem>()
        whenever(otherItem.itemId).thenReturn(9999)
        assertThat(activity.onOptionsItemSelected(otherItem)).isFalse()
        assertThat(activity.isFinishing).isFalse()

        val homeItem = mock<MenuItem>()
        whenever(homeItem.itemId).thenReturn(android.R.id.home)
        assertThat(activity.onOptionsItemSelected(homeItem)).isTrue()
        assertThat(activity.isFinishing).isTrue()
    }
}
