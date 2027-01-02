package com.chefinventory.app.ui.actvity

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.utils.CategoryMapper
import com.chefinventory.app.utils.RecipeMatchResult
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests unitaires purs des helpers du companion object de [MatchRecipeInventoryActivity] :
 * constructeurs d'Intents, normalisation, filtrage multi-critères, onglets de type de plat.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MatchRecipeInventoryActivityLogicTest {

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun createIntent_targetsMatchRecipeInventoryActivity() {
        val intent = MatchRecipeInventoryActivity.createIntent(context)
        assertThat(intent.component?.className)
            .isEqualTo(MatchRecipeInventoryActivity::class.java.name)
    }

    @Test
    fun createEditRecipeIntent_targetsEditRecipeActivityWithRecipeId() {
        val intent = MatchRecipeInventoryActivity.createEditRecipeIntent(context, 42L)
        assertThat(intent.component?.className).isEqualTo(EditRecipeActivity::class.java.name)
        assertThat(intent.getLongExtra(EditRecipeActivity.EXTRA_RECIPE_ID, -1L)).isEqualTo(42L)
    }

    @Test
    fun resolveCourseFilterForTabPosition_mapsAllSixTabsAndFallbacks() {
        assertThat(MatchRecipeInventoryActivity.resolveCourseFilterForTabPosition(0))
            .isEqualTo(MatchRecipeInventoryActivity.COURSE_ALL)
        assertThat(MatchRecipeInventoryActivity.resolveCourseFilterForTabPosition(1))
            .isEqualTo(MatchRecipeInventoryActivity.COURSE_ENTREE)
        assertThat(MatchRecipeInventoryActivity.resolveCourseFilterForTabPosition(2))
            .isEqualTo(MatchRecipeInventoryActivity.COURSE_PLAT)
        assertThat(MatchRecipeInventoryActivity.resolveCourseFilterForTabPosition(3))
            .isEqualTo(MatchRecipeInventoryActivity.COURSE_DESSERT)
        assertThat(MatchRecipeInventoryActivity.resolveCourseFilterForTabPosition(4))
            .isEqualTo(MatchRecipeInventoryActivity.COURSE_BOISSON)
        assertThat(MatchRecipeInventoryActivity.resolveCourseFilterForTabPosition(5))
            .isEqualTo(MatchRecipeInventoryActivity.COURSE_ACCOMPAGNEMENT)
        assertThat(MatchRecipeInventoryActivity.resolveCourseFilterForTabPosition(null))
            .isEqualTo(MatchRecipeInventoryActivity.COURSE_ALL)
        assertThat(MatchRecipeInventoryActivity.resolveCourseFilterForTabPosition(99))
            .isEqualTo(MatchRecipeInventoryActivity.COURSE_ALL)
    }

    @Test
    fun extractSearchQuery_handlesNullAndNonNull() {
        assertThat(MatchRecipeInventoryActivity.extractSearchQuery(null)).isEmpty()
        assertThat(MatchRecipeInventoryActivity.extractSearchQuery("tomate")).isEqualTo("tomate")
    }

    @Test
    fun matchesCourseFilter_returnsTrueForUnknownFilterAndMatchesKnownCategories() {
        assertThat(
            MatchRecipeInventoryActivity.matchesCourseFilter(
                CategoryMapper.CATEGORY_PLAT,
                MatchRecipeInventoryActivity.COURSE_ALL
            )
        ).isTrue()
        assertThat(
            MatchRecipeInventoryActivity.matchesCourseFilter(
                CategoryMapper.CATEGORY_ENTREE,
                MatchRecipeInventoryActivity.COURSE_ENTREE
            )
        ).isTrue()
        assertThat(
            MatchRecipeInventoryActivity.matchesCourseFilter(
                CategoryMapper.CATEGORY_DESSERT,
                MatchRecipeInventoryActivity.COURSE_PLAT
            )
        ).isFalse()
    }

    @Test
    fun stripAccents_normalizesAccentsAndLigatures() {
        assertThat(MatchRecipeInventoryActivity.stripAccents("  Bœuf à l’Étuvée & Ægide  "))
            .isEqualTo("boeuf a l’etuvee & aegide")
    }

    @Test
    fun filterMatches_filtersByTextAcrossAllRecipesIncludingPersonal() {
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

        val byTitleAndIngredient = MatchRecipeInventoryActivity.filterMatches(
            all,
            "boeuf et carottes",
            MatchRecipeInventoryActivity.COURSE_ALL,
            emptyMap()
        )
        assertThat(byTitleAndIngredient.map { it.recipe.id }).containsExactly(2L)

        val byIngredients = MatchRecipeInventoryActivity.filterMatches(
            all,
            "chicons, , jambon",
            MatchRecipeInventoryActivity.COURSE_ALL,
            emptyMap()
        )
        assertThat(byIngredients.map { it.recipe.id }).containsExactly(3L)

        // Requête uniquement constituée de séparateurs -> tokens vides après filtrage -> retourne toute la liste
        assertThat(
            MatchRecipeInventoryActivity.filterMatches(
                all,
                " , + & ",
                MatchRecipeInventoryActivity.COURSE_ALL,
                emptyMap()
            )
        ).hasSize(5)

        val byIngredientAbsentFromInstructions = MatchRecipeInventoryActivity.filterMatches(
            all,
            "fleur d'oranger",
            MatchRecipeInventoryActivity.COURSE_ALL,
            emptyMap()
        )
        assertThat(byIngredientAbsentFromInstructions.map { it.recipe.id }).containsExactly(4L)

        val byBrioche = MatchRecipeInventoryActivity.filterMatches(
            all,
            "brioche",
            MatchRecipeInventoryActivity.COURSE_ALL,
            emptyMap()
        )
        assertThat(byBrioche.map { it.recipe.id }).containsExactly(5L)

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
        assertThat(
            MatchRecipeInventoryActivity.filterMatches(
                all,
                "inexistant",
                MatchRecipeInventoryActivity.COURSE_ALL,
                emptyMap()
            )
        ).isEmpty()
    }

    @Test
    fun filterMatches_filtersByCourseTabsAndCategoryFallbackOrder() {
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
