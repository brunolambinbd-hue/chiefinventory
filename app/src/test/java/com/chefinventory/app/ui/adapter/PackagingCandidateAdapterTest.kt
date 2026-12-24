package com.chefinventory.app.ui.adapter

import android.content.Context
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.R
import com.chefinventory.app.model.OpenFoodFactsProduct
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires TDD pour [PackagingCandidateAdapter] (sélecteur visuel de packaging Open Food Facts).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PackagingCandidateAdapterTest {

    private lateinit var context: Context
    private lateinit var parent: FrameLayout

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.setTheme(R.style.Theme_ChefInventory)
        parent = FrameLayout(context)
    }

    @After
    fun tearDown() {
        coil.Coil.imageLoader(context).shutdown()
        coil.Coil.reset()
    }

    @Test
    fun `affiche nom nettoye, marque, contenance, badge Bio et declenche le clic de selection`() {
        var selected: OpenFoodFactsProduct? = null
        val adapter = PackagingCandidateAdapter { selected = it }

        val bioLasagna = OpenFoodFactsProduct(
            barcode = "8015602000466",
            productName = "lasagne integrale",
            brand = "La Bio Idea, Barbagallo",
            quantityStr = "250 g e",
            imageUrl = "file:///local/lasagna.jpg",
            isOrganic = true
        )
        val regularWater = OpenFoodFactsProduct(
            barcode = "5410013100003",
            productName = "Spa reine",
            brand = "spa",
            quantityStr = "1,5 l",
            imageUrl = "file:///local/spa.jpg",
            isOrganic = false
        )

        adapter.submitList(listOf(bioLasagna, regularWater))

        val vhBio = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(vhBio, 0)
        assertThat(vhBio.binding.tvCandidateName.text.toString()).isEqualTo("Lasagne integrale")
        assertThat(vhBio.binding.tvCandidateDetails.text.toString()).contains("La Bio Idea • 250 g")
        assertThat(vhBio.binding.tvCandidateDetails.text.toString())
            .contains(context.getString(R.string.badge_organic))
        assertThat(vhBio.binding.tvCandidateBarcode.text.toString()).isEqualTo("8015602000466")

        vhBio.binding.root.performClick()
        assertThat(selected).isEqualTo(bioLasagna)

        val vhRegular = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(vhRegular, 1)
        assertThat(vhRegular.binding.tvCandidateName.text.toString()).isEqualTo("Spa reine")
        assertThat(vhRegular.binding.tvCandidateDetails.text.toString()).isEqualTo("Spa • 1,5 l")
        assertThat(vhRegular.binding.tvCandidateDetails.text.toString())
            .doesNotContain(context.getString(R.string.badge_organic))
        assertThat(vhRegular.binding.tvCandidateBarcode.text.toString()).isEqualTo("5410013100003")
    }

    @Test
    fun `les layouts recherche packaging et fiche ingredient affichent les libelles FR et EN externalises`() {
        val inflater = android.view.LayoutInflater.from(context)
        val editBinding = com.chefinventory.app.databinding.ActivityEditIngredientBinding.inflate(inflater)
        assertThat(editBinding.btnSearchPackaging.text.toString())
            .isEqualTo(context.getString(R.string.edit_ingredient_search_packaging))

        val dialogBinding = com.chefinventory.app.databinding.DialogPackagingSearchBinding.inflate(inflater)
        assertThat(dialogBinding.btnRunPackagingSearch.text.toString())
            .isEqualTo(context.getString(R.string.packaging_search_button))
        assertThat(dialogBinding.etPackagingBrand).isNotNull()

        val enConfig = android.content.res.Configuration(context.resources.configuration)
        enConfig.setLocale(java.util.Locale.ENGLISH)
        val enContext = context.createConfigurationContext(enConfig)
        assertThat(enContext.getString(R.string.edit_ingredient_search_packaging)).contains("Search packaging")
        assertThat(enContext.getString(R.string.packaging_search_dialog_title)).contains("Choose a packaging")
        assertThat(enContext.getString(R.string.packaging_search_brand_hint)).contains("Brand")
        assertThat(enContext.getString(R.string.packaging_search_relaxed_notice, "lasagne")).contains("lasagne")
        assertThat(enContext.getString(R.string.packaging_search_rate_limited)).contains("Open Food Facts")
    }

    /**
     * Vérifie les cas limites d'affichage dans `onBindViewHolder` : repli sur le code-barres
     * lorsque `prefill` est nul, masquage des détails/code-barres vides et réinitialisation de l'image
     * lorsqu'aucune URL exploitable n'est disponible.
     */
    @Test
    fun testOnBindViewHolder_FallbackBarcodeEmptyDetailsBlankBarcodeAndMissingPhoto() {
        val adapter = PackagingCandidateAdapter {}

        val minimalProduct = OpenFoodFactsProduct(
            barcode = "3017620422003",
            productName = null,
            brand = " ,  ",
            quantityStr = null,
            imageUrl = "   ",
            isOrganic = false
        )
        val blankBarcodeProduct = OpenFoodFactsProduct(
            barcode = "   ",
            productName = "Tomates pelées",
            brand = ", mutti",
            quantityStr = "   ",
            imageUrl = null,
            isOrganic = false
        )

        adapter.submitList(listOf(minimalProduct, blankBarcodeProduct))

        val vhMinimal = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(vhMinimal, 0)
        assertThat(vhMinimal.binding.tvCandidateName.text.toString()).isEqualTo("3017620422003")
        assertThat(vhMinimal.binding.tvCandidateDetails.visibility).isEqualTo(android.view.View.GONE)
        assertThat(vhMinimal.binding.tvCandidateBarcode.visibility).isEqualTo(android.view.View.VISIBLE)
        assertThat(vhMinimal.binding.tvCandidateBarcode.text.toString()).isEqualTo("3017620422003")
        assertThat(vhMinimal.binding.ivCandidatePhoto.drawable).isNull()

        val vhBlankBarcode = adapter.onCreateViewHolder(parent, 0)
        adapter.onBindViewHolder(vhBlankBarcode, 1)
        assertThat(vhBlankBarcode.binding.tvCandidateName.text.toString()).isEqualTo("Tomates pelées")
        assertThat(vhBlankBarcode.binding.tvCandidateDetails.visibility).isEqualTo(android.view.View.VISIBLE)
        assertThat(vhBlankBarcode.binding.tvCandidateDetails.text.toString()).isEqualTo("Mutti")
        assertThat(vhBlankBarcode.binding.tvCandidateBarcode.visibility).isEqualTo(android.view.View.GONE)
        assertThat(vhBlankBarcode.binding.ivCandidatePhoto.drawable).isNull()
    }

    /**
     * Vérifie toutes les branches des helpers de formatage (`formatDisplayBrand`,
     * `formatDisplayQuantity`, `normalizeImageUrl`) et du [PackagingCandidateAdapter.DiffCallback].
     */
    @Test
    fun testFormattingHelpersAndDiffCallback_CoverAllBranches() {
        assertThat(PackagingCandidateAdapter.formatDisplayBrand(null)).isNull()
        assertThat(PackagingCandidateAdapter.formatDisplayBrand(" ,  ")).isNull()
        assertThat(PackagingCandidateAdapter.formatDisplayBrand(", barilla ")).isEqualTo("Barilla")
        assertThat(PackagingCandidateAdapter.formatDisplayBrand("De Cecco, Italie")).isEqualTo("De Cecco")

        assertThat(PackagingCandidateAdapter.formatDisplayQuantity(null)).isNull()
        assertThat(PackagingCandidateAdapter.formatDisplayQuantity("   ")).isNull()
        assertThat(PackagingCandidateAdapter.formatDisplayQuantity("500 g ℮")).isEqualTo("500 g")
        assertThat(PackagingCandidateAdapter.formatDisplayQuantity("1 L")).isEqualTo("1 L")

        assertThat(PackagingCandidateAdapter.normalizeImageUrl(null)).isNull()
        assertThat(PackagingCandidateAdapter.normalizeImageUrl("   ")).isNull()
        assertThat(PackagingCandidateAdapter.normalizeImageUrl("  https://img/a.jpg  "))
            .isEqualTo("https://img/a.jpg")

        val itemA1 = OpenFoodFactsProduct(barcode = "111", productName = "Pâtes")
        val itemA2Same = OpenFoodFactsProduct(barcode = "111", productName = "Pâtes")
        val itemA3Edited = OpenFoodFactsProduct(barcode = "111", productName = "Pâtes Bio")
        val itemB = OpenFoodFactsProduct(barcode = "222", productName = "Riz")

        assertThat(PackagingCandidateAdapter.DiffCallback.areItemsTheSame(itemA1, itemA3Edited)).isTrue()
        assertThat(PackagingCandidateAdapter.DiffCallback.areItemsTheSame(itemA1, itemB)).isFalse()
        assertThat(PackagingCandidateAdapter.DiffCallback.areContentsTheSame(itemA1, itemA2Same)).isTrue()
        assertThat(PackagingCandidateAdapter.DiffCallback.areContentsTheSame(itemA1, itemA3Edited)).isFalse()
    }
}
