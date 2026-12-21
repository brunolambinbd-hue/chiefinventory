package com.chefinventory.app.ui.actvity

import android.content.Context
import android.view.LayoutInflater
import android.widget.TextView
import androidx.appcompat.app.ActionBar
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.data.AppDatabase
import com.google.android.material.appbar.MaterialToolbar
import com.google.common.truth.Truth.assertWithMessage
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.fakes.RoboMenuItem

/**
 * Tests unitaires vérifiant la flèche de retour dans la toolbar et la localisation FR/EN
 * de [ShoppingListActivity].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "fr")
class ShoppingListActivityUiTest {

    @After
    fun tearDown() {
        AppDatabase.closeInstance()
    }

    @Test
    fun testShoppingListActivity_ShowsBackArrowAndFinishesOnHomeClick() {
        val controller = Robolectric.buildActivity(ShoppingListActivity::class.java)
            .create()
        val activity = controller.get()

        try {
            val actionBar = activity.supportActionBar
            assertWithMessage("ShoppingListActivity doit configurer supportActionBar")
                .that(actionBar)
                .isNotNull()

            val hasHomeAsUp = (actionBar!!.displayOptions and ActionBar.DISPLAY_HOME_AS_UP) != 0
            assertWithMessage("La flèche de retour (DISPLAY_HOME_AS_UP) doit être activée dans la toolbar")
                .that(hasHomeAsUp)
                .isTrue()

            val handled = activity.onOptionsItemSelected(RoboMenuItem(android.R.id.home))
            assertWithMessage("Le clic sur la flèche retour doit être consommé et fermer l'écran")
                .that(handled)
                .isTrue()
            assertWithMessage("ShoppingListActivity doit se fermer au clic sur la flèche retour")
                .that(activity.isFinishing)
                .isTrue()
        } finally {
            controller.destroy()
        }
    }

    @Test
    @Config(qualifiers = "en")
    fun testShoppingListLayout_EnglishLocalizationNotHardcoded() {
        val enContext = ApplicationProvider.getApplicationContext<Context>()
        enContext.setTheme(R.style.Theme_ChefInventory)
        val root = LayoutInflater.from(enContext).inflate(R.layout.activity_shopping_list, null, false)

        val toolbar = root.findViewById<MaterialToolbar>(R.id.toolbar)
        val tvEmpty = root.findViewById<TextView>(R.id.tvEmptyState)

        assertWithMessage("Le titre de la toolbar ne doit pas rester hardcodé en français en locale EN")
            .that(toolbar.title.toString())
            .contains("Shopping List")
        assertWithMessage("Le message d'état vide ne doit pas rester hardcodé en français en locale EN")
            .that(tvEmpty.text.toString())
            .contains("pantry")
    }

    @Test
    fun testShoppingListActivity_MenuClearCheckedVisibilityAndAction() {
        val controller = Robolectric.buildActivity(ShoppingListActivity::class.java)
            .create()
        val activity = controller.get()

        try {
            val menu = org.robolectric.fakes.RoboMenu(activity)
            val created = activity.onCreateOptionsMenu(menu)
            assertWithMessage("Le menu shopping_list_menu doit être inflaté")
                .that(created)
                .isTrue()

            activity.onPrepareOptionsMenu(menu)
            val clearItem = menu.findItem(R.id.action_clear_checked)
            assertWithMessage("L'action Effacer les barrés doit exister dans le menu")
                .that(clearItem)
                .isNotNull()
            assertWithMessage("L'action Effacer les barrés doit être masquée quand aucun article n'est barré")
                .that(clearItem.isVisible)
                .isFalse()

            val clearHandled = activity.onOptionsItemSelected(RoboMenuItem(R.id.action_clear_checked))
            assertWithMessage("Le clic sur Effacer les barrés doit être consommé")
                .that(clearHandled)
                .isTrue()

            val unknownHandled = activity.onOptionsItemSelected(RoboMenuItem(99999))
            assertWithMessage("Un item de menu inconnu ne doit pas être consommé")
                .that(unknownHandled)
                .isFalse()
        } finally {
            controller.destroy()
        }
    }
}
