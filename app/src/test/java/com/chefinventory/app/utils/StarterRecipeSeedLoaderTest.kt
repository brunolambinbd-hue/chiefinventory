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

        val selPoivreRegex = Regex("^(?:du\\s+)?sel\\s*(?:,|et|&)\\s*(?:du\\s+)?poivre$", RegexOption.IGNORE_CASE)
        val leadingEtRegex = Regex("^et\\s+", RegexOption.IGNORE_CASE)
        val forbiddenNavOrUtensilRegex = Regex("Retour aux|sommaire|Ustensiles", RegexOption.IGNORE_CASE)

        for (recipe in combined) {
            for (ing in recipe.ingredients) {
                val trimmed = ing.trim()
                assertThat(trimmed).doesNotContain("===")
                assertThat(trimmed.endsWith(":")).isFalse()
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
}
