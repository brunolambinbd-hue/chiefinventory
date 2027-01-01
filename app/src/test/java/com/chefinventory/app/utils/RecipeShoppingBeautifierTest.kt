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

    /**
     * Vérifie [RecipeShoppingBeautifier.parseToRecipeIngredient] de bout en bout sur les cas réels
     * (`Un`/`Une`, nouvelles unités, parenthèses combinées, articles orphelins, locutions préservées).
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testParseToRecipeIngredient_EndToEndRealRecipeCases() {
        val mozza = RecipeShoppingBeautifier.parseToRecipeIngredient("Une boule de  mozzarella", 10L, context)
        assertThat(mozza).isEqualTo(
            RecipeIngredient(recipeId = 10L, ingredientName = "mozzarella", quantityRequired = 1.0, unit = "boule", supplementalInfo = null)
        )

        val buffala = RecipeShoppingBeautifier.parseToRecipeIngredient("une boule de mozzarella di buffala,", 10L, context)
        assertThat(buffala).isEqualTo(
            RecipeIngredient(
                recipeId = 10L,
                ingredientName = "mozzarella di buffala",
                quantityRequired = 1.0,
                unit = "boule",
                supplementalInfo = null
            )
        )

        val onion = RecipeShoppingBeautifier.parseToRecipeIngredient("Un oignon", 10L, context)
        assertThat(onion).isEqualTo(
            RecipeIngredient(recipeId = 10L, ingredientName = "oignon", quantityRequired = 1.0, unit = null, supplementalInfo = null)
        )

        val eggplant = RecipeShoppingBeautifier.parseToRecipeIngredient("Une grosse aubergine (bio)", 10L, context)
        assertThat(eggplant).isEqualTo(
            RecipeIngredient(recipeId = 10L, ingredientName = "aubergine", quantityRequired = 1.0, unit = null, supplementalInfo = "grosse bio")
        )

        val pinchSalt = RecipeShoppingBeautifier.parseToRecipeIngredient("Une pincée de sel (suivant goût)", 10L, context)
        assertThat(pinchSalt).isEqualTo(
            RecipeIngredient(
                recipeId = 10L,
                ingredientName = "sel",
                quantityRequired = 1.0,
                unit = "pincée",
                supplementalInfo = "suivant goût"
            )
        )

        val flourSpoon = RecipeShoppingBeautifier.parseToRecipeIngredient("Une cuillère à soupe de farine.", 10L, context)
        assertThat(flourSpoon).isEqualTo(
            RecipeIngredient(
                recipeId = 10L,
                ingredientName = "farine",
                quantityRequired = 1.0,
                unit = "cuillère à soupe",
                supplementalInfo = null
            )
        )

        val butter = RecipeShoppingBeautifier.parseToRecipeIngredient("un peu de beurre", 10L, context)
        assertThat(butter.quantityRequired).isNull()
        assertThat(butter.ingredientName).isEqualTo("beurre")
        assertThat(butter.supplementalInfo).isEqualTo("un peu de")

        val olives = RecipeShoppingBeautifier.parseToRecipeIngredient("une poignée d'olives", 10L, context)
        assertThat(olives).isEqualTo(
            RecipeIngredient(recipeId = 10L, ingredientName = "olives", quantityRequired = 1.0, unit = "poignée", supplementalInfo = null)
        )

        val mozzaDeLa = RecipeShoppingBeautifier.parseToRecipeIngredient("de la mozzarella,", 10L, context)
        assertThat(mozzaDeLa).isEqualTo(
            RecipeIngredient(recipeId = 10L, ingredientName = "mozzarella", quantityRequired = null, unit = null, supplementalInfo = null)
        )

        val halfGlass = RecipeShoppingBeautifier.parseToRecipeIngredient("1/2 verre d'eau", 10L, context)
        assertThat(halfGlass).isEqualTo(
            RecipeIngredient(recipeId = 10L, ingredientName = "eau", quantityRequired = 0.5, unit = "verre", supplementalInfo = null)
        )

        val dill = RecipeShoppingBeautifier.parseToRecipeIngredient("quelques branches d'aneth", 10L, context)
        assertThat(dill).isEqualTo(
            RecipeIngredient(
                recipeId = 10L,
                ingredientName = "aneth",
                quantityRequired = null,
                unit = "branches",
                supplementalInfo = "quelques"
            )
        )

        val bouquetGarni = RecipeShoppingBeautifier.parseToRecipeIngredient("1 bouquet garni", 10L, context)
        assertThat(bouquetGarni).isEqualTo(
            RecipeIngredient(recipeId = 10L, ingredientName = "bouquet garni", quantityRequired = 1.0, unit = null, supplementalInfo = null)
        )

        // Parenthèse commençant par "un" sur un ingrédient déjà quantifié -> conservée intacte
        val quantifiedParenthesis = RecipeShoppingBeautifier.parseToRecipeIngredient("100 g de farine (un tamis fin)", 10L, context)
        assertThat(quantifiedParenthesis.quantityRequired).isEqualTo(100.0)
        assertThat(quantifiedParenthesis.supplementalInfo).isEqualTo("un tamis fin")

        // Appel avec paramètres par défaut (context = null)
        val defaultCall = RecipeShoppingBeautifier.parseToRecipeIngredient("Un citron", 11L)
        assertThat(defaultCall).isEqualTo(
            RecipeIngredient(recipeId = 11L, ingredientName = "citron", quantityRequired = 1.0, unit = null, supplementalInfo = null)
        )
    }

    /**
     * Vérifie la réparation des lignes legacy `"500"` + `"g de bœuf haché"` / `"1"` + `"l de lait"`
     * tout en bloquant l'extraction d'une unité à 1 lettre lorsqu'aucune quantité n'est présente.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testBeautifyFields_ExtractsShortMetricUnitOnlyWhenQuantityIsPresent() {
        val beef = RecipeShoppingBeautifier.beautifyFields("g de bœuf haché", 500.0, null, null)
        assertThat(beef).isEqualTo(BeautifiedIngredientFields("bœuf haché", 500.0, "g", null))

        val milk = RecipeShoppingBeautifier.beautifyFields("l de lait", 1.0, null, null)
        assertThat(milk).isEqualTo(BeautifiedIngredientFields("lait", 1.0, "l", null))

        val noQty = RecipeShoppingBeautifier.beautifyFields("g de bœuf haché", null, null, null)
        assertThat(noQty).isEqualTo(BeautifiedIngredientFields("g de bœuf haché", null, null, null))
    }

    /**
     * Vérifie le parsing et l'embellissement des préfixes d'approximation (`Environ`, `env.`, `±`, `~`, `à peu près`)
     * en préservant la forme exacte issue de la recette dans `supplementalInfo`.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testBeautify_LeadingApproximation_ExtractsQuantityUnitNameAndPreservesSourceWordInInfo() {
        // 1. Cas réel "Lasagnes faciles" : "Environ 600 g de coulis de tomates"
        val coulis = RecipeShoppingBeautifier.parseToRecipeIngredient(
            "Environ 600 g de coulis de tomates",
            42L,
            context
        )
        assertThat(coulis).isEqualTo(
            RecipeIngredient(
                recipeId = 42L,
                ingredientName = "coulis de tomates",
                quantityRequired = 600.0,
                unit = "g",
                supplementalInfo = "Environ"
            )
        )

        // 2. Cas réel "Lasagnes faciles" : "Environ 12 plaques de lasagnes sèches"
        val lasagnes = RecipeShoppingBeautifier.parseToRecipeIngredient(
            "Environ 12 plaques de lasagnes sèches",
            42L,
            context
        )
        assertThat(lasagnes).isEqualTo(
            RecipeIngredient(
                recipeId = 42L,
                ingredientName = "plaques de lasagnes sèches",
                quantityRequired = 12.0,
                unit = null,
                supplementalInfo = "Environ"
            )
        )

        // 3. Variantes sans normalisation forcée (préserve "env.", "±", "~", "à peu près")
        val milk = RecipeShoppingBeautifier.parseToRecipeIngredient("env. 250 ml de lait", 42L, context)
        assertThat(milk).isEqualTo(
            RecipeIngredient(recipeId = 42L, ingredientName = "lait", quantityRequired = 250.0, unit = "ml", supplementalInfo = "env.")
        )

        val sugar = RecipeShoppingBeautifier.parseToRecipeIngredient("± 200 g de sucre", 42L, context)
        assertThat(sugar).isEqualTo(
            RecipeIngredient(recipeId = 42L, ingredientName = "sucre", quantityRequired = 200.0, unit = "g", supplementalInfo = "±")
        )

        val broth = RecipeShoppingBeautifier.parseToRecipeIngredient("~ 1/2 l de bouillon", 42L, context)
        assertThat(broth).isEqualTo(
            RecipeIngredient(recipeId = 42L, ingredientName = "bouillon", quantityRequired = 0.5, unit = "l", supplementalInfo = "~")
        )

        // 4. Combinaison avec adjectif et parenthèses issues de la recette
        val tomatoes = RecipeShoppingBeautifier.parseToRecipeIngredient(
            "à peu près 3 grosses tomates (mûres)",
            42L,
            context
        )
        assertThat(tomatoes).isEqualTo(
            RecipeIngredient(
                recipeId = 42L,
                ingredientName = "tomates",
                quantityRequired = 3.0,
                unit = null,
                supplementalInfo = "à peu près grosses mûres"
            )
        )

        // 5. Idempotence et déduplication si currentInfo ou parenthèse legacy vaut déjà "Environ"
        val legacyWithDupInfo = RecipeShoppingBeautifier.beautifyFields(
            name = "Environ 600 g de coulis de tomates",
            quantity = null,
            unit = null,
            supplementalInfo = "environ"
        )
        assertThat(legacyWithDupInfo).isEqualTo(
            BeautifiedIngredientFields("coulis de tomates", 600.0, "g", "Environ")
        )
        val legacyWithDupParenthesis = RecipeShoppingBeautifier.beautifyFields(
            name = "Environ 600 g de coulis de tomates (environ)",
            quantity = null,
            unit = null,
            supplementalInfo = null
        )
        assertThat(legacyWithDupParenthesis).isEqualTo(
            BeautifiedIngredientFields("coulis de tomates", 600.0, "g", "Environ")
        )
        assertThat(
            RecipeShoppingBeautifier.beautifyFields(
                legacyWithDupInfo.ingredientName,
                legacyWithDupInfo.quantity,
                legacyWithDupInfo.unit,
                legacyWithDupInfo.supplementalInfo
            )
        ).isEqualTo(legacyWithDupInfo)

        // 6. Garde-fous : nombre sans nom ou quantité 0 -> non modifié
        val noName = RecipeShoppingBeautifier.beautifyFields("Environ 600", null, null, null)
        assertThat(noName).isEqualTo(BeautifiedIngredientFields("Environ 600", null, null, null))

        val zeroQty = RecipeShoppingBeautifier.beautifyFields("Environ 0 g de sel", null, null, null)
        assertThat(zeroQty).isEqualTo(BeautifiedIngredientFields("Environ 0 g de sel", null, null, null))

        val zeroDenom = RecipeShoppingBeautifier.beautifyFields("Environ 1/0 verre d'eau", null, null, null)
        assertThat(zeroDenom).isEqualTo(BeautifiedIngredientFields("Environ 1/0 verre d'eau", null, null, null))
    }

    /**
     * Vérifie le découpage défensif [RecipeShoppingBeautifier.splitCompoundIngredientLine]
     * et [RecipeShoppingBeautifier.parseToRecipeIngredients] sur les cas réels des packs IT/BE/FR
     * ainsi que tous les garde-fous anti-faux-découpages.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testSplitCompoundIngredientLineAndParseToRecipeIngredients_HandlesRealCasesAndGuardrails() {
        // 1. Cas réel "Lasagnes faciles" (pack IT) : "Du sel, du poivre et un morceau de sucre" -> 3 lignes propres
        val lasagnesSeasoning = RecipeShoppingBeautifier.parseToRecipeIngredients(
            "Du sel, du poivre et un morceau de sucre",
            42L,
            context
        )
        assertThat(lasagnesSeasoning).containsExactly(
            RecipeIngredient(recipeId = 42L, ingredientName = "sel", quantityRequired = null, unit = null, supplementalInfo = null),
            RecipeIngredient(recipeId = 42L, ingredientName = "poivre", quantityRequired = null, unit = null, supplementalInfo = null),
            RecipeIngredient(recipeId = 42L, ingredientName = "morceau de sucre", quantityRequired = 1.0, unit = null, supplementalInfo = null)
        ).inOrder()

        // 2. Combos multi-ingrédients réels (IT, BE, FR)
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("sel et poivre"))
            .containsExactly("sel", "poivre").inOrder()
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("thym, romarin, sel, poivre, basilic, huile d'olive"))
            .containsExactly("thym", "romarin", "sel", "poivre", "basilic", "huile d'olive").inOrder()
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("250 ml (1 tasse) de vin blanc, sel et poivre du moulin."))
            .containsExactly("250 ml (1 tasse) de vin blanc", "sel", "poivre du moulin").inOrder()
        assertThat(
            RecipeShoppingBeautifier.splitCompoundIngredientLine(
                "moutarde, sel, poivre et fines herbes (thym, basilic, persil, romarin, sauge)"
            )
        ).containsExactly(
            "moutarde",
            "sel",
            "poivre",
            "fines herbes (thym, basilic, persil, romarin, sauge)"
        ).inOrder()
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("1 cubes de bouillon, une branche de thym, une feuille de laurier"))
            .containsExactly("1 cubes de bouillon", "une branche de thym", "une feuille de laurier").inOrder()
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("un œuf et un jaune d'œuf,"))
            .containsExactly("un œuf", "un jaune d'œuf").inOrder()
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("Ail et persil hachés."))
            .containsExactly("Ail", "persil hachés").inOrder()
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("100 g de farine et 2 œufs"))
            .containsExactly("100 g de farine", "2 œufs").inOrder()

        // 3. Préfixe "et " orphelin (Cougnou BE) et chaîne vide/blanche
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("et 75 g de beurre."))
            .containsExactly("75 g de beurre")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("   ")).isEmpty()
        assertThat(RecipeShoppingBeautifier.parseToRecipeIngredients("   ", 42L)).isEmpty()
        assertThat(RecipeShoppingBeautifier.parseToRecipeIngredients("(bio)", 42L)).isEmpty()

        // 4. Garde-fous : décimales, parenthèses, alternatives ou / et/ou, phrases longues, ": ", ". "
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("1,5 l de lait"))
            .containsExactly("1,5 l de lait")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("300 g de riz Arborio, Carnaroli ou Vialone Nano ;"))
            .containsExactly("300 g de riz Arborio, Carnaroli ou Vialone Nano")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("cerfeuil et/ou persil,"))
            .containsExactly("cerfeuil et/ou persil")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("5 poivrons : 2 rouges, 3 verts"))
            .containsExactly("5 poivrons : 2 rouges, 3 verts")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("On utilise la même pâte. Achetez des boîtes"))
            .containsExactly("On utilise la même pâte. Achetez des boîtes")
        val longLine = "a".repeat(115) + ", b"
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine(longLine)).containsExactly(longLine)

        // 5. Garde-fous : participes de préparation, modificatifs et compléments partagés (NE PAS découper)
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("60 à 80 g de brocciu sec, dessalé puis écrasé à la fourchette,"))
            .containsExactly("60 à 80 g de brocciu sec, dessalé puis écrasé à la fourchette")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("2 gousses d'ail écrasées, sans le germe vert"))
            .containsExactly("2 gousses d'ail écrasées, sans le germe vert")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("40 g de cacao noir, non sucré en poudre"))
            .containsExactly("40 g de cacao noir, non sucré en poudre")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("3 tomates épluchées et grossièrement coupées"))
            .containsExactly("3 tomates épluchées et grossièrement coupées")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("tomates épluchées et lavées"))
            .containsExactly("tomates épluchées et lavées")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("olives vertes dénoyautées et olives noires"))
            .containsExactly("olives vertes dénoyautées et olives noires")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("500 g de feuilles et tiges vertes de fenouil"))
            .containsExactly("500 g de feuilles et tiges vertes de fenouil")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("10 g d'écorce de citron et d'orange râpées,"))
            .containsExactly("10 g d'écorce de citron et d'orange râpées")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("un peu de beurre et de farine pour les moules."))
            .containsExactly("un peu de beurre et de farine pour les moules")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("quelques feuilles de laurier, de sauge"))
            .containsExactly("quelques feuilles de laurier, de sauge")

        // 6. Cas limites parenthèses déséquilibrées / virgule en début ou double virgule / " et " dans parenthèse
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("bouillon (viandes et légumes)"))
            .containsExactly("bouillon (viandes et légumes)")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("sel ) , poivre"))
            .containsExactly("sel )", "poivre").inOrder()
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine(", sel,, poivre"))
            .containsExactly("sel", "poivre").inOrder()
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("1, sel"))
            .containsExactly("1", "sel").inOrder()
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("sel, 1"))
            .containsExactly("sel", "1").inOrder()
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("sel ) et poivre"))
            .containsExactly("sel )", "poivre").inOrder()
    }

    /**
     * Vérifie l'harmonisation Wikibooks (`cuiller`/`cuillers` → `cuillère`/`cuillères`,
     * préservation de `cuillerée(s)`, suppression des `...` et `…` en fin de texte).
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testBeautifyWikiText_CuillerSpellingAndTrailingEllipsis() {
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("1 cuiller à café de cannelle"))
            .isEqualTo("1 cuillère à café de cannelle")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("Cuiller à soupe"))
            .isEqualTo("Cuillère à soupe")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("6 cuillers à soupe d'huile d'olive"))
            .isEqualTo("6 cuillères à soupe d'huile d'olive")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("2 cuillères a soupe de citron pressé"))
            .isEqualTo("2 cuillères à soupe de citron pressé")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("1/2 cuillère a café de sel"))
            .isEqualTo("1/2 cuillère à café de sel")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("1 cuiller a soupe de lait"))
            .isEqualTo("1 cuillère à soupe de lait")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("2 c. a café de vanille"))
            .isEqualTo("2 c. à café de vanille")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("1 cuillerée a soupe de sucre"))
            .isEqualTo("1 cuillerée à soupe de sucre")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("1 cuillerée à café de sucre"))
            .isEqualTo("1 cuillerée à café de sucre")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("de la menthe…"))
            .isEqualTo("de la menthe")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("Bon appétit, et bonne soif ..."))
            .isEqualTo("Bon appétit, et bonne soif")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("Laver les abricots."))
            .isEqualTo("Laver les abricots.")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("3 Oeufs"))
            .isEqualTo("3 œufs")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("4 Œufs"))
            .isEqualTo("4 œufs")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("2 oeufs"))
            .isEqualTo("2 œufs")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("1 oeuf"))
            .isEqualTo("1 œuf")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("Œuf battu"))
            .isEqualTo("Œuf battu")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("Oeufs durs"))
            .isEqualTo("Œufs durs")
        assertThat(RecipeShoppingBeautifier.beautifyWikiText("Mélanger. Oeufs battus."))
            .isEqualTo("Mélanger. Œufs battus.")

        val parsed = RecipeShoppingBeautifier.parseToRecipeIngredient("1 cuiller à café de cannelle...", 1L)
        assertThat(parsed.quantityRequired).isEqualTo(1.0)
        assertThat(parsed.unit).isEqualTo("cuillère à café")
        assertThat(parsed.ingredientName).isEqualTo("cannelle")

        val legacyCleaned = RecipeShoppingBeautifier.beautifyFields(
            name = "de la menthe…",
            quantity = 2.0,
            unit = "cuillers à soupe",
            supplementalInfo = "selon goût..."
        )
        assertThat(legacyCleaned.ingredientName).isEqualTo("de la menthe")
        assertThat(legacyCleaned.unit).isEqualTo("cuillères à soupe")
        assertThat(legacyCleaned.supplementalInfo).isEqualTo("selon goût")
    }

    /**
     * Étape 4 : vérifie l'extraction contextuelle de `noisette(s)` et `noix` dans
     * [RecipeShoppingBeautifier.parseToRecipeIngredient] et [RecipeShoppingBeautifier.beautifyFields]
     * (unité de mesure vs fruit à coque / épice / composé figé).
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testContextualUnits_NoisetteAndNoix_ParseAndLegacyBeautify() {
        OcrVocabularyLoader.clearCache()
        RecipeShoppingBeautifier.clearCache()

        // 1. Parsing de lignes réelles : unité contextuelle noisette(s) & noix
        val curry = RecipeShoppingBeautifier.parseToRecipeIngredient("Une noisette de curry en pot", 1L)
        assertThat(curry.quantityRequired).isEqualTo(1.0)
        assertThat(curry.unit).isEqualTo("noisette")
        assertThat(curry.ingredientName).isEqualTo("curry en pot")
        assertThat(curry.supplementalInfo).isNull()

        val beurreNoisette = RecipeShoppingBeautifier.parseToRecipeIngredient("1 noisette de beurre", 1L)
        assertThat(beurreNoisette.quantityRequired).isEqualTo(1.0)
        assertThat(beurreNoisette.unit).isEqualTo("noisette")
        assertThat(beurreNoisette.ingredientName).isEqualTo("beurre")

        val beurreNoisettes = RecipeShoppingBeautifier.parseToRecipeIngredient("quelques noisettes de beurre", 1L)
        assertThat(beurreNoisettes.quantityRequired).isNull()
        assertThat(beurreNoisettes.unit).isEqualTo("noisettes")
        assertThat(beurreNoisettes.ingredientName).isEqualTo("beurre")
        assertThat(beurreNoisettes.supplementalInfo).isEqualTo("quelques")

        val noixBeurre = RecipeShoppingBeautifier.parseToRecipeIngredient("1 noix de beurre", 1L)
        assertThat(noixBeurre.quantityRequired).isEqualTo(1.0)
        assertThat(noixBeurre.unit).isEqualTo("noix")
        assertThat(noixBeurre.ingredientName).isEqualTo("beurre")

        val grosseNoixMie = RecipeShoppingBeautifier.parseToRecipeIngredient("1 grosse noix de mie de pain", 1L)
        assertThat(grosseNoixMie.quantityRequired).isEqualTo(1.0)
        assertThat(grosseNoixMie.unit).isEqualTo("noix")
        assertThat(grosseNoixMie.ingredientName).isEqualTo("mie de pain")
        assertThat(grosseNoixMie.supplementalInfo).isEqualTo("grosse")

        // 2. Parsing de lignes réelles : fruits à coque & épices préservés (unit = null)
        val toastees = RecipeShoppingBeautifier.parseToRecipeIngredient("10 noisettes toastées", 1L)
        assertThat(toastees.quantityRequired).isEqualTo(10.0)
        assertThat(toastees.unit).isNull()
        assertThat(toastees.ingredientName).isEqualTo("noisettes toastées")

        val muscade = RecipeShoppingBeautifier.parseToRecipeIngredient("Noix de muscade", 1L)
        assertThat(muscade.quantityRequired).isNull()
        assertThat(muscade.unit).isNull()
        assertThat(muscade.ingredientName).isEqualTo("Noix de muscade")

        // 3. Embellissement legacy (données déjà en base avec unit = null)
        val legacyNoisette = RecipeShoppingBeautifier.beautifyFields("Une noisette de beurre", null, null, null)
        assertThat(legacyNoisette.quantity).isEqualTo(1.0)
        assertThat(legacyNoisette.unit).isEqualTo("noisette")
        assertThat(legacyNoisette.ingredientName).isEqualTo("beurre")

        val legacyNoixBeurre = RecipeShoppingBeautifier.beautifyFields("Une noix de beurre", null, null, null)
        assertThat(legacyNoixBeurre.quantity).isEqualTo(1.0)
        assertThat(legacyNoixBeurre.unit).isEqualTo("noix")
        assertThat(legacyNoixBeurre.ingredientName).isEqualTo("beurre")

        val legacyPiemont = RecipeShoppingBeautifier.beautifyFields("noisette du Piémont", null, null, null)
        assertThat(legacyPiemont.unit).isNull()
        assertThat(legacyPiemont.ingredientName).isEqualTo("noisette du Piémont")

        val legacyCoco = RecipeShoppingBeautifier.beautifyFields("noix de coco", null, null, null)
        assertThat(legacyCoco.unit).isNull()
        assertThat(legacyCoco.ingredientName).isEqualTo("noix de coco")

        val legacyPecan = RecipeShoppingBeautifier.beautifyFields("noix de pécan", 50.0, null, null)
        assertThat(legacyPecan.quantity).isEqualTo(50.0)
        assertThat(legacyPecan.unit).isNull()
        assertThat(legacyPecan.ingredientName).isEqualTo("noix de pécan")
    }

    /**
     * Sous-catégories d'ingrédients (Option 2 — Étape 3) : vérifie que
     * [RecipeShoppingBeautifier.parseToRecipeIngredients],
     * [RecipeShoppingBeautifier.parseToRecipeIngredient] et
     * [RecipeShoppingBeautifier.beautifyRecipeIngredient] conservent intacts les sous-titres
     * (sans déplacer les parenthèses ni découper sur virgule/et) et normalisent proprement les
     * balises Wiki `=== ... ===`.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testSubHeadersPreservedIntactDuringParsingAndBeautification() {
        // 1. Parenthèse préservée dans le sous-titre (pas déplacée en supplementalInfo après ':')
        val pistouList = RecipeShoppingBeautifier.parseToRecipeIngredients("La pommade (le pistou) :", 42L)
        assertThat(pistouList).hasSize(1)
        assertThat(pistouList[0].ingredientName).isEqualTo("La pommade (le pistou) :")
        assertThat(pistouList[0].quantityRequired).isNull()
        assertThat(pistouList[0].unit).isNull()
        assertThat(pistouList[0].supplementalInfo).isNull()

        // 2. Sous-titre avec virgule et 'et' jamais découpé
        val compoundSub = RecipeShoppingBeautifier.parseToRecipeIngredients("Pour la pâte, la farce et le glaçage :", 42L)
        assertThat(compoundSub).hasSize(1)
        assertThat(compoundSub[0].ingredientName).isEqualTo("Pour la pâte, la farce et le glaçage :")

        // 3. Balises Wiki === ... === normalisées en libellé terminé par ':'
        val wikiGremolata = RecipeShoppingBeautifier.parseToRecipeIngredients("=== Pour la gremolata ===", 42L)
        assertThat(wikiGremolata).hasSize(1)
        assertThat(wikiGremolata[0].ingredientName).isEqualTo("Pour la gremolata :")

        val wikiPate = RecipeShoppingBeautifier.parseToRecipeIngredient("=== Pâte ===", 42L)
        assertThat(wikiPate.ingredientName).isEqualTo("Pâte :")
        assertThat(wikiPate.quantityRequired).isNull()
        assertThat(wikiPate.unit).isNull()
        assertThat(wikiPate.supplementalInfo).isNull()

        // 4. Idempotence dans beautifyRecipeIngredient
        val beautified = RecipeShoppingBeautifier.beautifyRecipeIngredient(pistouList[0])
        assertThat(beautified.ingredientName).isEqualTo("La pommade (le pistou) :")
        assertThat(beautified.supplementalInfo).isNull()

        // 5. Un vrai ingrédient reste parsé normalement
        val realIngr = RecipeShoppingBeautifier.parseToRecipeIngredients("1 à 2 gousses d'ail (germe ôté)", 42L)
        assertThat(realIngr).hasSize(1)
        assertThat(realIngr[0].supplementalInfo).isEqualTo("germe ôté")
    }

    /**
     * Vérifie le formatage français de liaison `"de "` / `"d'"` dans
     * [RecipeShoppingBeautifier.formatUnitAndIngredient] (voyelles, `h` muet vs `h` aspiré,
     * semi-voyelle `y` `yaourt`, prépositions déjà présentes, unité/nom vides et idempotence
     * aller-retour `parseToRecipeIngredient` -> `formatUnitAndIngredient`).
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testFormatUnitAndIngredient_FrenchPrepositionElisionAndRoundTrip() {
        // 1. Voyelles & h muet -> d'
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("cuillère à café", "anis vert en poudre"))
            .isEqualTo("cuillère à café d'anis vert en poudre")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("cuillères à soupe", "huile d'olive"))
            .isEqualTo("cuillères à soupe d'huile d'olive")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("gousses", "ail"))
            .isEqualTo("gousses d'ail")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("pincée", "herbes de Provence"))
            .isEqualTo("pincée d'herbes de Provence")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("cl", "eau"))
            .isEqualTo("cl d'eau")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("cuillère à soupe", "œufs battus"))
            .isEqualTo("cuillère à soupe d'œufs battus")

        // 2. Consonnes, h aspiré culinaire et semi-voyelle y -> de
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("g", "farine"))
            .isEqualTo("g de farine")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("noix", "beurre"))
            .isEqualTo("noix de beurre")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("g", "haricots verts"))
            .isEqualTo("g de haricots verts")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("g", "hachis de porc"))
            .isEqualTo("g de hachis de porc")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("pot", "yaourt"))
            .isEqualTo("pot de yaourt")

        // 3. Aucun doublon lorsque préposition déjà présente ou unité/nom vide
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient(null, "3 œufs"))
            .isEqualTo("3 œufs")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("   ", "sel"))
            .isEqualTo("sel")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("verre", "  "))
            .isEqualTo("verre")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("paquets", "de jambon de Parme"))
            .isEqualTo("paquets de jambon de Parme")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("verre", "à liqueur de cognac"))
            .isEqualTo("verre à liqueur de cognac")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("un peu de", "beurre"))
            .isEqualTo("un peu de beurre")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("un peu d'", "huile"))
            .isEqualTo("un peu d' huile")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("un peu d’", "eau"))
            .isEqualTo("un peu d’ eau")

        // 4. Aller-retour idempotent (parse -> display -> parse)
        val parsedAnis = RecipeShoppingBeautifier.parseToRecipeIngredient("1 cuillère à café d'anis vert en poudre", 1L)
        val displayedAnis = com.chefinventory.app.ui.actvity.EditRecipeActivity.formatIngredientForDisplay(parsedAnis)
        assertThat(displayedAnis).isEqualTo("1 cuillère à café d'anis vert en poudre")
        val reparsedAnis = RecipeShoppingBeautifier.parseToRecipeIngredient(displayedAnis, 1L)
        assertThat(reparsedAnis).isEqualTo(parsedAnis)

        val parsedNoix = RecipeShoppingBeautifier.parseToRecipeIngredient("1 noix de beurre", 1L)
        val displayedNoix = com.chefinventory.app.ui.actvity.EditRecipeActivity.formatIngredientForDisplay(parsedNoix)
        assertThat(displayedNoix).isEqualTo("1 noix de beurre")
    }

    /**
     * Option B : vérifie l'extraction ciblée de la clause finale `"et réduite en poudre"` /
     * `"réduit(e)(s) en poudre"` vers `supplementalInfo` (idempotence, affichage, fusion sans
     * doublon avec un `supplementalInfo` existant et garde-fou lorsque le nom de base est vide).
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testExtractTrailingReducedToPowder_MovesClauseToSupplementalInfo() {
        // 1. Cas réel Boissons/Doré + aller-retour affichage / re-parsing idempotent
        val parsed = RecipeShoppingBeautifier.parseToRecipeIngredient(
            "1 cuillère à café de menthe verte séchée et réduite en poudre",
            1L
        )
        assertThat(parsed.quantityRequired).isEqualTo(1.0)
        assertThat(parsed.unit).isEqualTo("cuillère à café")
        assertThat(parsed.ingredientName).isEqualTo("menthe verte séchée")
        assertThat(parsed.supplementalInfo).isEqualTo("réduite en poudre")

        val displayed = com.chefinventory.app.ui.actvity.EditRecipeActivity.formatIngredientForDisplay(parsed)
        assertThat(displayed).isEqualTo("1 cuillère à café de menthe verte séchée (réduite en poudre)")
        val reparsed = RecipeShoppingBeautifier.parseToRecipeIngredient(displayed, 1L)
        assertThat(reparsed).isEqualTo(parsed)

        // 2. Variantes virgule / espace et fusion avec supplementalInfo existant (sans doublon)
        val withExistingInfo = RecipeShoppingBeautifier.beautifyFields(
            name = "gingembre séché, réduit en poudre",
            quantity = 1.0,
            unit = "pincée",
            supplementalInfo = "bio"
        )
        assertThat(withExistingInfo.ingredientName).isEqualTo("gingembre séché")
        assertThat(withExistingInfo.supplementalInfo).isEqualTo("bio, réduit en poudre")

        val duplicateInfo = RecipeShoppingBeautifier.beautifyFields(
            name = "biscuits réduits en poudre",
            quantity = 100.0,
            unit = "g",
            supplementalInfo = "réduits en poudre"
        )
        assertThat(duplicateInfo.ingredientName).isEqualTo("biscuits")
        assertThat(duplicateInfo.supplementalInfo).isEqualTo("réduits en poudre")

        // 3. Garde-fou : base vide avant le séparateur -> inchangé
        val emptyBase = RecipeShoppingBeautifier.beautifyFields(
            name = ", réduite en poudre",
            quantity = null,
            unit = null,
            supplementalInfo = null
        )
        assertThat(emptyBase.ingredientName).isEqualTo(", réduite en poudre")
        assertThat(emptyBase.supplementalInfo).isNull()
    }

    /**
     * Vérifie que les lignes constituées uniquement d'une quantité et d'une unité (ex. `"3 feuilles"`)
     * ne dupliquent plus l'unité dans l'affichage (`"3 feuilles de feuilles"` -> `"3 feuilles"`),
     * aussi bien au parsing qu'en lecture de données legacy Room.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testUnitOnlyLine_DoesNotDuplicateUnitInDisplayOrStorage() {
        val parsed = RecipeShoppingBeautifier.parseToRecipeIngredient("3 feuilles", 1L)
        assertThat(parsed.quantityRequired).isEqualTo(3.0)
        assertThat(parsed.unit).isNull()
        assertThat(parsed.ingredientName).isEqualTo("feuilles")
        assertThat(com.chefinventory.app.ui.actvity.EditRecipeActivity.formatIngredientForDisplay(parsed))
            .isEqualTo("3 feuilles")

        // Défense en profondeur pour une ligne legacy déjà en Room avec unit == ingredientName
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("feuilles", "feuilles"))
            .isEqualTo("feuilles")
        assertThat(RecipeShoppingBeautifier.formatUnitAndIngredient("Feuilles", "feuilles"))
            .isEqualTo("Feuilles")
    }

    /**
     * Vérifie que [RecipeShoppingBeautifier.splitCompoundIngredientLine] préserve sur une seule ligne
     * les qualificatifs de préparation (`écaillée`, `épaisse`), les fourchettes numériques
     * (`entre 0,5 et 6 piments`) et les notes contextuelles (`Suivant ...`, `, seulement ...`).
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testSplitCompoundIngredientLine_PreservesFishModifiersNumericRangesAndNotes() {
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("1 belle carpe de 1,2 kg, écaillée"))
            .containsExactly("1 belle carpe de 1,2 kg, écaillée")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("1 kg de morue séchée, épaisse"))
            .containsExactly("1 kg de morue séchée, épaisse")
        assertThat(RecipeShoppingBeautifier.splitCompoundIngredientLine("entre 0,5 et 6 piments"))
            .containsExactly("entre 0,5 et 6 piments")
        assertThat(
            RecipeShoppingBeautifier.splitCompoundIngredientLine(
                "Suivant les habitudes de chacun, les proportions peuvent changer."
            )
        ).containsExactly("Suivant les habitudes de chacun, les proportions peuvent changer")
        assertThat(
            RecipeShoppingBeautifier.splitCompoundIngredientLine(
                "Il n'y a pas de lard dans la véritable tarte à l'oignon alsacienne, seulement de l'oignon."
            )
        ).containsExactly("Il n'y a pas de lard dans la véritable tarte à l'oignon alsacienne, seulement de l'oignon")
    }

    /**
     * Vérifie que [RecipeShoppingBeautifier.beautifyFields] / [RecipeShoppingBeautifier.parseToRecipeIngredient] retire un
     * verbe introducteur devant une quantité ou un article quantitatif (ex. `"Prendre 240 g de farine de pois chiches"`,
     * `"ajouter éventuellement un peu de sucre"`, `"Prévoir un bouquet de persil"`) tout en
     * laissant intact un préfixe sans nom d'ingrédient (`"Prendre 200"`).
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testExtractLeadingActionVerb_StructuresQuantityAndAlignsAllScreens() {
        // 1. Cas réel Panisse : quantité + unité + nom correctement extraits
        val panisse = RecipeShoppingBeautifier.parseToRecipeIngredient(
            "Prendre 240 g de farine de pois chiches",
            1L
        )
        assertThat(panisse.quantityRequired).isEqualTo(240.0)
        assertThat(panisse.unit).isEqualTo("g")
        assertThat(panisse.ingredientName).isEqualTo("farine de pois chiches")
        assertThat(panisse.supplementalInfo).isNull()

        // 2. Cas réel Lassi sucré : verbe + adverbe "éventuellement" + "un peu de"
        val lassi = RecipeShoppingBeautifier.parseToRecipeIngredient(
            "ajouter éventuellement un peu de sucre",
            1L
        )
        assertThat(lassi.quantityRequired).isNull()
        assertThat(lassi.unit).isNull()
        assertThat(lassi.ingredientName).isEqualTo("sucre")
        assertThat(lassi.supplementalInfo).isEqualTo("un peu de, éventuellement")

        // 3. Promotion récursive d'un article singulier ("Prévoir un sachet de levure")
        val levure = RecipeShoppingBeautifier.parseToRecipeIngredient(
            "Prévoir un sachet de levure",
            1L
        )
        assertThat(levure.quantityRequired).isEqualTo(1.0)
        assertThat(levure.unit).isEqualTo("sachet")
        assertThat(levure.ingredientName).isEqualTo("levure")

        // 4. Garde-fou : aucun nom après la quantité ("Prendre 200") -> inchangé
        val noName = RecipeShoppingBeautifier.beautifyFields("Prendre 200", null, null, null)
        assertThat(noName.ingredientName).isEqualTo("Prendre 200")
        assertThat(noName.quantity).isNull()
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun testLoadVocabularySafelyFallbackAndBeautifyRecipeIngredientUnitBranches() {
        // 1. Context mocké levant une exception -> OcrVocabularyLoader bascule proprement sur le vocabulaire par défaut
        val throwingContext = mock<android.content.Context>()
        whenever(throwingContext.resources).thenThrow(RuntimeException("Resources unavailable"))

        assertThat(RecipeShoppingBeautifier.loadVocabularySafely(throwingContext)).isNotNull()
        assertThat(RecipeShoppingBeautifier.isSubHeaderLine("Pour la pâte :", throwingContext)).isTrue()
        assertThat(RecipeShoppingBeautifier.isSubHeaderLine("200 g de farine", throwingContext)).isFalse()

        // 2. beautifyRecipeIngredient avec quantityRequired == null et unit blanc vs non blanc (L368)
        val blankUnit = RecipeIngredient(
            id = 1L,
            recipeId = 1L,
            ingredientName = "Pour la sauce :",
            quantityRequired = null,
            unit = "   "
        )
        val beautifiedBlankUnit = RecipeShoppingBeautifier.beautifyRecipeIngredient(blankUnit)
        assertThat(beautifiedBlankUnit.ingredientName).startsWith("Pour la sauce")
        assertThat(beautifiedBlankUnit.supplementalInfo).isNull()

        val nonBlankUnit = RecipeIngredient(
            id = 2L,
            recipeId = 1L,
            ingredientName = "sel fin",
            quantityRequired = null,
            unit = "pincée"
        )
        val beautifiedNonBlankUnit = RecipeShoppingBeautifier.beautifyRecipeIngredient(nonBlankUnit)
        assertThat(beautifiedNonBlankUnit.ingredientName).isEqualTo("sel fin")
        assertThat(beautifiedNonBlankUnit.unit).isEqualTo("pincée")
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun testInternalCompoundSplittingHelpers_Intensive() {
        // 1. stripLeadingConjunction
        assertThat(RecipeShoppingBeautifier.stripLeadingConjunction("et 75 g de beurre")).isEqualTo("75 g de beurre")
        assertThat(RecipeShoppingBeautifier.stripLeadingConjunction("ET du sel")).isEqualTo("du sel")
        assertThat(RecipeShoppingBeautifier.stripLeadingConjunction("farine")).isEqualTo("farine")

        // 2. isNonSplittableLine (longueur > max, ": ", ". ", fourchette, "ou" hors parenthèses vs dans parenthèses)
        assertThat(RecipeShoppingBeautifier.isNonSplittableLine("a".repeat(200))).isTrue()
        assertThat(RecipeShoppingBeautifier.isNonSplittableLine("Pour la pâte : farine, beurre")).isTrue()
        assertThat(RecipeShoppingBeautifier.isNonSplittableLine("Sel. Poivre")).isTrue()
        assertThat(RecipeShoppingBeautifier.isNonSplittableLine("entre 2 et 3 tomates")).isTrue()
        assertThat(RecipeShoppingBeautifier.isNonSplittableLine("beurre ou margarine")).isTrue()
        assertThat(RecipeShoppingBeautifier.isNonSplittableLine("2 tomates (rouges ou jaunes), 1 oignon")).isFalse()

        // 3. isDecimalComma
        assertThat(RecipeShoppingBeautifier.isDecimalComma(",5", 0)).isFalse()
        assertThat(RecipeShoppingBeautifier.isDecimalComma("1,5 kg", 1)).isTrue()
        assertThat(RecipeShoppingBeautifier.isDecimalComma("sel, poivre", 3)).isFalse()

        // 4. splitTopLevelCommas (virgules décimales, parenthèses imbriquées, parenthèse fermante orpheline)
        assertThat(RecipeShoppingBeautifier.splitTopLevelCommas("1,5 kg de carottes (lavées, pelées), 2 oignons"))
            .containsExactly("1,5 kg de carottes (lavées, pelées)", "2 oignons").inOrder()
        assertThat(RecipeShoppingBeautifier.splitTopLevelCommas("sel), poivre"))
            .containsExactly("sel)", "poivre").inOrder()

        // 5. isModifierOrParticipleSegment, endsWithPreparationParticiple & areValidCommaSegments
        assertThat(RecipeShoppingBeautifier.isModifierOrParticipleSegment("sans peau")).isTrue()
        assertThat(RecipeShoppingBeautifier.isModifierOrParticipleSegment("épluchées")).isTrue()
        assertThat(RecipeShoppingBeautifier.isModifierOrParticipleSegment("2 oignons")).isFalse()
        assertThat(RecipeShoppingBeautifier.endsWithPreparationParticiple("3 tomates épluchées")).isTrue()
        assertThat(RecipeShoppingBeautifier.endsWithPreparationParticiple("3 tomates")).isFalse()
        assertThat(RecipeShoppingBeautifier.areValidCommaSegments(listOf("1 carpe", "écaillée"))).isFalse()
        assertThat(RecipeShoppingBeautifier.areValidCommaSegments(listOf("du sel", "du poivre"))).isTrue()

        // 6. findTopLevelEtIndex & splitTopLevelEt
        assertThat(RecipeShoppingBeautifier.findTopLevelEtIndex("tomates (pelées et épépinées) et oignons")).isEqualTo(29)
        assertThat(RecipeShoppingBeautifier.findTopLevelEtIndex("tomates (pelées et épépinées)")).isEqualTo(-1)
        assertThat(RecipeShoppingBeautifier.splitTopLevelEt("sel")).containsExactly("sel")
        assertThat(RecipeShoppingBeautifier.splitTopLevelEt("sel et poivre")).containsExactly("sel", "poivre").inOrder()
        assertThat(RecipeShoppingBeautifier.splitTopLevelEt("tomates épluchées et épépinées"))
            .containsExactly("tomates épluchées et épépinées")
        assertThat(RecipeShoppingBeautifier.splitTopLevelEt("200 g de farine et sucre"))
            .containsExactly("200 g de farine et sucre")
        assertThat(RecipeShoppingBeautifier.splitTopLevelEt("200 g de farine et 100 g de sucre"))
            .containsExactly("200 g de farine", "100 g de sucre").inOrder()
    }

    @Test
    @CoveredRequirement("4.5.1.2")
    fun testInternalFieldBeautificationHelpers_Intensive() {
        // 1. cleanNameText & normalizeOptionalText
        assertThat(RecipeShoppingBeautifier.cleanNameText("  farine   de blé... ")).isEqualTo("farine de blé")
        assertThat(RecipeShoppingBeautifier.normalizeOptionalText(null)).isNull()
        assertThat(RecipeShoppingBeautifier.normalizeOptionalText("   ")).isNull()
        assertThat(RecipeShoppingBeautifier.normalizeOptionalText("  très   fin ")).isEqualTo("très fin")

        // 2. resolveSupplementalInfo (locution préservée, article singulier, orphelin, adjectif+article, article+qualificatif, normal)
        assertThat(RecipeShoppingBeautifier.resolveSupplementalInfo("un peu de", null)).isEqualTo(null to "un peu de")
        assertThat(RecipeShoppingBeautifier.resolveSupplementalInfo("une", null)).isEqualTo(1.0 to null)
        assertThat(RecipeShoppingBeautifier.resolveSupplementalInfo("une", 2.0)).isEqualTo(2.0 to null)
        assertThat(RecipeShoppingBeautifier.resolveSupplementalInfo("du", null)).isEqualTo(null to null)
        assertThat(RecipeShoppingBeautifier.resolveSupplementalInfo("grosse une bio", null)).isEqualTo(1.0 to "grosse bio")
        assertThat(RecipeShoppingBeautifier.resolveSupplementalInfo("grosse une", 3.0)).isEqualTo(3.0 to "grosse")
        assertThat(RecipeShoppingBeautifier.resolveSupplementalInfo("une belle", null)).isEqualTo(1.0 to "belle")
        assertThat(RecipeShoppingBeautifier.resolveSupplementalInfo("frais", null)).isEqualTo(null to "frais")

        // 3. promoteLeadingSingularArticle
        assertThat(RecipeShoppingBeautifier.promoteLeadingSingularArticle("un peu de sucre")).isNull()
        assertThat(RecipeShoppingBeautifier.promoteLeadingSingularArticle("sucre")).isNull()
        assertThat(RecipeShoppingBeautifier.promoteLeadingSingularArticle("une pomme")).isEqualTo("pomme")

        // 4. extractLeadingApproximation & extractLeadingActionVerb
        val approx = RecipeShoppingBeautifier.extractLeadingApproximation("Environ 500 g de tomates", null, listOf("g"))
        assertThat(approx?.quantity).isEqualTo(500.0)
        assertThat(approx?.unit).isEqualTo("g")
        assertThat(approx?.ingredientName).isEqualTo("tomates")
        assertThat(approx?.supplementalInfo).isEqualTo("Environ")
        assertThat(RecipeShoppingBeautifier.extractLeadingApproximation("tomates", null, listOf("g"))).isNull()

        val verb = RecipeShoppingBeautifier.extractLeadingActionVerb("Ajouter 200 g de farine", null, listOf("g"))
        assertThat(verb?.quantity).isEqualTo(200.0)
        assertThat(verb?.ingredientName).isEqualTo("farine")
        assertThat(RecipeShoppingBeautifier.extractLeadingActionVerb("farine", null, listOf("g"))).isNull()

        // 5. mergeSupplementalParts (dédoublonnage insensible à la casse)
        assertThat(RecipeShoppingBeautifier.mergeSupplementalParts("Environ", "grosses", "bio"))
            .isEqualTo("Environ grosses bio")
        assertThat(RecipeShoppingBeautifier.mergeSupplementalParts("Environ", "environ", "ENVIRON"))
            .isEqualTo("Environ")
        assertThat(RecipeShoppingBeautifier.mergeSupplementalParts("Environ", null, null))
            .isEqualTo("Environ")

        // 6. extractLeadingUnitWithPreposition
        assertThat(RecipeShoppingBeautifier.extractLeadingUnitWithPreposition("bouquet de persil", listOf("bouquet", "g"), false))
            .isEqualTo("bouquet" to "persil")
        assertThat(RecipeShoppingBeautifier.extractLeadingUnitWithPreposition("g de sel", listOf("g"), false)).isNull()
        assertThat(RecipeShoppingBeautifier.extractLeadingUnitWithPreposition("g de sel", listOf("g"), true))
            .isEqualTo("g" to "sel")
        assertThat(RecipeShoppingBeautifier.extractLeadingUnitWithPreposition("bouquet garni", listOf("bouquet"), false)).isNull()

        // 7. extractTrailingReducedToPowder
        assertThat(RecipeShoppingBeautifier.extractTrailingReducedToPowder("menthe séchée et réduite en poudre", null))
            .isEqualTo("menthe séchée" to "réduite en poudre")
        assertThat(RecipeShoppingBeautifier.extractTrailingReducedToPowder("menthe séchée et réduite en poudre", "bio"))
            .isEqualTo("menthe séchée" to "bio, réduite en poudre")
        assertThat(RecipeShoppingBeautifier.extractTrailingReducedToPowder("menthe séchée et réduite en poudre", "réduite en poudre"))
            .isEqualTo("menthe séchée" to "réduite en poudre")
        assertThat(RecipeShoppingBeautifier.extractTrailingReducedToPowder(", réduite en poudre", null))
            .isEqualTo(", réduite en poudre" to null)
        assertThat(RecipeShoppingBeautifier.extractTrailingReducedToPowder("menthe fraîche", "bio"))
            .isEqualTo("menthe fraîche" to "bio")

        // 8. resolveBeautifierRules : cache par référence OcrVocabulary et invalidation via clearCache()
        RecipeShoppingBeautifier.clearCache()
        val vocabA = OcrVocabulary(
            beautifierAspiratedHCulinaryPrefixes = listOf("haricot"),
            beautifierOrphanGrammaticalArticles = listOf("du"),
            beautifierKnownAdjectives = listOf("grosse"),
            beautifierNonExtractablePrefixUnits = listOf("soupe"),
            beautifierShortMetricUnitsRequiringQuantity = listOf("g")
        )
        val vocabB = vocabA.copy(beautifierKnownAdjectives = listOf("petit"))
        val rulesA1 = RecipeShoppingBeautifier.resolveBeautifierRules(vocabA)
        val rulesA2 = RecipeShoppingBeautifier.resolveBeautifierRules(vocabA)
        val rulesB = RecipeShoppingBeautifier.resolveBeautifierRules(vocabB)
        assertThat(rulesA2).isSameInstanceAs(rulesA1)
        assertThat(rulesB).isNotSameInstanceAs(rulesA1)
        assertThat(rulesB.knownAdjectives).containsExactly("petit")
        RecipeShoppingBeautifier.clearCache()
    }
}
