package com.chefinventory.app.utils

import android.content.Context
import android.util.Log
import com.chefinventory.app.data.AppDatabase
import com.chefinventory.app.model.LocationType
import com.chefinventory.app.model.Recipe
import org.json.JSONArray
import org.json.JSONObject

/**
 * Chargeur d'importation sur demande des 58 recettes d'inspiration de départ depuis `starter_recipes_seed.json`.
 *
 * @see REQ-4.8.1.1 Carnet de 58 recettes de départ libres de droits.
 * @see REQ-4.8.1.2 Importation sur demande via le menu latéral.
 */
@Suppress("FoldInitializerAndIfNull", "kotlin:S6529")
object StarterRecipeSeedLoader {

    private const val TAG = "StarterRecipeSeedLoader"

    /**
     * Structure de recette de départ extraite du JSON.
     *
     * @property title Titre de la recette.
     * @property category Catégorie (Entrée, Plat principal, Dessert).
     * @property prepTimeMinutes Temps de préparation en minutes.
     * @property cookTimeMinutes Temps de cuisson en minutes.
     * @property servings Nombre de portions.
     * @property ingredients Liste des lignes d'ingrédients brutes.
     * @property instructions Liste des consignes/étapes.
     * @property sourceUrl URL source d'origine.
     */
    data class SeedRecipe(
        val title: String,
        val category: String,
        val cuisineOrigin: String?,
        val prepTimeMinutes: Int?,
        val cookTimeMinutes: Int?,
        val servings: Int?,
        val imageUrl: String? = null,
        val ingredients: List<String>,
        val instructions: List<String>,
        val sourceUrl: String?
    )

    /**
     * Lit et parse n'importe quel fichier JSON de pack de recettes depuis le dossier assets (ex: "seeds/recipes_seed_be.json").
     */
    fun loadSeedRecipesFromAssetFile(context: Context, assetPath: String): List<SeedRecipe> {
        val recipes = mutableListOf<SeedRecipe>()
        try {
            val assetStream = context.assets.open(assetPath)
            val jsonStr = try {
                val reader = java.io.BufferedReader(java.io.InputStreamReader(assetStream, Charsets.UTF_8))
                val sb = java.lang.StringBuilder()
                var line = reader.readLine()
                while (line != null) {
                    sb.append(line).append("\n")
                    line = reader.readLine()
                }
                sb.toString()
            } finally {
                assetStream.close()
            }
            val array = JSONArray(jsonStr)

            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i)
                if (obj == null) continue

                val parsed = parseSeedRecipeJsonObject(obj)
                if (parsed != null) {
                    recipes.add(parsed)
                } else {
                    Log.d(TAG, "  [SEED DISQUALIFIÉ] Recette avec titre vide dans $assetPath")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Erreur lors de la lecture de $assetPath", e)
        }
        return recipes
    }

    /**
     * Lit et parse le fichier JSON principal `starter_recipes_seed.json` depuis le dossier assets.
     */
    fun loadSeedRecipesFromAssets(context: Context): List<SeedRecipe> {
        return loadSeedRecipesFromAssetFile(context, "starter_recipes_seed.json")
    }

