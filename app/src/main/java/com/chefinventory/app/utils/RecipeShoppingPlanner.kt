package com.chefinventory.app.utils

import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.Recipe
import com.chefinventory.app.model.RecipeIngredient
import com.chefinventory.app.model.RecipeShoppingItem
import com.chefinventory.app.model.StockPolicy
import com.chefinventory.app.model.effectiveMinThreshold
import com.chefinventory.app.model.effectivePackSize
import com.chefinventory.app.model.effectiveQuantity
import java.util.Locale

data class MissingShoppingCandidate(
    val recipeIngredient: RecipeIngredient,
    val displayLabel: String,
    val alreadyInStockShoppingList: Boolean,
    val preselected: Boolean,
    val matchedOnDemandIngredient: Ingredient? = null,
    val matchingVariantIngredients: List<Ingredient> = emptyList()
)

data class RecipeShoppingPlan(
    val recipe: Recipe,
    val totalRequired: Int,
    val totalInStock: Int,
    val candidates: List<MissingShoppingCandidate>
)

/**
 * Calcule les ingrédients manquants d'une recette à ajouter à la liste de courses,
 * détecte les doublons déjà présents dans les ruptures du stock permanent,
 * associe strictement les fiches de référence `ON_DEMAND` existantes (marque, unité, Bio, photo),
 * et construit la liste dédupliquée des [RecipeShoppingItem] à persister.
 */
object RecipeShoppingPlanner {

    @Volatile
    private var cachedUnitsVocabRef: OcrVocabulary? = null

    @Volatile
    private var cachedNonCountableUnits: Set<String>? = null

