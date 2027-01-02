package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.model.StandardCatalogItem
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.ui.adapter.SelectedCatalogEntry
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires purs des helpers du companion object de [SetupInventoryActivity] :
 * constructeurs d'Intents, mode UPDATE/INIT, résolution des onglets d'emplacement,
 * filtrage catalogue et pré-remplissage d'[EditIngredientActivity].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SetupInventoryActivityLogicTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun createIntent_setsOptionalModeExtra() {
        val initIntent = SetupInventoryActivity.createIntent(context)
        assertThat(initIntent.component?.className).isEqualTo(SetupInventoryActivity::class.java.name)
        assertThat(initIntent.hasExtra(SetupInventoryActivity.EXTRA_MODE)).isFalse()

        val updateIntent = SetupInventoryActivity.createIntent(context, SetupInventoryActivity.MODE_UPDATE)
        assertThat(updateIntent.getStringExtra(SetupInventoryActivity.EXTRA_MODE))
            .isEqualTo(SetupInventoryActivity.MODE_UPDATE)
    }

    @Test
    fun isUpdateMode_returnsTrueOnlyForUpdateConstant() {
        assertThat(SetupInventoryActivity.isUpdateMode(SetupInventoryActivity.MODE_UPDATE)).isTrue()
        assertThat(SetupInventoryActivity.isUpdateMode(null)).isFalse()
        assertThat(SetupInventoryActivity.isUpdateMode("INIT")).isFalse()
    }

    @Test
    fun resolveLocationForTabPosition_mapsAllFourTabsAndFallbacks() {
        assertThat(SetupInventoryActivity.resolveLocationForTabPosition(0))
            .isEqualTo(SetupInventoryActivity.LOCATION_FRIGO)
        assertThat(SetupInventoryActivity.resolveLocationForTabPosition(1))
            .isEqualTo(SetupInventoryActivity.LOCATION_PLACARD)
        assertThat(SetupInventoryActivity.resolveLocationForTabPosition(2))
            .isEqualTo(SetupInventoryActivity.LOCATION_SURGELATEUR)
        assertThat(SetupInventoryActivity.resolveLocationForTabPosition(3))
            .isEqualTo(SetupInventoryActivity.LOCATION_CAVE)
        assertThat(SetupInventoryActivity.resolveLocationForTabPosition(null))
            .isEqualTo(SetupInventoryActivity.LOCATION_FRIGO)
        assertThat(SetupInventoryActivity.resolveLocationForTabPosition(99))
            .isEqualTo(SetupInventoryActivity.LOCATION_FRIGO)
    }

    @Test
    fun filterEntries_filtersByLocationAndAccentInsensitiveQuery() {
        val entries = listOf(
            SelectedCatalogEntry(StandardCatalogItem(name = "Crème fraîche", defaultLocationName = "Frigo")),
            SelectedCatalogEntry(StandardCatalogItem(name = "Beurre doux", defaultLocationName = "Frigo")),
            SelectedCatalogEntry(StandardCatalogItem(name = "Farine", defaultLocationName = "Placard"))
        )

        val frigoAll = SetupInventoryActivity.filterEntries(entries, "Frigo", "")
        assertThat(frigoAll.map { it.item.name }).containsExactly("Crème fraîche", "Beurre doux").inOrder()

        val frigoAccentQuery = SetupInventoryActivity.filterEntries(entries, "frigo", "creme")
        assertThat(frigoAccentQuery.map { it.item.name }).containsExactly("Crème fraîche")

        val placardAll = SetupInventoryActivity.filterEntries(entries, "Placard", "   ")
        assertThat(placardAll.map { it.item.name }).containsExactly("Farine")

        val noMatch = SetupInventoryActivity.filterEntries(entries, "Cave", "vin")
        assertThat(noMatch).isEmpty()
    }

    @Test
    fun buildEditIngredientIntent_setsExistingIdWhenIngredientExists() {
        val item = StandardCatalogItem(name = "Beurre doux", defaultQuantity = 250.0, defaultUnit = "g")

        val intent = SetupInventoryActivity.buildEditIngredientIntent(
            context = context,
            item = item,
            existingId = 42L,
            resolvedLocationId = null
        )

        assertThat(intent.component?.className).isEqualTo(EditIngredientActivity::class.java.name)
        assertThat(intent.getLongExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID, -1L)).isEqualTo(42L)
        assertThat(intent.hasExtra(EditIngredientActivity.EXTRA_NAME)).isFalse()
    }

    @Test
    fun buildEditIngredientIntent_prefillsFieldsAndOptionalLocationWhenNew() {
        val item = StandardCatalogItem(
            name = "Lait demi-écrémé",
            defaultQuantity = 1.0,
            defaultUnit = "L",
            minThreshold = 0.25,
            packSize = 6.0,
            stockPolicy = StockPolicy.PERMANENT
        )

        val withLocation = SetupInventoryActivity.buildEditIngredientIntent(
            context = context,
            item = item,
            existingId = null,
            resolvedLocationId = 5L
        )
        assertThat(withLocation.hasExtra(EditIngredientActivity.EXTRA_INGREDIENT_ID)).isFalse()
        assertThat(withLocation.getStringExtra(EditIngredientActivity.EXTRA_NAME)).isEqualTo("Lait demi-écrémé")
        assertThat(withLocation.getDoubleExtra(EditIngredientActivity.EXTRA_QTY, 0.0)).isEqualTo(1.0)
        assertThat(withLocation.getStringExtra(EditIngredientActivity.EXTRA_UNIT)).isEqualTo("L")
        assertThat(withLocation.getDoubleExtra(EditIngredientActivity.EXTRA_THRESHOLD, 0.0)).isEqualTo(0.25)
        assertThat(withLocation.getDoubleExtra(EditIngredientActivity.EXTRA_PACK_SIZE, 0.0)).isEqualTo(6.0)
        assertThat(withLocation.getStringExtra(EditIngredientActivity.EXTRA_STOCK_POLICY))
            .isEqualTo(StockPolicy.PERMANENT)
        assertThat(withLocation.getLongExtra(EditIngredientActivity.EXTRA_LOCATION_ID, -1L)).isEqualTo(5L)

        val withoutLocation = SetupInventoryActivity.buildEditIngredientIntent(
            context = context,
            item = item,
            existingId = null,
            resolvedLocationId = null
        )
        assertThat(withoutLocation.hasExtra(EditIngredientActivity.EXTRA_LOCATION_ID)).isFalse()
    }
}
