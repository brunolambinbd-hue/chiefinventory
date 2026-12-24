package com.chefinventory.app.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShoppingSessionStoreTest {

    private lateinit var context: Context
    private lateinit var store: ShoppingSessionStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences(ShoppingSessionStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        store = ShoppingSessionStore(context)
    }

    @Test
    fun `loadCheckedEntries returns empty map when store is empty or corrupted`() {
        assertThat(store.loadCheckedEntries()).isEmpty()

        val prefs = context.getSharedPreferences(ShoppingSessionStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(ShoppingSessionStore.KEY_ENTRIES, "not-valid-json").commit()
        assertThat(store.loadCheckedEntries()).isEmpty()
    }

    @Test
    fun `saveEntry persists non-null and null originalQuantity and survives store recreation`() {
        val entryWithQty = CheckedShoppingEntry(
            ingredientId = 10L,
            originalQuantity = 2.0,
            boughtQuantityToDisplay = 6.0,
            boughtNumPacksToDisplay = 1
        )
        val entryWithNullQty = CheckedShoppingEntry(
            ingredientId = 20L,
            originalQuantity = null,
            boughtQuantityToDisplay = 1.0,
            boughtNumPacksToDisplay = 1
        )

        store.saveEntry(entryWithQty)
        store.saveEntry(entryWithNullQty)

        val reloadedStore = ShoppingSessionStore(context)
        val loaded = reloadedStore.loadCheckedEntries()
        assertThat(loaded).hasSize(2)
        assertThat(loaded[10L]).isEqualTo(entryWithQty)
        assertThat(loaded[20L]).isEqualTo(entryWithNullQty)
    }

    @Test
    fun `removeEntry removes existing id ignores unknown id and clearAll empties store`() {
        val entry1 = CheckedShoppingEntry(1L, 0.0, 2.0, 1)
        val entry2 = CheckedShoppingEntry(2L, 1.5, 6.0, 1)
        store.saveEntry(entry1)
        store.saveEntry(entry2)

        store.removeEntry(999L)
        assertThat(store.loadCheckedEntries()).hasSize(2)

        store.removeEntry(1L)
        assertThat(store.loadCheckedEntries()).containsExactly(2L, entry2)

        store.clearAll()
        assertThat(store.loadCheckedEntries()).isEmpty()
    }

    /**
     * Vérifie que [ShoppingSessionStore.loadCheckedEntries] retourne une map vide lorsque la valeur
     * stockée est blanche (`"   "`), et traite l'absence complète du champ `originalQty` dans un JSON
     * existant comme `originalQuantity = null`.
     */
    @Test
    fun testLoadCheckedEntries_HandlesBlankRawValueAndMissingOriginalQtyField() {
        val prefs = context.getSharedPreferences(ShoppingSessionStore.DEFAULT_PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(ShoppingSessionStore.KEY_ENTRIES, "   ").commit()
        assertThat(store.loadCheckedEntries()).isEmpty()

        val jsonWithoutOriginalQty = """[{"id":30,"boughtQty":4.0,"boughtPacks":2}]"""
        prefs.edit().putString(ShoppingSessionStore.KEY_ENTRIES, jsonWithoutOriginalQty).commit()

        val loaded = store.loadCheckedEntries()
        assertThat(loaded).containsExactly(
            30L,
            CheckedShoppingEntry(
                ingredientId = 30L,
                originalQuantity = null,
                boughtQuantityToDisplay = 4.0,
                boughtNumPacksToDisplay = 2
            )
        )
    }
}
