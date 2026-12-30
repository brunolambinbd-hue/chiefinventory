package com.chefinventory.app.utils

import com.chefinventory.app.model.Ingredient
import com.chefinventory.app.model.StockPolicy
import java.util.Locale

/**
 * État visuel simplifié affiché pour un ingrédient cliquable dans une fiche recette :
 * l'origine (`GARDEN`, `PERMANENT`, `ON_DEMAND`) reste gérée pour le routage au clic (`D3b`),
 * mais l'affichage se concentre sur l'essentiel pour cuisiner : Disponible ou À acheter.
 */
enum class IngredientStockVisualState {
    /** Ingrédient disponible (`quantity > 0`, quelle que soit sa politique) — vert. */
    AVAILABLE,

    /** Ingrédient à acheter (`quantity <= 0` / `null` ou absent du garde-manger) — orange ambre. */
    TO_BUY
}

/**
 * Résultat de correspondance entre un ingrédient affiché dans une fiche recette
 * et l'état actuel du garde-manger de l'utilisateur.
 */
sealed class IngredientStockMatch {
    /** État visuel simplifié correspondant à ce résultat (`AVAILABLE` ou `TO_BUY`). */
    abstract val visualState: IngredientStockVisualState

    /**
     * Au moins un article compatible du garde-manger possède une quantité strictement positive.
     *
     * @property ingredient Meilleur article correspondant (priorité stock > 0, match exact, `GARDEN > PERMANENT > ON_DEMAND`).
     * @property allMatches Tous les articles compatibles classés par pertinence décroissante.
     */
    data class InStock(
        val ingredient: Ingredient,
        val allMatches: List<Ingredient>
    ) : IngredientStockMatch() {
        override val visualState: IngredientStockVisualState
            get() = IngredientStockVisualState.AVAILABLE
    }

    /**
     * Un ou plusieurs articles compatibles existent déjà dans le garde-manger, mais tous à quantité `<= 0` ou `null`.
     *
     * @property ingredient Meilleur article existant à réapprovisionner/éditer (priorité `PERMANENT > ON_DEMAND > GARDEN`).
     * @property allMatches Tous les articles existants compatibles classés par pertinence décroissante.
     */
    data class OutOfStockExisting(
        val ingredient: Ingredient,
        val allMatches: List<Ingredient>
    ) : IngredientStockMatch() {
        override val visualState: IngredientStockVisualState
            get() = IngredientStockVisualState.TO_BUY
    }

    /**
     * Aucun article compatible n'existe dans le garde-manger.
     *
     * @property suggestedName Nom nettoyé (ou canonique français si synonyme étranger) prêt pour pré-remplir la création.
     */
    data class Missing(
        val suggestedName: String
    ) : IngredientStockMatch() {
        override val visualState: IngredientStockVisualState
            get() = IngredientStockVisualState.TO_BUY
    }
}

/**
 * Résolveur pré-indexé en $O(P)$ reliant chaque ingrédient cliquable d'une fiche recette
 * à son statut réel dans le garde-manger (`InStock`, `OutOfStockExisting`, `Missing`).
 *
 * Réutilise strictement les mêmes règles de normalisation, de taxonomie canonique
 * ([CanonicalIngredientResolver]) et de garde-fou plats préparés que [MatchRecipeInventoryEngine]
 * afin de garantir une cohérence totale entre « Que cuisiner » et la fiche recette.
 *
 * @param pantryIngredients Liste complète des articles du garde-manger (y compris ceux à quantité `0`).
 * @param canonicalResolver Résolveur canonique Open Food Facts hors-ligne (optionnel).
 * @param vocabulary Vocabulaire XML chargé (unités, connecteurs, mots-têtes préparés).
 */
