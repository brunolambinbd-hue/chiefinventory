package com.chefinventory.app.utils

import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient

/**
 * Represents the match result of a recipe against available pantry inventory.
 *
 * @property recipe The candidate recipe being evaluated.
 * @property totalRequired The total number of ingredients required by the recipe.
 * @property totalInStock The number of required ingredients currently available in stock.
 * @property missingIngredients The list of missing ingredient lines formatted for display.
 * @property matchPercentage The feasibility percentage (0.0 to 100.0).
 */
@Suppress("RedundantVisibilityModifier")
public data class RecipeMatchResult(
    public val recipe: Recipe,
    public val totalRequired: Int,
    public val totalInStock: Int,
    public val missingIngredients: List<String>,
    public val matchPercentage: Double,
    public val missingRecipeIngredients: List<RecipeIngredient> = emptyList()
)

/**
 * Engine evaluating recipe feasibility based on current pantry inventory stock.
 *
 * @see REQ-4.6.1.1 Garde-manger recipe feasibility matching engine.
 * @see REQ-4.6.1.2 Formatting missing ingredients with quantities and units.
 */
@Suppress("IfThenToElvis", "FoldInitializerAndIfNull", "kotlin:S6529", "RedundantVisibilityModifier")
public object MatchRecipeInventoryEngine {

    private val NON_UNIT_FOOD_WORDS = setOf("soupe", "café", "cafe", "noix")

    internal fun buildUnitPrefixPattern(vocab: OcrVocabulary?): Regex {
        val loadedUnits = if (vocab != null) vocab.culinaryMeasurementUnits else emptyList()
        val loadedConnectors = if (vocab != null) vocab.ingredientConnectors else emptyList()

        val extraWords = listOf(
            "c. à soupe", "c. à café", "c à soupe", "c à café", "cuillère", "cuillere",
            "g", "kg", "cl", "ml", "l", "sachet", "sachets", "pot", "pots", "bocal", "bocaux",
            "boîte", "boite", "boîtes", "ravier", "raviers", "tranche", "tranches",
            "paquet", "paquets", "flacon", "flacons", "botte", "bottes", "bouteille", "bouteilles",
            "de", "du", "des", "d'", "au", "aux", "à", "a", "en", "pour"
        )
        val allWords = (loadedUnits + loadedConnectors + extraWords)
            .distinct()
            .filter { it.isNotBlank() && it.trim().lowercase() !in NON_UNIT_FOOD_WORDS }
            .sortedByDescending { it.length }
            .joinToString("|") { Regex.escape(it) }

        return Regex("(?i)\\b($allWords)\\b")
    }

    internal fun loadVocabSafely(loader: () -> OcrVocabulary = { OcrVocabularyLoader.loadFromProjectResources() }): OcrVocabulary? {
        return try {
            loader()
        } catch (_: Exception) {
            null
        }
    }

    private val unitPrefixPattern: Regex
        get() {
            val vocab = loadVocabSafely()
            return buildUnitPrefixPattern(vocab)
        }

