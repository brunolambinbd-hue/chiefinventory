package com.chefinventory.app.ui.actvity

import android.view.MenuItem
import android.view.ViewGroup
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.chefinventory.app.R
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.utils.RecipeMatchResult
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputLayout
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
 * Unit tests for [MatchRecipeInventoryActivity]: Edge-to-Edge insets, toolbar navigation,
 * externalized strings, absence of artificial cuisine dropdown, and recipe filtering logic.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MatchRecipeInventoryActivityTest {

    /**
     * Disables asynchronous SQLite auto-loading before each UI test.
     */
    @Before
    fun setUp() {
        MatchRecipeInventoryActivity.skipAutoLoadForTests = true
    }

    /**
     * Restores default auto-loading flag after each test.
     */
    @After
    fun tearDown() {
        MatchRecipeInventoryActivity.skipAutoLoadForTests = false
    }

    /**
     * Verifies Edge-to-Edge insets, externalized UI strings, and that no cuisine filter dropdown exists.
     */
    @Test
    fun testActivityAppliesInsetsAndUsesSimplifiedExternalizedUi() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java).create()
        try {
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

            val searchLayout = activity.findViewById<TextInputLayout>(R.id.tilMatchSearch)
            assertThat(searchLayout.hint.toString())
                .isEqualTo(activity.getString(R.string.match_recipes_search_hint))

            val tabLayout = activity.findViewById<TabLayout>(R.id.tabCourseFilter)
            assertThat(tabLayout.tabCount).isEqualTo(6)
            assertThat(tabLayout.getTabAt(0)?.text.toString())
                .isEqualTo(activity.getString(R.string.match_recipes_tab_all))
            assertThat(tabLayout.getTabAt(5)?.text.toString())
                .isEqualTo(activity.getString(R.string.match_recipes_tab_accompagnements))

            val cuisineId = activity.resources.getIdentifier(
                "actvCuisineFilter",
                "id",
                activity.packageName
            )
            assertThat(cuisineId).isEqualTo(0)

            val loadingView = activity.findViewById<android.view.View>(R.id.layoutMatchLoading)
            val loadingText = activity.findViewById<android.widget.TextView>(R.id.tvMatchLoading)
            assertThat(loadingView).isNotNull()
            assertThat(loadingText.text.toString())
                .isEqualTo(activity.getString(R.string.match_recipes_loading))
        } finally {
            controller.destroy()
        }
    }

    /**
     * Verifies that Up navigation finishes the activity while other menu items delegate.
     */
    @Test
    fun testHomeMenuItemFinishesActivityAndOtherItemsDelegate() {
        val controller = Robolectric.buildActivity(MatchRecipeInventoryActivity::class.java).create()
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

    /**
     * Verifies accent, ligature, case, and whitespace normalization in [MatchRecipeInventoryActivity.stripAccents].
     */
    @Test
    fun testStripAccentsNormalizesAccentsAndLigatures() {
        assertThat(MatchRecipeInventoryActivity.stripAccents("  Bœuf à l’Étuvée & Ægide  "))
            .isEqualTo("boeuf a l’etuvee & aegide")
    }

    /**
     * Verifies that [MatchRecipeInventoryActivity.filterMatches] includes pack and personal recipes equally
     * and filters strictly by multi-token text search across recipe title and structured ingredients,
     * ignoring incidental mentions in instructions, source URLs, or difficulty labels.
     */
    @Test
    fun testFilterMatchesByTextAcrossAllRecipesIncludingPersonal() {
        val personal = createMatch(
            id = 1L,
            title = "Gaufre maison",
            instructions = null,
            source = null,
            difficulty = null,
            category = "Dessert",
            allIngredients = listOf("farine", "œufs", "lait")
        )
        val french = createMatch(
            id = 2L,
            title = "Bœuf bourguignon",
            instructions = "Mijoter doucement",
            source = "Cuisine Française | https://example.org",
            difficulty = "Moyen",
            category = "Plat principal",
            allIngredients = listOf("bœuf", "carottes", "vin rouge")
        )
        val belgian = createMatch(
            id = 3L,
            title = "Chicons au gratin",
            instructions = "Faire gratiner au four",
            source = "Cuisine Belge | https://example.org",
            difficulty = "Facile",
            category = "Plat principal",
            allIngredients = listOf("chicons", "jambon blanc", "béchamel")
        )
        val pastisLandais = createMatch(
            id = 4L,
            title = "Pastis landais",
            instructions = "Verser le tout dans un moule à brioche ou à cake.",
            source = "Cuisine Française | https://fr.wikibooks.org/wiki/Pastis_landais",
            difficulty = "Moyen",
            category = "Dessert",
            allIngredients = listOf("sucre", "beurre", "farine", "eau de fleur d'oranger")
        )
        val brioche = createMatch(
            id = 5L,
            title = "Brioche",
            instructions = "Laisser lever la pâte.",
            source = "Cuisine Française | https://fr.wikibooks.org/wiki/Brioche",
            difficulty = "Facile",
            category = "Dessert",
            allIngredients = listOf("farine", "beurre", "œufs")
        )
        val all = listOf(personal, french, belgian, pastisLandais, brioche)

        assertThat(
            MatchRecipeInventoryActivity.filterMatches(
                all,
                "",
                MatchRecipeInventoryActivity.COURSE_ALL,
                emptyMap()
            )
        ).hasSize(5)

        // Multi-token across title + structured ingredient (even when absent from instructions)
        val byTitleAndIngredient = MatchRecipeInventoryActivity.filterMatches(
            all,
            "boeuf et carottes",
            MatchRecipeInventoryActivity.COURSE_ALL,
            emptyMap()
        )
        assertThat(byTitleAndIngredient.map { it.recipe.id }).containsExactly(2L)

        // Multi-token across two structured ingredients
        val byIngredients = MatchRecipeInventoryActivity.filterMatches(
            all,
            "chicons, jambon",
            MatchRecipeInventoryActivity.COURSE_ALL,
            emptyMap()
        )
        assertThat(byIngredients.map { it.recipe.id }).containsExactly(3L)

        // Ingredient present in structured list but absent from instructions must still match
        val byIngredientAbsentFromInstructions = MatchRecipeInventoryActivity.filterMatches(
            all,
            "fleur d'oranger",
            MatchRecipeInventoryActivity.COURSE_ALL,
            emptyMap()
        )
        assertThat(byIngredientAbsentFromInstructions.map { it.recipe.id }).containsExactly(4L)

        // "brioche" must NOT match "moule à brioche" in Pastis landais instructions
        val byBrioche = MatchRecipeInventoryActivity.filterMatches(
            all,
            "brioche",
            MatchRecipeInventoryActivity.COURSE_ALL,
            emptyMap()
        )
        assertThat(byBrioche.map { it.recipe.id }).containsExactly(5L)

        // Source URL / origin and difficulty must NOT cause false positives
        assertThat(
            MatchRecipeInventoryActivity.filterMatches(
                all,
                "wikibooks",
                MatchRecipeInventoryActivity.COURSE_ALL,
                emptyMap()
            )
        ).isEmpty()
        assertThat(
            MatchRecipeInventoryActivity.filterMatches(
                all,
                "moyen",
                MatchRecipeInventoryActivity.COURSE_ALL,
                emptyMap()
            )
        ).isEmpty()

        val noMatch = MatchRecipeInventoryActivity.filterMatches(
            all,
            "inexistant",
            MatchRecipeInventoryActivity.COURSE_ALL,
            emptyMap()
        )
        assertThat(noMatch).isEmpty()
    }

    /**
     * Verifies course-type tab filtering and fallback resolution order (location -> category -> title -> default Plat).
     */
    @Test
    fun testFilterMatchesByCourseTabsAndCategoryFallbackOrder() {
        val entreeFromLocation = createMatch(
            id = 1L,
            title = "Velouté de potiron",
            category = null,
            locationId = 10L
        )
        val platDefaultFallback = createMatch(
            id = 2L,
            title = "Recette secrète",
            category = null,
            locationId = null
        )
        val dessertFromTitle = createMatch(
            id = 3L,
            title = "Gâteau aux pommes",
            category = null,
            locationId = 99L
        )
        val boissonFromCategory = createMatch(
            id = 4L,
            title = "Spritz",
            category = "Boisson",
            locationId = null
        )
        val accompagnementFromCategory = createMatch(
            id = 5L,
            title = "Purée de carottes",
            category = "Accompagnement",
            locationId = null
        )
        val all = listOf(
            entreeFromLocation,
            platDefaultFallback,
            dessertFromTitle,
            boissonFromCategory,
            accompagnementFromCategory
        )
        val locations = mapOf(10L to "Entrée", 99L to "Inconnu")

        assertThat(
            MatchRecipeInventoryActivity.filterMatches(
                all,
                "",
                MatchRecipeInventoryActivity.COURSE_ENTREE,
                locations
            ).map { it.recipe.id }
        ).containsExactly(1L)

        assertThat(
            MatchRecipeInventoryActivity.filterMatches(
                all,
                "",
                MatchRecipeInventoryActivity.COURSE_PLAT,
                locations
            ).map { it.recipe.id }
        ).containsExactly(2L)

        assertThat(
            MatchRecipeInventoryActivity.filterMatches(
                all,
                "",
                MatchRecipeInventoryActivity.COURSE_DESSERT,
                locations
            ).map { it.recipe.id }
        ).containsExactly(3L)

        assertThat(
            MatchRecipeInventoryActivity.filterMatches(
                all,
                "",
                MatchRecipeInventoryActivity.COURSE_BOISSON,
                locations
            ).map { it.recipe.id }
        ).containsExactly(4L)

        assertThat(
            MatchRecipeInventoryActivity.filterMatches(
                all,
                "",
                MatchRecipeInventoryActivity.COURSE_ACCOMPAGNEMENT,
                locations
            ).map { it.recipe.id }
        ).containsExactly(5L)
    }

    /**
     * Helper creating a minimal [RecipeMatchResult] for filtering unit tests.
     *
     * @param id Recipe identifier.
     * @param title Recipe title.
     * @param instructions Optional instructions text.
     * @param source Optional source text.
     * @param difficulty Optional difficulty label.
     * @param category Optional raw category.
     * @param locationId Optional recipe location identifier.
     * @param allIngredients Structured ingredient names for text search.
     * @return Constructed [RecipeMatchResult].
     */
    private fun createMatch(
        id: Long,
        title: String,
        instructions: String? = "Étapes",
        source: String? = null,
        difficulty: String? = null,
        category: String? = "Plat principal",
        locationId: Long? = null,
        allIngredients: List<String> = emptyList()
    ): RecipeMatchResult {
        val recipe = Recipe(
            id = id,
            title = title,
            instructions = instructions,
            source = source,
            difficulty = difficulty,
            category = category,
            locationId = locationId
        )
        return RecipeMatchResult(
            recipe = recipe,
            totalRequired = 1,
            totalInStock = 1,
            missingIngredients = emptyList(),
            matchPercentage = 100.0,
            allIngredients = allIngredients
        )
    }
}