    internal fun resolveNonCountableMassOrVolumeUnits(
        vocab: OcrVocabulary = RecipeShoppingBeautifier.loadVocabularySafely(null)
    ): Set<String> {
        val existing = cachedNonCountableUnits
        if (existing != null && cachedUnitsVocabRef === vocab) {
            return existing
        }
        val built = vocab.nonCountableMassOrVolumeUnits
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotEmpty() }
            .toSet()
        cachedUnitsVocabRef = vocab
        cachedNonCountableUnits = built
        return built
    }

    private const val MIN_SINGULARIZE_TOKEN_LENGTH = 4

    /**
     * Construit le plan d'ajout à la liste de courses pour une [recipe] donnée.
     *
     * @param recipe Recette évaluée.
     * @param recipeIngredients Ingrédients requis par la recette.
     * @param pantryIngredients Ensemble des ingrédients du garde-manger (`PERMANENT`, `ON_DEMAND`, `GARDEN`).
     * @param canonicalResolver Résolveur canonique OpenFoodFacts optionnel.
     * @return Le [RecipeShoppingPlan] avec candidats embellis et éventuelles fiches `ON_DEMAND` liées.
     */
    fun buildPlan(
        recipe: Recipe,
        recipeIngredients: List<RecipeIngredient>,
        pantryIngredients: List<Ingredient>,
        canonicalResolver: CanonicalIngredientResolver? = null
    ): RecipeShoppingPlan {
        val match = MatchRecipeInventoryEngine.evaluateRecipesFeasibility(
            recipes = listOf(recipe),
            recipeIngredientsMap = mapOf(recipe.id to recipeIngredients),
            pantryIngredients = pantryIngredients,
            canonicalResolver = canonicalResolver
        ).first()

        val alreadyInRestockList = pantryIngredients.filter { isAlreadyInStockShoppingList(it) }
        val stockResolver = RecipeIngredientStockResolver(pantryIngredients, canonicalResolver)

        val candidates = match.missingRecipeIngredients.map { req ->
            val beautifiedReq = RecipeShoppingBeautifier.beautifyRecipeIngredient(req)
            val alreadyInList = alreadyInRestockList.any { pantry ->
                MatchRecipeInventoryEngine.matchesIngredientName(
                    pantryName = pantry.name,
                    recipeIngredientName = beautifiedReq.ingredientName,
                    canonicalResolver = canonicalResolver
                )
            }
            val matchedOnDemand = if (alreadyInList) {
                null
            } else {
                findMatchingOnDemandIngredient(
                    ingredientName = beautifiedReq.ingredientName,
                    pantryIngredients = pantryIngredients,
                    canonicalResolver = canonicalResolver
                )
            }
            val variantChoices = if (alreadyInList) {
                emptyList()
            } else {
                val stockMatch = stockResolver.resolve(beautifiedReq.ingredientName)
                if (stockMatch is IngredientStockMatch.OutOfStockExisting && stockMatch.allMatches.size > 1) {
                    stockMatch.allMatches
                } else {
                    emptyList()
                }
            }
            MissingShoppingCandidate(
                recipeIngredient = beautifiedReq,
                displayLabel = MatchRecipeInventoryEngine.formatMissingIngredient(beautifiedReq),
                alreadyInStockShoppingList = alreadyInList,
                preselected = !alreadyInList,
                matchedOnDemandIngredient = matchedOnDemand,
                matchingVariantIngredients = variantChoices
            )
        }

        return RecipeShoppingPlan(
            recipe = recipe,
            totalRequired = match.totalRequired,
            totalInStock = match.totalInStock,
            candidates = candidates
        )
    }

    /**
     * Construit la liste dédupliquée des [RecipeShoppingItem] à insérer pour [recipe].
     *
     * @param recipe Recette parente.
     * @param selectedIngredients Ingrédients sélectionnés par l'utilisateur.
     * @param existingForRecipe Articles déjà persistés en liste de courses pour cette recette.
     * @param nowMillis Horodatage de création.
     * @param linkedIngredientIdsByKey Association optionnelle `cléNormalisée -> ingredientId` vers les fiches `ON_DEMAND`.
     * @param chosenVariantsByKey Variantes explicitement choisies par l'utilisateur (Étape B) pour les ingrédients
     *   disposant de plusieurs fiches à `0` (`cléNormalisée -> Ingredient?` ; `null` = ajout sans fiche liée).
     * @return Les nouveaux [RecipeShoppingItem] prêts à être insérés.
     */
    fun buildItemsToInsert(
        recipe: Recipe,
        selectedIngredients: List<RecipeIngredient>,
        existingForRecipe: List<RecipeShoppingItem>,
        nowMillis: Long = System.currentTimeMillis(),
        linkedIngredientIdsByKey: Map<String, Long> = emptyMap(),
        chosenVariantsByKey: Map<String, Ingredient?> = emptyMap()
    ): List<RecipeShoppingItem> {
        val activeExisting = existingForRecipe.filter { !it.isBought }
        val existingActiveKeys = activeExisting
            .map { normalizeKey(RecipeShoppingBeautifier.beautify(it).ingredientName) }
            .toMutableSet()
        val existingActiveLinkedIds = activeExisting
            .mapNotNull { it.linkedIngredientId }
            .toMutableSet()

        val vocab = MatchRecipeInventoryEngine.loadVocabSafely()
        val result = mutableListOf<RecipeShoppingItem>()
        for (req in selectedIngredients) {
            if (MatchRecipeInventoryEngine.isSubHeaderIngredient(req, vocab)) continue
            val cleaned = RecipeShoppingBeautifier.beautifyRecipeIngredient(req)
            val cleanName = cleaned.ingredientName
            if (cleanName.isEmpty()) continue
            val sourceKey = normalizeKey(cleanName)

            val hasExplicitChoice = chosenVariantsByKey.containsKey(sourceKey)
            val chosenVariant = if (hasExplicitChoice) chosenVariantsByKey[sourceKey] else null
            val finalName = if (chosenVariant != null && chosenVariant.name.isNotBlank()) {
                chosenVariant.name.trim()
            } else {
                cleanName
            }
            val finalLinkedId = if (hasExplicitChoice) {
                chosenVariant?.id
            } else {
                linkedIngredientIdsByKey[sourceKey]
            }
            val finalKey = normalizeKey(finalName)
            val duplicateByLinked = finalLinkedId != null && finalLinkedId in existingActiveLinkedIds
            if (!duplicateByLinked && existingActiveKeys.add(finalKey)) {
                if (finalLinkedId != null) {
                    existingActiveLinkedIds.add(finalLinkedId)
                }
                result.add(
                    RecipeShoppingItem(
                        recipeId = recipe.id,
                        recipeTitle = recipe.title,
                        ingredientName = finalName,
                        quantity = cleaned.quantityRequired,
                        unit = cleaned.unit,
                        supplementalInfo = cleaned.supplementalInfo,
                        isBought = false,
                        createdAt = nowMillis,
                        linkedIngredientId = finalLinkedId
                    )
                )
            }
        }
        return result
    }

    /**
     * Recherche de façon **stricte** une fiche de référence non permanente (`ON_DEMAND` prioritaire,
     * puis `GARDEN` à stock épuisé) correspondant à [ingredientName], sans créer de faux positifs
     * par sous-chaîne (`"coulis de tomates"` ne matche pas `"Tomates"`).
     *
     * @param ingredientName Nom nettoyé de l'ingrédient de recette.
     * @param pantryIngredients Ensemble des ingrédients connus en base.
     * @param canonicalResolver Résolveur canonique OpenFoodFacts optionnel (match strict même `canonicalId`).
     * @return La fiche [Ingredient] correspondante la plus pertinente, ou `null` si aucune ne correspond.
     */
    fun findMatchingOnDemandIngredient(
        ingredientName: String,
        pantryIngredients: List<Ingredient>,
        canonicalResolver: CanonicalIngredientResolver? = null
    ): Ingredient? {
        val targetStrictKey = normalizeStrictKey(ingredientName)
        if (targetStrictKey.isEmpty()) {
            return null
        }

        val candidates = pantryIngredients
            .filter { !StockPolicy.requiresRestockPolicy(it.stockPolicy) && it.effectiveQuantity <= 0.0 }
            .sortedBy { if (it.stockPolicy.equals(StockPolicy.ON_DEMAND, ignoreCase = true)) 0 else 1 }

        if (candidates.isEmpty()) {
            return null
        }

        // Passe 1 : correspondance stricte exacte (insensible casse, accents, singulier/pluriel)
        for (candidate in candidates) {
            if (normalizeStrictKey(candidate.name) == targetStrictKey) {
                return candidate
            }
        }

        // Passe 1b : correspondance stricte après réduction des lettres doublées ("Mozarella" <-> "mozzarella")
        val foldedTargetKey = TextNormalizer.foldDoubleLetters(targetStrictKey)
        for (candidate in candidates) {
            val foldedCandidateKey = TextNormalizer.foldDoubleLetters(normalizeStrictKey(candidate.name))
            if (foldedCandidateKey == foldedTargetKey) {
                return candidate
            }
        }

        // Passe 2 : correspondance canonique stricte sur le même taxon exact (pas de parent générique)
        if (canonicalResolver != null) {
            val targetCanonical = canonicalResolver.resolve(ingredientName)
            if (targetCanonical != null) {
                for (candidate in candidates) {
                    val candidateCanonical = canonicalResolver.resolve(candidate.name)
                    if (candidateCanonical != null && candidateCanonical.canonicalId == targetCanonical.canonicalId) {
                        return candidate
                    }
                }
            }
        }

        return null
    }

    /**
     * Résout la quantité et l'unité effectives à afficher en combinant la demande de la recette
     * (toujours prioritaire) et la fiche `ON_DEMAND` éventuellement liée :
     * - si la recette fournit quantité et unité, elles sont conservées telles quelles ;
     * - si la recette fournit une quantité sans unité (ex. `12 plaques de lasagnes`), une unité de masse/volume
     *   (`g`, `kg`, `ml`, `cl`, `L`...) issue de la fiche `ON_DEMAND` n'est jamais injectée ;
     * - si la recette ne fournit ni quantité ni unité et que la fiche `ON_DEMAND` possède une unité,
     *   repli sur `(effectivePackSize, unit)`.
     *
     * @param recipeQuantity Quantité issue de la recette ou `null`.
     * @param recipeUnit Unité issue de la recette ou `null`.
     * @param linkedIngredient Fiche `ON_DEMAND` liée ou `null`.
     * @return Paire `(quantitéEffective, unitéEffective)`.
     */
    fun resolveEffectiveQuantityAndUnit(
        recipeQuantity: Double?,
        recipeUnit: String?,
        linkedIngredient: Ingredient?
    ): Pair<Double?, String?> {
        val cleanRecipeUnit = normalizeNonBlank(recipeUnit)
        if (linkedIngredient == null) {
            return recipeQuantity to cleanRecipeUnit
        }
        val cleanLinkedUnit = normalizeNonBlank(linkedIngredient.unit)
        if (cleanLinkedUnit == null) {
            return recipeQuantity to cleanRecipeUnit
        }
        if (cleanRecipeUnit != null) {
            return recipeQuantity to cleanRecipeUnit
        }
        if (recipeQuantity != null && recipeQuantity > 0.0) {
            val isMassOrVolume = cleanLinkedUnit.lowercase(Locale.ROOT) in resolveNonCountableMassOrVolumeUnits()
            return if (isMassOrVolume) {
                recipeQuantity to null
            } else {
                recipeQuantity to cleanLinkedUnit
            }
        }
        return linkedIngredient.effectivePackSize to cleanLinkedUnit
    }

    /**
     * Fusionne sans doublon l'information complémentaire issue de la recette (ex. `"Environ"`)
     * et celle issue de la fiche `ON_DEMAND` liée (marque/format, ex. `"Mutti • 400 g"`).
     *
     * @param recipeInfo Information complémentaire issue de la recette ou `null`.
     * @param linkedIngredient Fiche `ON_DEMAND` liée ou `null`.
     * @return La chaîne fusionnée pour l'affichage, ou `null` si vide.
     */
    fun mergeSupplementalWithLinked(
        recipeInfo: String?,
        linkedIngredient: Ingredient?
    ): String? {
        val cleanRecipe = normalizeNonBlank(recipeInfo)
        val rawLinked = if (linkedIngredient != null) {
            linkedIngredient.supplementalInfo
        } else {
            null
        }
        val cleanLinked = normalizeNonBlank(rawLinked)
        if (cleanRecipe == null) {
            return cleanLinked
        }
        if (cleanLinked == null) {
            return cleanRecipe
        }
        if (cleanLinked.contains(cleanRecipe, ignoreCase = true)) {
            return cleanLinked
        }
        if (cleanRecipe.contains(cleanLinked, ignoreCase = true)) {
            return cleanRecipe
        }
        return "$cleanRecipe • $cleanLinked"
    }

    /**
     * Retourne [value] nettoyée si non nulle et non vide, ou `null` sinon.
     *
     * @param value Chaîne optionnelle.
     * @return Chaîne trimmée non vide ou `null`.
     */
    internal fun normalizeNonBlank(value: String?): String? {
        if (value == null) {
            return null
        }
        val trimmed = value.trim()
        return if (trimmed.isNotEmpty()) {
            trimmed
        } else {
            null
        }
    }

    internal fun isOutOfStockPermanent(ingredient: Ingredient): Boolean {
        if (!StockPolicy.requiresRestockPolicy(ingredient.stockPolicy)) {
            return false
        }
        val qty = ingredient.quantity
        return qty == null || qty <= 0.0 || qty < ingredient.effectiveMinThreshold
    }

    /**
     * Retourne `true` si l'ingrédient figure déjà dans la section stock/réassort de la liste de courses :
     * - soit en tant qu'article `PERMANENT` en rupture ou sous seuil ;
     * - soit parce que l'utilisateur l'a explicitement marqué « À acheter » (`toBuy = true`) à quantité `<= 0`.
     */
    internal fun isAlreadyInStockShoppingList(ingredient: Ingredient): Boolean {
        if (isOutOfStockPermanent(ingredient)) {
            return true
        }
        return ingredient.toBuy && ingredient.effectiveQuantity <= 0.0
    }

    /**
     * Normalise un nom d'ingrédient pour la déduplication interne de la liste de courses.
     *
     * @param name Nom de l'ingrédient.
     * @return Clé en minuscules sans espaces périphériques.
     */
    internal fun normalizeKey(name: String): String {
        return name.trim().lowercase(Locale.ROOT)
    }

    /**
     * Normalise un libellé pour le matching strict `ON_DEMAND` : minuscules, sans accents,
     * ponctuation supprimée et singularisation simple des tokens pluriels (`s`/`x`).
     *
     * @param text Libellé brut.
     * @return Clé normalisée stricte.
     */
    internal fun normalizeStrictKey(text: String): String {
        val normalized = TextNormalizer.normalize(text)
        if (normalized.isEmpty()) {
            return ""
        }
        return normalized.split(" ").joinToString(" ") { token ->
            if (token.length > MIN_SINGULARIZE_TOKEN_LENGTH && (token.endsWith("x") || (token.endsWith("s") && !token.endsWith("ss")))) {
                token.dropLast(1)
            } else {
                token
            }
        }
    }

    /**
     * Résultat de préparation d'un ajout individuel d'ingrédient de recette à la liste de courses
     * (Phase 1 — clic direct sur un ingrédient « À acheter » dans la fiche recette).
     */
    sealed class SingleShoppingAddResult {
        /** La fiche choisie est `PERMANENT` à stock épuisé : elle figure déjà dans « Réassort Stock ». */
        data class AlreadyInPermanentRestock(val ingredient: Ingredient) : SingleShoppingAddResult()

        /** L'article (ou la fiche liée) figure déjà dans la liste de courses pour cette recette. */
        object AlreadyInRecipeShoppingList : SingleShoppingAddResult()

        /** Article prêt à être inséré dans `recipe_shopping_items`. */
        data class ReadyToInsert(val item: RecipeShoppingItem) : SingleShoppingAddResult()
    }

    /**
     * Prépare l'insertion d'un ingrédient unique cliqué dans une fiche recette vers `recipe_shopping_items`,
     * avec garde anti-doublon `PERMANENT` (déjà en réassort stock), déduplication par recette (`linkedIngredientId`
     * et `normalizeKey`) et extraction de la quantité/unité de la ligne cliquée.
     *
     * @param recipe Recette enregistrée concernée.
     * @param rawLine Ligne complète affichée dans le champ d'ingrédients (ex. `"25 cl de lait"`).
     * @param fallbackWord Mot cliqué utilisé si aucune fiche [chosenIngredient] n'est liée.
     * @param chosenIngredient Fiche du garde-manger sélectionnée (ex. `"Lait entier"`), ou `null` pour un ajout libre.
     * @param existingForRecipe Articles déjà présents dans `recipe_shopping_items` pour [recipe].
     * @param nowMillis Horodatage de création.
     * @return [SingleShoppingAddResult] indiquant l'action à effectuer.
     */
    fun buildSingleItemToInsert(
        recipe: Recipe,
        rawLine: String,
        fallbackWord: String,
        chosenIngredient: Ingredient?,
        existingForRecipe: List<RecipeShoppingItem>,
        nowMillis: Long = System.currentTimeMillis()
    ): SingleShoppingAddResult {
        if (chosenIngredient != null && isAlreadyInStockShoppingList(chosenIngredient)) {
            return SingleShoppingAddResult.AlreadyInPermanentRestock(chosenIngredient)
        }

        val parsed = RecipeShoppingBeautifier.parseToRecipeIngredient(rawLine, recipe.id)
        val rawFallback = fallbackWord.replace(TextNormalizer.MULTI_SPACES, " ").trim()
        val chosenName = chosenIngredient?.name?.trim().orEmpty()
        val baseName = when {
            chosenName.isNotEmpty() -> chosenName
            rawFallback.isNotEmpty() -> TextNormalizer.capitalizeFirstChar(rawFallback)
            else -> parsed.ingredientName.trim()
        }
        if (baseName.isBlank()) {
            return SingleShoppingAddResult.AlreadyInRecipeShoppingList
        }

        val targetKey = normalizeKey(baseName)
        val alreadyExists = existingForRecipe.any { existing ->
            (chosenIngredient != null && existing.linkedIngredientId == chosenIngredient.id) ||
                normalizeKey(existing.ingredientName) == targetKey
        }
        if (alreadyExists) {
            return SingleShoppingAddResult.AlreadyInRecipeShoppingList
        }

        val item = RecipeShoppingItem(
            recipeId = recipe.id,
            recipeTitle = recipe.title,
            ingredientName = baseName,
            quantity = parsed.quantityRequired,
            unit = parsed.unit,
            supplementalInfo = parsed.supplementalInfo,
            isBought = false,
            createdAt = nowMillis,
            linkedIngredientId = chosenIngredient?.id
        )
        return SingleShoppingAddResult.ReadyToInsert(item)
    }
}