class RecipeIngredientStockResolver(
    pantryIngredients: List<Ingredient>,
    private val canonicalResolver: CanonicalIngredientResolver? = null,
    vocabulary: OcrVocabulary? = MatchRecipeInventoryEngine.loadVocabSafely()
) {
    private enum class MatchRank {
        EXACT_CANONICAL,
        ANCESTOR_CANONICAL,
        TEXT_FALLBACK
    }

    private data class IndexedPantryItem(
        val ingredient: Ingredient,
        val isInStock: Boolean,
        val cleanName: String,
        val normalizedName: String,
        val preparedText: MatchRecipeInventoryEngine.PreparedMatchText,
        val canonicalMatch: CanonicalMatch?
    )

    private data class RankedCandidate(
        val item: IndexedPantryItem,
        val rank: MatchRank
    )

    private val unitPattern: Regex = MatchRecipeInventoryEngine.resolveUnitPrefixPattern(vocabulary)
    private val preparedHeadWords: Set<String> = CanonicalIngredientResolver.buildPreparedHeadStemSet(
        vocabulary?.canonicalPreparedHeadWords.orEmpty()
    )

    private val allItems: List<IndexedPantryItem>
    private val nonCanonicalItems: List<IndexedPantryItem>
    private val byCanonicalId: Map<String, List<IndexedPantryItem>>
    private val byAncestorId: Map<String, List<IndexedPantryItem>>
    private val cache = HashMap<String, IngredientStockMatch>()

    init {
        val indexed = ArrayList<IndexedPantryItem>(pantryIngredients.size)
        val nonCanonical = ArrayList<IndexedPantryItem>()
        val exactMap = HashMap<String, MutableList<IndexedPantryItem>>()
        val ancestorMap = HashMap<String, MutableList<IndexedPantryItem>>()

        for (ingredient in pantryIngredients) {
            val cleanName = MatchRecipeInventoryEngine.cleanNameForMatching(ingredient.name, unitPattern)
            if (cleanName.isBlank()) {
                continue
            }
            val prepared = MatchRecipeInventoryEngine.prepareMatchText(cleanName, preparedHeadWords)
            val canonical = canonicalResolver?.resolve(ingredient.name)
            val qty = ingredient.quantity
            val isInStock = qty != null && qty > 0.0
            val item = IndexedPantryItem(
                ingredient = ingredient,
                isInStock = isInStock,
                cleanName = cleanName,
                normalizedName = TextNormalizer.normalize(ingredient.name),
                preparedText = prepared,
                canonicalMatch = canonical
            )
            indexed.add(item)

            if (canonical != null) {
                exactMap.getOrPut(canonical.canonicalId) { mutableListOf() }.add(item)
                for (ancestorId in canonicalResolver.collectAncestors(canonical.canonicalId)) {
                    ancestorMap.getOrPut(ancestorId) { mutableListOf() }.add(item)
                }
            } else {
                nonCanonical.add(item)
            }
        }

        allItems = indexed
        nonCanonicalItems = nonCanonical
        byCanonicalId = exactMap
        byAncestorId = ancestorMap
    }

    /**
     * Évalue le statut de stock d'un ingrédient brut (ex. mot cliquable d'une fiche recette)
     * et retourne le ou les articles du garde-manger correspondants, avec mise en cache par libellé.
     *
     * @param rawIngredient Libellé brut de l'ingrédient (ex. `"farine de pois chiches"`, `"lait"`).
     * @return [IngredientStockMatch.InStock], [IngredientStockMatch.OutOfStockExisting] ou [IngredientStockMatch.Missing].
     */
    fun resolve(rawIngredient: String): IngredientStockMatch {
        val trimmed = rawIngredient.trim()
        if (trimmed.isEmpty()) {
            return IngredientStockMatch.Missing("")
        }
        cache[trimmed]?.let { return it }

        val computed = computeMatch(trimmed)
        cache[trimmed] = computed
        return computed
    }

    private fun computeMatch(trimmedRaw: String): IngredientStockMatch {
        val cleanReq = MatchRecipeInventoryEngine.cleanNameForMatching(trimmedRaw, unitPattern)
        val reqCanonical = canonicalResolver?.resolve(trimmedRaw)
        if (cleanReq.isBlank()) {
            return IngredientStockMatch.Missing(buildSuggestedName(trimmedRaw, reqCanonical))
        }

        val normReq = TextNormalizer.normalize(trimmedRaw)
        val preparedReq = MatchRecipeInventoryEngine.prepareMatchText(cleanReq, preparedHeadWords)
        val candidatesById = LinkedHashMap<Long, RankedCandidate>()

        fun addCandidate(item: IndexedPantryItem, rank: MatchRank) {
            val key = item.ingredient.id
            val existing = candidatesById[key]
            if (existing == null || rank.ordinal < existing.rank.ordinal) {
                candidatesById[key] = RankedCandidate(item, rank)
            }
        }

        if (canonicalResolver != null && reqCanonical != null) {
            byCanonicalId[reqCanonical.canonicalId].orEmpty().forEach { item ->
                addCandidate(item, MatchRank.EXACT_CANONICAL)
            }
            byAncestorId[reqCanonical.canonicalId].orEmpty().forEach { item ->
                val pantryCanonical = item.canonicalMatch
                if (pantryCanonical != null && canonicalResolver.areMatchesEquivalent(pantryCanonical, reqCanonical)) {
                    addCandidate(item, MatchRank.ANCESTOR_CANONICAL)
                }
            }
            for (item in nonCanonicalItems) {
                if (MatchRecipeInventoryEngine.matchesPreparedText(item.preparedText, preparedReq)) {
                    addCandidate(item, MatchRank.TEXT_FALLBACK)
                }
            }
        } else {
            for (item in allItems) {
                if (MatchRecipeInventoryEngine.matchesPreparedText(item.preparedText, preparedReq)) {
                    addCandidate(item, MatchRank.TEXT_FALLBACK)
                }
            }
        }

        if (candidatesById.isEmpty()) {
            return IngredientStockMatch.Missing(buildSuggestedName(trimmedRaw, reqCanonical))
        }

        val sorted = candidatesById.values.sortedWith(
            compareByDescending<RankedCandidate> { it.item.isInStock }
                .thenBy { it.rank.ordinal }
                .thenBy { policyPriority(it.item.ingredient.stockPolicy, it.item.isInStock) }
                .thenByDescending { it.item.normalizedName == normReq }
                .thenBy { it.item.ingredient.name.length }
                .thenBy { it.item.normalizedName }
                .thenBy { it.item.ingredient.id }
        )

        val orderedIngredients = sorted.map { it.item.ingredient }
        val best = sorted.first()
        return if (best.item.isInStock) {
            IngredientStockMatch.InStock(best.item.ingredient, orderedIngredients)
        } else {
            IngredientStockMatch.OutOfStockExisting(best.item.ingredient, orderedIngredients)
        }
    }

    /**
     * Priorité de départage selon [StockPolicy] :
     * - en stock (`isInStock == true`) : `GARDEN` (0) > `PERMANENT` (1) > `ON_DEMAND` (2) ;
     * - épuisé (`isInStock == false`) : `PERMANENT` (0) > `ON_DEMAND` (1) > `GARDEN` (2).
     */
    internal fun policyPriority(stockPolicy: String?, isInStock: Boolean): Int {
        val isGarden = stockPolicy.equals(StockPolicy.GARDEN, ignoreCase = true)
        val isPermanent = StockPolicy.requiresRestockPolicy(stockPolicy)
        return if (isInStock) {
            when {
                isGarden -> 0
                isPermanent -> 1
                else -> 2
            }
        } else {
            when {
                isPermanent -> 0
                !isGarden -> 1
                else -> 2
            }
        }
    }

    /**
     * Détermine le nom suggéré à pré-remplir dans l'écran de création d'ingrédient lorsque
     * l'aliment est absent du garde-manger :
     * - si le libellé est un nom étranger reconnu dans la taxonomie, propose le nom canonique français ;
     * - sinon conserve le libellé cliqué nettoyé et capitalisé afin de préserver sa précision.
     */
    internal fun buildSuggestedName(rawIngredient: String, canonicalMatch: CanonicalMatch?): String {
        val cleaned = rawIngredient.replace(TextNormalizer.MULTI_SPACES, " ").trim()
        val foreignMatch = canonicalResolver?.resolveForeignNameToFrench(cleaned)
        val base = if (foreignMatch != null && foreignMatch.frenchCanonicalName.isNotBlank()) {
            foreignMatch.frenchCanonicalName
        } else if (cleaned.isNotBlank()) {
            cleaned
        } else {
            canonicalMatch?.frenchCanonicalName.orEmpty()
        }
        return base.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
        }
    }
}
