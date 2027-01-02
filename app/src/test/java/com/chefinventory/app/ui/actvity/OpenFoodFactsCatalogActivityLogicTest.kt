package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.model.OpenFoodFactsTaxonomy
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires purs des helpers du companion object de [OpenFoodFactsCatalogActivity].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenFoodFactsCatalogActivityLogicTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun createIntent_targetsOpenFoodFactsCatalogActivity() {
        val intent = OpenFoodFactsCatalogActivity.createIntent(context)
        assertThat(intent.component?.className)
            .isEqualTo(OpenFoodFactsCatalogActivity::class.java.name)
    }

    @Test
    fun createProductDetailIntent_populatesAllTaxonomyExtras() {
        val item = OpenFoodFactsTaxonomy(
            id = 42L,
            cleanName = "tomates cerises",
            category = "Fruits & Légumes",
            categoryCode = 1
        )

        val intent = OpenFoodFactsCatalogActivity.createProductDetailIntent(context, item)

        assertThat(intent.component?.className)
            .isEqualTo(OpenFoodFactsProductDetailActivity::class.java.name)
        assertThat(intent.getLongExtra(OpenFoodFactsProductDetailActivity.EXTRA_TAXONOMY_ID, -1L))
            .isEqualTo(42L)
        assertThat(intent.getStringExtra(OpenFoodFactsProductDetailActivity.EXTRA_CLEAN_NAME))
            .isEqualTo("tomates cerises")
        assertThat(intent.getStringExtra(OpenFoodFactsProductDetailActivity.EXTRA_CATEGORY))
            .isEqualTo("Fruits & Légumes")
    }

    @Test
    fun createProductDetailIntent_handlesNullCategory() {
        val item = OpenFoodFactsTaxonomy(id = 7L, cleanName = "sel fin", category = null)
        val intent = OpenFoodFactsCatalogActivity.createProductDetailIntent(context, item)
        assertThat(intent.getStringExtra(OpenFoodFactsProductDetailActivity.EXTRA_CATEGORY)).isNull()
    }

    @Test
    fun resolveAlphabetFilter_returnsNullForStarAndLetterOtherwise() {
        assertThat(
            OpenFoodFactsCatalogActivity.resolveAlphabetFilter(
                OpenFoodFactsCatalogActivity.ALL_LETTERS_SYMBOL
            )
        ).isNull()
        assertThat(OpenFoodFactsCatalogActivity.resolveAlphabetFilter("A")).isEqualTo("A")
        assertThat(OpenFoodFactsCatalogActivity.resolveAlphabetFilter("Z")).isEqualTo("Z")
    }

    @Test
    fun isBlankImportStatus_detectsNullBlankAndLiteralNullToken() {
        assertThat(OpenFoodFactsCatalogActivity.isBlankImportStatus(null)).isTrue()
        assertThat(OpenFoodFactsCatalogActivity.isBlankImportStatus("")).isTrue()
        assertThat(OpenFoodFactsCatalogActivity.isBlankImportStatus("   ")).isTrue()
        assertThat(OpenFoodFactsCatalogActivity.isBlankImportStatus("null")).isTrue()
        assertThat(OpenFoodFactsCatalogActivity.isBlankImportStatus("Ingrédient ajouté")).isFalse()
    }

    @Test
    fun normalizeSearchQuery_handlesNullAndNonNull() {
        assertThat(OpenFoodFactsCatalogActivity.normalizeSearchQuery(null)).isEmpty()
        assertThat(OpenFoodFactsCatalogActivity.normalizeSearchQuery("tomate")).isEqualTo("tomate")
    }
}
