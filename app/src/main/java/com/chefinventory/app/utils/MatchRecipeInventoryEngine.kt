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
 * @property missingRecipeIngredients The structured list of missing recipe ingredients.
 * @property allIngredients The list of required ingredient names (excluding sub-headers) for text search.
 */
@Suppress("RedundantVisibilityModifier")
public data class RecipeMatchResult(
    public val recipe: Recipe,
    public val totalRequired: Int,
    public val totalInStock: Int,
    public val missingIngredients: List<String>,
    public val matchPercentage: Double,
    public val missingRecipeIngredients: List<RecipeIngredient> = emptyList(),
    public val allIngredients: List<String> = emptyList()
)

/**
 * Engine evaluating recipe feasibility based on current pantry inventory stock.
 *
 * @see REQ-4.6.1.1 Garde-manger recipe feasibility matching engine.
 * @see REQ-4.6.1.2 Formatting missing ingredients with quantities and units.
 */
@Suppress("IfThenToElvis", "FoldInitializerAndIfNull", "kotlin:S6529", "RedundantVisibilityModifier")
public object MatchRecipeInventoryEngine {

    /**
     * Builds the unit/connector stripping pattern for ingredient name normalization,
     * delegating to the centralized pre-compiled rules in [OcrRegexes.Matching].
     *
     * @param vocab Optional OCR vocabulary providing extra units and connectors.
     * @return Compiled regex stripping units and connectors.
     */
    internal fun buildUnitPrefixPattern(vocab: OcrVocabulary?): Regex {
        return OcrRegexes.Matching.buildUnitPrefixPattern(vocab)
    }

    /**
     * Loads the OCR vocabulary safely, returning `null` if project resource files are unavailable.
     *
     * @param loader Loader lambda invoked to read the vocabulary.
     * @return Loaded [OcrVocabulary] or `null` on failure.
     */
    internal fun loadVocabSafely(loader: () -> OcrVocabulary = { OcrVocabularyLoader.loadFromProjectResources() }): OcrVocabulary? {
        return try {
            loader()
        } catch (_: Exception) {
            null
        }
    }

    @Volatile
    private var cachedVocabRef: OcrVocabulary? = null

    @Volatile
    private var cachedUnitPrefixPattern: Regex? = null

    /**
     * Returns the compiled unit-stripping regex for the active [OcrVocabulary],
     * recompiling only when the cached vocabulary instance changes.
     *
     * @param vocab Optional vocabulary instance; defaults to [loadVocabSafely].
     * @return Cached compiled [Regex] for unit and connector stripping.
     */
    internal fun resolveUnitPrefixPattern(vocab: OcrVocabulary? = loadVocabSafely()): Regex {
        val existing = cachedUnitPrefixPattern
        if (existing != null && cachedVocabRef === vocab) {
            return existing
        }
        val built = buildUnitPrefixPattern(vocab)
        cachedVocabRef = vocab
        cachedUnitPrefixPattern = built
        return built
    }

    /**
     * Cleans an ingredient name by purging measurement unit prefixes and non-alphabetic characters.
     *
     * @param text The raw ingredient name text.
     * @param unitPattern Pre-resolved unit-stripping regex to apply.
     * @return The sanitized lowercase string for matching.
     */
    internal fun cleanNameForMatching(
        text: String,
        unitPattern: Regex = resolveUnitPrefixPattern()
    ): String {
        return text.lowercase()
            .replace(unitPattern, " ")
            .replace(OcrRegexes.Matching.NON_LETTER_OR_SPACE, " ")
            .replace(OcrRegexes.Ingredients.MULTI_SPACES, " ")
            .trim()
    }

    /**
     * Formats a numeric quantity into a string representation without trailing zeroes.
     *
     * @param qty The quantity value, or null if unspecified.
     * @return The formatted quantity string.
     */
    internal fun formatQuantity(qty: Double?): String {
        if (qty == null) return ""
        return if (qty % 1.0 == 0.0) qty.toInt().toString() else qty.toString()
    }

