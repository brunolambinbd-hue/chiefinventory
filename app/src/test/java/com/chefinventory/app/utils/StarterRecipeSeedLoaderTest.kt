package com.chefinventory.app.utils

import android.content.Context
import android.content.res.AssetManager
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.model.Location
import com.chefinventory.app.model.LocationType
import com.google.common.truth.Truth.assertThat
import com.parabd.lib.traceability.CoveredRequirement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StarterRecipeSeedLoaderTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testImportSeedListToDatabase_ExistingRecipeWithBlankInstructionsAndUnknownCategory() = runTest {
        val initialSeed = StarterRecipeSeedLoader.SeedRecipe(
            title = "Soupe de poireaux v2",
            category = "Entrée",
            cuisineOrigin = null,
            prepTimeMinutes = 15,
            cookTimeMinutes = 20,
            servings = 4,
            imageUrl = null,
            ingredients = listOf("2 poireaux"),
            instructions = listOf("   "),
            sourceUrl = null
        )

        // Insert recipe with blank instructions ("   ") -> currentInstr.isBlank() == true
        val result1 = StarterRecipeSeedLoader.importSeedListToDatabase(listOf(initialSeed), db)
        assertThat(result1.insertedCount).isEqualTo(1)

        // Update locationId to -1L
        val recipeDao = db.recipeDao()
        val existingWithIngr = recipeDao.getAllRecipesWithIngredients().first { it.recipe.title == "Soupe de poireaux v2" }
        recipeDao.updateRecipe(existingWithIngr.recipe.copy(locationId = -1L, instructions = "   "))

        // Re-import with unknown category "Inconnue999" (matchedCat == null) -> covers L188 isBlank() == true and L203 matchedCat == null
        val updateSeed = StarterRecipeSeedLoader.SeedRecipe(
            title = "Soupe de poireaux v2",
            category = "Inconnue999",
            cuisineOrigin = null,
            prepTimeMinutes = 15,
            cookTimeMinutes = 20,
            servings = 4,
            imageUrl = null,
            ingredients = listOf("2 poireaux"),
            instructions = listOf("Mijoter 20 min."),
            sourceUrl = null
        )

        val result2 = StarterRecipeSeedLoader.importSeedListToDatabase(listOf(updateSeed), db)
        assertThat(result2.updatedCount).isEqualTo(1)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadSeedRecipesFromAssetFile_WithNonObjectAndBlankTitleElements() {
        val jsonArrayStr = """
            [
              "chaine_non_objet",
              {"title": "   "},
              {"title": "Tarte aux fraises", "category": "Dessert"}
            ]
        """.trimIndent()

        val mockAssets = mock<AssetManager> {
            on { open("test_invalid_seeds.json") } doReturn jsonArrayStr.byteInputStream()
        }
        val mockContext = mock<Context> {
            on { assets } doReturn mockAssets
        }

        val recipes = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(mockContext, "test_invalid_seeds.json")

        assertThat(recipes).hasSize(1)
        assertThat(recipes.first().title).isEqualTo("Tarte aux fraises")
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testImportSeedListToDatabase_ExistingRecipeWithEmptyInstructionsAndNullCategory() = runTest {
        val initialSeed = StarterRecipeSeedLoader.SeedRecipe(
            title = "Soupe de légumes",
            category = "Entrée",
            cuisineOrigin = null,
            prepTimeMinutes = 10,
            cookTimeMinutes = 15,
            servings = 4,
            imageUrl = null,
            ingredients = listOf("2 carottes"),
            instructions = emptyList(),
            sourceUrl = null
        )

        // Initial insertion with empty instructions and null source
        val result1 = StarterRecipeSeedLoader.importSeedListToDatabase(listOf(initialSeed), db)
        assertThat(result1.insertedCount).isEqualTo(1)

        // Manually update instructions to null in database to test L194 (existing.recipe.instructions ?: "" null branch)
        val recipeDao = db.recipeDao()
        val existingWithIngr = recipeDao.getAllRecipesWithIngredients().first { it.recipe.title == "Soupe de légumes" }
        recipeDao.updateRecipe(existingWithIngr.recipe.copy(instructions = null))

        // Second import with empty instructions on existing recipe that also has empty instructions
        val updateSeed = StarterRecipeSeedLoader.SeedRecipe(
            title = "Soupe de légumes",
            category = "SaisonInconnue",
            cuisineOrigin = null,
            prepTimeMinutes = 10,
            cookTimeMinutes = 15,
            servings = 4,
            imageUrl = null,
            ingredients = emptyList(),
            instructions = emptyList(),
            sourceUrl = null
        )

        val result2 = StarterRecipeSeedLoader.importSeedListToDatabase(listOf(updateSeed), db)
        assertThat(result2.updatedCount).isEqualTo(1)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseSeedRecipeJsonObject_BlankTitleAndMissingArrayKeys() {
        // 1. Blank title returns null (L82)
        val blankTitleJson = JSONObject().apply { put("title", "   ") }
        assertThat(StarterRecipeSeedLoader.parseSeedRecipeJsonObject(blankTitleJson)).isNull()

        // 2. Missing ingredients/instructions arrays (L92)
        val noArrayJson = JSONObject().apply {
            put("title", "Soupe simple")
            put("category", "Entrée")
        }
        val parsedNoArray = StarterRecipeSeedLoader.parseSeedRecipeJsonObject(noArrayJson)
        assertThat(parsedNoArray).isNotNull()
        assertThat(parsedNoArray?.ingredients).isEmpty()
        assertThat(parsedNoArray?.instructions).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testImportSeedListToDatabase_WithPantryLocationInDatabase() = runTest {
        // Insert a non-recipe location (LocationType.INGREDIENT) to test L156 & L165 LocationType.RECIPE filtering
        val locationDao = db.locationDao()
        locationDao.insert(Location(name = "Frigo Inox", parentId = null, type = LocationType.INGREDIENT))

        val seed = StarterRecipeSeedLoader.SeedRecipe(
            title = "Soupe de poireaux",
            category = "Entrée",
            cuisineOrigin = "Belgique",
            prepTimeMinutes = 15,
            cookTimeMinutes = 20,
            servings = 4,
            imageUrl = null,
            ingredients = listOf("2 poireaux"),
            instructions = listOf("Cuire à l'eau."),
            sourceUrl = null
        )

        val result = StarterRecipeSeedLoader.importSeedListToDatabase(listOf(seed), db)
        assertThat(result.insertedCount).isEqualTo(1)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testParseSeedRecipeJsonObject_BlankLinesAndNulls() {
        val json = JSONObject().apply {
            put("title", "Tarte aux fraises")
            put("category", "Dessert")
            put("prepTimeMinutes", 15)
            put("cookTimeMinutes", 20)
            put("servings", 4)
            put("cuisineOrigin", "")
            put("imageUrl", "")
            put("sourceUrl", "")
            put("ingredients", JSONArray().apply {
                put("200 g de farine")
                put("   ")
            })
            put("instructions", JSONArray().apply {
                put("Cuire au four.")
                put("   ")
            })
        }

        val parsed = StarterRecipeSeedLoader.parseSeedRecipeJsonObject(json)
        assertThat(parsed).isNotNull()
        assertThat(parsed?.title).isEqualTo("Tarte aux fraises")
        assertThat(parsed?.ingredients).containsExactly("200 g de farine")
        assertThat(parsed?.instructions).containsExactly("Cuire au four.")
        assertThat(parsed?.cuisineOrigin).isNull()
        assertThat(parsed?.imageUrl).isNull()
        assertThat(parsed?.sourceUrl).isNull()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testImportSeedListToDatabase_ExistingRecipeWithAllFieldsAssigned() = runTest {
        val initialSeed = StarterRecipeSeedLoader.SeedRecipe(
            title = "Omelette aux fines herbes",
            category = "Plat principal",
            cuisineOrigin = "France",
            prepTimeMinutes = 10,
            cookTimeMinutes = 5,
            servings = 2,
            imageUrl = "https://example.com/omelette.jpg",
            ingredients = listOf("3 oeufs"),
            instructions = listOf("Casser les oeufs."),
            sourceUrl = "https://example.com/source"
        )

        // Initial insertion
        val result1 = StarterRecipeSeedLoader.importSeedListToDatabase(listOf(initialSeed), db)
        assertThat(result1.insertedCount).isEqualTo(1)

        // Second import with blank image/source on same existing recipe (tests L177, L178, L179, L180 else branches)
        val updateSeed = StarterRecipeSeedLoader.SeedRecipe(
            title = "Omelette aux fines herbes",
            category = "Plat principal",
            cuisineOrigin = null,
            prepTimeMinutes = 10,
            cookTimeMinutes = 5,
            servings = 2,
            imageUrl = null,
            ingredients = emptyList(),
            instructions = listOf("Casser les oeufs."),
            sourceUrl = null
        )

        val result2 = StarterRecipeSeedLoader.importSeedListToDatabase(listOf(updateSeed), db)
        assertThat(result2.updatedCount).isEqualTo(1)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testImportSeedListToDatabase_CustomCategoryAndLocationIdMinusOne() = runTest {
        val customCatSeed = StarterRecipeSeedLoader.SeedRecipe(
            title = "Plat Spécial Inconnu",
            category = "CustomCategory999",
            cuisineOrigin = "",
            prepTimeMinutes = 15,
            cookTimeMinutes = 15,
            servings = 4,
            imageUrl = "",
            ingredients = listOf("100 g de sucre"),
            instructions = listOf("Mélanger tout."),
            sourceUrl = ""
        )

        // Insert new recipe with custom category (normCat == null L160 & L173) and empty fullSource (L237)
        val result1 = StarterRecipeSeedLoader.importSeedListToDatabase(listOf(customCatSeed), db)
        assertThat(result1.insertedCount).isEqualTo(1)

        // Manually update locationId to -1L in database to test L193 (locationId == -1L branch)
        val recipeDao = db.recipeDao()
        val existingWithIngr = recipeDao.getAllRecipesWithIngredients().first { it.recipe.title == "Plat Spécial Inconnu" }
        recipeDao.updateRecipe(existingWithIngr.recipe.copy(locationId = -1L, instructions = ""))

        // Re-import seed recipe with instructions to trigger update with locationId = -1L and empty seedImage = ""
        val result2 = StarterRecipeSeedLoader.importSeedListToDatabase(listOf(customCatSeed), db)
        assertThat(result2.updatedCount).isEqualTo(1)
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testLoadSeedRecipesFromAssets_ValidAndMissingAssetFiles() {
        val seeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssets(context)
        assertThat(seeds).isNotEmpty()

        val beSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_be.json")
        assertThat(beSeeds).isNotEmpty()

        val missingSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "non_existent_seed_file.json")
        assertThat(missingSeeds).isEmpty()
    }

    @Test
    @CoveredRequirement("6.1.1.9")
    fun testImportSeedListToDatabase_WithInMemoryDatabase() = runTest {
        val seeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssets(context)
        assertThat(seeds).isNotEmpty()

        val result = StarterRecipeSeedLoader.importSeedListToDatabase(seeds, db)
        assertThat(result.insertedCount + result.updatedCount).isGreaterThan(0)

        // Second import (tests update branch)
        val reResult = StarterRecipeSeedLoader.importSeedListToDatabase(seeds, db)
        assertThat(reResult.updatedCount).isAtLeast(0)
    }

    @Test
    @CoveredRequirement("6.3.2.9")
    fun testImportSeedRecipesFromAssets_AllPacksSupported() = runTest {
        val beSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_be.json")
        val frSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_fr.json")
        val itSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_it.json")

        val resultBE = StarterRecipeSeedLoader.importSeedListToDatabase(beSeeds, db)
        val resultFR = StarterRecipeSeedLoader.importSeedListToDatabase(frSeeds, db)
        val resultIT = StarterRecipeSeedLoader.importSeedListToDatabase(itSeeds, db)

        assertThat(resultBE.insertedCount + resultBE.updatedCount).isGreaterThan(0)
        assertThat(resultFR.insertedCount + resultFR.updatedCount).isGreaterThan(0)
        assertThat(resultIT.insertedCount + resultIT.updatedCount).isGreaterThan(0)
    }

    /**
     * Vérifie que l'import du pack italien ("Lasagnes faciles") structure proprement
     * `"Une boule de  mozzarella"`, `"Un oignon"` et `"Du sel, du poivre et un morceau de sucre"`
     * sans laisser `"Une"`, `"Un"` ou `"Du"` dans `supplementalInfo`.
     */
    @Test
    @CoveredRequirement("4.5.1.2")
    fun testImportCountryPack_LasagnesFaciles_BeautifiesUnUneAndBouleInDatabase() = runTest {
        val result = StarterRecipeSeedLoader.importCountryPackToDatabase(context, db, "seeds/recipes_seed_it.json")
        assertThat(result.insertedCount).isGreaterThan(0)

        val lasagnes = db.recipeDao().getAllRecipesWithIngredients()
            .first { it.recipe.title == "Lasagnes faciles" }

        val mozza = lasagnes.ingredients.first { it.ingredientName.equals("mozzarella", ignoreCase = true) }
        assertThat(mozza.quantityRequired).isEqualTo(1.0)
        assertThat(mozza.unit).isEqualTo("boule")
        assertThat(mozza.supplementalInfo).isNull()

        val onion = lasagnes.ingredients.first { it.ingredientName.equals("oignon", ignoreCase = true) }
        assertThat(onion.quantityRequired).isEqualTo(1.0)
        assertThat(onion.unit).isNull()
        assertThat(onion.supplementalInfo).isNull()

        val salt = lasagnes.ingredients.first { it.ingredientName.equals("sel", ignoreCase = true) }
        assertThat(salt.quantityRequired).isNull()
        assertThat(salt.unit).isNull()
        assertThat(salt.supplementalInfo).isNull()

        val pepper = lasagnes.ingredients.first { it.ingredientName.equals("poivre", ignoreCase = true) }
        assertThat(pepper.quantityRequired).isNull()
        assertThat(pepper.unit).isNull()
        assertThat(pepper.supplementalInfo).isNull()

        val sugar = lasagnes.ingredients.first { it.ingredientName.equals("morceau de sucre", ignoreCase = true) }
        assertThat(sugar.quantityRequired).isEqualTo(1.0)
        assertThat(sugar.unit).isNull()
        assertThat(sugar.supplementalInfo).isNull()

        val coulis = lasagnes.ingredients.first { it.ingredientName.equals("coulis de tomates", ignoreCase = true) }
        assertThat(coulis.quantityRequired).isEqualTo(600.0)
        assertThat(coulis.unit).isEqualTo("g")
        assertThat(coulis.supplementalInfo).isEqualTo("Environ")

        val plaques = lasagnes.ingredients.first {
            it.ingredientName.equals("plaques de lasagnes sèches", ignoreCase = true)
        }
        assertThat(plaques.quantityRequired).isEqualTo(12.0)
        assertThat(plaques.unit).isNull()
        assertThat(plaques.supplementalInfo).isEqualTo("Environ")
    }

    /**
     * Vérifie l'intégrité des 3 packs pays (IT, BE, FR) et de `starter_recipes_seed.json` :
     * - aucun en-tête Wiki (`===`), sous-titre (`:`), lien de navigation ni bloc `Ustensiles` dans `ingredients`,
     * - aucun combo non éclaté `sel, poivre` / `sel et poivre` / `sel & poivre` ni préfixe `"et "` orphelin,
     * - conservation des textes historiques en bas des `instructions` (*Tarte à masteilles*, *Tarte au riz*),
     * - synchronisation exacte `BE + FR + IT == starter_recipes_seed.json`.
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testSeedPacksIntegrity_CleanedIngredientsHistoricalInstructionsAndStarterSync() {
        val beSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_be.json")
        val frSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_fr.json")
        val itSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_it.json")
        val starterSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssets(context)

        val combined = beSeeds + frSeeds + itSeeds
        assertThat(starterSeeds).isEqualTo(combined)

        val vocab = OcrVocabularyLoader.loadFromContext(context)
        val selPoivreRegex = Regex("^(?:du\\s+)?sel\\s*(?:,|et|&)\\s*(?:du\\s+)?poivre$", RegexOption.IGNORE_CASE)
        val leadingEtRegex = Regex("^et\\s+", RegexOption.IGNORE_CASE)
        val forbiddenNavOrUtensilRegex = Regex("Retour aux|sommaire|Ustensiles", RegexOption.IGNORE_CASE)

        for (recipe in combined) {
            for (ing in recipe.ingredients) {
                val trimmed = ing.trim()
                assertThat(trimmed).doesNotContain("===")
                if (trimmed.endsWith(":")) {
                    assertThat(IngredientParser.isIngredientSubHeader(trimmed, vocab)).isTrue()
                }
                assertThat(forbiddenNavOrUtensilRegex.containsMatchIn(trimmed)).isFalse()
                assertThat(selPoivreRegex.matches(trimmed)).isFalse()
                assertThat(leadingEtRegex.containsMatchIn(trimmed)).isFalse()
            }
        }

        // Vérifie que les textes historiques ont été déplacés en bas des instructions
        val masteilles = beSeeds.first { it.title == "Tarte à masteilles" }
        assertThat(masteilles.instructions.last()).contains("Ducasse d'Ath")
        assertThat(masteilles.ingredients.none { it.contains("Ducasse d'Ath") }).isTrue()

        val tarteRiz = beSeeds.first { it.title == "Tarte au riz" }
        assertThat(tarteRiz.instructions.any { it.contains("Verviers") }).isTrue()
        assertThat(tarteRiz.ingredients.none { it.contains("Verviers") }).isTrue()

        // Vérifie que Lasagnes faciles dans le pack IT a déjà ses 3 ingrédients éclatés à la source
        val lasagnesSeed = itSeeds.first { it.title == "Lasagnes faciles" }
        assertThat(lasagnesSeed.ingredients).containsAtLeast("Sel", "Poivre", "1 morceau de sucre")
    }

    /**
     * Vérifie le beautify à la lecture des recettes Wikibooks réelles contenant `cuiller`/`cuillers`
     * et des points de suspension terminaux (`…` / `...`) :
     * - *Compote d'abricots* (`recipes_seed_fr.json`) : `cuiller` → `cuillère` et `"de la menthe…"` → `"de la menthe"`,
     * - *Gosettes aux pommes* (`recipes_seed_be.json`) : import en base Room avec unités `cuillère à café`/`cuillère à soupe`,
     * - *Ratatouille2* & *Brioche* (`recipes_seed_fr.json`) : pluriel `cuillers` → `cuillères` et `cuiller` dans les instructions.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testWikibooksSeedBeautify_CompoteAbricotsAndGosettes_CuillerAndTrailingEllipsis() = runTest {
        val frSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_fr.json")
        val beSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_be.json")

        val cuillerWordRegex = Regex("(?<!\\p{L})cuillers?(?!\\p{L})", RegexOption.IGNORE_CASE)

        // 1. Compote d'abricots : combine "cuiller" et "…" en fin de ligne
        val compote = frSeeds.first { it.title == "Compote d'abricots" }
        assertThat(compote.ingredients).contains("100 ml/3 cuillère à soupe d'eau")
        assertThat(compote.ingredients).contains("éventuellement un peu de cannelle : 1 bâton ou une cuillère à café en poudre")
        assertThat(compote.ingredients).contains("de la menthe")
        assertThat(compote.ingredients.none { cuillerWordRegex.containsMatchIn(it) }).isTrue()
        assertThat(compote.ingredients.none { it.endsWith("…") || it.endsWith("...") }).isTrue()
        assertThat(compote.instructions.first()).isEqualTo("Laver les abricots.")

        // 2. Gosettes aux pommes : import complet en base Room et vérification des unités structurées
        val gosettes = beSeeds.first { it.title == "Gosettes aux pommes" }
        assertThat(gosettes.ingredients).containsAtLeast(
            "1 cuillère à café de cannelle en poudre",
            "1 cuillère à soupe de farine de blé",
            "1 cuillère à soupe de lait",
            "1/2 cuillère à café de sucre semoule"
        )
        StarterRecipeSeedLoader.importSeedListToDatabase(listOf(gosettes), db, context)
        val importedGosettes = db.recipeDao().getAllRecipesWithIngredients().first { it.recipe.title == "Gosettes aux pommes" }
        val cinnamon = importedGosettes.ingredients.first { it.ingredientName.contains("cannelle", ignoreCase = true) }
        assertThat(cinnamon.quantityRequired).isEqualTo(1.0)
        assertThat(cinnamon.unit).isEqualTo("cuillère à café")
        val flour = importedGosettes.ingredients.first { it.ingredientName.contains("farine de blé", ignoreCase = true) }
        assertThat(flour.quantityRequired).isEqualTo(1.0)
        assertThat(flour.unit).isEqualTo("cuillère à soupe")

        // 3. Pluriel "cuillers" (Ratatouille2) et "cuiller" dans les instructions (Brioche)
        val ratatouille = frSeeds.first { it.title == "Ratatouille2" }
        assertThat(ratatouille.ingredients).contains("6 cuillères à soupe d’huile d’olive")

        val brioche = frSeeds.first { it.title == "Brioche" }
        assertThat(brioche.instructions).contains("Soulever la pâte à la cuillère.")
        assertThat(brioche.instructions.none { cuillerWordRegex.containsMatchIn(it) }).isTrue()

        // 4. Vérifie qu'aucune recette FR/BE chargée ne conserve "cuiller(s)" ni "..." / "…" terminal
        for (recipe in frSeeds + beSeeds) {
            for (line in recipe.ingredients + recipe.instructions) {
                assertThat(cuillerWordRegex.containsMatchIn(line)).isFalse()
                assertThat(line.endsWith("...")).isFalse()
                assertThat(line.endsWith("…")).isFalse()
            }
        }
    }

    /**
     * Vérifie sur de vraies recettes Wikibooks de `recipes_seed_fr.json` que :
     * - les lignes d'ustensiles de *Vin de rhubarbe* (`Un pot en grès`, `Un linge propre`,
     *   `Un verre doseur`, `Une dame-jeanne`, `Une casserole`, `Des bouteilles`) restent présentes
     *   dans le texte mais ne produisent **aucun lien cliquable** via [IngredientParser.findCoreIngredientSpans],
     *   tandis que les vrais ingrédients (`rhubarbe`, `eau`, `sucre`) restent cliquables ;
     * - `"goût"` / `"gouts"` dans *Gratin de potiron*, *Flan aux œufs au chocolat*,
     *   *Carrés de céréales de riz soufflé à la guimauve*, *Salade russe au poulet* et *Pan bagnat*
     *   ne produit jamais de lien cliquable.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testWikibooksSeedNonClickableExclusions_UtensilsAndGoutProduceNoSpans() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val frSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_fr.json")

        val offJson = context.assets.open("off_french_taxonomy.json").use { it.readBytes().toString(Charsets.UTF_8) }
        val offCleanNames = com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(offJson)
            .map { it.cleanName }
            .distinct()

        fun extractSpanTexts(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offCleanNames)
                .map { range -> line.substring(range.first, range.last).trim() }

        // 1. Vin de rhubarbe : texte des ustensiles conservé mais 0 lien cliquable ; vrais ingrédients cliquables
        val rhubarbe = frSeeds.first { it.title == "Vin de rhubarbe" }
        val utensilLines = listOf(
            "Un pot en grès",
            "Un linge propre",
            "Un verre doseur",
            "Une dame-jeanne",
            "Une casserole",
            "Des bouteilles"
        )
        assertThat(rhubarbe.ingredients).containsAtLeastElementsIn(utensilLines)
        for (utensilLine in utensilLines) {
            assertThat(extractSpanTexts(utensilLine)).isEmpty()
        }
        assertThat(extractSpanTexts(rhubarbe.ingredients.first { it.contains("rhubarbe", ignoreCase = true) }))
            .contains("rhubarbe")
        assertThat(extractSpanTexts(rhubarbe.ingredients.first { it.contains("eau", ignoreCase = true) }))
            .contains("eau")
        assertThat(extractSpanTexts(rhubarbe.ingredients.first { it.contains("sucre", ignoreCase = true) }))
            .contains("sucre")

        // 2. Recettes contenant "goût" / "gouts" : aucun span ne doit cibler goût / gouts / suivant
        val goutRecipes = listOf(
            "Gratin de potiron" to "poivre",
            "Flan aux œufs au chocolat" to "zestes de citron",
            "Carrés de céréales de riz soufflé à la guimauve" to "extrait de vanille",
            "Salade russe au poulet" to null,
            "Pan bagnat" to "anchois"
        )
        val forbiddenTokens = setOf("goût", "gout", "goûts", "gouts", "suivant")
        for ((recipeTitle, expectedIngredient) in goutRecipes) {
            val recipe = frSeeds.first { it.title == recipeTitle }
            val goutLine = recipe.ingredients.first { it.contains("goût", ignoreCase = true) || it.contains("gout", ignoreCase = true) }
            val spans = extractSpanTexts(goutLine)
            assertThat(spans.none { it.lowercase() in forbiddenTokens }).isTrue()
            if (expectedIngredient != null) {
                assertThat(spans.any { it.contains(expectedIngredient, ignoreCase = true) }).isTrue()
            } else {
                assertThat(spans).isEmpty()
            }
        }
    }

    /**
     * Vérifie sur les vraies recettes Wikibooks de l'Étape 3 (`recipes_seed_fr.json` & `recipes_seed_it.json`) :
     * - *Soupe minestrone*, *Riz à la Catalane* et *Chou-fleur à la crème* : `petits pois`, `petits pois écossés`, `Gros sel`,
     * - *Ficelle picarde*, *Blettes à la voironnaise*, *Hypocras*, *Melsa* : ingrédients râpés (y compris sans accent `rapé`),
     * - *Boissons/Doré*, *Fromage blanc aux fruits*, *Pizza Calzone aux aubergines* : ingrédients séchés et secs.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testWikibooksSeedStep3_PetitsPoisGrosSelGratedAndDriedIngredients() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val frSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_fr.json")
        val itSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_it.json")

        val offJson = context.assets.open("off_french_taxonomy.json").use { it.readBytes().toString(Charsets.UTF_8) }
        val offCleanNames = com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(offJson)
            .map { it.cleanName }
            .distinct()

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offCleanNames)
                .map { range -> line.substring(range.first, range.last).trim() }

        val forbiddenLoneModifiers = setOf(
            "râpé", "râpée", "râpés", "râpées", "rapé", "rapée", "rapés", "rapées",
            "séché", "séchée", "séchés", "séchées", "sec", "sèche", "secs", "sèches",
            "écossé", "écossée", "écossés", "écossées"
        )

        // 1. Soupe minestrone (IT) : petits pois (complet) + haricots blancs secs (sans lien sur secs)
        val minestrone = itSeeds.first { it.title == "Soupe minestrone" }
        val poisLine = minestrone.ingredients.first { it.contains("petits pois", ignoreCase = true) }
        assertThat(spansOf(poisLine)).containsExactly("petits pois")
        val haricotsLine = minestrone.ingredients.first { it.contains("haricots blancs secs", ignoreCase = true) }
        val haricotsSpans = spansOf(haricotsLine)
        assertThat(haricotsSpans).contains("haricots blancs")
        assertThat(haricotsSpans.none { it.lowercase() in forbiddenLoneModifiers }).isTrue()

        // 2. Riz à la Catalane (FR) : petits pois écossés -> "petits pois", jamais "écossés"
        val rizCatalane = frSeeds.first { it.title == "Riz à la Catalane" }
        val poisEcossesLine = rizCatalane.ingredients.first { it.contains("petits pois", ignoreCase = true) }
        assertThat(spansOf(poisEcossesLine)).containsExactly("petits pois")

        // 3. Chou-fleur à la crème (FR) : Gros sel (complet) + emmental râpé
        val chouFleur = frSeeds.first { it.title == "Chou-fleur à la crème" }
        val grosSelLine = chouFleur.ingredients.first { it.equals("Gros sel", ignoreCase = true) }
        assertThat(spansOf(grosSelLine)).containsExactly("Gros sel")
        val emmentalLine = chouFleur.ingredients.first { it.contains("emmental", ignoreCase = true) }
        val emmentalSpans = spansOf(emmentalLine)
        assertThat(emmentalSpans).containsExactly("emmental râpé")
        assertThat(emmentalSpans.none { it.lowercase() in forbiddenLoneModifiers }).isTrue()

        // 4. Ingrédients râpés avec et sans accent : Ficelle picarde, Blettes, Hypocras, Melsa
        val gratedChecks = listOf(
            frSeeds.first { it.title == "Ficelle picarde" } to "fromage",
            frSeeds.first { it.title == "Blettes à la voironnaise" } to "gruyère",
            frSeeds.first { it.title == "Boissons/Cocktails/Hypocras" } to "gingembre",
            frSeeds.first { it.title == "Melsa" } to "pain"
        )
        for ((recipe, expectedWord) in gratedChecks) {
            val gratedLine = recipe.ingredients.first {
                it.contains(expectedWord, ignoreCase = true) && (it.contains("râp", ignoreCase = true) || it.contains("rap", ignoreCase = true))
            }
            val spans = spansOf(gratedLine)
            assertThat(spans.any { it.contains(expectedWord, ignoreCase = true) }).isTrue()
            assertThat(spans.none { it.lowercase() in forbiddenLoneModifiers }).isTrue()
        }

        // 5. Ingrédients séchés / secs : Boissons/Doré, Fromage blanc aux fruits, Pizza Calzone aux aubergines
        val dore = frSeeds.first { it.title == "Boissons/Doré" }
        val mentheLine = dore.ingredients.first { it.contains("menthe verte", ignoreCase = true) }
        val mentheSpans = spansOf(mentheLine)
        assertThat(mentheSpans).contains("menthe verte")
        assertThat(mentheSpans.none { it.lowercase() in forbiddenLoneModifiers }).isTrue()

        val fromageBlanc = frSeeds.first { it.title == "Fromage blanc aux fruits" }
        for (driedLine in fromageBlanc.ingredients.filter { it.contains("séch", ignoreCase = true) || it.contains("raisins secs", ignoreCase = true) }) {
            val spans = spansOf(driedLine)
            assertThat(spans).isNotEmpty()
            assertThat(spans.none { it.lowercase() in forbiddenLoneModifiers }).isTrue()
        }
        val raisinsLine = fromageBlanc.ingredients.first { it.contains("raisins secs", ignoreCase = true) }
        assertThat(spansOf(raisinsLine)).contains("raisins secs")

        val calzoneAub = itSeeds.first { it.title == "Pizza Calzone aux aubergines" }
        val tomatesSecheesLine = calzoneAub.ingredients.first { it.contains("tomates séchées", ignoreCase = true) }
        val tomatesSpans = spansOf(tomatesSecheesLine)
        assertThat(tomatesSpans.any { it.contains("tomates", ignoreCase = true) }).isTrue()
        assertThat(tomatesSpans.none { it.lowercase() in forbiddenLoneModifiers }).isTrue()
    }

    /**
     * Vérifie sur les vraies recettes Wikibooks de l'Étape 4 (`recipes_seed_fr.json`, `recipes_seed_be.json`,
     * `recipes_seed_it.json`) la désambiguïsation contextuelle de `noisette(s)` et `noix` :
     * - Unité `noisette` : *Curry d'aubergines* (`"Une noisette de curry en pot"` → `qty=1.0, unit="noisette"`, lien sur `curry` seul).
     * - Fruit `noisettes` : *Sauce Romesco* (`"10 noisettes toastées"`), *Banane au chocolat* (`"quelques pignons de pin ou noisettes"`),
     *   *Bonbons pralinés au chocolat* (`"fruits secs (noisettes par exemple)"`).
     * - Unité `noix` : *Tarte au riz*, *Risotto* (`"1 noix de beurre"`), *Chrik* (`"1 noix de levure de boulangerie"`),
     *   *Bouillabaisse* (`"1 grosse noix de mie de pain"`).
     * - Fruit / épice / composé `noix` : *Cookies aux pépites de chocolat* (`"100 g de noix"`), *Biersupp* (`"Noix de muscade"`),
     *   *Mogettes cuisinées* (`"1 g de noix de muscade"`, `"huile de noix"`), *Brownies* (`"50 g de noix de pécan hachées"`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testWikibooksSeedStep4_ContextualUnitsNoisetteAndNoix() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        RecipeShoppingBeautifier.clearCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val frSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_fr.json")
        val beSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_be.json")
        val itSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_it.json")

        val offJson = context.assets.open("off_french_taxonomy.json").use { it.readBytes().toString(Charsets.UTF_8) }
        val offCleanNames = com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(offJson)
            .map { it.cleanName }
            .distinct()

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offCleanNames)
                .map { range -> line.substring(range.first, range.last).trim() }

        // 1. Curry d'aubergines (FR) : "Une noisette de curry en pot" -> unité "noisette", seul "curry" cliquable
        val curryAubergines = frSeeds.first { it.title == "Curry d'aubergines" }
        val noisetteCurryLine = curryAubergines.ingredients.first { it.contains("noisette", ignoreCase = true) }
        val parsedCurry = RecipeShoppingBeautifier.parseToRecipeIngredient(noisetteCurryLine, 1L, context)
        assertThat(parsedCurry.quantityRequired).isEqualTo(1.0)
        assertThat(parsedCurry.unit).isEqualTo("noisette")
        assertThat(parsedCurry.ingredientName).isEqualTo("curry en pot")
        assertThat(spansOf(noisetteCurryLine)).containsExactly("curry")

        // 2. Sauce Romesco (FR) : "10 noisettes toastées" -> fruit à coque (unit = null), "noisettes" cliquable
        val romesco = frSeeds.first { it.title == "Sauce Romesco" }
        val noisettesToasteesLine = romesco.ingredients.first { it.contains("noisettes", ignoreCase = true) }
        val parsedToastees = RecipeShoppingBeautifier.parseToRecipeIngredient(noisettesToasteesLine, 1L, context)
        assertThat(parsedToastees.quantityRequired).isEqualTo(10.0)
        assertThat(parsedToastees.unit).isNull()
        assertThat(parsedToastees.ingredientName).isEqualTo("noisettes toastées")
        assertThat(spansOf(noisettesToasteesLine)).contains("noisettes")

        // 3. Banane au chocolat (FR) : "quelques pignons de pin ou noisettes" -> "noisettes" cliquable
        val bananeChoc = frSeeds.first { it.title == "Banane au chocolat" }
        val pignonsNoisettesLine = bananeChoc.ingredients.first { it.contains("noisettes", ignoreCase = true) }
        val parsedPignons = RecipeShoppingBeautifier.parseToRecipeIngredient(pignonsNoisettesLine, 1L, context)
        assertThat(parsedPignons.unit).isNull()
        assertThat(spansOf(pignonsNoisettesLine)).contains("noisettes")

        // 4. Bonbons pralinés au chocolat (FR) : "fruits secs (noisettes par exemple)" -> unit = null
        val bonbons = frSeeds.first { it.title == "Bonbons pralinés au chocolat" }
        val fruitsSecsLine = bonbons.ingredients.first { it.contains("noisettes", ignoreCase = true) }
        val parsedFruitsSecs = RecipeShoppingBeautifier.parseToRecipeIngredient(fruitsSecsLine, 1L, context)
        assertThat(parsedFruitsSecs.unit).isNull()
        assertThat(parsedFruitsSecs.ingredientName).isEqualTo("fruits secs")

        // 5. Tarte au riz (BE) & Risotto (IT) : "1 noix de beurre" -> unité "noix", seul "beurre" cliquable
        val noixBeurreRecipes = listOf(
            beSeeds.first { it.title == "Tarte au riz" },
            itSeeds.first { it.title == "Risotto" }
        )
        for (recipe in noixBeurreRecipes) {
            val line = recipe.ingredients.first { it.equals("1 noix de beurre", ignoreCase = true) }
            val parsed = RecipeShoppingBeautifier.parseToRecipeIngredient(line, 1L, context)
            assertThat(parsed.quantityRequired).isEqualTo(1.0)
            assertThat(parsed.unit).isEqualTo("noix")
            assertThat(parsed.ingredientName).isEqualTo("beurre")
            assertThat(spansOf(line)).containsExactly("beurre")
        }

        // 6. Chrik (FR) : "1 noix de levure de boulangerie" -> unité "noix", aucun span sur "noix"
        val chrik = frSeeds.first { it.title == "Chrik" }
        val noixLevureLine = chrik.ingredients.first { it.contains("noix de levure", ignoreCase = true) }
        val parsedLevure = RecipeShoppingBeautifier.parseToRecipeIngredient(noixLevureLine, 1L, context)
        assertThat(parsedLevure.quantityRequired).isEqualTo(1.0)
        assertThat(parsedLevure.unit).isEqualTo("noix")
        assertThat(parsedLevure.ingredientName).isEqualTo("levure de boulangerie")
        assertThat(spansOf(noixLevureLine).none { it.equals("noix", ignoreCase = true) }).isTrue()

        // 7. Bouillabaisse (FR) : "1 grosse noix de mie de pain" -> unité "noix", supplementalInfo "grosse"
        val bouillabaisse = frSeeds.first { it.title == "Bouillabaisse" }
        val noixMieLine = bouillabaisse.ingredients.first { it.contains("noix de mie", ignoreCase = true) }
        val parsedMie = RecipeShoppingBeautifier.parseToRecipeIngredient(noixMieLine, 1L, context)
        assertThat(parsedMie.quantityRequired).isEqualTo(1.0)
        assertThat(parsedMie.unit).isEqualTo("noix")
        assertThat(parsedMie.ingredientName).isEqualTo("mie de pain")
        assertThat(parsedMie.supplementalInfo).isEqualTo("grosse")
        assertThat(spansOf(noixMieLine).none { it.equals("noix", ignoreCase = true) }).isTrue()

        // 8. Cookies aux pépites de chocolat (FR) : "100 g de noix" -> fruit à coque, "noix" cliquable
        val cookies = frSeeds.first { it.title == "Cookies aux pépites de chocolat" }
        val noixLine = cookies.ingredients.first { it.equals("100 g de noix", ignoreCase = true) }
        val parsedNoix = RecipeShoppingBeautifier.parseToRecipeIngredient(noixLine, 1L, context)
        assertThat(parsedNoix.quantityRequired).isEqualTo(100.0)
        assertThat(parsedNoix.unit).isEqualTo("g")
        assertThat(parsedNoix.ingredientName).isEqualTo("noix")
        assertThat(spansOf(noixLine)).containsExactly("noix")

        // 9. Biersupp (BE) : "Noix de muscade" -> jamais coupé en unité "noix", span complet "Noix de muscade"
        val biersupp = beSeeds.first { it.title == "Biersupp" }
        val muscadeLine = biersupp.ingredients.first { it.equals("Noix de muscade", ignoreCase = true) }
        val parsedMuscade = RecipeShoppingBeautifier.parseToRecipeIngredient(muscadeLine, 1L, context)
        assertThat(parsedMuscade.unit).isNull()
        assertThat(parsedMuscade.ingredientName).isEqualTo("Noix de muscade")
        assertThat(spansOf(muscadeLine)).containsExactly("Noix de muscade")

        // 10. Mogettes cuisinées (FR) : "1 g de noix de muscade" & "huile de noix"
        val mogettes = frSeeds.first { it.title == "Mogettes cuisinées" }
        val muscadeMogettes = mogettes.ingredients.first { it.contains("noix de muscade", ignoreCase = true) }
        assertThat(spansOf(muscadeMogettes)).containsExactly("noix de muscade")
        val huileNoixLine = mogettes.ingredients.first { it.equals("huile de noix", ignoreCase = true) }
        assertThat(spansOf(huileNoixLine)).containsExactly("huile de noix")

        // 11. Brownies (FR) : "50 g de noix de pécan hachées" -> span "noix de pécan"
        val brownies = frSeeds.first { it.title == "Brownies" }
        val pecanLine = brownies.ingredients.first { it.contains("noix de pécan", ignoreCase = true) }
        val parsedPecan = RecipeShoppingBeautifier.parseToRecipeIngredient(pecanLine, 1L, context)
        assertThat(parsedPecan.quantityRequired).isEqualTo(50.0)
        assertThat(parsedPecan.unit).isEqualTo("g")
        assertThat(spansOf(pecanLine)).containsExactly("noix de pécan")
    }

    /**
     * Vérifie sur les 12 vraies recettes Wikibooks de l'Étape 5.1 (`recipes_seed_fr.json`,
     * `recipes_seed_be.json`, `recipes_seed_it.json`) et la taxonomie OFF réelle que chaque composé
     * en `de`/`d'` est reconnu en un seul lien cliquable exact :
     * - *Boissons/Hydromel* (`Levure de vin`), *Fraisier* (`50ml d'alcool de fraise`),
     * - *Pastis landais* (`3 cl de liqueur d'anis`), *Taboulé exotique...* & *Soupe minestrone* (`bouillon de légumes`),
     * - *Beignets de fleurs de courgettes* (`fleurs de courgettes`), *Pâté d'oie* (`hachis de porc`),
     * - *Potjevleesch2* & *Salmis* (`poitrine de lard`, `poitrine de porc`, `baies de genévrier`/`genièvre`, `gelée de groseille`),
     * - *Cake citron-orange* (`fécule de maïs`), *Crêpe bretonne* (`farine de froment`),
     * - *Carottes au lait de coco, au gingembre et aux raisins secs* (`lait de coco`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testWikibooksSeedStep5_1_CompoundDeIngredientsSingleSpan() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val frSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_fr.json")
        val beSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_be.json")
        val itSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_it.json")

        val offJson = context.assets.open("off_french_taxonomy.json").use { it.readBytes().toString(Charsets.UTF_8) }
        val offCleanNames = com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(offJson)
            .map { it.cleanName }
            .distinct()

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offCleanNames)
                .map { range -> line.substring(range.first, range.last).trim() }

        // 1. Boissons/Hydromel (FR) : "Levure de vin"
        val hydromel = frSeeds.first { it.title == "Boissons/Hydromel" }
        val levureVinLine = hydromel.ingredients.first { it.contains("Levure de vin", ignoreCase = true) }
        assertThat(spansOf(levureVinLine)).containsExactly("Levure de vin")

        // 2. Fraisier (FR) : "50ml d'alcool de fraise"
        val fraisier = frSeeds.first { it.title == "Fraisier" }
        val alcoolFraiseLine = fraisier.ingredients.first { it.contains("alcool de fraise", ignoreCase = true) }
        assertThat(spansOf(alcoolFraiseLine)).containsExactly("alcool de fraise")

        // 3. Pastis landais (FR) : "3 cl de liqueur d'anis"
        val pastis = frSeeds.first { it.title == "Pastis landais" }
        val liqueurAnisLine = pastis.ingredients.first { it.contains("liqueur d'anis", ignoreCase = true) }
        assertThat(spansOf(liqueurAnisLine)).containsExactly("liqueur d'anis")

        // 4. Taboulé exotique aux oranges et aux pruneaux (FR) & Soupe minestrone (IT) : bouillon de légumes / basilic
        val taboule = frSeeds.first { it.title == "Taboulé exotique aux oranges et aux pruneaux" }
        val bouillonLegLine = taboule.ingredients.first { it.contains("bouillon de légumes", ignoreCase = true) }
        assertThat(spansOf(bouillonLegLine)).containsExactly("bouillon de légumes")
        val bouillonBasilicLine = taboule.ingredients.first { it.contains("bouillon de basilic", ignoreCase = true) }
        assertThat(spansOf(bouillonBasilicLine)).containsExactly("bouillon de basilic")

        val minestrone = itSeeds.first { it.title == "Soupe minestrone" }
        val bouillonItLine = minestrone.ingredients.first { it.contains("Bouillon de légumes", ignoreCase = true) }
        assertThat(spansOf(bouillonItLine)).containsExactly("Bouillon de légumes")

        // 5. Beignets de fleurs de courgettes (FR) : "3 douzaines de fleurs de courgettes"
        val beignetsFleurs = frSeeds.first { it.title == "Beignets de fleurs de courgettes" }
        val fleursLine = beignetsFleurs.ingredients.first { it.contains("fleurs de courgettes", ignoreCase = true) }
        assertThat(spansOf(fleursLine)).containsExactly("fleurs de courgettes")

        // 6. Pâté d'oie (BE) : "250 g de hachis de porc"
        val pateOie = beSeeds.first { it.title == "Pâté d'oie" }
        val hachisLine = pateOie.ingredients.first { it.contains("hachis de porc", ignoreCase = true) }
        assertThat(spansOf(hachisLine)).containsExactly("hachis de porc")

        // 7. Potjevleesch2 (BE) & Salmis (FR) : poitrine de lard/porc, baies de genévrier/genièvre, gelée de groseille
        val potjevleesch = beSeeds.first { it.title == "Potjevleesch2" }
        val poitrineLardLine = potjevleesch.ingredients.first { it.contains("poitrine de lard", ignoreCase = true) }
        assertThat(spansOf(poitrineLardLine)).contains("poitrine de lard")
        val baiesGenevrierLine = potjevleesch.ingredients.first { it.contains("baies de genévrier", ignoreCase = true) }
        assertThat(spansOf(baiesGenevrierLine)).containsExactly("baies de genévrier")

        val salmis = frSeeds.first { it.title == "Salmis" }
        val poitrinePorcLine = salmis.ingredients.first { it.contains("poitrine de porc", ignoreCase = true) }
        assertThat(spansOf(poitrinePorcLine)).contains("poitrine de porc")
        val baiesGenievreLine = salmis.ingredients.first { it.contains("baies de genièvre", ignoreCase = true) }
        assertThat(spansOf(baiesGenievreLine)).containsExactly("baies de genièvre")
        val geleeGroseilleLine = salmis.ingredients.first { it.contains("gelée de groseille", ignoreCase = true) }
        assertThat(spansOf(geleeGroseilleLine)).containsExactly("gelée de groseille")

        // 8. Cake citron-orange (FR) : "50 g fécule de maïs"
        val cake = frSeeds.first { it.title == "Cake citron-orange" }
        val feculeLine = cake.ingredients.first { it.contains("fécule de maïs", ignoreCase = true) }
        assertThat(spansOf(feculeLine)).containsExactly("fécule de maïs")

        // 9. Crêpe bretonne (FR) : "farine de froment (crêpe de froment)" -> seul "farine de froment" (pas "crêpe")
        val crepe = frSeeds.first { it.title == "Crêpe bretonne" }
        val farineFromentLine = crepe.ingredients.first { it.contains("farine de froment", ignoreCase = true) }
        assertThat(spansOf(farineFromentLine)).containsExactly("farine de froment")

        // 10. Carottes au lait de coco, au gingembre et aux raisins secs (FR) : "1 litre de lait de coco"
        val carottesCoco = frSeeds.first { it.title == "Carottes au lait de coco, au gingembre et aux raisins secs" }
        val laitCocoLine = carottesCoco.ingredients.first { it.contains("lait de coco", ignoreCase = true) }
        assertThat(spansOf(laitCocoLine)).containsExactly("lait de coco")
    }

    /**
     * Vérifie sur les vraies recettes Wikibooks de l'Étape 5.2 (`recipes_seed_be.json`, `recipes_seed_fr.json`,
     * `recipes_seed_it.json`) et la taxonomie OFF réelle :
     * - *Potjevleesch2* (BE & FR) : `"1 sachet de gelée au madère"` → 1 seul lien `"gelée au madère"`,
     * - *Charlotte au chocolat* (FR) : `"200 g de mousse au chocolat"` → 1 seul lien `"mousse au chocolat"`,
     * - *Pizza à la pancetta* (IT) : `"400 g de concassé de tomates"` → 1 seul lien `"concassé de tomates"`,
     * - *Crostini à l'italienne* (IT) : `"200 g de fromage mozzarella égoutté"` → 1 seul lien `"fromage mozzarella"`,
     * - Cas OCR/terrain sans préposition : `"Noix muscade"` et `"1 noix muscade"` → 1 seul lien.
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testWikibooksSeedStep5_2_AuAuxConcasseFromageMozzarellaAndNoixMuscade() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val frSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_fr.json")
        val beSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_be.json")
        val itSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_it.json")

        val offJson = context.assets.open("off_french_taxonomy.json").use { it.readBytes().toString(Charsets.UTF_8) }
        val offCleanNames = com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(offJson)
            .map { it.cleanName }
            .distinct()

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offCleanNames)
                .map { range -> line.substring(range.first, range.last).trim() }

        // 1. Potjevleesch2 (BE & FR) : "1 sachet de gelée au madère" -> 1 seul lien
        val potjevleeschBe = beSeeds.first { it.title == "Potjevleesch2" }
        val geleeBeLine = potjevleeschBe.ingredients.first { it.contains("gelée au madère", ignoreCase = true) }
        assertThat(spansOf(geleeBeLine)).containsExactly("gelée au madère")

        val potjevleeschFr = frSeeds.first { it.title == "Potjevleesch2" }
        val geleeFrLine = potjevleeschFr.ingredients.first { it.contains("gelée au madère", ignoreCase = true) }
        assertThat(spansOf(geleeFrLine)).containsExactly("gelée au madère")

        // 2. Charlotte au chocolat (FR) : "200 g de mousse au chocolat" -> 1 seul lien
        val charlotte = frSeeds.first { it.title == "Charlotte au chocolat" }
        val mousseLine = charlotte.ingredients.first { it.contains("mousse au chocolat", ignoreCase = true) }
        assertThat(spansOf(mousseLine)).containsExactly("mousse au chocolat")

        // 3. Pizza à la pancetta (IT) : "400 g de concassé de tomates" -> 1 seul lien
        val pizzaPancetta = itSeeds.first { it.title == "Pizza à la pancetta" }
        val concasseLine = pizzaPancetta.ingredients.first { it.contains("concassé de tomates", ignoreCase = true) }
        assertThat(spansOf(concasseLine)).containsExactly("concassé de tomates")

        // 4. Crostini à l'italienne (IT) : "200 g de fromage mozzarella égoutté" -> 1 seul lien
        val crostini = itSeeds.first { it.title == "Crostini à l'italienne" }
        val mozzarellaLine = crostini.ingredients.first { it.contains("fromage mozzarella", ignoreCase = true) }
        assertThat(spansOf(mozzarellaLine)).containsExactly("fromage mozzarella")

        // 5. Noix muscade (sans préposition "de") -> 1 seul lien
        assertThat(spansOf("Noix muscade")).containsExactly("Noix muscade")
        assertThat(spansOf("1 noix muscade")).containsExactly("noix muscade")
    }

    /**
     * Non-régression : vérifie que `JSONObject.NULL` sur `imageUrl`, `sourceUrl` et `cuisineOrigin`
     * ne produit jamais la chaîne littérale `"null"`, que tous les seeds Wikibooks chargés ont des
     * `imageUrl` propres (`null` ou URI valide) et que la réimportation nettoie un ancien `imageUri = "null"`.
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testSanitizeImageUri_AndSeedJsonNull_NeverPersistsLiteralNullString() = runTest {
        // 1. Couverture unitaire de sanitizeImageUri et optNullableString
        assertThat(StarterRecipeSeedLoader.sanitizeImageUri(null)).isNull()
        assertThat(StarterRecipeSeedLoader.sanitizeImageUri("")).isNull()
        assertThat(StarterRecipeSeedLoader.sanitizeImageUri("   ")).isNull()
        assertThat(StarterRecipeSeedLoader.sanitizeImageUri("null")).isNull()
        assertThat(StarterRecipeSeedLoader.sanitizeImageUri("  NULL ")).isNull()
        assertThat(StarterRecipeSeedLoader.sanitizeImageUri("  file:///android_asset/a.jpg  "))
            .isEqualTo("file:///android_asset/a.jpg")

        val jsonWithNulls = JSONObject(
            """{"title":"Test Accompagnement","category":"Accompagnement","imageUrl":null,"sourceUrl":null,"cuisineOrigin":null,"ingredients":["sel"],"instructions":["servir"]}"""
        )
        assertThat(StarterRecipeSeedLoader.optNullableString(jsonWithNulls, "missingKey")).isNull()
        assertThat(StarterRecipeSeedLoader.optNullableString(jsonWithNulls, "imageUrl")).isNull()
        val parsed = StarterRecipeSeedLoader.parseSeedRecipeJsonObject(jsonWithNulls)!!
        assertThat(parsed.imageUrl).isNull()
        assertThat(parsed.sourceUrl).isNull()
        assertThat(parsed.cuisineOrigin).isNull()

        // 2. Aucun des 347 seeds Wikibooks réels ne doit contenir la chaîne littérale "null",
        //    et chaque imageUrl non nul doit pointer vers un asset local existant (0 URL http(s) distante)
        val allSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssets(context)
        assertThat(allSeeds).isNotEmpty()
        assertThat(allSeeds.none { it.imageUrl.equals("null", ignoreCase = true) }).isTrue()
        assertThat(allSeeds.none { it.sourceUrl.equals("null", ignoreCase = true) }).isTrue()
        assertThat(allSeeds.none { it.cuisineOrigin.equals("null", ignoreCase = true) }).isTrue()
        val assetPrefix = "file:///android_asset/"
        for (seed in allSeeds) {
            val img = seed.imageUrl ?: continue
            assertThat(img).startsWith(assetPrefix)
            val assetRelPath = img.removePrefix(assetPrefix)
            context.assets.open(assetRelPath).use { stream ->
                assertThat(stream.read()).isNotEqualTo(-1)
            }
        }
        val tabouleExotique = allSeeds.first { it.title == "Taboulé exotique aux oranges et aux pruneaux" }
        assertThat(tabouleExotique.imageUrl).isNull()
        val beignetsFleurs = allSeeds.first { it.title == "Beignets de fleurs de courgettes" }
        assertThat(beignetsFleurs.imageUrl).isEqualTo("file:///android_asset/recipe_images/beignets_de_fleurs_de_courgettes.jpg")

        // 3. Nettoyage en base Room d'une recette existante ayant un ancien imageUri = "null"
        val recipeDao = db.recipeDao()
        val existingId = recipeDao.insertRecipe(
            com.chefinventory.app.model.Recipe(
                title = "Test Accompagnement",
                instructions = "servir",
                imageUri = "null"
            )
        )
        StarterRecipeSeedLoader.importSeedListToDatabase(listOf(parsed), db, context)
        val refreshed = recipeDao.getAllRecipesWithIngredients().first { it.recipe.id == existingId }.recipe
        assertThat(refreshed.imageUri).isNull()
    }

    /**
     * Vérifie l'harmonisation `oeuf(s)` → `œuf(s)` sur tous les seeds Wikibooks (ex. *Tian de courgettes*)
     * et la reconnaissance complète des liens cliquables avec apostrophe typographique (`’`) sur
     * *Bienmesabe* (`8 jaunes d’œuf`) et *Macarons d'Amiens* (`4 blancs d’œufs`).
     */
    @Test
    @CoveredRequirement("6.1.1.9")
    fun testWikibooksSeeds_HarmonizedOeufsAndTypographicApostropheEggSpans() {
        OcrVocabularyLoader.clearCache()
        IngredientParser.clearCoreSpanIndexCache()
        val vocab = OcrVocabularyLoader.loadFromProjectResources()
        val frSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_fr.json")

        val plainOeufRegex = Regex("(?<!\\p{L})oeufs?(?!\\p{L})", RegexOption.IGNORE_CASE)
        for (seed in frSeeds) {
            for (ing in seed.ingredients) {
                assertThat(plainOeufRegex.containsMatchIn(ing)).isFalse()
            }
            for (inst in seed.instructions) {
                assertThat(plainOeufRegex.containsMatchIn(inst)).isFalse()
            }
        }
        val tian = frSeeds.first { it.title == "Tian de courgettes" }
        assertThat(tian.ingredients).contains("3 œufs")
        val kugel = frSeeds.first { it.title == "Kugel" }
        assertThat(kugel.ingredients).contains("3 œufs")
        val fraisier = frSeeds.first { it.title == "Fraisier" }
        assertThat(fraisier.ingredients).contains("4 œufs")
        val cantal = frSeeds.first { it.title == "Frites de cantal" }
        assertThat(cantal.ingredients).contains("Œuf battu")

        val offJson = context.assets.open("off_french_taxonomy.json").use { it.readBytes().toString(Charsets.UTF_8) }
        val offCleanNames = com.chefinventory.app.data.OpenFoodFactsTaxonomyLoader.parseTaxonomyJson(offJson)
            .map { it.cleanName }
            .distinct()

        fun spansOf(line: String): List<String> =
            IngredientParser.findCoreIngredientSpans(line, vocab, offCleanNames)
                .map { range -> line.substring(range.first, range.last).trim() }

        val bienmesabe = frSeeds.first { it.title == "Bienmesabe" }
        val jaunesLine = bienmesabe.ingredients.first { it.contains("jaunes", ignoreCase = true) }
        assertThat(spansOf(jaunesLine)).containsExactly("jaunes d’œuf")

        val macaronsAmiens = frSeeds.first { it.title == "Macarons d'Amiens" }
        val blancsLine = macaronsAmiens.ingredients.first { it.contains("blancs", ignoreCase = true) }
        assertThat(spansOf(blancsLine)).containsExactly("blancs d’œufs")
    }

    /**
     * Sous-catégories d'ingrédients (Option 2 — Étape 5) : vérifie bout-en-bout la restauration
     * des 37 sous-catégories culinaires dans les 19 recettes Wikibooks (ex. *Soupe au pistou*,
     * *Fraisier*, *Calzone*, *Escargot de Bourgogne*, *Osso bucco*, *Tarte au riz*, *Cougnou*) :
     * persistance intacte, mise en gras `Typeface.BOLD` sans lien cliquable et exclusion du calcul
     * *Que cuisiner* / panier.
     */
    @Test
    @CoveredRequirement("6.3.2.9")
    fun testStep5_RestoredWikibooksSubHeadersRecognizedBoldAndExcludedFromMatching() {
        val vocab = OcrVocabularyLoader.loadFromContext(context)
        val starterSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssets(context)

        val pistouSeed = starterSeeds.first { it.title == "Soupe au pistou" }
        assertThat(pistouSeed.ingredients).contains("La pommade (le pistou) :")

        val fraisierSeed = starterSeeds.first { it.title == "Fraisier" }
        assertThat(fraisierSeed.ingredients).containsAtLeast("Génoise :", "Crème mousseline :", "Sirop :", "Décoration :")

        val calzoneSeed = starterSeeds.first { it.title == "Calzone" }
        assertThat(calzoneSeed.ingredients).containsAtLeast("Pour la pâte :", "Pour la farce :")

        val ossoSeed = starterSeeds.first { it.title == "Osso bucco" }
        assertThat(ossoSeed.ingredients).contains("Pour la gremolata :")

        val cougnouSeed = starterSeeds.first { it.title == "Cougnou" }
        assertThat(cougnouSeed.ingredients).contains("Ingrédients facultatifs :")

        // 1. Persistance intacte via parseToRecipeIngredients + affichage gras sans lien cliquable
        val parsedPistou = pistouSeed.ingredients.flatMap { line ->
            RecipeShoppingBeautifier.parseToRecipeIngredients(line, 100L, context)
        }
        val subHeaderItem = parsedPistou.first { it.ingredientName == "La pommade (le pistou) :" }
        assertThat(subHeaderItem.quantityRequired).isNull()
        assertThat(subHeaderItem.unit).isNull()
        assertThat(subHeaderItem.supplementalInfo).isNull()

        val displayBlock = parsedPistou.joinToString("\n") {
            com.chefinventory.app.ui.actvity.EditRecipeActivity.formatIngredientForDisplay(it)
        }
        val spannable = OcrIngredientSpannableFormatter.formatIngredientHyperlinks(
            context = context,
            fullText = displayBlock,
            vocabulary = vocab,
            offTaxonomyList = listOf("eau", "haricots", "courgettes", "pommes de terre", "tomates", "pâtes", "ail", "basilic", "huile d'olive", "pistou")
        )
        val headerStart = displayBlock.indexOf("La pommade (le pistou) :")
        val headerEnd = headerStart + "La pommade (le pistou) :".length
        assertThat(spannable.getSpans(headerStart, headerEnd, android.text.style.ClickableSpan::class.java)).isEmpty()
        assertThat(spannable.getSpans(headerStart, headerEnd, android.text.style.StyleSpan::class.java).map { it.style })
            .containsExactly(android.graphics.Typeface.BOLD)

        // 2. MatchRecipeInventoryEngine exclut le sous-titre (11 vrais ingrédients, pas 12)
        val match = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(com.chefinventory.app.model.Recipe(id = 100L, title = "Soupe au pistou")),
            recipeIngredientsMap = mapOf(100L to parsedPistou),
            pantryIngredients = emptyList()
        ).first()
        assertThat(match.totalRequired).isEqualTo(parsedPistou.size - 1)
        assertThat(match.missingRecipeIngredients.none { it.ingredientName == "La pommade (le pistou) :" }).isTrue()
    }

    /**
     * Vérifie le découpage de la page Wikibooks *Brioche* en 3 recettes autonomes
     * (`Brioche`, `Brioche (variante riche)` et `Brioche pour machine à pain`) sans doublon
     * d'ingrédients ni mélange de préparation four / machine à pain.
     */
    @Test
    @CoveredRequirement("4.8.1.1")
    fun testBriocheSplitIntoThreeIndependentRecipesInFrenchPackAndStarter() {
        val frSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssetFile(context, "seeds/recipes_seed_fr.json")
        val starterSeeds = StarterRecipeSeedLoader.loadSeedRecipesFromAssets(context)

        for (seeds in listOf(frSeeds, starterSeeds)) {
            val brioche = seeds.first { it.title == "Brioche" }
            val varianteRiche = seeds.first { it.title == "Brioche (variante riche)" }
            val machineAPain = seeds.first { it.title == "Brioche pour machine à pain" }

            assertThat(brioche.ingredients).hasSize(7)
            assertThat(brioche.instructions).isNotEmpty()
            assertThat(brioche.instructions.none { it.contains("pain sucré", ignoreCase = true) }).isTrue()

            assertThat(varianteRiche.ingredients).hasSize(7)
            assertThat(varianteRiche.ingredients).contains("500 g de farine (type 45)")
            assertThat(varianteRiche.instructions).isNotEmpty()

            assertThat(machineAPain.ingredients).hasSize(8)
            assertThat(machineAPain.ingredients).contains("375 g de farine")
            assertThat(machineAPain.instructions.any { it.contains("pain sucré", ignoreCase = true) }).isTrue()
        }
    }
}
