package com.chefinventory.app.ui.adapter

import android.content.Context
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.model.Ingredient
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires dédiés (1-à-1) pour [ShoppingListAdapter].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ShoppingListAdapterTest {

    private lateinit var context: Context
    private lateinit var parentContainer: FrameLayout

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(com.chefinventory.app.R.style.Theme_ChefInventory)
        parentContainer = FrameLayout(context)
    }

    @Test
    fun `calculateNetMissing helper function should cover all threshold and currentQty branches`() {
        // Branch 1: targetThreshold > currentQty
        assertThat(ShoppingListAdapter.calculateNetMissing(currentQty = 2.0, targetThreshold = 10.0)).isEqualTo(8.0)
        assertThat(ShoppingListAdapter.calculateNetMissing(currentQty = -1.0, targetThreshold = 6.0)).isEqualTo(7.0)

        // Branch 2: targetThreshold <= currentQty
        assertThat(ShoppingListAdapter.calculateNetMissing(currentQty = 0.0, targetThreshold = 0.0)).isEqualTo(1.0)
        assertThat(ShoppingListAdapter.calculateNetMissing(currentQty = 5.0, targetThreshold = 3.0)).isEqualTo(1.0)
    }

    @Test
    fun `formatPackInfo helper function should cover packSize and numPacks plural branches`() {
        // PackSize <= 1.0 -> returns empty string
        assertThat(ShoppingListAdapter.formatPackInfo(packSize = 1.0, numPacks = 1)).isEmpty()

        // PackSize > 1.0, numPacks = 1 -> " (1 pack de 6)"
        assertThat(ShoppingListAdapter.formatPackInfo(packSize = 6.0, numPacks = 1)).isEqualTo(" (1 pack de 6)")

        // PackSize > 1.0, numPacks > 1 -> " (2 packs de 6)"
        assertThat(ShoppingListAdapter.formatPackInfo(packSize = 6.0, numPacks = 2)).isEqualTo(" (2 packs de 6)")
    }

    @Test
    fun `DiffCallback areItemsTheSame and areContentsTheSame should reach 100 percent coverage`() {
        val ingr1 = Ingredient(id = 10L, name = "Lait", quantity = 0.0, updatedAt = 1000L)
        val ingr1Same = Ingredient(id = 10L, name = "Lait", quantity = 0.0, updatedAt = 1000L)
        val ingr2 = Ingredient(id = 20L, name = "Beurre", quantity = 100.0, updatedAt = 1000L)

        assertThat(ShoppingListAdapter.DiffCallback.areItemsTheSame(ingr1, ingr1Same)).isTrue()
        assertThat(ShoppingListAdapter.DiffCallback.areItemsTheSame(ingr1, ingr2)).isFalse()
        assertThat(ShoppingListAdapter.DiffCallback.areContentsTheSame(ingr1, ingr1Same)).isTrue()
        assertThat(ShoppingListAdapter.DiffCallback.areContentsTheSame(ingr1, ingr2)).isFalse()
    }

    @Test
    fun `ShoppingListAdapter should bind items with unit category nulls and click listeners`() {
        var changedItem: Ingredient? = null
        var isBoughtState: Boolean? = null

        val adapter = ShoppingListAdapter { ingr, bought ->
            changedItem = ingr
            isBoughtState = bought
        }

        val unbought = Ingredient(id = 1L, name = "Œufs", quantity = 0.0, unit = "pcs", minThreshold = 6.0, packSize = 6.0, category = null)
        val bought = Ingredient(id = 2L, name = "Sucre", quantity = 1.0, unit = null, minThreshold = null, packSize = 1.0, category = "Épicerie")

        adapter.submitList(listOf(unbought, bought)) {
            val h0 = adapter.onCreateViewHolder(parentContainer, 0)
            adapter.onBindViewHolder(h0, 0)
            assertThat(h0.binding.tvQuantityToBuy.text.toString()).contains("6 pcs")
            assertThat(h0.binding.tvCategoryAndLocation.text.toString()).isEqualTo("Épicerie") // Null category fallback

            val h1 = adapter.onCreateViewHolder(parentContainer, 0)
            adapter.onBindViewHolder(h1, 1)
            assertThat(h1.binding.tvQuantityToBuy.text.toString()).contains("1")

            // Clicks
            h0.binding.cbBought.isChecked = true
            assertThat(changedItem).isEqualTo(unbought)
            assertThat(isBoughtState).isTrue()

            h0.binding.cardShoppingItem.performClick()
            assertThat(changedItem).isEqualTo(unbought)
        }
    }

    @Test
    fun `ShoppingListAdapter should handle blank unit empty category and card toggle from false to true and true to false`() {
        var changedItem: Ingredient? = null
        var isBoughtState: Boolean? = null

        val adapter = ShoppingListAdapter { ingr, bought ->
            changedItem = ingr
            isBoughtState = bought
        }

        val ingrUnbought = Ingredient(id = 3L, name = "Farine", quantity = 0.0, unit = "   ", category = "", minThreshold = 1.0)
        adapter.submitList(listOf(ingrUnbought)) {
            val vh = adapter.onCreateViewHolder(parentContainer, 0)
            adapter.onBindViewHolder(vh, 0)

            assertThat(vh.binding.tvQuantityToBuy.text.toString()).isEqualTo("1")
            assertThat(vh.binding.tvCategoryAndLocation.text.toString()).isEqualTo("Épicerie")
            assertThat(vh.binding.cbBought.isChecked).isFalse()

            // Card click toggle 1: isChecked = false -> toggles to true
            vh.binding.cardShoppingItem.performClick()
            assertThat(vh.binding.cbBought.isChecked).isTrue()
            assertThat(isBoughtState).isTrue()
            assertThat(changedItem).isEqualTo(ingrUnbought)

            // Card click toggle 2: isChecked = true -> toggles to false
            vh.binding.cardShoppingItem.performClick()
            assertThat(vh.binding.cbBought.isChecked).isFalse()
            assertThat(isBoughtState).isFalse()
            assertThat(changedItem).isEqualTo(ingrUnbought)
        }
    }

    @Test
    fun `low stock item with quantity greater than zero but at or below minThreshold should not be checked or struck through`() {
        val adapter = ShoppingListAdapter { _, _ -> }
        val lowStockMilk = Ingredient(
            id = 42L,
            name = "Lait demi-écrémé",
            quantity = 2.0,
            unit = "l",
            minThreshold = 2.0,
            packSize = 6.0,
            category = "Crémerie"
        )
        val vh = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.submitList(listOf(lowStockMilk))
        adapter.onBindViewHolder(vh, 0)

        assertThat(ShoppingListAdapter.isItemBought(currentQty = 2.0, targetThreshold = 2.0)).isFalse()
        assertThat(ShoppingListAdapter.isItemBought(currentQty = 1.0, targetThreshold = 2.0)).isFalse()
        assertThat(ShoppingListAdapter.isItemBought(currentQty = 0.0, targetThreshold = 0.0)).isFalse()
        assertThat(ShoppingListAdapter.isItemBought(currentQty = 8.0, targetThreshold = 2.0)).isTrue()

        assertThat(vh.binding.cbBought.isChecked).isFalse()
        assertThat(vh.binding.tvItemName.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG).isEqualTo(0)
    }

    @Test
    fun `shopping list screen should respect system bar insets and add spacing before dash`() {
        val rootView = android.view.LayoutInflater.from(context)
            .inflate(com.chefinventory.app.R.layout.activity_shopping_list, null, false)
        assertThat(rootView.fitsSystemWindows).isTrue()

        val adapter = ShoppingListAdapter { _, _ -> }
        val vh = adapter.onCreateViewHolder(parentContainer, 0)
        val lp = vh.binding.tvItemName.layoutParams as android.view.ViewGroup.MarginLayoutParams
        assertThat(lp.marginStart).isGreaterThan(0)
    }

    @Test
    @Config(qualifiers = "night")
    fun `item name should use light readable theme color in dark mode`() {
        val adapter = ShoppingListAdapter { _, _ -> }
        val vh = adapter.onCreateViewHolder(parentContainer, 0)
        val water = Ingredient(
            id = 55L,
            name = "Eau plate",
            quantity = 2.0,
            unit = "l",
            minThreshold = 2.0,
            packSize = 6.0,
            category = "Boissons"
        )
        adapter.submitList(listOf(water))
        adapter.onBindViewHolder(vh, 0)

        val textColor = vh.binding.tvItemName.currentTextColor
        assertThat(textColor).isNotEqualTo(0xFF212121.toInt())
        val luminance = androidx.core.graphics.ColorUtils.calculateLuminance(textColor)
        assertThat(luminance).isGreaterThan(0.5)
    }

    @Test
    fun `shopping list item displays clickable packaging thumbnail only when imageUri is present`() {
        var clickedPhotoItem: Ingredient? = null
        var boughtToggled = false
        val adapter = ShoppingListAdapter(
            onItemBoughtChanged = { _, _ -> boughtToggled = true },
            onPhotoClick = { clickedPhotoItem = it }
        )

        val withPhoto = Ingredient(
            id = 60L,
            name = "Feuilles de lasagnes",
            quantity = 0.0,
            unit = "boîte",
            minThreshold = 1.0,
            packSize = 1.0,
            category = "Pâtes",
            imageUri = "file:///local/packaging_lasagna.jpg"
        )
        val withoutPhoto = Ingredient(
            id = 61L,
            name = "Sel",
            quantity = 0.0,
            unit = "kg",
            minThreshold = 1.0,
            packSize = 1.0,
            category = "Épicerie",
            imageUri = null
        )

        adapter.submitList(listOf(withPhoto, withoutPhoto))

        val vhWithPhoto = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.onBindViewHolder(vhWithPhoto, 0)
        assertThat(vhWithPhoto.binding.ivItemPhoto.visibility).isEqualTo(android.view.View.VISIBLE)

        vhWithPhoto.binding.ivItemPhoto.performClick()
        assertThat(clickedPhotoItem).isEqualTo(withPhoto)
        assertThat(boughtToggled).isFalse()

        val vhWithoutPhoto = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.onBindViewHolder(vhWithoutPhoto, 1)
        assertThat(vhWithoutPhoto.binding.ivItemPhoto.visibility).isEqualTo(android.view.View.GONE)

        // Annuler la requête Coil asynchrone pour ne pas laisser de thread de fond actif entre les tests Robolectric
        coil.Coil.imageLoader(context).shutdown()
        coil.Coil.reset()
    }

    @Test
    fun `shopping list item displays Bio badge only for organic ingredients`() {
        val adapter = ShoppingListAdapter { _, _ -> }
        val organicLasagna = Ingredient(
            id = 70L,
            name = "Feuilles de lasagnes",
            quantity = 0.0,
            unit = "boîte",
            minThreshold = 1.0,
            category = "Pâtes",
            isOrganic = true
        )
        val regularWater = Ingredient(
            id = 71L,
            name = "Eau plate",
            quantity = 0.0,
            unit = "l",
            minThreshold = 2.0,
            category = "Boissons",
            isOrganic = false
        )

        adapter.submitList(listOf(organicLasagna, regularWater))

        val organicBadge = context.getString(com.chefinventory.app.R.string.badge_organic)
        val vhBio = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.onBindViewHolder(vhBio, 0)
        assertThat(vhBio.binding.tvCategoryAndLocation.text.toString()).contains(organicBadge)

        val vhRegular = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.onBindViewHolder(vhRegular, 1)
        assertThat(vhRegular.binding.tvCategoryAndLocation.text.toString()).doesNotContain(organicBadge)
    }
}