    /**
     * Formats supplemental info in parentheses if present.
     *
     * @param info The supplemental info string, or null if unspecified.
     * @return The formatted supplemental info string.
     */
    internal fun formatSupplementalInfo(info: String?): String {
        if (info == null || info.isBlank()) return ""
        return " (${info.trim()})"
    }

    /**
     * Formats a missing recipe ingredient with its quantity, unit, name, and supplemental info.
     *
     * @param req Required recipe ingredient missing from pantry stock.
     * @return Formatted human-readable ingredient label.
     */
    internal fun formatMissingIngredient(req: RecipeIngredient): String {
        val beautified = RecipeShoppingBeautifier.beautifyRecipeIngredient(req)
        val formattedQty = formatQuantity(beautified.quantityRequired)
        val unitAndName = RecipeShoppingBeautifier.formatUnitAndIngredient(beautified.unit, beautified.ingredientName)
        val infoStr = formatSupplementalInfo(beautified.supplementalInfo)
        val fullFormatted = "$formattedQty $unitAndName$infoStr"
            .replace(OcrRegexes.Ingredients.MULTI_SPACES, " ")
            .trim()
        return if (fullFormatted.isNotBlank()) fullFormatted else beautified.ingredientName
    }

    /**
     * Pre-computed text representation of an ingredient name avoiding repeated normalization,
     * double-letter folding, and prepared-head tokenization inside matching loops.
     *
     * @property cleanName Sanitized lowercase ingredient name.
     * @property foldedName Normalized name with consecutive duplicate letters folded.
     * @property preparedHeadStem Stem of the leading prepared/derived food head word, or `null`.
     * @property tokenStems Set of prepared-head stems across all tokens of [cleanName].
     */
    internal class PreparedMatchText(
        val cleanName: String,
        val foldedName: String,
        val preparedHeadStem: String?,
        val tokenStems: Set<String>
    )

    /**
     * Builds a [PreparedMatchText] once for a sanitized ingredient label.
     *
     * @param cleanName Already unit-stripped lowercase ingredient name.
     * @param preparedHeadWords Normalized set of prepared/derived head stems.
     * @return Pre-computed [PreparedMatchText] ready for fast comparisons.
     */
    internal fun prepareMatchText(
        cleanName: String,
        preparedHeadWords: Set<String>
    ): PreparedMatchText {
        val normalized = TextNormalizer.normalize(cleanName)
        val tokens = normalized.split(" ")
        val headToken = tokens[0]
        val headStemCandidate = CanonicalIngredientResolver.preparedHeadStem(headToken)
        val headStem = if (headToken in preparedHeadWords || headStemCandidate in preparedHeadWords) {
            headStemCandidate
        } else {
            null
        }
        val stems = HashSet<String>(tokens.size * 2)
        for (token in tokens) {
            stems.add(CanonicalIngredientResolver.preparedHeadStem(token))
        }
        return PreparedMatchText(
            cleanName = cleanName,
            foldedName = TextNormalizer.foldDoubleLetters(cleanName),
            preparedHeadStem = headStem,
            tokenStems = stems
        )
    }

    /**
     * Checks whether two pre-computed ingredient names match directly or after double-letter folding,
     * while rejecting incompatible prepared/derived head words (e.g. `"Soupe d'oignons"` vs `"oignon"`).
     *
     * @param pantry Pre-computed pantry ingredient name.
     * @param req Pre-computed required recipe ingredient name.
     * @return `true` if the pantry item satisfies the recipe ingredient textually.
     */
    internal fun matchesPreparedText(pantry: PreparedMatchText, req: PreparedMatchText): Boolean {
        if (pantry.preparedHeadStem != null && pantry.preparedHeadStem !in req.tokenStems) {
            return false
        }
        if (req.preparedHeadStem != null && req.preparedHeadStem !in pantry.tokenStems) {
            return false
        }
        if (pantry.cleanName.contains(req.cleanName) || req.cleanName.contains(pantry.cleanName)) {
            return true
        }
        return pantry.foldedName.contains(req.foldedName) || req.foldedName.contains(pantry.foldedName)
    }

    internal fun resolvePreparedHeadWords(vocab: OcrVocabulary?): Set<String> {
        return CanonicalIngredientResolver.buildPreparedHeadStemSet(
            vocab?.canonicalPreparedHeadWords.orEmpty()
        )
    }

