package com.chefinventory.app.ui.adapter

import android.content.Context
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.model.Ingredient
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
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
            assertThat(h0.binding.tvCategoryAndLocation.text.toString())
                .isEqualTo(context.getString(com.chefinventory.app.R.string.shopping_default_category)) // Null category fallback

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
            assertThat(vh.binding.tvCategoryAndLocation.text.toString())
                .isEqualTo(context.getString(com.chefinventory.app.R.string.shopping_default_category))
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
    fun `low stock item with quantity greater than zero but strictly below minThreshold should not be checked or struck through`() {
        val adapter = ShoppingListAdapter { _, _ -> }
        val lowStockMilk = Ingredient(
            id = 42L,
            name = "Lait demi-écrémé",
            quantity = 1.0,
            unit = "l",
            minThreshold = 2.0,
            packSize = 6.0,
            category = "Crémerie"
        )
        val vh = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.submitList(listOf(lowStockMilk))
        adapter.onBindViewHolder(vh, 0)

        assertThat(ShoppingListAdapter.isItemBought(currentQty = 1.0, targetThreshold = 1.0)).isTrue()
        assertThat(ShoppingListAdapter.isItemBought(currentQty = 2.0, targetThreshold = 2.0)).isTrue()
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
    fun `shopping list item displays Bio badge on line 1 and supplemental info on line 2 when present`() {
        val adapter = ShoppingListAdapter { _, _ -> }
        val organicLasagna = Ingredient(
            id = 70L,
            name = "Lasagnes",
            quantity = 0.0,
            unit = "boîte",
            minThreshold = 1.0,
            category = "Pâtes",
            supplementalInfo = "Lasaña integral • A. Barbagallo Di Mauro srl • 250 g",
            isOrganic = true
        )
        val regularWater = Ingredient(
            id = 71L,
            name = "Eau plate",
            quantity = 0.0,
            unit = "l",
            minThreshold = 2.0,
            category = "Boissons",
            supplementalInfo = "   ",
            isOrganic = false
        )
        val boughtWithInfo = Ingredient(
            id = 72L,
            name = "Café",
            quantity = 3.0,
            unit = "paquet",
            minThreshold = 1.0,
            category = null,
            supplementalInfo = "Jacqmotte Koffie Moka • 500 g",
            isOrganic = false
        )

        adapter.submitList(listOf(organicLasagna, regularWater, boughtWithInfo))

        val organicBadge = context.getString(com.chefinventory.app.R.string.badge_organic)
        val vhBio = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.onBindViewHolder(vhBio, 0)
        assertThat(vhBio.binding.tvOrganicBadge.visibility).isEqualTo(android.view.View.VISIBLE)
        assertThat(vhBio.binding.tvOrganicBadge.text.toString()).isEqualTo(organicBadge)
        assertThat(vhBio.binding.tvSupplementalInfo.visibility).isEqualTo(android.view.View.VISIBLE)
        assertThat(vhBio.binding.tvSupplementalInfo.text.toString())
            .isEqualTo("Lasaña integral • A. Barbagallo Di Mauro srl • 250 g")
        assertThat(vhBio.binding.tvCategoryAndLocation.text.toString()).isEqualTo("Pâtes")
        assertThat(vhBio.binding.tvSupplementalInfo.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG)
            .isEqualTo(0)

        val vhRegular = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.onBindViewHolder(vhRegular, 1)
        assertThat(vhRegular.binding.tvOrganicBadge.visibility).isEqualTo(android.view.View.GONE)
        assertThat(vhRegular.binding.tvSupplementalInfo.visibility).isEqualTo(android.view.View.GONE)
        assertThat(vhRegular.binding.tvSupplementalInfo.text.toString()).isEmpty()
        assertThat(vhRegular.binding.tvCategoryAndLocation.text.toString()).isEqualTo("Boissons")

        val vhBought = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.onBindViewHolder(vhBought, 2)
        assertThat(vhBought.binding.tvSupplementalInfo.visibility).isEqualTo(android.view.View.VISIBLE)
        assertThat(vhBought.binding.tvSupplementalInfo.text.toString()).isEqualTo("Jacqmotte Koffie Moka • 500 g")
        assertThat(vhBought.binding.tvSupplementalInfo.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG)
            .isNotEqualTo(0)
        assertThat(vhBought.binding.tvCategoryAndLocation.text.toString())
            .isEqualTo(context.getString(com.chefinventory.app.R.string.shopping_default_category))
    }

    @Test
    fun `checked session entry freezes displayed pack quantity strikes through text and dims card`() {
        val adapter = ShoppingListAdapter { _, _ -> }
        val water = Ingredient(
            id = 80L,
            name = "Eau plate",
            quantity = 8.0, // Déjà réapprovisionné (2 L + 6 L) mais toujours affiché barré sur la feuille
            unit = "L",
            minThreshold = 6.0,
            packSize = 6.0,
            category = "Boissons",
            supplementalInfo = "Spa Reine • 6 x 1 L"
        )
        val flour = Ingredient(
            id = 81L,
            name = "Farine",
            quantity = 0.0,
            unit = "kg",
            minThreshold = 1.0,
            packSize = 1.0,
            category = "Épicerie"
        )

        adapter.submitList(listOf(water, flour))
        adapter.setCheckedEntries(
            mapOf(
                80L to com.chefinventory.app.data.CheckedShoppingEntry(
                    ingredientId = 80L,
                    originalQuantity = 2.0,
                    boughtQuantityToDisplay = 6.0,
                    boughtNumPacksToDisplay = 1
                )
            )
        )

        val vhChecked = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.onBindViewHolder(vhChecked, 0)
        assertThat(vhChecked.binding.cbBought.isChecked).isTrue()
        assertThat(vhChecked.binding.tvQuantityToBuy.text.toString()).isEqualTo("6 L")
        assertThat(vhChecked.binding.tvItemName.text.toString()).contains("Eau plate (1 pack de 6)")
        assertThat(vhChecked.binding.tvItemName.paintFlags and android.graphics.Paint.STRIKE_THRU_TEXT_FLAG)
            .isNotEqualTo(0)
        assertThat(vhChecked.binding.cardShoppingItem.alpha).isEqualTo(ShoppingListAdapter.BOUGHT_CARD_ALPHA)

        val vhActive = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.onBindViewHolder(vhActive, 1)
        assertThat(vhActive.binding.cbBought.isChecked).isFalse()
        assertThat(vhActive.binding.cardShoppingItem.alpha).isEqualTo(ShoppingListAdapter.ACTIVE_CARD_ALPHA)

        // Retrait de la session -> repasse actif
        adapter.setCheckedEntries(emptyMap())
        val waterReset = water.copy(quantity = 2.0)
        adapter.submitList(null)
        adapter.submitList(listOf(waterReset, flour))
        adapter.onBindViewHolder(vhChecked, 0)
        assertThat(vhChecked.binding.cbBought.isChecked).isFalse()
        assertThat(vhChecked.binding.cardShoppingItem.alpha).isEqualTo(ShoppingListAdapter.ACTIVE_CARD_ALPHA)
    }

    /**
     * Vérifie que [ShoppingListAdapter.formatQuantityWithUnit] gère les cas quantité+unité,
     * quantité seule, unité seule et valeurs absentes/nulles.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testFormatQuantityWithUnit_AllCombinations() {
        assertThat(ShoppingListAdapter.formatQuantityWithUnit(context, 6.0, "L")).isEqualTo("6 L")
        assertThat(ShoppingListAdapter.formatQuantityWithUnit(context, 2.5, " kg ")).isEqualTo("2.5 kg")
        assertThat(ShoppingListAdapter.formatQuantityWithUnit(context, 3.0, null)).isEqualTo("3")
        assertThat(ShoppingListAdapter.formatQuantityWithUnit(context, 3.0, "   ")).isEqualTo("3")
        assertThat(ShoppingListAdapter.formatQuantityWithUnit(context, null, "pincée")).isEqualTo("pincée")
        assertThat(ShoppingListAdapter.formatQuantityWithUnit(context, 0.0, "botte")).isEqualTo("botte")
        assertThat(ShoppingListAdapter.formatQuantityWithUnit(context, null, null)).isEmpty()
        assertThat(ShoppingListAdapter.formatQuantityWithUnit(context, 0.0, "  ")).isEmpty()
    }

    /**
     * Vérifie que la quantité et le nom de l'ingrédient partagent la même couleur principale
     * sur la ligne de la liste de courses (pas de quantité isolée en rouge).
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testQuantityAndItemName_ShareSamePrimaryTextColor() {
        val adapter = ShoppingListAdapter { _, _ -> }
        val beef = Ingredient(
            id = 90L,
            name = "Bœuf haché",
            quantity = 0.0,
            unit = "g",
            minThreshold = 500.0,
            packSize = 500.0
        )
        adapter.submitList(listOf(beef))

        val vh = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.onBindViewHolder(vh, 0)

        assertThat(vh.binding.tvQuantityToBuy.currentTextColor)
            .isEqualTo(vh.binding.tvItemName.currentTextColor)
        assertThat(vh.binding.tvItemName.isClickable).isFalse()
    }

    /**
     * Vérifie que seul le clic sur `tvItemName` invoque `onIngredientClick` (sans cocher la case),
     * tandis que le clic sur la carte continue de basculer `cbBought`.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testItemNameClick_InvokesOnIngredientClickWithoutTogglingBought() {
        var clickedIngredient: Ingredient? = null
        var toggled = false
        val adapter = ShoppingListAdapter(
            onIngredientClick = { clickedIngredient = it },
            onItemBoughtChanged = { _, _ -> toggled = true }
        )
        val milk = Ingredient(
            id = 91L,
            name = "Lait demi-écrémé",
            quantity = 0.0,
            unit = "L",
            minThreshold = 6.0,
            packSize = 6.0
        )
        adapter.submitList(listOf(milk))

        val vh = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.onBindViewHolder(vh, 0)

        assertThat(vh.binding.tvItemName.isClickable).isTrue()
        assertThat(vh.binding.tvQuantityToBuy.isClickable).isFalse()

        vh.binding.tvItemName.performClick()

        assertThat(clickedIngredient).isEqualTo(milk)
        assertThat(toggled).isFalse()
        assertThat(vh.binding.cbBought.isChecked).isFalse()
    }

    /**
     * Vérifie les branches limites sur `supplementalInfo` blanc, `imageUri` blanc et clic sur la photo
     * lorsqu'aucun callback `onPhotoClick` n'est fourni (`onPhotoClick == null`).
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testBlankSupplementalBlankImageUriAndNullPhotoClickCallback() {
        val adapter = ShoppingListAdapter(
            onPhotoClick = null,
            onItemBoughtChanged = { _, _ -> }
        )
        val blankExtras = Ingredient(
            id = 92L,
            name = "Farine",
            quantity = 0.0,
            unit = "kg",
            minThreshold = 1.0,
            packSize = 1.0,
            supplementalInfo = "   ",
            imageUri = "   "
        )
        val withPhotoNoCallback = Ingredient(
            id = 93L,
            name = "Huile d'olive",
            quantity = 0.0,
            unit = "L",
            minThreshold = 1.0,
            packSize = 1.0,
            supplementalInfo = "  Puget  ",
            imageUri = "file:///olive_oil.jpg"
        )
        adapter.submitList(listOf(blankExtras, withPhotoNoCallback))

        val vhBlank = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.onBindViewHolder(vhBlank, 0)
        assertThat(vhBlank.binding.tvSupplementalInfo.visibility).isEqualTo(android.view.View.GONE)
        assertThat(vhBlank.binding.ivItemPhoto.visibility).isEqualTo(android.view.View.GONE)

        val vhPhoto = adapter.onCreateViewHolder(parentContainer, 0)
        adapter.onBindViewHolder(vhPhoto, 1)
        assertThat(vhPhoto.binding.tvSupplementalInfo.visibility).isEqualTo(android.view.View.VISIBLE)
        assertThat(vhPhoto.binding.tvSupplementalInfo.text.toString()).isEqualTo("Puget")
        assertThat(vhPhoto.binding.ivItemPhoto.visibility).isEqualTo(android.view.View.VISIBLE)
        vhPhoto.binding.ivItemPhoto.performClick()
    }
}
