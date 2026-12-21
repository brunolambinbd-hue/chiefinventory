package com.chefinventory.app.utils

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.model.RecipeShoppingItem
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.parabd.lib.traceability.CoveredRequirement
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Suite de tests unitaires et de non-régression pour [RecipeShoppingBeautifier]
 * (API `companion object` réutilisable et instance configurée).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecipeShoppingBeautifierTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        RecipeShoppingBeautifier.clearCache()
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        RecipeShoppingBeautifier.clearCache()
    }

    /**
     * Vérifie le cas réel rapporté : `"boule de mozzarella"` avec `supplementalInfo = "Une"`
     * devient `quantity = 1.0`, `unit = "boule"`, `ingredientName = "mozzarella"`, `supplementalInfo = null`.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testBeautify_LegacyMozzarellaBallWithUne_ExtractsQuantityAndUnitCleanly() {
        val legacyItem = RecipeShoppingItem(
            id = 7L,
            recipeId = 42L,
            recipeTitle = "Lasagnes faciles",
            ingredientName = "boule de  mozzarella,",
            quantity = null,
            unit = null,
            supplementalInfo = "Une",
            isBought = true,
            createdAt = 999L
        )

        val beautified = RecipeShoppingBeautifier.beautify(context, legacyItem)

        assertThat(beautified.id).isEqualTo(7L)
        assertThat(beautified.recipeId).isEqualTo(42L)
        assertThat(beautified.recipeTitle).isEqualTo("Lasagnes faciles")
        assertThat(beautified.isBought).isTrue()
        assertThat(beautified.createdAt).isEqualTo(999L)
        assertThat(beautified.quantity).isEqualTo(1.0)
        assertThat(beautified.unit).isEqualTo("boule")
        assertThat(beautified.ingredientName).isEqualTo("mozzarella")
        assertThat(beautified.supplementalInfo).isNull()
    }

    /**
     * Vérifie la promotion de `"Un"` / `"Une"` et la purge des articles grammaticaux orphelins
     * ainsi que la conservation des adjectifs et locutions utiles.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testBeautifyFields_HandlesArticlesAdjectivesAndPreservedPhrases() {
        // 1. "oignon" + info="Un" -> qty=1.0, info=null
        val onion = RecipeShoppingBeautifier.beautifyFields("oignon", null, null, "Un")
        assertThat(onion).isEqualTo(BeautifiedIngredientFields("oignon", 1.0, null, null))

        // 2. "oignon" + info="petit un" -> qty=1.0, info="petit"
        val smallOnion = RecipeShoppingBeautifier.beautifyFields("oignon", null, null, "petit un")
        assertThat(smallOnion).isEqualTo(BeautifiedIngredientFields("oignon", 1.0, null, "petit"))

        // 3. Quantité déjà positive + info="une" ou "petit un" -> ne jamais écraser quantity=2.0
        val existingQty = RecipeShoppingBeautifier.beautifyFields("tomates", 2.0, null, "une")
        assertThat(existingQty).isEqualTo(BeautifiedIngredientFields("tomates", 2.0, null, null))

        val existingQtyAdj = RecipeShoppingBeautifier.beautifyFields("tomates", 2.0, null, "grosse une")
        assertThat(existingQtyAdj).isEqualTo(BeautifiedIngredientFields("tomates", 2.0, null, "grosse"))

        // 4. Articles orphelins ("Du", "de la", "les") -> purgés
        val salt = RecipeShoppingBeautifier.beautifyFields("sel, du poivre et un morceau de sucre", null, null, "Du")
        assertThat(salt.supplementalInfo).isNull()
        assertThat(salt.quantity).isNull()

        val mozzaDeLa = RecipeShoppingBeautifier.beautifyFields("mozzarella", null, null, "de la")
        assertThat(mozzaDeLa.supplementalInfo).isNull()

        // 5. Locutions vagues et qualificatifs utiles -> préservés
        val butter = RecipeShoppingBeautifier.beautifyFields("beurre", null, null, "un peu de")
        assertThat(butter.supplementalInfo).isEqualTo("un peu de")
        assertThat(butter.quantity).isNull()

        val olives = RecipeShoppingBeautifier.beautifyFields("olives", null, null, "une poignée de")
        assertThat(olives.supplementalInfo).isEqualTo("une poignée de")

        val ricotta = RecipeShoppingBeautifier.beautifyFields("Ricotta", 250.0, "g", "fraîche")
        assertThat(ricotta).isEqualTo(BeautifiedIngredientFields("Ricotta", 250.0, "g", "fraîche"))

        val twoWordsUnrelated = RecipeShoppingBeautifier.beautifyFields("Ricotta", null, null, "bien fraîche")
        assertThat(twoWordsUnrelated.supplementalInfo).isEqualTo("bien fraîche")

        val twoWordsAdjNonArticle = RecipeShoppingBeautifier.beautifyFields("oignon", null, null, "petit rouge")
        assertThat(twoWordsAdjNonArticle.supplementalInfo).isEqualTo("petit rouge")

        // 6. Quantité <= 0 normalisée à null
        val zeroQty = RecipeShoppingBeautifier.beautifyFields("sel", 0.0, "   ", "   ")
        assertThat(zeroQty).isEqualTo(BeautifiedIngredientFields("sel", null, null, null))
    }

    /**
     * Vérifie la promotion d'un article `"Un "` / `"Une "` présent directement dans le nom brut
     * et la préservation des locutions figées comme `"un peu de beurre"`.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testBeautifyFields_PromotesLeadingUnUneInNameExceptFixedPhrases() {
        val rawMozza = RecipeShoppingBeautifier.beautifyFields("Une boule de mozzarella", null, null, null)
        assertThat(rawMozza).isEqualTo(BeautifiedIngredientFields("mozzarella", 1.0, "boule", null))

        val rawBottle = RecipeShoppingBeautifier.beautifyFields("une bouteille de vin blanc", null, null, null)
        assertThat(rawBottle).isEqualTo(BeautifiedIngredientFields("vin blanc", 1.0, "bouteille", null))

        val rawGarlic = RecipeShoppingBeautifier.beautifyFields("une gousse d'ail", null, null, null)
        assertThat(rawGarlic).isEqualTo(BeautifiedIngredientFields("ail", 1.0, "gousse", null))

        val unPeu = RecipeShoppingBeautifier.beautifyFields("un peu de beurre", null, null, null)
        assertThat(unPeu.quantity).isNull()
        assertThat(unPeu.ingredientName).isEqualTo("un peu de beurre")

        val onlyArticle = RecipeShoppingBeautifier.beautifyFields("une", null, null, null)
        assertThat(onlyArticle.quantity).isNull()
        assertThat(onlyArticle.ingredientName).isEqualTo("une")
    }

    /**
     * Tests de non-régression : les noms composés (`bouquet garni`, `filet mignon`) et les aliments
     * ambigus (`soupe de légumes`, `noix de muscade`, `café d'Éthiopie`) ne doivent jamais être coupés.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testBeautifyFields_NonRegressionGuardsAgainstFalseUnitExtraction() {
        val bouquetGarni = RecipeShoppingBeautifier.beautifyFields("bouquet garni", 1.0, null, null)
        assertThat(bouquetGarni.unit).isNull()
        assertThat(bouquetGarni.ingredientName).isEqualTo("bouquet garni")

        val soup = RecipeShoppingBeautifier.beautifyFields("soupe de légumes", null, null, null)
        assertThat(soup.unit).isNull()
        assertThat(soup.ingredientName).isEqualTo("soupe de légumes")

        val nutmeg = RecipeShoppingBeautifier.beautifyFields("noix de muscade", null, null, null)
        assertThat(nutmeg.unit).isNull()
        assertThat(nutmeg.ingredientName).isEqualTo("noix de muscade")

        val coffee = RecipeShoppingBeautifier.beautifyFields("café d'Éthiopie", null, null, null)
        assertThat(coffee.unit).isNull()
        assertThat(coffee.ingredientName).isEqualTo("café d'Éthiopie")

        val filetMignon = RecipeShoppingBeautifier.beautifyFields("filet mignon", 1.0, null, null)
        assertThat(filetMignon.unit).isNull()
        assertThat(filetMignon.ingredientName).isEqualTo("filet mignon")

        val unitAlone = RecipeShoppingBeautifier.beautifyFields("boule", 1.0, null, null)
        assertThat(unitAlone.unit).isNull()
        assertThat(unitAlone.ingredientName).isEqualTo("boule")

        val unitWithoutNameAfterDe = RecipeShoppingBeautifier.beautifyFields("boule de", 1.0, null, null)
        assertThat(unitWithoutNameAfterDe.unit).isNull()
        assertThat(unitWithoutNameAfterDe.ingredientName).isEqualTo("boule de")

        val unitWithoutNameAfterApostrophe = RecipeShoppingBeautifier.beautifyFields("boule d'", 1.0, null, null)
        assertThat(unitWithoutNameAfterApostrophe.unit).isNull()
        assertThat(unitWithoutNameAfterApostrophe.ingredientName).isEqualTo("boule d'")

        val unitPrefixAttached = RecipeShoppingBeautifier.beautifyFields("boulettes de boeuf", 4.0, null, null)
        assertThat(unitPrefixAttached.unit).isNull()
        assertThat(unitPrefixAttached.ingredientName).isEqualTo("boulettes de boeuf")

        val emptyUnitsList = RecipeShoppingBeautifier.beautifyFields("boule de mozzarella", 1.0, null, null, emptyList())
        assertThat(emptyUnitsList.unit).isNull()
        assertThat(emptyUnitsList.ingredientName).isEqualTo("boule de mozzarella")

        val blankName = RecipeShoppingBeautifier.beautifyFields("   ", null, null, null)
        assertThat(blankName.ingredientName).isEmpty()
    }

    /**
     * Vérifie l'idempotence, l'API instanciable et le chargement des unités avec ou sans contexte Android.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testInstanceApiIdempotenceAndContextLoading() {
        val beautifier = RecipeShoppingBeautifier(listOf(" ", "boules", "boule", "brique"))
        val rawItem = RecipeShoppingItem(
            id = 1L,
            recipeId = 2L,
            recipeTitle = "Lasagnes",
            ingredientName = "boule de mozzarella",
            quantity = null,
            unit = null,
            supplementalInfo = "Une"
        )

        val once = beautifier.beautify(rawItem)
        val twice = beautifier.beautify(once)
        assertWithMessage("beautify doit être strictement idempotent").that(twice).isEqualTo(once)

        val rawIngredient = RecipeIngredient(
            id = 5L,
            recipeId = 2L,
            ingredientName = "brique de crème fraîche",
            quantityRequired = null,
            unit = null,
            supplementalInfo = "une"
        )
        val cleanedIngredient = beautifier.beautifyRecipeIngredient(rawIngredient)
        assertThat(cleanedIngredient.quantityRequired).isEqualTo(1.0)
        assertThat(cleanedIngredient.unit).isEqualTo("brique")
        assertThat(cleanedIngredient.ingredientName).isEqualTo("crème fraîche")
        assertThat(cleanedIngredient.supplementalInfo).isNull()

        val cleanedFields = beautifier.beautifyFields("boules de mozzarella", 2.0, null, null)
        assertThat(cleanedFields).isEqualTo(BeautifiedIngredientFields("mozzarella", 2.0, "boules", null))

        // Constructeur par défaut sans argument
        val defaultBeautifier = RecipeShoppingBeautifier()
        assertThat(defaultBeautifier.beautify(rawItem)).isEqualTo(once)

        // Chargement depuis contexte Android + mise en cache
        val unitsFromCtx = RecipeShoppingBeautifier.loadCulinaryUnits(context)
        assertThat(unitsFromCtx).contains("boule")
        val cachedUnits = RecipeShoppingBeautifier.loadCulinaryUnits(context)
        assertThat(cachedUnits).isSameInstanceAs(unitsFromCtx)

        // Fallback en cas d'exception sur resources
        RecipeShoppingBeautifier.clearCache()
        val brokenContext = mock<Context>()
        whenever(brokenContext.resources).thenThrow(RuntimeException("No resources"))
        val fallbackUnits = RecipeShoppingBeautifier.loadCulinaryUnits(brokenContext)
        assertThat(fallbackUnits).isNotEmpty()
    }
}