    /**
     * Cleans an ingredient name by purging measurement unit prefixes and non-alphabetic characters.
     *
     * @param text The raw ingredient name text.
     * @return The sanitized lowercase string for matching.
     */
    private fun cleanNameForMatching(text: String): String {
        return text.lowercase()
            .replace(unitPrefixPattern, " ")
            .replace(Regex("[^\\p{L}\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Formats a numeric quantity into a string representation without trailing zeroes.
     *
     * @param qty The quantity value, or null if unspecified.
     * @return The formatted quantity string.
     */
    private fun formatQuantity(qty: Double?): String {
        if (qty == null) return ""
        return if (qty % 1.0 == 0.0) qty.toInt().toString() else qty.toString()
    }

    /**
     * Formats a culinary unit string with trailing space if present.
     *
     * @param unit The unit string, or null if unspecified.
     * @return The formatted unit string.
     */
    private fun formatUnit(unit: String?): String {
        if (unit.isNullOrBlank()) return ""
        return "$unit "
    }

    /**
     * Formats supplemental info in parentheses if present.
     *
     * @param info The supplemental info string, or null if unspecified.
     * @return The formatted supplemental info string.
     */
    private fun formatSupplementalInfo(info: String?): String {
        if (info == null || info.isBlank()) return ""
        return " (${info.trim()})"
    }

    internal fun formatMissingIngredient(req: RecipeIngredient): String {
        val formattedQty = formatQuantity(req.quantityRequired)
        val unitStr = formatUnit(req.unit)
        val infoStr = formatSupplementalInfo(req.supplementalInfo)
        val fullFormatted = "$formattedQty $unitStr${req.ingredientName}$infoStr".replace(Regex("\\s+"), " ").trim()
        return if (fullFormatted.isNotBlank()) fullFormatted else req.ingredientName
    }

    internal fun matchesIngredientName(
        pantryName: String,
        recipeIngredientName: String,
        canonicalResolver: CanonicalIngredientResolver? = null
    ): Boolean {
        val cleanReq = cleanNameForMatching(recipeIngredientName)
        val cleanPantry = cleanNameForMatching(pantryName)
        if (cleanReq.isBlank() || cleanPantry.isBlank()) {
            return false
        }
        val isSeasoningReq = cleanReq.contains("sel") || cleanReq.contains("poivre")
        if (isSeasoningReq && (cleanPantry.contains("sel") || cleanPantry.contains("poivre"))) {
            return true
        }
        val reqCanonical = canonicalResolver?.resolve(recipeIngredientName)
        if (canonicalResolver != null && reqCanonical != null) {
            val pantryCanonical = canonicalResolver.resolve(pantryName)
            if (pantryCanonical != null) {
                return canonicalResolver.areEquivalent(pantryName, recipeIngredientName)
            }
        }
        return matchesNormalizedText(cleanPantry, cleanReq)
    }

    /**
     * Compare deux libellés déjà nettoyés par inclusion directe, avec repli orthographique
     * sur lettres consécutives doublées (`"mozarella"` ↔ `"mozzarella"`, `"canelle"` ↔ `"cannelle"`).
     *
     * @param cleanPantry Nom nettoyé de l'ingrédient du garde-manger.
     * @param cleanReq Nom nettoyé de l'ingrédient requis par la recette.
     * @return `true` si l'un contient l'autre directement ou après réduction des lettres doublées.
     */
    private fun matchesNormalizedText(cleanPantry: String, cleanReq: String): Boolean {
        if (hasIncompatiblePreparedHead(cleanPantry, cleanReq)) {
            return false
        }
        if (cleanPantry.contains(cleanReq) || cleanReq.contains(cleanPantry)) {
            return true
        }
        val foldedPantry = CanonicalIngredientResolver.foldDoubleLetters(cleanPantry)
        val foldedReq = CanonicalIngredientResolver.foldDoubleLetters(cleanReq)
        return foldedPantry.contains(foldedReq) || foldedReq.contains(foldedPantry)
    }

    /**
     * Détecte si l'un des deux libellés commence par un mot-tête de plat préparé ou produit transformé
     * (`soupe`, `confiture`, `tarte`, `sauce`, `coulis`, `huile`, `jus`…) absent de l'autre libellé,
     * afin d'éviter qu'une `"Soupe d'oignons maison"` ne satisfasse `"oignon"` ou que `"Tomates"`
     * ne satisfasse `"coulis de tomates"`.
     *
     * @param cleanPantry Libellé nettoyé du garde-manger.
     * @param cleanReq Libellé nettoyé requis par la recette.
     * @return `true` si les types de préparations sont incompatibles.
     */
    private fun hasIncompatiblePreparedHead(cleanPantry: String, cleanReq: String): Boolean {
        val pantryTokens = CanonicalIngredientResolver.normalize(cleanPantry).split(" ")
        val reqTokens = CanonicalIngredientResolver.normalize(cleanReq).split(" ")
        val pantryHead = pantryTokens[0]
        if (pantryHead in CanonicalIngredientResolver.PREPARED_OR_DERIVED_HEAD_WORDS) {
            val stem = CanonicalIngredientResolver.preparedHeadStem(pantryHead)
            if (reqTokens.none { CanonicalIngredientResolver.preparedHeadStem(it) == stem }) {
                return true
            }
        }
        val reqHead = reqTokens[0]
        if (reqHead in CanonicalIngredientResolver.PREPARED_OR_DERIVED_HEAD_WORDS) {
            val stem = CanonicalIngredientResolver.preparedHeadStem(reqHead)
            if (pantryTokens.none { CanonicalIngredientResolver.preparedHeadStem(it) == stem }) {
                return true
            }
        }
        return false
    }

    /**
     * Evaluates the feasibility of each recipe by comparing required ingredients against pantry stock.
     *
     * @param recipes The list of candidate recipes.
     * @param recipeIngredientsMap Map associating recipe ID to required ingredients.
     * @param pantryIngredients The list of available pantry ingredients.
     * @param canonicalResolver Optional offline Open Food Facts canonical resolver enabling multilingual
     *   matching (e.g. `Lasaña integral` ↔ `lasagnes`) and safe parent matching (e.g. `lait entier` → `lait`).
     * @return The list of match results sorted by match percentage descending.
     */
    public fun evaluateRecipesFeasibility(
        recipes: List<Recipe>,
        recipeIngredientsMap: Map<Long, List<RecipeIngredient>>,
        pantryIngredients: List<Ingredient>,
        canonicalResolver: CanonicalIngredientResolver? = null
    ): List<RecipeMatchResult> {
        val availablePantryEntries = pantryIngredients.mapNotNull {
            val qty = it.quantity
            val isPositive = if (qty != null) qty > 0.0 else false
            if (isPositive) cleanNameForMatching(it.name) to it.name else null
        }

        val results = recipes.map { recipe ->
            val reqListNull = recipeIngredientsMap[recipe.id]
            val requiredList = if (reqListNull != null) reqListNull else emptyList()
            var countInStock = 0
            val missing = mutableListOf<String>()
            val missingStructured = mutableListOf<RecipeIngredient>()

            for (req in requiredList) {
                val cleanReq = cleanNameForMatching(req.ingredientName)
                val isSel = cleanReq.contains("sel")
                val isPoivre = cleanReq.contains("poivre")
                val isSeasoningReq = if (isSel) true else isPoivre
                val reqCanonical = canonicalResolver?.resolve(req.ingredientName)

                val isPresent = if (cleanReq.isBlank()) {
                    false
                } else {
                    availablePantryEntries.any { (cleanPantry, rawPantry) ->
                        if (isSeasoningReq && (cleanPantry.contains("sel") || cleanPantry.contains("poivre"))) {
                            true
                        } else if (canonicalResolver != null && reqCanonical != null) {
                            val pantryCanonical = canonicalResolver.resolve(rawPantry)
                            if (pantryCanonical != null) {
                                canonicalResolver.areEquivalent(rawPantry, req.ingredientName)
                            } else {
                                matchesNormalizedText(cleanPantry, cleanReq)
                            }
                        } else {
                            matchesNormalizedText(cleanPantry, cleanReq)
                        }
                    }
                }

                if (isPresent) {
                    countInStock++
                } else {
                    missing.add(formatMissingIngredient(req))
                    missingStructured.add(req)
                }
            }

            val total = requiredList.size
            val percentage = if (total > 0) (countInStock.toDouble() / total) * 100.0 else 0.0

            RecipeMatchResult(
                recipe = recipe,
                totalRequired = total,
                totalInStock = countInStock,
                missingIngredients = missing,
                matchPercentage = percentage,
                missingRecipeIngredients = missingStructured
            )
        }

        return results.sortedByDescending { it.matchPercentage }
    }
}