    /**
     * Evaluates whether a single pantry item name satisfies a required recipe ingredient name.
     *
     * @param pantryName Raw pantry item name.
     * @param recipeIngredientName Raw required recipe ingredient name.
     * @param canonicalResolver Optional offline Open Food Facts canonical resolver.
     * @return `true` if the pantry item satisfies the required ingredient.
     */
    internal fun matchesIngredientName(
        pantryName: String,
        recipeIngredientName: String,
        canonicalResolver: CanonicalIngredientResolver? = null
    ): Boolean {
        val vocab = loadVocabSafely()
        val unitPattern = resolveUnitPrefixPattern(vocab)
        val preparedHeadWords = resolvePreparedHeadWords(vocab)
        val cleanReq = cleanNameForMatching(recipeIngredientName, unitPattern)
        val cleanPantry = cleanNameForMatching(pantryName, unitPattern)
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
                return canonicalResolver.areMatchesEquivalent(pantryCanonical, reqCanonical)
            }
        }
        return matchesPreparedText(
            prepareMatchText(cleanPantry, preparedHeadWords),
            prepareMatchText(cleanReq, preparedHeadWords)
        )
    }

    /**
     * Evaluates the feasibility of each recipe by comparing required ingredients against pantry stock.
     * Pre-indexes pantry items in O(P) and memoizes unique recipe ingredient names to keep
     * evaluation fast across large recipe collections while preserving exact matching rules.
     *
     * @param recipes The list of candidate recipes.
     * @param recipeIngredientsMap Map associating recipe ID to required ingredients.
     * @param pantryIngredients The list of available pantry ingredients.
     * @param canonicalResolver Optional offline Open Food Facts canonical resolver enabling multilingual
     *   matching (e.g. `Lasaña integral` ↔ `lasagnes`) and safe parent matching (e.g. `lait entier` → `lait`).
     * @return The list of match results sorted by match percentage descending.
     */
    /**
     * Indique si une entrée [RecipeIngredient] représente une sous-catégorie visuelle d'ingrédients
     * (ex. `"Pour la pâte"`, `"La pommade (le pistou) :"`, `"Génoise :"`) qui ne doit jamais être
     * comptée dans la faisabilité (*Que cuisiner*) ni proposée dans la liste de courses.
     *
     * @param req Ingrédient requis issu de Room.
     * @param vocab Vocabulaire OCR optionnel.
     * @return `true` si l'entrée est une sous-catégorie non-ingrédient, `false` sinon.
     */
    internal fun isSubHeaderIngredient(
        req: RecipeIngredient,
        vocab: OcrVocabulary?
    ): Boolean {
        if (vocab == null || req.quantityRequired != null || !req.unit.isNullOrBlank()) {
            return false
        }
        return IngredientParser.isIngredientSubHeader(req.ingredientName, vocab)
    }

    public fun evaluateRecipesFeasibility(
        recipes: List<Recipe>,
        recipeIngredientsMap: Map<Long, List<RecipeIngredient>>,
        pantryIngredients: List<Ingredient>,
        canonicalResolver: CanonicalIngredientResolver? = null
    ): List<RecipeMatchResult> {
        val vocab = loadVocabSafely()
        val unitPattern = resolveUnitPrefixPattern(vocab)
        val preparedHeadWords = resolvePreparedHeadWords(vocab)
        val allPreparedPantry = ArrayList<PreparedMatchText>()
        val nonCanonicalPantry = ArrayList<PreparedMatchText>()
        val pantryCanonicalMatches = ArrayList<CanonicalMatch>()
        var hasSeasoningInPantry = false

        for (item in pantryIngredients) {
            val qty = item.quantity
            val isPositive = if (qty != null) qty > 0.0 else false
            if (!isPositive) {
                continue
            }
            val cleanPantry = cleanNameForMatching(item.name, unitPattern)
            if (cleanPantry.contains("sel") || cleanPantry.contains("poivre")) {
                hasSeasoningInPantry = true
            }
            val preparedPantry = prepareMatchText(cleanPantry, preparedHeadWords)
            allPreparedPantry.add(preparedPantry)
            if (canonicalResolver != null) {
                val pantryCanonical = canonicalResolver.resolve(item.name)
                if (pantryCanonical != null) {
                    pantryCanonicalMatches.add(pantryCanonical)
                } else {
                    nonCanonicalPantry.add(preparedPantry)
                }
            }
        }

        val canonicalIndex = if (canonicalResolver != null) {
            canonicalResolver.buildPantryCanonicalIndex(pantryCanonicalMatches)
        } else {
            null
        }
        val presenceCache = HashMap<String, Boolean>()

        val results = recipes.map { recipe ->
            val reqListNull = recipeIngredientsMap[recipe.id]
            val requiredList = if (reqListNull != null) {
                reqListNull.filterNot { isSubHeaderIngredient(it, vocab) }
            } else {
                emptyList()
            }
            var countInStock = 0
            val missing = mutableListOf<String>()
            val missingStructured = mutableListOf<RecipeIngredient>()

            for (req in requiredList) {
                val cachedPresence = presenceCache[req.ingredientName]
                val isPresent = if (cachedPresence != null) {
                    cachedPresence
                } else {
                    val computed = evaluateSingleIngredientPresence(
                        rawIngredientName = req.ingredientName,
                        unitPattern = unitPattern,
                        preparedHeadWords = preparedHeadWords,
                        hasSeasoningInPantry = hasSeasoningInPantry,
                        canonicalResolver = canonicalResolver,
                        canonicalIndex = canonicalIndex,
                        allPreparedPantry = allPreparedPantry,
                        nonCanonicalPantry = nonCanonicalPantry
                    )
                    presenceCache[req.ingredientName] = computed
                    computed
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
                missingRecipeIngredients = missingStructured,
                allIngredients = requiredList.map { it.ingredientName }
            )
        }

        return results.sortedByDescending { it.matchPercentage }
    }

    /**
     * Evaluates whether a single required recipe ingredient name is satisfied by the pre-indexed pantry.
     *
     * @param rawIngredientName Raw ingredient name from the recipe.
     * @param unitPattern Pre-resolved unit-stripping regex.
     * @param hasSeasoningInPantry Whether salt or pepper is available in the pantry.
     * @param canonicalResolver Optional canonical resolver.
     * @param canonicalIndex Optional pre-built O(1) canonical pantry index.
     * @param allPreparedPantry All available pantry items pre-processed for text fallback.
     * @param nonCanonicalPantry Available pantry items without a canonical taxonomy match.
     * @return `true` if the ingredient is considered available in stock.
     */
    internal fun evaluateSingleIngredientPresence(
        rawIngredientName: String,
        unitPattern: Regex,
        preparedHeadWords: Set<String>,
        hasSeasoningInPantry: Boolean,
        canonicalResolver: CanonicalIngredientResolver?,
        canonicalIndex: CanonicalIngredientResolver.PantryCanonicalIndex?,
        allPreparedPantry: List<PreparedMatchText>,
        nonCanonicalPantry: List<PreparedMatchText>
    ): Boolean {
        val cleanReq = cleanNameForMatching(rawIngredientName, unitPattern)
        if (cleanReq.isBlank()) {
            return false
        }
        val isSeasoningReq = cleanReq.contains("sel") || cleanReq.contains("poivre")
        if (isSeasoningReq && hasSeasoningInPantry) {
            return true
        }
        val reqCanonical = if (canonicalResolver != null) canonicalResolver.resolve(rawIngredientName) else null
        if (canonicalIndex != null && reqCanonical != null) {
            if (canonicalIndex.satisfies(reqCanonical)) {
                return true
            }
            if (nonCanonicalPantry.isEmpty()) {
                return false
            }
            val preparedReq = prepareMatchText(cleanReq, preparedHeadWords)
            return nonCanonicalPantry.any { matchesPreparedText(it, preparedReq) }
        }
        val preparedReq = prepareMatchText(cleanReq, preparedHeadWords)
        return allPreparedPantry.any { matchesPreparedText(it, preparedReq) }
    }
}