    /**
     * Normalise une URI d'image (ou chaîne optionnelle issue de JSON/Room) en retournant `null`
     * si la valeur est nulle, vide/blanche ou égale à la chaîne littérale `"null"` (bug historique
     * de `org.json.JSONObject.optString` sur les valeurs `JSONObject.NULL`).
     *
     * @param rawUri Chaîne brute à assainir.
     * @return La chaîne trimmée si valide, ou `null` sinon.
     */
    fun sanitizeImageUri(rawUri: String?): String? {
        if (rawUri == null) return null
        val trimmed = rawUri.trim()
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) {
            return null
        }
        return trimmed
    }

    /**
     * Lit une chaîne optionnelle dans un [JSONObject] en respectant `JSONObject.isNull(key)`
     * afin de ne jamais retourner la chaîne littérale `"null"`.
     */
    internal fun optNullableString(obj: JSONObject, key: String): String? {
        if (!obj.has(key) || obj.isNull(key)) {
            return null
        }
        return sanitizeImageUri(obj.optString(key, ""))
    }

    /**
     * Parse un objet JSON de recette du fichier seed.
     */
    fun parseSeedRecipeJsonObject(obj: JSONObject): SeedRecipe? {
        val title = obj.optString("title", "").trim()
        if (title.isBlank()) return null

        val category = obj.optString("category", "Plat principal").trim()
        val prep = if (obj.has("prepTimeMinutes") && !obj.isNull("prepTimeMinutes")) obj.optInt("prepTimeMinutes") else null
        val cook = if (obj.has("cookTimeMinutes") && !obj.isNull("cookTimeMinutes")) obj.optInt("cookTimeMinutes") else null
        val serv = if (obj.has("servings") && !obj.isNull("servings")) obj.optInt("servings") else null
        val sourceUrl = optNullableString(obj, "sourceUrl")

        val ingredientsList = mutableListOf<String>()
        val ingrArray = obj.optJSONArray("ingredients")
        if (ingrArray != null) {
            for (i in 0 until ingrArray.length()) {
                val line = RecipeShoppingBeautifier.beautifyWikiText(ingrArray.optString(i, ""))
                if (line.isNotBlank()) ingredientsList.add(line)
            }
        }

        val instructionsList = mutableListOf<String>()
        val instArray = obj.optJSONArray("instructions")
        if (instArray != null) {
            for (i in 0 until instArray.length()) {
                val line = RecipeShoppingBeautifier.beautifyWikiText(instArray.optString(i, ""))
                if (line.isNotBlank()) instructionsList.add(line)
            }
        }

        val cuisineOrigin = optNullableString(obj, "cuisineOrigin")
        val imageUrl = optNullableString(obj, "imageUrl")

        return SeedRecipe(
            title = title,
            category = category,
            cuisineOrigin = cuisineOrigin,
            prepTimeMinutes = prep,
            cookTimeMinutes = cook,
            servings = serv,
            imageUrl = imageUrl,
            ingredients = ingredientsList,
            instructions = instructionsList,
            sourceUrl = sourceUrl
        )
    }

    data class ImportSeedResult(
        val insertedCount: Int,
        val updatedCount: Int
    )

    suspend fun importCountryPackToDatabase(context: Context, appDatabase: AppDatabase, assetPath: String): ImportSeedResult {
        val seedRecipes = loadSeedRecipesFromAssetFile(context, assetPath)
        if (seedRecipes.isEmpty()) return ImportSeedResult(0, 0)
        return importSeedListToDatabase(seedRecipes, appDatabase, context)
    }

    /**
     * Insère ou met à jour le lot de recettes d'inspiration dans la base SQLite Room.
     * Si une recette existe déjà par son titre, son origine régionale est mise à jour sans créer de doublon.
     *
     * @see REQ-4.8.1.1
     * @return Un objet [ImportSeedResult] contenant le nombre d'insertions et de mises à jour.
     */
    suspend fun importSeedRecipesToDatabase(context: Context, appDatabase: AppDatabase): ImportSeedResult {
        val seedRecipes = loadSeedRecipesFromAssets(context)
        if (seedRecipes.isEmpty()) return ImportSeedResult(0, 0)
        return importSeedListToDatabase(seedRecipes, appDatabase, context)
    }

    suspend fun importSeedListToDatabase(
        seedRecipes: List<SeedRecipe>,
        appDatabase: AppDatabase,
        context: Context? = null
    ): ImportSeedResult {
        val culinaryUnits = RecipeShoppingBeautifier.loadCulinaryUnits(context)
        val recipeDao = appDatabase.recipeDao()
        val locationDao = appDatabase.locationDao()

        val existingRecipesWithIngr = recipeDao.getAllRecipesWithIngredients()
        val existingMap = existingRecipesWithIngr.associateBy { it.recipe.title.lowercase().trim() }
        val standardRecipeCategoryNames = listOf("Entrée", "Plat principal", "Dessert", "Boisson", "Accompagnement")
        var recipeLocations = locationDao.getAllSync().filter { it.type == LocationType.RECIPE }

        for (catName in standardRecipeCategoryNames) {
            val normalizedCatName = CategoryMapper.normalizeRecipeCategory(catName)!!
            if (recipeLocations.none { CategoryMapper.normalizeRecipeCategory(it.name) == normalizedCatName }) {
                locationDao.insert(com.chefinventory.app.model.Location(name = normalizedCatName, parentId = null, type = LocationType.RECIPE))
            }
        }
        recipeLocations = locationDao.getAllSync().filter { it.type == LocationType.RECIPE }

        var insertedCount = 0
        var updatedCount = 0

        for (seed in seedRecipes) {
            val cleanTitle = seed.title.lowercase().trim()
            val normSeedCat = CategoryMapper.normalizeRecipeCategory(seed.category)
            val normalizedSeedCat = if (normSeedCat != null) normSeedCat else seed.category
            val matchedCat = recipeLocations.find { CategoryMapper.normalizeRecipeCategory(it.name) == normalizedSeedCat }
            val fullSource = listOfNotNull(seed.cuisineOrigin, seed.sourceUrl).filter { it.isNotBlank() }.joinToString(" | ")

            val existing = existingMap[cleanTitle]
            if (existing != null) {
                val currentInstr = existing.recipe.instructions ?: ""
                val updatedInstr = if (currentInstr.isBlank()) {
                    if (seed.instructions.isNotEmpty()) {
                        seed.instructions.joinToString("\n\n")
                    } else {
                        currentInstr
                    }
                } else {
                    currentInstr
                }

                val updatedSource = if (fullSource.isNotBlank()) fullSource else existing.recipe.source

                val updatedLocId = if (matchedCat != null) {
                    matchedCat.id
                } else {
                    existing.recipe.locationId
                }

                val seedImage = sanitizeImageUri(seed.imageUrl)
                val updatedImageUri = if (seedImage != null) {
                    seedImage
                } else {
                    sanitizeImageUri(existing.recipe.imageUri)
                }

                val updatedRecipe = existing.recipe.copy(
                    instructions = updatedInstr,
                    source = updatedSource,
                    locationId = updatedLocId,
                    imageUri = updatedImageUri
                )
                recipeDao.updateRecipe(updatedRecipe)

                // Si la recette existante n'avait pas d'ingrédients, injecter les ingrédients du seed
                if (existing.ingredients.isEmpty() && seed.ingredients.isNotEmpty()) {
                    val recipeIngredients = seed.ingredients.flatMap { raw ->
                        RecipeShoppingBeautifier.parseToRecipeIngredients(raw, existing.recipe.id, context, culinaryUnits)
                    }
                    recipeDao.insertRecipeIngredients(recipeIngredients)
                }

                updatedCount++
            } else {
                val recipe = Recipe(
                    title = seed.title,
                    instructions = seed.instructions.joinToString("\n\n"),
                    preparationTimeMinutes = seed.prepTimeMinutes,
                    cookingTimeMinutes = seed.cookTimeMinutes,
                    servings = seed.servings,
                    source = if (fullSource.isNotBlank()) fullSource else null,
                    imageUri = seed.imageUrl,
                    locationId = matchedCat?.id
                )

                val recipeId = recipeDao.insertRecipe(recipe)

                val recipeIngredients = seed.ingredients.flatMap { raw ->
                    RecipeShoppingBeautifier.parseToRecipeIngredients(raw, recipeId, context, culinaryUnits)
                }

                recipeDao.insertRecipeIngredients(recipeIngredients)
                insertedCount++
            }
        }

        return ImportSeedResult(insertedCount, updatedCount)
    }
}
